package com.fengkao.timetable.data.pickup.platform.taobao

import com.fengkao.timetable.data.pickup.model.Platform
import com.fengkao.timetable.data.pickup.model.PlatformError
import com.fengkao.timetable.data.pickup.platform.api.PickupLog
import okhttp3.FormBody
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.net.URLEncoder

/** 淘宝二维码生成结果 */
internal data class TaobaoQrData(
    val codeContent: String,
    val t: String,
    val ck: String,
)

/** 淘宝扫码登录轮询结果 */
internal sealed class TaobaoQrPollOutcome {
    data object Waiting : TaobaoQrPollOutcome()
    data object Scanned : TaobaoQrPollOutcome()
    data object Expired : TaobaoQrPollOutcome()
    data class Confirmed(val cookies: TaobaoCookieStore) : TaobaoQrPollOutcome()
    data class RiskCheck(val url: String, val cookieHeader: String) : TaobaoQrPollOutcome()
    data class Failed(val message: String) : TaobaoQrPollOutcome()
}

/**
 * 淘宝官方桌面端扫码登录协议客户端（havanaone 体系）。
 *
 * 相比手机 H5 短信/网页登录，淘宝 App 扫码确认属于强信任端授权，
 * 正常账号可直接下发 cookie2 / unb 登录态，绕过易在 WebView 中渲染空白的
 * H5「注册时间」等风控问答页（member-h5-iv）。
 */
internal class TaobaoQrLoginClient(private val http: OkHttpClient) {

    val cookies = TaobaoCookieStore()

    private var csrf: String = ""
    private var qrT: String = ""
    private var qrCk: String = ""

    /**
     * 获取 PC 登录页会话 Cookie 与 _csrf，并申请登录二维码。
     */
    suspend fun generate(): TaobaoQrData {
        val pageResp = taobaoGet(http, PC_LOGIN_PAGE_URL, cookies.header(), "https://login.taobao.com/", TB_UA)
        cookies.store(pageResp.setCookies)
        if (pageResp.code !in 200..299) {
            throw PlatformError.NetworkError(Platform.TAOBAO, IOException("淘宝登录页 HTTP ${pageResp.code}"))
        }
        val html = pageResp.body
        csrf = Regex("\"_csrf\"\\s*:\\s*\"([0-9a-f]+)\"").find(html)?.groupValues?.get(1)
            ?: Regex("\"csrfId\"\\s*:\\s*\"([0-9a-f]+)\"").find(html)?.groupValues?.get(1)
            ?: throw PlatformError.ParseFailed(Platform.TAOBAO, "未从淘宝登录页解析到 _csrf")

        val encodedCsrf = URLEncoder.encode(csrf, "UTF-8")
        val genUrl = "$GENERATE_QR_URL&_csrf=$encodedCsrf&lang=zh_CN&isIframe=false"
        val genResp = taobaoGet(http, genUrl, cookies.header(), PC_LOGIN_PAGE_URL, TB_UA)
        cookies.store(genResp.setCookies)
        if (genResp.code !in 200..299) {
            throw PlatformError.NetworkError(Platform.TAOBAO, IOException("二维码申请 HTTP ${genResp.code}"))
        }

        val root = try {
            JSONObject(genResp.body)
        } catch (e: Exception) {
            throw PlatformError.ParseFailed(Platform.TAOBAO, "二维码接口响应解析失败：${e.message}")
        }
        val data = root.optJSONObject("content")?.optJSONObject("data")
            ?: throw PlatformError.ParseFailed(Platform.TAOBAO, "二维码响应缺少 content.data")

        val codeContent = data.optString("codeContent").trim()
        val t = data.optString("t").trim()
        val ck = data.optString("ck").trim()
        if (codeContent.isEmpty() || t.isEmpty() || ck.isEmpty()) {
            val titleMsg = data.optString("titleMsg").ifBlank { root.optString("message") }
            throw PlatformError.ParseFailed(
                Platform.TAOBAO,
                "生成二维码失败：${titleMsg.ifBlank { "响应字段缺失" }}",
            )
        }
        qrT = t
        qrCk = ck
        PickupLog.d("TB", "qrLogin generate ok: ckPrefix=${ck.take(10)}")
        return TaobaoQrData(codeContent = codeContent, t = t, ck = ck)
    }

