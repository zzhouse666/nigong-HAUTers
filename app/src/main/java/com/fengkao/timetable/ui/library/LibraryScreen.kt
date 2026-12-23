package com.fengkao.timetable.ui.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.library.LibResult
import com.fengkao.timetable.data.library.LibraryAutoConfig
import com.fengkao.timetable.data.library.LibraryAutomation
import com.fengkao.timetable.data.library.LibraryClient
import com.fengkao.timetable.data.library.OpacBook
import com.fengkao.timetable.data.library.OpacBookDetail
import com.fengkao.timetable.data.library.ReaderSnapshot
import com.fengkao.timetable.data.library.SeatAutoPlan
import com.fengkao.timetable.data.library.WsBooking
import com.fengkao.timetable.data.library.WsCaptcha
import com.fengkao.timetable.data.library.WsRegion
import com.fengkao.timetable.data.library.WsResolvedTimeRange
import com.fengkao.timetable.data.library.WsRoom
import com.fengkao.timetable.data.library.WsRoomStat
import com.fengkao.timetable.data.library.WsSeat
import com.fengkao.timetable.data.network.WebVpnManager
import com.fengkao.timetable.ui.common.BackgroundPermissionGuideDialog
import com.fengkao.timetable.ui.common.BackgroundPermissionHelper
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsDivider
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 从图书馆选座页跳转到独立「查空座」页面时携带的区域与合法时段参数 */
data class LibrarySeatQueryRequest(
    val region: WsRegion,
    val dayOffset: Int,
    val startHHmm: String,
    val endHHmm: String,
    val dateStr: String,
    val startDateTime: String,
    val endDateTime: String,
)

private enum class LibTab(val label: String) {
    SEAT("选座预约"),
    MY("我的与助手"),
    BOOK_READER("查书借阅"),
    ROOM("研讨间"),
}

/**
 * 学习板块 · 河工大图书馆全套页面：
 * 1. 选座预约（默认首屏，莲花街图书馆、待签到一键快速签到、自定义默认时段、点击楼层跳转独立查空座页）
 * 2. 我的与助手（前置防违约保护与定时预约助手折叠卡、进行中预约 3×2 操作网格）
 * 3. 查书借阅（馆藏检索 + 统一认证自动登录借阅服务）
 * 4. 研讨间（使用概览与列表）
 */
@Composable
fun LibraryScreen(
    defaultAccount: String = "",
    refreshTick: Int = 0,
    onOpenSeatResult: (LibrarySeatQueryRequest) -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val client = remember(app) { app.container.library }
    val webVpn = remember(app) { app.container.webVpn }
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(LibTab.SEAT) }
    var wsLoggedIn by remember { mutableStateOf(client.hasWsSession()) }
    var opacLoggedIn by remember { mutableStateOf(client.hasOpacSession()) }
    var autoConfig by remember { mutableStateOf(LibraryAutomation.loadConfig(context)) }
    var regionsCache by remember { mutableStateOf<List<WsRegion>>(emptyList()) }
    var activeSeats by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var activeSeatsLoading by remember { mutableStateOf(false) }

    fun refreshActiveSeats() {
        if (!client.hasWsSession()) {
            activeSeats = emptyList()
            return
        }
        activeSeatsLoading = true
        scope.launch {
            when (val r = client.fetchMyBookings()) {
                is LibResult.Ok -> {
                    activeSeats = r.data.first
                    r.data.first.forEach { LibraryAutomation.scheduleForBooking(context, it) }
                }
                is LibResult.NeedLogin -> {
                    activeSeats = emptyList()
                    wsLoggedIn = false
                }
                is LibResult.Fail -> Unit
            }
            activeSeatsLoading = false
        }
    }

    // 启动即校验一次持久化的智慧空间 Token，避免失效 Token 导致后续操作白跑，并拉取进行中预约供首屏快速签到
    LaunchedEffect(Unit) {
        if (client.hasWsSession()) {
            val validRes = client.validateWsSession()
            if (validRes is LibResult.NeedLogin || (validRes is LibResult.Ok && !validRes.data)) {
                wsLoggedIn = false
                activeSeats = emptyList()
            } else {
                refreshActiveSeats()
            }
        }
    }

    // 独立选座页预约成功返回后同步刷新进行中预约（首屏立即出现快速签到卡片）
    LaunchedEffect(refreshTick) {
        if (refreshTick > 0 && wsLoggedIn) {
            refreshActiveSeats()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 统一泥工风格顶部胶囊分段导航
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LibTab.entries.forEach { t ->
                val selected = tab == t
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (selected) BrandGreen else Color.Transparent)
                        .clickable { tab = t }
                        .padding(vertical = 9.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = t.label,
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) Color.White else InkMid,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        when (tab) {
            LibTab.SEAT -> SeatBookingTab(
                client = client,
                webVpn = webVpn,
                defaultAccount = defaultAccount,
                wsLoggedIn = wsLoggedIn,
                activeSeats = activeSeats,
                activeSeatsLoading = activeSeatsLoading,
                onRefreshActiveSeats = ::refreshActiveSeats,
                onWsLoginChanged = { loggedIn ->
                    wsLoggedIn = loggedIn
                    if (loggedIn) refreshActiveSeats() else activeSeats = emptyList()
                },
                onRegionsLoaded = { regionsCache = it },
                onGoMy = { tab = LibTab.MY },
                onOpenSeatResult = onOpenSeatResult,
            )
            LibTab.MY -> MyBookingAndAssistantTab(
                client = client,
                webVpn = webVpn,
                defaultAccount = defaultAccount,
                wsLoggedIn = wsLoggedIn,
                onWsLoginChanged = { loggedIn ->
                    wsLoggedIn = loggedIn
                    if (loggedIn) refreshActiveSeats() else activeSeats = emptyList()
                },
                onActiveSeatsSynced = { activeSeats = it },
                regions = regionsCache,
                config = autoConfig,
                onSaveConfig = { updated ->
                    autoConfig = updated
                    LibraryAutomation.saveConfig(context, updated)
                },
            )
            LibTab.BOOK_READER -> BookAndReaderTab(
                client = client,
                webVpn = webVpn,
                defaultAccount = defaultAccount,
                opacLoggedIn = opacLoggedIn,
                onOpacLoginChanged = { opacLoggedIn = it },
            )
            LibTab.ROOM -> StudyRoomsTab(client = client)
        }
    }
}

// ===================================== 1. 选座预约（默认首屏） =====================================

