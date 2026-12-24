package com.fengkao.timetable.data.remote

import android.util.Base64
import com.fengkao.timetable.BuildConfig
import com.fengkao.timetable.data.update.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit

/** 远端公告 */
data class RemoteNotice(
    val title: String,
    val text: String,
) {
    /** 没写 id 时用正文算一个：正文一改，提示就会重新出现 */
    val stableId: String get() = "h${(title + text).hashCode()}"
}

/**
 * 远端学期配置：学期第一天、总周数、期末周。
 *
 * 由作者在坚果云改，App 每次启动覆盖本地值——学生不用自己去设置页算日期。
 */
data class RemoteTerm(
    val xnm: Int,
    val term: Int,
    /** 第一周周一，ISO 日期（yyyy-MM-dd） */
    val startDate: String,
    val weeks: Int,
    /** 期末周（教学周结束，之后进入考试周） */
    val finalWeek: Int,
)

/** 远端版本信息 */
data class RemoteUpdate(
    val versionCode: Int,
    val version: String,
    val url: String,
    val notes: String,
    val force: Boolean = false,
)

/**
 * 坚果云 WebDAV 读取：用 Basic Auth 直接取文件正文。
 *
 * 只做「下载 + 解析」，失败一律返回 null（静默跳过），不会影响 App 启动。
 */
object RemoteConfig {
    private const val TAG = "WebDAV"

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** 坚果云 WebDAV 的 Basic 认证头（下载 APK 时也用它，否则 401） */
    fun authHeader(): String {
        val raw = "${RemoteUrls.WEBDAV_USER}:${RemoteUrls.WEBDAV_PASSWORD}"
        return "Basic " + Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    /** 这个地址是否在坚果云 WebDAV 上（需要带认证头） */
    fun isWebDav(url: String): Boolean {
        val base = RemoteUrls.WEBDAV_BASE.trimEnd('/')
        return RemoteUrls.configured() && base.isNotBlank() && url.startsWith(base)
    }

    /** 取坚果云 WebDAV 上某个文本配置文件的正文 */
    private fun get(fileName: String): String? {
        if (!RemoteUrls.configured()) {
            com.fengkao.timetable.util.AppLog.i(TAG, "未配置坚果云，跳过 $fileName")
            return null
        }
        val url = "${RemoteUrls.WEBDAV_BASE.trimEnd('/')}/$fileName"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", authHeader())
            .header("User-Agent", "nigong-android")
            // 坚果云/CDN 可能缓存，明确要求拿最新内容
            .header("Cache-Control", "no-cache, no-store")
            .header("Pragma", "no-cache")
            .build()
        return runCatching {
            http.newCall(request).execute().use { res ->
                val rawBytes = res.body?.bytes() ?: ByteArray(0)
                val body = decodeRemoteText(rawBytes)
                com.fengkao.timetable.util.AppLog.i(TAG, "HTTP ${res.code} $fileName ${rawBytes.size}B")
                if (!res.isSuccessful) null else body
            }
        }.getOrElse {
            com.fengkao.timetable.util.AppLog.w(TAG, "$fileName 读取失败：${it.message}")
            null
        }
    }

    /**
     * 解码坚果云文本文件字节流，兼容在网页端或手机端直接保存导致的编码差异：
     * 1. 优先识别 UTF-8 / UTF-16 BOM 头；
     * 2. 无 BOM 时先用严格模式 UTF-8 解码，遇到非 UTF-8 字节再回退到 GB18030；
     * 3. 剥离可能残留的开头 BOM 字符 `\uFEFF`，避免首行标题或键名解析失效。
     */
    internal fun decodeRemoteText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val decoded = when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() &&
                bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> runCatching {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrElse {
                runCatching {
                    String(bytes, Charset.forName("GB18030"))
                }.getOrElse {
                    String(bytes, Charsets.UTF_8)
                }
            }
        }
        return decoded.removePrefix("\uFEFF")
    }

    /** update.txt → RemoteUpdate；缺 versionCode 或 url 时视为未配置 */
    suspend fun update(): RemoteUpdate? = withContext(Dispatchers.IO) {
        val text = get(RemoteUrls.UPDATE_FILE) ?: return@withContext null
        val map = parseKeyValues(text)
        val code = map["versionCode"]?.toIntOrNull() ?: return@withContext null
        val url = map["url"].orEmpty().trim()
        // 只接受 https：这条 url 会被直接交给安装器和浏览器，
        // 允许 intent:// / file:// 就等于把远端配置变成任意跳转入口。
        if (!url.startsWith("https://")) return@withContext null
        val force = map["force"]?.equals("true", ignoreCase = true) == true
        com.fengkao.timetable.util.AppLog.i(TAG, "update.txt 解析：versionCode=$code version=${map["version"]} force=$force")
        RemoteUpdate(
            versionCode = code,
            version = map["version"].orEmpty().ifBlank { code.toString() },
            url = url,
            notes = map["notes"].orEmpty(),
            force = force,
        )
    }

    /**
     * term.txt → RemoteTerm。
     * 三个值缺一个就整条忽略，避免半截配置把课表算错。
     */
    suspend fun term(): RemoteTerm? = withContext(Dispatchers.IO) {
        val text = get(RemoteUrls.TERM_FILE) ?: return@withContext null
        val map = parseKeyValues(text)
        val start = map["termStart"].orEmpty().trim()
        // allWeek = 学期总周数；testweek = 期末周（之后进入考试周）
        val weeks = map["allWeek"]?.toIntOrNull() ?: 0
        if (start.isBlank() || weeks <= 0) return@withContext null
        val xnm = map["xnm"]?.toIntOrNull() ?: 0
        val term = map["term"]?.toIntOrNull() ?: 0
        val finalWeek = map["testweek"]?.toIntOrNull()?.takeIf { it in 1..weeks } ?: weeks
        com.fengkao.timetable.util.AppLog.i(TAG, "term.txt 解析：xnm=$xnm term=$term start=$start weeks=$weeks finalWeek=$finalWeek")
        RemoteTerm(xnm = xnm, term = term, startDate = start, weeks = weeks, finalWeek = finalWeek)
    }

