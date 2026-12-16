package com.fengkao.timetable.ui.xuexitong

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fengkao.timetable.data.xuexitong.SubmitState
import com.fengkao.timetable.data.xuexitong.TaskKind
import com.fengkao.timetable.data.xuexitong.TaskStatus
import com.fengkao.timetable.data.xuexitong.WorkTask
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.profile.SettingsHint
import com.fengkao.timetable.ui.profile.SettingsItem
import com.fengkao.timetable.ui.profile.SettingsSection
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.appBackground
import kotlinx.coroutines.delay

/**
 * 「学习」主页的学习通与教务整合分区：
 * 学习通待办与异动（已登录时展示） → 教务查询 → 学习通通知/入口 → 学习通登录（未登录或失效时展示）。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun XuexitongStudySections(
    main: MainViewModel,
    model: XuexitongViewModel,
    onOpenAccount: () -> Unit = {},
    onOpenWorkList: () -> Unit = {},
    academicSection: @Composable () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val mainState by main.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showNoticeCenter by rememberSaveable { mutableStateOf(false) }
    // 提交状态筛选：0 全部 / 1 未提交（含未标注）/ 2 已提交
    var taskFilter by rememberSaveable { mutableStateOf(0) }

    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(Unit) { model.enter() }
    // 通知 / 桌面组件点击 → 直接展开通知中心
    LaunchedEffect(mainState.openNoticesRequested) {
        if (mainState.openNoticesRequested) {
            showNoticeCenter = true
            main.consumeOpenNotices()
        }
    }

    val courses = remember(mainState.schedule, mainState.settings.customCourses) {
        (mainState.schedule?.courses.orEmpty()) + mainState.settings.customCourses.map { it.toCourseBlock() }
    }
    // 主页入口统计与清单页共用同一份去噪口径，保证计数一致
    val cleanedWorks = remember(state.works, now) { cleanWorks(state.works, now) }
    val pendingWorks = remember(cleanedWorks) { cleanedWorks.filter { !it.submitted } }
    val useWorks = state.works.isNotEmpty()

    // 兜底：通知派生的待办（老逻辑）
    val activeTasks = state.tasks.filter {
        !it.longWindow && it.status != TaskStatus.CLOSED
    }
    val shownTasks = when (taskFilter) {
        1 -> activeTasks.filter { it.submitState != SubmitState.SUBMITTED }
        2 -> activeTasks.filter { it.submitState == SubmitState.SUBMITTED }
        else -> activeTasks
    }
    val todoCount = if (useWorks) pendingWorks.size else activeTasks.size

    // ── ① 待办：作业、签到、考试公告（仅在已登录时置顶展示，未登录时直接置顶教务查询）
    if (state.loggedIn) {
        if (useWorks) {
            val hwPending = pendingWorks.count { it.kind == TaskKind.HOMEWORK }
            val examPending = pendingWorks.count { it.kind == TaskKind.EXAM }
            val taskPending = pendingWorks.count { it.kind == TaskKind.TASK }
            val pendingCourses = pendingWorks.map { it.courseName.ifBlank { "其他课程" } }.distinct().size
            val subtitle = if (pendingWorks.isEmpty()) {
                "当前没有待交作业或考试"
            } else {
                buildList {
                    if (hwPending > 0) add("作业 $hwPending 项")
                    if (examPending > 0) add("考试 $examPending 场")
                    if (taskPending > 0) add("限时任务 $taskPending 项")
                }.joinToString(" · ") + "（共 $pendingCourses 门课）"
            }
            // 与下方教务查询卡统一尺寸样式：点进去才是完整清单
            SettingsSection {
                SettingsItem(
                    title = "学习通未完成集合",
                    icon = Icons.Outlined.TaskAlt,
                    subtitle = subtitle,
                ) {
                    onOpenWorkList()
                }
            }
        } else if (todoCount > 0) {
            SectionTitle("待办 · 作业（$todoCount）")
            Row(
                Modifier.fillMaxWidth().padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 胶囊只写状态名：张数在标题里已有，格子里再挂数字反而看不清
                TaskFilterPill("全部", selected = taskFilter == 0) { taskFilter = 0 }
                TaskFilterPill("未提交", selected = taskFilter == 1) { taskFilter = 1 }
                TaskFilterPill("已提交", selected = taskFilter == 2) { taskFilter = 2 }
            }
        }
        if (!useWorks && shownTasks.isEmpty()) {
            EmptyCard(if (state.busy) "正在获取作业列表…" else "暂无待办作业，保持就好")
        } else if (!useWorks) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shownTasks.forEach { task ->
                    TaskCard(
                        task = task,
                        courses = courses,
                        now = now,
                        onOpenChaoxing = { XuexitongLauncher.open(context) },
                    )
                }
            }
        }

        if (state.changes.isNotEmpty()) {
            SectionTitle("课表异动（${state.changes.size}）")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.changes.forEach { change ->
                    ChangeCard(
                        change = change,
                        onApply = { main.applyScheduleChange(change) },
                        onOpenChaoxing = { XuexitongLauncher.open(context) },
                    )
                }
            }
            SettingsHint("点「应用」会回到课程页，把新时间涂成待确认的色块，确认后才写入课表。")
        }
    }

    // ── ② 教务查询
    academicSection()

    state.message?.let { SettingsHint(it, state.error) }

    if (showNoticeCenter) {
        NoticeCenterSheet(
            notices = state.notices,
            locallyReadIds = state.locallyReadIds,
            archivedIds = state.archivedIds,
            unreadCount = state.unreadCount,
            lastFetchAt = state.lastFetchAt,
            loggedIn = state.loggedIn,
            sessionExpired = state.sessionExpired,
            busy = state.busy,
            courses = courses,
            now = now,
            onDismiss = { showNoticeCenter = false },
            onRefresh = { model.refresh() },
            onMarkAllRead = { model.markAllRead() },
            onMarkRead = model::markRead,
            onArchive = model::archive,
            onUnarchive = model::unarchive,
            onArchiveRead = { model.archiveRead() },
            onConnect = {
                showNoticeCenter = false
                onOpenAccount()
            },
            onOpenChaoxing = { XuexitongLauncher.open(context) },
            onApplyChange = { change ->
                showNoticeCenter = false
                main.applyScheduleChange(change)
            },
        )
    }
}

private val EXPIRED_WORK_TEXT_RE = Regex("已截止|已结束|已过期|已失效|已关闭")
private val NOISY_TASK_LABELS = setOf("抢答", "选人", "投票", "评分", "主题讨论", "分组讨论")

private data class CourseWorkGroup(
    val courseName: String,
    val items: List<WorkTask>,
    val pendingCount: Int,
    val nearestDeadline: Long?,
)

/**
 * 识别噪音条目：
 * 1) 抢答/选人/投票等无期限或非限时提交型的课堂互动活动；
 * 2) 已经逾期的历史未交项（避免陈年过期作业长期霸占待办）。
 */