@Composable
private fun SeatBookingTab(
    client: LibraryClient,
    webVpn: WebVpnManager,
    defaultAccount: String,
    wsLoggedIn: Boolean,
    activeSeats: List<WsBooking>,
    activeSeatsLoading: Boolean,
    onRefreshActiveSeats: () -> Unit,
    onWsLoginChanged: (Boolean) -> Unit,
    onRegionsLoaded: (List<WsRegion>) -> Unit,
    onGoMy: () -> Unit,
    onOpenSeatResult: (LibrarySeatQueryRequest) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    var regions by remember { mutableStateOf<List<WsRegion>>(emptyList()) }

    val initialDayOffset = remember { if (LibraryClient.isTodayClosedForBooking()) 1 else 0 }
    val initialCustom = remember { LibraryClient.defaultCustomRange(initialDayOffset) }
    var dayOffset by rememberSaveable { mutableIntStateOf(initialDayOffset) } // 0=今天, 1=明天
    var slotPreset by rememberSaveable { mutableStateOf("CUSTOM") } // CUSTOM / AM / PM / EVE，默认选中第一项「自定义」
    var customStart by rememberSaveable { mutableStateOf(initialCustom.first) }
    var customEnd by rememberSaveable { mutableStateOf(initialCustom.second) }
    var customEdited by rememberSaveable { mutableStateOf(false) }

    var actionBusy by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<WsBooking?>(null) }
    var showLoginDialog by remember { mutableStateOf(false) }

    val resolvedRange: WsResolvedTimeRange = remember(regions, dayOffset, slotPreset, customStart, customEnd) {
        val (pStart, pEnd) = when (slotPreset) {
            "AM" -> "08:00" to "12:00"
            "PM" -> "14:00" to "18:00"
            "EVE" -> "18:30" to "22:00"
            else -> customStart to customEnd
        }
        LibraryClient.resolveBookingRange(null, regions.firstOrNull(), dayOffset, pStart, pEnd)
    }

    fun loadStructure() {
        loading = true
        errMsg = null
        scope.launch {
            when (val r = client.fetchSeatStructure()) {
                is LibResult.Ok -> {
                    // 仅保留莲花街图书馆（去掉东区图书馆及馆舍分类筛选）
                    val lotus = r.data.first.firstOrNull { it.name.contains("莲花街") || it.id == 1 }
                    val lotusRegions = r.data.second.filter { lotus == null || it.buildingId == lotus.id }
                    regions = lotusRegions
                    onRegionsLoaded(lotusRegions)
                }
                is LibResult.NeedLogin -> errMsg = r.message
                is LibResult.Fail -> errMsg = r.message
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        if (regions.isEmpty()) loadStructure()
    }

    // 顶部登录态卡（已保存统一认证账密时一次登录持久化）
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (wsLoggedIn) BrandGreenSoft else Color(0x1464748B)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.EventSeat,
                    null,
                    tint = if (wsLoggedIn) BrandGreen else InkGray,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    if (wsLoggedIn) "智慧空间已登录（会话已持久化）" else "智慧空间尚未登录",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                )
                Text(
                    if (wsLoggedIn) "可直接选座、一键快速签到及管理预约" else "共用学校统一身份认证账密，登录后无需重复输入",
                    fontSize = 11.5.sp,
                    color = InkGray,
                )
            }
            if (wsLoggedIn) {
                TextButton(onClick = onGoMy) {
                    Text("我的与助手", color = BrandGreen, fontSize = 12.5.sp)
                }
            } else {
                Button(
                    onClick = { showLoginDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) { Text("统一认证登录", fontSize = 12.sp) }
            }
        }
    }

    // 首屏进行中预约 & 一键快速签到卡片（仅在已登录且存在进行中预约时显示）
    if (wsLoggedIn && activeSeats.isNotEmpty()) {
        activeSeats.forEach { b ->
            val st = b.status.trim()
            Column(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(b.what, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark)
                        Text("${b.where} · ${b.timeRangeText}", fontSize = 12.sp, color = InkMid)
                    }
                    Text(
                        text = b.statusText,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandGreen,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(BrandGreenSoft)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    when (st) {
                        "1" -> {
                            Button(
                                enabled = !actionBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    actionBusy = true
                                    scope.launch {
                                        when (val r = client.signInSeat(b.id)) {
                                            is LibResult.Ok -> {
                                                Toast.makeText(context, r.data, Toast.LENGTH_LONG).show()
                                                onRefreshActiveSeats()
                                            }
                                            is LibResult.NeedLogin -> onWsLoginChanged(false)
                                            is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                                        }
                                        actionBusy = false
                                    }
                                },
                            ) { Text(if (actionBusy) "签到中…" else "快速签到") }
                            OutlinedButton(
                                enabled = !actionBusy,
                                shape = RoundedCornerShape(10.dp),
                                onClick = { cancelTarget = b },
                            ) { Text("取消预约", color = DangerFg) }
                        }
                        "3" -> {
                            Button(
                                enabled = !actionBusy,
                                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    actionBusy = true
                                    scope.launch {
                                        when (val r = client.leaveBackSeat(b.id)) {
                                            is LibResult.Ok -> {
                                                Toast.makeText(context, r.data, Toast.LENGTH_LONG).show()
                                                onRefreshActiveSeats()
                                            }
                                            is LibResult.NeedLogin -> onWsLoginChanged(false)
                                            is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                                        }
                                        actionBusy = false
                                    }
                                },
                            ) { Text(if (actionBusy) "处理中…" else "回座签到") }
                            OutlinedButton(
                                enabled = !actionBusy,
                                shape = RoundedCornerShape(10.dp),
                                onClick = onGoMy,
                            ) { Text("更多操作") }
                        }
                        else -> {
                            OutlinedButton(
                                enabled = !activeSeatsLoading,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                onClick = onRefreshActiveSeats,
                            ) { Text("刷新状态") }
                            OutlinedButton(
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f),
                                onClick = onGoMy,
                            ) { Text("管理 / 签退", color = BrandGreen) }
                        }
                    }
                }
            }
        }
    }

    // 日期与同日时段选择卡片
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Schedule, null, tint = BrandGreen, modifier = Modifier.size(18.dp))
                Text("预约日期与时段", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            }
            Text(
                "${resolvedRange.dateStr} ${resolvedRange.startHHmm}–${resolvedRange.endHHmm}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = BrandGreen,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "今天", 1 to "明天").forEach { (offset, label) ->
                PillChoice(
                    text = label,
                    selected = dayOffset == offset,
                    modifier = Modifier.weight(1f),
                ) {
                    dayOffset = offset
                    if (!customEdited) {
                        val def = LibraryClient.defaultCustomRange(offset)
                        customStart = def.first
                        customEnd = def.second
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                "CUSTOM" to "自定义",
                "AM" to "上午 08–12",
                "PM" to "下午 14–18",
                "EVE" to "晚间 18:30–22",
            ).forEach { (k, label) ->
                PillChoice(text = label, selected = slotPreset == k) {
                    slotPreset = k
                }
            }
        }

        if (slotPreset == "CUSTOM") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customStart,
                    onValueChange = {
                        customStart = it.take(5)
                        customEdited = true
                    },
                    label = { Text("开始 HH:mm") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = customEnd,
                    onValueChange = {
                        customEnd = it.take(5)
                        customEdited = true
                    },
                    label = { Text("结束 HH:mm") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Text("选好时间后，点击下方任意楼层区域即可跳转查空座", fontSize = 11.5.sp, color = InkGray)
        }
    }

    if (loading) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
            Spacer(Modifier.width(8.dp))
            Text("正在加载莲花街图书馆楼层区域…", fontSize = 12.5.sp, color = InkGray)
        }
    }

    errMsg?.let {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x14D97706))
                .padding(12.dp),
        ) {
            Text(it, color = Color(0xFFB45309), fontSize = 12.5.sp)
        }
    }

    if (regions.isNotEmpty()) {
        SettingsSection("莲花街图书馆 · 选择楼层区域（点击查空座）") {
            regions.forEachIndexed { idx, r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (slotPreset == "CUSTOM") {
                                val hhmmRe = Regex("^\\d{2}:\\d{2}$")
                                if (!hhmmRe.matches(customStart.trim()) || !hhmmRe.matches(customEnd.trim())) {
                                    Toast.makeText(context, "请按 HH:mm 格式填写开始和结束时间（如 08:30）", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                }
                                if (LibraryClient.hhmmToMinutes(customEnd) <= LibraryClient.hhmmToMinutes(customStart)) {
                                    Toast.makeText(context, "结束时间必须晚于开始时间（同日内）", Toast.LENGTH_SHORT).show()
                                    return@clickable
                                }
                            }
                            val (pStart, pEnd) = when (slotPreset) {
                                "AM" -> "08:00" to "12:00"
                                "PM" -> "14:00" to "18:00"
                                "EVE" -> "18:30" to "22:00"
                                else -> customStart.trim() to customEnd.trim()
                            }
                            val regionRange = LibraryClient.resolveBookingRange(null, r, dayOffset, pStart, pEnd)
                            onOpenSeatResult(
                                LibrarySeatQueryRequest(
                                    region = r,
                                    dayOffset = dayOffset,
                                    startHHmm = regionRange.startHHmm,
                                    endHHmm = regionRange.endHHmm,
                                    dateStr = regionRange.dateStr,
                                    startDateTime = regionRange.startDateTime,
                                    endDateTime = regionRange.endDateTime,
                                ),
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("${r.layerName} · ${r.name}", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkDark)
                        Text("${r.openTime}-${r.closeTime}${if (r.continuity) " · 支持连座" else ""}", fontSize = 11.5.sp, color = InkGray)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (r.canBook) r.countText else "暂不可约",
                            fontSize = 12.sp,
                            color = if (r.canBook && r.available > 0) BrandGreen else InkGray,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("查空座 ›", fontSize = 12.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
                    }
                }
                if (idx != regions.lastIndex) SettingsDivider()
            }
        }
    }

    cancelTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { if (!actionBusy) cancelTarget = null },
            containerColor = CardWhite,
            title = { Text("确认取消预约", fontWeight = FontWeight.Bold) },
            text = { Text("${b.what}\n${b.where} · ${b.timeRangeText}\n\n确认取消当前座位预约吗？") },
            confirmButton = {
                Button(
                    enabled = !actionBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = DangerFg, contentColor = Color.White),
                    onClick = {
                        actionBusy = true
                        scope.launch {
                            when (val r = client.cancelSeat(b.id)) {
                                is LibResult.Ok -> {
                                    Toast.makeText(context, r.data, Toast.LENGTH_SHORT).show()
                                    cancelTarget = null
                                    onRefreshActiveSeats()
                                }
                                is LibResult.NeedLogin -> {
                                    cancelTarget = null
                                    onWsLoginChanged(false)
                                }
                                is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                            }
                            actionBusy = false
                        }
                    },
                ) { Text(if (actionBusy) "取消中…" else "确认取消") }
            },
            dismissButton = {
                TextButton(enabled = !actionBusy, onClick = { cancelTarget = null }) { Text("保留", color = InkGray) }
            },
        )
    }

    if (showLoginDialog) {
        WsLoginDialog(
            client = client,
            webVpn = webVpn,
            defaultAccount = defaultAccount,
            onSuccess = {
                showLoginDialog = false
                onWsLoginChanged(true)
            },
            onDismiss = { showLoginDialog = false },
        )
    }
}

