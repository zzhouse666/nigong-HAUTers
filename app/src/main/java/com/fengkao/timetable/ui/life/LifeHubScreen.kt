package com.fengkao.timetable.ui.life

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SportsTennis
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.vector.ImageVector
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.campusnet.CampusNetConfig
import com.fengkao.timetable.data.campusnet.CampusNetManager
import com.fengkao.timetable.data.campusnet.CampusNetPhase
import com.fengkao.timetable.data.campusnet.CampusNetState
import com.fengkao.timetable.data.life.CountdownCalculator
import com.fengkao.timetable.data.life.CountdownState
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.navigation.PageStack
import com.fengkao.timetable.ui.common.BackgroundPermissionGuideDialog
import com.fengkao.timetable.ui.common.BackgroundPermissionHelper
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsDivider
import com.fengkao.timetable.ui.profile.SettingsItem
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.profile.SettingsPage
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.profile.SettingsSwitchItem
import com.fengkao.timetable.ui.profile.SettingsTheme
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark

private enum class LifePage(val title: String) {
    HOME("生活"),
    COUNTDOWN("倒数日"),
    CAMPUS_MAP("校园地图导航"),
    SPORTS_VENUE("体育场馆"),
    DORM_UTILITY("宿舍电费"),
    CAMPUS_NET("校园网自动认证"),
    ;

    companion object {
        fun ofKey(key: String?): LifePage? = entries.firstOrNull { it.name == key }?.takeIf { it != HOME }
    }
}

private val INTERVAL_OPTIONS = listOf(
    30 to "每 30 秒",
    60 to "每 60 秒（默认）",
    120 to "每 2 分钟",
    300 to "每 5 分钟",
)

/**
 * 「生活」Tab：
 * 一级主页平铺倒数日、校内地图导航、宿舍电费与校园网自动认证卡片；
 * 地图导航采用无滚动全屏交互容器，其余工具使用统一二级详情页。
 */
