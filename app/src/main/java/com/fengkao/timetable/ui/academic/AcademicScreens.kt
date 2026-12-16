package com.fengkao.timetable.ui.academic

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Class
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventSeat
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.data.life.CountdownStore
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.launch
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.ui.glass.GlassDropdown
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.profile.SettingsDivider
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.profile.SettingsValue
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/* ------------------------------------------------------------------ 通用部件 */

/** 页首：紧凑状态栏 + 刷新按钮（强制重新请求，不走缓存） */
@Composable
internal fun AcademicToolbar(
    load: Load<*>,
    extraText: String = "",
    trailing: @Composable RowScope.() -> Unit = {},
    onRefresh: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 30.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val base = when (load) {
            is Load.Done<*> -> "更新于 " + DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(load.at).atZone(java.time.ZoneId.systemDefault()))
            else -> "来自教务系统 · 10 分钟内不重复请求"
        }
        val text = if (extraText.isNotBlank()) "$base · $extraText" else base
        Text(text, color = InkGray, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(enabled = load !is Load.Loading, onClick = onRefresh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid, modifier = Modifier.size(18.dp))
        }
        trailing()
    }
}

/** 按加载状态分发：加载中 / 失败（可重试）/ 成功 */
@Composable
internal fun <T> LoadContent(load: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        Load.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                Text("正在从教务系统读取…", color = InkGray, fontSize = 13.sp)
            }
        }
        is Load.Failed -> SettingsSection {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("读取失败", color = InkDark, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(load.message, color = DangerFg, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = onRetry, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
                    Text("重试", color = BrandGreen)
                }
            }
        }
        is Load.Done -> content(load.data)
        Load.Idle -> Unit
    }
}

@Composable
internal fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardWhite).padding(vertical = 28.dp),
        contentAlignment = Alignment.Center) {
        Text(text, color = InkGray, fontSize = 13.sp)
    }
}

/** 学期选择：学年 + 学期两个紧凑下拉（学年已按入学年级与学制自动限定） */
@Composable
internal fun TermPicker(
    selected: TermSpec,
    settings: AppSettings,
    trailing: @Composable RowScope.() -> Unit = {},
    onSelect: (TermSpec) -> Unit,
) {
    val years = TermCalculator.academicYears(selected.xnm, settings.enrollmentYear, settings.programYears)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassDropdown(
            text = "${selected.xnm}-${selected.xnm + 1} 学年",
            options = years.map { it to "${it}-${it + 1} 学年" },
            selectedValue = selected.xnm,
            // 换学年时学期必须回到第 1 学期：上一个学年的「第 2 学期」在新学年里没有对应数据
            onPick = { y -> onSelect(TermSpec(y, 1)) },
        )
        GlassDropdown(
            text = "第 ${selected.term} 学期",
            options = listOf(1 to "第 1 学期", 2 to "第 2 学期"),
            selectedValue = selected.term,
            onPick = { t -> onSelect(TermSpec(selected.xnm, t)) },
        )
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** 去掉小数点后多余的 0：4.0 → "4"，3.5 → "3.5" */
private fun fmt(value: Double?): String = when {
    value == null -> ""
    value == value.toLong().toDouble() -> value.toLong().toString()
    else -> value.toString()
}

private fun scoreColor(score: String, numeric: Double?): Color = when {
    score.contains("缺考") || score.contains("不及格") || score.contains("作弊") -> DangerFg
    numeric == null -> InkDark
    numeric >= 90 -> BrandGreen
    numeric < 60 -> DangerFg
    else -> InkDark
}

/* ------------------------------------------------------------------ 成绩 */

@Composable
internal fun ScoresPage(model: AcademicViewModel, initialTerm: TermSpec, settings: AppSettings) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val state by model.state.collectAsState()
    var xnm by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialTerm.xnm) }
    var termNo by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialTerm.term) }
    var exporting by remember { mutableStateOf(false) }
    val term = TermSpec(xnm, termNo)
    LaunchedEffect(term) { model.loadScores(term) }
    val load = state.scores["${term.xnm}-${term.term}"] ?: Load.Idle
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TermPicker(
            selected = term,
            settings = settings,
            trailing = {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(enabled = load !is Load.Loading) { model.loadScores(term, force = true) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid, modifier = Modifier.size(18.dp))
                }
            },
        ) { xnm = it.xnm; termNo = it.term }

        LoadContent(load, onRetry = { model.loadScores(term, force = true) }) { report ->
            if (report.items.isEmpty()) {
                EmptyHint("该学期暂无成绩记录")
            } else {
                ScoreSummaryCard(
                    summary = report.summary,
                    busy = exporting,
                    onSaveGallery = {
                        exporting = true
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val bmp = ScoreImageExporter.renderBitmap(report, settings.account)
                            val ok = ScoreImageExporter.saveToGallery(context, bmp, report.label)
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                exporting = false
                                Toast.makeText(
                                    context,
                                    if (ok) "成绩单长图已保存到相册（Pictures/泥工）" else "保存失败，请检查存储权限后重试",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )
            }
        }
    }
    val doneReport = (load as? Load.Done<ScoreReport>)?.data
    if (doneReport != null && doneReport.items.isNotEmpty()) {
        SettingsSection("课程成绩（${doneReport.items.size} 门）") {
            doneReport.items.forEachIndexed { index, item ->
                ScoreRow(item)
                if (index != doneReport.items.lastIndex) SettingsDivider()
            }
        }
        SettingsHint("平均分与绩点只统计数字成绩的课程；等级制成绩（优/良/及格）不参与计算。")
    }
}

