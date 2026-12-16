package com.fengkao.timetable.data.remote

import android.content.Context
import com.fengkao.timetable.BuildConfig
import com.fengkao.timetable.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * 按天匿名去重活跃计数上报器：
 *
 * 1. 本地对学号（未登录则回退为随机安装 ID）做加盐 SHA-256 截断 12 位 hex，
 *    不可逆、不携带任何明文学号或个人识别信息；
 * 2. 每台设备每天仅向坚果云 `stats/` 写入 1 个 0 字节标记文件，彼此文件名互不冲突，
 *    彻底规避高并发写同一个汇总文件时的覆盖丢数问题；
 * 3. 上报前做 5~45 秒随机延迟打散，避免早八高峰同时冲击坚果云 600 次/30 分钟限流。
 */
object DailyStatsReporter {
    private const val TAG = "Stats"
    private const val PREFS_NAME = "daily_stats_v1"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_LAST_REPORTED_DATE = "last_reported_date"
    private const val KEY_LAST_ATTEMPT_AT = "last_attempt_at"
    private const val RETRY_COOLDOWN_MS = 10 * 60 * 1000L

    private val CHINA_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val EMPTY_BODY = ByteArray(0).toRequestBody("application/octet-stream".toMediaType())
    private val inFlight = AtomicBoolean(false)

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    /** 生成每日匿名标记文件名：`YYYY-MM-DD_<12位hex>_v<versionName>.ok` */
    internal fun buildDailyMarkerName(
        today: LocalDate,
        account: String,
        installId: String,
        versionName: String,
    ): String {
        val trimmedAccount = account.trim()
        val rawSeed = if (trimmedAccount.isNotEmpty()) {
            "nigong-dau-v1|stu|$trimmedAccount"
        } else {
            "nigong-dau-v1|anon|${installId.ifBlank { "default" }}"
        }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawSeed.toByteArray(Charsets.UTF_8))
        val hash12 = digest.take(6).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        val safeVer = versionName.replace(Regex("[^A-Za-z0-9._-]"), "").ifBlank { "0" }
        return "${today}_${hash12}_v${safeVer}.ok"
    }

    /** 按需上报当日活跃标记；失败或未配置一律静默跳过，绝不影响主流程 */
    suspend fun reportIfNeeded(context: Context, account: String) {
        if (!RemoteUrls.configured()) return
        if (!inFlight.compareAndSet(false, true)) return
        try {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val today = LocalDate.now(CHINA_ZONE)
            val todayStr = today.toString()

            if (prefs.getString(KEY_LAST_REPORTED_DATE, null) == todayStr) return

            val now = System.currentTimeMillis()
            val lastAttempt = prefs.getLong(KEY_LAST_ATTEMPT_AT, 0L)
            if (now - lastAttempt < RETRY_COOLDOWN_MS) return

            val installId = prefs.getString(KEY_INSTALL_ID, null)?.takeIf { it.isNotBlank() }
                ?: UUID.randomUUID().toString().also { generated ->
                    prefs.edit().putString(KEY_INSTALL_ID, generated).apply()
                }

            prefs.edit().putLong(KEY_LAST_ATTEMPT_AT, now).apply()

            // 打散集中开启时刻（如早八前），减轻坚果云 WebDAV 并发限流压力
            delay(Random.nextLong(5_000L, 45_000L))

            val markerName = buildDailyMarkerName(
                today = today,
                account = account,
                installId = installId,
                versionName = BuildConfig.VERSION_NAME,
            )

            val ok = withContext(Dispatchers.IO) {
                uploadMarker(markerName)
            }
            if (ok) {
                prefs.edit().putString(KEY_LAST_REPORTED_DATE, todayStr).apply()
                AppLog.i(TAG, "今日活跃计数已同步")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "活跃计数跳过：${e.message}")
        } finally {
            inFlight.set(false)
        }
    }

    private fun uploadMarker(markerName: String): Boolean {
        val dirUrl = "${RemoteUrls.WEBDAV_BASE.trimEnd('/')}/${RemoteUrls.STATS_DIR}"
        val fileUrl = "$dirUrl/$markerName"
        val firstCode = putZeroByte(fileUrl)
        if (firstCode in listOf(200, 201, 204)) return true
        // 远端 stats/ 目录尚未建好时自动创建一次再重试
        if (firstCode == 404 || firstCode == 409) {
            val mkCode = mkcol("$dirUrl/")
            if (mkCode in listOf(200, 201, 204, 405)) {
                val retryCode = putZeroByte(fileUrl)
                return retryCode in listOf(200, 201, 204)
            }
        }
        return false
    }

    private fun putZeroByte(url: String): Int {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", RemoteConfig.authHeader())
            .header("User-Agent", "nigong-android")
            .put(EMPTY_BODY)
            .build()
        return runCatching {
            http.newCall(req).execute().use { it.code }
        }.getOrDefault(-1)
    }

    private fun mkcol(dirUrl: String): Int {
        val req = Request.Builder()
            .url(dirUrl)
            .header("Authorization", RemoteConfig.authHeader())
            .header("User-Agent", "nigong-android")
            .method("MKCOL", null)
            .build()
        return runCatching {
            http.newCall(req).execute().use { it.code }
        }.getOrDefault(-1)
    }
}
