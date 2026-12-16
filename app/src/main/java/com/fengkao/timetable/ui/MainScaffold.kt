package com.fengkao.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import com.fengkao.timetable.ui.campus.CampusScreen
import com.fengkao.timetable.ui.life.LifeHubScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fengkao.timetable.ui.glass.DampedDragAnimation
import com.fengkao.timetable.ui.glass.GlassElevation
import com.fengkao.timetable.ui.glass.liquidGlassSurface
import com.fengkao.timetable.ui.glass.InteractiveHighlight
import com.fengkao.timetable.ui.profile.ProfileScreen
import com.fengkao.timetable.ui.navigation.LocalBottomBarHide
import com.fengkao.timetable.ui.navigation.LocalPredictiveBack
import com.fengkao.timetable.ui.navigation.LocalPageActive
import com.fengkao.timetable.ui.schedule.ScheduleScreen
import com.fengkao.timetable.ui.theme.BarCenterVeil
import com.fengkao.timetable.ui.theme.BarScrim
import com.fengkao.timetable.ui.theme.BarTopGlint
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.IsDark
import com.fengkao.timetable.ui.theme.SageBg
import com.fengkao.timetable.ui.theme.appBackground
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

private val TabInk: Color
    // 10sp 小字压在玻璃上：深色用高亮度浅灰白，浅色用中性冷灰以拉开与品牌强调色的明度/色相差距
    get() = if (IsDark) Color(0xD8E8ECF5) else Color(0xFF6B7280)

/** 课表滚动联动：滚动时底栏遮罩加深（ScheduleScreen 写入，底栏读取） */
object GlassBarState {
    var scrimBoost by mutableStateOf(0f)
}
private val BarHeight = 64.dp
private val PillHeight = 56.dp
private const val TabsCount = 5

private val TabDefs = listOf(
    Triple(0, Icons.Outlined.CalendarMonth, "课程"),
    Triple(1, Icons.Outlined.School, "学习"),
    Triple(2, Icons.Outlined.LocalCafe, "生活"),
    Triple(3, Icons.Outlined.LocalShipping, "快递"),
    Triple(4, Icons.Outlined.Person, "我的"),
)

/** 选项内容的按压缩放系数（拖动药丸时图标随之放大） */
val LocalTabPressScale = staticCompositionLocalOf<() -> Float> { { 1f } }

