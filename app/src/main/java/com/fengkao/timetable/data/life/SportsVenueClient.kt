package com.fengkao.timetable.data.life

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
import com.fengkao.timetable.TimetableApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** 场馆预设（与超星预约后台一致） */
data class VenuePresetItem(
    val name: String,
    val itemId: Long,
    val reserveId: Long = SportsVenueClient.DEFAULT_RESERVE_ID,
    val reserveIdEnc: String = SportsVenueClient.DEFAULT_RESERVE_ID_ENC,
    val fidEnc: String = SportsVenueClient.DEFAULT_FID_ENC,
)

/** 从分享链接解析出的场馆参数 */
data class VenueParsedLink(
    val itemId: Long,
    val reserveId: Long,
    val reserveIdEnc: String,
    val fidEnc: String,
    val date: String,
)

/** 单个可预约时段（含余量） */
data class VenueSlotRow(
    val intervalId: Long,
    val start: String,
    val end: String,
    val alias: String,
    val capacity: Int,
    val booked: Int,
) {
    /** 余量；容量未知返回 -1（界面不拿 0 冒充约满） */
    val remaining: Int get() = if (capacity <= 0) -1 else (capacity - booked).coerceAtLeast(0)
    val full: Boolean get() = remaining == 0
    val unknown: Boolean get() = remaining < 0
}

/** 场地详情与当日时段汇总 */
data class VenueSchedule(
    val name: String,
    val maxUser: Int,
    val advanceDays: Int,
    val advanceTime: String,
    val dateStr: String,
    val rows: List<VenueSlotRow>,
) {
    val openCount: Int get() = rows.count { it.remaining > 0 }
}

sealed interface VenueResult<out T> {
    data class Ok<T>(val value: T) : VenueResult<T>
    data class Fail(val message: String) : VenueResult<Nothing>
}

/** 我的体育场馆预约记录（来自超星 reservepc/user/histroy 原生接口） */
data class VenueBookingItem(
    val id: Long,
    val itemId: Long,
    val itemName: String,
    val startMs: Long,
    val endMs: Long,
    val timeText: String,
    val status: Int,
    val violation: Int,
    val aprvStatusTypeId: Int,
    val reserveNum: Int,
    val remark: String,
) {
    /** 与超星官方前端 mineCancelShow 逻辑一致：待使用、未违约且审批未驳回允许取消 */
    val canCancel: Boolean
        get() = status == 0 && violation == -1 && aprvStatusTypeId != -1

    val statusLabel: String
        get() = when {
            status == 7 -> "已取消"
            violation != -1 && violation != 0 -> "已违约"
            aprvStatusTypeId == 1 -> "待审批"
            aprvStatusTypeId == -1 -> "审批未通过"
            status == 0 -> "待使用"
            status == 1 -> "使用中 / 已签到"
            status == 2 || status == 3 || status == 6 -> "已完成"
            else -> "状态 $status"
        }
}

/**
 * 体育场馆预约客户端（复用学习通 passport2 Cookie）。
 *
 * 注意：接口根路径为 `https://office.chaoxing.com/data/apps/reserve/`（不要加 `/front`）。
 * 余量 = 容量 - 已约人数；读不出容量时标为「未知」，绝不假装约满。
 */
class SportsVenueClient(private val context: Context) {