private fun isNoisyWork(work: WorkTask, now: Long): Boolean {
    if (work.kind == TaskKind.TASK) {
        if (work.deadlineMillis == null) return true
        if (work.statusText in NOISY_TASK_LABELS || work.title in NOISY_TASK_LABELS) return true
    }
    if (!work.submitted) {
        if (work.deadlineMillis != null && work.deadlineMillis <= now) return true
        if (EXPIRED_WORK_TEXT_RE.containsMatchIn(work.statusText) ||
            EXPIRED_WORK_TEXT_RE.containsMatchIn(work.startText)
        ) {
            return true
        }
    }
    return false
}

private fun cleanWorks(works: List<WorkTask>, now: Long): List<WorkTask> =
    works.filterNot { isNoisyWork(it, now) }
        .distinctBy { Triple(it.courseName, it.title, it.kind) }

private fun groupWorksByCourse(items: List<WorkTask>): List<CourseWorkGroup> =
    items.groupBy { it.courseName.ifBlank { "其他课程" } }
        .map { (course, raw) ->
            val sorted = raw.sortedWith(
                compareBy<WorkTask>(
                    { it.submitted },
                    { it.deadlineMillis == null },
                    { it.deadlineMillis ?: Long.MAX_VALUE },
                    { it.title },
                ),
            )
            CourseWorkGroup(
                courseName = course,
                items = sorted,
                pendingCount = sorted.count { !it.submitted },
                nearestDeadline = sorted.filter { !it.submitted }.mapNotNull { it.deadlineMillis }.minOrNull(),
            )
        }
        .sortedWith(
            compareBy<CourseWorkGroup>(
                { it.pendingCount == 0 },
                { it.nearestDeadline == null },
                { it.nearestDeadline ?: Long.MAX_VALUE },
                { -it.pendingCount },
                { it.courseName },
            ),
        )

