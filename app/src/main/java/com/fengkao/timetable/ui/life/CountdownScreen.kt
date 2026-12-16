package com.fengkao.timetable.ui.life

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.data.life.ChineseLunar
import com.fengkao.timetable.data.life.CountdownCalculator
import com.fengkao.timetable.data.life.CountdownComputed
import com.fengkao.timetable.data.life.CountdownEvent
import com.fengkao.timetable.data.life.CountdownNotebook
import com.fengkao.timetable.data.life.CountdownRepeat
import com.fengkao.timetable.data.life.CountdownStore
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsDivider
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

internal fun countdownIcon(key: String): ImageVector = when (key) {
    "school" -> Icons.Outlined.School
    "quiz" -> Icons.Outlined.Quiz
    "favorite", "heart" -> Icons.Outlined.Favorite
    "cake" -> Icons.Outlined.Cake
    "flight" -> Icons.Outlined.Flight
    "star" -> Icons.Outlined.Star
    "celebration" -> Icons.Outlined.Celebration
    "work" -> Icons.Outlined.WorkOutline
    "fitness" -> Icons.Outlined.FitnessCenter
    "timer" -> Icons.Outlined.Timer
    "music" -> Icons.Outlined.MusicNote
    else -> Icons.Outlined.CalendarMonth
}

/**
 * 仿「Days Matter · 倒数日」完整功能页（放到「生活」Tab）：
 * 支持公历/农历、正数/倒数、置顶大卡、倒数本分类、周期重复以及 6 项进阶设置。
 */