    companion object {
        const val DEFAULT_RESERVE_ID = 11781L
        const val DEFAULT_RESERVE_ID_ENC = "a8ec80d7bea88bdb"
        const val DEFAULT_FID_ENC = "eec1ce5d85da99f1"
        const val BASE = "https://office.chaoxing.com/data/apps/reserve/"
        const val REFERER = "https://office.chaoxing.com/front/third/apps/reserve/item/reserve"
        const val PC_HISTROY_URL = "https://office.chaoxing.com/data/apps/reservepc/user/histroy"
        const val PC_REFERER = "https://office.chaoxing.com/front/web/apps/reservepc/index"
        const val ITEM_PINGPONG = 17463L
        const val ITEM_BADMINTON = 17464L

        val PRESETS = listOf(
            VenuePresetItem("乒乓球馆", ITEM_PINGPONG),
            VenuePresetItem("羽毛球馆", ITEM_BADMINTON),
        )

        fun dateOf(ms: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(ms))

        /** 星期几：1=周一 … 7=周日（与 commonIntervalMap 的键一致） */
        fun weekdayOf(ms: Long): Int {
            val cal = Calendar.getInstance()
            cal.timeInMillis = ms
            val d = cal.get(Calendar.DAY_OF_WEEK)
            return if (d == Calendar.SUNDAY) 7 else d - 1
        }

        /** 解析超星场馆分享链接，认不出直接返回 null，避免误提交到别的场地 */
        fun parseShareLink(url: String): VenueParsedLink? {
            val raw = url.trim()
            if (raw.isEmpty()) return null
            val query = raw.substringAfter('?', "")
            if (query.isEmpty()) return null
            val map = HashMap<String, String>()
            query.split('&').forEach { kv ->
                if (kv.isEmpty()) return@forEach
                val k = kv.substringBefore('=').trim()
                val v = kv.substringAfter('=', "").trim()
                if (k.isNotEmpty()) map[k] = v
            }
            val item = (map["itemId"] ?: map["id"])?.toLongOrNull() ?: return null
            if (item <= 0L) return null
            val reserve = map["reserveId"]?.toLongOrNull() ?: DEFAULT_RESERVE_ID
            val rEnc = map["reserveIdEnc"].orEmpty().ifBlank { DEFAULT_RESERVE_ID_ENC }
            val fEnc = map["fidEnc"].orEmpty().ifBlank { DEFAULT_FID_ENC }
            val date = (map["date"] ?: map["day"] ?: "")
                .takeIf { it.matches(Regex("""\d{4}-\d{2}-\d{2}""")) }
                .orEmpty()
            return VenueParsedLink(item, reserve, rEnc, fEnc, date)
        }

        /** 失败原因对应的可执行建议 */
        fun adviceFor(msg: String): String = when {
            msg.contains("登录") || msg.contains("失效") -> "请先在「我的 → 学习通账号」重新登录后再试"
            msg.contains("上限") || msg.contains("限制") -> "今天可能已达预约上限，建议换一天再看"
            msg.contains("黑名单") -> "账号被限制预约，请联系场馆管理员处理"
            msg.contains("满") || msg.contains("已约") -> "可以换个时段，或等他人取消后刷新"
            else -> "稍后再试；若持续失败，可前往学习通原页面预约"
        }
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun cookieHeader(): String {
        val app = context.applicationContext as? TimetableApp ?: return ""
        return app.container.xuexitong.cookieHeaderFor(BASE)
    }

    fun hasXuexitongSession(): Boolean {
        val app = context.applicationContext as? TimetableApp ?: return false
        return app.container.xuexitong.hasSession() || cookieHeader().isNotBlank()
    }

    fun savedXuexitongPhone(): String {
        val app = context.applicationContext as? TimetableApp ?: return ""
        return app.container.xuexitong.phone()
    }

    suspend fun loginXuexitong(phone: String, password: String): Result<Unit> {
        val app = context.applicationContext as? TimetableApp
            ?: return Result.failure(IllegalStateException("应用未就绪"))
        return app.container.xuexitong.login(phone, password)
    }

    private suspend fun ensureCookieWithAutoRelogin(): String {
        val app = context.applicationContext as? TimetableApp ?: return ""
        val repo = app.container.xuexitong
        val ck = repo.cookieHeaderFor(BASE)
        if (ck.isNotBlank()) return ck
        if (repo.hasSession() && repo.reloginIfSaved()) {
            return repo.cookieHeaderFor(BASE)
        }
        return ""
    }

    private suspend fun get(path: String, params: Map<String, String>): VenueResult<String> {
        var ck = ensureCookieWithAutoRelogin()
        if (ck.isBlank()) {
            return VenueResult.Fail("尚未登录学习通，请直接在上方输入学习通手机号与密码登录")
        }
        val sb = StringBuilder(BASE).append(path).append('?')
        params.forEach { (k, v) ->
            sb.append(URLEncoder.encode(k, "UTF-8")).append('=')
                .append(URLEncoder.encode(v, "UTF-8")).append('&')
        }
        val url = sb.toString()

        fun executeOnce(cookie: String): VenueResult<String> {
            val req = Request.Builder()
                .url(url)
                .header("Cookie", cookie)
                .header("Referer", REFERER)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile")
                .header("X-Requested-With", "XMLHttpRequest")
                .get()
                .build()
            return runCatching {
                http.newCall(req).execute().use { r ->
                    val body = r.body?.string().orEmpty()
                    if (!r.isSuccessful) {
                        VenueResult.Fail("服务器返回 HTTP ${r.code}")
                    } else if (!body.trimStart().startsWith("{")) {
                        VenueResult.Fail("未拿到场馆数据（可能登录态已过期，返回了网页）")
                    } else {
                        val o = runCatching { JSONObject(body) }.getOrNull()
                        if (o != null && !o.optBoolean("success", true)) {
                            val msg = o.optString("msg").ifBlank { "服务器拒绝了这次请求" }
                            if (msg.contains("登录") || msg.contains("失效")) {
                                VenueResult.Fail("学习通登录态已失效（$msg），请重新登录")
                            } else {
                                VenueResult.Fail(msg)
                            }
                        } else {
                            VenueResult.Ok(body)
                        }
                    }
                }
            }.getOrElse { e ->
                VenueResult.Fail("连接场馆服务失败：${e.message ?: "网络异常"}")
            }
        }

        val first = executeOnce(ck)
        if (first is VenueResult.Fail &&
            (first.message.contains("过期") || first.message.contains("失效") || first.message.contains("登录"))
        ) {
            val app = context.applicationContext as? TimetableApp
            if (app?.container?.xuexitong?.reloginIfSaved() == true) {
                ck = app.container.xuexitong.cookieHeaderFor(BASE)
                if (ck.isNotBlank()) return executeOnce(ck)
            }
        }
        return first
    }

    /** 查询指定场地与日期的详情、时段与余量 */
    suspend fun loadSchedule(venue: VenuePresetItem, dateMs: Long): VenueResult<VenueSchedule> =
        withContext(Dispatchers.IO) {
            val day = dateOf(dateMs)
            val detailRes = get(
                "item/detail",
                mapOf(
                    "id" to venue.itemId.toString(),
                    "reserveIdEnc" to venue.reserveIdEnc,
                    "fidEnc" to venue.fidEnc,
                ),
            )
            if (detailRes is VenueResult.Fail) return@withContext detailRes
            val detailJson = runCatching {
                val root = JSONObject((detailRes as VenueResult.Ok).value)
                root.getJSONObject("data").getJSONObject("reserveItemData")
            }.getOrElse {
                return@withContext VenueResult.Fail("场地详情格式异常：${it.message ?: "无法解析"}")
            }

            val intervalRes = get(
                "item/setting",
                mapOf(
                    "reserveId" to venue.reserveId.toString(),
                    "itemId" to venue.itemId.toString(),
                    "fidEnc" to venue.fidEnc,
                ),
            )
            if (intervalRes is VenueResult.Fail) return@withContext intervalRes
            val slots = runCatching {
                val map = JSONObject((intervalRes as VenueResult.Ok).value)
                    .getJSONObject("data")
                    .optJSONObject("commonIntervalMap")
                    ?: JSONObject()
                val arr = map.optJSONArray(weekdayOf(dateMs).toString()) ?: JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optLong("id", 0L)
                        val st = o.optString("startTime")
                        val et = o.optString("endTime")
                        if (id <= 0L || st.isBlank() || et.isBlank()) continue
                        add(
                            VenueSlotRow(
                                intervalId = id,
                                start = st,
                                end = et,
                                alias = o.optString("timeAlias"),
                                capacity = o.optString("userNum").toIntOrNull() ?: 0,
                                booked = 0,
                            ),
                        )
                    }
                }
            }.getOrElse {
                return@withContext VenueResult.Fail("时段表格式异常：${it.message ?: "无法解析"}")
            }