/** 画布排课模式开关：开启时底栏让位，把底部空间还给排课表单 */
val LocalArrangeMode = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** 主框架：内容 + 悬浮液态玻璃底栏（backdrop 实时折射课程内容） */
@Composable
fun MainScaffold(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val xuexitongModel: com.fengkao.timetable.ui.xuexitong.XuexitongViewModel = viewModel()
    com.fengkao.timetable.ui.xuexitong.XuexitongNotificationPermissionEffect(xuexitongModel)
    val tabStateHolder = rememberSaveableStateHolder()
    val backdrop = rememberLayerBackdrop()
    // 统一维护要求隐藏底栏的来源（二级子页面、排课模式等），避免跨 Tab 切换互相覆盖
    var hiddenBarSources by remember { mutableStateOf(emptySet<String>()) }
    val setBottomBarHidden: (String, Boolean) -> Unit = remember {
        { key, hidden ->
            hiddenBarSources = if (hidden) hiddenBarSources + key else hiddenBarSources - key
        }
    }
    val arrangeActive = "arrange" in hiddenBarSources
    val barVisible = hiddenBarSources.isEmpty()
    // 跨 Tab 跳转目标（如直达「我的 → 快递账号 / 学习通账号」）
    var pendingProfilePage by remember { mutableStateOf<String?>(null) }
    var headerSpotlightRect by remember { mutableStateOf<Rect?>(null) }
    var profileTabSpotlightRect by remember { mutableStateOf<Rect?>(null) }

    // 非「课程」Tab 的一级页面按系统返回键时，先回到「课程」主页（子页面栈与弹窗会优先消耗返回键）
    BackHandler(enabled = state.selectedTab != 0 && !arrangeActive) {
        viewModel.setTab(0)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(appBackground())
    ) {
        // 内容注册为玻璃折射源：底栏实时折射滚动的课程卡片
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
        ) {
            AnimatedContent(
                targetState = state.selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
                label = "tab",
            ) { tab ->
                tabStateHolder.SaveableStateProvider(tab) {
                    CompositionLocalProvider(
                        LocalPredictiveBack provides state.settings.predictiveBack,
                        LocalPageActive provides (tab == state.selectedTab),
                        LocalBottomBarHide provides setBottomBarHidden,
                        LocalArrangeMode provides { on: Boolean -> setBottomBarHidden("arrange", on) },
                        com.fengkao.timetable.ui.welcome.LocalSpotlightHeaderBounds provides { headerSpotlightRect = it },
                    ) {
                    when (tab) {
                        1 -> com.fengkao.timetable.ui.academic.AcademicHubScreen(
                            main = viewModel,
                            xuexitongModel = xuexitongModel,
                            onOpenAccount = {
                                pendingProfilePage = "XUEXITONG"
                                viewModel.setTab(4)
                            },
                        )
                        2 -> LifeHubScreen(main = viewModel)
                        3 -> CampusScreen(
                            pendingSegment = state.campusSegmentTarget,
                            onConsumePendingSegment = viewModel::consumeCampusSegmentTarget,
                            onOpenPickupAccounts = {
                                pendingProfilePage = "PICKUP"
                                viewModel.setTab(4)
                            },
                        )
                        4 -> ProfileScreen(
                            viewModel = viewModel,
                            xuexitongModel = xuexitongModel,
                            pendingPage = pendingProfilePage,
                            onConsumePendingPage = { pendingProfilePage = null },
                        )
                        else -> ScheduleScreen(viewModel)
                    }
                    }
                }
            }
        }

        // 二级子页或排课模式收起底栏：克制丝滑的液态玻璃水滴下滑与弹簧回弹动效
        val density = LocalDensity.current
        val hideProgress = remember { Animatable(if (barVisible) 0f else 1f) }
        var barSlotHeightPx by remember { mutableIntStateOf(0) }
        LaunchedEffect(barVisible) {
            if (barVisible) {
                hideProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
                )
            } else {
                hideProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 250,
                        easing = CubicBezierEasing(0.32f, 0f, 0.2f, 1f),
                    ),
                )
            }
        }
        if (barVisible || hideProgress.value < 0.995f) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { if (it.height > 0) barSlotHeightPx = it.height }
                    .graphicsLayer {
                        val p = hideProgress.value
                        val clamped = p.coerceIn(0f, 1f)
                        val fallbackPx = with(density) { 120.dp.toPx() }
                        val offscreenPx = (if (barSlotHeightPx > 0) barSlotHeightPx.toFloat() else fallbackPx) +
                            with(density) { 24.dp.toPx() }
                        // 以底部中心为支点，下滑时轻微向内收束成水滴感，弹回时柔和舒展
                        transformOrigin = TransformOrigin(0.5f, 0.85f)
                        translationY = p * offscreenPx
                        scaleX = (1f - 0.12f * p).coerceIn(0.84f, 1.03f)
                        scaleY = (1f - 0.08f * p).coerceIn(0.88f, 1.03f)
                        alpha = (1f - clamped * 1.15f).coerceIn(0f, 1f)
                    },
            ) {
                GlassBottomBar(
                    selected = state.selectedTab,
                    onTabSelected = { if (barVisible) viewModel.setTab(it) },
                    backdrop = backdrop,
                    onProfileTabBounds = { profileTabSpotlightRect = it },
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp),
                )
            }
        }

        // 新用户 3 步初始设置后 / 老用户更新后首次进入课程主页时弹出 2 步聚光灯引导
        val showSpotlight = state.announcement == null &&
            state.updateAvailable == null &&
            barVisible &&
            state.selectedTab == 0 &&
            state.settings.mainGuideVersion < com.fengkao.timetable.ui.welcome.CURRENT_MAIN_GUIDE_VERSION
        if (showSpotlight) {
            com.fengkao.timetable.ui.welcome.MainSpotlightOverlay(
                headerRect = headerSpotlightRect,
                profileTabRect = profileTabSpotlightRect,
                onFinish = viewModel::completeMainGuide,
            )
        }

        // 老用户升级后单次弹出小部件更新指引（不重播旧两步聚光灯）
        var showWidgetCenterFromGuide by remember { mutableStateOf(false) }
        val showWidgetGuide = !showSpotlight &&
            state.announcement == null &&
            state.updateAvailable == null &&
            barVisible &&
            state.selectedTab == 0 &&
            state.settings.mainGuideVersion >= com.fengkao.timetable.ui.welcome.CURRENT_MAIN_GUIDE_VERSION &&
            state.settings.widgetGuideVersion < com.fengkao.timetable.ui.widget.CURRENT_WIDGET_GUIDE_VERSION
        if (showWidgetGuide) {
            com.fengkao.timetable.ui.widget.WidgetGuideDialog(
                onOpenWidgetCenter = {
                    viewModel.completeWidgetGuide()
                    showWidgetCenterFromGuide = true
                },
                onDismiss = viewModel::completeWidgetGuide,
            )
        }
        if (showWidgetCenterFromGuide) {
            com.fengkao.timetable.ui.widget.WidgetCenterSheet(
                onDismiss = { showWidgetCenterFromGuide = false },
            )
        }

        // 老用户升级后单次弹出新功能速览引导（含一键直达对应功能，不含打赏板块）
        val showWhatsNewGuide = !showSpotlight &&
            !showWidgetGuide &&
            !showWidgetCenterFromGuide &&
            state.announcement == null &&
            state.updateAvailable == null &&
            barVisible &&
            state.selectedTab == 0 &&
            state.settings.mainGuideVersion >= com.fengkao.timetable.ui.welcome.CURRENT_MAIN_GUIDE_VERSION &&
            state.settings.widgetGuideVersion >= com.fengkao.timetable.ui.widget.CURRENT_WIDGET_GUIDE_VERSION &&
            state.settings.whatsNewGuideVersion < com.fengkao.timetable.ui.welcome.CURRENT_WHATS_NEW_VERSION
        if (showWhatsNewGuide) {
            com.fengkao.timetable.ui.welcome.WhatsNewGuideDialog(
                onNavigateLife = { page ->
                    viewModel.completeWhatsNewGuide()
                    viewModel.openLifePage(page)
                },
                onNavigateAcademic = { target ->
                    viewModel.completeWhatsNewGuide()
                    viewModel.openAcademic(target)
                },
                onDismiss = viewModel::completeWhatsNewGuide,
            )
        }
    }

    // 启动时读网盘上的 update.lua / notice.lua：有强更先弹更新，否则弹公告
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { viewModel.autoCheckUpdate() }
    val hasBlockingOverlay = state.announcement != null ||
        state.updateAvailable != null ||
        (!state.settings.welcomeInitialized || state.settings.mainGuideVersion < com.fengkao.timetable.ui.welcome.CURRENT_MAIN_GUIDE_VERSION) ||
        state.settings.widgetGuideVersion < com.fengkao.timetable.ui.widget.CURRENT_WIDGET_GUIDE_VERSION ||
        state.settings.whatsNewGuideVersion < com.fengkao.timetable.ui.welcome.CURRENT_WHATS_NEW_VERSION
    if (state.sponsorDialogVisible && (state.sponsorMilestoneCount == null || !hasBlockingOverlay)) {
        com.fengkao.timetable.ui.profile.SponsorDialog(
            milestoneCount = state.sponsorMilestoneCount,
            launchCount = state.launchCount,
            onDismiss = viewModel::dismissSponsorDialog,
        )
    }
    state.announcement?.let { notice ->
        com.fengkao.timetable.ui.update.AnnouncementDialog(
            notice = notice,
            onClose = { viewModel.dismissAnnouncement() },
        )
    }
    // 强更弹窗放在后面组合，确保盖在公告之上
    state.updateAvailable?.let { info ->
        com.fengkao.timetable.ui.update.ForceUpdateDialog(
            info = info,
            downloading = state.updateDownloading,
            progress = state.updateProgress,
            statusText = state.updateStatusText,
            error = state.updateDownloadError,
            manualHint = state.updateManualHint,
            onUpdate = { viewModel.installUpdate(context) },
            onCopyLink = { viewModel.copyUpdateLink(context) },
            onConfirmCopied = { viewModel.hideUpdateHint() },
            onDismiss = viewModel::dismissUpdate,
            onSkip = viewModel::skipUpdateVersion,
            onExit = {
                (context as? android.app.Activity)?.finishAffinity()
                android.os.Process.killProcess(android.os.Process.myPid())
            },
        )
    }
}

