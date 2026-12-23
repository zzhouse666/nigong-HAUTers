package com.fengkao.timetable.data.network

import android.content.Context
import android.content.SharedPreferences
import com.fengkao.timetable.data.local.Crypto
import com.fengkao.timetable.data.local.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URI
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * 河南工业大学 WebVPN（webvpn.haut.edu.cn）地址编码器。
 *
 * 编码协议参考 XxxGBRCxxX/haut-assistant（MIT License）：
 * URL 结构为 https://webvpn.haut.edu.cn/webvpn/<scheme 段>/<host 段>/<原始 path?query>
 */
object WebVpnCodec {
    const val DOMAIN = "webvpn.haut.edu.cn"
    const val BASE = "https://webvpn.haut.edu.cn"
    const val PROXY_PREFIX = "/webvpn/"
    private const val KEY = "0b1cb319285fffc4bb476a5a035af054"

    /** 将 scheme 或 host[:port] 编码为点分十进制后做标准 Base64 */
    fun encodeSegment(raw: String): String {
        val sb = StringBuilder()
        for (i in raw.indices) {
            val code = raw[i].code + KEY[i % KEY.length].code
            sb.append('.').append(code)
        }
        return Base64.getEncoder().encodeToString(sb.toString().toByteArray(Charsets.US_ASCII))
    }

    /** 是否适合走校内 WebVPN 代理（*.haut.edu.cn 且不是 webvpn 自身） */
    fun isCampusHost(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return (host == "haut.edu.cn" || host.endsWith(".haut.edu.cn")) && host != DOMAIN
    }

    /** 将校内 https/http 地址转为 WebVPN 代理地址；非校内地址或已是 WebVPN 地址则返回原串 */
    fun toProxyUrl(originalUrl: String): String {
        val parsed = originalUrl.toHttpUrlOrNull() ?: return originalUrl
        val host = parsed.host.lowercase()
        if (host == DOMAIN) return originalUrl
        if (host != "haut.edu.cn" && !host.endsWith(".haut.edu.cn")) return originalUrl
        val hostPort = if ((parsed.scheme == "https" && parsed.port != 443) ||
            (parsed.scheme == "http" && parsed.port != 80)
        ) {
            "${parsed.host}:${parsed.port}"
        } else {
            parsed.host
        }
        val schemeSeg = encodeSegment("https")
        val hostSeg = encodeSegment(hostPort)
        val path = parsed.encodedPath.ifBlank { "/" }
        val query = parsed.encodedQuery?.let { "?$it" }.orEmpty()
        return "$BASE$PROXY_PREFIX$schemeSeg/$hostSeg$path$query"
    }
}

/**
 * 全局「统一身份认证 + 校外 WebVPN」自动通道管理器：
 * - 本机使用 Android Keystore AES-GCM（Crypto）加密保存统一身份认证账号密码，
 *   供校外 WebVPN、图书馆借阅、智慧空间及教务兜底共同使用；
 * - 严格以 Cookie 名 `my_client_ticket` 判断 WebVPN 会话是否已建立，避免误把 CASTGC 当作有效票据；
 * - 校内直连优先，仅当直连失败或命中 VPN 权限提示页时按需切入 WebVPN。
 */