/**
 * 独立空座查询与选座页：从「选座预约」点击楼层区域后进入，默认展示在页面最顶部，
 * 按桌号分组并清晰展示每桌 A / B / C / D / E / F 各个具体座位。
 */
@Composable
fun LibrarySeatResultScreen(
    request: LibrarySeatQueryRequest,
    defaultAccount: String = "",
    onBookingSucceeded: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val client = remember(app) { app.container.library }
    val webVpn = remember(app) { app.container.webVpn }
    val scope = rememberCoroutineScope()

    var wsLoggedIn by remember { mutableStateOf(client.hasWsSession()) }
    var loading by remember { mutableStateOf(true) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var seats by remember { mutableStateOf<List<WsSeat>>(emptyList()) }
    var onlyCan by remember { mutableStateOf(true) }
    var groupSize by remember { mutableIntStateOf(1) }
    var confirmSeat by remember { mutableStateOf<WsSeat?>(null) }
    var randomBookingBusy by remember { mutableStateOf(false) }
    var bookingBusy by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }

    fun loadSeats() {
        loading = true
        errMsg = null
        scope.launch {
            when (val r = client.fetchSeats(request.region.id, request.startDateTime, request.endDateTime, onlyCan)) {
                is LibResult.Ok -> seats = r.data
                is LibResult.NeedLogin -> {
                    errMsg = r.message
                    wsLoggedIn = false
                }
                is LibResult.Fail -> errMsg = r.message
            }
            loading = false
        }
    }

    LaunchedEffect(request.region.id, request.startDateTime, request.endDateTime, onlyCan) {
        loadSeats()
    }

    val openCount = remember(seats) { seats.count { it.can } }

    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${request.region.layerName} · ${request.region.name}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark)
                Text(
                    "预约时段：${request.dateStr} ${request.startHHmm}–${request.endHHmm} · 可约 $openCount 席",
                    fontSize = 12.sp,
                    color = BrandGreen,
                    fontWeight = FontWeight.Medium,
                )
            }
            IconButton(onClick = { loadSeats() }, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                else Icon(Icons.Outlined.Refresh, "刷新座位", tint = InkMid)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                enabled = !randomBookingBusy && !loading,
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                onClick = {
                    if (!wsLoggedIn) {
                        showLoginDialog = true
                        return@Button
                    }
                    randomBookingBusy = true
                    scope.launch {
                        when (val res = client.randomSeat(request.region.id, request.startDateTime, request.endDateTime, request.region.layerId)) {
                            is LibResult.Ok -> {
                                Toast.makeText(context, res.data, Toast.LENGTH_LONG).show()
                                val my = client.fetchMyBookings()
                                if (my is LibResult.Ok) {
                                    my.data.first.firstOrNull()?.let { LibraryAutomation.scheduleForBooking(context, it) }
                                }
                                onBookingSucceeded()
                                loadSeats()
                            }
                            is LibResult.NeedLogin -> {
                                wsLoggedIn = false
                                showLoginDialog = true
                            }
                            is LibResult.Fail -> Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                        }
                        randomBookingBusy = false
                    }
                },
            ) {
                Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (randomBookingBusy) "预约中…" else "随机快约", fontSize = 12.sp)
            }
            PillChoice(text = if (onlyCan) "仅看可约" else "全部座位", selected = onlyCan) {
                onlyCan = !onlyCan
            }
            listOf(1, 2, 3, 4).forEach { n ->
                PillChoice(text = if (n == 1) "单座" else "${n}连座", selected = groupSize == n) {
                    groupSize = n
                }
            }
        }
    }

    errMsg?.let {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x14D97706))
                .padding(12.dp),
        ) {
            Text(it, color = Color(0xFFB45309), fontSize = 12.5.sp)
        }
    }

    if (loading && seats.isEmpty()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = BrandGreen)
            Spacer(Modifier.width(8.dp))
            Text("正在加载座位图…", fontSize = 13.sp, color = InkGray)
        }
    } else if (seats.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                .padding(18.dp),
        ) {
            Text("该时段暂无匹配座位，可切换「全部座位」或返回重选时段。", fontSize = 13.sp, color = InkGray)
        }
    } else if (groupSize >= 2) {
        val groups = remember(seats, groupSize) { LibraryClient.findContiguousGroups(seats, groupSize) }
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (groups.isEmpty()) {
                Text("该区域暂无满足 $groupSize 连座条件的空位", fontSize = 12.5.sp, color = InkGray)
            } else {
                groups.forEach { g ->
                    val names = g.joinToString("、") { it.seatChipText }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BrandGreenSoft.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${g.first().tableNo}：$names", fontSize = 13.sp, color = InkDark, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            if (!wsLoggedIn) showLoginDialog = true else confirmSeat = g.first()
                        }) { Text("约首座", color = BrandGreen) }
                    }
                }
            }
        }
    } else {
        // 按桌号分组并清晰列出 A / B / C / D / E / F 具体座位；无桌号时兜底展示 4 列网格
        val groupedByTable = remember(seats) {
            seats.filter { it.tableNo.isNotBlank() }
                .groupBy { it.tableNo }
                .entries
                .sortedBy { it.value.firstOrNull()?.tableSortOrder ?: Int.MAX_VALUE }
        }
        val looseSeats = remember(seats) { seats.filter { it.tableNo.isBlank() } }

        groupedByTable.forEach { (tableNo, rawList) ->
            val tableSeats = remember(rawList) { rawList.sortedBy { it.seatLetter.ifBlank { it.name } } }
            val tableAvail = tableSeats.count { it.can }
            Column(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tableNo, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        "可约 $tableAvail/${tableSeats.size}",
                        fontSize = 11.5.sp,
                        color = if (tableAvail > 0) BrandGreen else InkGray,
                        fontWeight = FontWeight.Medium,
                    )
                }
                tableSeats.chunked(6).forEach { rowSeats ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowSeats.forEach { seat ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (seat.can) BrandGreenSoft else Color(0x1464748B))
                                    .border(
                                        width = 0.6.dp,
                                        color = if (seat.can) BrandGreen.copy(alpha = 0.25f) else Hairline,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = seat.can) {
                                        if (!wsLoggedIn) showLoginDialog = true else confirmSeat = seat
                                    }
                                    .padding(vertical = 9.dp, horizontal = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = seat.seatChipText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (seat.can) BrandGreen else InkGray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (rowSeats.size < 6 && tableSeats.size > 6) {
                            repeat(6 - rowSeats.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        if (looseSeats.isNotEmpty()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                looseSeats.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { seat ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (seat.can) BrandGreenSoft else Color(0x1464748B))
                                    .border(0.6.dp, if (seat.can) BrandGreen.copy(alpha = 0.25f) else Hairline, RoundedCornerShape(10.dp))
                                    .clickable(enabled = seat.can) {
                                        if (!wsLoggedIn) showLoginDialog = true else confirmSeat = seat
                                    }
                                    .padding(vertical = 9.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = seat.displayLabel,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (seat.can) BrandGreen else InkGray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    confirmSeat?.let { seat ->
        AlertDialog(
            onDismissRequest = { if (!bookingBusy) confirmSeat = null },
            containerColor = CardWhite,
            title = { Text("确认预约座位", fontWeight = FontWeight.Bold) },
            text = {
                Text("${seat.name}\n时段：${request.startDateTime.take(16)} → ${request.endHHmm}\n预约成功后请按时到馆签到，以免违约。")
            },
            confirmButton = {
                Button(
                    enabled = !bookingBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    onClick = {
                        bookingBusy = true
                        scope.launch {
                            when (val r = client.bookSeat(seat.id, request.startDateTime, request.endDateTime)) {
                                is LibResult.Ok -> {
                                    Toast.makeText(context, r.data, Toast.LENGTH_SHORT).show()
                                    confirmSeat = null
                                    val my = client.fetchMyBookings()
                                    if (my is LibResult.Ok) {
                                        my.data.first.firstOrNull()?.let { LibraryAutomation.scheduleForBooking(context, it) }
                                    }
                                    onBookingSucceeded()
                                    loadSeats()
                                }
                                is LibResult.NeedLogin -> {
                                    confirmSeat = null
                                    wsLoggedIn = false
                                    showLoginDialog = true
                                }
                                is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                            }
                            bookingBusy = false
                        }
                    },
                ) { Text(if (bookingBusy) "预约中…" else "确认预约") }
            },
            dismissButton = {
                TextButton(enabled = !bookingBusy, onClick = { confirmSeat = null }) { Text("取消", color = InkGray) }
            },
        )
    }

    if (showLoginDialog) {
        WsLoginDialog(
            client = client,
            webVpn = webVpn,
            defaultAccount = defaultAccount,
            onSuccess = {
                showLoginDialog = false
                wsLoggedIn = true
            },
            onDismiss = { showLoginDialog = false },
        )
    }
}

// ===================================== 2. 我的与助手（高频按钮全前置） =====================================

@Composable
private fun MyBookingAndAssistantTab(
    client: LibraryClient,
    webVpn: WebVpnManager,
    defaultAccount: String,
    wsLoggedIn: Boolean,
    onWsLoginChanged: (Boolean) -> Unit,
    onActiveSeatsSynced: (List<WsBooking>) -> Unit,
    regions: List<WsRegion>,
    config: LibraryAutoConfig,
    onSaveConfig: (LibraryAutoConfig) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeSeats by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var historySeats by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var roomBookings by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var showLogin by remember { mutableStateOf(false) }
    var showAddPlan by remember { mutableStateOf(false) }
    var expandAntiViolation by rememberSaveable { mutableStateOf(false) }
    var expandAutoBook by rememberSaveable { mutableStateOf(false) }
    var showBgPermGuide by remember { mutableStateOf(false) }
    var bgPermDontAskAgain by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(activeSeats) {
        while (activeSeats.isNotEmpty()) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    fun loadMy() {
        if (!client.hasWsSession()) return
        loading = true
        errMsg = null
        scope.launch {
            when (val r = client.fetchMyBookings()) {
                is LibResult.Ok -> {
                    activeSeats = r.data.first
                    onActiveSeatsSynced(r.data.first)
                    historySeats = r.data.second
                    roomBookings = r.data.third
                    activeSeats.forEach { LibraryAutomation.scheduleForBooking(context, it) }
                }
                is LibResult.NeedLogin -> {
                    errMsg = r.message
                    onActiveSeatsSynced(emptyList())
                    onWsLoginChanged(false)
                }
                is LibResult.Fail -> errMsg = r.message
            }
            loading = false
        }
    }

    LaunchedEffect(wsLoggedIn) {
        if (wsLoggedIn) loadMy()
    }

    // ---- 1. 前置「防违约保护与提醒」与「定时预约助手」可展开卡（告别翻到底才见按钮） ----
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expandAntiViolation = !expandAntiViolation }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Shield, null, tint = BrandGreen, modifier = Modifier.size(19.dp))
            Column(Modifier.weight(1f)) {
                Text("提醒与防违约自动退座", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                Text(
                    "开始/结束提前 ${config.remindBeforeStartMin} 分 · 自动退座 ${if (config.autoCancelBeforeMin > 0) "${config.autoCancelBeforeMin}分前" else "关"}",
                    fontSize = 11.5.sp,
                    color = InkGray,
                )
            }
            Icon(
                if (expandAntiViolation) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                tint = InkGray,
            )
        }
        AnimatedVisibility(visible = expandAntiViolation) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("防违约自动取消（未签到时提前退座）：", fontSize = 12.sp, color = InkMid)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "关闭", 5 to "5分钟", 10 to "10分钟", 30 to "30分钟").forEach { (m, label) ->
                        PillChoice(label, selected = config.autoCancelBeforeMin == m) {
                            onSaveConfig(config.copy(autoCancelBeforeMin = m))
                        }
                    }
                }
                Text("签到 / 结束前闹钟提醒：", fontSize = 12.sp, color = InkMid)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "关", 5 to "提前5分", 10 to "提前10分", 15 to "提前15分").forEach { (m, label) ->
                        PillChoice(label, selected = config.remindBeforeStartMin == m) {
                            onSaveConfig(config.copy(remindBeforeStartMin = m, remindBeforeEndMin = m))
                        }
                    }
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expandAutoBook = !expandAutoBook }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Alarm, null, tint = Color(0xFF3B82F6), modifier = Modifier.size(19.dp))
            Column(Modifier.weight(1f)) {
                Text("定时预约助手（07:30–22:00）", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                Text(
                    if (config.plans.isEmpty()) "点击展开添加定时自动选座计划" else "已配置 ${config.plans.size} 条计划",
                    fontSize = 11.5.sp,
                    color = InkGray,
                )
            }
            TextButton(onClick = { showAddPlan = true }) {
                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                Text("添加", color = BrandGreen, fontSize = 12.5.sp)
            }
            Icon(
                if (expandAutoBook) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                tint = InkGray,
            )
        }
        AnimatedVisibility(visible = expandAutoBook || config.plans.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (config.plans.isEmpty()) {
                    Text("添加计划后，会在开馆窗口内到点自动尝试随机选座并回读核验结果。", fontSize = 12.sp, color = InkGray)
                } else {
                    config.plans.forEach { p ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${p.label}（${if (p.weekday == 0) "每天" else "周${"一二三四五六日"[p.weekday - 1]}"} ${p.triggerTime}）", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text("${p.regionName} · ${p.durationHours} 小时", fontSize = 11.sp, color = InkGray)
                            }
                            Switch(checked = p.enabled, onCheckedChange = { checked ->
                                onSaveConfig(config.copy(plans = config.plans.map { if (it.id == p.id) it.copy(enabled = checked) else it }))
                            })
                            IconButton(onClick = {
                                onSaveConfig(config.copy(plans = config.plans.filterNot { it.id == p.id }))
                            }) {
                                Icon(Icons.Outlined.DeleteOutline, "删除", tint = InkGray)
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        bgPermDontAskAgain = false
                        showBgPermGuide = true
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.BatterySaver, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) "后台无限制权限已放行 ✓（查看引导）"
                        else "配置后台无限制权限（防定时预约漏触发）",
                        fontSize = 12.sp,
                        color = BrandGreen,
                    )
                }
            }
        }
    }

    // ---- 2. 登录 / 我的进行中预约（操作按钮 3×2 全展示） ----
    if (!wsLoggedIn) {
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("登录智慧空间账号", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark)
            Text("登录后即可查看进行中的座位/研讨间预约，并执行签到、暂离、回座、签退与续约。", fontSize = 12.sp, color = InkGray)
            Button(
                onClick = { showLogin = true },
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("统一认证登录") }
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("进行中的预约（${activeSeats.size}）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark, modifier = Modifier.weight(1f))
            IconButton(onClick = { loadMy() }, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid)
            }
            TextButton(onClick = {
                client.logoutWs()
                onWsLoginChanged(false)
            }) { Text("退出", color = DangerFg) }
        }
        errMsg?.let { Text(it, color = DangerFg, fontSize = 12.sp) }

        if (activeSeats.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                    .padding(18.dp),
            ) {
                Text("当前暂无进行中的座位预约，快去「选座预约」挑一个吧。", fontSize = 13.sp, color = InkGray)
            }
        } else {
            activeSeats.forEach { b ->
                val violationHint = remember(b.start, b.status, nowMs) {
                    if (b.status.trim() != "1") null
                    else {
                        val startMs = LibraryAutomation.parseTimeMs(b.start)
                        if (startMs == null) null
                        else {
                            val remainSec = ((startMs + 15 * 60_000L) - nowMs) / 1000L
                            if (remainSec > 0) "距签到截止参考还有 ${remainSec / 60} 分 ${remainSec % 60} 秒"
                            else "已超过开始后 15 分钟签到参考线"
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.what, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, color = InkDark, modifier = Modifier.weight(1f))
                        Text(
                            b.statusText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BrandGreenSoft)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    Text("${b.where} · ${b.timeRangeText}", fontSize = 12.5.sp, color = InkMid)
                    violationHint?.let { Text(it, fontSize = 11.5.sp, color = Color(0xFFB45309)) }

                    fun execAction(block: suspend () -> LibResult<String>) {
                        scope.launch {
                            when (val r = block()) {
                                is LibResult.Ok -> Toast.makeText(context, r.data, Toast.LENGTH_LONG).show()
                                is LibResult.NeedLogin -> onWsLoginChanged(false)
                                is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                            }
                            loadMy()
                        }
                    }

                    // 3列 × 2行网格，全部按钮无需横滑直接点按
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { execAction { client.signInSeat(b.id) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            Text("签到", fontSize = 12.sp, color = BrandGreen)
                        }
                        OutlinedButton(onClick = { execAction { client.leaveShortSeat(b.id) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            Text("暂离", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { execAction { client.leaveBackSeat(b.id) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            Text("回座", fontSize = 12.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { execAction { client.signOffSeat(b.id) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            Text("签退", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val endMs = LibraryAutomation.parseTimeMs(b.end) ?: System.currentTimeMillis()
                                val nextEnd = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(endMs + 3_600_000L))
                                execAction { client.keepOnSeat(b.id, nextEnd) }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 6.dp),
                        ) { Text("续约1h", fontSize = 12.sp) }
                        OutlinedButton(onClick = { execAction { client.cancelSeat(b.id) } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            Text("取消", fontSize = 12.sp, color = DangerFg)
                        }
                    }
                }
            }
        }

        if (roomBookings.isNotEmpty()) {
            SettingsSection("我的研讨间预约（${roomBookings.size}）") {
                roomBookings.forEachIndexed { idx, rb ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rb.what, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, color = InkDark)
                            Text("${rb.timeRangeText} · ${rb.statusText}", fontSize = 11.5.sp, color = InkGray)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val r = client.cancelRoom(rb.id)
                                val msg = (r as? LibResult.Ok)?.data ?: (r as? LibResult.Fail)?.message ?: "请先登录"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                loadMy()
                            }
                        }) { Text("取消", color = DangerFg) }
                    }
                    if (idx != roomBookings.lastIndex) SettingsDivider()
                }
            }
        }

        if (historySeats.isNotEmpty()) {
            SettingsSection("历史预约（最近 ${historySeats.take(6).size} 条）") {
                historySeats.take(6).forEachIndexed { idx, h ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.what, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
                            Text(h.timeRangeText, fontSize = 11.5.sp, color = InkGray)
                        }
                        Text(h.statusText, fontSize = 11.5.sp, color = InkMid)
                    }
                    if (idx != minOf(5, historySeats.lastIndex)) SettingsDivider()
                }
            }
        }
    }

    if (showLogin) {
        WsLoginDialog(
            client = client,
            webVpn = webVpn,
            defaultAccount = defaultAccount,
            onSuccess = { showLogin = false; onWsLoginChanged(true) },
            onDismiss = { showLogin = false },
        )
    }
    if (showAddPlan) {
        AddAutoPlanDialog(
            regions = regions,
            onSave = { plan ->
                showAddPlan = false
                onSaveConfig(config.copy(plans = config.plans + plan))
                if (BackgroundPermissionHelper.shouldAutoPrompt(context)) {
                    bgPermDontAskAgain = true
                    showBgPermGuide = true
                }
            },
            onDismiss = { showAddPlan = false },
        )
    }
    BackgroundPermissionGuideDialog(
        visible = showBgPermGuide,
        showDontAskAgain = bgPermDontAskAgain,
        onDismiss = { showBgPermGuide = false },
    )
}

