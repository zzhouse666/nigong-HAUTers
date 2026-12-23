package com.fengkao.timetable.ui.life

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SportsTennis
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import com.fengkao.timetable.data.life.SportsVenueClient
import com.fengkao.timetable.data.life.VenueBookingItem
import com.fengkao.timetable.data.life.VenuePresetItem
import com.fengkao.timetable.data.life.VenueReminderPlan
import com.fengkao.timetable.data.life.VenueReminderScheduler
import com.fengkao.timetable.data.life.VenueResult
import com.fengkao.timetable.data.life.VenueSchedule
import com.fengkao.timetable.data.life.VenueSlotRow
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 生活板块 · 体育场馆：
 * - 预设乒乓球馆 / 羽毛球馆，也支持粘贴超星分享链接识别其它场地
 * - 按今天 / 明天 / 后天查看各时段容量与实时余量（复用学习通登录态）
 * - 直接点击可预约时段弹出二次确认框，确认后才正式提交预约
 * - 每周放号提醒计划（本地最多 8 条，到点推送通知）
 */
@Composable
fun SportsVenueScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember(context) { SportsVenueClient(context) }

    var activeVenue by remember { mutableStateOf(SportsVenueClient.PRESETS.first()) }
    var dayOffset by remember { mutableIntStateOf(0) }
    var linkText by remember { mutableStateOf("") }
    var showLinkBox by remember { mutableStateOf(false) }

    var loading by remember { mutableStateOf(false) }
    var schedule by remember { mutableStateOf<VenueSchedule?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var pendingSlot by remember { mutableStateOf<VenueSlotRow?>(null) }
    var submitting by remember { mutableStateOf(false) }

    var myBookings by remember { mutableStateOf<List<VenueBookingItem>>(emptyList()) }
    var myLoading by remember { mutableStateOf(false) }
    var myError by remember { mutableStateOf<String?>(null) }
    var showHistoryBookings by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<VenueBookingItem?>(null) }
    var canceling by remember { mutableStateOf(false) }

    var plans by remember { mutableStateOf(VenueReminderScheduler.loadPlans(context)) }
    var showAddPlan by remember { mutableStateOf(false) }

    var hasXxSession by remember { mutableStateOf(client.hasXuexitongSession()) }
    var showInlineLogin by remember { mutableStateOf(!hasXxSession) }
    var xxPhone by remember { mutableStateOf(client.savedXuexitongPhone()) }
    var xxPwd by remember { mutableStateOf("") }
    var xxLoginBusy by remember { mutableStateOf(false) }
    var xxLoginErr by remember { mutableStateOf<String?>(null) }

    val selectedDateMs = remember(dayOffset) {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }.timeInMillis
    }
    val dayLabel = when (dayOffset) {
        0 -> "今天"
        1 -> "明天"
        2 -> "后天"
        else -> SportsVenueClient.dateOf(selectedDateMs)
    }

    fun reloadMyBookings() {
        myLoading = true
        myError = null
        scope.launch {
            when (val r = client.loadMyBookings(activeVenue)) {
                is VenueResult.Ok -> {
                    myBookings = r.value
                    myError = null
                }
                is VenueResult.Fail -> {
                    myError = r.message
                }
            }
            myLoading = false
        }
    }

    fun reload() {
        loading = true
        errorMsg = null
        scope.launch {
            when (val r = client.loadSchedule(activeVenue, selectedDateMs)) {
                is VenueResult.Ok -> {
                    schedule = r.value
                    errorMsg = null
                    hasXxSession = true
                    showInlineLogin = false
                }
                is VenueResult.Fail -> {
                    errorMsg = r.message
                    if (r.message.contains("登录") || r.message.contains("失效")) {
                        showInlineLogin = true
                    }
                }
            }
            loading = false
        }
    }

    LaunchedEffect(activeVenue.itemId, activeVenue.reserveId, dayOffset) {
        reload()
    }

    LaunchedEffect(activeVenue.reserveId, activeVenue.fidEnc) {
        if (hasXxSession) reloadMyBookings()
    }

    // 未登录学习通或登录态失效时，页内直接给出学习通账号直登卡片（不踢回「我的」页）
    if (showInlineLogin) {
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("登录学习通账号（与「学习」页共用）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                if (hasXxSession) {
                    TextButton(onClick = { showInlineLogin = false }) { Text("收起", fontSize = 12.sp) }
                }
            }
            Text("场馆预约属于超星学习通官方系统，登录后会自动保存并在过期时静默续期。", fontSize = 12.sp, color = InkGray)
            OutlinedTextField(
                value = xxPhone,
                onValueChange = { xxPhone = it },
                label = { Text("学习通手机号 / 账号") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = xxPwd,
                onValueChange = { xxPwd = it },
                label = { Text("学习通密码") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            xxLoginErr?.let { Text(it, fontSize = 12.sp, color = DangerFg) }
            Button(
                enabled = !xxLoginBusy && xxPhone.isNotBlank() && xxPwd.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    xxLoginBusy = true
                    xxLoginErr = null
                    scope.launch {
                        val res = client.loginXuexitong(xxPhone, xxPwd)
                        xxLoginBusy = false
                        res.onSuccess {
                            xxPwd = ""
                            hasXxSession = true
                            showInlineLogin = false
                            Toast.makeText(context, "学习通登录成功，正在刷新场馆…", Toast.LENGTH_SHORT).show()
                            reload()
                            reloadMyBookings()
                        }.onFailure { e ->
                            xxLoginErr = e.message ?: "登录失败"
                        }
                    }
                },
            ) {
                Text(if (xxLoginBusy) "登录中…" else "登录学习通并查询场馆")
            }
        }
    }

    // 场地选择卡片
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.SportsTennis, contentDescription = null, tint = BrandGreen, modifier = Modifier.size(20.dp))
                Text("选择场馆", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { showLinkBox = !showLinkBox }) {
                    Icon(Icons.Outlined.Link, contentDescription = "解析分享链接", tint = InkMid)
                }
                IconButton(onClick = { reload(); reloadMyBookings() }, enabled = !loading) {
                    if (loading) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新余量", tint = InkMid)
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SportsVenueClient.PRESETS.forEach { preset ->
                FilterChip(
                    selected = activeVenue.itemId == preset.itemId,
                    onClick = { activeVenue = preset },
                    label = { Text(preset.name) },
                )
            }
            if (SportsVenueClient.PRESETS.none { it.itemId == activeVenue.itemId }) {
                FilterChip(
                    selected = true,
                    onClick = {},
                    label = { Text(activeVenue.name) },
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "今天", 1 to "明天", 2 to "后天").forEach { (offset, label) ->
                FilterChip(
                    selected = dayOffset == offset,
                    onClick = { dayOffset = offset },
                    label = { Text(label) },
                )
            }
        }

        if (showLinkBox) {
            OutlinedTextField(
                value = linkText,
                onValueChange = { linkText = it },
                label = { Text("粘贴超星场馆分享链接") },
                placeholder = { Text("含 itemId=... 的预约页链接") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(
                    onClick = {
                        val parsed = SportsVenueClient.parseShareLink(linkText)
                        if (parsed == null) {
                            Toast.makeText(context, "未识别出场地号，请粘贴场馆预约页分享链接", Toast.LENGTH_SHORT).show()
                        } else {
                            activeVenue = VenuePresetItem(
                                name = "自定义场地 ${parsed.itemId}",
                                itemId = parsed.itemId,
                                reserveId = parsed.reserveId,
                                reserveIdEnc = parsed.reserveIdEnc,
                                fidEnc = parsed.fidEnc,
                            )
                            showLinkBox = false
                            if (parsed.date.isNotBlank()) {
                                val parsedDate = runCatching {
                                    SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(parsed.date)?.time
                                }.getOrNull()
                                if (parsedDate != null) {
                                    val today = Calendar.getInstance().apply {
                                        set(Calendar.HOUR_OF_DAY, 0)
                                        set(Calendar.MINUTE, 0)
                                        set(Calendar.SECOND, 0)
                                        set(Calendar.MILLISECOND, 0)
                                    }.timeInMillis
                                    val diff = ((parsedDate - today) / 86_400_000L).toInt()
                                    if (diff in 0..2) dayOffset = diff
                                }
                            }
                            Toast.makeText(context, "已切换到场地 ${parsed.itemId}", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                ) {
                    Text("识别并切换")
                }
            }
        }
    }

    // 我的场馆预约（纯原生接口列表 + 取消预约）
    if (hasXxSession) {
        val activeBookings = remember(myBookings) { myBookings.filter { it.canCancel } }
        val historyBookings = remember(myBookings) { myBookings.filterNot { it.canCancel } }
        Column(
            Modifier
                .fillMaxWidth()
                .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.EventAvailable, contentDescription = null, tint = BrandGreen, modifier = Modifier.size(20.dp))
                    Text("我的场馆预约", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    if (activeBookings.isNotEmpty()) {
                        Text(
                            "${activeBookings.size} 条待使用",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = BrandGreen,
                        )
                    }
                }
                IconButton(onClick = { reloadMyBookings() }, enabled = !myLoading, modifier = Modifier.size(32.dp)) {
                    if (myLoading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
                    } else {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新我的预约", tint = InkMid, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (myError != null) {
                Text(myError.orEmpty(), fontSize = 12.sp, color = DangerFg)
            } else if (myBookings.isEmpty() && !myLoading) {
                Text("当前暂无场馆预约记录", fontSize = 12.5.sp, color = InkGray)
            } else {
                activeBookings.forEach { b ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BrandGreenSoft.copy(alpha = 0.55f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(b.itemName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                                Text(b.statusLabel, fontSize = 11.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
                            }
                            Text(b.timeText, fontSize = 12.sp, color = InkMid)
                            if (b.remark.isNotBlank()) {
                                Text(b.remark, fontSize = 11.sp, color = InkGray)
                            }
                        }
                        OutlinedButton(
                            onClick = { cancelTarget = b },
                            enabled = !canceling,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("取消预约", fontSize = 12.sp, color = DangerFg)
                        }
                    }
                }

                if (historyBookings.isNotEmpty()) {
                    TextButton(
                        onClick = { showHistoryBookings = !showHistoryBookings },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
                    ) {
                        Text(
                            if (showHistoryBookings) "收起历史预约（${historyBookings.size} 条）"
                            else "查看历史预约（${historyBookings.size} 条）",
                            fontSize = 12.sp,
                            color = InkMid,
                        )
                    }
                    if (showHistoryBookings) {
                        historyBookings.take(8).forEach { h ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x0D64748B))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(h.itemName, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = InkDark)
                                    Text(h.timeText, fontSize = 11.5.sp, color = InkGray)
                                }
                                Text(h.statusLabel, fontSize = 11.5.sp, color = InkMid)
                            }
                        }
                    }
                }
            }
        }
    }

    // 时段与余量列表
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val current = schedule
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${current?.name ?: activeVenue.name} · $dayLabel",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
            )
            if (current != null) {
                Text(
                    "${current.openCount}/${current.rows.size} 可约",
                    fontSize = 12.sp,
                    color = if (current.openCount > 0) BrandGreen else InkGray,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        if (current != null && (current.advanceDays > 0 || current.advanceTime.isNotBlank())) {
            Text(
                "放号规则：可提前 ${current.advanceDays} 天${if (current.advanceTime.isNotBlank()) " ${current.advanceTime} 放号" else ""}",
                fontSize = 12.sp,
                color = InkGray,
            )
        }

        if (errorMsg != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x14EF4444))
                    .padding(12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(errorMsg.orEmpty(), fontSize = 13.sp, color = DangerFg)
                    Text(SportsVenueClient.adviceFor(errorMsg.orEmpty()), fontSize = 11.sp, color = InkGray)
                    if (errorMsg.orEmpty().contains("登录") || errorMsg.orEmpty().contains("失效")) {
                        TextButton(onClick = { showInlineLogin = true }) {
                            Text("点此在当前页重新登录学习通", color = BrandGreen, fontSize = 12.sp)
                        }
                    }
                }
            }
        } else if (loading && current == null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = BrandGreen)
            }
        } else if (current == null || current.rows.isEmpty()) {
            Text(
                "${dayLabel}暂无可展示时段（可能是闭馆日或尚未放号）。",
                fontSize = 13.sp,
                color = InkGray,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            current.rows.forEach { row ->
                val statusColor = when {
                    row.unknown -> InkGray
                    row.full -> DangerFg
                    else -> BrandGreen
                }
                val statusText = when {
                    row.unknown -> "余量未知"
                    row.full -> "已约满"
                    else -> "剩 ${row.remaining}/${row.capacity}"
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.08f))
                        .clickable(enabled = row.remaining > 0 && !submitting) {
                            pendingSlot = row
                        }
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "${row.start} - ${row.end}${if (row.alias.isNotBlank()) " · ${row.alias}" else ""}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = InkDark,
                        )
                        if (row.remaining > 0) {
                            Text("点击预约", fontSize = 11.sp, color = BrandGreen)
                        }
                    }
                    Text(
                        statusText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor,
                    )
                }
            }
        }
    }

    // 每周放号提醒计划
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Alarm, contentDescription = null, tint = Color(0xFF3B82F6), modifier = Modifier.size(20.dp))
                Text("放号提醒计划", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
            }
            TextButton(
                onClick = { showAddPlan = true },
                enabled = plans.size < VenueReminderPlan.MAX_PLANS,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("新增")
            }
        }
        if (plans.isEmpty()) {
            Text("还没有放号提醒，点击右上角「新增」设置每周放号前提醒。", fontSize = 12.sp, color = InkGray)
        } else {
            plans.forEach { plan ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(BrandGreenSoft.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(plan.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = InkDark)
                        Text(VenueReminderPlan.summary(plan), fontSize = 11.sp, color = InkGray)
                    }
                    Switch(
                        checked = plan.enabled,
                        onCheckedChange = { checked ->
                            val updated = plans.map { if (it.id == plan.id) it.copy(enabled = checked) else it }
                            plans = updated
                            VenueReminderScheduler.savePlans(context, updated)
                        },
                    )
                    IconButton(
                        onClick = {
                            val updated = plans.filterNot { it.id == plan.id }
                            plans = updated
                            VenueReminderScheduler.savePlans(context, updated)
                        },
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "删除", tint = InkGray)
                    }
                }
            }
        }
    }

    SettingsHint("体育场馆复用学习通账号会话（passport2），点击可预约时段后会弹出二次确认窗口，支持原生查看与取消我的预约。")

    // 取消场馆预约二次确认弹窗
    cancelTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!canceling) cancelTarget = null },
            title = { Text("确认取消场馆预约") },
            text = {
                Text("场地：${target.itemName}\n时段：${target.timeText}\n\n取消后名额将立即释放，是否确认取消？")
            },
            confirmButton = {
                Button(
                    enabled = !canceling,
                    colors = ButtonDefaults.buttonColors(containerColor = DangerFg, contentColor = Color.White),
                    onClick = {
                        canceling = true
                        scope.launch {
                            when (val r = client.cancelBooking(activeVenue, target.id)) {
                                is VenueResult.Ok -> {
                                    Toast.makeText(context, r.value, Toast.LENGTH_LONG).show()
                                    cancelTarget = null
                                    reloadMyBookings()
                                    reload()
                                }
                                is VenueResult.Fail -> {
                                    Toast.makeText(context, r.message, Toast.LENGTH_LONG).show()
                                }
                            }
                            canceling = false
                        }
                    },
                ) {
                    Text(if (canceling) "取消中..." else "确认取消")
                }
            },
            dismissButton = {
                TextButton(enabled = !canceling, onClick = { cancelTarget = null }) {
                    Text("保留")
                }
            },
        )
    }

    // 提交预约二次确认弹窗
    pendingSlot?.let { slot ->
        AlertDialog(
            onDismissRequest = { if (!submitting) pendingSlot = null },
            title = { Text("确认提交预约") },
            text = {
                Text("场地：${schedule?.name ?: activeVenue.name}\n日期：${SportsVenueClient.dateOf(selectedDateMs)}\n时段：${slot.start} - ${slot.end}\n\n确认使用当前学习通账号提交吗？")
            },
            confirmButton = {
                Button(
                    enabled = !submitting,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                    onClick = {
                        submitting = true
                        scope.launch {
                            when (val r = client.submit(activeVenue, slot, selectedDateMs)) {
                                is VenueResult.Ok -> {
                                    Toast.makeText(context, r.value, Toast.LENGTH_LONG).show()
                                    pendingSlot = null
                                    reload()
                                    reloadMyBookings()
                                }
                                is VenueResult.Fail -> {
                                    Toast.makeText(context, "未约上：${r.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                            submitting = false
                        }
                    },
                ) {
                    Text(if (submitting) "提交中..." else "确认预约")
                }
            },
            dismissButton = {
                TextButton(enabled = !submitting, onClick = { pendingSlot = null }) {
                    Text("取消")
                }
            },
        )
    }

    // 新增提醒计划弹窗
    if (showAddPlan) {
        AddVenuePlanDialog(
            defaultTitle = "${activeVenue.name}放号提醒",
            onDismiss = { showAddPlan = false },
            onSave = { title, days, hour, minute, lead ->
                val nextId = (plans.maxOfOrNull { it.id } ?: 0L) + 1L
                val updated = (plans + VenueReminderPlan(
                    id = nextId,
                    title = title,
                    days = days,
                    hour = hour,
                    minute = minute,
                    leadSec = lead,
                    enabled = true,
                )).take(VenueReminderPlan.MAX_PLANS)
                plans = updated
                VenueReminderScheduler.savePlans(context, updated)
                showAddPlan = false
                Toast.makeText(context, "已添加放号提醒", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
private fun AddVenuePlanDialog(
    defaultTitle: String,
    onDismiss: () -> Unit,
    onSave: (title: String, days: Set<Int>, hour: Int, minute: Int, leadSec: Int) -> Unit,
) {
    var title by remember { mutableStateOf(defaultTitle) }
    var hourText by remember { mutableStateOf("12") }
    var minText by remember { mutableStateOf("00") }
    var leadSec by remember { mutableIntStateOf(VenueReminderPlan.DEFAULT_LEAD_SEC) }
    var selectedDays by remember { mutableStateOf<Set<Int>>(emptySet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增放号提醒") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("提醒标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hourText,
                        onValueChange = { hourText = it.filter(Char::isDigit).take(2) },
                        label = { Text("时 (0-23)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = minText,
                        onValueChange = { minText = it.filter(Char::isDigit).take(2) },
                        label = { Text("分 (0-59)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("重复（不选表示每天）", fontSize = 12.sp, color = InkGray)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val labels = listOf(1 to "一", 2 to "二", 3 to "三", 4 to "四", 5 to "五", 6 to "六", 7 to "日")
                    labels.forEach { (d, label) ->
                        FilterChip(
                            selected = d in selectedDays,
                            onClick = {
                                selectedDays = if (d in selectedDays) selectedDays - d else selectedDays + d
                            },
                            label = { Text("周$label") },
                        )
                    }
                }
                Text("提前提醒", fontSize = 12.sp, color = InkGray)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VenueReminderPlan.LEAD_CHOICES.forEach { sec ->
                        FilterChip(
                            selected = leadSec == sec,
                            onClick = { leadSec = sec },
                            label = { Text(if (sec == 0) "准点" else "${sec}秒") },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                onClick = {
                    val h = (hourText.toIntOrNull() ?: 12).coerceIn(0, 23)
                    val m = (minText.toIntOrNull() ?: 0).coerceIn(0, 59)
                    onSave(title.trim().ifBlank { defaultTitle }, selectedDays, h, m, leadSec)
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
