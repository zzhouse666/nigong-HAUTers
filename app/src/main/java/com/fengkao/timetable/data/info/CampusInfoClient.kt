package com.fengkao.timetable.data.info

import android.content.Context
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.network.WebVpnCodec
import com.fengkao.timetable.data.network.WebVpnManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 信息中心条目分类。
 */
enum class CampusInfoCategory(val label: String) {
    ALL("全部"),
    ACADEMIC_SCHOOL("教务与校级"),
    DEPARTMENT("部门与后勤"),
    CAMPUS_TALK("宣讲会"),
    JOB_FAIR("双选会"),
    NEWS("工大新闻"),
}

/**
 * 信息中心统一列表条目。
 */
data class CampusInfoItem(
    val title: String,
    val url: String,
    val source: String,
    val category: CampusInfoCategory,
    val date: String = "",
    val place: String = "",
    val state: String = "",
)

/**
 * 信息中心快照缓存结果。
 */
data class CampusInfoSnapshot(
    val items: List<CampusInfoItem>,
    val fetchedAt: Long,
    val errors: List<String>,
)

class VpnAuthRequiredException(message: String) : IllegalStateException(message)

/**
 * 河南工业大学公开信息中心抓取客户端（免登录、独立 OkHttpClient，不碰教务 Cookie；
 * 当教务处/校内栏目提示需使用 VPN 访问时自动按需切入 WebVPN 通道）。
 *
 * 协议与列表源参考 XxxGBRCxxX/haut-assistant 与 XxxGBRCxxX/haut-protocol（MIT License）。
 */
