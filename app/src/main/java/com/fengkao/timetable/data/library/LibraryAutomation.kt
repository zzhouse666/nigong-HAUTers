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
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 预约助手定时计划 */
data class SeatAutoPlan(
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    val label: String,
    /** 0=每天，1..7=周一..周日 */
    val weekday: Int,
    /** 触发时间（HH:mm），限制在 07:30–22:00 */
    val triggerTime: String,
    val regionId: Int,
    val regionName: String,
    val durationHours: Int = 2,
)

/** 图书馆提醒与自动退座本地配置 */
data class LibraryAutoConfig(
    val remindBeforeStartMin: Int = 10,
    val remindBeforeEndMin: Int = 10,
    /** 违约前自动退座阈值：0=关闭，5/10/30=违约前 N 分钟自动取消 */
    val autoCancelBeforeMin: Int = 0,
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
    private const val EXTRA_DURATION_HOURS = "duration_hours"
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
                    add(
                        SeatAutoPlan(
                            id = p.optString("id").ifBlank { UUID.randomUUID().toString() },
                            enabled = p.optBoolean("enabled", true),
                            label = p.optString("label"),
                            weekday = p.optInt("weekday", 0),
                            triggerTime = p.optString("triggerTime").ifBlank { "08:00" },
                            regionId = p.optInt("regionId", 0),
                            regionName = p.optString("regionName"),
                            durationHours = p.optInt("durationHours", 2).coerceIn(1, 6),
                        ),
                    )
                }
            }
            LibraryAutoConfig(
                remindBeforeStartMin = o.optInt("remindBeforeStartMin", 10),
                remindBeforeEndMin = o.optInt("remindBeforeEndMin", 10),
                autoCancelBeforeMin = o.optInt("autoCancelBeforeMin", 0),
                plans = plans,
            )
        }.getOrDefault(LibraryAutoConfig())
    }

    fun saveConfig(context: Context, config: LibraryAutoConfig) {
        val arr = JSONArray()
        config.plans.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("enabled", p.enabled)
                    .put("label", p.label)
                    .put("weekday", p.weekday)
                    .put("triggerTime", p.triggerTime)
                    .put("regionId", p.regionId)
                    .put("regionName", p.regionName)
                    .put("durationHours", p.durationHours),
            )
        }
        val root = JSONObject()
            .put("remindBeforeStartMin", config.remindBeforeStartMin)
            .put("remindBeforeEndMin", config.remindBeforeEndMin)
            .put("autoCancelBeforeMin", config.autoCancelBeforeMin)
            .put("plans", arr)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, root.toString())
            .apply()
        reschedulePlans(context)
    }

    /** 为一条进行中的座位预约挂载开始/结束提醒与防违约自动取消闹钟 */
    fun scheduleForBooking(context: Context, booking: WsBooking) {
        if (booking.isRoom || booking.id.isBlank()) return
        val cfg = loadConfig(context)
        val startMs = parseTimeMs(booking.start)
        val endMs = parseTimeMs(booking.end)
        val now = System.currentTimeMillis()
        val reqBase = booking.id.hashCode() and 0x0FFF

        if (cfg.remindBeforeStartMin > 0 && startMs != null) {
            val trigger = startMs - cfg.remindBeforeStartMin * 60_000L
            if (trigger > now + 5_000L) {
                scheduleExactOrIdle(
                    context,
                    requestCode = 40_000 + reqBase,
                    triggerAtMs = trigger,
                    intent = buildIntent(context, KIND_START_REMIND, booking.id, "${booking.what} 即将开始，记得签到"),
                )
            }
        }
        if (cfg.remindBeforeEndMin > 0 && endMs != null) {
            val trigger = endMs - cfg.remindBeforeEndMin * 60_000L
            if (trigger > now + 5_000L) {
                scheduleExactOrIdle(
                    context,
                    requestCode = 45_000 + reqBase,
                    triggerAtMs = trigger,
                    intent = buildIntent(context, KIND_END_REMIND, booking.id, "${booking.what} 即将结束，如需续约请及时操作"),
                )
            }
        }
        if (cfg.autoCancelBeforeMin > 0 && startMs != null && booking.status.trim() == "1") {
            // 智慧空间常见签到窗口为开始后 15 分钟内，保守以开始时刻 + 15 分钟作为违约参照线
            val violationAt = startMs + 15 * 60_000L
            val trigger = violationAt - cfg.autoCancelBeforeMin * 60_000L
            if (trigger > now + 5_000L) {
                scheduleExactOrIdle(
                    context,
                    requestCode = 50_000 + reqBase,
                    triggerAtMs = trigger,
                    intent = buildIntent(context, KIND_AUTO_CANCEL, booking.id, booking.what),
                )
            }
        }
    }

    /** 重新排期全部定时预约助手计划（限制在 07:30–22:00） */
    fun reschedulePlans(context: Context) {
        val cfg = loadConfig(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        cfg.plans.forEach { plan ->
            val reqCode = 60_000 + (plan.id.hashCode() and 0x1FFF)
            val intent = buildIntent(context, KIND_AUTO_BOOK, "", plan.label).apply {
                putExtra(EXTRA_REGION_ID, plan.regionId)
                putExtra(EXTRA_DURATION_HOURS, plan.durationHours)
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
            val next = nextTriggerMs(plan.weekday, plan.triggerTime) ?: return@forEach
            scheduleExactOrIdle(context, reqCode, next, intent)
        }
    }

    private fun nextTriggerMs(weekday: Int, hhmm: String): Long? {
        val parts = hhmm.split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val mins = h * 60 + m
        // 严格限定 07:30–22:00 开馆窗口
        if (mins < 7 * 60 + 30 || mins > 22 * 60) return null

        val cal = Calendar.getInstance()
        val nowMs = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, h)
        cal.set(Calendar.MINUTE, m)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        for (offset in 0..7) {
            val candidate = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            if (candidate.timeInMillis <= nowMs + 10_000L) continue
            val cw = candidate.get(Calendar.DAY_OF_WEEK).let { if (it == Calendar.SUNDAY) 7 else it - 1 }
            if (weekday == 0 || cw == weekday) return candidate.timeInMillis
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

    internal fun handleAutoBook(context: Context, regionId: Int, durationHours: Int, label: String, onDone: () -> Unit) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val client = (context.applicationContext as? com.fengkao.timetable.TimetableApp)?.container?.library
                    ?: LibraryClient(context)
                if (!client.hasWsSession()) {
                    notify(context, "预约助手未执行", "「$label」：请先登录智慧空间账号", regionId)
                    return@launch
                }
                val defRes = client.fetchDefaultTime(regionId)
                if (defRes !is LibResult.Ok) {
                    notify(context, "预约助手未约到", "「$label」：无法获取默认时段", regionId)
                    return@launch
                }
                val resolved = LibraryClient.resolveBookingRange(defRes.data, region = null, dayOffset = 0)
                val startMs = parseTimeMs(resolved.startDateTime) ?: (System.currentTimeMillis() + 5 * 60_000L)
                val dayEndMs = parseTimeMs("${resolved.dateStr} 22:00:00") ?: (startMs + 2 * 3_600_000L)
                val endMs = minOf(startMs + durationHours * 3_600_000L, dayEndMs).coerceAtLeast(startMs + 30 * 60_000L)
                val startStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(startMs))
                val endStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date(endMs))
                val r = client.randomSeat(regionId, startStr, endStr)
                when (r) {
                    is LibResult.Ok -> {
                        // 回读「我的预约」验证真实约到的座位名，绝不伪造结果
                        val check = client.fetchMyBookings()
                        val seatDesc = (check as? LibResult.Ok)?.data?.first?.firstOrNull()?.what
                            ?.takeIf { it.isNotBlank() } ?: "请打开 App 查看具体座位"
                        notify(context, "预约助手成功", "「$label」已约到：$seatDesc（请按时签到）", regionId + 1)
                    }
                    is LibResult.NeedLogin -> notify(context, "预约助手需登录", r.message, regionId + 2)
                    is LibResult.Fail -> notify(context, "预约助手失败", "「$label」：${r.message}", regionId + 3)
                }
                reschedulePlans(context)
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
                        val hours = intent.getIntExtra("duration_hours", 2)
                        val pending = goAsync()
                        LibraryAutomation.handleAutoBook(context, regionId, hours, label) { pending.finish() }
                    }
                }
            }
        }
    }
}