private fun formatDeadlineHint(deadline: Long?, now: Long): String? {
    if (deadline == null) return null
    val left = deadline - now
    if (left <= 0L) return "已截止"
    val hours = left / 3_600_000L
    val days = left / 86_400_000L
    return when {
        hours < 1L -> "剩 ${(left / 60_000L).coerceAtLeast(1L)} 分钟"
        hours < 24L -> "剩 $hours 小时"
        days < 7L -> "剩 $days 天"
        else -> java.time.Instant.ofEpochMilli(deadline)
            .atZone(java.time.ZoneId.of("Asia/Shanghai"))
            .format(java.time.format.DateTimeFormatter.ofPattern("M月d日 HH:mm", java.util.Locale.CHINA))
    }
}

/**
 * 「学习通未完成集合」二级页面：按课程折叠分组，剥离无期限课堂互动与逾期噪音。
 */
@Composable
internal fun XuexitongWorkListPage(
    model: XuexitongViewModel,
    onBack: () -> Unit,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(60_000)
            value = System.currentTimeMillis()
        }
    }
    var showAll by rememberSaveable { mutableStateOf(false) }

    val cleanedWorks = remember(state.works, now) { cleanWorks(state.works, now) }
    val pendingItems = remember(cleanedWorks) { cleanedWorks.filter { !it.submitted } }
    val activeList = if (showAll) cleanedWorks else pendingItems
    val groups = remember(activeList) { groupWorksByCourse(activeList) }
    var expandedCourses by rememberSaveable(showAll) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    fun isExpanded(course: String): Boolean = expandedCourses[course] ?: (groups.size == 1)

    Column(
        Modifier.fillMaxSize()
            .background(appBackground())
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(
                    androidx.compose.material.icons.Icons.AutoMirrored.Outlined.ArrowBack,
                    "返回", tint = InkDark, modifier = Modifier.size(24.dp),
                )
            }
            Text(
                "学习通未完成集合",
                color = InkDark, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text("未交 ${pendingItems.size} 项", color = InkGray, fontSize = 12.sp)
        }

        // 单排精简筛选栏：未交 / 全部（含已交）+ 一键展开/收起
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TaskFilterPill("未交 (${pendingItems.size})", selected = !showAll) { showAll = false }
            TaskFilterPill("全部 (${cleanedWorks.size})", selected = showAll) { showAll = true }
            Spacer(Modifier.weight(1f))
            if (groups.size > 1) {
                val allExpanded = groups.all { isExpanded(it.courseName) }
                TextButton(
                    onClick = {
                        val target = !allExpanded
                        expandedCourses = groups.associate { it.courseName to target }
                    },
                ) {
                    Text(
                        if (allExpanded) "全部收起" else "全部展开",
                        fontSize = 12.5.sp,
                        color = BrandGreen,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        if (groups.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    if (showAll) "暂无有效作业或考试记录" else "太棒了，当前没有未完成的作业或考试",
                    color = InkGray,
                    fontSize = 13.sp,
                )
            }
        } else {
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 6.dp, bottom = navBottom + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(groups.size, key = { groups[it].courseName }) { index ->
                    val group = groups[index]
                    val expanded = isExpanded(group.courseName)
                    CourseWorkGroupCard(
                        group = group,
                        expanded = expanded,
                        now = now,
                        onToggle = {
                            expandedCourses = expandedCourses + (group.courseName to !expanded)
                        },
                        onOpen = { work ->
                            XuexitongLauncher.openTask(context, work.url, work.title)
                        },
                    )
                }
            }
        }
    }
}

