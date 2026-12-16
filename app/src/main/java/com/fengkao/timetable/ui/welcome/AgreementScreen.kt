package com.fengkao.timetable.ui.welcome

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.data.remote.LegalBundle
import com.fengkao.timetable.ui.profile.SettingsTheme
import com.fengkao.timetable.ui.profile.SponsorDialog
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.appBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val REQUIRED_READ_SECONDS = 5

/**
 * 全屏同意书页面：合并展示「隐私说明」与「免责与使用说明」。
 * 必须同时满足「阅读倒计时满 5 秒」与「滑动至内容最底部」后才能点击「我同意」。
 */
@Composable
fun AgreementScreen(
    bundle: LegalBundle,
    saving: Boolean,
    onAgree: () -> Unit,
    onDisagree: () -> Unit,
) {
    // 禁止通过系统返回键绕过同意书
    BackHandler(enabled = true) {}

    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val bottomTolerancePx = remember(density) { with(density) { 16.dp.roundToPx() } }

    // 远端文档若更新导致 versionHash 变化，重置阅读倒计时与滑底状态
    var remainingSeconds by remember(bundle.versionHash) { mutableIntStateOf(REQUIRED_READ_SECONDS) }
    var reachedBottom by remember(bundle.versionHash) { mutableStateOf(false) }
    var contentLaidOut by remember(bundle.versionHash) { mutableStateOf(false) }
    var privacyTopY by remember { mutableIntStateOf(0) }
    var disclaimerTopY by remember { mutableIntStateOf(0) }
    var showSponsorDialog by remember { mutableStateOf(false) }

    LaunchedEffect(bundle.versionHash) {
        remainingSeconds = REQUIRED_READ_SECONDS
        while (remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
        }
    }

    LaunchedEffect(bundle.versionHash, scrollState, bottomTolerancePx) {
        snapshotFlow { Triple(contentLaidOut, scrollState.value, scrollState.maxValue) }
            .collect { (laidOut, value, maxVal) ->
                // 过滤 Compose 首次测量完成前 maxValue == Int.MAX_VALUE 的瞬态，防止误判为已滑底
                if (!laidOut || maxVal == Int.MAX_VALUE) return@collect
                if (maxVal == 0 || value >= maxVal - bottomTolerancePx) {
                    reachedBottom = true
                }
            }
    }

    val rawProgress = remember(contentLaidOut, scrollState.value, scrollState.maxValue, reachedBottom) {
        when {
            reachedBottom -> 1f
            !contentLaidOut || scrollState.maxValue == Int.MAX_VALUE || scrollState.maxValue <= 0 -> 0f
            else -> (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
        }
    }
    val progress by animateFloatAsState(rawProgress, tween(160), label = "agreement-progress")
    val canAgree = remainingSeconds == 0 && reachedBottom && !saving

    SettingsTheme {
        Column(
            Modifier
                .fillMaxSize()
                .background(appBackground())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .navigationBarsPadding(),
        ) {
            // 顶部标题与锚点栏
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 18.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(BrandGreenSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Shield, null, tint = BrandGreen, modifier = Modifier.size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "隐私说明与免责声明",
                            color = InkDark,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "使用泥工前，请完整阅读以下两份说明并滑至最底部",
                            color = InkMid,
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                // 锚点快速定位胶囊
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnchorChip(
                        label = bundle.privacy.title.ifBlank { "隐私说明" },
                        icon = Icons.Outlined.Shield,
                    ) {
                        scope.launch { scrollState.animateScrollTo(privacyTopY) }
                    }
                    AnchorChip(
                        label = bundle.disclaimer.title.ifBlank { "免责与使用说明" },
                        icon = Icons.Outlined.Description,
                    ) {
                        scope.launch { scrollState.animateScrollTo(disclaimerTopY) }
                    }
                }

                // 阅读进度条
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Hairline),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(BrandGreen),
                    )
                }
            }

            // 中间连续滚动阅读区
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 16.dp)
                    .onGloballyPositioned { contentLaidOut = true },
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DocumentCard(
                    title = bundle.privacy.title.ifBlank { "隐私说明" },
                    body = bundle.privacy.text,
                    icon = Icons.Outlined.Shield,
                    tag = if (bundle.privacyFromRemote) "在线同步" else "内置版本",
                    modifier = Modifier.onGloballyPositioned { privacyTopY = it.positionInParent().y.toInt() },
                )

                DocumentCard(
                    title = bundle.disclaimer.title.ifBlank { "免责与使用说明" },
                    body = bundle.disclaimer.text,
                    icon = Icons.Outlined.Description,
                    tag = if (bundle.disclaimerFromRemote) "在线同步" else "内置版本",
                    modifier = Modifier.onGloballyPositioned { disclaimerTopY = it.positionInParent().y.toInt() },
                )

                SponsorInviteCard(onClick = { showSponsorDialog = true })

                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (reachedBottom) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            null,
                            tint = BrandGreen,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                    }
                    Text(
                        if (reachedBottom) "— 已阅读至说明末尾 —" else "— 请继续向下滑动阅读 —",
                        color = if (reachedBottom) BrandGreen else InkGray,
                        fontSize = 12.sp,
                    )
                }
            }

            // 底部状态提示 + 同意 / 退出操作区
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(CardWhite.copy(alpha = 0.75f))
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val statusHint = when {
                    !reachedBottom && remainingSeconds > 0 ->
                        "请先阅读说明并滑至最底部（还需阅读 ${remainingSeconds} 秒）"
                    reachedBottom && remainingSeconds > 0 ->
                        "已滑至底部，请继续阅读 ${remainingSeconds} 秒"
                    !reachedBottom && remainingSeconds == 0 ->
                        "倒计时已完成，请向下滑动至最底部"
                    else ->
                        "已阅读完整说明，点击「我同意」即可继续使用"
                }
                Text(
                    statusHint,
                    color = if (remainingSeconds == 0 && reachedBottom) BrandGreen else InkMid,
                    fontSize = 12.sp,
                    fontWeight = if (remainingSeconds == 0 && reachedBottom) FontWeight.Medium else FontWeight.Normal,
                )

                Button(
                    onClick = onAgree,
                    enabled = canAgree,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BrandGreen,
                        disabledContainerColor = BrandGreen.copy(alpha = 0.28f),
                        disabledContentColor = InkMid,
                    ),
                ) {
                    if (saving) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        val buttonText = when {
                            !reachedBottom && remainingSeconds > 0 -> "请滑到底部并阅读（${remainingSeconds}s）"
                            reachedBottom && remainingSeconds > 0 -> "我同意（${remainingSeconds}s）"
                            !reachedBottom -> "请滑动至最底部"
                            else -> "我同意"
                        }
                        Text(buttonText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                TextButton(
                    onClick = onDisagree,
                    enabled = !saving,
                ) {
                    Text("不同意并退出", color = InkMid, fontSize = 13.5.sp)
                }
            }
        }
    }

    if (showSponsorDialog) {
        SponsorDialog(
            milestoneCount = null,
            launchCount = 0,
            onDismiss = { showSponsorDialog = false },
        )
    }
}

@Composable
private fun AnchorChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(CardWhite)
            .border(0.5.dp, Hairline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(14.dp))
        Text(label, color = InkDark, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DocumentCard(
    title: String,
    body: String,
    icon: ImageVector,
    tag: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CardWhite)
            .border(0.5.dp, Hairline, RoundedCornerShape(18.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
            Text(
                title,
                color = InkDark,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                tag,
                color = BrandGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(BrandGreenSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(Hairline),
        )
        Text(
            body,
            color = InkMid,
            fontSize = 13.5.sp,
            lineHeight = 22.sp,
        )
    }
}

@Composable
private fun SponsorInviteCard(onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(CardWhite)
            .border(0.5.dp, Hairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.LocalCafe, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
            Text(
                "请作者喝杯奶茶",
                color = InkDark,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "完全自愿",
                color = BrandGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(BrandGreenSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Text(
            "泥工由河工大学生课余独立维护，全部功能永久免费、开源、无广告。如果它帮到了你，欢迎随手请作者喝杯奶茶~ 也可以随时在「我的」页找到入口。",
            color = InkMid,
            fontSize = 13.5.sp,
            lineHeight = 21.sp,
        )
        Text(
            "点此查看微信赞赏码 ›",
            color = BrandGreen,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