@Composable
private fun ScoreSummaryCard(
    summary: ScoreSummary,
    busy: Boolean,
    onSaveGallery: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardWhite)
            .border(0.75.dp, Hairline, RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatTile("平均分", summary.avgScore?.let { fmt(it) } ?: "—", Modifier.weight(1f))
            Box(Modifier.width(0.75.dp).fillMaxHeight().background(Hairline))
            StatTile("加权绩点", summary.avgPoint?.let { "%.2f".format(it) } ?: "—", Modifier.weight(1f))
            Box(Modifier.width(0.75.dp).fillMaxHeight().background(Hairline))
            StatTile("已修学分", fmt(summary.creditTotal).ifBlank { "—" }, Modifier.weight(1f))
        }
        HorizontalDivider(thickness = 0.5.dp, color = Hairline)
        ScoreExportBar(
            busy = busy,
            onSaveGallery = onSaveGallery,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = BrandGreen)
        Text(label, fontSize = 11.5.sp, color = InkGray, modifier = Modifier.padding(top = 1.dp))
    }
}

@Composable
private fun ScoreRow(item: ScoreItem) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.course, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = InkDark)
            val parts = buildList {
                item.credit?.let { add("${fmt(it)} 学分") }
                item.point?.let { add("绩点 %.1f".format(it)) }
                if (item.nature.isNotBlank()) add(item.nature)
                item.teacher.takeIf { it.isNotBlank() && it != "无" }?.let { add(it) }
            }
            if (parts.isNotEmpty()) Text(parts.joinToString(" · "), fontSize = 12.sp, color = InkGray, lineHeight = 17.sp)
            val extra = listOfNotNull(
                item.examNature.takeIf { it.isNotBlank() && it != "正常考试" },
                item.note.takeIf { it.isNotBlank() }?.let { "备注：$it" },
            )
            if (extra.isNotEmpty()) Text(extra.joinToString(" · "), fontSize = 12.sp, color = InkGray, lineHeight = 17.sp)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.score.ifBlank { "—" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = scoreColor(item.score, item.scoreNumeric))
            // 等级制成绩（如「良好」）在旁边补一个百分制分数
            if (item.scoreNumeric != null && item.score != fmt(item.scoreNumeric) && !item.score.contains('.'))
                Text("百分制 ${fmt(item.scoreNumeric)}", fontSize = 11.sp, color = InkGray)
            if (item.method.isNotBlank()) Text(item.method, fontSize = 11.sp, color = InkGray)
        }
    }
}