            val bookedRes = get(
                "item/user/list",
                mapOf(
                    "reserveId" to venue.reserveId.toString(),
                    "itemId" to venue.itemId.toString(),
                    "fidEnc" to venue.fidEnc,
                    "startTime" to day,
                    "endTime" to day,
                ),
            )
            if (bookedRes is VenueResult.Fail) return@withContext bookedRes
            val bookedMap = runCatching {
                val list = JSONObject((bookedRes as VenueResult.Ok).value)
                    .getJSONObject("data")
                    .optJSONArray("reserveUserList")
                    ?: JSONArray()
                val out = HashMap<Long, Int>()
                for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val id = o.optLong("reserveIntervalId", 0L)
                    if (id <= 0L) continue
                    val n = o.optInt("reserveNum", 1).coerceAtLeast(1)
                    out[id] = (out[id] ?: 0) + n
                }
                out
            }.getOrElse {
                return@withContext VenueResult.Fail("预约记录格式异常：${it.message ?: "无法解析"}")
            }

            val merged = slots.map { s -> s.copy(booked = bookedMap[s.intervalId] ?: 0) }
            VenueResult.Ok(
                VenueSchedule(
                    name = detailJson.optString("name").ifBlank { venue.name },
                    maxUser = detailJson.optInt("maxUserNum", 0),
                    advanceDays = detailJson.optInt("advanceDays", 0),
                    advanceTime = detailJson.optString("advanceTime"),
                    dateStr = day,
                    rows = merged,
                ),
            )
        }

    /** 提交预约（仅在用户主动开启安全开关并二次确认后调用；遇到过期自动静默重登学习通重试一次） */
    suspend fun submit(venue: VenuePresetItem, slot: VenueSlotRow, dateMs: Long): VenueResult<String> =
        withContext(Dispatchers.IO) {
            var ck = ensureCookieWithAutoRelogin()
            if (ck.isBlank()) {
                return@withContext VenueResult.Fail("尚未登录学习通，请先在上方登录学习通账号后再预约")
            }
            val day = dateOf(dateMs)
            val users = JSONArray().put(
                JSONObject().apply {
                    put("itemId", venue.itemId)
                    put("starttime", "$day ${slot.start}")
                    put("endtime", "$day ${slot.end}")
                    put("today", day == dateOf(System.currentTimeMillis()))
                },
            )
            val body = FormBody.Builder()
                .add("itemId", venue.itemId.toString())
                .add("reserveId", venue.reserveId.toString())
                .add("reserveUsers", users.toString())
                .add("token", "")
                .add("reserveNum", "1")
                .add("cycleType", "0")
                .add("startDate", day)
                .add("endDate", day)
                .add("fidEnc", venue.fidEnc)
                .add("ua", "thirdParty")
                .add("backStep", "1")
                .add("wfwEngineEnc", "")
                .build()

            fun submitOnce(cookie: String): VenueResult<String> {
                val req = Request.Builder()
                    .url(BASE + "multiple/submit")
                    .header("Cookie", cookie)
                    .header("Referer", REFERER)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(body)
                    .build()
                return runCatching {
                    http.newCall(req).execute().use { r ->
                        val text = r.body?.string().orEmpty()
                        val json = runCatching { JSONObject(text) }.getOrNull()
                        when {
                            json == null -> VenueResult.Fail("返回非 JSON（HTTP ${r.code}），可能登录态失效")
                            json.optBoolean("success") -> VenueResult.Ok(json.optString("msg").ifBlank { "预约提交成功" })
                            else -> VenueResult.Fail(json.optString("msg").ifBlank { "服务器未同意本次预约" })
                        }
                    }
                }.getOrElse { e ->
                    VenueResult.Fail("提交失败：${e.message ?: "网络异常"}")
                }
            }

            val first = submitOnce(ck)
            if (first is VenueResult.Fail &&
                (first.message.contains("失效") || first.message.contains("登录") || first.message.contains("非 JSON"))
            ) {
                val app = context.applicationContext as? TimetableApp
                if (app?.container?.xuexitong?.reloginIfSaved() == true) {
                    ck = app.container.xuexitong.cookieHeaderFor(BASE)
                    if (ck.isNotBlank()) return@withContext submitOnce(ck)
                }
            }
            first
        }

    /** 查询当前学习通账号在该场馆预约应用下的纯原生「我的预约」列表 */
    suspend fun loadMyBookings(venue: VenuePresetItem): VenueResult<List<VenueBookingItem>> =
        withContext(Dispatchers.IO) {
            var ck = ensureCookieWithAutoRelogin()
            if (ck.isBlank()) {
                return@withContext VenueResult.Fail("尚未登录学习通，请先登录学习通账号后再查看预约")
            }
            val referer = "$PC_REFERER?reserveId=${venue.reserveId}&fidEnc=${venue.fidEnc}"
            val url = "$PC_HISTROY_URL?reserveId=${venue.reserveId}&fidEnc=${URLEncoder.encode(venue.fidEnc, "UTF-8")}&pageNum=1&pageSize=20"

            fun parseBookingTime(o: JSONObject): Triple<Long, Long, String> {
                val startMs = o.optLong("starttime", 0L).takeIf { it > 0L }
                    ?: o.optLong("startTime", 0L).takeIf { it > 0L } ?: 0L
                val endMs = o.optLong("endtime", 0L).takeIf { it > 0L }
                    ?: o.optLong("endTime", 0L).takeIf { it > 0L } ?: 0L
                if (startMs > 0L && endMs > 0L) {
                    val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                    val fullFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
                    val hmFmt = SimpleDateFormat("HH:mm", Locale.CHINA)
                    val mdHmFmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                    val sDate = Date(startMs)
                    val eDate = Date(endMs)
                    val text = if (dayFmt.format(sDate) == dayFmt.format(eDate)) {
                        "${fullFmt.format(sDate)} - ${hmFmt.format(eDate)}"
                    } else {
                        "${fullFmt.format(sDate)} - ${mdHmFmt.format(eDate)}"
                    }
                    return Triple(startMs, endMs, text)
                }
                val sStr = o.optString("starttime").ifBlank { o.optString("startTime") }.trim()
                val eStr = o.optString("endtime").ifBlank { o.optString("endTime") }.trim()
                val text = listOf(sStr, eStr).filter { it.isNotBlank() }.joinToString(" - ")
                return Triple(0L, 0L, text)
            }

            fun executeOnce(cookie: String): VenueResult<List<VenueBookingItem>> {
                val req = Request.Builder()
                    .url(url)
                    .header("Cookie", cookie)
                    .header("Referer", referer)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .get()
                    .build()
                return runCatching {
                    http.newCall(req).execute().use { r ->
                        val body = r.body?.string().orEmpty()
                        if (!r.isSuccessful) {
                            return@use VenueResult.Fail("查询我的预约失败（HTTP ${r.code}）")
                        }
                        if (!body.trimStart().startsWith("{")) {
                            return@use VenueResult.Fail("未拿到预约列表数据（可能登录态已过期）")
                        }
                        val root = JSONObject(body)
                        if (!root.optBoolean("success", true)) {
                            val msg = root.optString("msg").ifBlank { "服务器拒绝了查询请求" }
                            return@use VenueResult.Fail(msg)
                        }
                        val rows = root.optJSONObject("data")?.optJSONArray("rows") ?: JSONArray()
                        val list = buildList {
                            for (i in 0 until rows.length()) {
                                val o = rows.optJSONObject(i) ?: continue
                                val id = o.optLong("id", 0L)
                                if (id <= 0L) continue
                                val (startMs, endMs, timeText) = parseBookingTime(o)
                                val itemId = o.optLong("itemId", 0L)
                                val fallbackName = PRESETS.firstOrNull { it.itemId == itemId }?.name
                                    ?: "场地 $itemId"
                                val itemName = o.optString("name").ifBlank { o.optString("itemName") }
                                    .trim().ifBlank { fallbackName }
                                add(
                                    VenueBookingItem(
                                        id = id,
                                        itemId = itemId,
                                        itemName = itemName,
                                        startMs = startMs,
                                        endMs = endMs,
                                        timeText = timeText.ifBlank { o.optString("today") },
                                        status = o.optInt("status", -1),
                                        violation = o.optInt("violation", -1),
                                        aprvStatusTypeId = o.optInt("aprvStatusTypeId", 0),
                                        reserveNum = o.optInt("reserveNum", 1).coerceAtLeast(1),
                                        remark = o.optString("remark").trim(),
                                    ),
                                )
                            }
                        }
                        val sorted = list.sortedWith(
                            compareByDescending<VenueBookingItem> { it.canCancel }
                                .thenBy { if (it.canCancel) it.startMs else -it.startMs },
                        )
                        VenueResult.Ok(sorted)
                    }
                }.getOrElse { e ->
                    VenueResult.Fail("连接预约列表服务失败：${e.message ?: "网络异常"}")
                }
            }

            val first = executeOnce(ck)
            if (first is VenueResult.Fail &&
                (first.message.contains("过期") || first.message.contains("失效") || first.message.contains("登录"))
            ) {
                val app = context.applicationContext as? TimetableApp
                if (app?.container?.xuexitong?.reloginIfSaved() == true) {
                    ck = app.container.xuexitong.cookieHeaderFor(BASE)
                    if (ck.isNotBlank()) return@withContext executeOnce(ck)
                }
            }
            first
        }

    /** 提交纯原生取消预约请求（POST data/apps/reserve/item/user/cancel） */
    suspend fun cancelBooking(venue: VenuePresetItem, bookingId: Long): VenueResult<String> =
        withContext(Dispatchers.IO) {
            var ck = ensureCookieWithAutoRelogin()
            if (ck.isBlank()) {
                return@withContext VenueResult.Fail("尚未登录学习通，请先登录后再取消预约")
            }
            val referer = "$PC_REFERER?reserveId=${venue.reserveId}&fidEnc=${venue.fidEnc}"
            val form = FormBody.Builder()
                .add("id", bookingId.toString())
                .add("allCancel", "0")
                .add("fidEnc", venue.fidEnc)
                .build()

            fun executeOnce(cookie: String): VenueResult<String> {
                val req = Request.Builder()
                    .url(BASE + "item/user/cancel")
                    .header("Cookie", cookie)
                    .header("Referer", referer)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Mobile")
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(form)
                    .build()
                return runCatching {
                    http.newCall(req).execute().use { r ->
                        val text = r.body?.string().orEmpty()
                        val json = runCatching { JSONObject(text) }.getOrNull()
                        when {
                            json == null -> VenueResult.Fail("取消返回非 JSON（HTTP ${r.code}），可能登录态失效")
                            json.optBoolean("success") -> VenueResult.Ok(json.optString("msg").ifBlank { "预约已取消" })
                            else -> VenueResult.Fail(json.optString("msg").ifBlank { "取消预约失败" })
                        }
                    }
                }.getOrElse { e ->
                    VenueResult.Fail("取消失败：${e.message ?: "网络异常"}")
                }
            }

            val first = executeOnce(ck)
            if (first is VenueResult.Fail &&
                (first.message.contains("失效") || first.message.contains("登录") || first.message.contains("非 JSON"))
            ) {
                val app = context.applicationContext as? TimetableApp
                if (app?.container?.xuexitong?.reloginIfSaved() == true) {
                    ck = app.container.xuexitong.cookieHeaderFor(BASE)
                    if (ck.isNotBlank()) return@withContext executeOnce(ck)
                }
            }
            first
        }
}