@Composable
internal fun CountdownScreen(
    store: CountdownStore,
    openEditorSignal: Int,
) {
    val context = LocalContext.current
    val state by store.state.collectAsState()

    var selectedNotebook by rememberSaveable { mutableStateOf("ALL") }
    var gridMode by rememberSaveable { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<CountdownEvent?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var detailEventId by remember { mutableStateOf<String?>(null) }
    var showAddNotebook by remember { mutableStateOf(false) }

    // 右上角动作按钮触发新建倒数日
    var handledSignal by remember { mutableIntStateOf(openEditorSignal) }
    LaunchedEffect(openEditorSignal) {
        if (openEditorSignal > handledSignal) {
            handledSignal = openEditorSignal
            editingEvent = null
            showEditor = true
        }
    }

    // 只有存在开启「显示精确时间」的事件时才每秒刷新，避免无谓重组耗电
    val hasExactTicker = remember(state.events) { state.events.any { it.showExactTime } }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(hasExactTicker) {
        while (true) {
            now = LocalDateTime.now()
            delay(if (hasExactTicker) 1000L else 30_000L)
        }
    }

    val filteredEvents = remember(state.events, selectedNotebook) {
        if (selectedNotebook == "ALL") state.events
        else state.events.filter { it.notebookId == selectedNotebook }
    }
    val computedList = remember(filteredEvents, now) {
        filteredEvents.map { CountdownCalculator.compute(it, now) }
    }
    // 仅用户显式置顶的事件才在顶部显示置顶大卡，避免新增事件被误展示为「默认置顶」
    val hero = computedList.firstOrNull { it.event.pinned }
    val notebooksMap = remember(state.notebooks) { state.notebooks.associateBy { it.id } }

    // 1. 顶部倒数本筛选条 + 视图切换 + 新建按钮
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NotebookFilterChip(
                label = "全部 (${state.events.size})",
                selected = selectedNotebook == "ALL",
                tint = BrandGreen,
                onClick = { selectedNotebook = "ALL" },
            )
            state.notebooks.forEach { nb ->
                val count = state.events.count { it.notebookId == nb.id }
                NotebookFilterChip(
                    label = if (count > 0) "${nb.name} ($count)" else nb.name,
                    selected = selectedNotebook == nb.id,
                    tint = Color(nb.colorHex),
                    onClick = { selectedNotebook = nb.id },
                )
            }
            NotebookFilterChip(
                label = "+ 倒数本",
                selected = false,
                tint = InkMid,
                onClick = { showAddNotebook = true },
            )
        }

        IconButton(
            onClick = { gridMode = !gridMode },
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                if (gridMode) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                contentDescription = "切换视图",
                tint = InkMid,
                modifier = Modifier.size(20.dp),
            )
        }
    }

    // 2. 空状态或置顶大卡 + 列表/网格
    if (computedList.isEmpty()) {
        CountdownEmptyCard(
            onAdd = {
                editingEvent = CountdownEvent(
                    id = "",
                    title = "",
                    targetDateIso = LocalDate.now().plusDays(14).toString(),
                    notebookId = if (selectedNotebook == "ALL") "life" else selectedNotebook,
                )
                showEditor = true
            },
        )
    } else {
        hero?.let { top ->
            CountdownHeroCard(
                item = top,
                notebookName = notebooksMap[top.event.notebookId]?.name ?: "生活",
                onClick = { detailEventId = top.event.id },
            )
        }

        if (gridMode) {
            val rows = computedList.chunked(2)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        pair.forEach { item ->
                            CountdownGridCard(
                                item = item,
                                modifier = Modifier.weight(1f),
                                onClick = { detailEventId = item.event.id },
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                computedList.forEach { item ->
                    CountdownRowCard(
                        item = item,
                        notebookName = notebooksMap[item.event.notebookId]?.name ?: "生活",
                        onClick = { detailEventId = item.event.id },
                    )
                }
            }
        }

        SettingsHint("点击任意事件可查看详情、设为置顶或编辑；仅手动置顶的事件会在顶部突出展示，新增日子不会改变现有置顶。")
    }

    // 3. 事件详情卡弹窗
    detailEventId?.let { id ->
        val ev = state.events.firstOrNull { it.id == id }
        if (ev != null) {
            val comp = CountdownCalculator.compute(ev, now)
            CountdownDetailDialog(
                item = comp,
                notebookName = notebooksMap[ev.notebookId]?.name ?: "生活",
                onTogglePin = {
                    store.togglePin(ev.id)
                    detailEventId = null
                },
                onEdit = {
                    detailEventId = null
                    editingEvent = ev
                    showEditor = true
                },
                onDelete = {
                    store.deleteEvent(ev.id)
                    detailEventId = null
                    Toast.makeText(context, "已删除「${ev.title}」", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { detailEventId = null },
            )
        }
    }

    // 4. 新建/编辑事件表单弹窗
    if (showEditor) {
        CountdownEditorDialog(
            initial = editingEvent ?: CountdownEvent(
                id = "",
                title = "",
                targetDateIso = LocalDate.now().plusDays(14).toString(),
                notebookId = if (selectedNotebook == "ALL") "life" else selectedNotebook,
            ),
            notebooks = state.notebooks,
            onAddNotebook = { name -> store.addNotebook(name) },
            onSave = { saved ->
                store.saveEvent(saved)
                editingEvent = null
                showEditor = false
                Toast.makeText(context, "已保存倒数日", Toast.LENGTH_SHORT).show()
            },
            onDismiss = {
                editingEvent = null
                showEditor = false
            },
        )
    }

    if (showAddNotebook) {
        AddNotebookDialog(
            onConfirm = { name, color ->
                val nb = store.addNotebook(name, colorHex = color)
                selectedNotebook = nb.id
                showAddNotebook = false
            },
            onDismiss = { showAddNotebook = false },
        )
    }
}

@Composable
private fun NotebookFilterChip(
    label: String,
    selected: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        fontSize = 12.5.sp,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) Color.White else InkMid,
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) tint else CardWhite)
            .border(0.75.dp, if (selected) tint else Hairline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun CountdownEmptyCard(onAdd: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(BrandGreenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.CalendarMonth, null, tint = BrandGreen, modifier = Modifier.size(28.dp))
        }
        Text("还没有倒数日", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
        Text(
            "记录考试、假期、生日或重要纪念日，支持公历与农历，并可添置到桌面小部件。",
            fontSize = 12.5.sp,
            color = InkGray,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onAdd,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
        ) {
            Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("添加第一个日子", fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 荧光笔高亮文字修饰（复刻 Days Matter 进阶设置中的高亮效果） */
private fun Modifier.highlighterSwipe(enabled: Boolean, tint: Color): Modifier =
    if (!enabled) this
    else drawBehind {
        val barHeight = size.height * 0.44f
        drawRect(
            color = tint.copy(alpha = if (tint == BrandGreen) 0.24f else 0.34f),
            topLeft = Offset(-2f, size.height - barHeight),
            size = Size(size.width + 4f, barHeight),
        )
    }

@Composable
private fun CountdownHeroCard(
    item: CountdownComputed,
    notebookName: String,
    onClick: () -> Unit,
) {
    val ev = item.event
    val accent = Color(ev.colorHex)
    val highlightWash = if (IsDark) Color(0x55FACC15) else Color(0xAAFEF08A)
    Column(
        Modifier
            .fillMaxWidth()
            .appleGlassCard(corner = 22.dp, bgColor = CardWhite)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        notebookName,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                    if (ev.pinned) {
                        Text(
                            "置顶",
                            fontSize = 11.sp,
                            color = BrandGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(BrandGreenSoft)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                    if (ev.repeat != CountdownRepeat.NONE) {
                        Text(ev.repeat.label, fontSize = 11.sp, color = InkGray)
                    }
                }
                Text(
                    text = if (item.isToday) "${ev.title} · 今天" else "${ev.title}${if (item.isPast) "已经" else "还有"}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkDark,
                    modifier = Modifier.highlighterSwipe(ev.highlight, highlightWash),
                )
                Text(
                    text = "${if (item.isPast) "起始日" else "目标日"}：${item.formattedDateSubtitle()}",
                    fontSize = 12.sp,
                    color = InkGray,
                )
            }

            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = item.displayDays.toString(),
                    fontSize = 42.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent,
                    lineHeight = 44.sp,
                )
                Text(
                    text = "Days",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (item.isPast) Color(0xFFE11D48) else accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        if (ev.showExactTime) {
            Text(
                text = item.exactBreakdownText(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.09f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun CountdownRowCard(
    item: CountdownComputed,
    notebookName: String,
    onClick: () -> Unit,
) {
    val ev = item.event
    val accent = Color(ev.colorHex)
    val badgeRightBg = if (IsDark) accent.copy(alpha = 0.72f) else accent
    val badgeNumBg = if (IsDark) accent.copy(alpha = 0.24f) else accent.copy(alpha = 0.14f)
    val highlightWash = if (IsDark) Color(0x55FACC15) else Color(0x99FEF08A)

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (ev.highlight) (if (IsDark) Color(0xFF28251C) else Color(0xFFFFFDF0)) else CardWhite)
            .border(
                width = if (ev.highlight) 1.dp else 0.75.dp,
                color = if (ev.highlight) Color(0x88F59E0B) else Hairline,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(countdownIcon(ev.iconKey), null, tint = accent, modifier = Modifier.size(18.dp))
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = if (item.isToday) ev.title else "${ev.title}${item.prefixLabel}",
                    fontSize = 14.5.sp,
                    fontWeight = if (ev.highlight) FontWeight.Bold else FontWeight.Medium,
                    color = InkDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.highlighterSwipe(ev.highlight, highlightWash),
                )
            }
            val sub = buildString {
                append(item.effectiveDate)
                if (ev.isLunar) append(" · ${ChineseLunar.formatLunarShort(item.lunarDate)}")
                append(" · $notebookName")
                if (ev.showExactTime) append(" · ${item.exactHours}h${item.exactMinutes}m")
            }
            Text(sub, fontSize = 11.sp, color = InkGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        // 右侧双拼数字胶囊（复刻 Days Matter 行尾蓝条样式）
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (item.isToday) "今" else item.displayDays.toString(),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (IsDark) Color.White else accent,
                modifier = Modifier
                    .background(badgeNumBg)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
            )
            Text(
                text = "天",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier
                    .background(badgeRightBg)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun CountdownGridCard(
    item: CountdownComputed,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val ev = item.event
    val accent = Color(ev.colorHex)
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(if (ev.highlight) (if (IsDark) Color(0xFF28251C) else Color(0xFFFFFDF0)) else CardWhite)
            .border(0.75.dp, if (ev.highlight) Color(0x88F59E0B) else Hairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(countdownIcon(ev.iconKey), null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.weight(1f))
            Text(
                item.prefixLabel,
                fontSize = 11.sp,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.12f))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Text(
            ev.title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkDark,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.displayDays.toString(), fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = accent)
            Text("天", fontSize = 12.sp, color = InkGray, modifier = Modifier.padding(bottom = 4.dp))
        }
        Text(item.effectiveDate.toString(), fontSize = 11.sp, color = InkGray)
    }
}

@Composable
private fun CountdownDetailDialog(
    item: CountdownComputed,
    notebookName: String,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ev = item.event
    val accent = Color(ev.colorHex)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(countdownIcon(ev.iconKey), null, tint = accent, modifier = Modifier.size(22.dp))
                Text(ev.title, fontWeight = FontWeight.Bold, color = InkDark)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.prefixLabel, fontSize = 14.sp, color = InkMid, modifier = Modifier.padding(bottom = 6.dp))
                    Text(item.displayDays.toString(), fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, color = accent)
                    Text("天", fontSize = 14.sp, color = InkMid, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text(item.formattedDateSubtitle(), fontSize = 13.sp, color = InkGray)
                Text("分类：$notebookName · 重复：${ev.repeat.label}", fontSize = 12.5.sp, color = InkGray)
                if (ev.showExactTime) {
                    Text(
                        item.exactBreakdownText(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                    )
                }
                if (ev.hasEndDate && ev.endDateIso.isNotBlank()) {
                    Text("结束时间：${ev.endDateIso}${if (item.endedByLimit) "（已达上限）" else ""}", fontSize = 12.sp, color = InkGray)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, null, tint = DangerFg, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("删除", color = DangerFg)
                }
                TextButton(onClick = onTogglePin) {
                    Icon(Icons.Outlined.PushPin, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(if (ev.pinned) "取消置顶" else "置顶", color = BrandGreen)
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(2.dp))
                    Text("编辑", color = BrandGreen)
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CountdownEditorDialog(
    initial: CountdownEvent,
    notebooks: List<CountdownNotebook>,
    onAddNotebook: (String) -> CountdownNotebook,
    onSave: (CountdownEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val baseDate = CountdownCalculator.parseDate(initial.targetDateIso) ?: LocalDate.now().plusDays(7)
    val baseLunar = remember(initial.id) {
        if (initial.lunarYear in 1900..2100 && initial.lunarMonth in 1..12 && initial.lunarDay in 1..30) {
            com.fengkao.timetable.data.life.LunarDate(initial.lunarYear, initial.lunarMonth, initial.lunarDay, initial.lunarIsLeap)
        } else {
            ChineseLunar.solarToLunar(baseDate)
        }
    }

    var title by remember { mutableStateOf(initial.title) }
    var solarDate by remember { mutableStateOf(baseDate) }
    var isLunar by remember { mutableStateOf(initial.isLunar) }
    var lunarYear by remember { mutableIntStateOf(baseLunar.year) }
    var lunarMonth by remember { mutableIntStateOf(baseLunar.month) }
    var lunarDay by remember { mutableIntStateOf(baseLunar.day) }
    var lunarLeap by remember { mutableStateOf(baseLunar.isLeap) }

    var notebookId by remember { mutableStateOf(initial.notebookId.ifBlank { "life" }) }
    var pinned by remember { mutableStateOf(initial.pinned) }
    var repeat by remember { mutableStateOf(initial.repeat) }
    var showAdvanced by remember { mutableStateOf(initial.highlight || initial.showExactTime || initial.includeStartDay || initial.hasEndDate) }

    var hasEndDate by remember { mutableStateOf(initial.hasEndDate) }
    var endDate by remember { mutableStateOf(CountdownCalculator.parseDate(initial.endDateIso) ?: baseDate.plusYears(1)) }
    var includeStartDay by remember { mutableStateOf(initial.includeStartDay) }
    var showExactTime by remember { mutableStateOf(initial.showExactTime) }
    var timeHour by remember { mutableIntStateOf(CountdownCalculator.parseTime(initial.targetTimeHm).hour) }
    var timeMinute by remember { mutableIntStateOf(CountdownCalculator.parseTime(initial.targetTimeHm).minute) }
    var highlight by remember { mutableStateOf(initial.highlight) }
    var colorHex by remember { mutableLongStateOf(initial.colorHex) }
    var iconKey by remember { mutableStateOf(initial.iconKey) }

    var showSolarPicker by remember { mutableStateOf(false) }
    var showEndPicker by remember { mutableStateOf(false) }
    var showLunarDialog by remember { mutableStateOf(false) }
    var showNotebookDialog by remember { mutableStateOf(false) }
    var showAddNbInSheet by remember { mutableStateOf(false) }

    val highlightWash = if (IsDark) Color(0x66FACC15) else Color(0xB3FEF08A)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.93f)
                .heightIn(max = 680.dp)
                .appleGlassCard(corner = 24.dp, bgColor = CardWhite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial.id.isBlank()) "添加新日子" else "编辑倒数日",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = InkDark,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("取消", color = InkGray) }
            }

            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("事件名称") },
                    placeholder = { Text("例如：英语四级 / 寒假回家 / 在一起") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = BrandGreen,
                        focusedLabelColor = BrandGreen,
                        focusedTextColor = InkDark,
                        unfocusedTextColor = InkDark,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )

                // 目标日 + 公历/农历切换
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (IsDark) Color(0xFF232631) else Color(0xFFF5F7FB))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("目标日（未来为倒数，过去为正数）", fontSize = 11.5.sp, color = InkGray)
                            val week = "一二三四五六日"[solarDate.dayOfWeek.value - 1]
                            val dateDisplay = if (isLunar) {
                                "${ChineseLunar.formatLunarFull(com.fengkao.timetable.data.life.LunarDate(lunarYear, lunarMonth, lunarDay, lunarLeap))}（$solarDate）"
                            } else {
                                "$solarDate 星期$week"
                            }
                            Text(
                                dateDisplay,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = BrandGreen,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { if (isLunar) showLunarDialog = true else showSolarPicker = true }
                                    .padding(vertical = 4.dp),
                            )
                        }
                        // 公历 | 农历 切换药丸
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .border(0.75.dp, Hairline, RoundedCornerShape(10.dp))
                                .background(CardWhite),
                        ) {
                            listOf(false to "公历", true to "农历").forEach { (lunarOpt, text) ->
                                val active = isLunar == lunarOpt
                                Text(
                                    text,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) Color.White else InkMid,
                                    modifier = Modifier
                                        .background(if (active) BrandGreen else Color.Transparent)
                                        .clickable {
                                            isLunar = lunarOpt
                                            if (lunarOpt) {
                                                val l = ChineseLunar.solarToLunar(solarDate)
                                                lunarYear = l.year; lunarMonth = l.month; lunarDay = l.day; lunarLeap = l.isLeap
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                // 倒数本 + 置顶 + 重复
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showNotebookDialog = true }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Book, null, tint = InkMid, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("倒数本", fontSize = 14.5.sp, color = InkDark, modifier = Modifier.weight(1f))
                    val nbName = notebooks.firstOrNull { it.id == notebookId }?.name ?: "生活"
                    Text("$nbName  >", fontSize = 13.5.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
                }
                SettingsDivider()

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.PushPin, null, tint = InkMid, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("置顶（设为主要倒数日）", fontSize = 14.5.sp, color = InkDark, modifier = Modifier.weight(1f))
                    Switch(pinned, { pinned = it }, colors = SwitchDefaults.colors(checkedTrackColor = BrandGreen))
                }
                SettingsDivider()

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Repeat, null, tint = InkMid, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("重复", fontSize = 14.5.sp, color = InkDark, modifier = Modifier.weight(1f))
                    GlassDropdown(
                        text = repeat.label,
                        options = CountdownRepeat.entries.map { it to it.label },
                        selectedValue = repeat,
                        onPick = { repeat = it },
                    )
                }

                // 进阶设置折叠区
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "进阶设置",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                        modifier = Modifier.highlighterSwipe(true, highlightWash),
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        null,
                        tint = InkGray,
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (IsDark) Color(0xFF20232E) else Color(0xFFF6F8FC))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // 1. 结束时间
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("结束时间", fontSize = 13.5.sp, color = InkDark)
                                if (hasEndDate) {
                                    Text(
                                        "至 $endDate（点击修改）",
                                        fontSize = 11.5.sp,
                                        color = BrandGreen,
                                        modifier = Modifier.clickable { showEndPicker = true },
                                    )
                                }
                            }
                            Switch(hasEndDate, { hasEndDate = it }, colors = SwitchDefaults.colors(checkedTrackColor = BrandGreen))
                        }

                        // 2. 正数包含起始日 (+1天)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("正数包含起始日 (+1天)", fontSize = 13.5.sp, color = InkDark, modifier = Modifier.weight(1f))
                            Switch(includeStartDay, { includeStartDay = it }, colors = SwitchDefaults.colors(checkedTrackColor = BrandGreen))
                        }

                        // 3. 显示精确时间
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("显示精确时间（天时分秒）", fontSize = 13.5.sp, color = InkDark)
                                if (showExactTime) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("时刻：", fontSize = 11.5.sp, color = InkGray)
                                        GlassDropdown(
                                            text = "%02d时".format(timeHour),
                                            options = (0..23).map { it to "%02d时".format(it) },
                                            selectedValue = timeHour,
                                            onPick = { timeHour = it },
                                        )
                                        GlassDropdown(
                                            text = "%02d分".format(timeMinute),
                                            options = listOf(0, 10, 15, 20, 30, 40, 45, 50).map { it to "%02d分".format(it) },
                                            selectedValue = timeMinute,
                                            onPick = { timeMinute = it },
                                        )
                                    }
                                }
                            }
                            Switch(showExactTime, { showExactTime = it }, colors = SwitchDefaults.colors(checkedTrackColor = BrandGreen))
                        }

                        // 4. 高亮突出 · 更醒目
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "高亮突出 · 更醒目",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = InkDark,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .highlighterSwipe(true, highlightWash),
                            )
                            Spacer(Modifier.weight(1f))
                            Switch(highlight, { highlight = it }, colors = SwitchDefaults.colors(checkedTrackColor = BrandGreen))
                        }

                        // 5. 事件颜色
                        Text("事件颜色", fontSize = 13.sp, color = InkMid)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CountdownCalculator.PRESET_COLORS.forEach { hex ->
                                val selected = colorHex == hex
                                Box(
                                    Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(hex))
                                        .then(if (selected) Modifier.border(2.5.dp, InkDark, CircleShape) else Modifier)
                                        .clickable { colorHex = hex },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(15.dp))
                                }
                            }
                        }

                        // 6. 选择图标
                        Text("选择图标", fontSize = 13.sp, color = InkMid)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CountdownCalculator.ICON_OPTIONS.forEach { (key, label) ->
                                val selected = iconKey == key
                                Column(
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) Color(colorHex).copy(alpha = 0.18f) else CardWhite)
                                        .border(0.75.dp, if (selected) Color(colorHex) else Hairline, RoundedCornerShape(10.dp))
                                        .clickable { iconKey = key }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(countdownIcon(key), label, tint = if (selected) Color(colorHex) else InkMid, modifier = Modifier.size(18.dp))
                                    Text(label, fontSize = 10.sp, color = InkGray)
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val trimmed = title.trim()
                    if (trimmed.isBlank()) {
                        Toast.makeText(context, "请先填写事件名称", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    val finalLunar = ChineseLunar.solarToLunar(solarDate)
                    onSave(
                        initial.copy(
                            id = initial.id.ifBlank { UUID.randomUUID().toString() },
                            title = trimmed,
                            targetDateIso = solarDate.toString(),
                            isLunar = isLunar,
                            lunarYear = if (isLunar) lunarYear else finalLunar.year,
                            lunarMonth = if (isLunar) lunarMonth else finalLunar.month,
                            lunarDay = if (isLunar) lunarDay else finalLunar.day,
                            lunarIsLeap = if (isLunar) lunarLeap else finalLunar.isLeap,
                            targetTimeHm = "%02d:%02d".format(timeHour, timeMinute),
                            notebookId = notebookId,
                            pinned = pinned,
                            repeat = repeat,
                            hasEndDate = hasEndDate,
                            endDateIso = if (hasEndDate) endDate.toString() else "",
                            includeStartDay = includeStartDay,
                            showExactTime = showExactTime,
                            highlight = highlight,
                            colorHex = colorHex,
                            iconKey = iconKey,
                        ),
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Text("保存", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showSolarPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = solarDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showSolarPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        solarDate = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showSolarPicker = false
                }) { Text("确定", color = BrandGreen) }
            },
            dismissButton = { TextButton(onClick = { showSolarPicker = false }) { Text("取消") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showEndPicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = endDate.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showEndPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        endDate = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showEndPicker = false
                }) { Text("确定", color = BrandGreen) }
            },
            dismissButton = { TextButton(onClick = { showEndPicker = false }) { Text("取消") } },
        ) { DatePicker(state = pickerState) }
    }

    if (showLunarDialog) {
        LunarDatePickerDialog(
            year = lunarYear,
            month = lunarMonth,
            day = lunarDay,
            isLeap = lunarLeap,
            onConfirm = { y, m, d, leap, convertedSolar ->
                lunarYear = y; lunarMonth = m; lunarDay = d; lunarLeap = leap
                solarDate = convertedSolar
                showLunarDialog = false
            },
            onDismiss = { showLunarDialog = false },
        )
    }

    if (showNotebookDialog) {
        AlertDialog(
            onDismissRequest = { showNotebookDialog = false },
            containerColor = CardWhite,
            title = { Text("选择倒数本", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    notebooks.forEach { nb ->
                        val selected = notebookId == nb.id
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) BrandGreenSoft else Color.Transparent)
                                .clickable {
                                    notebookId = nb.id
                                    showNotebookDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(countdownIcon(nb.iconKey), null, tint = Color(nb.colorHex), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(nb.name, fontSize = 15.sp, color = InkDark, modifier = Modifier.weight(1f))
                            if (selected) Icon(Icons.Outlined.Check, null, tint = BrandGreen, modifier = Modifier.size(18.dp))
                        }
                    }
                    OutlinedButton(
                        onClick = { showAddNbInSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("添加新倒数本")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showNotebookDialog = false }) { Text("关闭", color = BrandGreen) } },
        )
    }

    if (showAddNbInSheet) {
        AddNotebookDialog(
            onConfirm = { name, _ ->
                val nb = onAddNotebook(name)
                notebookId = nb.id
                showAddNbInSheet = false
                showNotebookDialog = false
            },
            onDismiss = { showAddNbInSheet = false },
        )
    }
}

