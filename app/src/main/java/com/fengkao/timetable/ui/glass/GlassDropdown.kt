package com.fengkao.timetable.ui.glass

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.GlassElevatedColor
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.IsDark
import com.fengkao.timetable.ui.theme.glassRim
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.first
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 下拉选项请求数据（用唯一 token 区分同一个页面里的多个下拉触发器） */
internal data class GlassDropdownRequest(
    val token: Any,
    val anchorBounds: Rect,
    val options: List<Pair<Any?, String>>,
    val selectedValue: Any?,
    val initialScrollValue: Any?,
    val minWidthPx: Int,
    val onPick: (Any?) -> Unit,
)

/** 同一宿主内共享一个实时折射浮层状态，避免同时叠开多个菜单 */
@Stable
class GlassDropdownHostState {
    internal var hostBounds by mutableStateOf<Rect?>(null)
    internal var active by mutableStateOf<GlassDropdownRequest?>(null)
        private set

    internal fun show(request: GlassDropdownRequest) {
        active = request
    }

    fun dismiss() {
        active = null
    }
}

val LocalGlassDropdownHost = staticCompositionLocalOf<GlassDropdownHostState?> { null }

/**
 * Apple Liquid Glass 下拉菜单宿主：
 * 将下层页面内容捕获为 LayerBackdrop，展开下拉时在其上方绘制实时透镜折射模糊浮层。
 * fillMaxSize = true 用于全屏页面（SettingsPage），false 用于局部容器（如 ModalBottomSheet）。
 */
@Composable
fun LiquidGlassDropdownHost(
    modifier: Modifier = Modifier,
    fillMaxSize: Boolean = true,
    content: @Composable () -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val hostState = remember { GlassDropdownHostState() }
    val baseModifier = modifier.onGloballyPositioned { hostState.hostBounds = it.boundsInRoot() }
    val contentModifier = if (fillMaxSize) {
        Modifier.fillMaxSize().layerBackdrop(backdrop)
    } else {
        Modifier.layerBackdrop(backdrop)
    }
    CompositionLocalProvider(LocalGlassDropdownHost provides hostState) {
        Box(baseModifier) {
            Box(contentModifier) {
                content()
            }
            if (hostState.active != null) {
                val overlayModifier = if (fillMaxSize) Modifier.fillMaxSize() else Modifier.matchParentSize()
                GlassDropdownOverlay(
                    hostState = hostState,
                    backdrop = backdrop,
                    modifier = overlayModifier,
                )
            }
        }
    }
}

@Composable
private fun GlassDropdownOverlay(
    hostState: GlassDropdownHostState,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val request = hostState.active ?: return
    val hostBounds = hostState.hostBounds ?: return
    val density = LocalDensity.current
    val marginPx = with(density) { 12.dp.roundToPx() }
    val gapPx = with(density) { 6.dp.roundToPx() }
    val fallbackMaxHeightPx = with(density) { 320.dp.roundToPx() }

    val anchorLeft = request.anchorBounds.left - hostBounds.left
    val anchorTop = request.anchorBounds.top - hostBounds.top
    val anchorBottom = request.anchorBounds.bottom - hostBounds.top
    val hostHeight = hostBounds.height
    val spaceBelow = (hostHeight - anchorBottom - gapPx - marginPx).coerceAtLeast(0f)
    val spaceAbove = (anchorTop - gapPx - marginPx).coerceAtLeast(0f)
    val openUpward = spaceBelow < fallbackMaxHeightPx * 0.65f && spaceAbove > spaceBelow
    val availableHeightPx = (if (openUpward) spaceAbove else spaceBelow)
        .roundToInt()
        .coerceAtLeast(with(density) { 120.dp.roundToPx() })
    val maxMenuHeightDp = with(density) { min(fallbackMaxHeightPx, availableHeightPx).toDp() }
    val minMenuWidthDp = with(density) { max(request.minWidthPx, 92.dp.roundToPx()).toDp() }

    // 入场弹簧动效：沿触发器方向轻微放大并渐显
    var visible by remember(request.token) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(request.token) {
        visible = true
    }
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
        label = "glassDropdownScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = 620f),
        label = "glassDropdownAlpha",
    )

    BackHandler(enabled = true) { hostState.dismiss() }

    // 菜单外部点击全区收起，避免点透误触下层按钮
    Box(
        modifier.pointerInput(request.token) {
            detectTapGestures { hostState.dismiss() }
        },
    ) {
        Layout(
            content = {
                GlassDropdownMenuCard(
                    request = request,
                    backdrop = backdrop,
                    maxMenuHeightDp = maxMenuHeightDp,
                    minMenuWidthDp = minMenuWidthDp,
                    openUpward = openUpward,
                    scale = scale,
                    alpha = alpha,
                    onPick = { picked ->
                        hostState.dismiss()
                        request.onPick(picked)
                    },
                )
            },
        ) { measurables, constraints ->
            val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val placeable = measurables.first().measure(looseConstraints)
            val maxX = (constraints.maxWidth - placeable.width - marginPx).coerceAtLeast(marginPx)
            val x = anchorLeft.roundToInt().coerceIn(marginPx, maxX)
            val desiredY = if (openUpward) {
                (anchorTop - gapPx - placeable.height).roundToInt()
            } else {
                (anchorBottom + gapPx).roundToInt()
            }
            val maxY = (constraints.maxHeight - placeable.height - marginPx).coerceAtLeast(marginPx)
            val y = desiredY.coerceIn(marginPx, maxY)
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeRelative(x, y)
            }
        }
    }
}