/** 课程折叠分组卡片 */
@Composable
private fun CourseWorkGroupCard(
    group: CourseWorkGroup,
    expanded: Boolean,
    now: Long,
    onToggle: () -> Unit,
    onOpen: (WorkTask) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CardWhite),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    group.courseName,
                    color = InkDark,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val nearestText = formatDeadlineHint(group.nearestDeadline, now)
                val meta = if (group.pendingCount > 0) {
                    if (nearestText != null) "共 ${group.items.size} 项 · 最近 $nearestText" else "共 ${group.items.size} 项"
                } else {
                    "共 ${group.items.size} 项 · 已全部完成"
                }
                Text(meta, color = InkGray, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (group.pendingCount > 0) {
                Text(
                    "${group.pendingCount} 未交",
                    color = Color(0xFFD64541),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0x1AD64541))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            } else {
                Text(
                    "已交齐",
                    color = BrandGreen,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(BrandGreenSoft)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = InkGray,
                modifier = Modifier.size(20.dp),
            )
        }

        if (expanded) {
            HorizontalDivider(color = Hairline, thickness = 0.5.dp)
            Column(Modifier.fillMaxWidth()) {
                group.items.forEachIndexed { idx, work ->
                    CourseWorkRow(work = work, now = now, onClick = { onOpen(work) })
                    if (idx != group.items.lastIndex) {
                        HorizontalDivider(
                            Modifier.padding(start = 16.dp),
                            color = Hairline,
                            thickness = 0.5.dp,
                        )
                    }
                }
            }
        }
    }
}

/** 课内单条待办/已完成行 */
@Composable
private fun CourseWorkRow(
    work: WorkTask,
    now: Long,
    onClick: () -> Unit,
) {
    val kindLabel = when (work.kind) {
        TaskKind.EXAM -> "考试"
        TaskKind.TASK -> "限时"
        TaskKind.HOMEWORK -> "作业"
    }
    val kindColor = when (work.kind) {
        TaskKind.EXAM -> Color(0xFFD64541)
        TaskKind.TASK -> Color(0xFF1560BD)
        TaskKind.HOMEWORK -> BrandGreen
    }
    val countdown = formatDeadlineHint(work.deadlineMillis, now)
    val urgent = !work.submitted && work.deadlineMillis != null && (work.deadlineMillis - now) in 1 until 86_400_000L
    val exactDate = work.deadlineMillis?.let { millis ->
        java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.of("Asia/Shanghai"))
            .format(java.time.format.DateTimeFormatter.ofPattern("M月d日 HH:mm", java.util.Locale.CHINA))
    } ?: work.startText.takeIf { it.isNotBlank() }

    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    kindLabel,
                    color = kindColor,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(kindColor.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                Text(
                    work.title,
                    color = InkDark,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            val sub = when {
                work.submitted -> exactDate?.let { "截止 $it" } ?: work.statusText.ifBlank { "已提交" }
                countdown != null && exactDate != null -> "$countdown · $exactDate"
                exactDate != null -> exactDate
                else -> work.statusText.ifBlank { "无截止时间" }
            }
            Text(
                sub,
                color = if (urgent) Color(0xFFD64541) else InkGray,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (work.submitted) {
            Text(
                "已提交",
                color = BrandGreen,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
            )
        } else {
            Text(
                if (work.kind == TaskKind.EXAM) "去查看 ↗" else "去提交 ↗",
                color = Color(0xFF1560BD),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 空状态：与课表卡片同款白底圆角 */
@Composable
private fun EmptyCard(text: String) {
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(com.fengkao.timetable.ui.theme.CardWhite).padding(vertical = 26.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, color = InkGray)
    }
}

/** 待办筛选胶囊：与卡片同色系，选中态用深色底 */
@Composable
private fun TaskFilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) com.fengkao.timetable.ui.theme.InkDark else com.fengkao.timetable.ui.theme.CardWhite
    val fg = if (selected) com.fengkao.timetable.ui.theme.CardWhite else InkGray
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        color = fg,
        maxLines = 1,
        modifier = Modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(999.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = InkGray, fontSize = 13.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 2.dp))
}

