package com.fengkao.timetable.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.fengkao.timetable.SyncScheduler
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.library.LibraryAccountManageContent
import com.fengkao.timetable.ui.pickup.PickupAccountScreen
import com.fengkao.timetable.ui.pickup.PickupAccountViewModel
import com.fengkao.timetable.ui.pickup.PickupVmFactories
import com.fengkao.timetable.ui.xuexitong.XuexitongAccountPage
import com.fengkao.timetable.ui.xuexitong.XuexitongViewModel
import com.fengkao.timetable.ui.theme.*
import com.fengkao.timetable.ui.navigation.PageStack

@Composable
fun ProfileScreen(
    viewModel: MainViewModel,
    xuexitongModel: XuexitongViewModel,
    pendingPage: String? = null,
    onConsumePendingPage: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val xuexitong by xuexitongModel.state.collectAsStateWithLifecycle()
    val pickupModel: PickupAccountViewModel = composeViewModel(factory = PickupVmFactories.mine())
    val pickupState by pickupModel.state.collectAsState()
    val infoModel: ProfileInfoViewModel = composeViewModel()
    val context = LocalContext.current
    val pageStateHolder = rememberSaveableStateHolder()
    var stack by rememberSaveable { mutableStateOf(listOf(ProfilePage.HOME.name)) }
    fun go(next: ProfilePage) { stack = pushProfilePage(stack, next) }
    fun back() { stack = popProfilePage(stack) }
    LaunchedEffect(pendingPage) {
        if (pendingPage != null) {
            runCatching { ProfilePage.valueOf(pendingPage) }.getOrNull()?.let { target ->
                stack = listOf(ProfilePage.HOME.name, target.name)
            }
            onConsumePendingPage()
        }
    }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by rememberSaveable { mutableStateOf<String?>(null) }
    var showWidgetCenter by rememberSaveable { mutableStateOf(false) }
    var exportedLog by remember { mutableStateOf<java.io.File?>(null) }
    var logExporting by remember { mutableStateOf(false) }
    var pendingNotifAction by remember { mutableStateOf<String?>(null) }
    var showBgPermGuide by rememberSaveable { mutableStateOf(false) }
    var bgPermDontAskAgain by rememberSaveable { mutableStateOf(false) }
    val appContainer = remember(context) {
        (context.applicationContext as com.fengkao.timetable.TimetableApp).container
    }
    val webVpn = appContainer.webVpn
    var unifiedAuthVersion by remember { mutableIntStateOf(0) }
    var libraryAuthVersion by remember { mutableIntStateOf(0) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val action = pendingNotifAction
        pendingNotifAction = null
        if (granted) {
            when (action) {
                "remind" -> {
                    viewModel.setClassRemindEnabled(true)
                    if (com.fengkao.timetable.ui.common.BackgroundPermissionHelper.shouldAutoPrompt(context)) {
                        bgPermDontAskAgain = true
                        showBgPermGuide = true
                    }
                }
                "countdown" -> viewModel.setOngoingCountdownEnabled(true)
            }
        } else {
            Toast.makeText(context, "未授予通知权限，无法在通知栏显示提醒", Toast.LENGTH_SHORT).show()
        }
    }
    fun needsNotifPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    val scope = rememberCoroutineScope()
    val s = state.settings
    val student = state.schedule?.student
    val name = student?.name?.takeIf { it.isNotBlank() } ?: s.account.ifBlank { "当前用户" }
    val studentId = student?.studentId?.takeIf { it.isNotBlank() } ?: s.account
    val term = state.term ?: TermCalculator.autoTerm()
    val start = viewModel.termStartOf(s, term)
    val today = TermCalculator.today()
    val week = TermCalculator.weekOf(start, today)
    val weekText = when {
        today.isBefore(start) -> "尚未开学 · 共 ${s.termWeeks} 周"
        week > s.termWeeks -> "学期已结束 · 共 ${s.termWeeks} 周"
        else -> "当前第 $week 周 · 共 ${s.termWeeks} 周"
    }
    SettingsTheme {
        PageStack(stack, ::back) { key ->
        val page = ProfilePage.valueOf(key)
        pageStateHolder.SaveableStateProvider(page.name) {
        SettingsPage(page.title, if (page == ProfilePage.HOME) null else ::back) {
            when (page) {
                ProfilePage.HOME -> {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite)
                        .clickable { go(ProfilePage.ACCOUNT) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        StudentAvatar(name)
                        Column(Modifier.weight(1f)) {
                            Text(name, color = InkDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("学号 ${studentId.ifBlank { "暂无信息" }}", color = InkGray, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = InkGray)
                    }
                    SettingsSection("课程与同步") {
                        SettingsItem("课程表设置", Icons.Outlined.CalendarMonth, "学期、上课时间、显示设置", divider = true) { go(ProfilePage.SCHEDULE) }
                        SettingsItem("桌面小部件", Icons.Outlined.Widgets, "澎湃风格课表、常用功能与倒数日小组件", divider = true) { showWidgetCenter = true }
                        SettingsItem("同步与数据", Icons.Outlined.Sync, "教务同步、自动更新") { go(ProfilePage.SYNC) }
                    }
                    val pickupLoggedCount = pickupState.loginStates.values.count { it.loggedIn }
                    val unifiedSaved = remember(unifiedAuthVersion, s.account) { webVpn.hasCredentials(s.account) }
                    val unifiedTicketOk = remember(unifiedAuthVersion) { webVpn.hasValidTicket() }
                    val libraryLoggedIn = remember(libraryAuthVersion) {
                        appContainer.library.hasWsSession() || appContainer.library.hasOpacSession()
                    }
                    SettingsSection("账号与服务") {
                        SettingsItem(
                            "统一身份认证",
                            Icons.Outlined.VpnKey,
                            subtitle = "校外 WebVPN 与图书馆统一登录",
                            value = when {
                                unifiedTicketOk -> "VPN 已连通"
                                unifiedSaved -> "已保存账密"
                                else -> "未配置"
                            },
                            valueColor = when {
                                unifiedTicketOk || unifiedSaved -> BrandGreen
                                else -> InkGray
                            },
                            divider = true,
                        ) { go(ProfilePage.UNIFIED_AUTH) }
                        SettingsItem(
                            "图书馆账号",
                            Icons.Outlined.LocalLibrary,
                            subtitle = "智慧空间选座与图书借阅账号",
                            value = if (libraryLoggedIn) "已登录" else "未登录",
                            valueColor = if (libraryLoggedIn) BrandGreen else InkGray,
                            divider = true,
                        ) { go(ProfilePage.LIBRARY_ACCOUNT) }
                        SettingsItem(
                            "学习通账号",
                            Icons.Outlined.Assignment,
                            subtitle = "作业、考试提醒与课程通知",
                            value = when {
                                xuexitong.sessionExpired -> "需重登"
                                xuexitong.loggedIn -> "已登录"
                                else -> "未登录"
                            },
                            valueColor = when {
                                xuexitong.sessionExpired -> DangerFg
                                xuexitong.loggedIn -> BrandGreen
                                else -> InkGray
                            },
                            divider = true,
                        ) { go(ProfilePage.XUEXITONG) }
                        SettingsItem(
                            "快递账号",
                            Icons.Outlined.LocalShipping,
                            subtitle = "淘宝菜鸟、拼多多、京东、顺丰、如意邻里",
                            value = if (pickupLoggedCount > 0) "已登 $pickupLoggedCount 个" else "未登录",
                            valueColor = if (pickupLoggedCount > 0) BrandGreen else InkGray,
                        ) { go(ProfilePage.PICKUP) }
                    }
                    SettingsSection("其他") {
                        SettingsItem("应用设置", Icons.Outlined.Settings, divider = true) { go(ProfilePage.APP) }
                        SettingsItem(
                            "赞助与支持",
                            Icons.Outlined.LocalCafe,
                            "请作者喝杯奶茶～",
                            divider = true,
                        ) { viewModel.openSponsorDialog() }
                        SettingsItem("关于", Icons.Outlined.Info) { go(ProfilePage.ABOUT) }
                    }
                }
                ProfilePage.PICKUP -> PickupAccountScreen(pickupModel)
                ProfilePage.UNIFIED_AUTH -> UnifiedAuthManagePage(
                    webVpn = webVpn,
                    defaultAccount = s.account,
                    onChanged = { unifiedAuthVersion++ },
                )
                ProfilePage.LIBRARY_ACCOUNT -> LibraryAccountManageContent(
                    defaultAccount = s.account,
                    onStatusChanged = {
                        libraryAuthVersion++
                        unifiedAuthVersion++
                    },
                )
                ProfilePage.ACCOUNT -> {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StudentAvatar(name, large = true)
                        Text(name, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = InkDark)
                        Text("学号 ${studentId.ifBlank { "暂无信息" }}", color = InkGray, fontSize = 13.sp)
                    }
                    SettingsSection(danger = true) {
                        SettingsItem("退出当前用户", Icons.AutoMirrored.Outlined.Logout, danger = true,
                            enabled = !state.syncing && !state.backgroundSyncing) { confirm = "user" }
                    }
                    if (state.syncing || state.backgroundSyncing) SettingsHint("正在同步，完成后可退出当前用户")
                }
                ProfilePage.SCHEDULE -> {
                    SettingsSection {
                        SettingsItem("学期设置", Icons.Outlined.CalendarMonth, weekText, divider = true) { go(ProfilePage.TERM) }
                        SettingsItem("上课时间", Icons.Outlined.Schedule, divider = true) { go(ProfilePage.PERIODS) }
                        SettingsSwitchItem("显示周末", Icons.Outlined.DateRange, "在课程表中显示周六 / 周日", s.showWeekend, viewModel::setShowWeekend, divider = true)
                        SettingsSwitchItem("显示晚课", Icons.Outlined.DarkMode, "在课程表中显示第 9–10 节晚课", s.showEvening, viewModel::setShowEvening)
                    }
                    SettingsSection("上课提醒与倒计时") {
                        SettingsSwitchItem(
                            "课前上课提醒",
                            Icons.Outlined.NotificationsActive,
                            "按开课前 ${s.classRemindMinutes} 分钟闹钟通知，开机后自动重排",
                            s.classRemindEnabled,
                            onChange = { enabled ->
                                if (enabled && needsNotifPermission()) {
                                    pendingNotifAction = "remind"
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.setClassRemindEnabled(enabled)
                                    if (enabled && com.fengkao.timetable.ui.common.BackgroundPermissionHelper.shouldAutoPrompt(context)) {
                                        bgPermDontAskAgain = true
                                        showBgPermGuide = true
                                    }
                                }
                            },
                            divider = true,
                        )
                        if (s.classRemindEnabled) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("提前提醒分钟数", fontSize = 14.sp, color = InkDark)
                                GlassDropdown(
                                    text = "提前 ${s.classRemindMinutes} 分钟",
                                    options = listOf(5, 10, 15, 20, 30).map { it to "提前 $it 分钟" },
                                    selectedValue = s.classRemindMinutes,
                                    onPick = viewModel::setClassRemindMinutes,
                                )
                            }
                            SettingsDivider()
                        }
                        SettingsSwitchItem(
                            "通知栏常驻上课倒计时",
                            Icons.Outlined.Timer,
                            "静默显示当前课程剩余分钟或下节课开课倒计时",
                            s.ongoingCountdownEnabled,
                            onChange = { enabled ->
                                if (enabled && needsNotifPermission()) {
                                    pendingNotifAction = "countdown"
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.setOngoingCountdownEnabled(enabled)
                                }
                            },
                            divider = true,
                        )
                        SettingsItem(
                            "后台无限制电池权限引导",
                            Icons.Outlined.BatterySaver,
                            subtitle = "避免夜间/后台杀进程导致课前提醒漏响（支持全安卓机型）",
                            value = if (com.fengkao.timetable.ui.common.BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) "已放行 ✓" else "去设置",
                            valueColor = if (com.fengkao.timetable.ui.common.BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) BrandGreen else DangerFg,
                        ) {
                            bgPermDontAskAgain = false
                            showBgPermGuide = true
                        }
                    }
                    SettingsSection { SettingsItem("管理已添加课程", Icons.AutoMirrored.Outlined.List) { go(ProfilePage.COURSES) } }
                }
                ProfilePage.TERM -> {
                    SettingsSection {
                        SettingsValue("当前学期", term.label)
                        SettingsItem("入学年级", Icons.Outlined.School,
                            value = if (s.enrollmentYear > 0) "${s.enrollmentYear} 级" else "未设置",
                            divider = true) { editor = "enroll" }
                        SettingsItem("学制", Icons.Outlined.Timeline, value = "${s.programYears} 年",
                            divider = true) { editor = "program" }
                        // 下面三项由作者在坚果云 term.txt 维护，这里只读
                        SettingsValue("第一周第一天", start.toString())
                        SettingsValue("学期周数", "${s.termWeeks} 周")
                        SettingsValue("期末周", "第 ${s.finalWeek.takeIf { it > 0 } ?: s.termWeeks} 周")
                    }
                    SettingsHint("第一周第一天、学期周数、期末周由作者在坚果云统一维护，App 启动时自动同步，不需要手动设置。")
                    SettingsHint(weekText)
                    val range = TermCalculator.graduationLabel(s.enrollmentYear, s.programYears)
                    SettingsHint(
                        if (range.isNotBlank()) "可选学期范围：入学到毕业，$range"
                        else "设置入学年级与学制后，学期选择只提供入学到毕业之间的学期"
                    )
                }
                ProfilePage.PERIODS -> {
                    SettingsSection {
                        s.periodTimes().forEach { SettingsValue("第 ${it.period} 节", "${it.startText()} – ${it.endText()}") }
                        SettingsItem("编辑上课时间", Icons.Outlined.Edit) { editor = "periods" }
                    }
                }
                ProfilePage.COURSES -> CourseManagement(state, viewModel)
                ProfilePage.SYNC -> {
                    SyncSummary(state, viewModel::refresh)
                    SettingsSection {
                        SettingsSwitchItem("自动更新课程表", Icons.Outlined.Sync,
                            "启动时自动同步，并每 ${SyncScheduler.PERIOD_HOURS} 小时后台更新", s.autoSync, viewModel::setAutoSync)
                    }
                }
                ProfilePage.XUEXITONG -> XuexitongAccountPage(xuexitong, xuexitongModel)
                ProfilePage.APP -> {
                    SettingsSection {
                        SettingsItem("外观", Icons.Outlined.DarkMode, value = ThemeMode.of(s.themeMode).label,
                            divider = true) { editor = "theme" }
                        SettingsItem("导出日志", Icons.Outlined.BugReport,
                            if (logExporting) "正在导出…" else "导出最近的运行日志，发现异常时发给开发者",
                            divider = true, enabled = !logExporting) {
                            if (logExporting) return@SettingsItem
                            logExporting = true
                            scope.launch {
                                val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    com.fengkao.timetable.util.LogExporter.export(context)
                                }
                                logExporting = false
                                if (file == null) {
                                    Toast.makeText(context, "导出失败，请重试", Toast.LENGTH_SHORT).show()
                                } else {
                                    com.fengkao.timetable.util.LogExporter.copyEmail(context)
                                    exportedLog = file
                                }
                            }
                        }
                        SettingsItem("高级设置", Icons.Outlined.Settings) { go(ProfilePage.ADVANCED) }
                    }
                }
                ProfilePage.ADVANCED -> {
                    SettingsSection {
                        SettingsSwitchItem("预测性返回手势", Icons.Outlined.Swipe, "返回时随手势预览上一页，可取消返回", s.predictiveBack, viewModel::setPredictiveBack)
                    }
                    SettingsHint("连接设置与同步与数据使用同一份配置")
                }
                ProfilePage.ABOUT -> AboutPage(
                    openPrivacy = { go(ProfilePage.PRIVACY) },
                    openDisclaimer = { go(ProfilePage.DISCLAIMER) },
                    openAnnouncement = { go(ProfilePage.ANNOUNCEMENT) },
                    openLicenses = { go(ProfilePage.LICENSES) },
                    state = state,
                    onCheckUpdate = { viewModel.checkUpdate(manual = true) },
                    onOpenUpdate = { com.fengkao.timetable.ui.update.openUpdatePage(context, it) },
                )
                ProfilePage.PRIVACY -> {
                    val doc by infoModel.privacy.collectAsStateWithLifecycle()
                    DocumentReaderPage(doc, "暂无隐私说明内容", infoModel::loadPrivacy)
                }
                ProfilePage.DISCLAIMER -> {
                    val doc by infoModel.disclaimer.collectAsStateWithLifecycle()
                    DocumentReaderPage(doc, "暂无免责与使用说明内容", infoModel::loadDisclaimer)
                }
                ProfilePage.ANNOUNCEMENT -> {
                    val doc by infoModel.announcement.collectAsStateWithLifecycle()
                    DocumentReaderPage(doc, "暂无最新公告", infoModel::loadAnnouncement)
                }
                ProfilePage.LICENSES -> LicensesPage(infoModel)
            }
        }
        }
        }
        ProfileEditors(editor, s, start, viewModel) { editor = null }
        com.fengkao.timetable.ui.common.BackgroundPermissionGuideDialog(
            visible = showBgPermGuide,
            showDontAskAgain = bgPermDontAskAgain,
            onDismiss = { showBgPermGuide = false },
        )
        if (showWidgetCenter) {
            com.fengkao.timetable.ui.widget.WidgetCenterSheet(onDismiss = { showWidgetCenter = false })
        }
        exportedLog?.let { file ->
            AlertDialog(
                onDismissRequest = { exportedLog = null },
                containerColor = CardWhite,
                title = { Text("日志已导出") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "文件：${file.name}（${(file.length() / 1024).coerceAtLeast(1)} KB）",
                            color = InkDark, fontSize = 13.5.sp,
                        )
                        Text(
                            "开发者邮箱：${com.fengkao.timetable.util.LogExporter.DEVELOPER_EMAIL}\n已复制到剪贴板，也可以直接把日志文件发过去。",
                            color = InkGray, fontSize = 12.5.sp, lineHeight = 18.sp,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        com.fengkao.timetable.util.LogExporter.share(context, file)
                        exportedLog = null
                    }) { Text("发送邮件", color = BrandGreen) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = {
                            com.fengkao.timetable.util.LogExporter.copyEmail(context)
                            Toast.makeText(context, "邮箱已复制", Toast.LENGTH_SHORT).show()
                        }) { Text("再复制邮箱", color = InkGray) }
                        TextButton(onClick = { exportedLog = null }) { Text("关闭", color = InkGray) }
                    }
                },
            )
        }

        confirm?.let { action ->
            val user = action == "user"
            val busy = state.syncing || state.backgroundSyncing
            AlertDialog(
                onDismissRequest = { confirm = null },
                title = { Text("确认退出当前用户？") },
                text = { Text("将清除本机保存的教务账号密码与课表缓存，之后需要重新登录。") },
                confirmButton = {
                    TextButton(enabled = !busy, onClick = {
                        confirm = null
                        if (user) viewModel.logout()
                    }) { Text("退出", color = DangerFg) }
                },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
                containerColor = CardWhite,
            )
        }
    }
}

