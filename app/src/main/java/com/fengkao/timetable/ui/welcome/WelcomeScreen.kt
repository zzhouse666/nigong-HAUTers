package com.fengkao.timetable.ui.welcome

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fengkao.timetable.R
import com.fengkao.timetable.SyncScheduler
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.ui.MainUiState
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.common.AppCard
import com.fengkao.timetable.ui.login.TeachingLoginForm
import com.fengkao.timetable.ui.navigation.LocalPredictiveBack
import com.fengkao.timetable.ui.navigation.PageMotion
import com.fengkao.timetable.ui.navigation.PageStack
import com.fengkao.timetable.ui.profile.*
import com.fengkao.timetable.ui.theme.*
import kotlinx.coroutines.delay

private enum class WelcomeStep(val label: String, val title: String, val subtitle: String) {
    INTRO("欢迎", "欢迎使用泥工", "河南工业大学 · 课表 · 学习 · 快递 · 组件"),
    TEACHING("教务", "连接教务账户", "使用河南工业大学正方教务学号与密码，自动同步课表与教务查询。"),
    PREFERENCES("偏好", "学业与课表偏好", "完成带 * 必填项即可继续，其余偏好多端随时可在「我的」修改。"),
    WIDGETS("小部件", "添加桌面小部件", "推荐把「常用功能 4×2」和「当日课表」放到桌面，上课与常用入口抬眼即达。"),
}