@Composable
fun LifeHubScreen(main: MainViewModel) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val manager = remember(app) { app.container.campusNet }
    val countdownStore = remember(app) { app.container.countdowns }
    val netState by manager.state.collectAsState()
    val countdownState by countdownStore.state.collectAsState()
    val mainState by main.state.collectAsStateWithLifecycle()

    var stack by rememberSaveable { mutableStateOf(listOf(LifePage.HOME.name)) }
    var countdownAddSignal by remember { mutableIntStateOf(0) }
    fun go(page: LifePage) {
        if (stack.lastOrNull() != page.name) stack = stack + page.name
    }
    fun back() {
        stack = if (stack.size > 1) stack.dropLast(1) else listOf(LifePage.HOME.name)
    }

    LaunchedEffect(mainState.lifeTarget) {
        val target = LifePage.ofKey(mainState.lifeTarget) ?: return@LaunchedEffect
        main.consumeLifeTarget()
        stack = listOf(LifePage.HOME.name, target.name)
    }

    SettingsTheme {
        PageStack(stack, ::back) { key ->
            val page = LifePage.entries.firstOrNull { it.name == key } ?: LifePage.HOME
            androidx.compose.runtime.key(page.name) {
                if (page == LifePage.CAMPUS_MAP) {
                    CampusMapScreen(onBack = ::back)
                } else {
                    SettingsPage(
                        title = page.title,
                        onBack = if (page == LifePage.HOME) null else ::back,
                        actions = {
                            when (page) {
                                LifePage.CAMPUS_NET -> {
                                    IconButton(
                                        onClick = { manager.checkStatusNow() },
                                        enabled = !netState.busy,
                                    ) {
                                        if (netState.busy) {
                                            CircularProgressIndicator(
                                                Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = BrandGreen,
                                            )
                                        } else {
                                            Icon(Icons.Outlined.Refresh, "检测网络", tint = InkMid)
                                        }
                                    }
                                }
                                LifePage.COUNTDOWN -> {
                                    IconButton(onClick = { countdownAddSignal++ }) {
                                        Icon(Icons.Outlined.Add, "添加倒数日", tint = BrandGreen)
                                    }
                                }
                                else -> Unit
                            }
                        },
                    ) {
                        when (page) {
                            LifePage.HOME -> LifeHomeContent(
                                netState = netState,
                                countdownState = countdownState,
                                onOpenCountdown = { go(LifePage.COUNTDOWN) },
                                onOpenCampusMap = { go(LifePage.CAMPUS_MAP) },
                                onOpenSportsVenue = { go(LifePage.SPORTS_VENUE) },
                                onOpenDormUtility = { go(LifePage.DORM_UTILITY) },
                                onOpenCampusNet = { go(LifePage.CAMPUS_NET) },
                            )
                            LifePage.COUNTDOWN -> CountdownScreen(
                                store = countdownStore,
                                openEditorSignal = countdownAddSignal,
                            )
                            LifePage.SPORTS_VENUE -> SportsVenueScreen()
                            LifePage.DORM_UTILITY -> DormUtilityScreen(defaultAccount = mainState.settings.account)
                            LifePage.CAMPUS_NET -> CampusNetDetailContent(
                                manager = manager,
                                state = netState,
                                academicAccount = mainState.settings.account,
                            )
                            LifePage.CAMPUS_MAP -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LifeHomeContent(
    netState: CampusNetState,
    countdownState: CountdownState,
    onOpenCountdown: () -> Unit,
    onOpenCampusMap: () -> Unit,
    onOpenSportsVenue: () -> Unit,
    onOpenDormUtility: () -> Unit,
    onOpenCampusNet: () -> Unit,
) {
    val netBadge = lifeCardBadge(netState)
    val countdownBadge = remember(countdownState.events) {
        val top = countdownState.events.firstOrNull { it.pinned } ?: countdownState.events.firstOrNull()
        if (top == null) {
            "去添加" to InkGray
        } else {
            val comp = CountdownCalculator.compute(top)
            val txt = if (comp.isToday) "${top.title.take(5)} · 今天" else "${top.title.take(5)} · ${comp.displayDays}天"
            txt to Color(top.colorHex)
        }
    }

    LifeHubToolCard(
        title = "倒数日",
        subtitle = "公历农历倒数/正数 · 支持置顶、荧光高亮与桌面小部件",
        icon = Icons.Outlined.EventAvailable,
        iconTint = Color(0xFF3B82F6),
        iconBg = Color(0x1A3B82F6),
        badgeText = countdownBadge.first,
        badgeColor = countdownBadge.second,
        onClick = onOpenCountdown,
    )

    LifeHubToolCard(
        title = "校园地图导航",
        subtitle = "莲花街校内导航 · 教学楼/食堂/快递/宿舍/生活服务",
        icon = Icons.Outlined.Map,
        iconTint = Color(0xFF0EA5E9),
        iconBg = Color(0x1A0EA5E9),
        badgeText = "莲花街",
        badgeColor = Color(0xFF0EA5E9),
        onClick = onOpenCampusMap,
    )

    LifeHubToolCard(
        title = "体育场馆",
        subtitle = "乒乓球/羽毛球余量查询 · 分享链接识别与放号提醒",
        icon = Icons.Outlined.SportsTennis,
        iconTint = Color(0xFF10B981),
        iconBg = Color(0x1A10B981),
        badgeText = "可约查询",
        badgeColor = Color(0xFF059669),
        onClick = onOpenSportsVenue,
    )

    LifeHubToolCard(
        title = "宿舍电费",
        subtitle = "剩余电费余额、近 7 天日用电与欠费预警提醒",
        icon = Icons.Outlined.Bolt,
        iconTint = Color(0xFFEAB308),
        iconBg = Color(0x1AEAB308),
        badgeText = "完美校园",
        badgeColor = Color(0xFFD97706),
        onClick = onOpenDormUtility,
    )

    LifeHubToolCard(
        title = "校园网自动认证",
        subtitle = "适配深澜 srun 认证门户 · 支持后台断线自动重连",
        icon = Icons.Outlined.Wifi,
        iconTint = BrandGreen,
        iconBg = BrandGreenSoft,
        badgeText = netBadge.first,
        badgeColor = netBadge.second,
        onClick = onOpenCampusNet,
    )

    SettingsHint("更多校内生活效率工具将持续丰富到「生活」页。")
}

@Composable
private fun LifeHubToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    badgeText: String,
    badgeColor: Color,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                )
                Text(
                    subtitle,
                    fontSize = 12.sp,
                    color = InkGray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                badgeText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = badgeColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(badgeColor.copy(alpha = 0.12f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = InkGray,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun lifeCardBadge(state: CampusNetState): Pair<String, Color> {
    val cfg = state.config
    return when {
        !cfg.hasCredentials -> "未配置" to InkGray
        state.phase == CampusNetPhase.CREDENTIAL_ERROR -> "账密错误" to DangerFg
        state.phase == CampusNetPhase.ONLINE -> (if (cfg.backgroundGuard) "守护中·在线" else "已在线") to BrandGreen
        cfg.backgroundGuard -> "守护中" to BrandGreen
        cfg.autoAuthOnWifi -> "自动认证" to BrandGreen
        else -> "待认证" to InkMid
    }
}

@Composable
private fun CampusNetDetailContent(
    manager: CampusNetManager,
    state: CampusNetState,
    academicAccount: String,
) {
    val context = LocalContext.current
    val cfg = state.config

    var account by rememberSaveable(cfg.account) { mutableStateOf(cfg.account) }
    var password by rememberSaveable(cfg.password) { mutableStateOf(cfg.password) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var portal by rememberSaveable(cfg.portal) { mutableStateOf(cfg.portal) }
    var intervalSec by rememberSaveable(cfg.checkIntervalSec) { mutableIntStateOf(cfg.checkIntervalSec) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    var showBgPermGuide by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        manager.setBackgroundGuard(true)
        if (!granted) {
            Toast.makeText(context, "未授予通知权限，守护通知可能无法显示", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        if (cfg.hasCredentials && state.phase == CampusNetPhase.NO_WIFI && !state.busy) {
            manager.checkStatusNow()
        }
    }

    val statusDotColor = when (state.phase) {
        CampusNetPhase.ONLINE -> Color(0xFF2E9F5B)
        CampusNetPhase.CREDENTIAL_ERROR, CampusNetPhase.FAILED -> DangerFg
        CampusNetPhase.CHECKING, CampusNetPhase.AUTHENTICATING -> BrandGreen
        else -> InkGray
    }

    // ---- 1. 当前状态与一键操作 ----
    SettingsSection("当前状态") {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(statusDotColor))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        state.statusTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                    )
                    Text(
                        state.statusDetail,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = InkMid,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { manager.authenticateNow() },
                    enabled = !state.busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandGreen,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.busy) "处理中…" else "立即认证", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { manager.checkStatusNow() },
                    enabled = !state.busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("检测状态", color = InkDark)
                }
            }
        }
    }

    // ---- 2. 自动触发与后台守护 ----
    SettingsSection("自动策略") {
        SettingsSwitchItem(
            title = "自动认证（推荐）",
            icon = Icons.Outlined.Wifi,
            subtitle = "连上校园网 Wi-Fi 或打开应用时自动静默认证，无常驻通知",
            checked = cfg.autoAuthOnWifi,
            onChange = { enabled -> manager.setAutoAuthOnWifi(enabled) },
            divider = true,
        )
        SettingsSwitchItem(
            title = "后台自动守护",
            icon = Icons.Outlined.Refresh,
            subtitle = "挂起低打扰常驻通知并定时复查，被踢下线时后台自动重连",
            checked = cfg.backgroundGuard,
            onChange = { enabled ->
                if (!enabled) {
                    manager.setBackgroundGuard(false)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    manager.setBackgroundGuard(true)
                }
            },
            divider = true,
        )
        SettingsItem(
            title = "后台无限制电池权限引导",
            icon = Icons.Outlined.Tune,
            subtitle = "防止系统省电冻结导致校园网断线（支持全安卓机型）",
            value = if (BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) "已放行 ✓" else "去设置",
            valueColor = if (BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) BrandGreen else DangerFg,
        ) { showBgPermGuide = true }
    }

    BackgroundPermissionGuideDialog(
        visible = showBgPermGuide,
        showDontAskAgain = false,
        onDismiss = { showBgPermGuide = false },
    )

    // ---- 3. 账号配置（加密保存在本机，不含任何硬编码默认账密） ----
    SettingsSection("校园网账号配置") {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("账号与密码（加密保存在本机）", fontSize = 13.sp, color = InkMid)
                if (academicAccount.isNotBlank()) {
                    Text(
                        "填入教务学号",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandGreen,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { account = academicAccount.trim() }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
            }

            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                singleLine = true,
                label = { Text("校园网账号（通常为学号）") },
                colors = campusTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                label = { Text("校园网密码") },
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                            tint = InkGray,
                        )
                    }
                },
                colors = campusTextFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Tune, null, tint = InkMid, modifier = Modifier.size(18.dp))
                Text("高级设置（网关地址与检测间隔）", fontSize = 13.sp, color = InkMid, modifier = Modifier.weight(1f))
                Icon(
                    if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = InkGray,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(visible = showAdvanced) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = portal,
                        onValueChange = { portal = it },
                        singleLine = true,
                        label = { Text("认证网关地址") },
                        placeholder = { Text(CampusNetConfig.DEFAULT_PORTAL) },
                        colors = campusTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("后台检测间隔", fontSize = 13.5.sp, color = InkDark)
                        GlassDropdown(
                            text = INTERVAL_OPTIONS.firstOrNull { it.first == intervalSec }?.second
                                ?: "每 $intervalSec 秒",
                            options = INTERVAL_OPTIONS,
                            selectedValue = intervalSec,
                            onPick = { intervalSec = it },
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val trimmedAccount = account.trim()
                    if (trimmedAccount.isBlank() || password.isEmpty()) {
                        Toast.makeText(context, "请先填写校园网账号和密码", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    manager.saveAccountConfig(
                        account = trimmedAccount,
                        password = password,
                        portal = portal,
                        checkIntervalSec = intervalSec,
                    )
                    Toast.makeText(context, "已加密保存校园网配置", Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandGreen,
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("保存配置", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    SettingsHint("认证请求与连通性探活均强制绑定手机当前 Wi-Fi 网卡发出，即使同时开着 4G/5G 也能准确连上校内网关。")

    // ---- 4. 最近日志 ----
    SettingsSection("最近运行日志") {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    if (state.logs.isEmpty()) "暂无运行日志" else "最近 ${state.logs.size} 条记录",
                    fontSize = 12.5.sp,
                    color = InkGray,
                )
                if (state.logs.isNotEmpty()) {
                    TextButton(onClick = { manager.clearLogs() }) {
                        Text("清空", color = BrandGreen, fontSize = 12.5.sp)
                    }
                }
            }
            if (state.logs.isNotEmpty()) {
                SettingsDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.logs.take(15).forEach { line ->
                        Text(
                            line,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (IsDark) Color(0xFFD6DCEB) else InkMid,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun campusTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = InkDark,
    unfocusedTextColor = InkDark,
    focusedBorderColor = BrandGreen,
    unfocusedBorderColor = if (IsDark) Color(0x3DFFFFFF) else Color(0xFFD0D5E0),
    focusedLabelColor = BrandGreen,
    unfocusedLabelColor = InkGray,
    cursorColor = BrandGreen,
)
