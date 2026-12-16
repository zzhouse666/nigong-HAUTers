package com.fengkao.timetable.data

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.util.concurrent.TimeUnit

const val CALENDAR_PAGE_URL = "https://www.haut.edu.cn/ggfw/xlcx.htm"

data class SchoolCalendarCache(
    val imageFile: File,
    val imageUrl: String,
    val title: String,
    val updatedAt: Long,
)

/**
 * 河南工业大学校历抓取与本地缓存：
 * - 解析官网校历页首张正文图（兼容博达站群 orisrc / src / data-original / vurl 与列表二次跳转）；
 * - 校验下载内容确实为有效位图后再原子写入本地缓存，防止官网维护页覆盖上次可用的校历。
 */
class SchoolCalendarRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("school_calendar_prefs", Context.MODE_PRIVATE)
    private val cacheFile = File(appContext.filesDir, "school_calendar_cache.img")

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun loadCached(): SchoolCalendarCache? {
        if (!cacheFile.exists() || cacheFile.length() <= 0L) return null
        val url = prefs.getString(KEY_IMAGE_URL, "").orEmpty()
        val title = prefs.getString(KEY_TITLE, "学校校历").orEmpty().ifBlank { "学校校历" }
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, cacheFile.lastModified())
        return SchoolCalendarCache(
            imageFile = cacheFile,
            imageUrl = url,
            title = title,
            updatedAt = updatedAt,
        )
    }

    suspend fun fetchLatest(): Result<SchoolCalendarCache> = withContext(Dispatchers.IO) {
        runCatching {
            val html = fetchText(CALENDAR_PAGE_URL, referer = CALENDAR_PAGE_URL)
            val doc = Jsoup.parse(html, CALENDAR_PAGE_URL)
            var title = doc.title().trim().substringBefore('-').trim().ifBlank { "学校校历" }
            var imageUrl = extractFirstCalendarImageUrl(doc)

            // 若当前页为文章列表页（未直接内嵌正文图），沿首个校历详情链接深入提取首图
            if (imageUrl == null) {
                val subUrl = extractCalendarArticleUrl(doc)
                if (subUrl != null) {
                    val subHtml = fetchText(subUrl, referer = CALENDAR_PAGE_URL)
                    val subDoc = Jsoup.parse(subHtml, subUrl)
                    val subTitle = subDoc.title().trim().substringBefore('-').trim()
                    if (subTitle.isNotBlank()) title = subTitle
                    imageUrl = extractFirstCalendarImageUrl(subDoc)
                }
            }

            require(!imageUrl.isNullOrBlank()) { "未在官网校历页面找到有效的校历图片" }
            val bytes = fetchBytes(imageUrl, referer = CALENDAR_PAGE_URL)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "下载内容不是有效图片格式" }

            val temp = File(appContext.filesDir, "school_calendar_cache.tmp")
            temp.writeBytes(bytes)
            if (cacheFile.exists()) cacheFile.delete()
            if (!temp.renameTo(cacheFile)) {
                temp.copyTo(cacheFile, overwrite = true)
                temp.delete()
            }

            val now = System.currentTimeMillis()
            prefs.edit()
                .putString(KEY_IMAGE_URL, imageUrl)
                .putString(KEY_TITLE, title)
                .putLong(KEY_UPDATED_AT, now)
                .apply()

            SchoolCalendarCache(
                imageFile = cacheFile,
                imageUrl = imageUrl,
                title = title,
                updatedAt = now,
            )
        }
    }

    suspend fun saveToGallery(file: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(file.exists() && file.length() > 0L) { "校历图片尚未加载完成" }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                error("当前系统版本请点击右上角「在浏览器中打开」长按保存图片")
            }
            val bytes = file.readBytes()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val mime = bounds.outMimeType ?: "image/png"
            val ext = when {
                mime.contains("jpeg") || mime.contains("jpg") -> "jpg"
                mime.contains("webp") -> "webp"
                else -> "png"
            }
            val displayName = "HAUT_校历_${System.currentTimeMillis()}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/泥工")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = appContext.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("创建相册文件失败")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("无法写入相册")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            "已保存到相册 Pictures/泥工"
        }
    }

    private fun fetchText(url: String, referer: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", referer)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("官网返回 HTTP ${resp.code}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun fetchBytes(url: String, referer: String): ByteArray {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Referer", referer)
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("图片下载失败 HTTP ${resp.code}")
            return resp.body?.bytes() ?: error("图片内容为空")
        }
    }

    internal fun extractFirstCalendarImageUrl(doc: Document): String? {
        val contentSelectors = listOf(
            "#vsb_content",
            "[id^=vsb_content]",
            ".v_news_content",
            ".vsb_content",
            ".wp_articlecontent",
            ".article",
            "main",
        )
        for (selector in contentSelectors) {
            val container = doc.selectFirst(selector) ?: continue
            for (img in container.select("img")) {
                val url = resolveCandidateImgUrl(img) ?: continue
                if (!isDecorativeImage(url)) return url
            }
        }
        // 回退全页查找正文上传目录图片（如 /__local/ 或 /upload/）
        for (img in doc.select("img")) {
            val url = resolveCandidateImgUrl(img) ?: continue
            val lower = url.lowercase()
            if (("/__local/" in lower || "/upload/" in lower) && !isDecorativeImage(lower)) {
                return url
            }
        }
        return null
    }

    private fun extractCalendarArticleUrl(doc: Document): String? {
        val links = doc.select("a[href]")
        val priority = links.firstOrNull { a ->
            val href = a.absUrl("href")
            href.startsWith("http") &&
                "校历" in a.text() &&
                !href.endsWith("/xlcx.htm", ignoreCase = true)
        }
        if (priority != null) return priority.absUrl("href")
        return links.firstOrNull { a ->
            val href = a.absUrl("href")
            href.startsWith("http") && "info/" in href
        }?.absUrl("href")
    }

    private fun resolveCandidateImgUrl(img: org.jsoup.nodes.Element): String? {
        for (attr in listOf("orisrc", "src", "data-original", "vurl")) {
            val abs = img.absUrl(attr).trim()
            if (abs.startsWith("http://") || abs.startsWith("https://")) return abs
        }
        return null
    }

    private fun isDecorativeImage(url: String): Boolean {
        val lower = url.lowercase()
        val badKeywords = listOf(
            "logo", "ewm", "qrcode", "wechat", "weixin", "wx",
            "icon", "btn", "banner", "foot", "head", "top",
        )
        if (badKeywords.any { it in lower }) return true
        val path = lower.substringBefore('?')
        return path.endsWith(".svg") || path.endsWith(".gif")
    }

    companion object {
        private const val KEY_IMAGE_URL = "image_url"
        private const val KEY_TITLE = "title"
        private const val KEY_UPDATED_AT = "updated_at"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    }
}
