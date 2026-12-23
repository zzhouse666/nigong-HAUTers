package com.fengkao.timetable.ui.academic

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.info.CampusInfoCategory
import com.fengkao.timetable.data.info.CampusInfoClient
import com.fengkao.timetable.data.info.CampusInfoItem
import com.fengkao.timetable.data.info.CampusInfoSnapshot
import com.fengkao.timetable.data.info.VpnAuthRequiredException
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 教务系统板块 · 信息中心：
 * 聚合工大新闻、8 处院部通知、就业网宣讲会与双选会（1 小时缓存，免登录）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoCenterScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as TimetableApp
    val webVpn = app.container.webVpn
    val client = remember(context, webVpn) { CampusInfoClient(context, webVpn) }

    var snapshot by remember { mutableStateOf<CampusInfoSnapshot?>(client.readCache()) }
    var loading by remember { mutableStateOf(false) }
    var progressDone by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(client.totalSourceCount) }
    var progressName by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CampusInfoCategory.ALL) }
    var keyword by remember { mutableStateOf("") }

    var activeItem by remember { mutableStateOf<CampusInfoItem?>(null) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var previewLoading by remember { mutableStateOf(false) }
    var previewNeedVpnAuth by remember { mutableStateOf(false) }
    var showVpnAuthDialog by remember { mutableStateOf(false) }
    var vpnAccInput by remember { mutableStateOf(webVpn.savedAccount()) }
    var vpnPwdInput by remember { mutableStateOf(webVpn.savedPassword()) }
    var vpnAuthBusy by remember { mutableStateOf(false) }
    var vpnAuthErr by remember { mutableStateOf<String?>(null) }

    fun loadPreview(item: CampusInfoItem) {
        activeItem = item
        previewText = null
        previewNeedVpnAuth = false
        previewLoading = true
        scope.launch {
            val res = client.fetchArticlePreview(item.url)
            res.onSuccess {
                previewText = it
            }.onFailure { err ->
                previewNeedVpnAuth = err is VpnAuthRequiredException ||
                    (err.message?.contains("VPN", ignoreCase = true) == true)
                previewText = if (previewNeedVpnAuth) {
                    "该内容位于校内栏目（校外直连提示「请使用 VPN 访问」）。登录统一身份认证开启校外 WebVPN 后即可直接阅读正文。"
                } else {
                    "正文预览失败：${err.message ?: "请直接打开原网页"}"
                }
            }
            previewLoading = false
        }
    }

    fun refresh(force: Boolean) {
        if (loading) return
        loading = true
        progressDone = 0
        progressTotal = client.totalSourceCount
        progressName = "准备拉取…"
        scope.launch {
            val fresh = client.fetchAll(force = force) { done, total, name ->
                progressDone = done
                progressTotal = total
                progressName = name
            }
            if (fresh.items.isNotEmpty() || snapshot == null) {
                snapshot = fresh
            } else {
                snapshot = snapshot?.copy(errors = fresh.errors)
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (!client.isCacheFresh(snapshot)) {
            refresh(force = false)
        }
    }

    val filteredItems = remember(snapshot, selectedCategory, keyword) {
        val list = snapshot?.items.orEmpty()
        val q = keyword.trim().lowercase()
        list.filter { item ->
            val catOk = selectedCategory == CampusInfoCategory.ALL || item.category == selectedCategory
            if (!catOk) return@filter false
            if (q.isEmpty()) true
            else item.title.lowercase().contains(q) ||
                item.source.lowercase().contains(q) ||
                item.place.lowercase().contains(q)
        }
    }

    // 搜索框 + 刷新状态栏
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = keyword,
            onValueChange = { keyword = it },
            placeholder = { Text("搜索标题、部门或宣讲地点…") },
            leadingIcon = { Icon(Icons.Outlined.Search, null, tint = InkGray) },
            trailingIcon = {
                if (keyword.isNotEmpty()) {
                    IconButton(onClick = { keyword = "" }) {
                        Icon(Icons.Outlined.Close, "清空", tint = InkGray)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CampusInfoCategory.entries.forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label, fontSize = 13.sp) },
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val timeText = snapshot?.fetchedAt?.takeIf { it > 0L }?.let {
                val fmt = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                "更新于 ${fmt.format(Date(it))} · 共 ${filteredItems.size} 条（1 小时缓存）"
            } ?: "免登录聚合 11 处校内公开源"
            Text(
                text = timeText,
                fontSize = 12.sp,
                color = InkGray,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { refresh(force = true) },
                enabled = !loading,
            ) {
                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text(if (loading) "刷新中" else "刷新")
            }
        }

        if (loading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleGlassCard(14.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "正在拉取 $progressName（$progressDone/$progressTotal）…",
                    fontSize = 12.sp,
                    color = InkMid,
                )
                LinearProgressIndicator(
                    progress = { (progressDone.toFloat() / progressTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = BrandGreen,
                )
            }
        }

        val errs = snapshot?.errors.orEmpty()
        if (errs.isNotEmpty() && !loading) {
            Text(
                text = "部分源本次未取到（不影响其余结果）：${errs.take(2).joinToString("；")}",
                fontSize = 11.sp,
                color = Color(0xFFB45309),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (filteredItems.isEmpty() && !loading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleGlassCard(18.dp)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (keyword.isNotBlank()) "未搜到相关资讯，换个关键词试试" else "暂无资讯，点击右上角刷新重试",
                    color = InkGray,
                    fontSize = 14.sp,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                filteredItems.forEach { item ->
                    InfoItemCard(item = item) {
                        loadPreview(item)
                    }
                }
            }
        }
    }

    // 正文速览底部弹窗
    activeItem?.let { item ->
        ModalBottomSheet(
            onDismissRequest = { activeItem = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val meta = listOfNotNull(
                    item.source.takeIf { it.isNotBlank() },
                    item.date.takeIf { it.isNotBlank() },
                    item.place.takeIf { it.isNotBlank() },
                    item.state.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, fontSize = 12.sp, color = InkGray)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (previewLoading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                            Text("正在加载正文预览…", fontSize = 13.sp, color = InkGray)
                        }
                    } else {
                        Text(previewText.orEmpty(), fontSize = 14.sp, lineHeight = 22.sp, color = InkDark)
                    }
                }
                if (previewNeedVpnAuth) {
                    OutlinedButton(
                        onClick = {
                            vpnAuthErr = null
                            showVpnAuthDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("配置统一身份认证并开启校外 WebVPN", color = BrandGreen)
                    }
                }
                Button(
                    onClick = {
                        val openUrl = client.browserUrlFor(item.url)
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(openUrl)))
                        }.onFailure {
                            Toast.makeText(context, "未找到可用的浏览器", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.OpenInBrowser, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("在浏览器中打开原文")
                }
            }
        }
    }

    if (showVpnAuthDialog) {
        AlertDialog(
            onDismissRequest = { if (!vpnAuthBusy) showVpnAuthDialog = false },
            title = { Text("配置统一身份认证（WebVPN）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("登录后将加密保存凭据，教务处、图书馆等校外受限内容会自动切换 WebVPN 读取。", fontSize = 12.sp, color = InkGray)
                    OutlinedTextField(
                        value = vpnAccInput,
                        onValueChange = { vpnAccInput = it },
                        label = { Text("学号") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vpnPwdInput,
                        onValueChange = { vpnPwdInput = it },
                        label = { Text("统一身份认证密码") },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    vpnAuthErr?.let { Text(it, fontSize = 12.sp, color = Color(0xFFDC2626)) }
                }
            },
            confirmButton = {
                Button(
                    enabled = !vpnAuthBusy && vpnAccInput.isNotBlank() && vpnPwdInput.isNotBlank(),
                    onClick = {
                        vpnAuthBusy = true
                        vpnAuthErr = null
                        scope.launch {
                            val r = webVpn.login(vpnAccInput, vpnPwdInput)
                            vpnAuthBusy = false
                            r.onSuccess {
                                showVpnAuthDialog = false
                                activeItem?.let { loadPreview(it) }
                                Toast.makeText(context, "WebVPN 登录成功，正在重试读取", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                vpnAuthErr = it.message ?: "登录失败"
                            }
                        }
                    },
                ) { Text(if (vpnAuthBusy) "登录中…" else "登录并重试") }
            },
            dismissButton = {
                TextButton(enabled = !vpnAuthBusy, onClick = { showVpnAuthDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun InfoItemCard(
    item: CampusInfoItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .appleGlassCard(16.dp)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.source,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = BrandGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(BrandGreenSoft)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (item.state.isNotBlank()) {
                Text(
                    text = item.state,
                    fontSize = 11.sp,
                    color = Color(0xFF0369A1),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0x1A0369A1))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (item.date.isNotBlank()) {
                Text(item.date, fontSize = 11.sp, color = InkGray)
            }
        }
        Text(
            text = item.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = InkDark,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.place.isNotBlank()) {
            Text(
                text = "地点：${item.place}",
                fontSize = 12.sp,
                color = InkMid,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
