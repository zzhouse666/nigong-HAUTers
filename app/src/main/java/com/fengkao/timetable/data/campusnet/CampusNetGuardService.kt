package com.fengkao.timetable.data.campusnet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.fengkao.timetable.MainActivity
import com.fengkao.timetable.R
import com.fengkao.timetable.TimetableApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 校园网后台自动守护前台服务（仅在用户主动开启「后台自动守护」开关时启动）：
 * - 低打扰静音常驻通知实时展示状态；
 * - 按配置周期（默认 60s）检测 Wi-Fi 连通性并在断网踢下线时静默重连。
 */
class CampusNetGuardService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel()
        val app = application as? TimetableApp
        val manager = app?.container?.campusNet
        if (manager == null || !manager.state.value.config.backgroundGuard || !manager.state.value.config.hasCredentials) {
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotif = buildNotification("校园网后台守护已启用", "连上校园网 Wi-Fi 时自动检测与认证")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                initialNotif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, initialNotif)
        }

        if (loopJob?.isActive != true) {
            loopJob = scope.launch {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                while (isActive) {
                    val cfg = manager.state.value.config
                    if (!cfg.backgroundGuard || !cfg.hasCredentials) {
                        stopSelf()
                        break
                    }
                    val phase = manager.checkAndAuth(forceAuth = false, source = "后台守护")
                    val st = manager.state.value
                    nm.notify(NOTIF_ID, buildNotification(st.statusTitle, st.statusDetail))
                    val waitMs = when (phase) {
                        CampusNetPhase.COOLING_DOWN -> 15_000L
                        CampusNetPhase.CREDENTIAL_ERROR -> 60_000L
                        else -> cfg.checkIntervalSec.coerceIn(
                            CampusNetConfig.MIN_INTERVAL_SEC,
                            CampusNetConfig.MAX_INTERVAL_SEC,
                        ) * 1000L
                    }
                    delay(waitMs)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        loopJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "校园网自动守护",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "开启后台校园网自动重连时展示低打扰连接状态"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(title: String, detail: String): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            901,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "campus_net_guard"
        private const val NOTIF_ID = 9402
    }
}