// ===================================== 3. 查书借阅（馆藏检索 + 借阅服务） =====================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookAndReaderTab(
    client: LibraryClient,
    webVpn: WebVpnManager,
    defaultAccount: String,
    opacLoggedIn: Boolean,
    onOpacLoginChanged: (Boolean) -> Unit,
) {
    var subMode by rememberSaveable { mutableIntStateOf(0) } // 0=馆藏检索, 1=我的借阅
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PillChoice("馆藏书目检索", selected = subMode == 0, modifier = Modifier.weight(1f)) { subMode = 0 }
        PillChoice("我的借阅与还书", selected = subMode == 1, modifier = Modifier.weight(1f)) { subMode = 1 }
    }
    if (subMode == 0) {
        OpacSearchSection(client)
    } else {
        ReaderServiceSection(client, webVpn, defaultAccount, opacLoggedIn, onOpacLoginChanged)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OpacSearchSection(client: LibraryClient) {
    val scope = rememberCoroutineScope()
    val fields = listOf("all" to "关键词", "titles" to "题名", "authors" to "作者", "isbns" to "ISBN", "callno" to "索书号")
    val sorts = listOf("relevance" to "综合", "pub_year" to "出版年", "callno" to "索书号")

    var keyword by remember { mutableStateOf("") }
    var selectedField by remember { mutableStateOf("all") }
    var selectedSort by remember { mutableStateOf("relevance") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var total by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(1) }
    var books by remember { mutableStateOf<List<OpacBook>>(emptyList()) }

    var detailBook by remember { mutableStateOf<OpacBook?>(null) }
    var detailData by remember { mutableStateOf<OpacBookDetail?>(null) }
    var detailLoading by remember { mutableStateOf(false) }
    var detailErr by remember { mutableStateOf<String?>(null) }

    fun runSearch(targetPage: Int) {
        if (keyword.isBlank()) return
        loading = true
        errorMsg = null
        scope.launch {
            when (val res = client.searchBooks(keyword, selectedField, selectedSort, targetPage)) {
                is LibResult.Ok -> {
                    total = res.data.total
                    page = targetPage
                    books = if (targetPage == 1) res.data.books else books + res.data.books
                }
                is LibResult.NeedLogin -> errorMsg = res.message
                is LibResult.Fail -> errorMsg = res.message
            }
            loading = false
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                placeholder = { Text("书名、作者、ISBN 或索书号…") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = InkGray) },
                trailingIcon = {
                    if (keyword.isNotEmpty()) {
                        IconButton(onClick = { keyword = "" }) {
                            Icon(Icons.Outlined.Close, "清空", tint = InkGray)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { runSearch(1) },
                enabled = !loading && keyword.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
            ) { Text(if (loading) "检索" else "搜索") }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            fields.forEach { (k, label) ->
                PillChoice(label, selected = selectedField == k) { selectedField = k }
            }
            sorts.forEach { (k, label) ->
                PillChoice("按$label", selected = selectedSort == k) { selectedSort = k }
            }
        }
    }

    errorMsg?.let {
        Text(it, color = Color(0xFFB45309), fontSize = 12.sp, modifier = Modifier.appleGlassCard(12.dp).padding(10.dp))
    }

    if (books.isNotEmpty()) {
        Text("共检索到 $total 条结果", fontSize = 12.sp, color = InkGray)
        books.forEach { book ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleGlassCard(18.dp, bgColor = CardWhite)
                    .clickable {
                        detailBook = book
                        detailData = null
                        detailErr = null
                        detailLoading = true
                        scope.launch {
                            when (val r = client.fetchBookDetail(book.bibId)) {
                                is LibResult.Ok -> detailData = r.data
                                is LibResult.NeedLogin -> detailErr = r.message
                                is LibResult.Fail -> detailErr = r.message
                            }
                            detailLoading = false
                        }
                    }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (book.coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = book.coverUrl,
                        contentDescription = book.title,
                        modifier = Modifier
                            .size(width = 56.dp, height = 76.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x14000000)),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 76.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BrandGreenSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Book, null, tint = BrandGreen, modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(book.title.ifBlank { "未命名书目" }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(book.author, book.publisher, book.year).filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 12.sp,
                        color = InkMid,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (book.callnoText.isNotBlank()) {
                        Text("索书号：${book.callnoText}", fontSize = 11.sp, color = InkGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (book.locationSummary.isNotBlank()) {
                        Text(book.locationSummary, fontSize = 11.5.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        if (books.size < total) {
            OutlinedButton(
                onClick = { runSearch(page + 1) },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (loading) "加载中…" else "加载更多（已显示 ${books.size}/$total）")
            }
        }
    } else if (!loading && errorMsg == null) {
        SettingsHint("书目检索免登录可用；若处于校外，已配置统一身份认证将自动切换 WebVPN 检索。")
    }

    detailBook?.let { book ->
        ModalBottomSheet(
            onDismissRequest = { detailBook = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (detailLoading) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                        Text("正在加载馆藏与详情…", fontSize = 13.sp, color = InkGray)
                    }
                }
                detailErr?.let { Text(it, color = Color(0xFFB45309), fontSize = 12.sp) }
                detailData?.let { d ->
                    if (d.holdings.isNotEmpty()) {
                        Text("纸本馆藏（${d.holdings.size}）", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        d.holdings.forEach { h ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .appleGlassCard(12.dp)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(h.where.ifBlank { "馆藏位置未标注" }, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                                Text(
                                    "索书号：${h.callNo.ifBlank { "-" }} · 条码：${h.barCode.ifBlank { "-" }} · 状态：${h.status.ifBlank { "-" }}",
                                    fontSize = 11.sp,
                                    color = if (h.canBorrow) BrandGreen else InkGray,
                                )
                            }
                        }
                    }
                    if (d.fields.isNotEmpty()) {
                        Text("编目信息", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        d.fields.take(12).forEach { (k, v) ->
                            Text("$k：$v", fontSize = 12.sp, color = InkMid)
                        }
                    }
                    if (d.trend.isNotEmpty()) {
                        Text("近 12 个月借阅趋势", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            d.trend.joinToString("  |  ") { "${it.first}: ${it.second}次" },
                            fontSize = 11.sp,
                            color = InkMid,
                        )
                    }
                    if (d.qrText.isNotBlank()) {
                        val qrBmp = remember(d.qrText) { makeQrBitmap(d.qrText) }
                        if (qrBmp != null) {
                            Text("电子版二维码", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Image(
                                bitmap = qrBmp.asImageBitmap(),
                                contentDescription = "电子版二维码",
                                modifier = Modifier
                                    .size(160.dp)
                                    .background(Color.White)
                                    .align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderServiceSection(
    client: LibraryClient,
    webVpn: WebVpnManager,
    defaultAccount: String,
    opacLoggedIn: Boolean,
    onOpacLoginChanged: (Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var studentNo by remember { mutableStateOf(webVpn.savedAccount(defaultAccount)) }
    var password by remember { mutableStateOf(webVpn.savedPassword()) }
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf<ReaderSnapshot?>(null) }

    fun loadReader() {
        loading = true
        errMsg = null
        scope.launch {
            when (val r = client.fetchReaderSnapshot(autoReloginIfSaved = true)) {
                is LibResult.Ok -> {
                    snapshot = r.data
                    onOpacLoginChanged(true)
                }
                is LibResult.NeedLogin -> {
                    errMsg = r.message
                    onOpacLoginChanged(false)
                }
                is LibResult.Fail -> errMsg = r.message
            }
            loading = false
        }
    }

    // 若已存统一认证账密，首次进入自动静默登录加载借阅信息
    LaunchedEffect(opacLoggedIn) {
        if (opacLoggedIn && snapshot == null) {
            loadReader()
        } else if (!opacLoggedIn && webVpn.hasCredentials(defaultAccount) && snapshot == null) {
            loading = true
            when (val r = client.loginOpacWithSavedAuth(defaultAccount)) {
                is LibResult.Ok -> {
                    onOpacLoginChanged(true)
                    loadReader()
                }
                else -> loading = false
            }
        }
    }

    if (!opacLoggedIn) {
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.PersonOutline, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
                Text("读者服务登录（统一身份认证）", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark)
            }
            Text("登录后将加密保存在本机，后续查阅在借图书、到期提醒、违约记录以及 WebVPN 会自动复用。", fontSize = 12.sp, color = InkGray)
            OutlinedTextField(value = studentNo, onValueChange = { studentNo = it }, label = { Text("学号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("统一身份认证密码") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            errMsg?.let { Text(it, color = Color(0xFFB45309), fontSize = 12.sp) }
            Button(
                onClick = {
                    loading = true
                    errMsg = null
                    scope.launch {
                        when (val r = client.loginOpacCas(studentNo, password)) {
                            is LibResult.Ok -> {
                                webVpn.saveCredentials(studentNo, password)
                                onOpacLoginChanged(true)
                                loadReader()
                            }
                            is LibResult.NeedLogin -> errMsg = r.message
                            is LibResult.Fail -> errMsg = r.message
                        }
                        loading = false
                    }
                },
                enabled = !loading && studentNo.isNotBlank() && password.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (loading) "登录中…" else "登录并保存凭据") }
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("我的借阅", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark, modifier = Modifier.weight(1f))
            IconButton(onClick = { loadReader() }, enabled = !loading) { Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid) }
            TextButton(onClick = {
                client.logoutOpac()
                snapshot = null
                onOpacLoginChanged(false)
            }) { Text("退出", color = DangerFg) }
        }
        errMsg?.let { Text(it, color = Color(0xFFB45309), fontSize = 12.sp) }
        if (loading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = BrandGreen)
        }
        snapshot?.let { snap ->
            if (snap.info.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().appleGlassCard(16.dp, bgColor = CardWhite).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    snap.info.forEach { (k, v) -> Text("$k：$v", fontSize = 12.5.sp, color = InkMid) }
                }
            }
            if (snap.expiring.isNotEmpty()) {
                SettingsSection("即将到期（${snap.expiring.size}）") {
                    snap.expiring.forEach { l ->
                        Text("${l.title} · 应还：${l.dueDate}", fontSize = 12.5.sp, color = DangerFg, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            SettingsSection("当前在借（${snap.loans.size}）") {
                if (snap.loans.isEmpty()) {
                    Text("当前没有在借图书", fontSize = 12.5.sp, color = InkGray, modifier = Modifier.padding(14.dp))
                } else {
                    snap.loans.forEachIndexed { idx, l ->
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(l.title, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, color = InkDark)
                            Text("借出：${l.loanDate} · 应还：${l.dueDate} · 索书号：${l.callNo}", fontSize = 11.5.sp, color = InkMid)
                        }
                        if (idx != snap.loans.lastIndex) SettingsDivider()
                    }
                }
            }
            if (snap.violations.isNotEmpty()) {
                SettingsSection("违约 / 罚款记录（${snap.violations.size}）") {
                    snap.violations.forEach { v ->
                        Text("${v.title} · ${v.amount}元 · ${v.status} (${v.date})", fontSize = 12.sp, color = Color(0xFFB45309), modifier = Modifier.padding(12.dp))
                    }
                }
            }
            if (snap.history.isNotEmpty()) {
                SettingsSection("历史借阅（最近 ${snap.history.take(10).size} 条）") {
                    snap.history.take(10).forEachIndexed { idx, l ->
                        Text("${l.title}（${l.loanDate} → ${l.returnDate}）", fontSize = 12.sp, color = InkMid, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp))
                        if (idx != minOf(9, snap.history.lastIndex)) SettingsDivider()
                    }
                }
            }
            if (snap.rules.isNotEmpty()) {
                SettingsSection("适用借阅规则") {
                    snap.rules.forEach { r ->
                        Text("${r.name}：最多 ${r.limitCount} 册，期限 ${r.lendDay} 天", fontSize = 12.sp, color = InkGray, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

// ===================================== 4. 研讨间 =====================================

@Composable
private fun StudyRoomsTab(client: LibraryClient) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var roomStat by remember { mutableStateOf<WsRoomStat?>(null) }
    var rooms by remember { mutableStateOf<List<WsRoom>>(emptyList()) }

    fun load() {
        loading = true
        errMsg = null
        scope.launch {
            when (val r = client.fetchRooms()) {
                is LibResult.Ok -> {
                    roomStat = r.data.first
                    rooms = r.data.second
                }
                is LibResult.NeedLogin -> errMsg = r.message
                is LibResult.Fail -> errMsg = r.message
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.MeetingRoom, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
                Text("研讨间概览", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            }
            IconButton(onClick = { load() }, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                else Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid)
            }
        }
        roomStat?.let { st ->
            Text("全馆研讨间共 ${st.all} 间 · 今日已被预约 ${st.booking} 间", fontSize = 12.5.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
        }
        errMsg?.let { Text(it, fontSize = 12.sp, color = DangerFg) }
    }

    if (rooms.isNotEmpty()) {
        SettingsSection("研讨间列表") {
            rooms.forEachIndexed { idx, room ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(room.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        listOf(room.building, room.layer, room.specText).filter { it.isNotBlank() }.joinToString(" · "),
                        fontSize = 12.sp,
                        color = InkMid,
                    )
                    if (room.usedByDept.isNotBlank()) {
                        Text("当前使用单位：${room.usedByDept}", fontSize = 11.5.sp, color = InkGray)
                    }
                }
                if (idx != rooms.lastIndex) SettingsDivider()
            }
        }
    }
}

// ===================================== 共用组件与弹窗 =====================================

@Composable
private fun PillChoice(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) BrandGreen else BrandGreenSoft.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else BrandGreen,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WsLoginDialog(
    client: LibraryClient,
    webVpn: WebVpnManager,
    defaultAccount: String,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(webVpn.savedAccount(defaultAccount)) }
    var password by remember { mutableStateOf(webVpn.savedPassword()) }
    var code by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf<WsCaptcha?>(null) }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }

    fun loadCaptcha() {
        scope.launch {
            when (val r = client.fetchWsCaptcha()) {
                is LibResult.Ok -> { captcha = r.data; err = null }
                is LibResult.NeedLogin -> err = r.message
                is LibResult.Fail -> err = r.message
            }
        }
    }

    LaunchedEffect(Unit) { loadCaptcha() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = { Text("统一身份认证 · 登录约座", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("使用学校统一身份认证学号和密码，登录成功将加密保存在本机，后续与 WebVPN 共享无需重复输入。", fontSize = 12.sp, color = InkGray)
                OutlinedTextField(value = account, onValueChange = { account = it }, label = { Text("学号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("统一身份认证密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("算式结果") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    val bmp = remember(captcha?.imageBase64) {
                        captcha?.imageBase64?.let { raw ->
                            runCatching {
                                val bytes = Base64.decode(raw.substringAfter("base64,", raw), Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }.getOrNull()
                        }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "验证码",
                            modifier = Modifier
                                .size(width = 96.dp, height = 40.dp)
                                .clickable { loadCaptcha() },
                        )
                    } else {
                        TextButton(onClick = { loadCaptcha() }) { Text("换一张", color = BrandGreen) }
                    }
                }
                err?.let { Text(it, color = DangerFg, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                onClick = {
                    val uuid = captcha?.uuid ?: return@Button
                    busy = true
                    err = null
                    scope.launch {
                        when (val r = client.loginWs(account, password, code, uuid)) {
                            is LibResult.Ok -> onSuccess()
                            is LibResult.NeedLogin -> err = r.message
                            is LibResult.Fail -> {
                                err = r.message
                                loadCaptcha()
                            }
                        }
                        busy = false
                    }
                },
                enabled = !busy && account.isNotBlank() && password.isNotBlank() && code.isNotBlank() && captcha != null,
            ) { Text(if (busy) "登录中…" else "登录并保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = InkGray) } },
    )
}

@Composable
private fun AddAutoPlanDialog(
    regions: List<WsRegion>,
    onSave: (SeatAutoPlan) -> Unit,
    onDismiss: () -> Unit,
) {
    var label by remember { mutableStateOf("早自习抢座") }
    var weekday by remember { mutableIntStateOf(0) }
    var time by remember { mutableStateOf("07:45") }
    var duration by remember { mutableIntStateOf(2) }
    var regionIdText by remember { mutableStateOf(regions.firstOrNull { it.canBook }?.id?.toString().orEmpty()) }
    var selectedRegionName by remember { mutableStateOf(regions.firstOrNull { it.canBook }?.let { "${it.layerName}·${it.name}" }.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = { Text("添加定时预约计划", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("计划名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("触发时间（07:30-22:00）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (regions.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        regions.filter { it.canBook }.take(8).forEach { r ->
                            PillChoice(
                                text = "${r.layerName.takeLast(2)}·${r.name.take(4)}",
                                selected = regionIdText == r.id.toString(),
                            ) {
                                regionIdText = r.id.toString()
                                selectedRegionName = "${r.layerName}·${r.name}"
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = regionIdText,
                        onValueChange = { regionIdText = it.filter(Char::isDigit) },
                        label = { Text("区域 ID（先浏览一次选座页可自动带出）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "每天", 1 to "周一", 3 to "周三", 5 to "周五").forEach { (d, t) ->
                        PillChoice(t, selected = weekday == d) { weekday = d }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1, 2, 3, 4).forEach { h ->
                        PillChoice("${h}h", selected = duration == h) { duration = h }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                onClick = {
                    val rid = regionIdText.toIntOrNull() ?: return@Button
                    onSave(
                        SeatAutoPlan(
                            label = label.ifBlank { "定时抢座" },
                            weekday = weekday,
                            triggerTime = time.trim(),
                            regionId = rid,
                            regionName = selectedRegionName.ifBlank { "区域 $rid" },
                            durationHours = duration,
                        ),
                    )
                },
                enabled = regionIdText.toIntOrNull() != null && Regex("^\\d{2}:\\d{2}$").matches(time.trim()),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = InkGray) } },
    )
}

private fun makeQrBitmap(content: String, size: Int = 420): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
    Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { bmp ->
        for (x in 0 until size) {
            for (y in 0 until size) {
                bmp.setPixel(x, y, if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
            }
        }
    }
}.getOrNull()