class CampusInfoClient(
    context: Context,
    private val webVpn: WebVpnManager? = (context.applicationContext as? TimetableApp)?.container?.webVpn,
) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private data class SourceDef(
        val name: String,
        val url: String,
        val category: CampusInfoCategory,
        val kind: SourceKind,
        val limit: Int = 10,
    )

    private enum class SourceKind { NOTICE, NEWS, JOB }

    private val sources = listOf(
        SourceDef("教务处", "https://jwc.haut.edu.cn/index/jxdt.htm", CampusInfoCategory.ACADEMIC_SCHOOL, SourceKind.NOTICE, limit = 10),
        SourceDef("校级通知", "https://www.haut.edu.cn/xwzx/tzgg.htm", CampusInfoCategory.ACADEMIC_SCHOOL, SourceKind.NOTICE, limit = 10),
        SourceDef("工大要闻", "https://www.haut.edu.cn/xwzx/xyyw.htm", CampusInfoCategory.NEWS, SourceKind.NEWS, limit = 10),
        SourceDef("学工部", "https://xgb.haut.edu.cn/tzgg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 8),
        SourceDef("校团委", "https://youth.haut.edu.cn/xwdt/tzgg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 8),
        SourceDef("校医院", "https://hospital.haut.edu.cn/yygg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 6),
        SourceDef("后勤", "https://hqjt.haut.edu.cn/xwgg/tzgg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 6),
        SourceDef("图书馆", "https://lib.haut.edu.cn/xwgg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 6),
        SourceDef("信息化办", "https://xxb.haut.edu.cn/xwgg/tzgg.htm", CampusInfoCategory.DEPARTMENT, SourceKind.NOTICE, limit = 6),
        SourceDef("宣讲会", "https://job.haut.edu.cn/module/campustalk/nid-8781", CampusInfoCategory.CAMPUS_TALK, SourceKind.JOB, limit = 18),
        SourceDef("双选会", "https://job.haut.edu.cn/module/milkround/nid-6014", CampusInfoCategory.JOB_FAIR, SourceKind.JOB, limit = 12),
    )

    val totalSourceCount: Int get() = sources.size

    fun readCache(): CampusInfoSnapshot? {
        val raw = prefs.getString(KEY_CACHE_JSON, null) ?: return null
        return runCatching {
            val root = JSONObject(raw)
            val fetchedAt = root.optLong("fetchedAt", 0L)
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val cat = CampusInfoCategory.entries.firstOrNull { it.name == o.optString("category") }
                        ?: CampusInfoCategory.DEPARTMENT
                    add(
                        CampusInfoItem(
                            title = o.optString("title"),
                            url = o.optString("url"),
                            source = o.optString("source"),
                            category = cat,
                            date = o.optString("date"),
                            place = o.optString("place"),
                            state = o.optString("state"),
                        ),
                    )
                }
            }
            val errsArr = root.optJSONArray("errors") ?: JSONArray()
            val errs = buildList {
                for (i in 0 until errsArr.length()) {
                    val s = errsArr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
            CampusInfoSnapshot(items = items, fetchedAt = fetchedAt, errors = errs)
        }.getOrNull()
    }

    fun isCacheFresh(snapshot: CampusInfoSnapshot?): Boolean {
        if (snapshot == null || snapshot.items.isEmpty()) return false
        return System.currentTimeMillis() - snapshot.fetchedAt < CACHE_TTL_MS
    }

    /**
     * 拉取全部信息源；单源失败不阻断其余源。
     */
    suspend fun fetchAll(
        force: Boolean = false,
        onProgress: (done: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
    ): CampusInfoSnapshot = withContext(Dispatchers.IO) {
        if (!force) {
            val cached = readCache()
            if (isCacheFresh(cached)) return@withContext cached!!
        }

        val collected = ArrayList<CampusInfoItem>()
        val errors = ArrayList<String>()
        val seenUrl = HashSet<String>()

        sources.forEachIndexed { index, src ->
            withContext(Dispatchers.Main) {
                onProgress(index + 1, sources.size, src.name)
            }
            runCatching {
                val html = fetchHtml(src.url)
                val parsed = when (src.kind) {
                    SourceKind.NOTICE -> parseNotices(html, src.url, src.name, src.category, src.limit)
                    SourceKind.NEWS -> parseNews(html, src.url, src.name, src.limit)
                    SourceKind.JOB -> parseJobs(html, src.url, src.name, src.category, src.limit)
                }
                if (parsed.isEmpty()) {
                    errors.add("${src.name}：暂未解析出条目（页面可能改版）")
                } else {
                    for (item in parsed) {
                        if (seenUrl.add(item.url)) collected.add(item)
                    }
                }
            }.onFailure { e ->
                errors.add("${src.name}：${e.message ?: "读取失败"}")
            }
        }

        val sorted = collected.sortedWith(
            compareByDescending<CampusInfoItem> { it.date.ifBlank { "0000-00-00" } }
                .thenBy { it.category.ordinal },
        )
        val snap = CampusInfoSnapshot(
            items = sorted,
            fetchedAt = System.currentTimeMillis(),
            errors = errors,
        )
        if (sorted.isNotEmpty()) {
            saveCache(snap)
        }
        snap
    }

    /**
     * 抓取单篇文章的轻量正文预览（剥离脚本、样式与多余空白）。
     */
    suspend fun fetchArticlePreview(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val html = fetchHtml(url)
            if (WebVpnManager.isCampusVpnBlocked(html)) {
                throw VpnAuthRequiredException("该栏目需要校外 WebVPN 权限访问")
            }
            val doc = Jsoup.parse(html, url)
            doc.select("script, style, nav, header, footer, form, .nav, .header, .footer, .menu").remove()
            val container = doc.selectFirst(".v_news_content, #vsb_content, .article-content, .detail-content, .content, article, .main")
                ?: doc.body()
            val paragraphs = container?.select("p, li, h2, h3, tr")
                ?.map { decodeEntities(it.text()).replace('\u00a0', ' ').replace('\u3000', ' ').trim() }
                ?.filter { it.length >= 2 }
                ?.distinct()
                .orEmpty()
            val text = if (paragraphs.isNotEmpty()) {
                paragraphs.joinToString("\n\n")
            } else {
                decodeEntities(container?.text().orEmpty()).trim()
            }
            text.take(4500).ifBlank { "该页面暂无可直接预览的正文，请点击下方「在浏览器中打开」查看完整内容。" }
        }
    }

    fun browserUrlFor(url: String): String {
        val vpn = webVpn ?: return url
        return if (vpn.hasValidTicket() && WebVpnCodec.isCampusHost(url)) {
            WebVpnCodec.toProxyUrl(url)
        } else {
            url
        }
    }

    private fun saveCache(snap: CampusInfoSnapshot) {
        val arr = JSONArray()
        for (it in snap.items) {
            arr.put(
                JSONObject()
                    .put("title", it.title)
                    .put("url", it.url)
                    .put("source", it.source)
                    .put("category", it.category.name)
                    .put("date", it.date)
                    .put("place", it.place)
                    .put("state", it.state),
            )
        }
        val errs = JSONArray()
        for (e in snap.errors) errs.put(e)
        val root = JSONObject()
            .put("fetchedAt", snap.fetchedAt)
            .put("items", arr)
            .put("errors", errs)
        prefs.edit().putString(KEY_CACHE_JSON, root.toString()).apply()
    }

    private fun fetchHtml(url: String): String {
        val directResult = runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val ct = resp.header("Content-Type")
                val bytes = resp.body?.bytes() ?: ByteArray(0)
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                decodeHtmlBytes(bytes, ct)
            }
        }
        val directHtml = directResult.getOrNull()
        val blockedByVpn = directHtml != null && WebVpnManager.isCampusVpnBlocked(directHtml)
        if (directHtml != null && !blockedByVpn) {
            return directHtml
        }
        val vpn = webVpn
        if (vpn != null && WebVpnCodec.isCampusHost(url)) {
            val vpnRes = runBlocking { vpn.executeViaVpn(url) }
            if (vpnRes.isSuccess) {
                val (bytes, ct) = vpnRes.getOrThrow()
                val vpnHtml = decodeHtmlBytes(bytes, ct)
                if (!WebVpnManager.isCampusVpnBlocked(vpnHtml)) {
                    return vpnHtml
                }
            } else if (blockedByVpn) {
                throw VpnAuthRequiredException(
                    vpnRes.exceptionOrNull()?.message ?: "该栏目需要校外 WebVPN 权限访问",
                )
            }
        }
        if (blockedByVpn) {
            throw VpnAuthRequiredException("没有访问当前栏目的权限，请配置统一身份认证开启校外 WebVPN")
        }
        throw directResult.exceptionOrNull() ?: IllegalStateException("页面读取失败")
    }

    /** 智能识别网页编码：优先 HTTP Header / Meta 标签，再校验合法 UTF-8，否则回退 GB18030 */
    private fun decodeHtmlBytes(bytes: ByteArray, contentType: String?): String {
        if (bytes.isEmpty()) return ""
        val headerCharset = contentType?.let { ct ->
            Regex("charset=([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE).find(ct)?.groupValues?.get(1)
        }
        val headAscii = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        val metaCharset = Regex("<meta[^>]+charset=[\"']?([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
            .find(headAscii)?.groupValues?.get(1)
        val candidateName = (headerCharset ?: metaCharset)?.trim()
        if (!candidateName.isNullOrBlank()) {
            val cs = runCatching {
                val upper = candidateName.uppercase(Locale.ROOT)
                if (upper == "GB2312" || upper == "GBK") Charset.forName("GB18030")
                else Charset.forName(candidateName)
            }.getOrNull()
            if (cs != null) {
                return String(bytes, cs)
            }
        }
        // 未声明编码时严格检测是否合法 UTF-8；若存在非法 UTF-8 字节序列再回退 GB18030
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, Charset.forName("GB18030")) }
    }

    private fun parseNotices(
        html: String,
        baseUrl: String,
        source: String,
        category: CampusInfoCategory,
        limit: Int,
    ): List<CampusInfoItem> {
        val out = ArrayList<CampusInfoItem>()
        val seenTitle = HashSet<String>()
        // 优先限定正文区域或主列表，减少顶部导航栏干扰
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull()
        val scopedHtml = doc?.selectFirst(".main, .list, .news_list, .con_list, .n_list, .right, #content")
            ?.html() ?: html
        for (m in LINK_RE.findAll(scopedHtml)) {
            val href = decodeEntities(m.groupValues[1]).trim()
            val raw = cleanText(m.groupValues[2])
            if (href.isBlank() || raw.isBlank()) continue
            if (!NOTICE_HREF_RE.containsMatchIn(href)) continue
            if (href.contains("info/1311/", ignoreCase = true)) continue
            if (raw.length < 6 || raw.length > 100 || isNavText(raw)) continue
            val url = resolveUrl(baseUrl, href)
            val date = extractDate(raw)
            val title = DATE_RE.replace(raw, "").trim(' ', '　', '-', '·').ifBlank { raw }
            if (title.length < 4 || isNavText(title) || !seenTitle.add(title)) continue
            out.add(CampusInfoItem(title = title, url = url, source = source, category = category, date = date))
            if (out.size >= limit) break
        }
        if (out.isNotEmpty() || scopedHtml === html) return out
        for (m in LINK_RE.findAll(html)) {
            val href = decodeEntities(m.groupValues[1]).trim()
            val raw = cleanText(m.groupValues[2])
            if (href.isBlank() || raw.isBlank()) continue
            if (!NOTICE_HREF_RE.containsMatchIn(href)) continue
            if (href.contains("info/1311/", ignoreCase = true)) continue
            if (raw.length < 6 || raw.length > 100 || isNavText(raw)) continue
            val url = resolveUrl(baseUrl, href)
            val date = extractDate(raw)
            val title = DATE_RE.replace(raw, "").trim(' ', '　', '-', '·').ifBlank { raw }
            if (title.length < 4 || isNavText(title) || !seenTitle.add(title)) continue
            out.add(CampusInfoItem(title = title, url = url, source = source, category = category, date = date))
            if (out.size >= limit) break
        }
        return out
    }

    private fun parseNews(html: String, baseUrl: String, source: String, limit: Int): List<CampusInfoItem> =
        parseNotices(html, baseUrl, source, CampusInfoCategory.NEWS, limit)

    private fun parseJobs(
        html: String,
        baseUrl: String,
        source: String,
        category: CampusInfoCategory,
        limit: Int,
    ): List<CampusInfoItem> {
        val out = ArrayList<CampusInfoItem>()
        val seen = HashSet<String>()
        for (m in JOB_BLOCK_RE.findAll(html)) {
            val href = decodeEntities(m.groupValues[1]).trim()
            val block = m.groupValues[2]
            val title = cleanText(findByClass(block, "tipName"))
            if (title.isBlank()) continue
            val url = resolveUrl(baseUrl, href)
            if (!seen.add(url)) continue
            val place = stripLabel(cleanText(findByClass(block, "tipPlace")))
            val time = stripLabel(cleanText(findByClass(block, "tipTime")))
            val state = stripLabel(cleanText(findByClass(block, "tipState")))
            out.add(
                CampusInfoItem(
                    title = title,
                    url = url,
                    source = source,
                    category = category,
                    date = extractDate(time),
                    place = place,
                    state = state,
                ),
            )
            if (out.size >= limit) break
        }
        return out
    }

    private fun resolveUrl(baseUrl: String, href: String): String =
        runCatching { URI(baseUrl).resolve(href).toString() }.getOrDefault(href)

    private fun extractDate(text: String): String {
        val m = DATE_RE.find(text) ?: return ""
        val y = m.groupValues[1].toIntOrNull() ?: return ""
        val mo = m.groupValues[2].toIntOrNull() ?: return ""
        val d = m.groupValues[3].toIntOrNull() ?: return ""
        if (mo !in 1..12 || d !in 1..31) return ""
        return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d)
    }

    private fun findByClass(block: String, cls: String): String {
        val re = Regex(
            "<p[^>]*class=[\"'][^\"']*${Regex.escape(cls)}[^\"']*[\"'][^>]*>([\\s\\S]*?)</p>",
            RegexOption.IGNORE_CASE,
        )
        return re.find(block)?.groupValues?.get(1).orEmpty()
    }

    private fun stripLabel(s: String): String {
        val cnIdx = s.indexOf('：')
        if (cnIdx >= 0) return s.substring(cnIdx + 1).trim()
        val enIdx = s.indexOf(':')
        if (enIdx >= 0) return s.substring(enIdx + 1).trim()
        return s.trim()
    }

    private fun cleanText(raw: String): String =
        decodeEntities(TAG_RE.replace(raw, ""))
            .replace('\u00a0', ' ')
            .replace('\u3000', ' ')
            .replace(WS_RE, " ")
            .trim()

    private fun decodeEntities(s: String): String {
        if (s.isEmpty()) return s
        var t = HEX_ENTITY_RE.replace(s) { m ->
            val cp = m.groupValues[1].toIntOrNull(16)
            if (cp == null || cp <= 0 || cp > 0x10FFFF) m.value else String(Character.toChars(cp))
        }
        t = DEC_ENTITY_RE.replace(t) { m ->
            val cp = m.groupValues[1].toIntOrNull()
            if (cp == null || cp <= 0 || cp > 0x10FFFF) m.value else String(Character.toChars(cp))
        }
        return t.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace("&ensp;", " ")
            .replace("&emsp;", " ")
            .replace("&middot;", "·")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&mdash;", "—")
            .replace("&hellip;", "…")
    }

    private fun isNavText(s: String): Boolean {
        if (s.startsWith("更多") || s.startsWith("返回") || s.startsWith("点击")) return true
        return s in NAV_WORDS
    }

    private companion object {
        const val PREFS_NAME = "campus_info_center_v1"
        const val KEY_CACHE_JSON = "cache_json"
        const val CACHE_TTL_MS = 60 * 60 * 1000L
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0 Safari/537.36"

        val DATE_RE = Regex("(20\\d{2})\\s*[年./-]\\s*(\\d{1,2})\\s*[月./-]\\s*(\\d{1,2})\\s*日?")
        val LINK_RE = Regex("<a[^>]+href=[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
        val JOB_BLOCK_RE = Regex(
            "<a[^>]+href=[\"']([^\"']*(?:campustalkdetail|milkrounddetail)[^\"']*)[\"'][^>]*>([\\s\\S]*?)</a>",
            RegexOption.IGNORE_CASE,
        )
        val NOTICE_HREF_RE = Regex("(info/|content|\\.htm|/index/)", RegexOption.IGNORE_CASE)
        val TAG_RE = Regex("<[^>]+>")
        val WS_RE = Regex("\\s+")
        val HEX_ENTITY_RE = Regex("&#x([0-9a-fA-F]{1,6});")
        val DEC_ENTITY_RE = Regex("&#(\\d{1,7});")
        val NAV_WORDS = setOf(
            "学校首页", "网站首页", "教务首页", "联系我们", "网站地图", "学校概况", "信息公开",
            "访客预约", "教学应用系统", "综合教务", "云上工大APP", "服务门户", "正版软件",
            "旧版入口", "VPN服务", "学校邮箱",
        )
    }
}
