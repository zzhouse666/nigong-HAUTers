package com.fengkao.timetable.data.life

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fengkao.timetable.MainActivity
import com.fengkao.timetable.R
import com.fengkao.timetable.widget.WidgetClicks
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DormRoom(
    val name: String,
    val verify: String,
    val odd: String = "",
    val use: String = "",
)

data class DormWaterDetail(
    val room: String,
    val verify: String,
    val device: String,
    val remainKwh: Double?,
    val unitPrice: Double = DormUtilityClient.FIXED_UNIT_PRICE,
    val todayKwh: Double?,
    val price: String,
    val boughtYuan: Double?,
    val week: List<Pair<String, String>>,
    val month: List<Pair<String, String>>,
) {
    /** 完美校园不直接返回元余额，按固定电价 0.56 元/度折算约合余额 */
    val remainYuan: Double?
        get() = remainKwh?.let { it * unitPrice }
}

/**
 * 宿舍电费查询客户端（完美校园 https://xqh5.17wanxiao.com，河工大 customerCode = 43）。
 * 支持帮室友查电费（独立记忆查询学号与欠费提醒阈值），低于阈值立即发系统通知。
 */
class DormUtilityClient(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("dorm_utility_prefs", Context.MODE_PRIVATE)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    fun savedSid(fallback: String): String =
        prefs.getString("sid", "").orEmpty().ifBlank { fallback }

    fun saveSid(sid: String) = prefs.edit().putString("sid", sid.trim()).apply()

    fun savedThresholdKwh(): Double = when {
        prefs.contains("threshold_kwh") -> prefs.getFloat("threshold_kwh", 15f).toDouble()
        prefs.contains("threshold_yuan") -> prefs.getFloat("threshold_yuan", 15f).toDouble()
        else -> 15.0
    }

    fun saveThresholdKwh(kwh: Double) =
        prefs.edit().putFloat("threshold_kwh", kwh.toFloat().coerceIn(0f, 9999f)).apply()

    fun fetchRooms(sid: String): Result<List<DormRoom>> {
        val clean = sid.trim()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("请先填写学号"))
        saveSid(clean)
        val param = JSONObject().put("cmd", "getbindroom").put("account", clean)
        return call(param, "getbindroom", null).mapCatching { inner ->
            val arr = inner.optJSONArray("roomlist")
            val objs = when {
                arr != null -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                inner.optString("roomverify").isNotBlank() || inner.optString("roomfullname").isNotBlank() -> listOf(inner)
                else -> emptyList()
            }
            val list = objs.mapNotNull { r ->
                val verify = r.optString("roomverify").trim()
                if (verify.isBlank()) null
                else {
                    val det = r.optJSONArray("detaillist")?.optJSONObject(0)
                    DormRoom(
                        name = r.optString("roomfullname").ifBlank { verify },
                        verify = verify,
                        odd = det?.optString("odd").orEmpty(),
                        use = det?.optString("use").orEmpty(),
                    )
                }
            }
            if (list.isEmpty()) {
                throw IllegalStateException("该学号尚未在完美校园绑定宿舍房间")
            }
            list
        }
    }

    private fun parseYearMonthKey(raw: String): Int? {
        val digits = Regex("""(\d{4})\D*(\d{1,2})""").find(raw.trim()) ?: return null
        val y = digits.groupValues[1].toIntOrNull() ?: return null
        val m = digits.groupValues[2].toIntOrNull() ?: return null
        if (y !in 2000..2100 || m !in 1..12) return null
        return y * 100 + m
    }

    fun fetchWaterDetail(sid: String, verify: String): Result<DormWaterDetail> {
        val ts = SimpleDateFormat("yyyyMMddHHmmss", Locale.CHINA).format(Date()) + "000"
        val param = JSONObject()
            .put("cmd", "h5_getstuindexpage")
            .put("roomverify", verify)
            .put("account", sid.trim())
            .put("timestamp", ts)
        return call(param, "h5_getstuindexpage", "JBSWaterElecService").mapCatching { inner ->
            val mod = inner.optJSONArray("modlist")?.optJSONObject(0)
            val week = buildList {
                val arr = mod?.optJSONArray("weekuselist")
                if (arr != null) {
                    val items = (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        val d = o.optString("date").trim()
                        val u = o.optString("use").trim()
                        if (d.isBlank()) null else d to u
                    }
                    // 完美校园可能按最新日期倒序返回，按日期倒序取最近 7 天再恢复正序展示
                    addAll(items.sortedByDescending { it.first }.take(7).reversed())
                }
            }
            val month = buildList {
                val arr = mod?.optJSONArray("monthuselist")
                if (arr != null) {
                    val ymNow = java.time.YearMonth.now()
                    val cutoff = ymNow.minusMonths(12).let { it.year * 100 + it.monthValue }
                    val items = (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        val ym = o.optString("yearmonth").trim()
                        val mu = o.optString("monthuse").trim()
                        val key = parseYearMonthKey(ym) ?: return@mapNotNull null
                        if (ym.isBlank() || key < cutoff) null else Triple(key, ym, mu)
                    }
                    // 完美校园若后端只留存 2023 等陈旧账单则过滤隐藏，只保留近 12 个月内最新 3 个月
                    addAll(items.sortedByDescending { it.first }.take(3).map { it.second to it.third })
                }
            }
            val room = inner.optString("roomfullname").ifBlank { inner.optString("roomverify") }
            if (room.isBlank() && mod == null) {
                throw IllegalStateException("未能解析该房间的电费详情")
            }
            val detail = DormWaterDetail(
                room = room,
                verify = inner.optString("roomverify", verify),
                device = mod?.optString("devicename").orEmpty().ifBlank { "智能电控" },
                remainKwh = parseNum(mod?.opt("odd")),
                unitPrice = FIXED_UNIT_PRICE,
                todayKwh = parseNum(mod?.opt("todayuse")),
                price = mod?.optString("price").orEmpty(),
                boughtYuan = parseNum(mod?.opt("sumbuy")),
                week = week,
                month = month,
            )
            checkLowBalanceAlert(detail)
            detail
        }
    }

    private fun checkLowBalanceAlert(detail: DormWaterDetail) {
        val remainKwh = detail.remainKwh ?: return
        val threshold = savedThresholdKwh()
        if (threshold <= 0.0 || remainKwh >= threshold) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = appContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "宿舍电量不足提醒", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val pi = PendingIntent.getActivity(
            appContext,
            8501,
            Intent(appContext, MainActivity::class.java)
                .setAction(WidgetClicks.ACTION_OPEN_LIFE)
                .putExtra(WidgetClicks.EXTRA_LIFE_PAGE, "DORM_UTILITY")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val remainYuan = detail.remainYuan ?: (remainKwh * FIXED_UNIT_PRICE)
        val n = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("宿舍电量不足提醒")
            .setContentText(
                "${detail.room} 当前剩余 ${"%.1f".format(remainKwh)} 度" +
                    "（约 ${"%.2f".format(remainYuan)} 元，低于预警 ${"%.0f".format(threshold)} 度），记得及时充值",
            )
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(appContext).notify(8502, n) }
    }

    private fun call(param: JSONObject, method: String, command: String?): Result<JSONObject> = runCatching {
        val q = buildString {
            append("param=").append(URLEncoder.encode(param.toString(), "UTF-8"))
            append("&customercode=").append(HAUT_CUSTOMER_CODE)
            append("&method=").append(URLEncoder.encode(method, "UTF-8"))
            if (command != null) append("&command=").append(URLEncoder.encode(command, "UTF-8"))
        }
        val req = Request.Builder()
            .url("$ENDPOINT?$q")
            .post(ByteArray(0).toRequestBody(null))
            .header("User-Agent", UA)
            .header("Accept", "*/*")
            .header("Origin", "https://xqh5.17wanxiao.com")
            .header("X-Requested-With", "com.newcapec.mobile.ncp")
            .header("Referer", "https://xqh5.17wanxiao.com/userwaterelecmini/index.html")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        val text = http.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("完美校园返回 HTTP ${resp.code}")
            body
        }
        val payload = runCatching { JSONObject(text) }.getOrNull()
            ?: throw IllegalStateException("完美校园未返回 JSON（请检查网络连接）")
        val code = payload.optString("code_", payload.optString("code", ""))
        if (code != "0" && code != "200") {
            val msg = payload.optString("message_", payload.optString("message", "")).trim()
            throw IllegalStateException(msg.ifBlank { "完美校园返回错误码 $code" })
        }
        var body: Any? = payload.opt("body")
        for (i in 0 until 3) {
            if (body !is String) break
            body = runCatching { JSONObject(body) }.getOrNull() ?: break
        }
        (body as? JSONObject) ?: throw IllegalStateException("电费数据解析失败")
    }

    private fun parseNum(v: Any?): Double? = when (v) {
        null -> null
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull()
        else -> null
    }

    companion object {
        const val ENDPOINT = "https://xqh5.17wanxiao.com/smartWaterAndElectricityService/SWAEServlet"
        const val H5_URL = "https://xqh5.17wanxiao.com/userwaterelecmini/index.html"
        const val HAUT_CUSTOMER_CODE = 43
        /** 河工大固定电价（元/度），用于将剩余度数折算为约合余额 */
        const val FIXED_UNIT_PRICE = 0.56
        private const val CHANNEL_ID = "dorm_utility_alert"
        private const val UA = "Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Version/4.0 Chrome/127.0.6533.103 Mobile Safari/537.36 Wanxiao/5.8.6"
    }
}
