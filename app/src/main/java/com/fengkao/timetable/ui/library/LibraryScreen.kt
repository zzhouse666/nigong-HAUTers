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
import androidx.compose.material.icons.outlined.Download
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
import com.fengkao.timetable.data.library.WsDefaultTime
import com.fengkao.timetable.data.library.WsRegion
import com.fengkao.timetable.data.library.WsResolvedTimeRange
import com.fengkao.timetable.data.library.WsRoom
import com.fengkao.timetable.data.library.WsRoomStat
import com.fengkao.timetable.data.library.WsSeat
import com.fengkao.timetable.data.library.WsSeatRule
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    MY("我的约座"),
    BOOK_READER("查书借阅"),
    ROOM("研讨间"),
}

/**
 * 学习板块 · 河工大图书馆全套页面：
 * 1. 选座预约（默认首屏，莲花街图书馆、自定义默认时段、点击楼层跳转独立查空座页）
 * 2. 我的约座（防违约自动退座、定时预约助手、进行中预约与长图导出）
 * 3. 查书借阅（馆藏检索 + 借阅服务）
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
    var userPickedTab by rememberSaveable { mutableStateOf(false) }
    var autoLandingEvaluated by rememberSaveable { mutableStateOf(false) }
    var wsLoggedIn by remember { mutableStateOf(client.hasWsSession()) }
    var opacLoggedIn by remember { mutableStateOf(client.hasOpacSession()) }
    var autoConfig by remember { mutableStateOf(LibraryAutomation.loadConfig(context)) }
    var seatRule by remember { mutableStateOf(WsSeatRule()) }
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
                    r.data.first.forEach { LibraryAutomation.scheduleForBooking(context, it, client.serverTimeOffsetMs) }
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

    // 启动即同步规则与进行中预约：若存在当前时段内有效预约则默认直达「我的约座」，否则留在「选座预约」
    LaunchedEffect(Unit) {
        val ruleRes = client.fetchSeatRule()
        if (ruleRes is LibResult.Ok) {
            seatRule = ruleRes.data
        }
        if (client.hasWsSession()) {
            val validRes = client.validateWsSession()
            if (validRes is LibResult.NeedLogin || (validRes is LibResult.Ok && !validRes.data)) {
                wsLoggedIn = false
                activeSeats = emptyList()
                autoLandingEvaluated = true
            } else {
                when (val r = client.fetchMyBookings()) {
                    is LibResult.Ok -> {
                        activeSeats = r.data.first
                        r.data.first.forEach { LibraryAutomation.scheduleForBooking(context, it, client.serverTimeOffsetMs) }
                        if (!userPickedTab && !autoLandingEvaluated) {
                            val nowServer = client.serverNowMs()
                            val hasInWindow = r.data.first.any {
                                LibraryClient.isBookingInActiveWindow(it, nowServer, seatRule.signInAfterStartMin)
                            }
                            if (hasInWindow) tab = LibTab.MY
                        }
                    }
                    is LibResult.NeedLogin -> {
                        activeSeats = emptyList()
                        wsLoggedIn = false
                    }
                    is LibResult.Fail -> Unit
                }
                autoLandingEvaluated = true
            }
        } else {
            autoLandingEvaluated = true
        }
    }

    // 独立选座页预约成功或右上角账号变更后，同步刷新登录态与进行中预约
    LaunchedEffect(refreshTick) {
        if (refreshTick > 0) {
            val nowWs = client.hasWsSession()
            wsLoggedIn = nowWs
            opacLoggedIn = client.hasOpacSession()
            if (nowWs) {
                refreshActiveSeats()
            } else {
                activeSeats = emptyList()
            }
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
                        .clickable {
                            userPickedTab = true
                            tab = t
                        }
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
                onRegionsLoaded = { regionsCache = it },
                onOpenSeatResult = onOpenSeatResult,
            )
            LibTab.MY -> MyBookingAndAssistantTab(
                client = client,
                wsLoggedIn = wsLoggedIn,
                refreshTick = refreshTick,
                seatRule = seatRule,
                onWsLoginChanged = { loggedIn ->
                    wsLoggedIn = loggedIn
                    if (loggedIn) refreshActiveSeats() else activeSeats = emptyList()
                },
                onActiveSeatsSynced = { activeSeats = it },
                regions = regionsCache,
                config = autoConfig,
                onSaveConfig = { updated ->
                    autoConfig = updated
                    LibraryAutomation.saveConfig(context, updated, client.serverTimeOffsetMs)
                },
                onReloadConfig = {
                    autoConfig = LibraryAutomation.loadConfig(context)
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
    onRegionsLoaded: (List<WsRegion>) -> Unit,
    onOpenSeatResult: (LibrarySeatQueryRequest) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    var regions by remember { mutableStateOf<List<WsRegion>>(emptyList()) }
    var serverDefaultTime by remember { mutableStateOf<WsDefaultTime?>(null) }

    val totalAvail = remember(regions) { regions.filter { it.canBook }.sumOf { it.available } }
    val totalSeats = remember(regions) { regions.filter { it.canBook }.sumOf { it.total } }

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
                    val firstRegion = lotusRegions.firstOrNull()
                    if (firstRegion != null) {
                        val dtRes = client.fetchDefaultTime(firstRegion.id)
                        if (dtRes is LibResult.Ok) {
                            serverDefaultTime = dtRes.data
                        }
                    }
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

    // 莲花街图书馆实时空位汇总（先查空位，选中具体座位后再核对最新时段）
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.EventSeat, null, tint = BrandGreen, modifier = Modifier.size(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("莲花街图书馆 · 实时空位", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        when {
                            loading && regions.isEmpty() -> "正在检索全馆实时空位…"
                            regions.isEmpty() -> "暂无区域数据，请点击右侧刷新"
                            else -> "当前共剩 $totalAvail 席 / 共 $totalSeats 席"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = BrandGreen,
                    )
                }
            }
            IconButton(onClick = { loadStructure() }, enabled = !loading) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                else Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid)
            }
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
                            val regionRange = LibraryClient.resolveServerBookingRange(serverDefaultTime, r)
                            onOpenSeatResult(
                                LibrarySeatQueryRequest(
                                    region = r,
                                    dayOffset = 0,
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
    var activeRange by remember(request) {
        mutableStateOf(
            WsResolvedTimeRange(
                dateStr = request.dateStr,
                startDateTime = request.startDateTime,
                endDateTime = request.endDateTime,
                startHHmm = request.startHHmm,
                endHHmm = request.endHHmm,
                closedToday = false,
            ),
        )
    }
    var loading by remember { mutableStateOf(true) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var seats by remember { mutableStateOf<List<WsSeat>>(emptyList()) }
    var onlyCan by remember { mutableStateOf(true) }
    var groupSize by remember { mutableIntStateOf(1) }
    var confirmSeat by remember { mutableStateOf<WsSeat?>(null) }
    var dialogTimeSyncing by remember { mutableStateOf(false) }
    var randomBookingBusy by remember { mutableStateOf(false) }
    var bookingBusy by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }

    fun loadSeats() {
        loading = true
        errMsg = null
        scope.launch {
            val dtRes = client.fetchDefaultTime(request.region.id)
            val latestRange = if (dtRes is LibResult.Ok) {
                LibraryClient.resolveServerBookingRange(dtRes.data, request.region).also { activeRange = it }
            } else {
                activeRange
            }
            when (val r = client.fetchSeats(request.region.id, latestRange.startDateTime, latestRange.endDateTime, onlyCan)) {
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

    LaunchedEffect(request.region.id, onlyCan) {
        loadSeats()
    }

    // 停留在区域选座页时，每 30 秒自动向服务器同步最新 +5 分钟可约开始时间
    LaunchedEffect(request.region.id) {
        while (true) {
            delay(30_000L)
            val dtRes = client.fetchDefaultTime(request.region.id)
            if (dtRes is LibResult.Ok) {
                activeRange = LibraryClient.resolveServerBookingRange(dtRes.data, request.region)
            }
        }
    }

    // 点选空位弹出确认窗时，立即向服务器核对最新可约时段
    LaunchedEffect(confirmSeat?.id) {
        if (confirmSeat == null) return@LaunchedEffect
        dialogTimeSyncing = true
        val dtRes = client.fetchDefaultTime(request.region.id)
        if (dtRes is LibResult.Ok) {
            activeRange = LibraryClient.resolveServerBookingRange(dtRes.data, request.region)
        }
        dialogTimeSyncing = false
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
                    "当前可约时段：${activeRange.dateStr} ${activeRange.startHHmm}–${activeRange.endHHmm} · 可约 $openCount 席",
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
                        val dtRes = client.fetchDefaultTime(request.region.id)
                        val latestRange = if (dtRes is LibResult.Ok) {
                            LibraryClient.resolveServerBookingRange(dtRes.data, request.region).also { activeRange = it }
                        } else {
                            activeRange
                        }
                        when (val res = client.randomSeat(request.region.id, latestRange.startDateTime, latestRange.endDateTime, request.region.layerId)) {
                            is LibResult.Ok -> {
                                Toast.makeText(context, res.data, Toast.LENGTH_LONG).show()
                                val my = client.fetchMyBookings()
                                if (my is LibResult.Ok) {
                                    my.data.first.firstOrNull()?.let { LibraryAutomation.scheduleForBooking(context, it, client.serverTimeOffsetMs) }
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
            Text("当前暂无可约空位，可切换「全部座位」或稍后刷新", fontSize = 13.sp, color = InkGray)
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
                val timeLine = if (dialogTimeSyncing) {
                    "${activeRange.startDateTime.take(16)} → ${activeRange.endHHmm}（核对中…）"
                } else {
                    "${activeRange.startDateTime.take(16)} → ${activeRange.endHHmm}"
                }
                Text("${seat.name}\n时段：$timeLine")
            },
            confirmButton = {
                Button(
                    enabled = !bookingBusy && !dialogTimeSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    onClick = {
                        bookingBusy = true
                        scope.launch {
                            val dtRes = client.fetchDefaultTime(request.region.id)
                            val latestRange = if (dtRes is LibResult.Ok) {
                                LibraryClient.resolveServerBookingRange(dtRes.data, request.region).also { activeRange = it }
                            } else {
                                activeRange
                            }
                            when (val r = client.bookSeat(seat.id, latestRange.startDateTime, latestRange.endDateTime)) {
                                is LibResult.Ok -> {
                                    Toast.makeText(context, r.data, Toast.LENGTH_SHORT).show()
                                    confirmSeat = null
                                    val my = client.fetchMyBookings()
                                    if (my is LibResult.Ok) {
                                        my.data.first.firstOrNull()?.let { LibraryAutomation.scheduleForBooking(context, it, client.serverTimeOffsetMs) }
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

// ===================================== 2. 我的约座（记录过滤、状态操作与长图导出） =====================================

@Composable
private fun MyBookingAndAssistantTab(
    client: LibraryClient,
    wsLoggedIn: Boolean,
    refreshTick: Int,
    seatRule: WsSeatRule,
    onWsLoginChanged: (Boolean) -> Unit,
    onActiveSeatsSynced: (List<WsBooking>) -> Unit,
    regions: List<WsRegion>,
    config: LibraryAutoConfig,
    onSaveConfig: (LibraryAutoConfig) -> Unit,
    onReloadConfig: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeSeats by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var historySeats by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var roomBookings by remember { mutableStateOf<List<WsBooking>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var exportBusy by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<WsBooking?>(null) }
    var cancelBusy by remember { mutableStateOf(false) }
    var showAddPlan by remember { mutableStateOf(false) }
    var editingPlan by remember { mutableStateOf<SeatAutoPlan?>(null) }
    var expandAntiViolation by rememberSaveable { mutableStateOf(false) }
    var expandAutoBook by rememberSaveable { mutableStateOf(false) }
    var showBgPermGuide by remember { mutableStateOf(false) }
    var bgPermDontAskAgain by remember { mutableStateOf(false) }
    var serverNowMs by remember { mutableLongStateOf(client.serverNowMs()) }

    val visibleActive = remember(activeSeats) { activeSeats.filterNot { it.isUserCancelled } }
    val visibleHistory = remember(historySeats) { historySeats.filterNot { it.isUserCancelled } }
    val visibleRooms = remember(roomBookings) { roomBookings.filterNot { it.isUserCancelled } }

    LaunchedEffect(visibleActive) {
        serverNowMs = client.serverNowMs()
        while (visibleActive.isNotEmpty()) {
            delay(1000L)
            serverNowMs = client.serverNowMs()
        }
    }

    fun loadMy() {
        onReloadConfig()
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
                    serverNowMs = client.serverNowMs()
                    r.data.first.forEach { LibraryAutomation.scheduleForBooking(context, it, client.serverTimeOffsetMs) }
                }
                is LibResult.NeedLogin -> {
                    errMsg = r.message
                    onActiveSeatsSynced(emptyList())
                    onWsLoginChanged(false)
                }
                is LibResult.Fail -> errMsg = r.message
            }
            onReloadConfig()
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        onReloadConfig()
    }

    LaunchedEffect(wsLoggedIn, refreshTick) {
        if (wsLoggedIn) {
            loadMy()
        } else {
            activeSeats = emptyList()
            historySeats = emptyList()
            roomBookings = emptyList()
        }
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
                    "开始/结束提前 ${config.remindBeforeStartMin} 分 · 自动退座 ${LibraryAutomation.formatAutoCancelLabel(config.autoCancelBeforeSec)}",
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
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(0 to "关闭", 60 to "开始前1分钟", 30 to "开始前30秒", 15 to "开始前15秒").forEach { (sec, label) ->
                        PillChoice(label, selected = config.autoCancelBeforeSec == sec) {
                            onSaveConfig(config.copy(autoCancelBeforeSec = sec))
                            LibraryAutomation.rescheduleBookings(context, activeSeats, client.serverTimeOffsetMs)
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
                Text("定时预约助手（07:00起可约）", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                Text(
                    if (config.plans.isEmpty()) "点击展开添加定时自动选座计划" else "已配置 ${config.plans.size} 条计划",
                    fontSize = 11.5.sp,
                    color = InkGray,
                )
            }
            TextButton(onClick = { editingPlan = null; showAddPlan = true }) {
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
                    Text("设置期望学习开始时间后，系统将提前 5 分钟（每日 07:00 起）自动开抢并约至 22:00，同时自动联动防违约退座。", fontSize = 12.sp, color = InkGray)
                } else {
                    config.plans.forEach { p ->
                        val triggerHHmm = LibraryAutomation.triggerTimeOf(p.targetStartTime)
                        val repeatText = LibraryAutomation.formatRepeatLabel(p.repeatWeekdays)
                        val targetModeText = if (p.preferredSeatName.isNotBlank()) "（优先 ${p.preferredSeatName}）" else "（同区随机）"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        editingPlan = p
                                        showAddPlan = true
                                    }
                                    .padding(vertical = 3.dp, horizontal = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    "${p.label} · $repeatText ${p.targetStartTime}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = InkDark,
                                )
                                Text(
                                    "$triggerHHmm 开抢 → 约至 22:00 · ${p.regionName}$targetModeText",
                                    fontSize = 11.sp,
                                    color = InkGray,
                                )
                                if (p.lastRunResult.isNotBlank()) {
                                    Text(
                                        "上次 ${p.lastRunAt}：${p.lastRunResult}",
                                        fontSize = 11.sp,
                                        color = if (p.lastRunResult.startsWith("已约到")) BrandGreen else InkMid,
                                    )
                                }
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

    // ---- 2. 我的约座（记录过滤、状态动态按钮与存长图） ----
    if (!wsLoggedIn) {
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("智慧空间尚未登录", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark)
            Text("请点击图书馆页面右上角账号管理图标，或前往「我的 → 图书馆账号」完成登录，即可查看约座记录并管理座位。", fontSize = 12.5.sp, color = InkGray)
        }
    } else {
        val allToExport = remember(visibleActive, visibleHistory) {
            (visibleActive + visibleHistory).distinctBy { "${it.id}_${it.start}_${it.what}" }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
        ) {
            Text(
                "进行中的预约（${visibleActive.size}）",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = InkDark,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(10.dp))
                    .background(BrandGreenSoft)
                    .clickable(enabled = !exportBusy && allToExport.isNotEmpty()) {
                        exportBusy = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                val bmp = LibraryBookingImageExporter.renderBitmap(allToExport, visibleActive.size)
                                val saved = LibraryBookingImageExporter.saveToGallery(context, bmp)
                                bmp.recycle()
                                saved
                            }
                            Toast.makeText(
                                context,
                                if (ok) "已保存约座长图至相册 Pictures/泥工" else "保存长图失败，请重试",
                                Toast.LENGTH_SHORT,
                            ).show()
                            exportBusy = false
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (exportBusy) {
                        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 1.8.dp, color = BrandGreen)
                    } else {
                        Icon(Icons.Outlined.Download, null, tint = BrandGreen, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        if (exportBusy) "生成中…" else "存长图",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (allToExport.isNotEmpty()) BrandGreen else InkGray,
                    )
                }
            }
            IconButton(
                onClick = { loadMy() },
                enabled = !loading,
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                } else {
                    Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid)
                }
            }
        }
        errMsg?.let { Text(it, color = DangerFg, fontSize = 12.sp) }

        if (visibleActive.isEmpty()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                    .padding(18.dp),
            ) {
                Text("当前暂无进行中的座位预约，快去「选座预约」挑一个吧。", fontSize = 13.sp, color = InkGray)
            }
        } else {
            visibleActive.forEach { b ->
                val st = b.status.trim()
                val signCountdownHint = remember(b.start, st, seatRule.signInAfterStartMin, serverNowMs) {
                    if (st != "1") null
                    else {
                        val startMs = LibraryAutomation.parseTimeMs(b.start) ?: return@remember null
                        val signDeadlineMs = startMs + seatRule.signInAfterStartMin * 60_000L
                        val deadlineHHmm = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(signDeadlineMs))
                        when {
                            serverNowMs < startMs -> {
                                val remainStart = formatCountdownSec((startMs - serverNowMs) / 1000L)
                                val remainDead = formatCountdownSec((signDeadlineMs - serverNowMs) / 1000L)
                                "签到倒计时：$remainDead（距开始 $remainStart）"
                            }
                            serverNowMs < signDeadlineMs -> {
                                val remainDead = formatCountdownSec((signDeadlineMs - serverNowMs) / 1000L)
                                "签到倒计时：$remainDead（截止 $deadlineHHmm）"
                            }
                            else -> "已超过签到截止时间（$deadlineHHmm）"
                        }
                    }
                }
                val autoCancelPlanHint = remember(b.start, b.status, config.autoCancelBeforeSec, serverNowMs) {
                    if (st != "1") null
                    else {
                        val triggerMs = LibraryAutomation.plannedAutoCancelMs(config, b, serverNowMs)
                        if (triggerMs != null) {
                            "预计 ${SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(triggerMs))} 未签自动退座"
                        } else null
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
                        Text(
                            b.what.ifBlank { "未知座位" },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = InkDark,
                            modifier = Modifier.weight(1f),
                        )
                        if (b.statusText.isNotBlank()) {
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
                    }
                    Text(
                        b.timeRangeText.ifBlank { "预约时段未知" },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Normal,
                        color = InkMid,
                    )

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

                    when (st) {
                        "1" -> {
                            signCountdownHint?.let {
                                Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFB45309))
                            }
                            Text(
                                if (autoCancelPlanHint != null) "入馆刷脸自动签到 · $autoCancelPlanHint" else "入馆刷脸自动签到",
                                fontSize = 11.5.sp,
                                color = InkGray,
                            )
                            OutlinedButton(
                                onClick = { cancelTarget = b },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp),
                            ) {
                                Text("取消预约", fontSize = 12.5.sp, color = DangerFg)
                            }
                        }
                        "2", "4", "1000" -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { execAction { client.leaveShortSeat(b.id) } },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 8.dp),
                                ) { Text("暂离", fontSize = 12.5.sp) }
                                OutlinedButton(
                                    onClick = { execAction { client.signOffSeat(b.id) } },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 8.dp),
                                ) { Text("签退", fontSize = 12.5.sp, color = DangerFg) }
                            }
                        }
                        "3" -> {
                            OutlinedButton(
                                onClick = { execAction { client.leaveBackSeat(b.id) } },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(vertical = 8.dp),
                            ) { Text("回座", fontSize = 12.5.sp, color = BrandGreen) }
                        }
                    }
                }
            }
        }

        if (visibleRooms.isNotEmpty()) {
            SettingsSection("我的研讨间预约（${visibleRooms.size}）") {
                visibleRooms.forEachIndexed { idx, rb ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(rb.what.ifBlank { "研讨间预约" }, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = InkDark)
                            Text(rb.timeRangeText, fontSize = 11.5.sp, fontWeight = FontWeight.Normal, color = InkGray)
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
                    if (idx != visibleRooms.lastIndex) SettingsDivider()
                }
            }
        }

        if (visibleHistory.isNotEmpty()) {
            SettingsSection("历史预约（${visibleHistory.size}）") {
                visibleHistory.forEachIndexed { idx, h ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(h.what.ifBlank { "未知座位" }, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = InkDark)
                            Text(h.timeRangeText.ifBlank { "预约时段未知" }, fontSize = 11.5.sp, fontWeight = FontWeight.Normal, color = InkGray)
                        }
                        if (h.statusText.isNotBlank()) {
                            Text(h.statusText, fontSize = 11.5.sp, color = InkMid)
                        }
                    }
                    if (idx != visibleHistory.lastIndex) SettingsDivider()
                }
            }
        }
    }

    cancelTarget?.let { b ->
        AlertDialog(
            onDismissRequest = { if (!cancelBusy) cancelTarget = null },
            containerColor = CardWhite,
            title = { Text("确认取消预约", fontWeight = FontWeight.Bold) },
            text = { Text("${b.what}\n${b.timeRangeText}\n\n确认取消当前座位预约吗？") },
            confirmButton = {
                Button(
                    enabled = !cancelBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = DangerFg, contentColor = Color.White),
                    onClick = {
                        cancelBusy = true
                        scope.launch {
                            when (val r = client.cancelSeat(b.id)) {
                                is LibResult.Ok -> {
                                    Toast.makeText(context, r.data, Toast.LENGTH_SHORT).show()
                                    cancelTarget = null
                                    loadMy()
                                }
                                is LibResult.NeedLogin -> {
                                    cancelTarget = null
                                    onWsLoginChanged(false)
                                }
                                is LibResult.Fail -> Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                            }
                            cancelBusy = false
                        }
                    },
                ) { Text(if (cancelBusy) "取消中…" else "确认取消") }
            },
            dismissButton = {
                TextButton(enabled = !cancelBusy, onClick = { cancelTarget = null }) { Text("保留", color = InkGray) }
            },
        )
    }
    if (showAddPlan) {
        AddAutoPlanDialog(
            client = client,
            initialRegions = regions,
            initialPlan = editingPlan,
            onSave = { plan ->
                showAddPlan = false
                val targetEdit = editingPlan
                editingPlan = null
                val nextPlans = if (targetEdit != null) {
                    config.plans.map { if (it.id == targetEdit.id) plan else it }
                } else {
                    config.plans + plan
                }
                onSaveConfig(config.copy(plans = nextPlans))
                if (BackgroundPermissionHelper.shouldAutoPrompt(context)) {
                    bgPermDontAskAgain = true
                    showBgPermGuide = true
                }
            },
            onDismiss = {
                showAddPlan = false
                editingPlan = null
            },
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
    var loading by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf<ReaderSnapshot?>(null) }
    var autoTried by rememberSaveable { mutableStateOf(false) }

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
        } else if (!opacLoggedIn) {
            snapshot = null
            if (!autoTried && webVpn.hasCredentials(defaultAccount)) {
                autoTried = true
                loading = true
                when (client.loginOpacWithSavedAuth(defaultAccount)) {
                    is LibResult.Ok -> {
                        onOpacLoginChanged(true)
                        loadReader()
                    }
                    else -> loading = false
                }
            }
        }
    }

    if (!opacLoggedIn) {
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.PersonOutline, null, tint = BrandGreen, modifier = Modifier.size(20.dp))
                Text("借阅服务尚未登录", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark)
            }
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
                    Text("正在尝试使用统一认证凭据自动登录…", fontSize = 12.sp, color = InkGray)
                }
            } else {
                Text(
                    "请点击图书馆页面右上角账号管理图标，或前往「我的 → 图书馆账号」完成借阅服务登录。",
                    fontSize = 12.5.sp,
                    color = InkGray,
                )
            }
            errMsg?.let { Text(it, color = Color(0xFFB45309), fontSize = 12.sp) }
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("我的借阅", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkDark, modifier = Modifier.weight(1f))
            IconButton(onClick = { loadReader() }, enabled = !loading) { Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid) }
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
    client: LibraryClient,
    initialRegions: List<WsRegion>,
    initialPlan: SeatAutoPlan? = null,
    onSave: (SeatAutoPlan) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var regions by remember { mutableStateOf(initialRegions) }
    var loadingRegions by remember { mutableStateOf(initialRegions.isEmpty()) }
    var regionErr by remember { mutableStateOf<String?>(null) }

    var label by remember { mutableStateOf(initialPlan?.label ?: "早自习抢座") }
    var targetTime by remember { mutableStateOf(initialPlan?.targetStartTime ?: "08:00") }
    var repeatWeekdays by remember {
        mutableStateOf(initialPlan?.repeatWeekdays ?: setOf(1, 2, 3, 4, 5, 6, 7))
    }

    var selectedRegionId by remember {
        mutableIntStateOf(
            initialPlan?.regionId?.takeIf { it > 0 }
                ?: initialRegions.firstOrNull { it.canBook }?.id
                ?: initialRegions.firstOrNull()?.id
                ?: 0,
        )
    }
    var selectedLayerName by remember {
        mutableStateOf(
            initialRegions.firstOrNull { it.id == selectedRegionId }?.layerName
                ?: initialRegions.firstOrNull()?.layerName.orEmpty(),
        )
    }

    var usePreferredSeat by remember { mutableStateOf((initialPlan?.preferredSeatId ?: 0) > 0) }
    var preferredSeatId by remember { mutableIntStateOf(initialPlan?.preferredSeatId ?: 0) }
    var preferredSeatName by remember { mutableStateOf(initialPlan?.preferredSeatName.orEmpty()) }
    var seatsLoading by remember { mutableStateOf(false) }
    var seatsErr by remember { mutableStateOf<String?>(null) }
    var regionSeats by remember { mutableStateOf<List<WsSeat>>(emptyList()) }
    var selectedTableNo by remember { mutableStateOf("") }

    fun loadRegions() {
        loadingRegions = true
        regionErr = null
        scope.launch {
            when (val r = client.fetchSeatStructure()) {
                is LibResult.Ok -> {
                    val lotus = r.data.first.firstOrNull { it.name.contains("莲花街") || it.id == 1 }
                    val lotusRegions = r.data.second.filter { lotus == null || it.buildingId == lotus.id }
                    regions = lotusRegions
                    val matched = lotusRegions.firstOrNull { it.id == selectedRegionId }
                        ?: lotusRegions.firstOrNull { it.canBook }
                        ?: lotusRegions.firstOrNull()
                    if (matched != null) {
                        selectedRegionId = matched.id
                        selectedLayerName = matched.layerName
                    }
                }
                is LibResult.NeedLogin -> regionErr = r.message
                is LibResult.Fail -> regionErr = r.message
            }
            loadingRegions = false
        }
    }

    LaunchedEffect(Unit) {
        if (regions.isEmpty()) loadRegions()
    }

    val layerNames = remember(regions) {
        regions.map { it.layerName }.filter { it.isNotBlank() }.distinct()
    }
    val regionsInLayer = remember(regions, selectedLayerName) {
        if (selectedLayerName.isBlank()) regions else regions.filter { it.layerName == selectedLayerName }
    }
    val selectedRegion = remember(regions, selectedRegionId) {
        regions.firstOrNull { it.id == selectedRegionId }
    }

    fun loadRegionSeats(region: WsRegion) {
        seatsLoading = true
        seatsErr = null
        scope.launch {
            val dtRes = client.fetchDefaultTime(region.id)
            val range = LibraryClient.resolveServerBookingRange((dtRes as? LibResult.Ok)?.data, region)
            when (val r = client.fetchSeats(region.id, range.startDateTime, range.endDateTime, onlyCan = false)) {
                is LibResult.Ok -> {
                    regionSeats = r.data
                    val curSeat = r.data.firstOrNull { it.id == preferredSeatId }
                    if (curSeat != null) {
                        selectedTableNo = curSeat.tableNo
                    } else {
                        val firstTable = r.data.map { it.tableNo }.firstOrNull { it.isNotBlank() }.orEmpty()
                        selectedTableNo = firstTable
                    }
                }
                is LibResult.NeedLogin -> seatsErr = r.message
                is LibResult.Fail -> seatsErr = r.message
            }
            seatsLoading = false
        }
    }

    LaunchedEffect(usePreferredSeat, selectedRegion?.id) {
        val reg = selectedRegion
        if (usePreferredSeat && reg != null) {
            loadRegionSeats(reg)
        }
    }

    val timeValid = remember(targetTime) { LibraryAutomation.isValidTargetStartTime(targetTime) }
    val triggerPreview = remember(targetTime, timeValid) {
        if (timeValid) LibraryAutomation.triggerTimeOf(targetTime) else ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                if (initialPlan == null) "添加定时预约计划" else "编辑定时预约计划",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("计划名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = targetTime,
                    onValueChange = { targetTime = it.take(5) },
                    label = { Text("期望开始时间（07:05–21:55）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (timeValid) {
                        "将于 $triggerPreview 自动开抢，约 ${targetTime.trim()}–22:00"
                    } else {
                        "请按 HH:mm 填写 07:05 至 21:55 之间的开始时间（对应 07:00 起开抢）"
                    },
                    fontSize = 11.5.sp,
                    color = if (timeValid) BrandGreen else DangerFg,
                )

                Text("重复周期：", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkMid)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PillChoice("仅一次", selected = repeatWeekdays.isEmpty()) { repeatWeekdays = emptySet() }
                    PillChoice("每天", selected = repeatWeekdays.size == 7) { repeatWeekdays = (1..7).toSet() }
                    PillChoice("工作日", selected = repeatWeekdays == setOf(1, 2, 3, 4, 5)) {
                        repeatWeekdays = setOf(1, 2, 3, 4, 5)
                    }
                    PillChoice("周末", selected = repeatWeekdays == setOf(6, 7)) {
                        repeatWeekdays = setOf(6, 7)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { w ->
                        val dayChar = "一二三四五六日"[w - 1].toString()
                        PillChoice(
                            text = dayChar,
                            selected = w in repeatWeekdays,
                            modifier = Modifier.weight(1f),
                        ) {
                            repeatWeekdays = if (w in repeatWeekdays) repeatWeekdays - w else repeatWeekdays + w
                        }
                    }
                }

                Text("选择楼层与区域：", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkMid)
                if (loadingRegions) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
                        Text("正在加载莲花街图书馆全部楼层与区域…", fontSize = 12.sp, color = InkGray)
                    }
                } else if (regionErr != null && regions.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(regionErr ?: "加载失败", fontSize = 12.sp, color = DangerFg, modifier = Modifier.weight(1f))
                        TextButton(onClick = { loadRegions() }) { Text("重试", color = BrandGreen) }
                    }
                } else {
                    if (layerNames.isNotEmpty()) {
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            layerNames.forEach { layer ->
                                PillChoice(
                                    text = layer.removePrefix("莲花街图书馆"),
                                    selected = selectedLayerName == layer,
                                ) {
                                    selectedLayerName = layer
                                    val firstInLayer = regions.firstOrNull { it.layerName == layer && it.canBook }
                                        ?: regions.firstOrNull { it.layerName == layer }
                                    if (firstInLayer != null && firstInLayer.id != selectedRegionId) {
                                        selectedRegionId = firstInLayer.id
                                        preferredSeatId = 0
                                        preferredSeatName = ""
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        regionsInLayer.forEach { r ->
                            PillChoice(
                                text = r.name,
                                selected = selectedRegionId == r.id,
                            ) {
                                if (selectedRegionId != r.id) {
                                    selectedRegionId = r.id
                                    preferredSeatId = 0
                                    preferredSeatName = ""
                                }
                            }
                        }
                    }
                }

                Text("选座方式：", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = InkMid)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillChoice("同区随机", selected = !usePreferredSeat) {
                        usePreferredSeat = false
                        preferredSeatId = 0
                        preferredSeatName = ""
                    }
                    PillChoice("优先具体座位（被占自动随机）", selected = usePreferredSeat) {
                        usePreferredSeat = true
                    }
                }

                if (usePreferredSeat && selectedRegion != null) {
                    if (seatsLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
                            Text("正在加载该区域全部座位…", fontSize = 12.sp, color = InkGray)
                        }
                    } else if (seatsErr != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(seatsErr ?: "座位加载失败", fontSize = 12.sp, color = DangerFg, modifier = Modifier.weight(1f))
                            TextButton(onClick = { loadRegionSeats(selectedRegion) }) { Text("重试", color = BrandGreen) }
                        }
                    } else if (regionSeats.isNotEmpty()) {
                        val tableGroups = remember(regionSeats) {
                            regionSeats.filter { it.tableNo.isNotBlank() }
                                .groupBy { it.tableNo }
                                .entries
                                .sortedBy { it.value.firstOrNull()?.tableSortOrder ?: Int.MAX_VALUE }
                        }
                        if (tableGroups.isNotEmpty()) {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                tableGroups.forEach { (tableNo, _) ->
                                    PillChoice(tableNo, selected = selectedTableNo == tableNo) {
                                        selectedTableNo = tableNo
                                    }
                                }
                            }
                            val seatsInTable = remember(tableGroups, selectedTableNo) {
                                tableGroups.firstOrNull { it.key == selectedTableNo }?.value
                                    ?.sortedBy { it.seatLetter.ifBlank { it.name } }
                                    .orEmpty()
                            }
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                seatsInTable.forEach { seat ->
                                    PillChoice(seat.seatChipText, selected = preferredSeatId == seat.id) {
                                        preferredSeatId = seat.id
                                        preferredSeatName = "${selectedTableNo} ${seat.seatChipText}"
                                    }
                                }
                            }
                        } else {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                regionSeats.forEach { seat ->
                                    PillChoice(seat.displayLabel, selected = preferredSeatId == seat.id) {
                                        preferredSeatId = seat.id
                                        preferredSeatName = seat.displayLabel
                                    }
                                }
                            }
                        }
                        Text(
                            if (preferredSeatId > 0) "已选优先座位：$preferredSeatName（到点优先抢此座，被占自动同区随机）"
                            else "请先点击上方桌号与具体座号",
                            fontSize = 11.5.sp,
                            color = if (preferredSeatId > 0) BrandGreen else InkGray,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                onClick = {
                    val region = selectedRegion ?: return@Button
                    val fullRegionName = listOf(region.layerName, region.name)
                        .filter { it.isNotBlank() }
                        .joinToString("·")
                    onSave(
                        SeatAutoPlan(
                            id = initialPlan?.id ?: java.util.UUID.randomUUID().toString(),
                            enabled = initialPlan?.enabled ?: true,
                            label = label.ifBlank { "定时抢座" },
                            repeatWeekdays = repeatWeekdays,
                            targetStartTime = targetTime.trim(),
                            regionId = region.id,
                            layerId = region.layerId,
                            regionName = fullRegionName.ifBlank { "区域 ${region.id}" },
                            preferredSeatId = if (usePreferredSeat) preferredSeatId else 0,
                            preferredSeatName = if (usePreferredSeat) preferredSeatName else "",
                            lastRunAt = initialPlan?.lastRunAt.orEmpty(),
                            lastRunResult = initialPlan?.lastRunResult.orEmpty(),
                        ),
                    )
                },
                enabled = selectedRegion != null && timeValid && (!usePreferredSeat || preferredSeatId > 0),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = InkGray) } },
    )
}

private fun formatCountdownSec(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val sec = s % 60L
    return if (h > 0L) {
        String.format(Locale.CHINA, "%d小时%d分%02d秒", h, m, sec)
    } else {
        String.format(Locale.CHINA, "%d分%02d秒", m, sec)
    }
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

// ===================================== 图书馆账号统一管理入口 =====================================

@Composable
fun LibraryAccountManageDialog(
    defaultAccount: String = "",
    onStatusChanged: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = { Text("图书馆账号管理", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LibraryAccountManageContent(
                    defaultAccount = defaultAccount,
                    onStatusChanged = onStatusChanged,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", color = BrandGreen) }
        },
    )
}

@Composable
fun LibraryAccountManageContent(
    defaultAccount: String = "",
    onStatusChanged: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val client = remember(app) { app.container.library }
    val webVpn = remember(app) { app.container.webVpn }
    val scope = rememberCoroutineScope()

    var wsLoggedIn by remember { mutableStateOf(client.hasWsSession()) }
    var opacLoggedIn by remember { mutableStateOf(client.hasOpacSession()) }
    var showWsLogin by remember { mutableStateOf(false) }

    var account by remember { mutableStateOf(webVpn.savedAccount(defaultAccount)) }
    var password by remember { mutableStateOf(webVpn.savedPassword()) }
    var opacBusy by remember { mutableStateOf(false) }
    var opacErr by remember { mutableStateOf<String?>(null) }

    SettingsSection("智慧空间选座与研讨间") {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (wsLoggedIn) "已登录智慧空间" else "未登录智慧空间",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (wsLoggedIn) BrandGreen else InkDark,
                    )
                    Text("用于图书馆选座、暂离签退与研讨间预约", fontSize = 12.sp, color = InkGray)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { showWsLogin = true },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                ) { Text(if (wsLoggedIn) "切换 / 重新登录" else "统一认证登录", fontSize = 13.sp) }
                if (wsLoggedIn) {
                    OutlinedButton(
                        onClick = {
                            client.logoutWs()
                            wsLoggedIn = false
                            Toast.makeText(context, "已退出智慧空间账号", Toast.LENGTH_SHORT).show()
                            onStatusChanged()
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) { Text("退出登录", fontSize = 13.sp, color = DangerFg) }
                }
            }
        }
    }

    SettingsSection("图书馆借阅服务（OPAC）") {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        if (opacLoggedIn) "借阅服务已登录" else "借阅服务未登录",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (opacLoggedIn) BrandGreen else InkDark,
                    )
                    Text("与学校统一身份认证（WebVPN）共享加密凭据", fontSize = 12.sp, color = InkGray)
                }
            }
            if (opacLoggedIn) {
                OutlinedButton(
                    onClick = {
                        client.logoutOpac()
                        opacLoggedIn = false
                        Toast.makeText(context, "已退出借阅服务账号", Toast.LENGTH_SHORT).show()
                        onStatusChanged()
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("退出借阅服务", fontSize = 13.sp, color = DangerFg) }
            } else {
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it },
                    label = { Text("学号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("统一身份认证密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                opacErr?.let { Text(it, fontSize = 12.sp, color = DangerFg) }
                Button(
                    onClick = {
                        opacBusy = true
                        opacErr = null
                        scope.launch {
                            when (val r = client.loginOpacCas(account, password)) {
                                is LibResult.Ok -> {
                                    webVpn.saveCredentials(account, password)
                                    opacLoggedIn = true
                                    Toast.makeText(context, "借阅服务登录成功", Toast.LENGTH_SHORT).show()
                                    onStatusChanged()
                                }
                                is LibResult.NeedLogin -> opacErr = r.message
                                is LibResult.Fail -> opacErr = r.message
                            }
                            opacBusy = false
                        }
                    },
                    enabled = !opacBusy && account.isNotBlank() && password.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (opacBusy) "登录中…" else "登录并保存凭据", fontSize = 13.sp) }
            }
        }
    }

    SettingsHint("若已在「统一身份认证」保存过学号与密码，登录借阅服务时会自动同步保存。")

    if (showWsLogin) {
        WsLoginDialog(
            client = client,
            webVpn = webVpn,
            defaultAccount = defaultAccount,
            onSuccess = {
                showWsLogin = false
                wsLoggedIn = true
                Toast.makeText(context, "智慧空间登录成功", Toast.LENGTH_SHORT).show()
                onStatusChanged()
            },
            onDismiss = { showWsLogin = false },
        )
    }
}
