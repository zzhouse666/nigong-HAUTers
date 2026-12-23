package com.fengkao.timetable

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fengkao.timetable.data.ScheduleRepository
import com.fengkao.timetable.data.academic.CourseGrabManager
import com.fengkao.timetable.data.campusnet.CampusNetManager
import com.fengkao.timetable.data.life.CountdownStore
import com.fengkao.timetable.data.life.DormUtilityClient
import com.fengkao.timetable.data.local.LaunchSponsorTracker
import com.fengkao.timetable.data.local.ManualExamStore
import com.fengkao.timetable.data.local.ScheduleCache
import com.fengkao.timetable.data.local.CourseNoteStore
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.pickup.PickupGraph
import com.fengkao.timetable.data.pickup.model.Platform
import com.fengkao.timetable.data.pickup.model.PlatformError
import com.fengkao.timetable.data.pickup.platform.api.PickupLog
import com.fengkao.timetable.data.library.LibraryClient
import com.fengkao.timetable.data.network.WebVpnManager
import com.fengkao.timetable.data.xuexitong.XuexitongRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.time.Duration

/** 应用级手工依赖容器（不引入 Hilt，所有子系统统一从这里获取依赖） */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val settings = SettingsStore(appContext)
    val cache = ScheduleCache(appContext)
    val notes = CourseNoteStore(appContext)
    val repository = ScheduleRepository(appContext, settings, cache)
    val xuexitong = XuexitongRepository(appContext)
    /** 快递/身份码依赖图（内部懒加载，不拖慢冷启动） */
    val pickup: PickupGraph by lazy {
        PickupGraph.init(appContext)
        PickupGraph
    }
    /** 统一身份认证 + 校外 WebVPN 自动通道 */
    val webVpn = WebVpnManager(appContext, settings)
    /** 图书馆全套客户端（全应用单例，接入 WebVPN 与统一认证缓存） */
    val library = LibraryClient(appContext, webVpn)
    /** 校园网自动认证全局控制器 */
    val campusNet = CampusNetManager(appContext)
    /** 倒数日本地仓库（与桌面小部件共享） */
    val countdowns = CountdownStore(appContext)
    /** 手动新增考试本地仓库 */
    val manualExams = ManualExamStore(appContext)
    /** 守护式自动抢课引擎 */
    val courseGrab = CourseGrabManager(appContext, settings)
    /** 宿舍电费查询客户端 */
    val dormUtility = DormUtilityClient(appContext)
    // 展示本进程内最近的后台同步结果，不改变原任务或持久化结构。
    val backgroundSyncError = MutableStateFlow<String?>(null)
}

class TimetableApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.fengkao.timetable.util.AppLog.init(this)
        LaunchSponsorTracker.install(this)
        PickupGraph.init(this)
        container = AppContainer(this)
        container.campusNet.startMonitoring()
        SfKeepAliveScheduler.ensure(this)
        // 进程刚起来时把笔记提醒排上：闹钟被系统清掉（强停/重启）后也能恢复
        // 读的是几十条的小 JSON，仍放后台线程，避免拖慢冷启动首帧
        Thread {
            runCatching { com.fengkao.timetable.notify.NoteReminders.reschedule(this) }
            runCatching { com.fengkao.timetable.notify.ClassReminders.rescheduleSoon(this) }
            runCatching { com.fengkao.timetable.data.library.LibraryAutomation.reschedulePlans(this) }
            runCatching { com.fengkao.timetable.data.life.VenueReminderScheduler.rescheduleAll(this) }
        }.start()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // 深浅模式切换：玻璃底图按新配置重绘（进程存活时立即生效）
        com.fengkao.timetable.widget.WidgetUpdater.requestUpdateAll(this)
    }
}

