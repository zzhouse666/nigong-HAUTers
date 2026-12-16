package com.fengkao.timetable.data.campusnet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface LoginOutcome {
    data class Ok(val message: String) : LoginOutcome
    data class AlreadyOnline(val message: String) : LoginOutcome
    data class CredentialError(val message: String) : LoginOutcome
    data class WaitShort(val message: String) : LoginOutcome
    data class WaitLong(val message: String) : LoginOutcome
    data class Unreachable(val message: String) : LoginOutcome
    data class Fail(val message: String) : LoginOutcome
}

/**
 * 深澜 srun 4k 校园网认证网络客户端：
 * - 所有探活与认证请求显式通过当前 Wi-Fi Network 的 socketFactory 发出，
 *   防止手机同时开启 4G/5G 时被蜂窝数据抢路由导致连不上内网认证网关（172.16.154.130）。
 */
class CampusNetClient(context: Context) {

    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    /** 查找当前已连接的 Wi-Fi 网络（若只连了移动网络则返回 null） */
    @Suppress("DEPRECATION")
    fun findWifiNetwork(): Network? {
        val active = cm.activeNetwork
        if (active != null) {
            val caps = cm.getNetworkCapabilities(active)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return active
            }
        }
        return cm.allNetworks.firstOrNull { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun buildWifiHttpClient(wifiNetwork: Network, followRedirects: Boolean = true): OkHttpClient =
        OkHttpClient.Builder()
            .socketFactory(wifiNetwork.socketFactory)
            .followRedirects(followRedirects)
            .followSslRedirects(followRedirects)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()

    /** 检测当前 Wi-Fi 是否已经放行外网（未被校园网劫持到认证页） */
    fun checkOnline(wifiNetwork: Network): Boolean {
        val client = buildWifiHttpClient(wifiNetwork, followRedirects = true)
        val checks = listOf(
            "http://connect.rom.miui.com/generate_204" to 204,
            "http://www.baidu.com" to 200,
            "http://www.qq.com" to 200,
        )
        for ((url, expectedCode) in checks) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Connection", "close")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val code = resp.code
                    if (expectedCode == 204 && code == 204) return true
                    if (code == 200) {
                        val finalUrl = resp.request.url.toString().lowercase()
                        val body = resp.body?.string()?.take(1200)?.lowercase().orEmpty()
                        if ("srun_portal" in finalUrl ||
                            "login-form" in body ||
                            "网络准入认证" in body ||
                            "校园网认证" in body
                        ) {
                            return@use
                        }
                        return true
                    }
                }
            } catch (_: Exception) {
                // 单条探活失败继续试下一条
            }
        }
        return false
    }

    private fun httpGet(client: OkHttpClient, url: String, retries: Int): String {
        var lastError: Exception? = null
        val total = retries.coerceAtLeast(1)
        for (i in 0 until total) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Connection", "close")
                    .build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw HttpStatusException(resp.code, text.take(120))
                    }
                    return text
                }
            } catch (e: HttpStatusException) {
                // 服务端已明确给出 HTTP 错误响应，重试无意义
                throw e
            } catch (e: Exception) {
                lastError = e
                if (i + 1 < total) {
                    Thread.sleep(1000L + i * 1000L)
                }
            }
        }
        throw lastError ?: IllegalStateException("请求失败")
    }

    private fun getAcId(client: OkHttpClient, portal: String): String {
        return runCatching {
            val html = httpGet(client, "$portal/", retries = 2)
            AC_ID_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() } ?: DEFAULT_AC_ID
        }.getOrDefault(DEFAULT_AC_ID)
    }

    private fun parseJsonp(raw: String): JSONObject {
        val trimmed = raw.trim()
        val start = trimmed.indexOf('(')
        val end = trimmed.lastIndexOf(')')
        val jsonText = if (start >= 0 && end > start) trimmed.substring(start + 1, end) else trimmed
        return JSONObject(jsonText)
    }

    /** 执行一次深澜 srun 4k 登录提交 */
    fun loginAttempt(
        wifiNetwork: Network,
        portalRaw: String,
        account: String,
        password: String,
    ): LoginOutcome {
        val portal = CampusNetStore.normalizePortal(portalRaw)
        val client = buildWifiHttpClient(wifiNetwork, followRedirects = true)
        val acId = getAcId(client, portal)

        val challenge = try {
            val chUrl = "$portal/cgi-bin/get_challenge?callback=dr1003&username=${urlEncode(account)}&ip="
            parseJsonp(httpGet(client, chUrl, retries = 3))
        } catch (e: Exception) {
            return LoginOutcome.Unreachable("认证网关不可达（${e.message ?: "请确认已连接校园网 Wi-Fi"}）")
        }

        val token = challenge.optString("challenge")
        val clientIp = challenge.optString("client_ip").ifBlank { challenge.optString("online_ip") }
        if (token.isBlank()) {
            val err = challenge.optString("error").ifBlank { "无响应" }
            return LoginOutcome.Fail("未获取到认证令牌（$err）")
        }

        val hmd5 = SrunCrypto.hmacMd5Hex(token, password)
        val info = SrunCrypto.buildInfo(account, password, clientIp, acId, token)
        val chksum = SrunCrypto.buildChksum(token, account, hmd5, acId, clientIp, info)

        val params = listOf(
            "action" to "login",
            "username" to account,
            "password" to "{MD5}$hmd5",
            "ac_id" to acId,
            "ip" to clientIp,
            "chksum" to chksum,
            "info" to info,
            "n" to "200",
            "type" to "1",
            "os" to "Android",
            "name" to "Android",
            "double_stack" to "0",
        )
        val query = params.joinToString("&") { (k, v) -> "${urlEncode(k)}=${urlEncode(v)}" }
        val loginUrl = "$portal/cgi-bin/srun_portal?callback=dr1003&$query"

        val resp = try {
            // 登录提交不重试：网关对短时间重复提交会报 E2532 认证间隔太短
            parseJsonp(httpGet(client, loginUrl, retries = 1))
        } catch (e: Exception) {
            return LoginOutcome.Fail("登录请求异常：${e.message ?: "网络异常"}")
        }

        val error = resp.optString("error")
        if (error == "ok") {
            val sucMsg = resp.optString("suc_msg").ifBlank { resp.optString("ploy_msg") }
            return LoginOutcome.Ok(sucMsg.ifBlank { "登录成功" })
        }

        val code = resp.optString("ecode").ifBlank { error }
        val msg = resp.optString("error_msg").ifBlank { resp.optString("ploy_msg") }.trim()
        val detail = listOf(code, msg).filter { it.isNotBlank() }.joinToString(" ")

        return when {
            "E2532" in code || "间隔" in detail -> LoginOutcome.WaitShort("认证间隔太短：$detail")
            "E2533" in code || "超过限制" in detail -> LoginOutcome.WaitLong("密码错误次数超限，需等待：$detail")
            "E2620" in code || "E6526" in code || "在线" in detail ->
                LoginOutcome.AlreadyOnline("账号已在线，无需重复登录")
            code.startsWith("E2553") || code.startsWith("E2531") || "E6506" in code ->
                LoginOutcome.CredentialError("账号或密码错误：$detail")
            "auth_info_error" in code || "chksum" in code.lowercase() ->
                LoginOutcome.Fail("协议校验失败（info/chksum）：$detail")
            else -> LoginOutcome.Fail("登录失败：$detail")
        }
    }

    private fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private class HttpStatusException(val code: Int, message: String) : RuntimeException("HTTP $code $message")

    companion object {
        private const val DEFAULT_AC_ID = "1"
        private const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"
        private val AC_ID_REGEX = Regex("""name="ac_id"[^>]*value="([^"]+)"""")
    }
}
