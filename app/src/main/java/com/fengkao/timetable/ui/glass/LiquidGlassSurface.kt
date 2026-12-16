package com.fengkao.timetable.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.GlassControlColor
import com.fengkao.timetable.ui.theme.GlassEdge
import com.fengkao.timetable.ui.theme.GlassElevatedColor
import com.fengkao.timetable.ui.theme.IsDark
import com.fengkao.timetable.ui.theme.glassRim
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule

/**
 * 统一的 Apple Liquid Glass 材质层级。
 * 全部浮动导航与控制层（底栏 / 分段控件 / 圆形按钮 / 胶囊）复用同一套参数。
 */
enum class GlassElevation(
    val blurDp: Float,
    val lensDp: Float,
    val highlightAlpha: Float,
    val shadowAlpha: Float,
    val pressScaleDp: Float,
) {
    /** 底栏等贴画布浮层：最薄，折射最强 */
    Chrome(blurDp = 10f, lensDp = 24f, highlightAlpha = 0.85f, shadowAlpha = 0.12f, pressScaleDp = 8f),

    /** 控件：分段控制器、悬浮按钮、chip */
    Control(blurDp = 12f, lensDp = 10f, highlightAlpha = 0.72f, shadowAlpha = 0.08f, pressScaleDp = 6f),

    /** 厚玻璃浮层 */
    Elevated(blurDp = 16f, lensDp = 12f, highlightAlpha = 0.80f, shadowAlpha = 0.16f, pressScaleDp = 6f),
}

/**
 * 统一 Apple Liquid Glass 材质：
 * 半透明 + backdrop blur + vibrancy 饱和透射 + SDF 折射 + 三段镜面高光描边 + 可选按压缩放。
 */
@Composable
fun Modifier.liquidGlassSurface(
    backdrop: Backdrop,
    elevation: GlassElevation = GlassElevation.Control,
    lensDp: Dp = elevation.lensDp.dp,
    chromatic: Boolean = false,
    corner: Dp? = null,
    pressProgress: (() -> Float)? = null,
    shadowAlpha: Float = elevation.shadowAlpha,
    highlightAlpha: Float = elevation.highlightAlpha,
    edgeColor: Color = GlassEdge,
    onSurface: (DrawScope.() -> Unit)? = null,
): Modifier {
    val blurPx = with(LocalDensity.current) { elevation.blurDp.dp.toPx() }
    val lensPx = with(LocalDensity.current) { lensDp.toPx() }
    val pressPx = with(LocalDensity.current) { elevation.pressScaleDp.dp.toPx() }
    val shape = corner?.let { RoundedCornerShape(it) }
    val rimShape = shape ?: RoundedCornerShape(50)
    // 深色底上压低内置亮白受光面，避免大控件泛起生硬霓虹边；浅色悬浮底栏适度提高投影增强与白底边界区分
    val effectiveHighlight = if (IsDark) (highlightAlpha * 0.52f).coerceAtMost(0.48f) else highlightAlpha
    val effectiveShadow = if (!IsDark && elevation == GlassElevation.Chrome) 0.20f else shadowAlpha
    val rimBrush = if (edgeColor == GlassEdge) glassRim() else SolidColor(edgeColor)
    val outerHairline = if (!IsDark && elevation == GlassElevation.Chrome) {
        Modifier.border(0.65.dp, Color(0x28101828), rimShape)
    } else {
        Modifier
    }
    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape ?: Capsule() },
            effects = {
                vibrancy()
                blur(blurPx)
                lens(lensPx, lensPx, chromaticAberration = chromatic)
            },
            highlight = { Highlight.Default.copy(alpha = effectiveHighlight) },
            shadow = { Shadow(alpha = effectiveShadow) },
            layerBlock = {
                pressProgress?.let { pp ->
                    val progress = pp()
                    val scale = lerp(1f, 1f + pressPx / size.width, progress)
                    scaleX = scale
                    scaleY = scale
                }
            },
            onDrawSurface = {
                when (elevation) {
                    GlassElevation.Control -> drawRect(GlassControlColor)
                    GlassElevation.Elevated -> drawRect(GlassElevatedColor)
                    GlassElevation.Chrome -> {}
                }
                onSurface?.invoke(this)
            },
        )
        .then(outerHairline)
        .border(0.9.dp, rimBrush, rimShape)
}

/**
 * 轻量级内容容器卡片修饰符（用于滚动列表与分组表单）：
 * 保持满帧流畅滚动的同时，统一叠加 Apple 镜面高光细边与圆角语义底色。
 */
fun Modifier.appleGlassCard(
    corner: Dp = 18.dp,
    bgColor: Color = CardWhite,
): Modifier {
    val shape = RoundedCornerShape(corner)
    return this
        .clip(shape)
        .background(bgColor)
        .border(0.75.dp, glassRim(), shape)
}
