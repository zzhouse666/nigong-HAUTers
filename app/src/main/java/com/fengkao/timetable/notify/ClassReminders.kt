package com.fengkao.timetable.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fengkao.timetable.MainActivity
import com.fengkao.timetable.R
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.data.local.ScheduleCache
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.model.CachedSchedule
import com.fengkao.timetable.widget.WidgetClicks
import com.fengkao.timetable.widget.WidgetCourse
import com.fengkao.timetable.widget.WidgetData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 课前提醒与通知栏常驻上课倒计时调度器：
 * - 课前提醒走 AlarmManager 精确闹钟（高优频道，含课程名、地点与节次）；
 * - 常驻上课倒计时走低打扰静默常驻通知（IMPORTANCE_LOW），显示当前剩余或下节距开课时间。
 */
object ClassReminders {

    const val CHANNEL_REMIND = "class_reminders"
    const val CHANNEL_COUNTDOWN = "class_ongoing_countdown"

    const val ACTION_REMIND_TICK = "com.fengkao.timetable.CLASS_REMIND_TICK"
    const val ACTION_COUNTDOWN_TICK = "com.fengkao.timetable.CLASS_COUNTDOWN_TICK"

    private const val EXTRA_COURSE_NAME = "course_name"
    private const val EXTRA_COURSE_PLACE = "course_place"
    private const val EXTRA_COURSE_TIME = "course_time"
    private const val EXTRA_COURSE_KEY = "course_key"

    private const val RC_REMIND_ALARM = 7401
    private const val RC_COUNTDOWN_ALARM = 7402
    private const val NOTIFY_ID_REMIND = 7411
    private const val NOTIFY_ID_COUNTDOWN = 7412

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rescheduleMutex = Mutex()
    private val HM = DateTimeFormatter.ofPattern("HH:mm")