/* ------------------------------------------------------------------ 考试安排 */

private enum class ExamStatus(val label: String) { UPCOMING("待考"), TODAY("今日考试"), ENDED("已结束"), UNDATED("时间待定") }

private fun examStatus(item: ExamItem, today: LocalDate): ExamStatus {
    val text = item.date.trim().takeIf { trim -> trim.matches(Regex("""\d{4}-\d{2}-\d{2}""")) } ?: return ExamStatus.UNDATED
    val date = runCatching { LocalDate.parse(text) }.getOrNull() ?: return ExamStatus.UNDATED
    return when {
        date.isAfter(today) -> ExamStatus.UPCOMING
        date.isEqual(today) -> ExamStatus.TODAY
        else -> ExamStatus.ENDED
    }
}

private fun examDateLabel(date: String): String {
    val parsed = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return date
    return "${parsed.monthValue}月${parsed.dayOfMonth}日 周${"一二三四五六日"[parsed.dayOfWeek.value - 1]}"
}

/** 距离考试还有几天；非待考状态返回空 */
private fun daysUntil(item: ExamItem): String {
    val date = runCatching { LocalDate.parse(item.date.trim()) }.getOrNull() ?: return ""
    val days = java.time.temporal.ChronoUnit.DAYS.between(TermCalculator.today(), date)
    return when (days) {
        0L -> "就是今天"
        1L -> "明天"
        2L -> "后天"
        in 3..30 -> "${days} 天后"
        else -> ""
    }
}

@Composable
internal fun ExamsPage(model: AcademicViewModel, initialTerm: TermSpec, settings: AppSettings) {
    val context = LocalContext.current
    val state by model.state.collectAsState()
    val allManual by model.manualExams.collectAsState()
    val countdownState by model.countdowns.collectAsState()

    var xnm by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialTerm.xnm) }
    var termNo by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialTerm.term) }
    val term = TermSpec(xnm, termNo)
    val termKey = "${term.xnm}-${term.term}"

    var editingExam by remember { mutableStateOf<ExamItem?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deletingExam by remember { mutableStateOf<ExamItem?>(null) }

    LaunchedEffect(term) { model.loadExams(term) }
    val load = state.exams[termKey] ?: Load.Idle
    val manualForTerm = remember(allManual, termKey) {
        allManual.filter { it.termKey.isBlank() || it.termKey == termKey }
    }
    val importedKeys = remember(countdownState.events) {
        countdownState.events.map { it.sourceExamKey }.filter { it.isNotBlank() }.toSet()
    }

    val syncedItems = (load as? Load.Done<ExamReport>)?.data?.items.orEmpty()
    val today = TermCalculator.today()
    val mergedItems = remember(syncedItems, manualForTerm, today) {
        sortMergedExams(syncedItems + manualForTerm, today)
    }
    val upcoming = remember(mergedItems, today) {
        mergedItems.count { examStatus(it, today) == ExamStatus.UPCOMING || examStatus(it, today) == ExamStatus.TODAY }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TermPicker(
            selected = term,
            settings = settings,
            trailing = {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable(enabled = load !is Load.Loading) { model.loadExams(term, force = true) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Refresh, "刷新", tint = InkMid, modifier = Modifier.size(18.dp))
                }
            },
        ) { xnm = it.xnm; termNo = it.term }

        Row(
            Modifier.fillMaxWidth().heightIn(min = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val base = when (load) {
                is Load.Done<*> -> "更新于 " + DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(load.at).atZone(java.time.ZoneId.systemDefault()))
                else -> "来自教务系统 · 10 分钟内不重复请求"
            }
            val extraText = if (upcoming > 0) "还有 $upcoming 场待考（含手动 ${manualForTerm.size} 场）" else ""
            val statusText = if (extraText.isNotBlank()) "$base · $extraText" else base
            Text(statusText, color = InkGray, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    editingExam = null
                    showEditor = true
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp),
            ) {
                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("添加考试", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
        }
    }

    // 即使教务未登录或读取失败，只要用户手动添加了考试也要照常展示
    if (load !is Load.Done) {
        LoadContent(load, onRetry = { model.loadExams(term, force = true) }) {}
    }

    if (mergedItems.isEmpty()) {
        if (load is Load.Done) EmptyHint("该学期暂无考试安排，可点右上角「添加考试」录入四六级或自定义考试")
    } else {
        SettingsSection("考试安排（${mergedItems.size} 场）") {
            mergedItems.forEachIndexed { index, item ->
                val isImported = CountdownStore.examDedupeKey(item) in importedKeys
                ExamCard(
                    item = item,
                    today = today,
                    isInCountdown = isImported,
                    onAddToCountdown = {
                        val added = model.addExamToCountdown(item)
                        Toast.makeText(
                            context,
                            if (added) "已将「${item.course}」加入倒数日" else "已更新倒数日中的「${item.course}」",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    onEditManual = {
                        editingExam = item
                        showEditor = true
                    },
                    onDeleteManual = { deletingExam = item },
                )
                if (index != mergedItems.lastIndex) SettingsDivider()
            }
        }
    }

    if (showEditor) {
        ManualExamEditorDialog(
            initial = editingExam,
            termKey = termKey,
            onSave = { item ->
                model.saveManualExam(item)
                showEditor = false
                Toast.makeText(context, "已保存考试安排", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showEditor = false },
        )
    }

    deletingExam?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingExam = null },
            containerColor = CardWhite,
            title = { Text("删除手动考试", fontWeight = FontWeight.Bold) },
            text = { Text("确定删除「${target.course}」吗？") },
            confirmButton = {
                TextButton(onClick = {
                    model.deleteManualExam(target.id)
                    deletingExam = null
                }) { Text("删除", color = DangerFg) }
            },
            dismissButton = { TextButton(onClick = { deletingExam = null }) { Text("取消") } },
        )
    }
}

