package com.fengkao.timetable.ui.campus

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fengkao.timetable.ui.glass.GlassElevation
import com.fengkao.timetable.ui.glass.liquidGlassSurface
import com.fengkao.timetable.ui.pickup.ExpressScreen
import com.fengkao.timetable.ui.pickup.ExpressViewModel
import com.fengkao.timetable.ui.pickup.IdCodeScreen
import com.fengkao.timetable.ui.pickup.IdCodeViewModel
import com.fengkao.timetable.ui.pickup.PickupVmFactories
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.GlassSelectedColor
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.appBackground
import com.fengkao.timetable.ui.theme.glassRim
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

/**
 * 「快递」Tab：直接承载多平台「快递」与「身份码」页内切换，
 * 顶部功能按钮与分段条使用 Apple Liquid Glass 透镜折射材质。
 */
@Composable
fun CampusScreen(
    pendingSegment: Int? = null,
    onConsumePendingSegment: () -> Unit = {},
    onOpenPickupAccounts: () -> Unit = {},
) {
    var segment by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(pendingSegment) {
        if (pendingSegment != null) {
            segment = pendingSegment.coerceIn(0, 1)
            onConsumePendingSegment()
        }
    }
    val expressVm: ExpressViewModel = viewModel(factory = PickupVmFactories.express())
    val idCodeVm: IdCodeViewModel = viewModel(factory = PickupVmFactories.main())
    val expressUi by expressVm.ui.collectAsState()
    val idCodeUi by idCodeVm.state.collectAsState()
    val refreshing = if (segment == 0) expressUi.loading else idCodeUi.loading
    val campusBackdrop = rememberLayerBackdrop()

    Box(Modifier.fillMaxSize()) {
        // 独立背景折射源，保证顶部液态玻璃按钮与分段条不会出现自引用循环
        Box(
            Modifier
                .fillMaxSize()
                .background(appBackground())
                .layerBackdrop(campusBackdrop),
        )

        // 统一兜底文字前景色，防止嵌入子页面未显式写 color 的 Text 在深色底上回退成纯黑
        CompositionLocalProvider(LocalContentColor provides InkDark) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // 顶栏：大标题 + 液态玻璃刷新与账号管理按钮
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "快递",
                    color = InkDark,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(40.dp)
                        .liquidGlassSurface(backdrop = campusBackdrop, elevation = GlassElevation.Control)
                        .clickable(enabled = !refreshing) {
                            if (segment == 0) expressVm.refresh(force = true)
                            else idCodeVm.refreshAll(force = true)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            color = BrandGreen,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(Icons.Outlined.Refresh, "刷新", tint = InkDark, modifier = Modifier.size(20.dp))
                    }
                }
                Box(
                    Modifier
                        .size(40.dp)
                        .liquidGlassSurface(backdrop = campusBackdrop, elevation = GlassElevation.Control)
                        .clickable(onClick = onOpenPickupAccounts),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.ManageAccounts, "快递账号管理", tint = InkDark, modifier = Modifier.size(20.dp))
                }
            }

            // 页内液态玻璃分段切换：快递 / 身份码
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .liquidGlassSurface(
                        backdrop = campusBackdrop,
                        elevation = GlassElevation.Control,
                        corner = 16.dp,
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("快递" to 0, "身份码" to 1).forEach { (label, idx) ->
                    val selected = segment == idx
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (selected) {
                                    Modifier
                                        .background(GlassSelectedColor)
                                        .border(0.75.dp, glassRim(), RoundedCornerShape(12.dp))
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { segment = idx }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            label,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) BrandGreen else InkMid,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            AnimatedContent(
                targetState = segment,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                label = "campus_segment",
                modifier = Modifier.weight(1f),
            ) { idx ->
                if (idx == 0) {
                    ExpressScreen(
                        viewModel = expressVm,
                        embedded = true,
                        onOpenAccounts = onOpenPickupAccounts,
                    )
                } else {
                    IdCodeScreen(
                        vm = idCodeVm,
                        embedded = true,
                        onOpenAccounts = onOpenPickupAccounts,
                    )
                }
            }
        }
        }
    }
}