@Composable
fun WelcomeScreen(mainModel: MainViewModel) {
    val main by mainModel.state.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(main.settings.welcomeStep) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var showWidgetCenter by rememberSaveable { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val keyboard = LocalSoftwareKeyboardController.current
    val busy = main.loginBusy || main.firstFetchActive || main.welcomeSaving

    fun go(next: Int) {
        keyboard?.hide()
        step = next.coerceIn(0, WelcomeStep.entries.lastIndex)
        mainModel.setWelcomeStep(step)
    }
    fun back() {
        keyboard?.hide()
        if (!main.loginBusy && !main.firstFetchActive && !main.welcomeSaving) go(step - 1)
    }

    val pages = WelcomeStep.entries.take(step + 1).map { it.name }
    SettingsTheme {
        CompositionLocalProvider(LocalPredictiveBack provides main.settings.predictiveBack) {
            val current = WelcomeStep.entries[step.coerceIn(0, WelcomeStep.entries.lastIndex)]
            val academicConfigured = main.settings.enrollmentYear > 0 && main.settings.programYearsSelected
            val canContinue = !busy && when (current) {
                WelcomeStep.TEACHING -> main.loggedIn && !main.firstFetchFailed
                WelcomeStep.PREFERENCES -> academicConfigured
                else -> true
            }
            val bottomHint = when {
                current == WelcomeStep.PREFERENCES && !academicConfigured ->
                    "请先完成带 * 的入学年级与学制选择"
                current == WelcomeStep.PREFERENCES ->
                    "进入主页后将为你标注常用自定义与账号入口"
                else -> null
            }
            val bottomHintError = current == WelcomeStep.PREFERENCES && !academicConfigured

            WelcomeLayout(
                step = current,
                onBack = if (current == WelcomeStep.INTRO) null else ::back,
                backEnabled = !main.loginBusy && !main.firstFetchActive && !main.welcomeSaving,
                nextLabel = when (current) {
                    WelcomeStep.INTRO -> "开始设置"
                    WelcomeStep.TEACHING -> "下一步"
                    WelcomeStep.PREFERENCES -> "下一步"
                    WelcomeStep.WIDGETS -> if (main.loggedIn) "完成并进入" else "完成并去登录"
                },
                nextEnabled = canContinue,
                saving = main.welcomeSaving,
                onNext = {
                    if (current == WelcomeStep.WIDGETS) mainModel.finishWelcome()
                    else go(current.ordinal + 1)
                },
                skip = if (current == WelcomeStep.TEACHING && !main.loggedIn && !busy)
                    ({ go(current.ordinal + 1) }) else null,
                bottomHint = bottomHint,
                bottomHintError = bottomHintError,
                error = main.welcomeError,
            ) {
                PageStack(pages, ::back, motion = PageMotion.WELCOME) { page ->
                    holder.SaveableStateProvider(page) {
                        val pageStep = WelcomeStep.valueOf(page)
                        WelcomeBody(
                            step = pageStep,
                            title = pageStep.title,
                            subtitle = pageStep.subtitle,
                        ) {
                            when (pageStep) {
                                WelcomeStep.INTRO -> WelcomeIntro()
                                WelcomeStep.TEACHING -> TeachingSetup(main, mainModel)
                                WelcomeStep.PREFERENCES -> {
                                    SettingsSection("必填学业设置") {
                                        RequiredSettingsItem(
                                            title = "入学年级",
                                            icon = Icons.Outlined.School,
                                            subtitle = "决定可选学期的起点",
                                            value = if (main.settings.enrollmentYear > 0) "${main.settings.enrollmentYear} 级" else "请选择",
                                            filled = main.settings.enrollmentYear > 0,
                                            divider = true,
                                        ) { editor = "enroll" }
                                        RequiredSettingsItem(
                                            title = "学制",
                                            icon = Icons.Outlined.Timeline,
                                            subtitle = "决定可选学期的终点（毕业）",
                                            value = if (main.settings.programYearsSelected) "${main.settings.programYears} 年" else "请选择",
                                            filled = main.settings.programYearsSelected,
                                            divider = false,
                                        ) { editor = "program" }
                                    }
                                    val gradeHint = TermCalculator.graduationLabel(main.settings.enrollmentYear, main.settings.programYears)
                                    if (gradeHint.isNotBlank() && main.settings.programYearsSelected) {
                                        SettingsHint("按当前设置：$gradeHint；学期列表将仅展示入学到毕业之间的学期。")
                                    } else {
                                        SettingsHint("入学年级与学制用于限定你的可选学期范围，选好后即可进入主页。")
                                    }

                                    SettingsSection("显示与同步") {
                                        SettingsSwitchItem(
                                            "显示周末",
                                            Icons.Outlined.DateRange,
                                            "显示周六、周日",
                                            main.settings.showWeekend,
                                            mainModel::setShowWeekend,
                                            divider = true,
                                            subtitleColor = InkMid,
                                        )
                                        SettingsSwitchItem(
                                            "显示晚课",
                                            Icons.Outlined.DarkMode,
                                            "显示第 9–10 节晚课",
                                            main.settings.showEvening,
                                            mainModel::setShowEvening,
                                            divider = true,
                                            subtitleColor = InkMid,
                                        )
                                        SettingsSwitchItem(
                                            "自动更新课程表",
                                            Icons.Outlined.Sync,
                                            "启动时同步，每 ${SyncScheduler.PERIOD_HOURS} 小时后台更新",
                                            main.settings.autoSync,
                                            mainModel::setAutoSync,
                                            subtitleColor = InkMid,
                                        )
                                    }

                                    SettingsSection("学期与作息") {
                                        val term = main.term ?: TermCalculator.autoTerm()
                                        // 这两个值由远端 term.txt 统一下发，本地改了下次启动也会被覆盖，
                                        // 所以这里只展示，不给编辑入口。
                                        SettingsValue("第一周第一天", mainModel.termStartOf(main.settings, term).toString(), InkMid)
                                        SettingsValue("学期周数", "${main.settings.termWeeks} 周 · 期末周 ${main.settings.finalWeek}", InkMid)
                                        SettingsItem(
                                            "上课时间",
                                            Icons.Outlined.Schedule,
                                            "查看并调整每一节课的时间",
                                        ) { editor = "periods" }
                                    }
                                    if (main.settings.passwordEnc.isBlank()) {
                                        SettingsHint("登录教务账户时勾选「记住密码」，即可使用自动更新。")
                                    }
                                }
                                WelcomeStep.WIDGETS -> {
                                    com.fengkao.timetable.ui.widget.WidgetHighlightPreviewStrip()
                                    SettingsSection("全部桌面小部件") {
                                        WelcomeFeature(
                                            "常用功能（4×2）· 推荐",
                                            "左侧实时看近期课程，右侧一键直达学习通、空教室与身份码",
                                            Icons.Outlined.Widgets,
                                            divider = true,
                                        )
                                        WelcomeFeature(
                                            "当日课表（2×2 / 4×2 / 4×4）",
                                            "实时呈现课程与地点；今日课程上完自动展示明日课程预告",
                                            Icons.Outlined.CalendarMonth,
                                            divider = true,
                                        )
                                        WelcomeFeature(
                                            "周课表网格（4×4）",
                                            "马卡龙周课表网格，支持切换半周与第 9–10 节晚课",
                                            Icons.Outlined.GridView,
                                            divider = false,
                                        )
                                    }
                                    Button(
                                        onClick = { showWidgetCenter = true },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = BrandGreenSoft,
                                            contentColor = BrandGreen,
                                        ),
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                    ) {
                                        Icon(Icons.Outlined.AddToHomeScreen, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("添加桌面小部件", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    SettingsHint("也可先进入主页，随时前往「我的 → 桌面小部件」添加到桌面。")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showWidgetCenter) {
            com.fengkao.timetable.ui.widget.WidgetCenterSheet(onDismiss = { showWidgetCenter = false })
        }

        ProfileEditors(
            editor,
            main.settings,
            mainModel.termStartOf(main.settings, main.term ?: TermCalculator.autoTerm()),
            mainModel,
        ) { editor = null }
    }
}

@Composable
private fun WelcomeLayout(
    step: WelcomeStep,
    onBack: (() -> Unit)?,
    backEnabled: Boolean,
    nextLabel: String,
    nextEnabled: Boolean,
    saving: Boolean,
    onNext: () -> Unit,
    skip: (() -> Unit)?,
    bottomHint: String?,
    bottomHintError: Boolean,
    error: String?,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .98f else 1f, tween(if (pressed) 80 else 160), label = "welcome-button")
    Column(
        Modifier
            .fillMaxSize()
            .background(appBackground())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                if (onBack != null) IconButton(onClick = onBack, enabled = backEnabled) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "上一步", tint = InkDark)
                }
            }
            Text("初次设置", color = InkMid, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${step.ordinal + 1} / ${WelcomeStep.entries.size}", color = InkMid, fontSize = 12.sp)
        }
        WelcomeProgressBar(step)
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp)) {
            if (error != null) {
                Text(error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            Button(
                onClick = onNext,
                enabled = nextEnabled,
                interactionSource = interaction,
                modifier = Modifier.fillMaxWidth().height(52.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
            ) {
                if (saving) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    AnimatedContent(
                        nextLabel,
                        transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) },
                        label = "welcome-action-label",
                    ) { label ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(10.dp))
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
                when {
                    skip != null -> TextButton(onClick = skip) { Text("暂时跳过", color = InkMid) }
                    bottomHint != null -> Text(
                        bottomHint,
                        color = if (bottomHintError) DangerFg else InkMid,
                        fontSize = 12.sp,
                        fontWeight = if (bottomHintError) FontWeight.Medium else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeProgressBar(step: WelcomeStep) {
    val position by animateFloatAsState(step.ordinal.toFloat(), tween(360, easing = FastOutSlowInEasing), label = "welcome-step-marker")
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = WelcomeStep.entries.size
            val gapTotal = 6.dp * (count - 1)
            val width = (maxWidth - gapTotal) / count
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WelcomeStep.entries.forEach { item ->
                    val done = item.ordinal < step.ordinal
                    Box(
                        Modifier
                            .width(width)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (done) BrandGreen.copy(alpha = 0.45f) else Hairline),
                    )
                }
            }
            Box(
                Modifier
                    .offset(x = (width + 6.dp) * position)
                    .width(width)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(BrandGreen),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WelcomeStep.entries.forEach { item ->
                Text(
                    item.label,
                    Modifier.weight(1f),
                    color = if (item == step) BrandGreen else InkMid,
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    fontWeight = if (item == step) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun WelcomeBody(
    step: WelcomeStep,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centered = step == WelcomeStep.INTRO
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp, if (centered) Alignment.CenterVertically else Alignment.Top),
        ) {
            if (step != WelcomeStep.INTRO) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(title, color = InkDark, fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                    Text(subtitle, color = InkMid, fontSize = 14.sp, lineHeight = 22.sp)
                }
            }
            content()
        }
    }
}

@Composable
private fun WelcomeIntro() {
    IntroReveal(0, scale = true) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.ic_app_logo), "泥工 App 图标", modifier = Modifier.size(116.dp))
        }
    }
    IntroReveal(70) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                WelcomeStep.INTRO.title,
                color = InkDark,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Text(
                WelcomeStep.INTRO.subtitle,
                color = InkMid,
                fontSize = 14.sp,
                lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
    IntroReveal(140) {
        SettingsSection {
            WelcomeFeature("课表与提醒", "教务同步、自定义课表头与笔记提醒", Icons.Outlined.CalendarMonth, divider = true)
            WelcomeFeature("学习中心", "成绩、考场、空教室与学习通待办集合", Icons.Outlined.School, divider = true)
            WelcomeFeature("快递取件码", "菜鸟、拼多多、京东、顺丰取件码汇总", Icons.Outlined.LocalShipping, divider = true)
            WelcomeFeature("桌面组件", "常用功能与多尺寸液态玻璃课表小部件", Icons.Outlined.Widgets, divider = false)
        }
    }
}

@Composable
private fun IntroReveal(delayMillis: Long, scale: Boolean = false, content: @Composable () -> Unit) {
    var appeared by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { Animatable(if (appeared) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!appeared) {
            appeared = true
            delay(delayMillis)
            reveal.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
    }
    Box(
        Modifier.fillMaxWidth().graphicsLayer {
            alpha = reveal.value
            translationY = (1f - reveal.value) * 16.dp.toPx()
            scaleX = if (scale) .96f + .04f * reveal.value else 1f
            scaleY = scaleX
        },
    ) { content() }
}

@Composable
private fun WelcomeFeature(title: String, detail: String, icon: ImageVector, divider: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(CircleShape).background(BrandGreenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = InkDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = InkMid, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
    }
    if (divider) SettingsDivider()
}

@Composable
private fun RequiredSettingsItem(
    title: String,
    icon: ImageVector,
    subtitle: String,
    value: String,
    filled: Boolean,
    divider: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = InkDark, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(" *", color = DangerFg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Text(subtitle, color = InkMid, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Text(
            value,
            color = if (filled) BrandGreen else DangerFg,
            fontSize = 13.sp,
            fontWeight = if (filled) FontWeight.Medium else FontWeight.SemiBold,
        )
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = InkGray, modifier = Modifier.size(20.dp))
    }
    if (divider) SettingsDivider()
}

@Composable
private fun TeachingSetup(state: MainUiState, model: MainViewModel) {
    when {
        state.firstFetchActive -> AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(22.dp), color = BrandGreen, strokeWidth = 2.dp)
                Text("正在登录并同步课程", color = InkDark, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(12.dp))
            Text(state.fetchLogs.lastOrNull() ?: "正在连接教务系统…", color = InkMid, fontSize = 13.sp, lineHeight = 20.sp)
        }
        state.loggedIn && !state.firstFetchFailed -> {
            AppCard {
                Icon(Icons.Outlined.CheckCircle, null, tint = BrandGreen, modifier = Modifier.size(36.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.schedule != null) "教务账户已连接" else "教务账户已保存",
                    color = InkDark,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    state.schedule?.student?.name?.takeIf { it.isNotBlank() } ?: maskAccount(state.settings.account),
                    color = InkMid,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Text(
                    if (state.schedule != null) "课表已同步，点击下一步继续设置。" else "稍后可在「我的 → 同步与数据」中获取课程。",
                    color = InkGray,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        else -> {
            if (state.firstFetchFailed) AppCard {
                Text("课表暂未获取成功", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                Text(
                    state.fetchLogs.lastOrNull() ?: "请检查网络和教务账户后重试",
                    color = InkMid,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row {
                    TextButton(onClick = model::retryFirstFetch) { Text("重试同步") }
                    TextButton(onClick = model::skipFirstFetch) { Text("稍后同步") }
                }
            }
            TeachingLoginForm(model, if (state.firstFetchFailed) "重新登录并同步" else "登录并同步课表")
            SettingsHint("账户信息加密保存在本机，课表直连学校教务系统。")
        }
    }
}
