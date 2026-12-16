package com.fengkao.timetable.ui.pickup

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fengkao.timetable.ui.pickup.PickupBrand
import com.fengkao.timetable.data.pickup.model.Platform
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.GlassControlColor
import com.fengkao.timetable.ui.theme.GlassSelectedColor
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.glassRim

/** 从 Compose Context 找到宿主 Activity（全屏亮码改横屏/亮度用） */
fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun IdCodeScreen(
    vm: IdCodeViewModel,
    embedded: Boolean = false,
    onOpenAccounts: (() -> Unit)? = null,
) {
    val state by vm.state.collectAsState()
    val platforms = ID_CODE_PLATFORMS

    // 单击卡片进入全屏亮码；单击全屏任意处退出
    var fullscreen by remember { mutableStateOf(false) }
    // 全屏显示全部平台身份码（「全部平台码」按钮进入）
    var showAllCodes by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(vm) {
        vm.toastMessage.collect { msg ->
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 淘宝账号菜鸟档案未激活（waybill-5026）→ 引导弹窗
    if (state.needCainiaoActivate) {
        CainiaoActivateDialog(
            accountHint = state.taobaoAccountHint,
            onDismiss = { vm.dismissCainiaoActivate() },
            onNeverShow = { vm.neverShowCainiaoActivate() },
            onSwitchAccount = onOpenAccounts,
        )
    }

    // 每次打开页面刷新身份码
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refreshAll()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    PullToRefreshBox(
        isRefreshing = state.loading,
        onRefresh = { vm.refreshAll(force = true) },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = if (embedded) 116.dp else 24.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (embedded) Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        else Modifier
                            .background(MaterialTheme.colorScheme.surface)
                            .statusBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ),
            ) {
                if (!embedded) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "身份码",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        IconButton(onClick = { vm.refreshAll(force = true) }) {
                            if (state.loading) {
                                CircularProgressIndicator(
                                    Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.5.dp,
                                )
                            } else {
                                Icon(
                                    Icons.Filled.Refresh, "刷新",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }

                // ===== 平台切换：轻玻璃轨道分段控件（深浅高对比度）=====
                Row(
                    Modifier
                        .fillMaxWidth()
                        .appleGlassCard(corner = 14.dp, bgColor = GlassControlColor)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (p in platforms) {
                        val selected = p == state.selected
                        Row(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .then(
                                    if (selected) {
                                        Modifier
                                            .background(GlassSelectedColor)
                                            .border(0.75.dp, glassRim(), RoundedCornerShape(11.dp))
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { vm.select(p) }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                p.label,
                                fontSize = 13.sp,
                                maxLines = 1,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) BrandGreen else InkMid,
                            )
                        }
                    }
                }
            }

            val code = state.codes[state.selected]
            if (code == null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (embedded) 16.dp else 20.dp, vertical = 12.dp)
                        .appleGlassCard(corner = 24.dp)
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "暂无身份码\n下拉刷新或先登录对应平台账号",
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = InkMid,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                    )
                    if (state.selected == Platform.TAOBAO && state.taobaoAccountHint.isNotBlank()) {
                        Text(
                            "当前登录淘宝账号：${state.taobaoAccountHint}",
                            color = InkDark,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    if (state.selected == Platform.TAOBAO && !state.taobaoErrorDetail.isNullOrBlank()) {
                        Text(
                            state.taobaoErrorDetail!!,
                            color = InkGray,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    if (onOpenAccounts != null) {
                        TextButton(onClick = onOpenAccounts) {
                            Text("切换 / 管理快递账号", color = BrandGreen)
                        }
                    }
                }
            } else {
                Column(Modifier.padding(horizontal = if (embedded) 16.dp else 20.dp, vertical = 12.dp)) {
                        // ===== 身份码大卡 =====
                        Card(
                            Modifier
                                .fillMaxWidth()
                                .clickable { fullscreen = true },
                            shape = MaterialTheme.shapes.large,
                            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                        ) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 24.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val accent = PickupBrand.PlatformColor[state.selected] ?: PickupBrand.Indigo
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(10.dp)
                                            .background(accent, CircleShape),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        state.selected.label,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1A1B23),
                                    )
                                }
                                Spacer(Modifier.height(16.dp))

                                // 条码：缓存命中组合期直出，未命中后台渲染（v1.0.10 渲染管线）
                                BarcodeImage(
                                    content = code.content,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(10f / 3f),
                                    contentDescription = "身份码条形码",
                                )
                                Spacer(Modifier.height(16.dp))
                                // 码号文字单独显示（对齐 H5 原版 displayValue:false）
                                Text(
                                    code.content,
                                    fontSize = 20.sp,
                                    letterSpacing = 3.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1A1B23),
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // 倒计时徽章：局部 collect，秒跳只重组这一小块
                                    CountdownBadge(vm)
                                    Box(
                                        Modifier
                                            .background(Color(0xFFF1F0F8), RoundedCornerShape(50))
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            "点击卡片全屏亮码",
                                            fontSize = 12.sp,
                                            color = Color(0xFF46464F),
                                        )
                                    }
                                }
                            }
                        }

                        // 未登录提示
                        if (state.isReal[state.selected] == false) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "⚠ 该平台未登录，请到「我的」页登录后查看身份码",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        // ===== 快捷操作行 =====
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { vm.refreshAll(force = true) },
                                enabled = !state.loading,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PickupBrand.Indigo,
                                ),
                            ) {
                                if (state.loading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("刷新身份码")
                            }
                            Button(
                                onClick = { showAllCodes = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PickupBrand.Violet,
                                ),
                            ) {
                                Icon(Icons.Filled.GridView, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("全部平台码")
                            }
                        }
                    }
                }
            }
        }
    // ===== 全屏全部平台码（按钮进入；单击任意处退出；淘宝/拼多多均分屏高）=====
    if (showAllCodes) {
        Dialog(
            onDismissRequest = { showAllCodes = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) { detectTapGestures(onTap = { showAllCodes = false }) }
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.loading) {
                    CircularProgressIndicator(Modifier.padding(12.dp), color = Color.White)
                }
                // 每个平台均分剩余高度（weight），条码 ContentScale.Fit 自适应，
                // 免 verticalScroll——任何屏幕都无需上下滑动即可看到全部五码
                platforms.forEach { p ->
                    val code = state.codes[p]
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            p.label,
                            fontSize = 15.sp,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                        if (code != null) {
                            BarcodeImage(
                                content = code.content,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp),
                                contentDescription = "${p.label}身份码条形码",
                            )
                            Text(
                                code.content,
                                fontSize = 13.sp,
                                letterSpacing = 2.sp,
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                            )
                        } else {
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(
                                    "暂无身份码（未登录或拉取失败）",
                                    fontSize = 13.sp,
                                    color = Color.Gray,
                                )
                            }
                        }
                    }
                }
                Text("单击屏幕退出", fontSize = 13.sp, color = Color.Gray)
            }
        }
    }

    // ===== 全屏身份码（单击卡片进入；单击任意处退出；白底黑码、自动最大亮度、避开系统安全区并在不溢出前提下最大化横屏展码）=====
    if (fullscreen) {
        val code = state.codes[state.selected]
        // 全屏期间最大亮度（不旋转屏幕方向，条码本身旋转 90° 横向展示；
        // DisposableEffect 退出时恢复原亮度）
        val activity = remember(context) { context.findActivity() }
        DisposableEffect(Unit) {
            if (activity != null) {
                // 亮度：记录原值 → 拉满（BRIGHTNESS_OVERRIDE_FULL = 1f），改的是 window 属性不写系统设置
                val prevBrightness = activity.window.attributes.screenBrightness
                val lp = activity.window.attributes
                lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                activity.window.attributes = lp
                onDispose {
                    val lp2 = activity.window.attributes
                    lp2.screenBrightness = prevBrightness
                    activity.window.attributes = lp2
                }
            } else {
                onDispose { }
            }
        }
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // 白底黑码：亮码场景白底对比度更高，扫码枪/弱光识别率更好
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
                    .pointerInput(Unit) { detectTapGestures(onTap = { fullscreen = false }) },
                contentAlignment = Alignment.Center,
            ) {
                if (code != null) {
                    // 先避开挖孔屏/状态栏/导航栏并保留白边静区，再用 requiredSize 解除父约束夹紧，
                    // 让旋转 90° 后的容器真正吃到完整安全长边，且 ContentScale.Fit 保证零溢出
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(horizontal = 12.dp, vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val portrait = maxHeight >= maxWidth
                        val targetWidth = if (portrait) maxHeight else maxWidth
                        val targetHeight = if (portrait) maxWidth else maxHeight
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .requiredSize(width = targetWidth, height = targetHeight)
                                .then(if (portrait) Modifier.rotate(90f) else Modifier),
                        ) {
                            BarcodeImage(
                                content = code.content,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                width = 3000,
                                height = 1000,
                                contentDescription = "身份码条形码（全屏）",
                                contentScale = ContentScale.Fit,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                code.content,
                                fontSize = 15.sp,
                                letterSpacing = 1.5.sp,
                                color = Color(0xFF1A1B23),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 倒计时徽章：独立 collect IdCodeViewModel.countdown，每秒跳动只重组这一个徽章，
 * 身份码页其余内容（条码/卡片/分段控件）零重组 —— v1.0.10「每秒掉帧一次」的第二根因修复点。
 */
@Composable
private fun CountdownBadge(vm: IdCodeViewModel) {
    val sec by vm.countdown.collectAsState()
    sec?.let {
        Box(
            Modifier
                .background(Color(0xFFF1F0F8), RoundedCornerShape(50))
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                "服务端对齐刷新 ${it / 60}:${(it % 60).toString().padStart(2, '0')}",
                fontSize = 12.sp,
                color = Color(0xFF46464F),
            )
        }
    }
}

/**
 * 淘宝身份码取码被拒（waybill-5026 手淘用户不存在）引导弹窗：
 * 保持原版链接引导结构，并补充同手机号淘宝小号排查提示与切换账号入口。
 */
@Composable
private fun CainiaoActivateDialog(
    accountHint: String,
    onDismiss: () -> Unit,
    onNeverShow: () -> Unit,
    onSwitchAccount: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val links = listOf(
        "菜鸟驿站·身份码" to
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code",
        "菜鸟驿站·学堂" to
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/school",
    )
    fun open(url: String) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        titleContentColor = InkDark,
        textContentColor = InkMid,
        title = { Text("需要激活菜鸟驿站", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "淘宝账号在菜鸟驿站暂无档案，暂无法获取身份码。点击下方链接跳转淘宝，打开一次菜鸟驿站完成激活后，回到本页刷新即可。",
                    color = InkMid,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                )
                val hintSuffix = if (accountHint.isNotBlank()) "（当前：$accountHint）" else ""
                Text(
                    "如平时菜鸟正常使用，可能是登录了同手机号下的淘宝小号${hintSuffix}，建议退出后切换淘宝主号重新登录。",
                    color = InkGray,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                for ((label, url) in links) {
                    Text(
                        label,
                        color = BrandGreen,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { open(url) }
                            .padding(vertical = 4.dp),
                    )
                }
                if (onSwitchAccount != null) {
                    Text(
                        "切换淘宝账号",
                        color = BrandGreen,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable {
                                onDismiss()
                                onSwitchAccount()
                            }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("我知道了", color = BrandGreen) }
        },
        dismissButton = {
            TextButton(onClick = onNeverShow) {
                Text("不再展示", color = InkGray)
            }
        },
    )
}
