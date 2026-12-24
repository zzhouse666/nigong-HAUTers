package com.fengkao.timetable.data.library

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.fengkao.timetable.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 预约助手定时计划（严格对齐每日 07:00 起开放约座及至 22:00 闭馆规则） */
data class SeatAutoPlan(
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val label: String,
    /** 重复星期集合：空集合=仅执行一次；1..7=周一..周日 */
    val repeatWeekdays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    /** 用户期望开始学习时间（HH:mm，范围 07:05–21:55），系统提前 5 分钟自动开抢 */
    val targetStartTime: String,
    val regionId: Int,
    val layerId: Int = 0,
    val regionName: String,
    /** 可选优先座位：0=同区随机；>0 时优先约该座，被占/失败自动回退同区随机 */
    val preferredSeatId: Int = 0,
    val preferredSeatName: String = "",
    val lastRunAt: String = "",
    val lastRunResult: String = "",
)

/** 图书馆提醒与自动退座本地配置 */
data class LibraryAutoConfig(
    val remindBeforeStartMin: Int = 10,
    val remindBeforeEndMin: Int = 10,
    /** 开始前自动退座阈值（秒）：0=关闭，60=开始前1分钟，30=开始前30秒，15=开始前15秒 */
    val autoCancelBeforeSec: Int = 0,
    val plans: List<SeatAutoPlan> = emptyList(),
)

/**
 * 图书馆座位提醒、防违约自动取消与定时预约助手调度器。
 */
object LibraryAutomation {
    const val ACTION_LIB_ALARM = "com.fengkao.timetable.LIBRARY_ALARM_TICK"
    private const val EXTRA_KIND = "kind"
    private const val EXTRA_BOOKING_ID = "booking_id"
    private const val EXTRA_LABEL = "label"
    private const val EXTRA_REGION_ID = "region_id"
    private const val EXTRA_PLAN_ID = "plan_id"

    private const val KIND_START_REMIND = "start_remind"
    private const val KIND_END_REMIND = "end_remind"
    private const val KIND_AUTO_CANCEL = "auto_cancel"
    private const val KIND_AUTO_BOOK = "auto_book"

    private const val PREFS_NAME = "library_auto_v1"
    private const val KEY_CONFIG = "config_json"
    private const val CHANNEL_ID = "library_alerts"

