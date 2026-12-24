package com.fengkao.timetable.data.library

import android.content.Context
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.network.WebVpnCodec
import com.fengkao.timetable.data.network.WebVpnManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** 统一业务返回 */
sealed class LibResult<out T> {
    data class Ok<T>(val data: T) : LibResult<T>()
    data class NeedLogin(val message: String) : LibResult<Nothing>()
    data class Fail(val message: String) : LibResult<Nothing>()
}

// ===================================== OPAC 模型 =====================================

data class OpacHolding(
    val callNo: String,
    val barCode: String,
    val locaCode: String,
    val library: String,
    val location: String,
    val tempLocation: String,
    val status: String,
    val itemsAvailable: Int,
    val itemsCount: Int,
    val totalCircTimes: Int,
    val vol: String,
) {
    val canBorrow: Boolean get() = status.contains("可借") || itemsAvailable > 0
    val where: String get() = tempLocation.ifBlank { location }.ifBlank { library }
}

data class OpacBook(
    val bibId: String,
    val title: String,
    val author: String,
    val publisher: String,
    val year: String,
    val isbn: String,
    val callnos: List<String>,
    val abstractText: String,
    val itemCount: Int,
    val circCount: Int,
    val coverUrl: String = "",
    val holdings: List<OpacHolding> = emptyList(),
) {
    val callnoText: String get() = callnos.joinToString(" / ")
    val locationSummary: String
        get() {
            val best = holdings.firstOrNull { it.canBorrow } ?: holdings.firstOrNull() ?: return ""
            val state = if (best.canBorrow) "可借" else best.status.ifBlank { "馆藏" }
            return "${best.where.ifBlank { "馆藏地未标注" }} · $state"
        }
}

data class OpacSearchPage(
    val total: Int,
    val books: List<OpacBook>,
)

data class OpacBookDetail(
    val fields: List<Pair<String, String>>,
    val holdings: List<OpacHolding>,
    val trend: List<Pair<String, Int>>,
    val qrText: String,
)

// ===================================== 读者服务模型 =====================================

data class ReaderLoan(
    val title: String,
    val author: String,
    val barCode: String,
    val callNo: String,
    val bibId: String,
    val loanDate: String,
    val dueDate: String,
    val returnDate: String,
    val renewTimes: String,
    val canRenewTimes: String,
)

data class ReaderViolation(
    val title: String,
    val barCode: String,
    val callNo: String,
    val location: String,
    val amount: String,
    val paidAmount: String,
    val status: String,
    val date: String,
    val note: String,
)

data class ReaderCircRule(
    val name: String,
    val desc: String,
    val limitCount: String,
    val lendDay: String,
)

data class ReaderSnapshot(
    val info: List<Pair<String, String>>,
    val loans: List<ReaderLoan>,
    val expiring: List<ReaderLoan>,
    val history: List<ReaderLoan>,
    val violations: List<ReaderViolation>,
    val rules: List<ReaderCircRule>,
)

// ===================================== 智慧空间模型 =====================================

data class WsCaptcha(val uuid: String, val imageBase64: String)

data class WsBuilding(val id: Int, val name: String)

data class WsLayer(val id: Int, val name: String, val buildingId: Int, val isOpen: Boolean)

data class WsRegion(
    val id: Int,
    val layerId: Int,
    val buildingId: Int,
    val layerName: String,
    val name: String,
    val openTime: String,
    val closeTime: String,
    val canBook: Boolean,
    val available: Int,
    val total: Int,
    val continuity: Boolean,
) {
    val countText: String get() = "可约 $available / $total"
}

data class WsDefaultTime(
    val canSetTime: Boolean,
    val startTime: String,
    val endTime: String,
    val startDate: String,
    val endDate: String,
)

/** 归一化后的同一天预约时段（均为 yyyy-MM-dd HH:mm:ss） */
data class WsResolvedTimeRange(
    val dateStr: String,
    val startDateTime: String,
    val endDateTime: String,
    val startHHmm: String,
    val endHHmm: String,
    val closedToday: Boolean = false,
)

data class WsSeat(
    val id: Int,
    val name: String,
    val shortLabel: String,
    val status: String,
    val can: Boolean,
    val regionId: Int,
    val regionName: String,
    val layerId: Int,
) {
    /** 桌号（如 "01桌"），去掉多余空格以保证分组一致 */
    val tableNo: String
        get() = Regex("(\\d+\\s*[桌号排])").find(name)?.groupValues?.get(1)?.replace(Regex("\\s+"), "").orEmpty()

    /** 按桌号数字升序排列，无数字桌号的排在最后 */
    val tableSortOrder: Int
        get() = Regex("(\\d+)").find(tableNo)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE

    /** 座位编号字母（优先用服务端 seatShortName，如 A..F） */
    val seatLetter: String
        get() = shortLabel.ifBlank {
            Regex("([A-Za-z])\\s*座?$").find(name)?.groupValues?.get(1).orEmpty()
        }.trim()

    /** 单桌胶囊内显示的座号文案，如 "A座" */
    val seatChipText: String
        get() = when {
            seatLetter.isNotBlank() -> if (seatLetter.endsWith("座")) seatLetter else "${seatLetter}座"
            else -> name.substringAfterLast(' ').ifBlank { name.take(6) }
        }

    /** 无桌号兜底网格用的完整短标签 */
    val displayLabel: String
        get() = when {
            tableNo.isNotBlank() && seatLetter.isNotBlank() -> "$tableNo ${seatChipText}"
            else -> tableNo.ifBlank { shortLabel }.ifBlank { name.take(10) }
        }
}

data class WsRoom(
    val id: Int,
    val name: String,
    val area: String,
    val size: String,
    val building: String,
    val layer: String,
    val status: String,
    val usedByDept: String,
) {
    val specText: String
        get() = listOf(area, size).filter { it.isNotBlank() }.joinToString(" · ")
}

data class WsRoomStat(val all: Int, val booking: Int)

data class WsSeatRule(
    val signInBeforeStartMin: Int = 10,
    val signInAfterStartMin: Int = 70,
    val cancelBeforeStartHour: Int = 0,
)

data class WsBooking(
    val id: String,
    val what: String,
    val where: String,
    val start: String,
    val end: String,
    val status: String,
    val descr: String,
    val isRoom: Boolean,
    val seatId: Int,
    val regionId: Int,
) {
    val statusText: String
        get() {
            val cleanDescr = descr.trim().takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }.orEmpty()
            return cleanDescr.ifBlank {
                when (status.trim()) {
                    "1" -> "已预约"
                    "2", "1000" -> "已签到"
                    "3" -> "临时离开"
                    "4" -> "已回到座位"
                    "5" -> "已取消"
                    "6" -> "正常签退"
                    "7" -> "已违约"
                    "" -> "状态未知"
                    else -> "状态码 $status"
                }
            }
        }

    /** 是否属于「用户取消预约」记录，列表与存长图统一过滤展示 */
    val isUserCancelled: Boolean
        get() = status.trim() == "5" || descr.contains("取消") || statusText.contains("取消")

    val timeRangeText: String
        get() {
            val s = trimSeconds(start)
            val e = trimSeconds(end)
            if (s.isBlank() && e.isBlank()) return ""
            if (s.length >= 16 && e.length >= 16 && s.substring(0, 10) == e.substring(0, 10)) {
                return "$s → ${e.substring(11, 16)}"
            }
            return listOf(s, e).filter { it.isNotBlank() }.joinToString(" → ")
        }

    private fun trimSeconds(s: String): String {
        val t = s.trim()
        if (t.equals("null", ignoreCase = true)) return ""
        return if (t.length >= 19 && t[10] == ' ') t.substring(0, 16) else t
    }
}

/**
 * 河南工业大学图书馆全套协议客户端（独立 CookieJar 与 Token 存储，绝不污染教务会话）：
 * - OPAC 书目检索与详情（libspace.haut.edu.cn，免登录）
 * - CAS 读者服务（libspace.haut.edu.cn/meta-local/opac/users/）
 * - 智慧空间约座与研讨间（wslib.haut.edu.cn/stage-api/）
 *
 * 接口协议与字段解析参考 XxxGBRCxxX/haut-assistant 与 XxxGBRCxxX/haut-protocol（MIT License）。
 */