@Composable
private fun LunarDatePickerDialog(
    year: Int,
    month: Int,
    day: Int,
    isLeap: Boolean,
    onConfirm: (Int, Int, Int, Boolean, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    var y by remember { mutableIntStateOf(year.coerceIn(1950, 2050)) }
    var m by remember { mutableIntStateOf(month.coerceIn(1, 12)) }
    var leap by remember { mutableStateOf(isLeap && ChineseLunar.leapMonthOfYear(y) == m) }
    val maxDay = if (leap) ChineseLunar.leapDays(y) else ChineseLunar.monthDays(y, m)
    var d by remember { mutableIntStateOf(day.coerceIn(1, maxDay)) }
    if (d > maxDay) d = maxDay

    val leapMonthOfY = ChineseLunar.leapMonthOfYear(y)
    val solarPreview = ChineseLunar.lunarToSolar(y, m, d, leap) ?: LocalDate.now()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = { Text("选择农历日期", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassDropdown(
                        text = "${y}年",
                        options = (1970..2045).map { it to "${it}年" },
                        selectedValue = y,
                        onPick = {
                            y = it
                            if (ChineseLunar.leapMonthOfYear(y) != m) leap = false
                        },
                    )
                    GlassDropdown(
                        text = if (leap) "闰${m}月" else "${m}月",
                        options = buildList {
                            for (mo in 1..12) {
                                add((mo to false) to "${mo}月")
                                if (leapMonthOfY == mo) add((mo to true) to "闰${mo}月")
                            }
                        },
                        selectedValue = m to leap,
                        onPick = { (mo, lp) -> m = mo; leap = lp },
                    )
                    GlassDropdown(
                        text = "${d}日",
                        options = (1..maxDay).map { it to ChineseLunar.formatMonthDay(m, it, leap).takeLast(2) },
                        selectedValue = d,
                        onPick = { d = it },
                    )
                }
                Text(
                    "对应公历：$solarPreview",
                    fontSize = 13.sp,
                    color = BrandGreen,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(y, m, d, leap, solarPreview) }) {
                Text("确定", color = BrandGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddNotebookDialog(
    onConfirm: (String, Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var color by remember { mutableLongStateOf(CountdownCalculator.PRESET_COLORS.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = { Text("添加新倒数本", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("倒数本名称") },
                    placeholder = { Text("例如：考研 / 实习 / 生日") },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CountdownCalculator.PRESET_COLORS.take(6).forEach { hex ->
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(if (color == hex) Modifier.border(2.5.dp, InkDark, CircleShape) else Modifier)
                                .clickable { color = hex },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onConfirm(name.trim(), color) },
                enabled = name.isNotBlank(),
            ) { Text("创建", color = BrandGreen, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