/** 场馆放号每周提醒计划（本地最多 8 条） */
data class VenueReminderPlan(
    val id: Long,
    val title: String,
    /** 空集表示每天；否则 1..7 对应周一..周日 */
    val days: Set<Int> = emptySet(),
    val hour: Int = 12,
    val minute: Int = 0,
    val leadSec: Int = DEFAULT_LEAD_SEC,
    val enabled: Boolean = true,
) {
    companion object {
        val LEAD_CHOICES = listOf(0, 10, 30, 60)
        const val DEFAULT_LEAD_SEC = 30
        const val MAX_PLANS = 8
        private val DAY_CHARS = listOf("", "一", "二", "三", "四", "五", "六", "日")

        fun daysLabel(days: Set<Int>): String =
            if (days.isEmpty() || days.size == 7) "每天"
            else days.sorted().joinToString("、") { "周${DAY_CHARS.getOrElse(it) { "?" }}" }

        fun clockText(hour: Int, minute: Int): String =
            String.format(Locale.ROOT, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

        fun leadText(sec: Int): String = if (sec <= 0) "准点" else "提前 $sec 秒"

        fun summary(plan: VenueReminderPlan): String =
            "${daysLabel(plan.days)} ${clockText(plan.hour, plan.minute)} 放号 · ${leadText(plan.leadSec)}"
    }

    fun nextFireMs(nowMs: Long = System.currentTimeMillis()): Long? {
        if (!enabled) return null
        val cal = Calendar.getInstance(TimeZone.getDefault())
        for (i in 0..8) {
            cal.timeInMillis = nowMs
            cal.add(Calendar.DAY_OF_YEAR, i)
            cal.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            cal.set(Calendar.MINUTE, minute.coerceIn(0, 59))
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val fire = cal.timeInMillis - leadSec * 1000L
            if (fire <= nowMs + 2_000L) continue
            val dow = cal.get(Calendar.DAY_OF_WEEK).let { if (it == Calendar.SUNDAY) 7 else it - 1 }
            if (days.isNotEmpty() && dow !in days) continue
            return fire
        }
        return null
    }
}

/** 场馆放号提醒调度器与本地存储 */
object VenueReminderScheduler {
    const val ACTION_VENUE_REMIND = "com.fengkao.timetable.VENUE_REMIND_TICK"
    private const val PREFS_NAME = "sports_venue_plans_v1"
    private const val KEY_PLANS = "plans_json"
    private const val CHANNEL_ID = "sports_venue_alerts"
    private const val EXTRA_PLAN_ID = "plan_id"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_CLOCK = "clock"

    fun loadPlans(context: Context): List<VenueReminderPlan> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PLANS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val daysArr = o.optJSONArray("days") ?: JSONArray()
                    val days = buildSet {
                        for (j in 0 until daysArr.length()) {
                            val d = daysArr.optInt(j, 0)
                            if (d in 1..7) add(d)
                        }
                    }
                    val rawLead = o.optInt("leadSec", VenueReminderPlan.DEFAULT_LEAD_SEC)
                    val lead = VenueReminderPlan.LEAD_CHOICES.minByOrNull { abs(it - rawLead) }
                        ?: VenueReminderPlan.DEFAULT_LEAD_SEC
                    add(
                        VenueReminderPlan(
                            id = o.optLong("id", i + 1L),
                            title = o.optString("title").trim().take(40).ifBlank { "场馆放号提醒" },
                            days = days,
                            hour = o.optInt("hour", 12).coerceIn(0, 23),
                            minute = o.optInt("minute", 0).coerceIn(0, 59),
                            leadSec = lead,
                            enabled = o.optBoolean("enabled", true),
                        ),
                    )
                }
            }.take(VenueReminderPlan.MAX_PLANS)
        }.getOrDefault(emptyList())
    }

    fun savePlans(context: Context, plans: List<VenueReminderPlan>) {
        val sanitized = plans.take(VenueReminderPlan.MAX_PLANS)
        val arr = JSONArray()
        sanitized.forEach { p ->
            val dArr = JSONArray()
            p.days.sorted().forEach { dArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title.trim().take(40))
                    .put("days", dArr)
                    .put("hour", p.hour.coerceIn(0, 23))
                    .put("minute", p.minute.coerceIn(0, 59))
                    .put("leadSec", p.leadSec)
                    .put("enabled", p.enabled),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PLANS, arr.toString())
            .apply()
        rescheduleAll(context)
    }

    fun rescheduleAll(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val plans = loadPlans(app)
        // 清理可能被删掉的计划闹钟
        val activeIds = plans.map { it.id }.toSet()
        for (slot in 1..VenueReminderPlan.MAX_PLANS) {
            if (slot.toLong() !in activeIds) {
                cancelAlarm(app, am, slot.toLong())
            }
        }
        plans.forEach { plan ->
            cancelAlarm(app, am, plan.id)
            val triggerAt = plan.nextFireMs() ?: return@forEach
            val intent = Intent(app, VenueReminderReceiver::class.java).apply {
                action = ACTION_VENUE_REMIND
                putExtra(EXTRA_PLAN_ID, plan.id)
                putExtra(EXTRA_TITLE, plan.title)
                putExtra(EXTRA_CLOCK, VenueReminderPlan.clockText(plan.hour, plan.minute))
            }
            val pi = PendingIntent.getBroadcast(
                app,
                requestCodeOf(plan.id),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
                }
            }
        }
    }

    private fun cancelAlarm(context: Context, am: AlarmManager, planId: Long) {
        val intent = Intent(context, VenueReminderReceiver::class.java).apply {
            action = ACTION_VENUE_REMIND
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCodeOf(planId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        am.cancel(pi)
    }

    private fun requestCodeOf(planId: Long): Int = 72_000 + (planId.hashCode() and 0x0FFF)

    internal fun notifyUser(context: Context, title: String, clock: String, id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "体育场馆放号提醒", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("场地预约要放号了")
            .setContentText("「$title」$clock 放号，点击打开泥工查看余量（名额以官方页面为准）")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(id, n) }
    }

    internal fun extrasOf(intent: Intent): Triple<Long, String, String> = Triple(
        intent.getLongExtra(EXTRA_PLAN_ID, 0L),
        intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "场馆放号提醒" },
        intent.getStringExtra(EXTRA_CLOCK).orEmpty().ifBlank { "12:00" },
    )
}

/** 体育场馆放号提醒广播接收器（开机/校时自动重排） */
class VenueReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            VenueReminderScheduler.rescheduleAll(app)
            return
        }
        if (action == VenueReminderScheduler.ACTION_VENUE_REMIND) {
            val (planId, title, clock) = VenueReminderScheduler.extrasOf(intent)
            VenueReminderScheduler.notifyUser(app, title, clock, 73_000 + (planId.toInt() and 0x0FFF))
            // 排好下一次周期提醒
            VenueReminderScheduler.rescheduleAll(app)
        }
    }
}