class LibraryClient(
    context: Context,
    private val webVpn: WebVpnManager? = (context.applicationContext as? TimetableApp)?.container?.webVpn,
) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val opacJar = IsolatedCookieJar(prefs, KEY_OPAC_COOKIES)

    private val opacHttp: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(opacJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val wsHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    var serverTimeOffsetMs: Long = 0L
        private set

    fun serverNowMs(): Long = System.currentTimeMillis() + serverTimeOffsetMs

    @Volatile
    private var cachedRule: WsSeatRule? = null

    private fun syncServerTimeFromHeader(dateHeader: String?) {
        if (dateHeader.isNullOrBlank()) return
        runCatching {
            val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("GMT")
            }
            val serverMs = fmt.parse(dateHeader.trim())?.time ?: return
            serverTimeOffsetMs = serverMs - System.currentTimeMillis()
        }
    }

    // ---------- 会话状态 ----------

    fun hasOpacSession(): Boolean = opacJar.hasDomainCookies(OPAC_HOST)

    fun logoutOpac() {
        opacJar.clear()
    }

    var wsToken: String
        get() = prefs.getString(KEY_WS_TOKEN, "").orEmpty()
        private set(value) {
            prefs.edit().putString(KEY_WS_TOKEN, value.trim()).apply()
        }

    fun hasWsSession(): Boolean = wsToken.isNotBlank()

    fun logoutWs() {
        wsToken = ""
    }

    fun saveOpacCookieHeader(rawCookieHeader: String) {
        opacJar.importHeader(OPAC_HOST, rawCookieHeader)
    }

    // ---------- OPAC 书目检索（免登录） ----------

    suspend fun searchBooks(
        keyword: String,
        field: String = "all",
        sortField: String = "relevance",
        page: Int = 1,
        pageSize: Int = 20,
    ): LibResult<OpacSearchPage> = withContext(Dispatchers.IO) {
        val kw = keyword.trim()
        if (kw.isEmpty()) return@withContext LibResult.Ok(OpacSearchPage(0, emptyList()))
        val body = JSONObject()
            .put("page", page.coerceAtLeast(1))
            .put("pageSize", pageSize.coerceIn(5, 40))
            .put("indexName", "idx.opac")
            .put("sortField", sortField)
            .put("sortType", "desc")
            .put("collapseField", "groupId")
            .put(
                "queryFieldList",
                JSONArray().put(
                    JSONObject()
                        .put("logic", 0)
                        .put("field", field)
                        .put("values", JSONArray().put(kw))
                        .put("operator", "*"),
                ),
            )
            .put("filterFieldList", JSONArray())
            .toString()

        when (val raw = postJson(opacHttp, "$OPAC_BASE/meta-local/opac/search/", body, mapOf("Referer" to OPAC_REFERER))) {
            is LibResult.Ok -> {
                val parsed = parseSearchPage(raw.data)
                    ?: return@withContext diagnoseOpacHtml(raw.data)
                // 批量补封面（失败不影响列表展示）
                val ids = parsed.books.map { it.bibId }.filter { it.isNotBlank() }
                val coverMap = if (ids.isNotEmpty()) fetchCovers(ids) else emptyMap()
                val enriched = parsed.books.map { b ->
                    val cov = coverMap[b.bibId].orEmpty()
                    if (cov.isNotBlank()) b.copy(coverUrl = cov) else b
                }
                LibResult.Ok(parsed.copy(books = enriched))
            }
            is LibResult.NeedLogin -> raw
            is LibResult.Fail -> raw
        }
    }

    private fun fetchCovers(bibIds: List<String>): Map<String, String> = runCatching {
        val body = JSONObject().put("bibIds", JSONArray(bibIds)).toString()
        val res = postJson(opacHttp, "$OPAC_BASE/meta-local/opac/search/extend3", body, mapOf("Referer" to OPAC_REFERER))
        if (res !is LibResult.Ok) return emptyMap()
        val root = JSONObject(res.data)
        val data = root.optJSONObject("data") ?: return emptyMap()
        val out = HashMap<String, String>()
        for (id in bibIds) {
            val arr = data.optJSONArray(id) ?: continue
            val first = arr.optJSONObject(0) ?: continue
            val img = first.optString("imageUrl").trim()
            if (img.startsWith("http")) out[id] = img
        }
        out
    }.getOrDefault(emptyMap())

    suspend fun fetchBookDetail(bibId: String): LibResult<OpacBookDetail> = withContext(Dispatchers.IO) {
        val detailRaw = getText(
            opacHttp,
            "$OPAC_BASE/meta-local/opac/bibs/$bibId/infos?detail=true&isMobile=0",
            mapOf("Referer" to OPAC_REFERER),
        )
        val fields = if (detailRaw is LibResult.Ok) parseDetailFields(detailRaw.data) else emptyList()

        val holdRaw = getText(
            opacHttp,
            "$OPAC_BASE/meta-local/opac/bibs/$bibId/holdings?isMobile=0&relateStat=1",
            mapOf("Referer" to OPAC_REFERER),
        )
        val holdings = if (holdRaw is LibResult.Ok) {
            runCatching {
                val root = JSONObject(holdRaw.data)
                val data = root.optJSONObject("data")
                val rawStr = data?.optString("holdings").orEmpty()
                parseHoldingsString(rawStr)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val trendRaw = getText(
            opacHttp,
            "$OPAC_BASE/meta-local/opac/bibs/$bibId/trend",
            mapOf("Referer" to OPAC_REFERER),
        )
        val trend = if (trendRaw is LibResult.Ok) parseTrend(trendRaw.data) else emptyList()

        val qrRaw = getText(
            opacHttp,
            "$OPAC_BASE/meta-local/opac/bibs/$bibId/qr",
            mapOf("Referer" to OPAC_REFERER),
        )
        val qrText = if (qrRaw is LibResult.Ok) parseQrText(qrRaw.data) else ""

        if (fields.isEmpty() && holdings.isEmpty() && trend.isEmpty() && qrText.isBlank()) {
            val errMsg = (detailRaw as? LibResult.Fail)?.message ?: "未读取到书目详情（可能需校园网访问）"
            LibResult.Fail(errMsg)
        } else {
            LibResult.Ok(OpacBookDetail(fields, holdings, trend, qrText))
        }
    }

    // ---------- OPAC CAS 登录与读者服务 ----------

    suspend fun loginOpacCas(studentNo: String, password: String): LibResult<String> = withContext(Dispatchers.IO) {
        val sno = studentNo.trim()
        if (sno.isEmpty() || password.isEmpty()) return@withContext LibResult.Fail("请填写学号与统一认证密码")
        val entry = "$OPAC_BASE/meta-local/opac/cas/rosetta"
        val (pageUrl, html) = try {
            val req = Request.Builder()
                .url(entry)
                .header("User-Agent", UA)
                .get()
                .build()
            opacHttp.newCall(req).execute().use { r ->
                r.request.url.toString() to r.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            return@withContext LibResult.Fail("连接统一身份认证失败：${e.message ?: "请检查校园网或网络状态"}")
        }

        val doc = Jsoup.parse(html, pageUrl)
        val form = doc.select("form").firstOrNull { f ->
            f.id() == "fm1" || f.attr("action").contains("/cas/", true) || f.selectFirst("input[name=username]") != null
        }
        if (form == null) {
            return@withContext if (hasOpacSession() && pageUrl.contains(OPAC_HOST)) {
                LibResult.Ok("图书馆读者会话有效")
            } else {
                LibResult.Fail("未找到统一认证表单，可能页面已改版或需先连接校园网")
            }
        }

        if (html.contains("验证码") && form.selectFirst("img[src*=captcha], img[src*=verify], input[name*=captcha]") != null) {
            return@withContext LibResult.Fail("统一认证本次要求输入图形验证码，请稍后再试或使用网页登录")
        }

        val encodedPwd = "{gilight}_" + Base64.getEncoder().encodeToString(password.toByteArray(Charsets.UTF_8))
        val rawAction = form.attr("action").trim()
        val actionUrl = if (rawAction.isBlank()) pageUrl else runCatching { URI(pageUrl).resolve(rawAction).toString() }.getOrDefault(pageUrl)
        val lt = form.selectFirst("input[name=lt]")?.attr("value").orEmpty()
        val execution = form.selectFirst("input[name=execution]")?.attr("value").orEmpty().ifBlank { "e1s1" }
        val eventId = form.selectFirst("input[name=_eventId]")?.attr("value").orEmpty().ifBlank { "submit" }

        val fb = FormBody.Builder()
            .add("username", sno)
            .add("password", encodedPwd)
            .add("execution", execution)
            .add("_eventId", eventId)
        if (lt.isNotBlank()) fb.add("lt", lt)

        val (finalUrl, afterHtml) = try {
            val req = Request.Builder()
                .url(actionUrl)
                .header("User-Agent", UA)
                .header("Referer", pageUrl)
                .post(fb.build())
                .build()
            opacHttp.newCall(req).execute().use { r ->
                r.request.url.toString() to r.body?.string().orEmpty()
            }
        } catch (e: Exception) {
            return@withContext LibResult.Fail("提交认证失败：${e.message ?: "网络异常"}")
        }

        if (afterHtml.contains("input") && afterHtml.contains("execution") && afterHtml.contains("password")) {
            val errDoc = Jsoup.parse(afterHtml)
            val errText = errDoc.selectFirst(".errors, #msg, .alert-danger, .error")?.text()?.trim().orEmpty()
            return@withContext LibResult.Fail(errText.ifBlank { "统一认证未通过（请核对学号与统一认证密码）" })
        }

        if (finalUrl.contains(OPAC_HOST) && hasOpacSession()) {
            LibResult.Ok("图书馆读者登录成功")
        } else {
            LibResult.Fail("统一认证已完成，但图书馆未下发会话 Cookie（可能不在校园网环境）")
        }
    }

    suspend fun fetchReaderSnapshot(autoReloginIfSaved: Boolean = true): LibResult<ReaderSnapshot> = withContext(Dispatchers.IO) {
        val headers = mapOf(
            "X-Hw-Lang" to "chi",
            "X-Requested-With" to "XMLHttpRequest",
            "Referer" to "$OPAC_BASE/space/reader",
        )
        var infoRes = getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/info", headers)
        val needLogin = infoRes is LibResult.NeedLogin ||
            (infoRes is LibResult.Ok && looksLikeLoginHtml(infoRes.data))
        if (needLogin) {
            if (autoReloginIfSaved && webVpn?.hasCredentials() == true) {
                val relogin = loginOpacCas(webVpn.savedAccount(), webVpn.savedPassword())
                if (relogin is LibResult.Ok) {
                    infoRes = getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/info", headers)
                } else {
                    return@withContext LibResult.NeedLogin("读者登录态已过期且自动重登未通过：${(relogin as? LibResult.Fail)?.message.orEmpty()}")
                }
            } else {
                return@withContext LibResult.NeedLogin("读者登录态已过期，请使用统一身份认证登录")
            }
        }
        if (infoRes is LibResult.NeedLogin) return@withContext infoRes
        if (infoRes is LibResult.Ok && looksLikeLoginHtml(infoRes.data)) {
            return@withContext LibResult.NeedLogin("读者登录态已过期，请重新登录")
        }

        val info = if (infoRes is LibResult.Ok) parseUserInfo(infoRes.data) else emptyList()
        val loans = parseLoanPage(getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/loans?page=1&pageSize=30", headers))
        val expiring = parseLoanPage(getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/overdue_soon_page?page=1&pageSize=30", headers))
        val history = parseLoanPage(getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/loan_hists?page=1&pageSize=30", headers))
        val violations = parseViolationPage(getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/volts?page=1&pageSize=30", headers))
        val rules = parseCircRules(getText(opacHttp, "$OPAC_BASE/meta-local/opac/users/circrules", headers))

        if (info.isEmpty() && loans.isEmpty() && history.isEmpty() && infoRes is LibResult.Fail) {
            return@withContext infoRes
        }
        LibResult.Ok(
            ReaderSnapshot(
                info = info,
                loans = loans,
                expiring = expiring,
                history = history,
                violations = violations,
                rules = rules,
            ),
        )
    }

    suspend fun loginOpacWithSavedAuth(fallbackAccount: String = ""): LibResult<String> {
        val vpn = webVpn ?: return LibResult.Fail("未初始化统一身份认证容器")
        val acc = vpn.savedAccount(fallbackAccount)
        val pwd = vpn.savedPassword()
        if (acc.isBlank() || pwd.isBlank()) {
            return LibResult.NeedLogin("请先填写统一身份认证学号与密码")
        }
        return loginOpacCas(acc, pwd)
    }

    // ---------- 智慧空间（wslib）登录与约座/研讨间 ----------

    /** 校验当前已保存的智慧空间 Token 是否仍然有效；返回 false/NeedLogin 时自动清空过期 Token */
    suspend fun validateWsSession(): LibResult<Boolean> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.Ok(false)
        when (val r = getText(wsHttp, "$WS_BASE/stage-api/getInfo", wsAuthHeaders())) {
            is LibResult.Ok -> {
                val root = runCatching { JSONObject(r.data) }.getOrNull()
                val code = root?.optInt("code", 200) ?: 500
                if (code == 200) {
                    LibResult.Ok(true)
                } else {
                    if (code == 401) logoutWs()
                    LibResult.NeedLogin(root?.optString("msg").orEmpty().ifBlank { "智慧空间登录态已过期，请重新登录" })
                }
            }
            is LibResult.NeedLogin -> {
                logoutWs()
                r
            }
            is LibResult.Fail -> r
        }
    }

    suspend fun fetchWsCaptcha(): LibResult<WsCaptcha> = withContext(Dispatchers.IO) {
        when (val r = getText(wsHttp, "$WS_BASE/stage-api/captchaImage", mapOf("Referer" to WS_REFERER))) {
            is LibResult.Ok -> runCatching {
                val root = JSONObject(r.data)
                val uuid = root.optString("uuid").trim()
                val img = root.optString("img").trim()
                if (uuid.isBlank() || img.isBlank()) LibResult.Fail("验证码响应缺少字段")
                else LibResult.Ok(WsCaptcha(uuid, img))
            }.getOrElse { LibResult.Fail("验证码解析失败：${it.message}") }
            is LibResult.NeedLogin -> r
            is LibResult.Fail -> r
        }
    }

    suspend fun loginWs(studentNo: String, password: String, code: String, uuid: String): LibResult<String> =
        withContext(Dispatchers.IO) {
            val cleanNo = studentNo.trim()
            val body = JSONObject()
                .put("username", cleanNo)
                .put("password", password)
                .put("code", code.trim())
                .put("uuid", uuid)
                .toString()
            when (val r = postJson(wsHttp, "$WS_BASE/stage-api/login", body, mapOf("Referer" to WS_REFERER))) {
                is LibResult.Ok -> runCatching {
                    val root = JSONObject(r.data)
                    val token = root.optString("token").trim()
                    if (token.isNotBlank()) {
                        wsToken = token
                        // 登录成功后自动把统一身份认证学号密码加密保存到本机，供图书馆借阅与 WebVPN 复用
                        if (cleanNo.isNotBlank() && password.isNotBlank()) {
                            webVpn?.saveCredentials(cleanNo, password)
                        }
                        LibResult.Ok(root.optString("msg").ifBlank { "智慧空间登录成功" })
                    } else {
                        LibResult.Fail(root.optString("msg").ifBlank { "登录失败，请核对学号、密码与算式验证码" })
                    }
                }.getOrElse { LibResult.Fail("登录响应解析失败") }
                is LibResult.NeedLogin -> r
                is LibResult.Fail -> r
            }
        }

    private fun wsAuthHeaders(): Map<String, String> = buildMap {
        put("Referer", WS_REFERER)
        if (wsToken.isNotBlank()) put("Authorization", "Bearer $wsToken")
    }

    suspend fun fetchSeatStructure(): LibResult<Pair<List<WsBuilding>, List<WsRegion>>> = withContext(Dispatchers.IO) {
        val bRes = getText(wsHttp, "$WS_BASE/stage-api/api/seatbook/layout/building", mapOf("Referer" to WS_REFERER))
        if (bRes !is LibResult.Ok) return@withContext bRes as LibResult<Nothing>
        val buildings = parseRows(bRes.data, "builderInfo", "data", "rows")?.mapNotNull { o ->
            val id = o.optInt("id", 0)
            val name = o.optString("buildingName").ifBlank { o.optString("name") }.trim()
            if (id <= 0 || name.isBlank()) null else WsBuilding(id, name)
        }.orEmpty()
        if (buildings.isEmpty()) return@withContext LibResult.Fail("未读取到图书馆馆舍信息（可能不在校园网）")

        val layerMap = HashMap<Int, WsLayer>()
        for (b in buildings) {
            val lRes = getText(wsHttp, "$WS_BASE/stage-api/api/seatbook/layout/layer?buildingid=${b.id}", mapOf("Referer" to WS_REFERER))
            if (lRes is LibResult.Ok) {
                parseRows(lRes.data, "layerList", "data", "rows")?.forEach { o ->
                    val id = o.optInt("id", 0)
                    val isOpen = o.optInt("isOpen", 1) != 0
                    if (id > 0) {
                        layerMap[id] = WsLayer(
                            id = id,
                            name = o.optString("layerName").ifBlank { o.optString("name") }.trim(),
                            buildingId = b.id,
                            isOpen = isOpen,
                        )
                    }
                }
            }
        }

        val dtRes = fetchDefaultTime(0)
        val range = resolveServerBookingRange((dtRes as? LibResult.Ok)?.data)
        val regionUrl = "$WS_BASE/stage-api/api/seatbook/layout/region" +
            "?starttime=${enc(ensureSeconds(range.startDateTime))}&endtime=${enc(ensureSeconds(range.endDateTime))}"
        val rRes = getText(wsHttp, regionUrl, mapOf("Referer" to WS_REFERER))
        if (rRes !is LibResult.Ok) return@withContext rRes as LibResult<Nothing>
        val regions = parseRows(rRes.data, "regionList", "data", "rows")?.mapNotNull { o ->
            val id = o.optInt("id", 0)
            val layerId = o.optInt("buildingLayerId", o.optInt("layerId", 0))
            val layer = layerMap[layerId]
            if (id <= 0) return@mapNotNull null
            WsRegion(
                id = id,
                layerId = layerId,
                buildingId = layer?.buildingId ?: 0,
                layerName = layer?.name.orEmpty(),
                name = o.optString("regionName").ifBlank { o.optString("name") }.trim(),
                openTime = o.optCleanString("openDate").ifBlank { o.optCleanString("openTime") }.ifBlank { "07:30" },
                closeTime = o.optCleanString("closeDate").ifBlank { o.optCleanString("closeTime") }.ifBlank { "22:00" },
                canBook = o.optBoolean("can", false) && (layer?.isOpen != false),
                available = o.optInt("cannum", 0),
                total = o.optInt("num", 0),
                continuity = o.optInt("isContinuity", 0) == 1 || o.optBoolean("isContinuity", false),
            )
        }.orEmpty()

        LibResult.Ok(buildings to regions)
    }

    /** 获取智慧空间官方签到与取消规则（r1013/r1005/r1009）并缓存 */
    suspend fun fetchSeatRule(force: Boolean = false): LibResult<WsSeatRule> = withContext(Dispatchers.IO) {
        cachedRule?.takeIf { !force }?.let { return@withContext LibResult.Ok(it) }
        when (val r = getText(wsHttp, "$WS_BASE/stage-api/api/seatbook/layout/rule", mapOf("Referer" to WS_REFERER))) {
            is LibResult.Ok -> runCatching {
                val root = JSONObject(r.data)
                val ruleObj = root.optJSONObject("rule") ?: JSONObject()
                val parsed = WsSeatRule(
                    signInBeforeStartMin = ruleObj.optString("r1013").toIntOrNull()?.coerceIn(0, 60) ?: 10,
                    signInAfterStartMin = ruleObj.optString("r1005").toIntOrNull()?.coerceIn(10, 240) ?: 70,
                    cancelBeforeStartHour = ruleObj.optString("r1009").toIntOrNull()?.coerceIn(0, 24) ?: 0,
                )
                cachedRule = parsed
                LibResult.Ok(parsed)
            }.getOrElse { LibResult.Ok(cachedRule ?: WsSeatRule()) }
            is LibResult.NeedLogin -> r
            is LibResult.Fail -> cachedRule?.let { LibResult.Ok(it) } ?: r
        }
    }

    suspend fun fetchDefaultTime(regionId: Int = 0): LibResult<WsDefaultTime> = withContext(Dispatchers.IO) {
        val url = if (regionId > 0) {
            "$WS_BASE/stage-api/api/seatbook/layout/getDefaultTime?regionid=$regionId"
        } else {
            "$WS_BASE/stage-api/api/seatbook/layout/getDefaultTime"
        }
        when (val r = getText(wsHttp, url, mapOf("Referer" to WS_REFERER))) {
            is LibResult.Ok -> runCatching {
                val root = JSONObject(r.data)
                if (root.has("code") && root.optInt("code", 200) != 200) {
                    return@withContext LibResult.Fail(root.optString("msg").ifBlank { "无法获取可约时段" })
                }
                val d = root.optJSONObject("data") ?: root
                LibResult.Ok(
                    WsDefaultTime(
                        canSetTime = d.optString("isCanSetTime").trim() != "0" && d.optInt("isCanSetTime", 1) != 0,
                        startTime = d.optCleanString("startTime").ifBlank { d.optCleanString("starttime") },
                        endTime = d.optCleanString("endTime").ifBlank { d.optCleanString("endtime") },
                        startDate = d.optCleanString("startDate"),
                        endDate = d.optCleanString("endDate"),
                    ),
                )
            }.getOrElse { LibResult.Fail("默认时段解析失败") }
            is LibResult.NeedLogin -> r
            is LibResult.Fail -> r
        }
    }

    suspend fun fetchSeats(regionId: Int, start: String, end: String, onlyCan: Boolean = true): LibResult<List<WsSeat>> =
        withContext(Dispatchers.IO) {
            if (regionId <= 0) return@withContext LibResult.Fail("无效区域 ID")
            // 服务端仅在 isCan=1 返回可约座位；isCan=0 会被判定为仅不可约（返回空），全部座位须省略 isCan
            val url = "$WS_BASE/stage-api/api/seatbook/layout/query?regionid=$regionId" +
                "&starttime=${enc(ensureSeconds(start))}&endtime=${enc(ensureSeconds(end))}" +
                if (onlyCan) "&isCan=1" else ""
            when (val r = getText(wsHttp, url, mapOf("Referer" to WS_REFERER))) {
                is LibResult.Ok -> {
                    val rows = parseRows(r.data, "seatList", "data", "rows")
                        ?: return@withContext LibResult.Fail(msgOf(r.data).ifBlank { "当前时段暂不可查询座位图" })
                    val seats = rows.mapNotNull { o ->
                        val id = o.optInt("id", o.optInt("seatId", 0))
                        if (id <= 0) return@mapNotNull null
                        val canFlag = o.optInt("isCan", 0) == 1 || o.optBoolean("isCan", false)
                        val seatName = o.optString("seatName").ifBlank { o.optString("name") }.trim()
                        val shortLabel = o.optString("seatShortName")
                            .ifBlank { o.optString("seatShort") }
                            .ifBlank { o.optString("code") }
                            .ifBlank { Regex("([A-Za-z])\\s*座?$").find(seatName)?.groupValues?.get(1).orEmpty() }
                            .trim()
                        WsSeat(
                            id = id,
                            name = seatName,
                            shortLabel = shortLabel,
                            status = o.optString("status").ifBlank { o.optString("seatStatus") },
                            can = canFlag,
                            regionId = o.optInt("regionId", o.optInt("buildingLayerRegionId", regionId)),
                            regionName = o.optString("regionName"),
                            layerId = o.optInt("layerId", o.optInt("buildingLayerId", 0)),
                        )
                    }
                    LibResult.Ok(seats)
                }
                is LibResult.NeedLogin -> r
                is LibResult.Fail -> r
            }
        }

    suspend fun fetchRooms(): LibResult<Pair<WsRoomStat?, List<WsRoom>>> = withContext(Dispatchers.IO) {
        val statRes = getText(wsHttp, "$WS_BASE/stage-api/api/haizhiscreen/room/statistics", mapOf("Referer" to WS_REFERER))
        val stat = if (statRes is LibResult.Ok) {
            runCatching {
                val root = JSONObject(statRes.data)
                val d = root.optJSONObject("data") ?: root
                WsRoomStat(d.optInt("all", 0), d.optInt("booking", 0))
            }.getOrNull()
        } else {
            null
        }
        val listRes = getText(wsHttp, "$WS_BASE/stage-api/api/haizhiscreen/room/list?pageNum=1&pageSize=50", mapOf("Referer" to WS_REFERER))
        if (listRes !is LibResult.Ok) return@withContext listRes as LibResult<Nothing>
        val rooms = parseRows(listRes.data, "rows", "data")?.mapNotNull { o ->
            val id = o.optInt("id", o.optInt("roomId", 0))
            if (id <= 0) return@mapNotNull null
            // 仅展示借用单位，绝不显示个人姓名或手机号
            val dept = o.optJSONObject("stsBookingInfo")?.optString("deptName").orEmpty()
            WsRoom(
                id = id,
                name = o.optString("roomName").ifBlank { o.optString("name") }.trim(),
                area = o.optString("roomArea"),
                size = o.optString("roomSize").let { if (it.isNotBlank() && !it.endsWith("人")) "${it}人" else it },
                building = o.optString("buildingName"),
                layer = o.optString("layerName"),
                status = o.optString("status"),
                usedByDept = dept,
            )
        }.orEmpty()
        LibResult.Ok(stat to rooms)
    }

    suspend fun bookSeat(seatId: Int, start: String, end: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        val url = "$WS_BASE/stage-api/api/seatbook/user/addbooking?channel=$WS_CHANNEL&seatid=$seatId" +
            "&starttime=${enc(ensureSeconds(start))}&endtime=${enc(ensureSeconds(end))}"
        wsAction(url)
    }

    suspend fun randomSeat(regionId: Int, start: String, end: String, layerId: Int = 0): LibResult<String> =
        withContext(Dispatchers.IO) {
            if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
            val url = "$WS_BASE/stage-api/api/seatbook/user/random?channel=$WS_CHANNEL&regionId=$regionId&layerid=$layerId" +
                "&starttime=${enc(ensureSeconds(start))}&endtime=${enc(ensureSeconds(end))}"
            wsAction(url)
        }

    suspend fun cancelSeat(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/cancel?bookingid=${enc(bookingId)}&channelType=$WS_CHANNEL")
    }

    suspend fun signInSeat(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/signin?bookingid=${enc(bookingId)}&channelType=$WS_CHANNEL&positionType=1")
    }

    suspend fun leaveShortSeat(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/leave4short?bookingid=${enc(bookingId)}&channelType=$WS_CHANNEL")
    }

    suspend fun leaveBackSeat(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/leaveBack?bookingid=${enc(bookingId)}&channelType=$WS_CHANNEL")
    }

    suspend fun signOffSeat(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/signoff?bookingid=${enc(bookingId)}&channelType=$WS_CHANNEL")
    }

    suspend fun keepOnSeat(bookingId: String, newEndTime: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/seatbook/user/keepon?bookingid=${enc(bookingId)}&channel=$WS_CHANNEL&endtime=${enc(ensureSeconds(newEndTime))}")
    }

    suspend fun fetchMyBookings(): LibResult<Triple<List<WsBooking>, List<WsBooking>, List<WsBooking>>> =
        withContext(Dispatchers.IO) {
            if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
            val activeRes = getText(wsHttp, "$WS_BASE/stage-api/api/seatbook/user/mybookingInProgress?bookingstatus=0&pageNum=1&pageSize=20", wsAuthHeaders())
            if (activeRes is LibResult.NeedLogin) return@withContext activeRes
            if (activeRes is LibResult.Ok && isWsUnauthorized(activeRes.data)) {
                return@withContext LibResult.NeedLogin("智慧空间登录已失效，请重新登录")
            }
            val hisRes = getText(wsHttp, "$WS_BASE/stage-api/api/seatbook/user/mybookinghis?bookingstatus=0&pageNum=1&pageSize=100", wsAuthHeaders())
            val roomRes = getText(wsHttp, "$WS_BASE/stage-api/api/h5user/my/booking", wsAuthHeaders())
            LibResult.Ok(
                Triple(
                    parseBookings(activeRes, isRoom = false),
                    parseBookings(hisRes, isRoom = false),
                    parseBookings(roomRes, isRoom = true),
                ),
            )
        }

    suspend fun cancelRoom(bookingId: String): LibResult<String> = withContext(Dispatchers.IO) {
        if (!hasWsSession()) return@withContext LibResult.NeedLogin("请先登录智慧空间账号")
        wsAction("$WS_BASE/stage-api/api/h5user/cancel/booking?bookingId=${enc(bookingId)}")
    }

    private fun wsAction(url: String): LibResult<String> {
        return when (val r = getText(wsHttp, url, wsAuthHeaders())) {
            is LibResult.Ok -> runCatching {
                val root = JSONObject(r.data)
                val code = root.optInt("code", 200)
                val msg = root.optString("msg").trim()
                when (code) {
                    200 -> LibResult.Ok(msg.ifBlank { "操作成功" })
                    401 -> LibResult.NeedLogin(msg.ifBlank { "智慧空间登录已失效，请重新登录" })
                    else -> LibResult.Fail(msg.ifBlank { "平台拒绝了请求（code=$code）" })
                }
            }.getOrElse { LibResult.Fail("响应格式异常：${r.data.take(80)}") }
            is LibResult.NeedLogin -> r
            is LibResult.Fail -> r
        }
    }

    // ---------- 辅助解析 ----------

    private fun ensureSeconds(raw: String): String {
        val t = raw.trim()
        return when {
            Regex("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}$").matches(t) -> "$t:00"
            else -> t
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun getText(client: OkHttpClient, url: String, headers: Map<String, String>): LibResult<String> {
        val direct = try {
            val b = Request.Builder().url(url).header("User-Agent", UA).get()
            headers.forEach { (k, v) -> b.header(k, v) }
            client.newCall(b.build()).execute().use { r ->
                if (url.startsWith(WS_BASE)) {
                    syncServerTimeFromHeader(r.headers["Date"])
                }
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> LibResult.NeedLogin("登录已失效（HTTP ${r.code}），请重新登录")
                    !r.isSuccessful -> LibResult.Fail("请求失败（HTTP ${r.code}）")
                    else -> LibResult.Ok(body)
                }
            }
        } catch (e: Exception) {
            LibResult.Fail("网络连接失败：${e.message ?: "请检查网络或校园网连接"}")
        }
        val shouldTryVpn = when {
            direct is LibResult.Fail -> true
            direct is LibResult.Ok && looksLikeNetworkGateHtml(direct.data) -> true
            else -> false
        }
        val vpn = webVpn
        if (shouldTryVpn && vpn != null && WebVpnCodec.isCampusHost(url) && vpn.hasCredentials()) {
            val vpnRes = runBlocking { vpn.executeViaVpn(url, method = "GET", extraHeaders = headers) }
            if (vpnRes.isSuccess) {
                val body = String(vpnRes.getOrThrow().first, Charsets.UTF_8)
                if (!looksLikeNetworkGateHtml(body)) {
                    return LibResult.Ok(body)
                }
            }
        }
        return direct
    }

    private fun postJson(client: OkHttpClient, url: String, json: String, headers: Map<String, String>): LibResult<String> {
        val direct = try {
            val b = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept", "application/json, text/plain, */*")
                .post(json.toRequestBody(JSON_MEDIA))
            headers.forEach { (k, v) -> b.header(k, v) }
            client.newCall(b.build()).execute().use { r ->
                if (url.startsWith(WS_BASE)) {
                    syncServerTimeFromHeader(r.headers["Date"])
                }
                val body = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> LibResult.NeedLogin("登录已失效（HTTP ${r.code}），请重新登录")
                    !r.isSuccessful -> LibResult.Fail("请求失败（HTTP ${r.code}）")
                    else -> LibResult.Ok(body)
                }
            }
        } catch (e: Exception) {
            LibResult.Fail("网络连接失败：${e.message ?: "请检查网络或校园网连接"}")
        }
        val shouldTryVpn = when {
            direct is LibResult.Fail -> true
            direct is LibResult.Ok && looksLikeNetworkGateHtml(direct.data) -> true
            else -> false
        }
        val vpn = webVpn
        if (shouldTryVpn && vpn != null && WebVpnCodec.isCampusHost(url) && vpn.hasCredentials()) {
            val vpnRes = runBlocking {
                vpn.executeViaVpn(
                    originalUrl = url,
                    method = "POST",
                    body = json,
                    contentType = "application/json; charset=utf-8",
                    extraHeaders = headers,
                )
            }
            if (vpnRes.isSuccess) {
                val body = String(vpnRes.getOrThrow().first, Charsets.UTF_8)
                if (!looksLikeNetworkGateHtml(body)) {
                    return LibResult.Ok(body)
                }
            }
        }
        return direct
    }

    private fun looksLikeNetworkGateHtml(text: String): Boolean {
        val trimmed = text.trimStart()
        if (!trimmed.startsWith("<")) return false
        return WebVpnManager.isCampusVpnBlocked(trimmed) ||
            trimmed.contains("<!DOCTYPE", ignoreCase = true) ||
            trimmed.contains("<html", ignoreCase = true)
    }

    private fun parseSearchPage(text: String): OpacSearchPage? = runCatching {
        val root = JSONObject(text)
        if (root.has("code") && root.optInt("code", 0) != 0) return null
        val data = root.optJSONObject("data") ?: return null
        if (!data.has("dataList")) return null
        val raw = data.opt("dataList")
        val list = when (raw) {
            is JSONArray -> raw
            JSONObject.NULL -> JSONArray()
            else -> return null
        }
        val books = ArrayList<OpacBook>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val bibId = o.optString("bibId").ifBlank { o.optString("id") }
            val callArr = o.optJSONArray("callnos") ?: o.optJSONArray("callNoList")
            val callnos = buildList {
                if (callArr != null) {
                    for (j in 0 until callArr.length()) {
                        val s = callArr.optString(j).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                } else {
                    val single = o.optString("callno").ifBlank { o.optString("callNo") }.trim()
                    if (single.isNotEmpty()) add(single)
                }
            }
            val holdArr = o.optJSONArray("holdings")
            val holdings = if (holdArr != null) parseHoldingsArray(holdArr) else parseHoldingsString(o.optString("holdings"))
            books.add(
                OpacBook(
                    bibId = bibId,
                    title = stripHtml(o.optString("title").ifBlank { o.optString("titles") }),
                    author = stripHtml(o.optString("author").ifBlank { o.optString("authors") }),
                    publisher = stripHtml(o.optString("publisher")),
                    year = o.optString("pubYear").ifBlank { o.optString("pub_year") },
                    isbn = o.optString("isbn"),
                    callnos = callnos,
                    abstractText = stripHtml(o.optString("abstract")),
                    itemCount = o.optInt("itemCount", holdings.size),
                    circCount = o.optInt("circCount", 0),
                    coverUrl = o.optString("thumb").trim().takeIf { it.startsWith("http") }.orEmpty(),
                    holdings = holdings,
                ),
            )
        }
        OpacSearchPage(total = data.optInt("total", books.size), books = books)
    }.getOrNull()

    private fun parseHoldingsString(raw: String): List<OpacHolding> {
        val t = raw.trim()
        if (!t.startsWith("[")) return emptyList()
        return runCatching { parseHoldingsArray(JSONArray(t)) }.getOrDefault(emptyList())
    }

    private fun parseHoldingsArray(arr: JSONArray): List<OpacHolding> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                OpacHolding(
                    callNo = o.optString("callNo"),
                    barCode = o.optString("barCode"),
                    locaCode = o.optString("locaCode"),
                    library = o.optString("libName").ifBlank { o.optString("library") },
                    location = o.optString("location"),
                    tempLocation = o.optString("tempLocation"),
                    status = o.optString("statusDesc").ifBlank { o.optString("status") },
                    itemsAvailable = o.optInt("itemsAvailable", 0),
                    itemsCount = o.optInt("itemsCount", 1),
                    totalCircTimes = o.optInt("totalCircTimes", 0),
                    vol = o.optString("vol"),
                ),
            )
        }
    }

    private fun parseDetailFields(text: String): List<Pair<String, String>> = runCatching {
        val root = JSONObject(text)
        val data = root.optJSONObject("data") ?: root
        val detailInfo = data.optJSONObject("detailInfo") ?: return emptyList()
        val out = ArrayList<Pair<String, String>>()
        val keys = detailInfo.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = stripHtml(detailInfo.optString(k))
            if (v.isNotBlank()) out.add(k to v)
        }
        out
    }.getOrDefault(emptyList())

    private fun parseTrend(text: String): List<Pair<String, Int>> = runCatching {
        val root = JSONObject(text)
        val data = root.optJSONObject("data") ?: return emptyList()
        val arr = data.optJSONArray("trend") ?: data.optJSONArray("list") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val month = o.optString("month").ifBlank { o.optString("date") }
                val count = o.optInt("count", o.optInt("circCount", 0))
                if (month.isNotBlank()) add(month to count)
            }
        }
    }.getOrDefault(emptyList())

    private fun parseQrText(text: String): String = runCatching {
        val root = JSONObject(text)
        val data = root.opt("data")
        when (data) {
            is String -> data.trim()
            is JSONObject -> data.optString("qr").ifBlank { data.optString("url") }.trim()
            else -> ""
        }
    }.getOrDefault("")

    private fun parseUserInfo(text: String): List<Pair<String, String>> = runCatching {
        val root = JSONObject(text)
        val o = root.optJSONObject("data")?.takeIf { it.has("displayName") } ?: root
        val labels = listOf(
            "displayName" to "姓名",
            "userId" to "读者证号",
            "userGroupDesc" to "读者类型",
            "department" to "院系",
            "userClass" to "班级",
            "grade" to "年级",
            "expireDate" to "有效期",
        )
        labels.mapNotNull { (k, label) ->
            val v = o.optString(k).trim()
            if (v.isNotEmpty()) label to v else null
        }
    }.getOrDefault(emptyList())

    private fun parseLoanPage(res: LibResult<String>): List<ReaderLoan> {
        if (res !is LibResult.Ok) return emptyList()
        return runCatching {
            val root = JSONObject(res.data)
            val body = root.optJSONObject("data")?.takeIf { it.has("items") } ?: root
            val arr = body.optJSONArray("items") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val bib = o.optJSONObject("bibAttrs")
                    val item = o.optJSONObject("item")
                    add(
                        ReaderLoan(
                            title = bib?.optString("title").orEmpty().ifBlank { o.optString("title") },
                            author = bib?.optString("author").orEmpty().ifBlank { o.optString("author") },
                            barCode = item?.optString("barCode").orEmpty().ifBlank { o.optString("barCode") },
                            callNo = item?.optString("callNo").orEmpty().ifBlank { o.optString("callNo") },
                            bibId = o.optString("bibId"),
                            loanDate = o.optString("loanDate"),
                            dueDate = o.optString("dueDate"),
                            returnDate = o.optString("returnDate"),
                            renewTimes = o.optString("renewTimes"),
                            canRenewTimes = o.optString("canRenewTimes"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseViolationPage(res: LibResult<String>): List<ReaderViolation> {
        if (res !is LibResult.Ok) return emptyList()
        return runCatching {
            val root = JSONObject(res.data)
            val body = root.optJSONObject("data")?.takeIf { it.has("items") } ?: root
            val arr = body.optJSONArray("items") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ReaderViolation(
                            title = o.optString("title"),
                            barCode = o.optString("barCode"),
                            callNo = o.optString("callNo"),
                            location = o.optString("location"),
                            amount = o.optString("amount"),
                            paidAmount = o.optString("paidAmount"),
                            status = o.optString("voltStatus").ifBlank { o.optString("fineStatus") },
                            date = o.optString("fineDate").ifBlank { o.optString("createDate") },
                            note = o.optString("note"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseCircRules(res: LibResult<String>): List<ReaderCircRule> {
        if (res !is LibResult.Ok) return emptyList()
        return runCatching {
            val trimmed = res.data.trim()
            val arr = if (trimmed.startsWith("[")) JSONArray(trimmed)
            else {
                val root = JSONObject(trimmed)
                root.optJSONArray("circRules")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONObject("data")?.optJSONArray("circRules")
                    ?: root.optJSONObject("data")?.optJSONArray("items")
                    ?: return emptyList()
            }
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ReaderCircRule(
                            name = o.optString("circRuleCodeDesc").ifBlank { o.optString("circRuleCode") },
                            desc = o.optString("circRuleDesc"),
                            limitCount = o.optString("limitLendCount"),
                            lendDay = o.optString("lendDay"),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        val v = optString(key, "").trim()
        return if (v.equals("null", ignoreCase = true)) "" else v
    }

    private fun parseBookings(res: LibResult<String>, isRoom: Boolean): List<WsBooking> {
        if (res !is LibResult.Ok) return emptyList()
        val rows = parseRows(res.data, "rows", "data", "list", "bookingList") ?: return emptyList()
        return rows.map { o ->
            val seatName = o.optCleanString("seatName")
            val roomName = o.optCleanString("roomName")
            val where = listOf(
                o.optCleanString("buildingName"),
                o.optCleanString("layerName"),
                o.optCleanString("regionName"),
            )
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            // 智慧空间 H5 实测实际返回 startDate / endDate，同步兼容 startTime / starttime 与 JSON null
            val startStr = o.optCleanString("startDate")
                .ifBlank { o.optCleanString("startTime") }
                .ifBlank { o.optCleanString("starttime") }
            val endStr = o.optCleanString("endDate")
                .ifBlank { o.optCleanString("endTime") }
                .ifBlank { o.optCleanString("endtime") }
            WsBooking(
                id = o.optCleanString("bookingId").ifBlank { o.optCleanString("id") },
                what = seatName.ifBlank { roomName }.ifBlank { "未命名预约" },
                where = where,
                start = startStr,
                end = endStr,
                status = o.optCleanString("bookingStatus").ifBlank { o.optCleanString("status") },
                descr = o.optCleanString("descr").ifBlank { o.optCleanString("statusName") },
                isRoom = isRoom,
                seatId = o.optInt("seatId", 0),
                regionId = o.optInt("buildingLayerRegionId", o.optInt("regionId", 0)),
            )
        }
    }

    private fun parseRows(text: String, vararg keys: String): List<JSONObject>? = runCatching {
        val root = JSONObject(text)
        if (root.has("code") && root.optInt("code", 200) != 200) return null
        for (k in keys) {
            when (val v = root.opt(k)) {
                is JSONArray -> return jsonArrayToObjects(v)
                is JSONObject -> {
                    for (inner in listOf("list", "rows", "data", "records")) {
                        v.optJSONArray(inner)?.let { return jsonArrayToObjects(it) }
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun jsonArrayToObjects(arr: JSONArray): List<JSONObject> = buildList {
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
    }

    private fun isWsUnauthorized(text: String): Boolean = runCatching {
        JSONObject(text).optInt("code", 200) == 401
    }.getOrDefault(false)

    private fun msgOf(text: String): String = runCatching {
        JSONObject(text).optString("msg").trim()
    }.getOrDefault("")

    private fun looksLikeLoginHtml(text: String): Boolean {
        val low = text.trimStart().lowercase()
        if (!low.startsWith("<")) return false
        return low.contains("统一身份认证") || low.contains("统一认证中心跳转中") ||
            low.contains("type=\"password\"") || low.contains("name=\"execution\"")
    }

    private fun diagnoseOpacHtml(text: String): LibResult<Nothing> {
        return when {
            looksLikeLoginHtml(text) -> LibResult.NeedLogin("图书馆接口跳转至统一认证，请先连接校园网或登录读者账号")
            text.trimStart().startsWith("<") -> LibResult.Fail("图书馆返回了网页外壳而非数据，请确认已连接校园网后重试")
            else -> LibResult.Fail("图书馆响应格式异常（${msgOf(text).ifBlank { "请稍后重试" }}）")
        }
    }

    private fun stripHtml(s: String): String =
        if (s.contains('<')) Jsoup.parse(s).text().trim() else s.trim()

    companion object {
        private const val PREFS_NAME = "library_client_v1"
        private const val KEY_OPAC_COOKIES = "opac_cookies_json"
        private const val KEY_WS_TOKEN = "ws_bearer_token"

        const val OPAC_HOST = "libspace.haut.edu.cn"
        const val OPAC_BASE = "https://libspace.haut.edu.cn"
        const val OPAC_REFERER = "https://libspace.haut.edu.cn/space/search"

        const val WS_BASE = "https://wslib.haut.edu.cn"
        const val WS_REFERER = "https://wslib.haut.edu.cn/"
        /** 河工大智慧空间官方移动端渠道编码（1001=PC、1002=APP、1003=H5/小程序；旧值 "1" 会被服务端拒收并提示必须上传终端类型信息） */
        private const val WS_CHANNEL = "1003"

        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private const val UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0 Mobile Safari/537.36"

        /**
         * 依据河工大智慧空间服务端真实规则解析唯一可约时段（不可自选，从服务器当前时间 +5 分钟开始，固定至 22:00 闭馆）。
         */
        fun resolveServerBookingRange(
            dt: WsDefaultTime?,
            region: WsRegion? = null,
        ): WsResolvedTimeRange {
            val closeFallback = normalizeHHmm(region?.closeTime.orEmpty(), "22:00")
            if (dt != null && dt.startDate.length >= 16 && dt.endDate.length >= 16) {
                val startDt = toSecondPrecision(dt.startDate)
                val endDt = toSecondPrecision(dt.endDate)
                val dateStr = startDt.take(10)
                val startHHmm = extractHHmm(startDt).ifBlank { normalizeHHmm(dt.startTime, "08:00") }
                val endHHmm = extractHHmm(endDt).ifBlank { normalizeHHmm(dt.endTime, closeFallback) }
                val nowCal = Calendar.getInstance()
                val nowMins = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
                val closeMins = hhmmToMinutes(endHHmm)
                return WsResolvedTimeRange(
                    dateStr = dateStr,
                    startDateTime = startDt,
                    endDateTime = endDt,
                    startHHmm = startHHmm,
                    endHHmm = endHHmm,
                    closedToday = nowMins >= closeMins - 5,
                )
            }
            val cal = Calendar.getInstance()
            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(cal.time)
            val openHHmm = normalizeHHmm(region?.openTime.orEmpty(), "07:30")
            val openMins = hhmmToMinutes(openHHmm)
            val closeMins = hhmmToMinutes(closeFallback)
            val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            val closedToday = nowMins >= closeMins - 5
            val startMins = (nowMins + 5).coerceIn(openMins, (closeMins - 5).coerceAtLeast(openMins))
            val startHHmm = minutesToHHmm(startMins)
            return WsResolvedTimeRange(
                dateStr = dateStr,
                startDateTime = "$dateStr $startHHmm:00",
                endDateTime = "$dateStr $closeFallback:00",
                startHHmm = startHHmm,
                endHHmm = closeFallback,
                closedToday = closedToday,
            )
        }

        private fun toSecondPrecision(raw: String): String {
            val s = raw.trim()
            return if (s.length == 16) "$s:00" else s
        }

        /** 判断座位预约是否处于当前有效进行时段内（排除已取消、已违约、已过期与已过签到宽限） */
        fun isBookingInActiveWindow(
            b: WsBooking,
            serverNowMs: Long,
            signInAfterStartMin: Int = 70,
        ): Boolean {
            if (b.isRoom || b.isUserCancelled) return false
            val st = b.status.trim()
            if (st !in setOf("1", "2", "3", "4", "1000")) return false
            val startMs = LibraryAutomation.parseTimeMs(b.start)
            val endMs = LibraryAutomation.parseTimeMs(b.end)
            if (endMs != null && serverNowMs > endMs) return false
            if (st == "1" && startMs != null && serverNowMs > startMs + signInAfterStartMin * 60_000L) {
                return false
            }
            return true
        }

        /**
         * 将服务端 getDefaultTime 与用户选择的日期/起止时刻归一化为同一天的合法 `yyyy-MM-dd HH:mm:ss` 区间。
         * 修复「开始时间与结束时间必须是同一天」报错，并在当天已过闭馆时自动标记 closedToday。
         */
        fun resolveBookingRange(
            dt: WsDefaultTime?,
            region: WsRegion?,
            dayOffset: Int,
            customStartHHmm: String? = null,
            customEndHHmm: String? = null,
        ): WsResolvedTimeRange {
            val cal = Calendar.getInstance()
            cal.add(Calendar.DAY_OF_YEAR, dayOffset.coerceIn(0, 1))
            val targetDate = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(cal.time)
            val openHHmm = normalizeHHmm(region?.openTime.orEmpty(), "07:30")
            val closeHHmm = normalizeHHmm(region?.closeTime.orEmpty(), "22:00")

            val defaultStartHHmm = extractHHmm(dt?.startDate.orEmpty()).ifBlank {
                normalizeHHmm(dt?.startTime.orEmpty(), openHHmm)
            }
            val defaultEndHHmm = extractHHmm(dt?.endDate.orEmpty()).ifBlank {
                normalizeHHmm(dt?.endTime.orEmpty(), closeHHmm)
            }

            var closedToday = false
            val baseStartHHmm = if (dayOffset == 0) {
                val nowCal = Calendar.getInstance()
                val nowMins = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
                val closeMins = hhmmToMinutes(closeHHmm)
                if (nowMins >= closeMins - 15) {
                    closedToday = true
                }
                if (hhmmToMinutes(defaultStartHHmm) < closeMins) defaultStartHHmm else openHHmm
            } else {
                openHHmm
            }

            val startHHmm = customStartHHmm?.let { normalizeHHmm(it, baseStartHHmm) } ?: baseStartHHmm
            val rawEndHHmm = customEndHHmm?.let { normalizeHHmm(it, defaultEndHHmm) }
                ?: if (dayOffset == 0 && hhmmToMinutes(defaultEndHHmm) > hhmmToMinutes(startHHmm)) defaultEndHHmm else closeHHmm

            // 确保结束时刻严格晚于开始时刻且在同一天内
            val startMins = hhmmToMinutes(startHHmm)
            val endMins = hhmmToMinutes(rawEndHHmm).coerceAtLeast((startMins + 30).coerceAtMost(23 * 60 + 55))
            val finalEndHHmm = minutesToHHmm(endMins)
            val finalStartHHmm = if (endMins <= startMins) minutesToHHmm((endMins - 60).coerceAtLeast(0)) else startHHmm

            return WsResolvedTimeRange(
                dateStr = targetDate,
                startDateTime = "$targetDate $finalStartHHmm:00",
                endDateTime = "$targetDate $finalEndHHmm:00",
                startHHmm = finalStartHHmm,
                endHHmm = finalEndHHmm,
                closedToday = closedToday,
            )
        }

        fun hhmmToMinutes(hhmm: String): Int {
            val parts = hhmm.trim().split(":")
            val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 8
            val m = parts.getOrNull(1)?.take(2)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
            return h * 60 + m
        }

        /** 今天是否已临近或超过闭馆窗口（21:15 后默认引导预约明天） */
        fun isTodayClosedForBooking(): Boolean {
            val cal = Calendar.getInstance()
            val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            return nowMins >= 21 * 60 + 15
        }

        /** 自定义时段的智能默认起止时间（今天向上取半小时，结束固定 22:00；明天或非开馆时段默认 08:00–22:00） */
        fun defaultCustomRange(dayOffset: Int): Pair<String, String> {
            if (dayOffset >= 1) return "08:00" to "22:00"
            val cal = Calendar.getInstance()
            val nowMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
            if (nowMins < 7 * 60 + 30 || nowMins > 21 * 60 + 15) {
                return "08:00" to "22:00"
            }
            val startMins = (((nowMins + 29) / 30) * 30).coerceIn(7 * 60 + 30, 21 * 60 + 30)
            return minutesToHHmm(startMins) to "22:00"
        }

        private fun minutesToHHmm(mins: Int): String {
            val clamped = mins.coerceIn(0, 23 * 60 + 59)
            return String.format(Locale.CHINA, "%02d:%02d", clamped / 60, clamped % 60)
        }

        private fun extractHHmm(raw: String): String {
            val m = Regex("(\\d{2}:\\d{2})").find(raw) ?: return ""
            return m.groupValues[1]
        }

        private fun normalizeHHmm(raw: String, fallback: String): String {
            val extracted = extractHHmm(raw)
            return extracted.ifBlank { fallback }
        }

        /**
         * 连座算法：按桌号分组并筛出可约座位 >= count 的组合（参考 SeatPick）。
         */
        fun findContiguousGroups(seats: List<WsSeat>, count: Int): List<List<WsSeat>> {
            val need = count.coerceIn(2, 4)
            return seats.filter { it.can && it.tableNo.isNotBlank() }
                .groupBy { it.tableNo }
                .values
                .filter { it.size >= need }
                .map { group -> group.sortedBy { it.shortLabel }.take(need) }
        }
    }
}

/** 图书馆独立持久化 CookieJar（仅保存图书馆与 CAS 域，绝不混入教务会话） */
private class IsolatedCookieJar(
    private val prefs: android.content.SharedPreferences,
    private val key: String,
) : CookieJar {
    private val list = ArrayList<Cookie>()

    init {
        val raw = prefs.getString(key, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val b = Cookie.Builder()
                        .name(o.optString("n"))
                        .value(o.optString("v"))
                        .path(o.optString("p").ifBlank { "/" })
                        .expiresAt(o.optLong("e", Long.MAX_VALUE))
                    val d = o.optString("d")
                    if (o.optBoolean("ho", true)) b.hostOnlyDomain(d) else b.domain(d)
                    if (o.optBoolean("s", false)) b.secure()
                    if (o.optBoolean("h", false)) b.httpOnly()
                    list.add(b.build())
                }
            }
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        list.removeAll { it.expiresAt < now }
        return list.filter { it.matches(url) }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { c ->
            list.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
            list.add(c)
        }
        persist()
    }

    @Synchronized
    fun hasDomainCookies(host: String): Boolean = list.any { it.domain.contains(host, ignoreCase = true) }

    @Synchronized
    fun importHeader(host: String, header: String) {
        header.split(';').forEach { seg ->
            val p = seg.trim()
            val eq = p.indexOf('=')
            if (eq > 0) {
                val name = p.substring(0, eq).trim()
                val value = p.substring(eq + 1).trim()
                if (name.isNotEmpty()) {
                    list.removeAll { it.name == name && it.domain == host }
                    list.add(
                        Cookie.Builder()
                            .domain(host)
                            .path("/")
                            .name(name)
                            .value(value)
                            .build(),
                    )
                }
            }
        }
        persist()
    }

    @Synchronized
    fun clear() {
        list.clear()
        prefs.edit().remove(key).apply()
    }

    private fun persist() {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("n", c.name)
                    .put("v", c.value)
                    .put("d", c.domain)
                    .put("p", c.path)
                    .put("e", c.expiresAt)
                    .put("s", c.secure)
                    .put("h", c.httpOnly)
                    .put("ho", c.hostOnly),
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
