package com.fengkao.timetable.data

import android.content.Context
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import com.fengkao.timetable.data.local.Crypto
import com.fengkao.timetable.data.local.ScheduleCache
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.model.CachedSchedule
import com.fengkao.timetable.data.model.CourseBlock
import com.fengkao.timetable.data.model.StudentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * 课表仓库：通过 Chaquopy 调用 new-school-sdk（Python）完成
 * 「无验证码登录 → 拉取课表」，解析后写入本地缓存。
 */
class ScheduleRepository(
    private val context: Context,
    private val settings: SettingsStore,
    private val cache: ScheduleCache,
) {
    /** 与教务查询、桌面组件刷新共用同一把锁（见 PythonBridge） */
    private val fetchMutex = PythonBridge.mutex

    sealed interface SyncOutcome {
        data class Success(val schedule: CachedSchedule) : SyncOutcome
        data class Failure(val message: String) : SyncOutcome
    }

    /**
     * 同步课表。onLog：阶段性进度日志（供登录后的获取进度页展示）。
     * 自动模式（requested == null）下会附带抓取教务系统校历，首次自动填入「第一周的第一天」。
     */
    suspend fun sync(
        requested: TermSpec? = null,
        passwordOverride: String? = null,
        forceRelogin: Boolean = false,
        onLog: (String) -> Unit = {},
    ): SyncOutcome = withContext(Dispatchers.IO) {
        val s = settings.first()
        if (s.account.isBlank()) return@withContext SyncOutcome.Failure("尚未绑定账号")
        // 密码可能没保存（没勾「记住密码」）：优先用本次传入密码，否则靠磁盘 Cookie 续用。
        val password = passwordOverride ?: runCatching { Crypto.decrypt(s.passwordEnc) }.getOrNull().orEmpty()

        onLog("启动获取引擎…")
        ensurePython()
        val bridge = PythonBridge.bridge(context)

        // 始终以当前官方/日历学期作为自动同步目标，防止查看未来学期预选课表后劫持默认同步。
        val currentTerm = s.currentTerm()
        val target = requested ?: currentTerm.also {
            onLog("当前目标为 ${it.xnm}-${it.xnm + 1} 学年第 ${it.term} 学期")
        }
        // An empty/unavailable current term is a failure. Falling back and committing an
        // older term used to replace the only cache and make the current semester blank.
        var lastError = ""
        val app = context.applicationContext as? com.fengkao.timetable.TimetableApp
        for (candidate in listOf(target)) {
            val wantTermStart = requested == null && candidate == target
            onLog("获取 ${candidate.xnm}-${candidate.xnm + 1} 学年第 ${candidate.term} 学期课表…")
            var vpnTried = false
            while (true) {
                try {
                    val raw = fetchMutex.withLock {
                        if (forceRelogin || vpnTried) {
                            runCatching { bridge.callAttr("invalidate_user", s.account) }
                        }
                        bridge.callAttr(
                            "fetch_schedule", s.account, password, candidate.xnm, candidate.term, wantTermStart,
                        ).toJava(String::class.java)
                    }
                    if (raw.isBlank()) throw IllegalStateException("教务系统返回了空课表")
                    onLog("解析课程数据…")
                    val schedule = parseBridgeJson(raw, s.account, candidate)
                        ?: throw IllegalStateException("课表解析失败")
                    if (schedule.courses.isEmpty()) {
                        throw IllegalStateException("该学期暂无课表数据，已保留上次成功获取的课程")
                    }

                    // 校历开学日期：仅自动模式 + 尚未手动设置过时自动填入「第一周的第一天」
                    if (wantTermStart) {
                        val termStartText = runCatching {
                            JSONObject(raw).optString("term_start")
                        }.getOrNull().orEmpty()
                        val parts = termStartText.split("-").mapNotNull { it.trim().toIntOrNull() }
                        if (parts.size == 3 && parts.all { it > 0 }) {
                            val day = runCatching {
                                java.time.LocalDate.of(parts[0], parts[1], parts[2]).toEpochDay()
                            }.getOrNull()
                            if (day != null && !s.hasTermStartFor(target)) {
                                settings.setTermStartEpochDay(day, target)
                                onLog("从校历自动填入开学日期 $termStartText")
                            }
                        }
                    }

                    val now = System.currentTimeMillis()
                    val isPrimary = cache.save(schedule, setAsPrimary = (candidate == currentTerm))
                    if (isPrimary) {
                        settings.setLastSync(candidate.xnm, candidate.term, now)
                        com.fengkao.timetable.notify.ClassReminders.rescheduleSoon(context)
                    }
                    onLog("完成：共 ${schedule.courses.size} 门课程")
                    return@withContext SyncOutcome.Success(schedule)
                } catch (e: Exception) {
                    val raw = e.message ?: e.javaClass.simpleName
                    lastError = raw.substringAfter(": ", raw).ifBlank { raw }
                    val low = lastError.lowercase()
                    val looksNetworkErr = listOf(
                        "timeout", "timed out", "connection", "resolve", "max retries",
                        "网络", "超时", "连接", "vpn", "权限", "无法访问", "unreachable",
                    ).any { low.contains(it) }
                    val webVpn = app?.container?.webVpn
                    if (!vpnTried && looksNetworkErr && webVpn != null) {
                        onLog("直连教务受阻，尝试自动切入校外 WebVPN 通道…")
                        val ticket = webVpn.ensureTicket(s.account).getOrNull()
                        if (!ticket.isNullOrBlank()) {
                            vpnTried = true
                            fetchMutex.withLock {
                                runCatching { bridge.callAttr("set_webvpn_ticket", ticket) }
                            }
                            continue
                        }
                    }
                    onLog("该学期获取失败：$lastError")
                    break
                }
            }
        }
        SyncOutcome.Failure(lastError.ifBlank { "同步失败，请稍后重试" })
    }

    /** 会话校验：直接尝试一次课表同步即可（登录包含在同步流程内） */
    private fun ensurePython() {
        PythonBridge.bridge(context)
    }

    /**
     * SDK 归一化字段：course/place/teacher/campus/weeks_text/week_day/section/weeks_arr
     */
    private fun parseBridgeJson(raw: String, account: String, term: TermSpec): CachedSchedule? {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val items = root.optJSONArray("courses") ?: JSONArray()
        val courses = buildList {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val name = item.optString("course").ifBlank { continue }
                val day = item.optString("week_day").toIntOrNull() ?: item.optInt("week_day", -1)
                if (day !in 1..7) continue
                val weeksArr = item.optJSONArray("weeks_arr") ?: JSONArray()
                val weeks = buildList {
                    for (w in 0 until weeksArr.length()) add(weeksArr.optInt(w))
                }.filter { it > 0 }
                if (weeks.isEmpty()) continue
                val (start, end) = parseSection(item.optString("section").ifBlank { "1" })
                add(
                    CourseBlock(
                        name = name,
                        place = item.optString("place"),
                        teacher = item.optString("teacher"),
                        campus = item.optString("campus"),
                        dayOfWeek = day,
                        startPeriod = start,
                        endPeriod = end,
                        weeks = weeks,
                        weeksText = item.optString("weeks_text"),
                    )
                )
            }
        }.let { blocks ->
            // 同课程同时段条目合并周次
            val merged = LinkedHashMap<String, CourseBlock>()
            for (b in blocks) {
                val key = "${b.name}|${b.dayOfWeek}|${b.startPeriod}|${b.endPeriod}|${b.place}|${b.teacher}"
                val prev = merged[key]
                merged[key] = if (prev == null) b else prev.copy(
                    weeks = (prev.weeks + b.weeks).distinct().sorted(),
                )
            }
            merged.values.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
        }

        val student = StudentInfo(
            name = root.optString("username"),
            studentId = account,
            className = root.optString("class_name"),
        )
        return CachedSchedule(
            xnm = term.xnm,
            term = term.term,
            fetchedAt = System.currentTimeMillis(),
            student = student,
            courses = courses,
        )
    }

    /** "1-2" → (1,2)；"3" → (3,3)；"1-2,5-6" 取第一段 */
    private fun parseSection(section: String): Pair<Int, Int> {
        val first = section.split(",", "，").firstOrNull { it.isNotBlank() } ?: "1"
        val nums = Regex("""\d+""").findAll(first).toList()
        return when {
            nums.isEmpty() -> 1 to 1
            nums.size == 1 -> {
                val v = nums[0].value.toIntOrNull() ?: 1
                v to v
            }
            else -> {
                val a = nums[0].value.toIntOrNull() ?: 1
                val b = nums[1].value.toIntOrNull() ?: a
                minOf(a, b) to maxOf(a, b)
            }
        }
    }
}