@Composable
private fun GlassDropdownMenuCard(
    request: GlassDropdownRequest,
    backdrop: Backdrop,
    maxMenuHeightDp: androidx.compose.ui.unit.Dp,
    minMenuWidthDp: androidx.compose.ui.unit.Dp,
    openUpward: Boolean,
    scale: Float,
    alpha: Float,
    onPick: (Any?) -> Unit,
) {
    val scrollState = rememberScrollState()
    var targetOffsetPx by remember(request.options, request.initialScrollValue) { mutableIntStateOf(-1) }
    androidx.compose.runtime.LaunchedEffect(request.token, request.initialScrollValue) {
        val target = request.initialScrollValue ?: return@LaunchedEffect
        if (request.options.indexOfFirst { it.first == target } > 0) {
            val (offsetY, _) = snapshotFlow { targetOffsetPx to scrollState.maxValue }
                .first { (y, maxVal) -> y >= 0 && maxVal > 0 }
            scrollState.scrollTo(offsetY)
        }
    }

    // 使用比普通 Elevated 更通透的磨砂底色，既能让背后色彩/字块明显产生液态玻璃折射，也保住选项可读性
    val menuTint = if (IsDark) Color(0xB8222532) else Color.White.copy(alpha = 0.68f)
    val selectedPillBg = if (IsDark) BrandGreen.copy(alpha = 0.24f) else BrandGreen.copy(alpha = 0.13f)

    Box(
        Modifier
            .heightIn(max = maxMenuHeightDp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                transformOrigin = TransformOrigin(0.5f, if (openUpward) 1f else 0f)
            }
            // 吞掉菜单内部空白区域点击，防止穿透到外部关闭手势
            .pointerInput(Unit) { detectTapGestures { } }
            .liquidGlassSurface(
                backdrop = backdrop,
                elevation = GlassElevation.Chrome,
                lensDp = 16.dp,
                chromatic = true,
                corner = 18.dp,
                shadowAlpha = if (IsDark) 0.34f else 0.20f,
                highlightAlpha = 0.84f,
                onSurface = { drawRect(menuTint) },
            ),
    ) {
        Column(
            Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = minMenuWidthDp, max = 260.dp)
                .verticalScroll(scrollState)
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            request.options.forEach { (value, label) ->
                val selected = request.selectedValue != null && value == request.selectedValue
                val itemModifier = if (request.initialScrollValue != null && value == request.initialScrollValue) {
                    Modifier.onGloballyPositioned { coords ->
                        targetOffsetPx = coords.positionInParent().y.toInt()
                    }
                } else {
                    Modifier
                }
                Row(
                    itemModifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .then(if (selected) Modifier.background(selectedPillBg) else Modifier)
                        .clickable { onPick(value) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) BrandGreen else InkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = "已选中",
                            tint = BrandGreen,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 统一的 Apple Liquid Glass 下拉触发器与菜单：
 * - 若上层存在 LiquidGlassDropdownHost，则展开实时折射液态玻璃浮层；
 * - 若无宿主（如独立弹窗场景），优雅降级为高对比半透玻璃态 DropdownMenu。
 */
@Composable
fun <T> GlassDropdown(
    text: String,
    options: List<Pair<T, String>>,
    selectedValue: T? = null,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
    initialScrollValue: T? = null,
    onPick: (T) -> Unit,
) {
    val host = LocalGlassDropdownHost.current
    val token = remember { Any() }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    var anchorWidthPx by remember { mutableIntStateOf(0) }
    var fallbackOpen by remember { mutableStateOf(false) }

    val expanded = if (host != null) host.active?.token === token else fallbackOpen
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(stiffness = 520f),
        label = "glassDropdownArrow",
    )

    val triggerBg = if (IsDark) Color(0xE02A2D39) else Color(0xDCEFF2F8)
    val activeBorderColor = BrandGreen.copy(alpha = 0.55f)
    val triggerShape = RoundedCornerShape(13.dp)

    Box(modifier) {
        Row(
            Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .clip(triggerShape)
                .background(triggerBg)
                .then(
                    if (expanded) Modifier.border(1.dp, activeBorderColor, triggerShape)
                    else Modifier.border(0.75.dp, glassRim(), triggerShape),
                )
                .onGloballyPositioned { coords ->
                    anchorBounds = coords.boundsInRoot()
                    anchorWidthPx = coords.size.width
                }
                .clickable {
                    if (host != null) {
                        val bounds = anchorBounds
                        if (expanded) {
                            host.dismiss()
                        } else if (bounds != null) {
                            host.show(
                                GlassDropdownRequest(
                                    token = token,
                                    anchorBounds = bounds,
                                    options = options.map { it.first as Any? to it.second },
                                    selectedValue = selectedValue,
                                    initialScrollValue = initialScrollValue,
                                    minWidthPx = anchorWidthPx,
                                    onPick = { picked ->
                                        @Suppress("UNCHECKED_CAST")
                                        onPick(picked as T)
                                    },
                                ),
                            )
                        }
                    } else {
                        fallbackOpen = true
                    }
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = InkDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (fillWidth) Modifier.weight(1f) else Modifier.padding(end = 4.dp),
            )
            Icon(
                Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = if (expanded) BrandGreen else InkGray,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = arrowRotation },
            )
        }

        if (host == null && fallbackOpen) {
            val menuShape = RoundedCornerShape(18.dp)
            DropdownMenu(
                expanded = fallbackOpen,
                onDismissRequest = { fallbackOpen = false },
                shape = menuShape,
                containerColor = GlassElevatedColor,
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .border(0.75.dp, glassRim(), menuShape),
            ) {
                options.forEach { (value, label) ->
                    val selected = selectedValue != null && value == selectedValue
                    DropdownMenuItem(
                        text = {
                            Text(
                                label,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) BrandGreen else InkDark,
                            )
                        },
                        onClick = {
                            fallbackOpen = false
                            onPick(value)
                        },
                    )
                }
            }
        }
    }
}
