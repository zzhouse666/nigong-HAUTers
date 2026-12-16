package com.fengkao.timetable.ui.academic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark
import java.time.LocalTime

private val WEEKDAY_LABELS = listOf(
    1 to "一",
    2 to "二",
    3 to "三",
    4 to "四",
    5 to "五",
    6 to "六",
    7 to "日",
)

private val PRESET_MORNING = listOf(1, 2, 3, 4)
private val PRESET_AFTERNOON = listOf(5, 6, 7, 8)
private val PRESET_EVENING = listOf(9, 10)
private val PRESET_ALL_DAY = (1..10).toList()

private val BUILDING_NUM_RE = Regex("(\\d+)")

/** 按当前作息推断当下或下一大节（如 10:10 落在第 3-4 节） */
private fun defaultCurrentSections(settings: AppSettings, now: LocalTime = LocalTime.now()): List<Int> {
    val periods = settings.periodTimes().sortedBy { it.period }
    val next = periods.firstOrNull { p ->
        val end = runCatching { LocalTime.of(p.endHour, p.endMinute) }.getOrNull() ?: return@firstOrNull false
        end.isAfter(now)
    }
    return when (next?.period) {
        1, 2 -> listOf(1, 2)
        3, 4 -> listOf(3, 4)
        5, 6 -> listOf(5, 6)
        7, 8 -> listOf(7, 8)
        else -> listOf(9, 10)
    }
}

private fun sectionsToMask(sections: Collection<Int>): Int =
    sections.filter { it in 1..10 }.fold(0) { acc, s -> acc or (1 shl (s - 1)) }

private fun formatSectionsSummary(sections: Collection<Int>): String {
    val sorted = sections.filter { it in 1..10 }.distinct().sorted()
    if (sorted.isEmpty()) return "未选择节次"
    if (sorted.size == 10) return "全天（1–10 节）"
    val ranges = mutableListOf<String>()
    var start = sorted.first()
    var prev = start
    for (s in sorted.drop(1)) {
        if (s == prev + 1) {
            prev = s
        } else {
            ranges += if (start == prev) "$start" else "$start–$prev"
            start = s
            prev = s
        }
    }
    ranges += if (start == prev) "$start" else "$start–$prev"
    return "第 ${ranges.joinToString("、")} 节"
}

/** 教学楼排序：常规教学楼按楼号升序排在最前，实验/实训楼居中，无楼号垫底 */
private val BUILDING_COMPARATOR = Comparator<String> { a, b ->
    fun rank(s: String): Int = when {
        s == "未分组场地" || s == "无楼号" -> 3
        s.contains("教学楼") || s == "钟楼" -> 0
        s.contains("实训") || s.contains("实验") -> 1
        else -> 2
    }
    val ra = rank(a)
    val rb = rank(b)
    if (ra != rb) return@Comparator ra.compareTo(rb)
    val na = BUILDING_NUM_RE.find(a)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
    val nb = BUILDING_NUM_RE.find(b)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
    if (na != nb) na.compareTo(nb) else a.compareTo(b)
}