/**
 * 液态玻璃底栏（AndroidLiquidGlass 官方 LiquidBottomTabs 交互）：
 * - 药丸可随手指在选项间无极拖动，松手回弹到最近档位，边缘经过时 lens 色散折射
 * - 手指按下时整体微微放大，药丸带阻尼压缩 + 速度挤压形变
 * - 高光跟随手指位置（AGSL 镜面反射）
 */
@Composable
private fun GlassBottomBar(
    selected: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onProfileTabBounds: (Rect) -> Unit = {},
) {
    val barHeight = BarHeight
    val pillHeight = PillHeight
    val tabsBackdrop = rememberLayerBackdrop()
    val barBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / TabsCount
        }

        // 边缘挤压位移：药丸拖到边缘时整体内容被轻微“推挤”
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }
        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        val dampedDragAnimation = remember(animationScope) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selected.toFloat(),
                valueRange = 0f..(TabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 61.5f / 56f, // 按压放大约 1.1 倍（用户要求再降 50%）
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, TabsCount - 1)
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                    onTabSelected(targetIndex)
                },
                onDrag = { _, dragAmount ->
                    updateValue(
                        (targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f)
                            .fastCoerceIn(0f, (TabsCount - 1).toFloat())
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                },
            )
        }
        // 外部（点击 tab）驱动的选择同步：首次直接落位，之后带弹性动画
        var firstSync by remember { mutableStateOf(true) }
        LaunchedEffect(selected) {
            if (firstSync) {
                firstSync = false
                dampedDragAnimation.updateValue(selected.toFloat())
            } else {
                dampedDragAnimation.animateToValue(selected.toFloat())
            }
        }
        // 镜面高光：高光中心始终跟随药丸当前位置
        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(animationScope = animationScope, position = { size, offset ->
                Offset(
                    if (isLtr) (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset
                    else size.width - (dampedDragAnimation.value + 0.5f) * tabWidth + panelOffset,
                    size.height / 2f,
                )
            })
        }
        // 拖动经过时按压缩放系数提供给 tab 内容
        val tabPressScale = { lerp(1f, 1.1f, dampedDragAnimation.pressProgress) }
        // 手指按在底栏任意位置时整体微微放大
        val barPress = remember { Animatable(0f) }

        CompositionLocalProvider(LocalTabPressScale provides tabPressScale) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .graphicsLayer {
                    val s = 1f + 0.015f * barPress.value
                    scaleX = s
                    scaleY = s
                }
                .pointerInput(animationScope) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        animationScope.launch { barPress.animateTo(1f, spring(1f, 500f, 0.001f)) }
                        waitForUpOrCancellation(PointerEventPass.Initial)
                        animationScope.launch { barPress.animateTo(0f, spring(0.8f, 320f, 0.001f)) }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
                // 1) 隐藏的品牌色内容层：被药丸折射后，选中项呈现品牌色
                Row(
                    Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer {
                            translationX = panelOffset
                            colorFilter = ColorFilter.tint(BrandGreen)
                        }
                        .padding(horizontal = 4.dp)
                        .fillMaxWidth()
                        .height(pillHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TabDefs.forEach { (i, icon, label) ->
                        TabContent(i, icon, label, Modifier.weight(1f), selectedStyle = true)
                    }
                }

                // 2) 玻璃底板：统一 LiquidGlassSurface（Chrome 层）；onSurface 三层动态遮罩
                Row(
                    Modifier
                        .graphicsLayer { translationX = panelOffset }
                        .layerBackdrop(barBackdrop)
                        .liquidGlassSurface(
                            backdrop = backdrop,
                            elevation = GlassElevation.Chrome,
                            lensDp = 26.dp,
                            chromatic = true,
                            pressProgress = { dampedDragAnimation.pressProgress },
                            onSurface = {
                                // ① 滚动联动基础遮罩
                                drawRect(
                                    BarScrim.copy(
                                        alpha = BarScrim.alpha + 0.18f * GlassBarState.scrimBoost
                                    )
                                )
                                // ② 分区渲染：中心 80% 内容区垫层，边缘 10% 通透
                                drawRect(
                                    Brush.horizontalGradient(
                                        listOf(
                                            BarCenterVeil.copy(alpha = 0f),
                                            BarCenterVeil,
                                            BarCenterVeil,
                                            BarCenterVeil.copy(alpha = 0f),
                                        ),
                                        startX = 0f,
                                        endX = size.width,
                                    )
                                )
                                // ③ 顶缘 1~2dp 高光条
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(BarTopGlint, Color.Transparent),
                                        startY = 0f,
                                        endY = 2f.dp.toPx(),
                                    )
                                )
                            },
                        )
                        .then(interactiveHighlight.modifier)
                        .height(barHeight)
                        .fillMaxWidth(),
                ) {}

                // 3) 可见 tab 文字（可点击），绘制在玻璃板之上
                Row(
                    Modifier
                        .graphicsLayer { translationX = panelOffset }
                        .height(barHeight)
                        .fillMaxWidth()
                        .padding(4f.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TabDefs.forEach { (i, icon, label) ->
                        val tabModifier = if (i == 4) {
                            Modifier.weight(1f).onGloballyPositioned { onProfileTabBounds(it.boundsInRoot()) }
                        } else {
                            Modifier.weight(1f)
                        }
                        SelectableTab(i, icon, label, onTabSelected, tabModifier)
                    }
                }

                // 3) 可拖动放大镜药丸：lens 色散折射 + 按压压缩 + 速度形变
                Box(
                    Modifier
                        .padding(horizontal = 4f.dp)
                        .graphicsLayer {
                            translationX =
                                if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                                else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                        }
                        .then(interactiveHighlight.gestureModifier)
                        .then(dampedDragAnimation.modifier)
                        .drawBackdrop(
                            // 场景 + 底栏自身 + 品牌色内容层：透过药丸能看到底栏边缘被折射"缩小"
                            backdrop = rememberCombinedBackdrop(backdrop, barBackdrop, tabsBackdrop),
                            shape = { Capsule() },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                lens(
                                    lerp(if (IsDark) 2.5f else 4f, 10f, progress).dp.toPx(),
                                    lerp(if (IsDark) 4f else 6f, 14f, progress).dp.toPx(),
                                    chromaticAberration = true,
                                )
                            },
                            highlight = {
                                val progress = dampedDragAnimation.pressProgress
                                Highlight.Default.copy(alpha = lerp(if (IsDark) 0.26f else 0.78f, 1f, progress))
                            },
                            shadow = {
                                val progress = dampedDragAnimation.pressProgress
                                Shadow(alpha = lerp(if (IsDark) 0.20f else 0.16f, 0.30f, progress))
                            },
                            innerShadow = {
                                val progress = dampedDragAnimation.pressProgress
                                InnerShadow(
                                    radius = lerp(3f, 8f, progress).dp,
                                    alpha = lerp(if (IsDark) 0.18f else 0.12f, 0.35f, progress),
                                )
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                val velocity = dampedDragAnimation.velocity / 10f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                if (IsDark) {
                                    drawRect(Color.White.copy(alpha = 0.14f * (1f - progress)))
                                } else {
                                    drawRect(Color(0x1F174B8E), alpha = 1f - progress)
                                    drawRect(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.34f),
                                                Color.Transparent,
                                            )
                                        ),
                                        alpha = 1f - progress,
                                    )
                                }
                                drawRect(Color.Black.copy(alpha = 0.03f * progress))
                            },
                        )
                        .border(
                            width = 0.85.dp,
                            color = if (IsDark) Color.White.copy(alpha = 0.22f) else Color(0x2E174B8E),
                            shape = RoundedCornerShape(50),
                        )
                        .height(pillHeight)
                        .fillMaxWidth(1f / TabsCount)
                )
            }
        }
    }
}

/** 底栏 tab 内容（隐藏层与可见层共用，保证折射对位） */
@Composable
private fun TabContent(
    index: Int,
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    selectedStyle: Boolean = false,
) {
    val pressScale = LocalTabPressScale.current
    Row(
        modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.graphicsLayer {
                val s = pressScale()
                scaleX = s
                scaleY = s
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = TabInk,
                modifier = Modifier.size(20.dp),
            )
            Text(
                label,
                fontSize = 10.sp,
                color = TabInk,
                fontWeight = if (selectedStyle) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun SelectableTab(
    index: Int,
    icon: ImageVector,
    label: String,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    TabContent(
        index,
        icon,
        label,
        modifier.clickable(interactionSource = interaction, indication = null) { onSelected(index) },
    )
}