    /**
     * 轮询扫码状态；CONFIRMED 后逐跳跟随 asyncUrls 与 redirectUrl 收集完整 Set-Cookie。
     */
    suspend fun poll(): TaobaoQrPollOutcome {
        check(qrT.isNotEmpty() && qrCk.isNotEmpty() && csrf.isNotEmpty()) {
            "二维码会话未初始化，请先调用 generate"
        }
        val form = FormBody.Builder()
            .add("t", qrT)
            .add("ck", qrCk)
            .add("ua", "")
            .add("umidGetStatusVal", "255")
            .add("screenPixel", "1920x1080")
            .add("navlanguage", "zh-CN")
            .add("navUserAgent", TB_UA)
            .add("navPlatform", "Win32")
            .add("bizEntrance", "taobao_pc")
            .add("bizName", "taobao")
            .add("_csrf", csrf)
            .add("lang", "zh_CN")
            .add("isIframe", "false")
            .add("banThirdPartyCookie", "false")
            .add("documentReferer", "")
            .add("defaultView", "qrcode")
            .add("umidTag", "NOT_INIT")
            .add("hitRSA2048Gray", "true")
            .build()

        val resp = taobaoPost(
            http = http,
            url = QUERY_QR_URL,
            form = form,
            cookie = cookies.header(),
            referer = PC_LOGIN_PAGE_URL,
            origin = "https://login.taobao.com",
            ua = TB_UA,
        )
        cookies.store(resp.setCookies)
        if (resp.code !in 200..299) {
            throw PlatformError.NetworkError(Platform.TAOBAO, IOException("二维码轮询 HTTP ${resp.code}"))
        }

        val root = try {
            JSONObject(resp.body)
        } catch (e: Exception) {
            throw PlatformError.ParseFailed(Platform.TAOBAO, "二维码轮询响应解析失败：${e.message}")
        }
        val data = root.optJSONObject("content")?.optJSONObject("data")
            ?: return TaobaoQrPollOutcome.Waiting

        return when (val status = data.optString("qrCodeStatus")) {
            "", "NEW" -> TaobaoQrPollOutcome.Waiting
            "SCANED" -> TaobaoQrPollOutcome.Scanned
            "EXPIRED", "CANCELED" -> TaobaoQrPollOutcome.Expired
            "ERROR" -> TaobaoQrPollOutcome.Failed(
                data.optString("titleMsg").ifBlank { "二维码登录异常，请刷新重试" },
            )
            "CONFIRMED" -> finalizeConfirmed(data)
            else -> {
                PickupLog.d("TB", "qrLogin unknown qrCodeStatus=$status")
                TaobaoQrPollOutcome.Waiting
            }
        }
    }

    /**
     * 扫码确认后严格对齐官方前端逻辑：先请求 asyncUrls 种多域 Cookie，
     * 再不自动重定向地跟随 redirectUrl 收集完整 cookie2 / unb。
     */
    private suspend fun finalizeConfirmed(data: JSONObject): TaobaoQrPollOutcome {
        val asyncUrls = data.optJSONArray("asyncUrls")
        if (asyncUrls != null) {
            for (i in 0 until asyncUrls.length()) {
                val rawUrl = asyncUrls.optString(i).trim()
                if (rawUrl.isEmpty()) continue
                val fullUrl = normalizeHttpsUrl(rawUrl)
                try {
                    // OkHttp 自动重定向会吞掉中间跳的 Set-Cookie，必须逐跳禁止重定向收取
                    val r = taobaoGetNoRedirect(http, fullUrl, cookies.header(), PC_LOGIN_PAGE_URL, TB_UA)
                    cookies.store(r.setCookies)
                } catch (e: Exception) {
                    PickupLog.w("TB", "qrLogin asyncUrl failed ($i): ${e.message}")
                }
            }
        }

        val rawRedirect = data.optString("redirectUrl")
            .ifBlank { data.optString("parentRedirectUrl") }
            .trim()
        if (rawRedirect.isNotEmpty()) {
            var cur = normalizeHttpsUrl(rawRedirect)
            for (hop in 0 until 6) {
                val r = taobaoGetNoRedirect(http, cur, cookies.header(), PC_LOGIN_PAGE_URL, TB_UA)
                cookies.store(r.setCookies)
                val loc = r.location
                if (r.code in 300..399 && !loc.isNullOrBlank()) {
                    cur = URI(cur).resolve(loc).toString()
                    continue
                }
                val hasTokens = !cookies["cookie2"].isNullOrBlank() && !cookies["unb"].isNullOrBlank()
                if (!hasTokens && (r.body.contains("window.ivModel") || cur.contains("/iv/"))) {
                    PickupLog.w("TB", "qrLogin hit iv risk check (hop=$hop): url=$cur")
                    return TaobaoQrPollOutcome.RiskCheck(cur, cookies.header())
                }
                break
            }
        }

        val hasCookie2 = !cookies["cookie2"].isNullOrBlank()
        val hasUnb = !cookies["unb"].isNullOrBlank()
        if (hasCookie2 && hasUnb) {
            PickupLog.i("TB", "qrLogin confirmed ok: unb=${cookies["unb"]}")
            return TaobaoQrPollOutcome.Confirmed(cookies)
        }

        val keys = cookies.header()
            .split("; ")
            .mapNotNull { it.substringBefore('=', "").takeIf { k -> k.isNotBlank() } }
            .joinToString(",")
        PickupLog.e("TB", "qrLogin missing cookie2/unb after confirmed: keys=[$keys]")
        return TaobaoQrPollOutcome.Failed("扫码确认后未获取到完整登录态，请重试或改用桌面网页登录")
    }

    private fun normalizeHttpsUrl(url: String): String =
        if (url.startsWith("//")) "https:$url" else url

    private companion object {
        const val PC_LOGIN_PAGE_URL =
            "https://login.taobao.com/havanaone/login/login.htm?bizName=taobao&isIframe=false"
        const val GENERATE_QR_URL =
            "https://login.taobao.com/havanaone/loginLegacy/qrCode/generate.do?bizEntrance=taobao_pc&bizName=taobao&hitRSA2048Gray=true"
        const val QUERY_QR_URL =
            "https://login.taobao.com/havanaone/loginLegacy/qrCode/query.do?bizEntrance=taobao_pc&bizName=taobao"
    }
}
