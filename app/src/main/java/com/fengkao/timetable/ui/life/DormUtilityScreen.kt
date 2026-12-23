package com.fengkao.timetable.ui.life

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.life.DormRoom
import com.fengkao.timetable.data.life.DormUtilityClient
import com.fengkao.timetable.data.life.DormWaterDetail
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsDivider
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 宿舍电费查询页（完美校园）：查电费余额、近 7 天日用电柱状图、近 3 月累计、欠费自动提醒与网页充值入口。
 */
@Composable
internal fun DormUtilityScreen(defaultAccount: String) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val client = remember(app) { app.container.dormUtility }
    val scope = rememberCoroutineScope()

    var sid by remember { mutableStateOf(client.savedSid(defaultAccount)) }
    var rooms by remember { mutableStateOf<List<DormRoom>>(emptyList()) }
    var selectedRoom by remember { mutableStateOf<DormRoom?>(null) }
    var detail by remember { mutableStateOf<DormWaterDetail?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var thresholdKwh by remember { mutableDoubleStateOf(client.savedThresholdKwh()) }
    var showCustomThreshold by remember { mutableStateOf(false) }
    var customThresholdInput by remember { mutableStateOf("") }
    var showWebFallback by remember { mutableStateOf(false) }

    fun queryWater(room: DormRoom) {
        scope.launch {
            busy = true
            errMsg = null
            val res = withContext(Dispatchers.IO) { client.fetchWaterDetail(sid, room.verify) }
            busy = false
            res.onSuccess { detail = it }
                .onFailure { errMsg = it.message }
        }
    }

    fun queryRooms() {
        if (sid.isBlank()) {
            Toast.makeText(context, "请先填写学号", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            busy = true
            errMsg = null
            val res = withContext(Dispatchers.IO) { client.fetchRooms(sid) }
            res.onSuccess { list ->
                rooms = list
                val first = list.first()
                selectedRoom = first
                val detRes = withContext(Dispatchers.IO) { client.fetchWaterDetail(sid, first.verify) }
                detRes.onSuccess { detail = it }.onFailure { errMsg = it.message }
            }.onFailure {
                errMsg = it.message
            }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        if (sid.isNotBlank()) queryRooms()
    }

    // 1. 学号查询栏 + 欠费阈值设置 + 网页直达
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = sid,
                onValueChange = { sid = it },
                singleLine = true,
                label = { Text("学号") },
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { queryRooms() },
                enabled = !busy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
            ) {
                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (busy) "查询中" else "查询", fontSize = 13.sp)
            }
        }

        val presetValues = listOf(0.0, 10.0, 15.0, 20.0, 30.0)
        val thresholdLabel = when {
            thresholdKwh <= 0.0 -> "关闭"
            thresholdKwh == thresholdKwh.toInt().toDouble() -> "${thresholdKwh.toInt()} 度"
            else -> "${"%.1f".format(thresholdKwh)} 度"
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "低电提醒：",
                fontSize = 12.5.sp,
                color = InkMid,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
            GlassDropdown(
                text = thresholdLabel,
                options = listOf(
                    0.0 to "关闭",
                    10.0 to "10 度",
                    15.0 to "15 度",
                    20.0 to "20 度",
                    30.0 to "30 度",
                    -1.0 to "自定义…",
                ),
                selectedValue = if (thresholdKwh in presetValues) thresholdKwh else -1.0,
                onPick = { picked ->
                    if (picked < 0.0) {
                        customThresholdInput = if (thresholdKwh > 0.0) {
                            if (thresholdKwh == thresholdKwh.toInt().toDouble()) thresholdKwh.toInt().toString()
                            else "%.1f".format(thresholdKwh)
                        } else ""
                        showCustomThreshold = true
                    } else {
                        thresholdKwh = picked
                        client.saveThresholdKwh(picked)
                    }
                },
            )
            OutlinedButton(
                onClick = { showWebFallback = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Outlined.OpenInBrowser, null, tint = BrandGreen, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("官方网页", fontSize = 12.sp, color = BrandGreen, maxLines = 1)
            }
        }
    }

    if (rooms.size > 1) {
        SettingsSection("绑定房间（点选切换）") {
            rooms.forEachIndexed { idx, r ->
                val active = r.verify == selectedRoom?.verify
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (active) BrandGreenSoft else Color.Transparent)
                        .clickable { selectedRoom = r; queryWater(r) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(r.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkDark, modifier = Modifier.weight(1f))
                    if (r.odd.isNotBlank()) {
                        val oddNum = r.odd.trim().toDoubleOrNull()
                        val oddText = if (oddNum != null) {
                            "${"%.1f".format(oddNum)} 度（约 ${"%.2f".format(oddNum * DormUtilityClient.FIXED_UNIT_PRICE)} 元）"
                        } else {
                            "${r.odd} 度"
                        }
                        Text(oddText, fontSize = 13.sp, color = BrandGreen)
                    }
                }
                if (idx != rooms.lastIndex) SettingsDivider()
            }
        }
    }

    errMsg?.let { SettingsHint(it, error = true) }

    if (busy && detail == null) {
        Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
            Spacer(Modifier.width(8.dp))
            Text("正在连接完美校园查电费…", fontSize = 13.sp, color = InkGray)
        }
    }

    detail?.let { d ->
        val remainKwh = d.remainKwh
        val remainYuan = d.remainYuan
        val isLow = remainKwh != null && thresholdKwh > 0 && remainKwh < thresholdKwh
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 22.dp, bgColor = CardWhite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bolt, null, tint = if (isLow) DangerFg else BrandGreen, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.room, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    Text(d.device, fontSize = 11.5.sp, color = InkGray)
                }
                if (isLow) {
                    Text(
                        "电量偏低",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DangerFg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(DangerFg.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricBox(
                        label = "剩余电量",
                        value = remainKwh?.let { "%.1f 度".format(it) } ?: "—",
                        highlight = isLow,
                        modifier = Modifier.weight(1f),
                    )
                    MetricBox(
                        label = "约合余额",
                        value = remainYuan?.let { "%.2f 元".format(it) } ?: "—",
                        highlight = isLow,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricBox(
                        label = "今日已用",
                        value = d.todayKwh?.let { "%.1f 度".format(it) } ?: "—",
                        highlight = false,
                        modifier = Modifier.weight(1f),
                    )
                    MetricBox(
                        label = "固定电价",
                        value = "0.56 元/度",
                        highlight = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (d.week.isNotEmpty()) {
            val maxUse = d.week.mapNotNull { it.second.toDoubleOrNull() }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
            SettingsSection("近 7 天日用电趋势（度）") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    d.week.forEach { (day, valStr) ->
                        val v = valStr.toDoubleOrNull() ?: 0.0
                        val barH = ((v / maxUse) * 68.0).toInt().coerceIn(8, 68)
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(valStr.take(4), fontSize = 10.sp, color = InkMid)
                            Box(
                                Modifier
                                    .width(20.dp)
                                    .height(barH.dp)
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                    .background(BrandGreen),
                            )
                            Text(day.takeLast(5), fontSize = 10.sp, color = InkGray)
                        }
                    }
                }
            }
        }

        if (d.month.isNotEmpty()) {
            SettingsSection("近 3 个月用电合计") {
                d.month.forEachIndexed { idx, (ym, u) ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(ym, fontSize = 14.sp, color = InkDark, modifier = Modifier.weight(1f))
                        Text("$u 度", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = BrandGreen)
                    }
                    if (idx != d.month.lastIndex) SettingsDivider()
                }
            }
        }
    }

    SettingsHint("数据来自完美校园校内电控服务（customercode=43），余额按固定电价 0.56 元/度折算，无需绑定教务账号密码。")

    if (showCustomThreshold) {
        AlertDialog(
            onDismissRequest = { showCustomThreshold = false },
            containerColor = CardWhite,
            title = { Text("自定义提醒电量", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("当宿舍剩余电量低于该度数时提示（填 0 表示关闭提醒）", fontSize = 12.5.sp, color = InkGray)
                    OutlinedTextField(
                        value = customThresholdInput,
                        onValueChange = { s ->
                            if (s.all { it.isDigit() || it == '.' } && s.count { it == '.' } <= 1) {
                                customThresholdInput = s
                            }
                        },
                        singleLine = true,
                        label = { Text("电量阈值") },
                        suffix = { Text("度") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val v = customThresholdInput.trim().toDoubleOrNull()
                        if (v == null || v < 0.0 || v > 9999.0) {
                            Toast.makeText(context, "请输入 0～9999 之间的有效度数", Toast.LENGTH_SHORT).show()
                        } else {
                            thresholdKwh = v
                            client.saveThresholdKwh(v)
                            showCustomThreshold = false
                            val label = if (v == v.toInt().toDouble()) "${v.toInt()} 度" else "${"%.1f".format(v)} 度"
                            Toast.makeText(
                                context,
                                if (v <= 0.0) "已关闭低电提醒" else "已设置低于 $label 时提醒",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                ) { Text("确定", color = BrandGreen, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomThreshold = false }) { Text("取消", color = InkGray) }
            },
        )
    }

    if (showWebFallback) {
        SimpleWebFallbackDialog(
            title = "完美校园电费官方页",
            url = DormUtilityClient.H5_URL,
            onDismiss = { showWebFallback = false },
        )
    }
}

@Composable
private fun MetricBox(
    label: String,
    value: String,
    highlight: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (highlight) DangerFg.copy(alpha = 0.08f) else BrandGreenSoft)
            .border(0.75.dp, if (highlight) DangerFg.copy(alpha = 0.3f) else Hairline, RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (highlight) DangerFg else BrandGreen)
        Text(label, fontSize = 11.sp, color = InkGray, modifier = Modifier.padding(top = 2.dp))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SimpleWebFallbackDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(CardWhite)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭", tint = InkMid) }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        }
                        loadUrl(url)
                    }
                },
            )
        }
    }
}