private fun sortMergedExams(list: List<ExamItem>, today: LocalDate): List<ExamItem> =
    list.sortedWith(
        compareBy<ExamItem> { item ->
            when (examStatus(item, today)) {
                ExamStatus.TODAY -> 0
                ExamStatus.UPCOMING -> 1
                ExamStatus.UNDATED -> 2
                ExamStatus.ENDED -> 3
            }
        }.thenBy { it.date }.thenBy { it.start },
    )

@Composable
private fun ExamCard(
    item: ExamItem,
    today: LocalDate,
    isInCountdown: Boolean,
    onAddToCountdown: () -> Unit,
    onEditManual: () -> Unit,
    onDeleteManual: () -> Unit,
) {
    val status = examStatus(item, today)
    val accent = when (status) {
        ExamStatus.UPCOMING -> BrandGreen
        ExamStatus.TODAY -> Color(0xFFE08A00)
        else -> InkGray
    }
    val time = when {
        item.start.isNotBlank() && item.end.isNotBlank() -> "${examDateLabel(item.date)}  ${item.start}–${item.end}"
        item.start.isNotBlank() -> "${examDateLabel(item.date)}  ${item.start}"
        item.date.matches(Regex("""\d{4}-\d{2}-\d{2}""")) -> examDateLabel(item.date)
        else -> item.timeRaw.ifBlank { "时间待定" }
    }
    val hasValidDate = item.date.trim().matches(Regex("""\d{4}-\d{2}-\d{2}"""))

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.course, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
                if (item.manual) StatusTag("手动", Color(0xFF174B8E))
                StatusTag(status.label, accent)
                if (item.retake) StatusTag("重修", InkGray)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Schedule, null, tint = accent, modifier = Modifier.size(18.dp))
                Text(time, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = InkDark)
                val left = daysUntil(item)
                if (left.isNotEmpty() && status != ExamStatus.ENDED) Text(left, fontSize = 12.sp, color = accent)
            }
            ExamLine(Icons.Outlined.Place, "地点", listOf(item.room, item.campus).filter { it.isNotBlank() }.joinToString(" · "))
            if (item.seat.isNotBlank()) ExamLine(Icons.Outlined.EventSeat, "座位", item.seat)
            if (item.method.isNotBlank() || item.examName.isNotBlank()) {
                ExamLine(Icons.Outlined.Class, "方式", listOf(item.method, item.examName).filter { it.isNotBlank() }.joinToString(" · "))
            }
            if (item.teacher.isNotBlank()) ExamLine(Icons.Outlined.Person, "教师", listOf(item.teacher, item.className).filter { it.isNotBlank() }.joinToString(" · "))
            if (item.note.isNotBlank()) ExamLine(Icons.Outlined.Notes, "备注", item.note)

            if (hasValidDate || item.manual) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (item.manual) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Hairline.copy(alpha = 0.5f))
                                .clickable(onClick = onEditManual)
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Outlined.Edit, null, tint = InkMid, modifier = Modifier.size(13.dp))
                            Text("编辑", fontSize = 11.5.sp, color = InkMid)
                        }
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(DangerFg.copy(alpha = 0.10f))
                                .clickable(onClick = onDeleteManual)
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Outlined.Delete, null, tint = DangerFg, modifier = Modifier.size(13.dp))
                            Text("删除", fontSize = 11.5.sp, color = DangerFg)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (hasValidDate) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BrandGreenSoft)
                                .clickable(onClick = onAddToCountdown)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                if (isInCountdown) Icons.Outlined.Check else Icons.Outlined.EventAvailable,
                                null,
                                tint = BrandGreen,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                if (isInCountdown) "已在倒数日" else "加入倒数日",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = BrandGreen,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val EXAM_PRESETS = listOf(
    "英语四级 (CET-4)",
    "英语六级 (CET-6)",
    "期末考试",
    "计算机二级",
    "考研初试",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManualExamEditorDialog(
    initial: ExamItem?,
    termKey: String,
    onSave: (ExamItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var course by remember { mutableStateOf(initial?.course.orEmpty()) }
    var examType by remember { mutableStateOf(initial?.examName ?: "手动录入") }
    var date by remember {
        mutableStateOf(
            runCatching { LocalDate.parse(initial?.date.orEmpty()) }.getOrNull()
                ?: TermCalculator.today().plusDays(14),
        )
    }
    var startTime by remember { mutableStateOf(initial?.start ?: "09:00") }
    var endTime by remember { mutableStateOf(initial?.end ?: "11:20") }
    var room by remember { mutableStateOf(initial?.room.orEmpty()) }
    var campus by remember { mutableStateOf(initial?.campus ?: "莲花街校区") }
    var seat by remember { mutableStateOf(initial?.seat.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var showDatePicker by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 640.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(CardWhite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (initial == null) "手动新增考试" else "编辑考试安排",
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
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("常用考试模板（点击快速填入）", fontSize = 12.sp, color = InkGray)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EXAM_PRESETS.forEach { preset ->
                        Text(
                            preset,
                            fontSize = 11.5.sp,
                            color = BrandGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BrandGreenSoft)
                                .clickable {
                                    course = preset
                                    when {
                                        preset.contains("四级") -> {
                                            startTime = "09:00"; endTime = "11:20"; examType = "全国大学英语四级"
                                        }
                                        preset.contains("六级") -> {
                                            startTime = "15:00"; endTime = "17:25"; examType = "全国大学英语六级"
                                        }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = course,
                    onValueChange = { course = it },
                    singleLine = true,
                    label = { Text("考试科目 / 名称 *") },
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.75.dp, Hairline, RoundedCornerShape(12.dp))
                        .clickable { showDatePicker = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("考试日期", fontSize = 13.5.sp, color = InkMid, modifier = Modifier.weight(1f))
                    Text("${examDateLabel(date.toString())} ($date)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = BrandGreen)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = startTime,
                        onValueChange = { startTime = it },
                        singleLine = true,
                        label = { Text("开始时间") },
                        placeholder = { Text("09:00") },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = endTime,
                        onValueChange = { endTime = it },
                        singleLine = true,
                        label = { Text("结束时间") },
                        placeholder = { Text("11:20") },
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = room,
                        onValueChange = { room = it },
                        singleLine = true,
                        label = { Text("考场教室") },
                        placeholder = { Text("例如 3-201") },
                        modifier = Modifier.weight(1.3f),
                    )
                    OutlinedTextField(
                        value = seat,
                        onValueChange = { seat = it },
                        singleLine = true,
                        label = { Text("座位号") },
                        placeholder = { Text("可选") },
                        modifier = Modifier.weight(0.7f),
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("校区：", fontSize = 13.sp, color = InkMid)
                    listOf("莲花街校区", "嵩山路校区", "校外考点").forEach { c ->
                        val active = campus == c
                        Text(
                            c.removeSuffix("校区"),
                            fontSize = 12.sp,
                            color = if (active) Color.White else InkMid,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) BrandGreen else Hairline.copy(alpha = 0.5f))
                                .clickable { campus = c }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（准考证号/携带物品等）") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Button(
                onClick = {
                    val trimmed = course.trim()
                    if (trimmed.isBlank()) {
                        Toast.makeText(context, "请填写考试名称", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    onSave(
                        ExamItem(
                            course = trimmed,
                            examName = examType.trim(),
                            date = date.toString(),
                            start = startTime.trim(),
                            end = endTime.trim(),
                            timeRaw = "${date} ${startTime.trim()}-${endTime.trim()}",
                            room = room.trim(),
                            campus = campus.trim(),
                            seat = seat.trim(),
                            method = "手动添加",
                            teacher = "",
                            className = "",
                            credit = "",
                            retake = false,
                            id = initial?.id?.takeIf { it.isNotBlank() } ?: "mex_${UUID.randomUUID().toString().take(10)}",
                            manual = true,
                            note = note.trim(),
                            termKey = initial?.termKey?.takeIf { it.isNotBlank() } ?: termKey,
                        ),
                    )
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Text("保存考试", fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { ms ->
                        date = Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("确定", color = BrandGreen) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("取消") } },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun ExamLine(icon: ImageVector, label: String, value: String) {
    if (value.isBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = InkGray, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 12.sp, color = InkGray, modifier = Modifier.width(30.dp))
        Text(value, fontSize = 13.sp, color = InkMid)
    }
}

@Composable
internal fun StatusTag(text: String, tint: Color) {
    Text(text, fontSize = 11.sp, color = tint,
        modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(tint.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp))
}

/* ------------------------------------------------------------------ 调课通知 */

@Composable
internal fun MessagesPage(model: AcademicViewModel) {
    val state by model.state.collectAsState()
    LaunchedEffect(Unit) { model.loadMessages() }
    val doneItems = (state.messages as? Load.Done<List<MessageItem>>)?.data
    val summary = if (doneItems != null && doneItems.isNotEmpty()) {
        val unread = doneItems.count { it.unread }
        "共 ${doneItems.size} 条" + if (unread > 0) " · 未读 $unread 条" else ""
    } else ""
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AcademicToolbar(state.messages, extraText = summary) { model.loadMessages(force = true) }
        LoadContent(state.messages, onRetry = { model.loadMessages(force = true) }) { items ->
            if (items.isEmpty()) {
                EmptyHint("暂无调课通知")
            } else {
                // 按日期分组，便于按时间浏览（groupBy 保持原顺序）
                val groups = items.groupBy { it.time.take(10) }
                SettingsSection {
                    groups.forEach { (day, list) ->
                        Text(day, fontSize = 12.sp, color = InkGray,
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp))
                        list.forEach { MessageRow(it) }
                    }
                    Box(Modifier.fillMaxWidth().height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun MessageRow(item: MessageItem) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(8.dp).align(Alignment.Top).padding(top = 6.dp).clip(CircleShape)
            .background(if (item.unread) BrandGreen else Color.Transparent))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.time.take(16), fontSize = 12.sp, color = InkGray)
            Text(item.content, fontSize = 14.sp, color = InkDark, lineHeight = 21.sp)
        }
    }
}

