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
import androidx.compose.material.icons.outlined.LocalLibrary
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.SportsTennis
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
const val CURRENT_WHATS_NEW_VERSION = 2

private data class WhatsNewFeatureItem(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val tint: Color,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
)

/**
 * 升级 V1.0.21 后的单次「新功能速览」引导弹窗：
 * 展示图书馆选座签到、体育场馆原生预约取消、信息中心与 WebVPN、宿舍电费「度」与地图校准、快递稳定与后台权限引导，
 * 支持一键直达对应功能页（不含打赏板块）。
 */
@Composable
fun WhatsNewGuideDialog(
    onNavigateLife: (String) -> Unit,
    onNavigateAcademic: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val features = listOf(
        WhatsNewFeatureItem(
            title = "图书馆选座、快速签到与借阅",
            description = "莲花街图书馆选座预约支持默认自定义时段、跳转独立空座页按桌号展示 A–F 座，首屏新增待签到一键「快速签到」与取消预约，同步支持馆藏查书借阅。",
            icon = Icons.Outlined.LocalLibrary,
            tint = Color(0xFF0EA5E9),
            actionLabel = "去看看",
            onAction = { onNavigateAcademic("LIBRARY") },
        ),
        WhatsNewFeatureItem(
            title = "体育场馆原生预约与取消",
            description = "乒乓球馆、羽毛球馆余量直查，直接点击可约时段二次确认提交；新增纯原生「我的场馆预约」与一键取消预约。",
            icon = Icons.Outlined.SportsTennis,
            tint = Color(0xFF10B981),
            actionLabel = "去看看",
            onAction = { onNavigateLife("SPORTS_VENUE") },
        ),
        WhatsNewFeatureItem(
            title = "信息中心与校外 WebVPN 通道",
            description = "「学习 → 信息中心」聚合工大要闻、教务通知、宣讲会与双选会；统一身份认证接入 WebVPN，校外访问教务处与图书馆自动切换通道。",
            icon = Icons.Outlined.Newspaper,
            tint = Color(0xFF3B82F6),
            actionLabel = "去看看",
            onAction = { onNavigateAcademic("INFO_CENTER") },
        ),
        WhatsNewFeatureItem(
            title = "宿舍电费按「度」计量 & 校园地图校准",
            description = "宿舍电费切换为电量「度」并按 0.56 元/度折算余额；校园地图新增校医院、行知公寓并校准多栋教学楼位置。",
            icon = Icons.Outlined.ElectricBolt,
            tint = Color(0xFFF59E0B),
            actionLabel = "去看看",
            onAction = { onNavigateLife("DORM_UTILITY") },
        ),
        WhatsNewFeatureItem(
            title = "快递登录稳定与全品牌后台权限引导",
            description = "修复顺丰秒退与拼多多扫码返回断连问题，移除顺丰常驻通知横幅；新增主流安卓机型后台无限制权限引导，保障课前提醒与后台任务稳定。",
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
                            "V1.0.21 更新速览",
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