/** 周期性后台同步：登录态有效时自动拉取最新课表并更新本地缓存 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? TimetableApp ?: return Result.failure()
        val container = app.container
        val s = runCatching { container.settings.first() }.getOrNull()
            ?: return Result.retry()
        if (!s.autoSync || s.account.isBlank() || s.passwordEnc.isBlank()) {
            return Result.success()
        }
        container.backgroundSyncError.value = null
        return when (val outcome = container.repository.sync()) {
            is ScheduleRepository.SyncOutcome.Success -> Result.success()
            is ScheduleRepository.SyncOutcome.Failure -> {
                container.backgroundSyncError.value = outcome.message
                if (runAttemptCount < 3) Result.retry() else Result.success()
            }
        }
    }
}

object SyncScheduler {
    const val WORK_NAME = "timetable_periodic_sync"
    const val PERIOD_HOURS = 6L

    fun ensure(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(Duration.ofHours(PERIOD_HOURS))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}

/** 顺丰 MIMP 会话定时保活 Worker（每 15 分钟轻量探活并持久化服务端轮换的 sessionId） */
class SfKeepAliveWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val keepGoing = SfKeepAliveScheduler.runKeepAlive(applicationContext, source = "Worker")
        if (keepGoing) {
            SfKeepAliveScheduler.scheduleNextAlarm(applicationContext)
        }
        return Result.success()
    }
}

/** 顺丰 MIMP AlarmManager 强保活接收器（对抗系统后台省电休眠，并在开机/校时后补排闹钟） */
class SfKeepAliveReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            SfKeepAliveScheduler.ensure(app)
            return
        }
        if (action == SfKeepAliveScheduler.ACTION_SF_KEEP_ALIVE) {
            val pending = goAsync()
            val pm = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
            // 申请限时 WakeLock，防止系统唤醒接收器后 50ms 内立即再次冻死网络线程
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nigong:sf_alarm_wl")
                ?.apply { setReferenceCounted(false) }
            runCatching { wl?.acquire(20_000L) }
            SfKeepAliveScheduler.bgScope.launch {
                try {
                    withTimeout(18_000L) {
                        val keepGoing = SfKeepAliveScheduler.runKeepAlive(app, source = "Alarm")
                        if (keepGoing) {
                            SfKeepAliveScheduler.scheduleNextAlarm(app)
                        }
                    }
                } catch (e: Exception) {
                    PickupLog.w("SF", "[Alarm] 保活执行超时或异常：${e.message}")
                    SfKeepAliveScheduler.scheduleNextAlarm(app)
                } finally {
                    runCatching { if (wl?.isHeld == true) wl.release() }
                    pending.finish()
                }
            }
        }
    }
}

object SfKeepAliveScheduler {
    private const val WORK_NAME = "sf_mimp_keep_alive"
    const val ACTION_SF_KEEP_ALIVE = "com.fengkao.timetable.SF_KEEP_ALIVE_TICK"
    private const val RC_ALARM = 7401
    private const val ALARM_INTERVAL_MS = 12 * 60_000L
    private const val MIN_KEEP_ALIVE_GAP_MS = 6 * 60_000L

    internal val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val keepAliveMutex = Mutex()

    @Volatile
    private var lastTouchAt = 0L

    fun ensure(context: Context) {
        val app = context.applicationContext
        val request = PeriodicWorkRequestBuilder<SfKeepAliveWorker>(Duration.ofMinutes(15))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
        PickupGraph.init(app)
        if (hasActiveMimpCred()) {
            scheduleNextAlarm(app)
        } else {
            cancel(app)
        }
    }

    /** 顺丰短信登录成功后立即激活静默保活周期与 12 分钟闹钟（不弹常驻通知横幅） */
    fun onSfLoggedIn(context: Context) {
        val app = context.applicationContext
        lastTouchAt = System.currentTimeMillis()
        ensure(app)
    }