@Composable
internal fun EmptyRoomsPage(model: AcademicViewModel, term: TermSpec, settings: AppSettings) {
    val state by model.state.collectAsState()
    val today = remember { TermCalculator.today() }
    val maxWeek = settings.termWeeks.coerceIn(4, 30)
    val currentWeek = remember(term, settings.termStartEpochDay, maxWeek) {
        TermCalculator.weekOf(settings.termStartFor(term), today).coerceIn(1, maxWeek)
    }
    val currentWeekday = today.dayOfWeek.value
    val defaultSections = remember(settings.periodTimesJson) { defaultCurrentSections(settings) }

    var campusId by rememberSaveable {
        mutableStateOf(settings.lastRoomCampus.takeIf { id -> HautCampuses.any { it.id == id } } ?: "1")
    }
    var week by rememberSaveable { mutableIntStateOf(currentWeek) }
    var weekday by rememberSaveable { mutableIntStateOf(currentWeekday) }
    var selectedSections by rememberSaveable { mutableStateOf(defaultSections) }

    var selectedBuilding by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var expandedBuildings by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    val mask = remember(selectedSections) { sectionsToMask(selectedSections).coerceAtLeast(1) }
    val query = remember(term, campusId, week, weekday, mask) {
        EmptyRoomQuery(
            xnm = term.xnm,
            term = term.term,
            campusId = campusId,
            week = week,
            weekday = weekday,
            sectionsMask = mask,
        )
    }

    LaunchedEffect(query) {
        expandedBuildings = emptyMap()
        model.loadEmptyRooms(query)
    }

    val load = state.emptyRooms[query.cacheKey] ?: Load.Idle
    val chipBg = if (IsDark) Color(0xFF28282E) else Color(0xFFF1F2F6)
    val selectedSectionSet = remember(selectedSections) { selectedSections.toSet() }
    val isCurrentPreset = week == currentWeek && weekday == currentWeekday && selectedSections == defaultSections

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AcademicToolbar(load) { model.loadEmptyRooms(query, force = true) }

        // 时间与校区条件卡
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardWhite)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        // 快捷时段胶囊行
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TimeChip(
                label = "当前大节",
                selected = isCurrentPreset,
                bg = chipBg,
            ) {
                week = currentWeek
                weekday = currentWeekday
                selectedSections = defaultSections
            }
            TimeChip(
                label = "上午",
                selected = selectedSections == PRESET_MORNING,
                bg = chipBg,
            ) { selectedSections = PRESET_MORNING }
            TimeChip(
                label = "下午",
                selected = selectedSections == PRESET_AFTERNOON,
                bg = chipBg,
            ) { selectedSections = PRESET_AFTERNOON }
            TimeChip(
                label = "晚上",
                selected = selectedSections == PRESET_EVENING,
                bg = chipBg,
            ) { selectedSections = PRESET_EVENING }
            TimeChip(
                label = "全天",
                selected = selectedSections == PRESET_ALL_DAY,
                bg = chipBg,
            ) { selectedSections = PRESET_ALL_DAY }
        }

        // 校区 + 周次下拉
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val campusName = HautCampuses.firstOrNull { it.id == campusId }?.name ?: "莲花街校区"
            GlassDropdown(
                text = campusName,
                options = HautCampuses.map { it.id to it.name },
                selectedValue = campusId,
                fillWidth = true,
                modifier = Modifier.weight(1f),
            ) { picked ->
                if (picked != campusId) {
                    campusId = picked
                    selectedBuilding = ""
                    selectedCategory = ""
                    model.saveLastRoomCampus(picked)
                }
            }
            val weekOptions = remember(maxWeek, currentWeek) {
                (1..maxWeek).map { w ->
                    w.toString() to if (w == currentWeek) "第 $w 周（本周）" else "第 $w 周"
                }
            }
            GlassDropdown(
                text = if (week == currentWeek) "第 $week 周（本周）" else "第 $week 周",
                options = weekOptions,
                selectedValue = week.toString(),
                fillWidth = true,
                modifier = Modifier.weight(1f),
                initialScrollValue = currentWeek.toString(),
            ) { picked ->
                picked.toIntOrNull()?.let { week = it }
            }
        }

        // 星期选择：一..日
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WEEKDAY_LABELS.forEach { (d, label) ->
                val selected = weekday == d
                val isToday = d == currentWeekday
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) BrandGreen else chipBg)
                        .clickable { weekday = d }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Color.White else InkDark,
                        )
                        if (isToday) {
                            Box(
                                Modifier
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else BrandGreen),
                            )
                        }
                    }
                }
            }
        }

        // 节次多选：1-10 节两行五列
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("节次多选", fontSize = 12.sp, color = InkGray, modifier = Modifier.weight(1f))
                Text(formatSectionsSummary(selectedSections), fontSize = 12.sp, color = BrandGreen, fontWeight = FontWeight.Medium)
            }
            listOf(1..5, 6..10).forEach { rowRange ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowRange.forEach { sec ->
                        val active = sec in selectedSectionSet
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) BrandGreen else chipBg)
                                .clickable {
                                    selectedSections = if (active) {
                                        // 至少保留 1 节，避免发无效空掩码请求
                                        if (selectedSections.size > 1) selectedSections - sec else selectedSections
                                    } else {
                                        (selectedSections + sec).distinct().sorted()
                                    }
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "第$sec",
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) Color.White else InkDark,
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // 结果区
    LoadContent(load, onRetry = { model.loadEmptyRooms(query, force = true) }) { report ->
        // 固定仅保留适合自习的教室，过滤虚拟考场、办公室、实验室等非自习场地
        val baseItems = remember(report.items) {
            report.items.filter { it.isStudyRoom }
        }

        val buildingCounts = remember(baseItems) {
            baseItems.groupingBy { it.displayBuilding }.eachCount()
                .entries.sortedWith(compareBy(BUILDING_COMPARATOR) { it.key })
        }
        val categoryCounts = remember(baseItems) {
            baseItems.groupingBy { it.category.ifBlank { "未分类" } }.eachCount()
                .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        }

        val activeBuilding = selectedBuilding.takeIf { b -> b.isBlank() || buildingCounts.any { it.key == b } }.orEmpty()
        val activeCategory = selectedCategory.takeIf { c -> c.isBlank() || categoryCounts.any { it.key == c } }.orEmpty()

        val filtered = remember(baseItems, activeBuilding, activeCategory, keyword) {
            val kw = keyword.trim().lowercase()
            baseItems.filter { room ->
                if (activeBuilding.isNotBlank() && room.displayBuilding != activeBuilding) return@filter false
                val cat = room.category.ifBlank { "未分类" }
                if (activeCategory.isNotBlank() && cat != activeCategory) return@filter false
                if (kw.isNotBlank()) {
                    val matched = room.name.lowercase().contains(kw) ||
                        room.shortName.lowercase().contains(kw) ||
                        room.displayBuilding.lowercase().contains(kw) ||
                        room.code.lowercase().contains(kw) ||
                        cat.lowercase().contains(kw)
                    if (!matched) return@filter false
                }
                true
            }
        }

        val grouped = remember(filtered) {
            filtered.groupBy { it.displayBuilding }
                .entries
                .sortedWith(compareBy(BUILDING_COMPARATOR) { it.key })
                .map { (building, rooms) ->
                    building to rooms.sortedWith(compareBy({ it.roomSortKey.first }, { it.roomSortKey.second }))
                }
        }

        // 本地二次筛选卡（零网络请求）
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(CardWhite)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                if (grouped.isEmpty()) "共 0 间空闲教室" else "共 ${filtered.size} 间空闲教室 · ${grouped.size} 栋教学楼",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = InkGray,
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassDropdown(
                    text = if (activeBuilding.isBlank()) "全部教学楼" else activeBuilding,
                    options = listOf("" to "全部教学楼（${baseItems.size}）") +
                        buildingCounts.map { (b, c) -> b to "$b（$c）" },
                    selectedValue = activeBuilding,
                    fillWidth = true,
                    modifier = Modifier.weight(1f),
                ) { selectedBuilding = it }

                GlassDropdown(
                    text = if (activeCategory.isBlank()) "全部类别" else activeCategory,
                    options = listOf("" to "全部类别（${baseItems.size}）") +
                        categoryCounts.map { (c, n) -> c to "$c（$n）" },
                    selectedValue = activeCategory,
                    fillWidth = true,
                    modifier = Modifier.weight(1f),
                ) { selectedCategory = it }
            }

            // 关键词搜索框
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(chipBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Search, null, tint = InkGray, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (keyword.isEmpty()) {
                        Text("搜索教室名、教学楼或编号", fontSize = 13.sp, color = InkGray)
                    }
                    BasicTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.5.sp, color = InkDark),
                        cursorBrush = SolidColor(BrandGreen),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (keyword.isNotEmpty()) {
                    IconButton(onClick = { keyword = "" }, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Outlined.Close, "清空", tint = InkGray, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        if (grouped.isEmpty()) {
            val hint = if (baseItems.isEmpty()) "该时段当前校区暂无空闲自习教室" else "没有符合筛选条件的空闲教室"
            EmptyHint(hint)
        } else {
            grouped.forEach { (building, rooms) ->
                val expanded = expandedBuildings[building] == true
                BuildingGroupCard(
                    building = building,
                    rooms = rooms,
                    expanded = expanded,
                    roomCardBg = chipBg,
                    onToggle = {
                        expandedBuildings = expandedBuildings + (building to !expanded)
                    },
                )
            }
            SettingsHint("数据实时来自学校教务系统场地借用模块；部分未在教务排课的临时活动可能不在此列。")
        }
    }
}

@Composable
private fun TimeChip(label: String, selected: Boolean, bg: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) BrandGreen else bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else InkDark,
        )
    }
}

@Composable
private fun BuildingGroupCard(
    building: String,
    rooms: List<EmptyRoomItem>,
    expanded: Boolean,
    roomCardBg: Color,
    onToggle: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardWhite),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                building,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkDark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${rooms.size} 间",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = BrandGreen,
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(BrandGreenSoft)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = InkGray,
                modifier = Modifier.size(20.dp),
            )
        }

        if (expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rooms.chunked(2).forEach { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { room ->
                            RoomTile(room, roomCardBg, Modifier.weight(1f))
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoomTile(room: EmptyRoomItem, bg: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(0.5.dp, Hairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            room.displayRoomLabel,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkDark,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val seatText = room.seats?.takeIf { it in 1..999 }?.let { "${it}座" }
        val meta = listOfNotNull(seatText, room.shortCategory.takeIf { it.isNotBlank() }).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                meta,
                fontSize = 11.sp,
                color = InkMid,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