    fun rescheduleSoon(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { reschedule(app) } }
    }

    suspend fun reschedule(context: Context) = rescheduleMutex.withLock {
        val app = context.applicationContext
        val container = (app as? TimetableApp)?.container
        val settings = runCatching { (container?.settings ?: SettingsStore(app)).first() }.getOrNull() ?: return@withLock
        val cache = container?.cache ?: ScheduleCache(app)
        val term = settings.currentTerm()
        val schedule = cache.loadForTermOrFallback(term)

        scheduleNextClassReminder(app, settings, schedule)
        updateOngoingCountdown(app, settings, schedule)
    }

    private fun scheduleNextClassReminder(
        context: Context,
        settings: AppSettings,
        schedule: CachedSchedule?,
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val cancelPi = PendingIntent.getBroadcast(
            context,
            RC_REMIND_ALARM,
            Intent(context, ClassReminderReceiver::class.java).setAction(ACTION_REMIND_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(cancelPi)

        if (!settings.classRemindEnabled || schedule == null || schedule.isEmpty()) return

        val nowDt = LocalDateTime.now()
        val pts = settings.periodTimes()
        val term = TermSpec(schedule.xnm, schedule.term)
        val termStart = settings.termStartFor(term)
        val leadMin = settings.classRemindMinutes.toLong()

        var nextCourse: WidgetCourse? = null
        var nextTriggerDt: LocalDateTime? = null
        var nextStartDt: LocalDateTime? = null

        for (dayOffset in 0L..7L) {
            val d = nowDt.toLocalDate().plusDays(dayOffset)
            val week = TermCalculator.weekOf(termStart, d)
            if (d.isBefore(termStart) || week !in 1..settings.termWeeks) continue
            val dayCourses = WidgetData.coursesOfDay(schedule, settings, pts, termStart, d, nowDt.toLocalDate(), nowDt.toLocalTime())
            for (c in dayCourses) {
                if (c.name in settings.classRemindMutedCourses) continue
                val startDt = LocalDateTime.of(d, c.start)
                val triggerDt = startDt.minusMinutes(leadMin)
                if (triggerDt.isAfter(nowDt.plusSeconds(5))) {
                    nextCourse = c
                    nextTriggerDt = triggerDt
                    nextStartDt = startDt
                    break
                }
            }
            if (nextCourse != null) break
        }

        val c = nextCourse ?: return
        val triggerMs = nextTriggerDt!!.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(context, ClassReminderReceiver::class.java).apply {
            action = ACTION_REMIND_TICK
            putExtra(EXTRA_COURSE_NAME, c.name)
            putExtra(EXTRA_COURSE_PLACE, c.place)
            putExtra(EXTRA_COURSE_TIME, "${c.start.format(HM)}-${c.end.format(HM)} · ${c.periodText}")
            putExtra(EXTRA_COURSE_KEY, c.key)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            RC_REMIND_ALARM,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        setExactOrFallback(am, triggerMs, pi)
        // 记录目标开课时间以免调试无凭据
        val _unused = nextStartDt
    }

    private fun updateOngoingCountdown(
        context: Context,
        settings: AppSettings,
        schedule: CachedSchedule?,
    ) {
        val nm = NotificationManagerCompat.from(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val tickPi = PendingIntent.getBroadcast(
            context,
            RC_COUNTDOWN_ALARM,
            Intent(context, ClassReminderReceiver::class.java).setAction(ACTION_COUNTDOWN_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am?.cancel(tickPi)

        if (!settings.ongoingCountdownEnabled) {
            nm.cancel(NOTIFY_ID_COUNTDOWN)
            return
        }
        if (!canNotify(context)) return
        ensureChannels(context)

        val nowDt = LocalDateTime.now()
        val today = nowDt.toLocalDate()
        val now = nowDt.toLocalTime()
        val pts = settings.periodTimes()

        val (title, text, nextTickDelayMin) = if (schedule == null || schedule.isEmpty()) {
            Triple("泥工 · 上课倒计时", "暂无课表数据，打开应用同步课表", 30L)
        } else {
            val term = TermSpec(schedule.xnm, schedule.term)
            val termStart = settings.termStartFor(term)
            val week = TermCalculator.weekOf(termStart, today)
            val inTerm = !today.isBefore(termStart) && week in 1..settings.termWeeks
            val todayCourses = if (inTerm) {
                WidgetData.coursesOfDay(schedule, settings, pts, termStart, today, today, now)
            } else {
                emptyList()
            }
            val current = todayCourses.firstOrNull { it.state == WidgetCourse.CURRENT }
            val upcoming = todayCourses.firstOrNull { it.state == WidgetCourse.UPCOMING }
            when {
                current != null -> {
                    val leftMin = Duration.between(now, current.end).toMinutes().coerceAtLeast(1)
                    val t = "正在上课：${current.name}"
                    val sub = "距下课还剩 $leftMin 分钟（${current.end.format(HM)} 下课）" +
                        if (current.place.isNotBlank()) " · ${current.place}" else ""
                    Triple(t, sub, 2L)
                }
                upcoming != null -> {
                    val waitMin = Duration.between(now, upcoming.start).toMinutes().coerceAtLeast(1)
                    val waitText = if (waitMin >= 60) "${waitMin / 60}小时${waitMin % 60}分后" else "${waitMin} 分钟后"
                    val t = "下节（${upcoming.start.format(HM)}）：${upcoming.name}"
                    val sub = "$waitText 上课（第${todayCourses.indexOf(upcoming) + 1}节）" +
                        if (upcoming.place.isNotBlank()) " · ${upcoming.place}" else ""
                    Triple(t, sub, if (waitMin <= 20) 2L else 10L)
                }
                !inTerm -> Triple("泥工 · 假期中", "当前不在教学周内", 60L)
                todayCourses.isEmpty() -> Triple("今日无课", "第${week}周 · 好好休息或去自习", 60L)
                else -> Triple("今日课程已上完", "第${week}周 · 共 ${todayCourses.size} 节已全部结束", 60L)
            }
        }

        val pi = PendingIntent.getActivity(
            context,
            7415,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_COUNTDOWN)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { nm.notify(NOTIFY_ID_COUNTDOWN, notification) }

        if (am != null) {
            val nextMs = System.currentTimeMillis() + nextTickDelayMin * 60_000L
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMs, tickPi) }
        }
    }

    internal fun fireClassReminder(context: Context, intent: Intent) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val name = intent.getStringExtra(EXTRA_COURSE_NAME)?.takeIf { it.isNotBlank() } ?: return
        val place = intent.getStringExtra(EXTRA_COURSE_PLACE).orEmpty()
        val time = intent.getStringExtra(EXTRA_COURSE_TIME).orEmpty()
        val key = intent.getStringExtra(EXTRA_COURSE_KEY).orEmpty()

        val clickIntent = Intent(context, MainActivity::class.java).apply {
            if (key.isNotBlank()) {
                action = WidgetClicks.ACTION_OPEN_COURSE
                putExtra(WidgetClicks.EXTRA_COURSE_KEY, key)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            7416,
            clickIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val body = listOf(time, place.takeIf { it.isNotBlank() }?.let { "地点：$it" })
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val n = NotificationCompat.Builder(context, CHANNEL_REMIND)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("即将上课：$name")
            .setContentText(body.ifBlank { "记得带好教材与校园卡准备上课" })
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFY_ID_REMIND, n) }
    }

    private fun setExactOrFallback(am: AlarmManager, triggerAtMs: Long, pi: PendingIntent) {
        runCatching {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
        }
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_REMIND, "课前上课提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "开课前按设定提前分钟数提醒"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_COUNTDOWN, "常驻上课倒计时", NotificationManager.IMPORTANCE_LOW).apply {
                description = "在通知栏静默显示今日下节课倒计时"
                setShowBadge(false)
            },
        )
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}

class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.action == ClassReminders.ACTION_REMIND_TICK) {
                    ClassReminders.fireClassReminder(app, intent)
                }
                ClassReminders.reschedule(app)
            } finally {
                pending.finish()
            }
        }
    }
}
