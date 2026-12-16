package com.fengkao.timetable.ui.welcome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkMid

/** 主页实景聚光灯引导版本号；递增此值即可让已升级老用户再看一次引导 */
const val CURRENT_MAIN_GUIDE_VERSION = 1

/** 课程页上报左上角自定义区域在屏幕根坐标系下的位置 */
val LocalSpotlightHeaderBounds = staticCompositionLocalOf<(Rect) -> Unit> { {} }

/**
 * 主页 2 步轻量聚光灯引导：
 * 1. 高亮课程页左上角可自定义图标与问候区域；
 * 2. 高亮底部「我的」Tab，提示可绑定学习通与快递账号。
 */
@Composable
fun MainSpotlightOverlay(
    headerRect: Rect?,
    profileTabRect: Rect?,
    onFinish: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }

    BackHandler(enabled = true) {
        if (step > 0) step = 0
    }

    val rawTarget = if (step == 0) headerRect else profileTabRect
    if (rawTarget == null || rawTarget.width <= 0f || rawTarget.height <= 0f) return

    val density = LocalDensity.current
    val padPx = remember(step, density) {
        with(density) { (if (step == 0) 8.dp else 6.dp).toPx() }
    }
    val cornerPx = remember(step, density) {
        with(density) { (if (step == 0) 16.dp else 26.dp).toPx() }
    }

    val targetLeft = rawTarget.left - padPx
    val targetTop = rawTarget.top - padPx
    val targetRight = rawTarget.right + padPx
    val targetBottom = rawTarget.bottom + padPx

    val animSpec = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)
    val left by animateFloatAsState(targetLeft, animSpec, label = "spot-left")
    val top by animateFloatAsState(targetTop, animSpec, label = "spot-top")
    val right by animateFloatAsState(targetRight, animSpec, label = "spot-right")
    val bottom by animateFloatAsState(targetBottom, animSpec, label = "spot-bottom")
    val radius by animateFloatAsState(cornerPx, animSpec, label = "spot-radius")

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // 拦截遮罩下方的误触点击，仅引导卡片自身按钮可响应
            .pointerInput(Unit) { detectTapGestures {} },
    ) {
        val screenHeightDp = maxHeight
        val strokeWidthPx = with(density) { 2.dp.toPx() }

        // 使用 Offscreen 离屏合成层配合 BlendMode.Clear 挖出真实透明高亮窗口
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            drawRect(Color.Black.copy(alpha = 0.72f))
            val holeW = (right - left).coerceAtLeast(1f)
            val holeH = (bottom - top).coerceAtLeast(1f)
            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(holeW, holeH),
                cornerRadius = CornerRadius(radius, radius),
                blendMode = BlendMode.Clear,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(left, top),
                size = Size(holeW, holeH),
                cornerRadius = CornerRadius(radius, radius),
                style = Stroke(width = strokeWidthPx),
            )
        }

        val cardModifier = if (step == 0) {
            val topDp = with(density) { bottom.toDp() } + 14.dp
            Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp)
                .padding(top = topDp)
        } else {
            val holeTopDp = with(density) { top.toDp() }
            val bottomDp = (screenHeightDp - holeTopDp + 14.dp).coerceAtLeast(24.dp)
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .padding(bottom = bottomDp)
        }

        Column(
            cardModifier
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(CardWhite)
                .border(0.5.dp, Hairline, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (step == 0) Icons.Outlined.AutoAwesome else Icons.Outlined.PersonOutline,
                    contentDescription = null,
                    tint = BrandGreen,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    if (step == 0) "自定义课表左上角" else "绑定学习通与快递账号",
                    color = InkDark,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${step + 1} / 2",
                    color = BrandGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(BrandGreenSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }

            Text(
                if (step == 0) {
                    "点击上方高亮区域，可以自由更换自己的头像图片与顶部问候文案，随时恢复默认。"
                } else {
                    "点击底部「我的」，可在「账号与服务」里绑定学习通（查看作业、考试提醒）以及快递账号（自动汇总多平台取件码）。"
                },
                color = InkMid,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step == 0) {
                    TextButton(onClick = onFinish) {
                        Text("跳过", color = InkMid, fontSize = 13.5.sp)
                    }
                } else {
                    TextButton(onClick = { step = 0 }) {
                        Text("上一步", color = InkMid, fontSize = 13.5.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (step == 0) step = 1 else onFinish()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    modifier = Modifier.height(40.dp),
                ) {
                    Text(
                        if (step == 0) "下一步" else "我知道了",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