    /** 切回前台时非阻塞轻量续期（共享 6 分钟节流） */
    fun touchIfNeeded(context: Context) {
        val app = context.applicationContext
        PickupGraph.init(app)
        if (!hasActiveMimpCred()) return
        val now = System.currentTimeMillis()
        if (now - lastTouchAt < MIN_KEEP_ALIVE_GAP_MS) return
        bgScope.launch {
            val keepGoing = runKeepAlive(app, source = "Foreground")
            if (keepGoing) {
                scheduleNextAlarm(app)
            }
        }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmIntent(app))
    }

    internal fun scheduleNextAlarm(context: Context) {
        val app = context.applicationContext
        PickupGraph.init(app)
        if (!hasActiveMimpCred()) {
            cancel(app)
            return
        }
        val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmIntent(app)
        am.cancel(pi)
        val triggerAt = SystemClock.elapsedRealtime() + ALARM_INTERVAL_MS
        runCatching {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
            }
        }.onFailure { e ->
            PickupLog.w("SF", "安排顺丰保活闹钟失败：${e.message}")
        }
    }

    /**
     * 共享保活执行体：返回 true 表示凭据仍处于保活状态（可继续排下一次闹钟/守护循环）；
     * 返回 false 表示无凭据或已二次确认失效，应暂停后台保活直至用户重新登录。
     */
    internal suspend fun runKeepAlive(
        context: Context,
        source: String,
        minGapMs: Long = MIN_KEEP_ALIVE_GAP_MS,
    ): Boolean = keepAliveMutex.withLock {
        val app = context.applicationContext
        PickupGraph.init(app)
        val session = PickupGraph.session
        val cred = session.credentials.value[Platform.SF]
        if (cred == null || cred.extra["mimp"] != "1" || cred.token.isBlank()) {
            cancel(app)
            return@withLock false
        }
        if (session.loginStates.value[Platform.SF]?.needRelogin == true) {
            cancel(app)
            return@withLock false
        }
        val now = System.currentTimeMillis()
        if (now - lastTouchAt < minGapMs) {
            return@withLock true
        }
        suspend fun probeOnce(target: com.fengkao.timetable.data.pickup.model.Credential): Boolean? = try {
            PickupGraph.sf.checkAlive(target)
        } catch (_: PlatformError.NeedRelogin) {
            false
        } catch (e: Exception) {
            PickupLog.w("SF", "[$source] 保活网络异常：${e.message}")
            null
        }
        val first = probeOnce(cred)
        if (first == true) {
            lastTouchAt = System.currentTimeMillis()
            session.markAlive(Platform.SF)
            PickupLog.i("SF", "[$source] 保活成功")
            return@withLock true
        }
        if (first == null) {
            return@withLock true
        }
        // 首次返回失效时等待 2.5 秒并重取最新落盘凭据做二次确认，避免并发刷新/瞬时抖动误杀
        PickupLog.w("SF", "[$source] 首次探活返回失效，2.5s 后二次确认…")
        kotlinx.coroutines.delay(2500L)
        val latestCred = session.credentials.value[Platform.SF]
        if (latestCred == null || latestCred.extra["mimp"] != "1" || latestCred.token.isBlank()) {
            cancel(app)
            return@withLock false
        }
        val second = probeOnce(latestCred)
        return@withLock when (second) {
            true -> {
                lastTouchAt = System.currentTimeMillis()
                session.markAlive(Platform.SF)
                PickupLog.i("SF", "[$source] 二次确认保活成功")
                true
            }
            null -> {
                PickupLog.w("SF", "[$source] 二次确认遇到网络异常，暂保留登录态")
                true
            }
            false -> {
                session.markNeedRelogin(Platform.SF)
                PickupLog.w("SF", "[$source] 二次确认顺丰登录已失效，暂停后台保活直至重登")
                cancel(app)
                false
            }
        }
    }

    internal fun hasActiveMimpCred(context: Context): Boolean {
        PickupGraph.init(context.applicationContext)
        return hasActiveMimpCred()
    }

    private fun hasActiveMimpCred(): Boolean {
        val session = PickupGraph.session
        val cred = session.credentials.value[Platform.SF] ?: return false
        if (cred.extra["mimp"] != "1" || cred.token.isBlank()) return false
        return session.loginStates.value[Platform.SF]?.needRelogin != true
    }

    private fun alarmIntent(context: Context): PendingIntent {
        val intent = Intent(context, SfKeepAliveReceiver::class.java).apply {
            action = ACTION_SF_KEEP_ALIVE
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getBroadcast(context, RC_ALARM, intent, flags)
    }
}
