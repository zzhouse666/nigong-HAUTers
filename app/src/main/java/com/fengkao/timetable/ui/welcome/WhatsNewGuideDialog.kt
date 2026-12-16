package com.fengkao.timetable.ui.welcome

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ElectricBolt
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark

/** 升级后单次新功能速览引导版本号；后续大版本递增此值即可对老用户再次弹出 */
const val CURRENT_WHATS_NEW_VERSION = 1

private data class WhatsNewFeatureItem(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * 升级 V1.0.20 后的单次「新功能速览」引导弹窗：
 * 展示校园地图导航、倒数日与澎湃 4 风格小部件、宿舍电费、手动添加考试与课前提醒，
 * 支持一键直达对应功能页。
 */
@Composable
fun WhatsNewGuideDialog(
    onNavigateLife: (String) -> Unit,
    onNavigateAcademic: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val features = listOf(
        WhatsNewFeatureItem(
            title = "莲花街校园地图导航",
            description = "校内教学楼、食堂、快递站、宿舍与校门一键搜索，支持方向指示与校内步行导航。",
            icon = Icons.Outlined.Map,
            tint = Color(0xFF0EA5E9),
            actionLabel = "去看看",
            onAction = { onNavigateLife("CAMPUS_MAP") },
        ),
        WhatsNewFeatureItem(
            title = "倒数日 & 澎湃 4 风格小部件",
            description = "支持公历/农历、正数/倒数与手动置顶大卡，新增 2×2 / 4×2 倒数日小部件，桌面小部件全面升级磨砂玻璃质感。",
            icon = Icons.Outlined.EventAvailable,
            tint = Color(0xFF3B82F6),
            actionLabel = "去看看",
            onAction = { onNavigateLife("COUNTDOWN") },
        ),
        WhatsNewFeatureItem(
            title = "宿舍电费查询",
            description = "直查宿舍剩余电费与近 7 天用电趋势，支持自定义低余额提醒阈值。",
            icon = Icons.Outlined.ElectricBolt,
            tint = Color(0xFFF59E0B),
            actionLabel = "去看看",
            onAction = { onNavigateLife("DORM_UTILITY") },
        ),
        WhatsNewFeatureItem(
            title = "手动添加考试日程",
            description = "支持手动录入四六级、期末等教务系统未自动同步的考试，还可一键加入倒数日。",
            icon = Icons.Outlined.Quiz,
            tint = Color(0xFF8B5CF6),
            actionLabel = "去看看",
            onAction = { onNavigateAcademic("EXAMS") },
        ),
        WhatsNewFeatureItem(
            title = "课前提醒与常驻上课倒计时",
            description = "可在「我的 → 课表设置」开启课前提醒与通知栏常驻倒计时；课表天气已固定为郑州中原区，并强化顺丰保活与学习通待批阅识别。",
            icon = Icons.Outlined.NotificationsActive,
            tint = BrandGreen,
        ),
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .appleGlassCard(corner = 24.dp, bgColor = CardWhite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BrandGreenSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.AutoAwesome, null, tint = BrandGreen, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "V1.0.20 更新速览",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BrandGreenSoft)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    Text("这些新功能已就位", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    Text("点任意卡片旁的「去看看」可直接体验", fontSize = 12.sp, color = InkGray)
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val cardBg = if (IsDark) Color(0xFF232631) else Color(0xFFF6F8FC)
                features.forEach { item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(0.6.dp, Hairline, RoundedCornerShape(16.dp))
                            .then(
                                if (item.onAction != null) Modifier.clickable(onClick = item.onAction)
                                else Modifier
                            )
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(item.tint.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(item.icon, null, tint = item.tint, modifier = Modifier.size(20.dp))
                        }

                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                            Text(item.description, fontSize = 12.sp, color = InkMid, lineHeight = 17.sp)
                        }

                        if (item.actionLabel != null && item.onAction != null) {
                            TextButton(
                                onClick = item.onAction,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(item.tint.copy(alpha = 0.12f)),
                            ) {
                                Text(
                                    item.actionLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = item.tint,
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Text("开始体验", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