class WebVpnManager(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val cookieJar = VpnCookieJar(prefs, KEY_VPN_COOKIES)
    private val authMutex = Mutex()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // ---------------- 统一身份认证加密凭据 ----------------

    fun savedAccount(fallback: String = ""): String =
        prefs.getString(KEY_ACCOUNT, "").orEmpty().ifBlank { fallback.trim() }

    fun savedPassword(): String {
        val enc = prefs.getString(KEY_PASSWORD_ENC, "").orEmpty()
        if (enc.isBlank()) return ""
        return runCatching { Crypto.decrypt(enc) }.getOrDefault("")
    }

    fun hasCredentials(fallbackAccount: String = ""): Boolean =
        savedAccount(fallbackAccount).isNotBlank() && savedPassword().isNotBlank()

    fun saveCredentials(account: String, password: String) {
        val cleanAcc = account.trim()
        val enc = if (password.isNotEmpty()) Crypto.encrypt(password) else ""
        prefs.edit()
            .putString(KEY_ACCOUNT, cleanAcc)
            .putString(KEY_PASSWORD_ENC, enc)
            .apply()
    }

    fun clearCredentials() {
        prefs.edit()
            .remove(KEY_ACCOUNT)
            .remove(KEY_PASSWORD_ENC)
            .apply()
        cookieJar.clear()
    }

    fun currentTicket(): String = cookieJar.ticketValue()

    fun hasValidTicket(): Boolean = currentTicket().isNotBlank()

    // ---------------- CAS 登录与票据续期 ----------------

    suspend fun login(account: String, password: String): Result<String> = withContext(Dispatchers.IO) {
        authMutex.withLock {
            loginInternal(account.trim(), password, persistOnSuccess = true)
        }
    }

    /**
     * 确保拿到可用的 WebVPN 票据 `my_client_ticket`。
     * 优先使用本地已存的统一身份认证凭据；若尚未单独设置过统一认证密码，
     * 会尝试用已保存的教务账号密码试登一次，成功即自动复用并保存。
     */
    suspend fun ensureTicket(
        fallbackAccount: String = "",
        forceRelogin: Boolean = false,
    ): Result<String> = withContext(Dispatchers.IO) {
        authMutex.withLock {
            if (!forceRelogin) {
                val existing = currentTicket()
                if (existing.isNotBlank()) return@withLock Result.success(existing)
            } else {
                cookieJar.clear()
            }

            val uniAcc = savedAccount(fallbackAccount)
            val uniPwd = savedPassword()
            if (uniAcc.isNotBlank() && uniPwd.isNotBlank()) {
                return@withLock loginInternal(uniAcc, uniPwd, persistOnSuccess = false)
            }

            val appCfg = runCatching { settings.first() }.getOrNull()
            val jwAcc = appCfg?.account?.trim().orEmpty().ifBlank { fallbackAccount.trim() }
            val jwPwd = appCfg?.passwordEnc?.takeIf { it.isNotBlank() }?.let {
                runCatching { Crypto.decrypt(it) }.getOrDefault("")
            }.orEmpty()
            if (jwAcc.isNotBlank() && jwPwd.isNotBlank()) {
                val res = loginInternal(jwAcc, jwPwd, persistOnSuccess = true)
                if (res.isSuccess) return@withLock res
            }

            Result.failure(IllegalStateException("尚未配置统一身份认证密码，请点击配置后开启校外 WebVPN"))
        }
    }

    private fun loginInternal(
        account: String,
        password: String,
        persistOnSuccess: Boolean,
    ): Result<String> = runCatching {
        if (account.isBlank() || password.isEmpty()) {
            error("请填写统一身份认证学号与密码")
        }
        cookieJar.clear()
        val casEntry = "https://mapp.haut.edu.cn/cas/login?service=" +
            "https%3A%2F%2Fwebvpn.haut.edu.cn%2Frump_frontend%2FloginFromCas%2F"
        val (pageUrl, html) = http.newCall(
            Request.Builder()
                .url(casEntry)
                .header("User-Agent", UA)
                .get()
                .build(),
        ).execute().use { r ->
            r.request.url.toString() to r.body?.string().orEmpty()
        }

        val existingTicket = currentTicket()
        if (existingTicket.isNotBlank()) {
            if (persistOnSuccess) saveCredentials(account, password)
            return@runCatching existingTicket
        }

        val doc = Jsoup.parse(html, pageUrl)
        val form = doc.selectFirst("form#fm1")
            ?: doc.select("form").firstOrNull { it.selectFirst("input[name=username]") != null }
            ?: error("未获取到统一身份认证表单，请检查网络")

        if (html.contains("验证码") && form.selectFirst("img[src*=captcha], img[src*=verify], input[name*=captcha]") != null) {
            error("统一身份认证本次触发验证码，请稍后在「我的 → 统一身份认证」重试")
        }

        val encodedPwd = "{gilight}_" + Base64.getEncoder().encodeToString(password.toByteArray(Charsets.UTF_8))
        val rawAction = form.attr("action").trim()
        val actionUrl = if (rawAction.isBlank()) pageUrl
        else runCatching { URI(pageUrl).resolve(rawAction).toString() }.getOrDefault(pageUrl)

        val fb = FormBody.Builder()
            .add("username", account)
            .add("password", encodedPwd)
            .add("execution", form.selectFirst("input[name=execution]")?.attr("value").orEmpty().ifBlank { "e1s1" })
            .add("_eventId", form.selectFirst("input[name=_eventId]")?.attr("value").orEmpty().ifBlank { "submit" })
        form.selectFirst("input[name=lt]")?.attr("value")?.takeIf { it.isNotBlank() }?.let {
            fb.add("lt", it)
        }

        val afterHtml = http.newCall(
            Request.Builder()
                .url(actionUrl)
                .header("User-Agent", UA)
                .header("Referer", pageUrl)
                .post(fb.build())
                .build(),
        ).execute().use { r -> r.body?.string().orEmpty() }

        val ticket = currentTicket()
        if (ticket.isBlank()) {
            val errDoc = Jsoup.parse(afterHtml)
            val errText = errDoc.selectFirst("#msg, .errors, .alert-danger, .error")?.text()?.trim().orEmpty()
            error(errText.ifBlank { "统一身份认证失败，请核对学号与统一认证密码" })
        }
        if (persistOnSuccess) saveCredentials(account, password)
        ticket
    }

    /**
     * 通过 WebVPN 代理执行一次 HTTP 请求，返回 (响应字节, Content-Type)。
     * 票据失效返回 CAS 跳转壳时会自动强刷票据并重发一次。
     */
    suspend fun executeViaVpn(
        originalUrl: String,
        method: String = "GET",
        body: String? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        fallbackAccount: String = "",
    ): Result<Pair<ByteArray, String>> = withContext(Dispatchers.IO) {
        val proxyUrl = WebVpnCodec.toProxyUrl(originalUrl)
        if (proxyUrl == originalUrl && !originalUrl.contains(WebVpnCodec.DOMAIN, ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("非校内站点不支持 WebVPN 代理：$originalUrl"))
        }

        var ticketRes = ensureTicket(fallbackAccount = fallbackAccount, forceRelogin = false)
        if (ticketRes.isFailure) return@withContext Result.failure(ticketRes.exceptionOrNull()!!)

        fun sendOnce(targetUrl: String): Result<Triple<Int, ByteArray, String>> = runCatching {
            val rb = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", UA)
            extraHeaders.forEach { (k, v) ->
                if (!k.equals("Host", ignoreCase = true) && !k.equals("Cookie", ignoreCase = true)) {
                    rb.header(k, v)
                }
            }
            if (method.equals("POST", ignoreCase = true)) {
                val media = (contentType ?: "application/json; charset=utf-8").toMediaTypeOrNull()
                rb.post((body ?: "").toRequestBody(media))
            } else {
                rb.get()
            }
            http.newCall(rb.build()).execute().use { r ->
                Triple(r.code, r.body?.bytes() ?: ByteArray(0), r.header("Content-Type").orEmpty())
            }
        }

        var first = sendOnce(proxyUrl)
        if (first.isFailure) return@withContext Result.failure(first.exceptionOrNull()!!)
        var (code, bytes, ct) = first.getOrThrow()
        val preview = String(bytes, Charsets.UTF_8)
        if (isVpnLoginShell(preview)) {
            ticketRes = ensureTicket(fallbackAccount = fallbackAccount, forceRelogin = true)
            if (ticketRes.isFailure) return@withContext Result.failure(ticketRes.exceptionOrNull()!!)
            first = sendOnce(proxyUrl)
            if (first.isFailure) return@withContext Result.failure(first.exceptionOrNull()!!)
            val triple = first.getOrThrow()
            code = triple.first
            bytes = triple.second
            ct = triple.third
        }
        if (code !in 200..299) {
            return@withContext Result.failure(IllegalStateException("WebVPN 请求失败（HTTP $code）"))
        }
        val finalPreview = String(bytes, Charsets.UTF_8)
        if (isVpnLoginShell(finalPreview)) {
            return@withContext Result.failure(IllegalStateException("WebVPN 票据仍被跳转至登录页，请检查统一身份认证账号密码"))
        }
        Result.success(bytes to ct)
    }

    companion object {
        private const val PREFS_NAME = "unified_auth_webvpn_v1"
        private const val KEY_ACCOUNT = "unified_account"
        private const val KEY_PASSWORD_ENC = "unified_password_enc"
        private const val KEY_VPN_COOKIES = "webvpn_cookies_json"
        private const val TICKET_COOKIE = "my_client_ticket"
        private const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0 Safari/537.36"

        fun isVpnLoginShell(body: String): Boolean {
            val trimmed = body.trimStart()
            if (!trimmed.startsWith("<")) return false
            return trimmed.contains("统一认证中心跳转中") ||
                trimmed.contains("/rump_frontend/login") ||
                trimmed.contains("mapp.haut.edu.cn/cas/login")
        }

        fun isCampusVpnBlocked(body: String): Boolean {
            val trimmed = body.trimStart()
            if (!trimmed.startsWith("<")) return false
            return trimmed.contains("没有访问当前栏目的权限") ||
                trimmed.contains("请使用VPN访问") ||
                trimmed.contains("网络准入认证")
        }
    }

    private class VpnCookieJar(
        private val prefs: SharedPreferences,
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
                if (c.value.isNotBlank() && c.expiresAt > System.currentTimeMillis()) {
                    list.add(c)
                }
            }
            persist()
        }

        @Synchronized
        fun ticketValue(): String {
            val now = System.currentTimeMillis()
            list.removeAll { it.expiresAt < now }
            return list.lastOrNull { it.name == TICKET_COOKIE && it.value.isNotBlank() }?.value.orEmpty()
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
}
