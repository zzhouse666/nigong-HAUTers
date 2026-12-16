package com.fengkao.timetable.data.update

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.FileProvider
import com.fengkao.timetable.BuildConfig
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.remote.NoticeSource
import com.fengkao.timetable.data.remote.NoticeStore
import com.fengkao.timetable.data.remote.RemoteConfig
import com.fengkao.timetable.data.remote.RemoteUrls
import com.fengkao.timetable.data.remote.UpdateSource
import com.fengkao.timetable.ui.MainUiState
import com.fengkao.timetable.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 远端配置与更新协作者：
 * 负责坚果云 term.txt 同步、update.txt 检查、notice.txt 公告展示，
 * 以及带 Basic 认证的 APK 下载、同签名校验与系统安装器拉起。
 */
internal class UpdateCoordinator(
    private val app: Application,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val onTermApplied: suspend () -> Unit,
) {

    fun checkUpdate(manual: Boolean = false) {
        if (state.value.updateChecking) return
        state.update { it.copy(updateChecking = true, updateHint = if (manual) null else it.updateHint) }
        scope.launch {
            // 学期参数由坚果云 term.txt 下发，放最前面确保即使被强更拦住日期也已对齐
            applyRemoteTerm()

            val found = UpdateSource.latest()
            AppLog.i(
                "RemoteCfg",
                "更新检查结果：${found?.version ?: "无"}（已装 ${BuildConfig.VERSION_NAME} / " +
                    "code ${BuildConfig.VERSION_CODE}）",
            )
            val skipped = state.value.settings.skippedUpdateVersion
            // 手动检查或强制更新不受「忽略此版本」影响；非强制自动检查尊重已忽略版本
            val offer = found != null && (manual || found.force || found.version != skipped)
            state.update { st ->
                when {
                    offer -> st.copy(
                        updateChecking = false,
                        updateAvailable = found,
                        updateManualHint = false,
                    )
                    manual -> st.copy(
                        updateChecking = false,
                        updateHint = if (RemoteUrls.hasAnySource())
                            "已是最新版本 ${BuildConfig.VERSION_NAME}"
                        else "尚未配置更新来源（RemoteUrls）",
                        updateHintError = false,
                    )
                    else -> st.copy(updateChecking = false)
                }
            }
            if (offer) return@launch // 有强更先更新，不再弹公告
            val notice = NoticeSource.fetch()
            AppLog.i("RemoteCfg", "公告：${notice?.title ?: "无"} / id=${notice?.stableId ?: "-"}")
            if (notice == null) return@launch
            val dismissed = NoticeStore(app).dismissedId()
            if (notice.stableId != dismissed) state.update { it.copy(announcement = notice) }
        }
    }

    fun dismissAnnouncement() {
        val notice = state.value.announcement ?: return
        // 点掉即记住该条公告 id，内容变化时 stableId 变化会重新弹出
        NoticeStore(app).dismiss(notice.stableId)
        state.update { it.copy(announcement = null) }
    }

    /** 下载更新包并拉起安装器（测速选线 + 低速自动切备用节点；链接同时复制剪贴板兜底） */
    fun installUpdate(context: Context) {
        val url = state.value.updateAvailable?.pageUrl ?: return
        if (state.value.updateDownloading) return
        copyLink(context, url)
        state.update {
            it.copy(
                updateDownloading = true,
                updateProgress = 0,
                updateStatusText = "正在测速选择最快下载线路…",
                updateDownloadError = null,
                updateManualHint = false,
            )
        }
        scope.launch {
            val result = runCatching {
                downloadApk(context, url) { p, status ->
                    state.update { s -> s.copy(updateProgress = p, updateStatusText = status) }
                }
            }
            result.onSuccess { file ->
                state.update { it.copy(updateDownloading = false, updateProgress = 100, updateStatusText = null) }
                if (!installApk(context, file)) {
                    state.update { it.copy(updateDownloadError = "安装器没能打开，请检查「允许安装未知应用」后重试") }
                }
            }.onFailure { e ->
                state.update {
                    it.copy(
                        updateDownloading = false,
                        updateStatusText = null,
                        updateDownloadError = e.message ?: "下载失败",
                    )
                }
            }
        }
    }

    fun copyUpdateLink(context: Context) {
        state.value.updateAvailable?.pageUrl?.let { copyLink(context, it) }
        state.update { it.copy(updateManualHint = true) }
    }

    fun hideUpdateHint() = state.update { it.copy(updateManualHint = false) }

    /** 非强制更新点「稍后再说」或关窗：仅本次关闭，不写入永久忽略列表 */
    fun dismissUpdate() {
        state.update {
            it.copy(updateAvailable = null, updateDownloadError = null, updateProgress = 0, updateStatusText = null)
        }
    }

    fun skipUpdateVersion() {
        val info = state.value.updateAvailable ?: return
        scope.launch {
            settings.skipUpdateVersion(info.version)
            state.update {
                it.copy(updateAvailable = null, updateDownloadError = null, updateProgress = 0, updateStatusText = null)
            }
        }
    }

    private suspend fun applyRemoteTerm() {
        val remote = runCatching { RemoteConfig.term() }.getOrNull() ?: return
        val day = runCatching { LocalDate.parse(remote.startDate.trim()).toEpochDay() }.getOrNull()
        if (day == null) {
            AppLog.w("RemoteCfg", "term.txt 的 termStart 无法解析：${remote.startDate}")
            return
        }
        val auto = TermCalculator.autoTerm()
        val spec = TermSpec(
            xnm = remote.xnm.takeIf { it > 0 } ?: auto.xnm,
            term = remote.term.takeIf { it in 1..3 } ?: auto.term,
        )
        settings.applyRemoteTerm(spec, day, remote.weeks, remote.finalWeek)
        AppLog.i(
            "RemoteCfg",
            "学期参数已应用：${spec.xnm}-${spec.term} 第1周=${remote.startDate} 共${remote.weeks}周 期末周=${remote.finalWeek}",
        )
        onTermApplied()
    }

    private fun copyLink(context: Context, url: String) {
        runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("更新链接", url))
        }
    }

    /** 并发探测各候选节点的 TTFB 与首 64KB 耗时，按快慢排序，超时或失败节点垫后兜底 */
    private suspend fun raceCandidates(candidates: List<String>): List<String> {
        if (candidates.size <= 1) return candidates
        val probeClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(4500, TimeUnit.MILLISECONDS)
            .build()
        val timed = coroutineScope {
            candidates.mapIndexed { idx, url ->
                async(Dispatchers.IO) {
                    val elapsed = runCatching {
                        val t0 = SystemClock.elapsedRealtime()
                        val builder = Request.Builder()
                            .url(url)
                            .header("User-Agent", "nigong-android")
                            .header("Range", "bytes=0-65535")
                            .header("Cache-Control", "no-cache")
                        if (RemoteConfig.isWebDav(url)) {
                            builder.header("Authorization", RemoteConfig.authHeader())
                        }
                        probeClient.newCall(builder.build()).execute().use { res ->
                            if (!res.isSuccessful && res.code != 206) {
                                return@runCatching Long.MAX_VALUE
                            }
                            val ct = res.header("Content-Type").orEmpty()
                            if (ct.contains("text/html", ignoreCase = true)) {
                                return@runCatching Long.MAX_VALUE
                            }
                            val body = res.body ?: return@runCatching Long.MAX_VALUE
                            val buf = ByteArray(16 * 1024)
                            var read = 0
                            body.byteStream().use { ins ->
                                while (read < 65536) {
                                    val n = ins.read(buf)
                                    if (n <= 0) break
                                    read += n
                                }
                            }
                            if (read <= 0) Long.MAX_VALUE
                            else (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
                        }
                    }.getOrDefault(Long.MAX_VALUE)
                    Triple(idx, url, elapsed)
                }
            }.awaitAll()
        }
        val sorted = timed.sortedWith(compareBy<Triple<Int, String, Long>> { it.third }.thenBy { it.first })
        AppLog.i(
            "RemoteCfg",
            "下载节点测速：" + sorted.joinToString(", ") { (_, u, ms) ->
                val host = u.substringAfter("://").substringBefore("/")
                if (ms == Long.MAX_VALUE) "$host=超时/不可用" else "$host=${ms}ms"
            },
        )
        return sorted.map { it.second }
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        val kbps = bytesPerSec / 1024.0
        return if (kbps >= 1024.0) {
            String.format(Locale.US, "%.1f MB/s", kbps / 1024.0)
        } else {
            String.format(Locale.US, "%.0f KB/s", kbps.coerceAtLeast(1.0))
        }
    }

    private fun buildDownloadStatus(pct: Int, total: Long, done: Long, speedText: String): String {
        val base = if (total > 0) {
            "正在下载更新包… $pct%"
        } else {
            String.format(Locale.US, "正在下载更新包… %.1f MB", done / (1024.0 * 1024.0))
        }
        return if (speedText.isNotEmpty()) "$base · $speedText" else base
    }

    private suspend fun downloadApk(
        context: Context,
        url: String,
        onStatus: (Int, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        val target = File(dir, "nigong-update.apk")
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        val rawCandidates = RemoteUrls.expandDownloadCandidates(url)
        onStatus(0, "正在测速选择最快下载线路…")
        val ordered = raceCandidates(rawCandidates)
        var lastError: Throwable? = null

        ordered.forEachIndexed { idx, candidate ->
            val hasFallback = idx < ordered.lastIndex
            val result = runCatching {
                target.delete()
                onStatus(0, if (idx == 0) "正在连接下载…" else "当前线路偏慢，切换备用线路…")
                val builder = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "nigong-android")
                    .header("Cache-Control", "no-cache")
                if (RemoteConfig.isWebDav(candidate)) {
                    builder.header("Authorization", RemoteConfig.authHeader())
                }
                client.newCall(builder.build()).execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("下载失败：HTTP ${res.code}")
                    val contentType = res.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", ignoreCase = true)) {
                        throw IllegalStateException("下载通道返回网页而非安装包")
                    }
                    val body = res.body ?: throw IllegalStateException("下载失败：响应为空")
                    val total = body.contentLength()
                    val startMs = SystemClock.elapsedRealtime()
                    var winStartMs = startMs
                    var winBytes = 0L
                    var lastUiMs = 0L
                    var lastSpeedText = ""
                    var done = 0L

                    body.byteStream().use { input ->
                        target.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                                done += n
                                winBytes += n

                                val now = SystemClock.elapsedRealtime()
                                val winDt = now - winStartMs
                                if (winDt >= 5000L) {
                                    val bytesPerSec = (winBytes * 1000L) / winDt
                                    // 仅当后续仍有备用节点时才因低速中断切换，避免最后一条兜底线也报错
                                    if (hasFallback && (now - startMs) >= 6000L && bytesPerSec < 80L * 1024L) {
                                        throw IllegalStateException("线路速度过慢（${formatSpeed(bytesPerSec)}），切换备用节点")
                                    }
                                    lastSpeedText = formatSpeed(bytesPerSec)
                                    winStartMs = now
                                    winBytes = 0L
                                } else if (lastSpeedText.isEmpty() && (now - startMs) >= 1000L) {
                                    lastSpeedText = formatSpeed((done * 1000L) / (now - startMs).coerceAtLeast(1L))
                                }

                                if (now - lastUiMs >= 350L || (total > 0 && done == total)) {
                                    lastUiMs = now
                                    val pct = if (total > 0) ((done * 100) / total).toInt().coerceIn(0, 100) else 0
                                    onStatus(pct, buildDownloadStatus(pct, total, done, lastSpeedText))
                                }
                            }
                        }
                    }
                    if (total > 0 && done < total) {
                        throw IllegalStateException("安装包下载中途中断（$done/$total 字节）")
                    }
                }
                if (target.length() < 1024 * 1024) throw IllegalStateException("下载的安装包不完整（${target.length()} 字节）")
                if (!sameSignature(context, target)) {
                    target.delete()
                    throw IllegalStateException("安装包签名与本机版本不一致，已停止安装（可能是更新源被篡改）")
                }
                target
            }
            if (result.isSuccess) return@withContext target
            lastError = result.exceptionOrNull()
            AppLog.w("RemoteCfg", "更新包下载通道失败（$candidate）：${lastError?.message}")
            if (hasFallback) {
                onStatus(0, "当前线路偏慢，切换备用线路…")
            }
        }

        target.delete()
        throw (lastError ?: IllegalStateException("全部下载通道均不可用，请稍后重试"))
    }

    /** 校验下载包与已安装包的签名是否一致，防更新源被篡改 */
    @Suppress("DEPRECATION")
    private fun sameSignature(context: Context, apk: File): Boolean = runCatching {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES) ?: return false
        val theirs = archive.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        val mine = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            .signatures?.map { it.toCharsString() }?.toSet().orEmpty()
        theirs.isNotEmpty() && mine.isNotEmpty() && theirs == mine
    }.getOrDefault(false)

    private fun installApk(context: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }.isSuccess
}
