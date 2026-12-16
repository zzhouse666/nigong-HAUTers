package com.fengkao.timetable.data.campusnet

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CampusNetConfig(
    val account: String = "",
    val password: String = "",
    val portal: String = DEFAULT_PORTAL,
    val checkIntervalSec: Int = DEFAULT_INTERVAL_SEC,
    val autoAuthOnWifi: Boolean = false,
    val backgroundGuard: Boolean = false,
) {
    val hasCredentials: Boolean
        get() = account.isNotBlank() && password.isNotEmpty()

    companion object {
        const val DEFAULT_PORTAL = "http://172.16.154.130"
        const val DEFAULT_INTERVAL_SEC = 60
        const val MIN_INTERVAL_SEC = 30
        const val MAX_INTERVAL_SEC = 300
    }
}

/**
 * 校园网配置与最近运行日志持久化：
 * - 账号、密码等敏感配置使用 EncryptedSharedPreferences（Keystore AES256_GCM）加密保存；
 * - 绝不内置任何个人账号或默认密码。
 */
class CampusNetStore(context: Context) {

    private val appContext = context.applicationContext

    private val securePrefs: SharedPreferences by lazy {
        val key = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            "campus_net_secure_prefs",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val logPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences("campus_net_logs", Context.MODE_PRIVATE)
    }

    fun loadConfig(): CampusNetConfig {
        val portalRaw = securePrefs.getString(KEY_PORTAL, CampusNetConfig.DEFAULT_PORTAL).orEmpty()
        val intervalRaw = securePrefs.getInt(KEY_INTERVAL, CampusNetConfig.DEFAULT_INTERVAL_SEC)
        return CampusNetConfig(
            account = securePrefs.getString(KEY_ACCOUNT, "").orEmpty(),
            password = securePrefs.getString(KEY_PASSWORD, "").orEmpty(),
            portal = normalizePortal(portalRaw),
            checkIntervalSec = intervalRaw.coerceIn(
                CampusNetConfig.MIN_INTERVAL_SEC,
                CampusNetConfig.MAX_INTERVAL_SEC,
            ),
            autoAuthOnWifi = securePrefs.getBoolean(KEY_AUTO_AUTH, false),
            backgroundGuard = securePrefs.getBoolean(KEY_BG_GUARD, false),
        )
    }

    fun saveConfig(config: CampusNetConfig): CampusNetConfig {
        val cleaned = config.copy(
            account = config.account.trim(),
            portal = normalizePortal(config.portal),
            checkIntervalSec = config.checkIntervalSec.coerceIn(
                CampusNetConfig.MIN_INTERVAL_SEC,
                CampusNetConfig.MAX_INTERVAL_SEC,
            ),
        )
        securePrefs.edit()
            .putString(KEY_ACCOUNT, cleaned.account)
            .putString(KEY_PASSWORD, cleaned.password)
            .putString(KEY_PORTAL, cleaned.portal)
            .putInt(KEY_INTERVAL, cleaned.checkIntervalSec)
            .putBoolean(KEY_AUTO_AUTH, cleaned.autoAuthOnWifi)
            .putBoolean(KEY_BG_GUARD, cleaned.backgroundGuard)
            .apply()
        return cleaned
    }

    fun loadLogs(): List<String> {
        val raw = logPrefs.getString(KEY_LOGS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').filter { it.isNotBlank() }
    }

    fun appendLog(message: String): List<String> {
        val line = "${formatNow()}  $message"
        val current = loadLogs().toMutableList()
        current.add(0, line)
        val trimmed = current.take(MAX_LOG_LINES)
        logPrefs.edit().putString(KEY_LOGS, trimmed.joinToString("\n")).apply()
        return trimmed
    }

    fun clearLogs(): List<String> {
        logPrefs.edit().remove(KEY_LOGS).apply()
        return emptyList()
    }

    private fun formatNow(): String =
        SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())

    companion object {
        private const val KEY_ACCOUNT = "account"
        private const val KEY_PASSWORD = "password"
        private const val KEY_PORTAL = "portal"
        private const val KEY_INTERVAL = "interval_sec"
        private const val KEY_AUTO_AUTH = "auto_auth"
        private const val KEY_BG_GUARD = "bg_guard"
        private const val KEY_LOGS = "recent_logs"
        private const val MAX_LOG_LINES = 40

        fun normalizePortal(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return CampusNetConfig.DEFAULT_PORTAL
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }
    }
}