    fun loadConfig(context: Context): LibraryAutoConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIG, null) ?: return LibraryAutoConfig()
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("plans") ?: JSONArray()
            val plans = buildList {
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val repeatSet: Set<Int> = if (p.has("repeatWeekdays")) {
                        val wArr = p.optJSONArray("repeatWeekdays")
                        buildSet {
                            if (wArr != null) {
                                for (j in 0 until wArr.length()) {
                                    val w = wArr.optInt(j, -1)
                                    if (w in 1..7) add(w)
                                }
                            }
                        }
                    } else {
                        val legacyWeekday = p.optInt("weekday", 0)
                        if (legacyWeekday == 0) (1..7).toSet()
                        else if (legacyWeekday in 1..7) setOf(legacyWeekday)
                        else emptySet()
                    }
                    val targetStart = p.optString("targetStartTime").takeIf { it.isNotBlank() }
                        ?: p.optString("triggerTime").ifBlank { "08:00" }
                    add(
                        SeatAutoPlan(
                            id = p.optString("id").ifBlank { UUID.randomUUID().toString() },
                            enabled = p.optBoolean("enabled", true),
                            label = p.optString("label"),
                            repeatWeekdays = repeatSet,
                            targetStartTime = targetStart,
                            regionId = p.optInt("regionId", 0),
                            layerId = p.optInt("layerId", 0),
                            regionName = p.optString("regionName"),
                            preferredSeatId = p.optInt("preferredSeatId", 0),
                            preferredSeatName = p.optString("preferredSeatName"),
                            lastRunAt = p.optString("lastRunAt"),
                            lastRunResult = p.optString("lastRunResult"),
                        ),
                    )
                }
            }
            val secVal = o.optInt("autoCancelBeforeSec", -1)
            val rawSec = if (secVal >= 0) {
                secVal
            } else if (o.optInt("autoCancelBeforeMin", 0) > 0) {
                60
            } else {
                0
            }
            val normalizedSec = when (rawSec) {
                0, 15, 30, 60 -> rawSec
                else -> if (rawSec > 0) 60 else 0
            }
            LibraryAutoConfig(
                remindBeforeStartMin = o.optInt("remindBeforeStartMin", 10),
                remindBeforeEndMin = o.optInt("remindBeforeEndMin", 10),
                autoCancelBeforeSec = normalizedSec,
                plans = plans,
            )
        }.getOrDefault(LibraryAutoConfig())
    }

    fun saveConfig(context: Context, config: LibraryAutoConfig, serverOffsetMs: Long = 0L) {
        val prevPlans = loadConfig(context).plans
        val nextMap = config.plans.associateBy { it.id }
        prevPlans.forEach { old ->
            val updated = nextMap[old.id]
            if (updated == null || !updated.enabled) {
                cancelPlanAlarm(context, old.id)
            }
        }
        val arr = JSONArray()
        config.plans.forEach { p ->
            val daysArr = JSONArray().apply {
                p.repeatWeekdays.sorted().forEach { put(it) }
            }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("enabled", p.enabled)
                    .put("label", p.label)
                    .put("repeatWeekdays", daysArr)
                    .put("targetStartTime", p.targetStartTime)
                    .put("regionId", p.regionId)
                    .put("layerId", p.layerId)
                    .put("regionName", p.regionName)
                    .put("preferredSeatId", p.preferredSeatId)
                    .put("preferredSeatName", p.preferredSeatName)
                    .put("lastRunAt", p.lastRunAt)
                    .put("lastRunResult", p.lastRunResult),
            )
        }
        val root = JSONObject()
            .put("remindBeforeStartMin", config.remindBeforeStartMin)
            .put("remindBeforeEndMin", config.remindBeforeEndMin)
            .put("autoCancelBeforeSec", config.autoCancelBeforeSec)
            .put("plans", arr)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, root.toString())
            .apply()
        reschedulePlans(context, serverOffsetMs)
    }

    /** 校验期望开始学习时间（每日 07:05–21:55，对应提前 5 分钟 07:00–21:50 开抢） */
    fun isValidTargetStartTime(hhmm: String): Boolean {
        val t = hhmm.trim()
        if (!Regex("^\\d{2}:\\d{2}$").matches(t)) return false
        val parts = t.split(':')
        val h = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        if (h !in 0..23 || m !in 0..59) return false
        val mins = h * 60 + m
        return mins in (7 * 60 + 5)..(21 * 60 + 55)
    }

    /** 计算期望开始时间对应的提前 5 分钟自动开抢时刻（HH:mm） */
    fun triggerTimeOf(targetStartHHmm: String): String {
        val t = targetStartHHmm.trim()
        val parts = t.split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return t
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return t
        val triggerMins = (h * 60 + m - 5).coerceAtLeast(0)
        return String.format(Locale.CHINA, "%02d:%02d", triggerMins / 60, triggerMins % 60)
    }

    fun formatRepeatLabel(days: Set<Int>): String = when {
        days.isEmpty() -> "仅一次"
        days.size == 7 -> "每天"
        days == setOf(1, 2, 3, 4, 5) -> "工作日"
        days == setOf(6, 7) -> "周末"
        else -> "周" + days.sorted().mapNotNull { w ->
            if (w in 1..7) "一二三四五六日"[w - 1].toString() else null
        }.joinToString("、")
    }

    fun cancelPlanAlarm(context: Context, planId: String) {
        if (planId.isBlank()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val reqCode = 60_000 + (planId.hashCode() and 0x1FFF)
        val intent = buildIntent(context, KIND_AUTO_BOOK, "", "").apply {
            putExtra(EXTRA_PLAN_ID, planId)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pi)
    }

    fun formatAutoCancelLabel(sec: Int): String = when (sec) {
        60 -> "开始前1分钟"
        30 -> "开始前30秒"
        15 -> "开始前15秒"
        else -> "关"
    }

    /**
     * 计算一条待签到预约在服务端时间轴下的预计自动退座时刻：
     * 支持预约开始前 1 分钟 / 30 秒 / 15 秒自动退座；若主触发点已过但仍早于开始前 5 秒，则兜底在开始前 5 秒执行。
     */
    fun plannedAutoCancelMs(
        cfg: LibraryAutoConfig,
        booking: WsBooking,
        serverNowMs: Long = System.currentTimeMillis(),
    ): Long? {
        if (cfg.autoCancelBeforeSec <= 0 || booking.isRoom || booking.status.trim() != "1") return null
        val startMs = parseTimeMs(booking.start) ?: return null
        val primary = startMs - cfg.autoCancelBeforeSec * 1000L
        if (primary > serverNowMs + 2_000L) return primary
        val fallback = startMs - 5_000L
        return fallback.takeIf { it > serverNowMs + 2_000L }
    }

    /** 取消指定预约已注册的所有闹钟（更改自动退座时间或关闭开关时清理旧调度） */
    fun cancelForBooking(context: Context, bookingId: String) {
        if (bookingId.isBlank()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val reqBase = bookingId.hashCode() and 0x0FFF
        listOf(
            40_000 + reqBase to KIND_START_REMIND,
            45_000 + reqBase to KIND_END_REMIND,
            50_000 + reqBase to KIND_AUTO_CANCEL,
        ).forEach { (code, kind) ->
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                buildIntent(context, kind, bookingId, ""),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.cancel(pi)
        }
    }

    /** 批量按当前配置与服务端时间偏移重排多条进行中预约的提醒与自动退座闹钟 */
    fun rescheduleBookings(context: Context, bookings: List<WsBooking>, serverOffsetMs: Long = 0L) {
        bookings.forEach { scheduleForBooking(context, it, serverOffsetMs) }
    }

    /** 为一条进行中的座位预约挂载开始/结束提醒与防违约自动取消闹钟 */
    fun scheduleForBooking(context: Context, booking: WsBooking, serverOffsetMs: Long = 0L) {
        if (booking.isRoom || booking.id.isBlank()) return
        cancelForBooking(context, booking.id)
        val cfg = loadConfig(context)
        val startMs = parseTimeMs(booking.start)
        val endMs = parseTimeMs(booking.end)
        val localNow = System.currentTimeMillis()
        val serverNow = localNow + serverOffsetMs
        val reqBase = booking.id.hashCode() and 0x0FFF

        if (cfg.remindBeforeStartMin > 0 && startMs != null) {
            val triggerLocal = (startMs - cfg.remindBeforeStartMin * 60_000L) - serverOffsetMs
            if (triggerLocal > localNow + 5_000L) {
                scheduleExactOrIdle(
                    context,
                    requestCode = 40_000 + reqBase,
                    triggerAtMs = triggerLocal,
                    intent = buildIntent(context, KIND_START_REMIND, booking.id, "${booking.what} 即将开始，记得按时入馆"),
                )
            }
        }
        if (cfg.remindBeforeEndMin > 0 && endMs != null) {
            val triggerLocal = (endMs - cfg.remindBeforeEndMin * 60_000L) - serverOffsetMs
            if (triggerLocal > localNow + 5_000L) {
                scheduleExactOrIdle(
                    context,
                    requestCode = 45_000 + reqBase,
                    triggerAtMs = triggerLocal,
                    intent = buildIntent(context, KIND_END_REMIND, booking.id, "${booking.what} 即将结束，如需离馆请及时签退"),
                )
            }
        }
        val autoCancelServerMs = plannedAutoCancelMs(cfg, booking, serverNow)
        if (autoCancelServerMs != null) {
            val triggerLocalMs = (autoCancelServerMs - serverOffsetMs).coerceAtLeast(localNow + 1_500L)
            scheduleExactOrIdle(
                context,
                requestCode = 50_000 + reqBase,
                triggerAtMs = triggerLocalMs,
                intent = buildIntent(context, KIND_AUTO_CANCEL, booking.id, booking.what),
            )
        }
    }

    /** 重新排期全部定时预约助手计划（提前 5 分钟触发，07:00–21:50 开抢，按服务端时间偏移换算） */
    fun reschedulePlans(context: Context, serverOffsetMs: Long = 0L) {
        val cfg = loadConfig(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val localNow = System.currentTimeMillis()
        val serverNow = localNow + serverOffsetMs
        cfg.plans.forEach { plan ->
            val reqCode = 60_000 + (plan.id.hashCode() and 0x1FFF)
            val intent = buildIntent(context, KIND_AUTO_BOOK, "", plan.label).apply {
                putExtra(EXTRA_REGION_ID, plan.regionId)
                putExtra(EXTRA_PLAN_ID, plan.id)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.cancel(pi)
            if (!plan.enabled || plan.regionId <= 0) return@forEach
            val nextServerMs = nextTriggerServerMs(plan.repeatWeekdays, plan.targetStartTime, serverNow) ?: return@forEach
            val triggerLocalMs = (nextServerMs - serverOffsetMs).coerceAtLeast(localNow + 2_000L)
            scheduleExactOrIdle(context, reqCode, triggerLocalMs, intent)
        }
    }

    private fun nextTriggerServerMs(
        repeatWeekdays: Set<Int>,
        targetStartTime: String,
        serverNowMs: Long,
    ): Long? {
        if (!isValidTargetStartTime(targetStartTime)) return null
        val parts = targetStartTime.trim().split(':')
        val th = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val tm = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val triggerMins = th * 60 + tm - 5
        // 严格限定 07:00–21:50 开抢窗口
        if (triggerMins < 7 * 60 || triggerMins > 21 * 60 + 50) return null

        val cal = Calendar.getInstance().apply {
            timeInMillis = serverNowMs
            set(Calendar.HOUR_OF_DAY, triggerMins / 60)
            set(Calendar.MINUTE, triggerMins % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        for (offset in 0..7) {
            val candidate = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            if (candidate.timeInMillis <= serverNowMs + 5_000L) continue
            if (repeatWeekdays.isEmpty()) {
                return candidate.timeInMillis
            }
            val cw = candidate.get(Calendar.DAY_OF_WEEK).let { if (it == Calendar.SUNDAY) 7 else it - 1 }
            if (cw in repeatWeekdays) return candidate.timeInMillis
        }
        return null
    }

    fun parseTimeMs(raw: String): Long? {
        val t = raw.trim()
        if (t.isBlank()) return null
        val patterns = listOf("yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm")
        for (p in patterns) {
            val parsed = runCatching { SimpleDateFormat(p, Locale.CHINA).parse(t)?.time }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun buildIntent(context: Context, kind: String, bookingId: String, label: String): Intent =
        Intent(context, LibraryAlarmReceiver::class.java).apply {
            action = ACTION_LIB_ALARM
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_BOOKING_ID, bookingId)
            putExtra(EXTRA_LABEL, label)
        }

    private fun scheduleExactOrIdle(context: Context, requestCode: Int, triggerAtMs: Long, intent: Intent) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        }
    }

    internal fun notify(context: Context, title: String, content: String, id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "图书馆预约提醒", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(id, n) }
    }

    internal fun handleAutoCancel(context: Context, bookingId: String, label: String, onDone: () -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = (context.applicationContext as? com.fengkao.timetable.TimetableApp)?.container?.library
                    ?: LibraryClient(context)
                val res = client.fetchMyBookings()
                if (res is LibResult.Ok) {
                    val target = res.data.first.firstOrNull { it.id == bookingId }
                    if (target != null && target.status.trim() == "1") {
                        val cRes = client.cancelSeat(bookingId)
                        val msg = when (cRes) {
                            is LibResult.Ok -> "为避免违约，已自动取消「$label」"
                            is LibResult.NeedLogin -> "自动取消失败：智慧空间登录已失效"
                            is LibResult.Fail -> "自动取消失败：${cRes.message}"
                        }
                        notify(context, "图书馆防违约保护", msg, bookingId.hashCode())
                    }
                }
            } finally {
                onDone()
            }
        }
    }

    internal fun handleAutoBook(
        context: Context,
        planId: String,
        fallbackRegionId: Int,
        fallbackLabel: String,
        onDone: () -> Unit,
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = (context.applicationContext as? com.fengkao.timetable.TimetableApp)?.container?.library
                    ?: LibraryClient(context)
                val initialCfg = loadConfig(context)
                val plan = initialCfg.plans.firstOrNull { it.id == planId }
                    ?.takeIf { it.enabled && it.regionId > 0 }
                    ?: if (planId.isBlank() && fallbackRegionId > 0) {
                        SeatAutoPlan(
                            id = "",
                            label = fallbackLabel.ifBlank { "定时抢座" },
                            targetStartTime = "08:00",
                            regionId = fallbackRegionId,
                            regionName = "区域 $fallbackRegionId",
                        )
                    } else {
                        return@launch
                    }

                fun finishWithRecord(resultText: String, disableIfOnce: Boolean) {
                    if (plan.id.isBlank()) return
                    val latestCfg = loadConfig(context)
                    val at = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(client.serverNowMs()))
                    val updatedPlans = latestCfg.plans.map { p ->
                        if (p.id != plan.id) p
                        else p.copy(
                            lastRunAt = at,
                            lastRunResult = resultText,
                            enabled = if (disableIfOnce && p.repeatWeekdays.isEmpty()) false else p.enabled,
                        )
                    }
                    saveConfig(context, latestCfg.copy(plans = updatedPlans), client.serverTimeOffsetMs)
                }

                if (!client.hasWsSession()) {
                    finishWithRecord("未登录智慧空间", disableIfOnce = false)
                    notify(context, "预约助手未执行", "「${plan.label}」：请先登录智慧空间账号", plan.regionId)
                    return@launch
                }

                val seatRule = (client.fetchSeatRule() as? LibResult.Ok)?.data ?: WsSeatRule()
                val myRes = client.fetchMyBookings()
                if (myRes is LibResult.NeedLogin) {
                    finishWithRecord("登录已失效，请重新登录", disableIfOnce = false)
                    notify(context, "预约助手需登录", myRes.message, plan.regionId + 2)
                    return@launch
                }
                if (myRes is LibResult.Ok) {
                    val existing = myRes.data.first.firstOrNull {
                        LibraryClient.isBookingInActiveWindow(it, client.serverNowMs(), seatRule.signInAfterStartMin)
                    }
                    if (existing != null) {
                        val whatText = existing.what.ifBlank { "进行中座位" }
                        finishWithRecord("已有有效预约（$whatText），已跳过", disableIfOnce = true)
                        notify(context, "预约助手已跳过", "「${plan.label}」检测到已有有效预约「$whatText」，本次跳过", plan.regionId + 4)
                        return@launch
                    }
                }

                var lastErr = "无法获取可约时段"
                for (attempt in 1..3) {
                    val defRes = client.fetchDefaultTime(plan.regionId)
                    if (defRes is LibResult.NeedLogin) {
                        finishWithRecord("登录已失效，请重新登录", disableIfOnce = false)
                        notify(context, "预约助手需登录", defRes.message, plan.regionId + 2)
                        return@launch
                    }
                    val resolved = LibraryClient.resolveServerBookingRange((defRes as? LibResult.Ok)?.data)
                    val attemptRes: LibResult<String> = if (plan.preferredSeatId > 0) {
                        val prefRes = client.bookSeat(plan.preferredSeatId, resolved.startDateTime, resolved.endDateTime)
                        when (prefRes) {
                            is LibResult.Ok, is LibResult.NeedLogin -> prefRes
                            is LibResult.Fail -> client.randomSeat(
                                plan.regionId,
                                resolved.startDateTime,
                                resolved.endDateTime,
                                plan.layerId,
                            )
                        }
                    } else {
                        client.randomSeat(plan.regionId, resolved.startDateTime, resolved.endDateTime, plan.layerId)
                    }

                    when (attemptRes) {
                        is LibResult.Ok -> {
                            val check = client.fetchMyBookings()
                            val booked = (check as? LibResult.Ok)?.data?.first?.firstOrNull()
                            if (booked != null) {
                                // 约到座位后自动联动防违约退座与提醒闹钟
                                scheduleForBooking(context, booked, client.serverTimeOffsetMs)
                            }
                            val seatDesc = booked?.what?.takeIf { it.isNotBlank() } ?: plan.regionName
                            finishWithRecord("已约到 $seatDesc", disableIfOnce = true)
                            notify(
                                context,
                                "预约助手成功",
                                "「${plan.label}」已约到：$seatDesc（已同步提醒与防违约退座）",
                                plan.regionId + 1,
                            )
                            return@launch
                        }
                        is LibResult.NeedLogin -> {
                            finishWithRecord("登录已失效，请重新登录", disableIfOnce = false)
                            notify(context, "预约助手需登录", attemptRes.message, plan.regionId + 2)
                            return@launch
                        }
                        is LibResult.Fail -> {
                            lastErr = attemptRes.message
                            if (attempt < 3) delay(10_000L)
                        }
                    }
                }

                finishWithRecord("失败：${lastErr.take(40)}", disableIfOnce = true)
                notify(context, "预约助手失败", "「${plan.label}」已重试 3 次仍未约到：$lastErr", plan.regionId + 3)
            } finally {
                onDone()
            }
        }
    }
}

/** 图书馆提醒 / 自动退座 / 定时预约广播接收器 */
class LibraryAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> {
                LibraryAutomation.reschedulePlans(context)
            }
            LibraryAutomation.ACTION_LIB_ALARM -> {
                val kind = intent.getStringExtra("kind").orEmpty()
                val label = intent.getStringExtra("label").orEmpty()
                val bookingId = intent.getStringExtra("booking_id").orEmpty()
                when (kind) {
                    "start_remind" -> LibraryAutomation.notify(context, "图书馆签到提醒", label, bookingId.hashCode() + 1)
                    "end_remind" -> LibraryAutomation.notify(context, "图书馆结束提醒", label, bookingId.hashCode() + 2)
                    "auto_cancel" -> {
                        val pending = goAsync()
                        LibraryAutomation.handleAutoCancel(context, bookingId, label) { pending.finish() }
                    }
                    "auto_book" -> {
                        val regionId = intent.getIntExtra("region_id", 0)
                        val planId = intent.getStringExtra("plan_id").orEmpty()
                        val pending = goAsync()
                        LibraryAutomation.handleAutoBook(context, planId, regionId, label) { pending.finish() }
                    }
                }
            }
        }
    }
}