private fun hostOf(url: String) = runCatching { java.net.URI(url).host ?: url }.getOrDefault(url)

@Composable
private fun UnifiedAuthManagePage(
    webVpn: com.fengkao.timetable.data.network.WebVpnManager,
    defaultAccount: String,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by rememberSaveable { mutableStateOf(webVpn.savedAccount(defaultAccount)) }
    var password by remember { mutableStateOf(webVpn.savedPassword()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var hasTicket by remember { mutableStateOf(webVpn.hasValidTicket()) }

    SettingsSection("统一身份认证账号（本机加密保存）") {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "河工大统一身份认证账号密码将使用 Android Keystore AES-GCM 加密保存在本机，用于校外 WebVPN、教务兜底与图书馆一键登录。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = InkGray,
            )
            OutlinedTextField(
                value = account,
                onValueChange = { account = it },
                label = { Text("统一认证学号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("统一身份认证密码") },
                singleLine = true,
                visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                            tint = InkGray,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        if (account.isBlank() || password.isBlank()) {
                            Toast.makeText(context, "请填写学号与统一认证密码", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        busy = true
                        statusMsg = null
                        scope.launch {
                            val res = webVpn.login(account, password)
                            busy = false
                            hasTicket = webVpn.hasValidTicket()
                            onChanged()
                            res.onSuccess {
                                statusMsg = "WebVPN 与统一身份认证登录成功 ✓"
                            }.onFailure {
                                statusMsg = "登录失败：${it.message}"
                            }
                        }
                    },
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (busy) "验证中…" else "保存并登录 WebVPN")
                }
                OutlinedButton(
                    onClick = {
                        webVpn.clearCredentials()
                        password = ""
                        hasTicket = false
                        statusMsg = "已清除统一身份认证与 WebVPN 会话"
                        onChanged()
                    },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("清除", color = DangerFg)
                }
            }
            Text(
                text = "当前 WebVPN 状态：" + if (hasTicket) "已取得有效会话票据（校外自动兜底就绪）" else "尚未登录（校外触发时将自动按上方凭据登录）",
                fontSize = 12.sp,
                color = if (hasTicket) BrandGreen else InkGray,
            )
            statusMsg?.let { msg ->
                Text(
                    msg,
                    fontSize = 12.5.sp,
                    color = if (msg.contains("失败")) DangerFg else BrandGreen,
                )
            }
        }
    }
}