    /** notice.txt → RemoteNotice：第一行当标题（去掉 # ），其余是正文 */
    suspend fun notice(): RemoteNotice? = withContext(Dispatchers.IO) {
        val text = get(RemoteUrls.NOTICE_FILE) ?: return@withContext null
        parseTextDocument(text, "公告")?.also {
            com.fengkao.timetable.util.AppLog.i(TAG, "notice.txt 解析：${it.title}")
        }
    }

    /** privacy.txt → RemoteNotice（隐私说明） */
    suspend fun privacy(): RemoteNotice? = withContext(Dispatchers.IO) {
        val text = get(RemoteUrls.PRIVACY_FILE) ?: return@withContext null
        parseTextDocument(text, "隐私说明")?.also {
            com.fengkao.timetable.util.AppLog.i(TAG, "privacy.txt 解析：${it.title}")
        }
    }

    /** disclaimer.txt → RemoteNotice（免责与使用说明） */
    suspend fun disclaimer(): RemoteNotice? = withContext(Dispatchers.IO) {
        val text = get(RemoteUrls.DISCLAIMER_FILE) ?: return@withContext null
        parseTextDocument(text, "免责与使用说明")?.also {
            com.fengkao.timetable.util.AppLog.i(TAG, "disclaimer.txt 解析：${it.title}")
        }
    }

    /**
     * 将纯文本说明解析为 [RemoteNotice]：
     * - 多行文本：第一行作标题（去掉前缀 #），其余作为正文；
     * - 单行文本：若仅含 `#` 标题头且无正文视为关闭公告（返回 null）；否则整行作为正文、标题使用 [fallbackTitle]，
     *   避免在坚果云只写一句简短公告时被误判为空。
     */
    internal fun parseTextDocument(raw: String, fallbackTitle: String): RemoteNotice? {
        val lines = raw.removePrefix("\uFEFF").lines().map { it.trimEnd() }
        val firstIdx = lines.indexOfFirst { it.trim().isNotEmpty() }
        if (firstIdx < 0) return null
        val firstLine = lines[firstIdx].trim()
        val body = lines.drop(firstIdx + 1).joinToString("\n").trim()
        if (body.isBlank()) {
            if (firstLine.startsWith("#")) return null
            return RemoteNotice(title = fallbackTitle, text = firstLine)
        }
        val title = firstLine.removePrefix("#").trim().ifBlank { fallbackTitle }
        return RemoteNotice(title = title, text = body)
    }

    /**
     * 解析 `key = 值` 形式的文本（兼容包着 `return { ... }` 的写法）。
     * 字符串可用双引号/单引号或 [[...]]，数字与 true/false 原样取出。
     */
    internal fun parseKeyValues(raw: String): Map<String, String> {
        val text = raw.lines()
            .filterNot { it.trimStart().startsWith("--") || it.trimStart().startsWith("#") }
            .joinToString("\n")
        val body = if (text.contains("return")) text.substringAfter("return") else text
        val field = Regex(
            """([A-Za-z_]\w*)\s*=\s*(?:\[\[(.*?)]]|"((?:[^"\\]|\\.)*)"|'((?:[^'\\]|\\.)*)'|(-?\d+)|(true|false))""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val out = LinkedHashMap<String, String>()
        for (m in field.findAll(body)) {
            val key = m.groupValues[1]
            val value = when {
                m.groupValues[2].isNotEmpty() -> m.groupValues[2].trim('\n', '\r')
                m.groupValues[3].isNotEmpty() -> unescape(m.groupValues[3])
                m.groupValues[4].isNotEmpty() -> unescape(m.groupValues[4])
                m.groupValues[5].isNotEmpty() -> m.groupValues[5]
                else -> m.groupValues[6]
            }
            out[key] = value
        }
        return out
    }

    private fun unescape(s: String): String = s
        .replace("\\n", "\n")
        .replace("\\t", "\t")
        .replace("\\\"", "\"")
        .replace("\\\\", "\\")
}

/** 更新来源：坚果云 update.txt */
object UpdateSource {
    suspend fun latest(): UpdateInfo? {
        val remote = RemoteConfig.update() ?: return null
        if (remote.versionCode <= BuildConfig.VERSION_CODE) return null
        return UpdateInfo(
            version = remote.version,
            title = "泥工 ${remote.version}",
            notes = remote.notes,
            pageUrl = remote.url,
            apkUrl = null,
            newer = true,
            force = remote.force,
        )
    }
}

/** 公告来源：坚果云 notice.txt */
object NoticeSource {
    suspend fun fetch(): RemoteNotice? = RemoteConfig.notice()
}

/** 公告已读状态：记住「不再显示」的那条公告，内容变了就重新弹 */
class NoticeStore(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("remote_notice", android.content.Context.MODE_PRIVATE)

    fun dismissedId(): String = prefs.getString(KEY, "").orEmpty()

    fun dismiss(id: String) = prefs.edit().putString(KEY, id).apply()

    private companion object {
        const val KEY = "dismissed_id"
    }
}
