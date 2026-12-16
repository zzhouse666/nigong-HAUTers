package com.fengkao.timetable.ui.academic

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAlarm
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.AcademicRepository
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.academic.CourseGrabManager
import com.fengkao.timetable.data.academic.GrabTaskItem
import com.fengkao.timetable.data.academic.GrabTaskStatus
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.ui.glass.GlassDropdown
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
import com.fengkao.timetable.ui.theme.IsDark
import kotlinx.coroutines.launch
import org.json.JSONObject

private data class SelectableCourse(
    val jxbId: String,
    val kchId: String,
    val xkkzId: String,
    val doJxbId: String,
    val name: String,
    val teacher: String,
    val credit: String,
    val selected: String,
    val capacity: String,
    val time: String,
    val place: String,
    val stateText: String,
) {
    val isFull: Boolean
        get() {
            val s = selected.toIntOrNull() ?: return false
            val c = capacity.toIntOrNull() ?: return false
            return c > 0 && s >= c
        }
}

/**
 * 教务自主选课中心 & 守护式自动抢课队列。
 */
@Composable
internal fun CourseSelectionScreen(
    initialTerm: TermSpec,
    settings: AppSettings,
) {
    val context = LocalContext.current
    val app = context.applicationContext as TimetableApp
    val repo = remember(app) { AcademicRepository(app, app.container.settings) }
    val grabManager: CourseGrabManager = remember(app) { app.container.courseGrab }
    val grabState by grabManager.state.collectAsState()
    val scope = rememberCoroutineScope()

    var seg by rememberSaveable { mutableIntStateOf(0) } // 0 可选课程 / 1 已选课程 / 2 抢课队列
    var keyword by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var closedMessage by remember { mutableStateOf<String?>(null) }
    var availableList by remember { mutableStateOf<List<SelectableCourse>>(emptyList()) }
    var selectedList by remember { mutableStateOf<List<SelectableCourse>>(emptyList()) }
    var dropConfirmTarget by remember { mutableStateOf<SelectableCourse?>(null) }
    var showWebFallback by remember { mutableStateOf(false) }

    fun loadData(tabIndex: Int = seg) {
        scope.launch {
            busy = true
            errorMsg = null
            try {
                if (tabIndex == 0) {
                    val obj = repo.selectionList(initialTerm.xnm, initialTerm.term, keyword.trim())
                    val closed = obj.optBoolean("window_closed", false)
                    val msg = obj.optString("message")
                    closedMessage = if (closed) msg.ifBlank { "当前不在选课时间段" } else null
                    availableList = parseCoursesArray(obj)
                    if (!closed && availableList.isEmpty() && msg.isNotBlank()) errorMsg = msg
                } else if (tabIndex == 1) {
                    val obj = repo.selectedCourses(initialTerm.xnm, initialTerm.term)
                    selectedList = parseCoursesArray(obj)
                }
            } catch (e: Exception) {
                errorMsg = e.message?.takeIf { it.isNotBlank() } ?: "读取选课信息失败"
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(seg) {
        if (seg == 0 || seg == 1) loadData(seg)
    }

    // 顶部分段切换 + 搜索区收拢成紧凑头部
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardWhite)
                    .border(0.75.dp, Hairline, RoundedCornerShape(14.dp))
                    .padding(3.dp),
            ) {
                val tabs = listOf(
                    "可选课程",
                    "已选课程",
                    "抢课(${grabState.tasks.size})",
                )
                tabs.forEachIndexed { i, title ->
                    val active = seg == i
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (active) BrandGreen else Color.Transparent)
                            .clickable { seg = i }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            title,
                            fontSize = 12.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) Color.White else InkMid,
                        )
                    }
                }
            }

            IconButton(
                onClick = { showWebFallback = true },
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CardWhite),
            ) {
                Icon(Icons.Outlined.OpenInBrowser, "打开教务选课原网页", tint = BrandGreen, modifier = Modifier.size(20.dp))
            }
        }
        if (seg == 0) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    singleLine = true,
                    placeholder = { Text("课程名关键词（留空查当前轮次）", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = InkGray, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = { loadData(0) },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                ) {
                    Text(if (busy) "加载中" else "查询", fontSize = 13.sp)
                }
            }
        }
    }

    when (seg) {
        0 -> {
            if (closedMessage != null) {
                SettingsSection("选课窗口状态") {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(closedMessage!!, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE08A00))
                        Text(
                            "为避免账号在非选课期反复提交触发教务风控，客户端不会在窗口关闭时硬刷请求；若教务刚开放可点右侧网页图标进入原页面核实。",
                            fontSize = 12.sp,
                            color = InkGray,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            errorMsg?.let { err ->
                SettingsHint(err, error = true)
            }

            if (busy && availableList.isEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                    Spacer(Modifier.width(8.dp))
                    Text("正在拉取可选课程…", fontSize = 13.sp, color = InkGray)
                }
            } else if (availableList.isEmpty() && closedMessage == null) {
                EmptyHint("暂无可选课程数据，可尝试输入课程名筛选或打开教务原网页核对")
            } else {
                SettingsSection("可选教学班（${availableList.size} 个）") {
                    availableList.forEachIndexed { idx, c ->
                        SelectableCourseCard(
                            course = c,
                            onSelect = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val res = repo.selectCourse(c.jxbId, c.kchId, c.xkkzId, initialTerm.xnm, initialTerm.term)
                                        val msg = res.optString("message").ifBlank { "操作已提交" }
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        if (res.optBoolean("ok")) loadData(0)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, e.message ?: "选课请求失败", Toast.LENGTH_LONG).show()
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            onAddToGrab = {
                                grabManager.addOrResumeTask(
                                    GrabTaskItem(
                                        jxbId = c.jxbId,
                                        kchId = c.kchId,
                                        xkkzId = c.xkkzId,
                                        name = c.name,
                                        teacher = c.teacher,
                                        time = c.time,
                                        place = c.place,
                                        credit = c.credit,
                                        xnm = initialTerm.xnm,
                                        term = initialTerm.term,
                                    ),
                                )
                                Toast.makeText(context, "已将「${c.name}」加入抢课队列", Toast.LENGTH_SHORT).show()
                                seg = 2
                            },
                        )
                        if (idx != availableList.lastIndex) SettingsDivider()
                    }
                }
            }
        }

        1 -> {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("当前已选课程列表（退课前会弹出二次确认）", fontSize = 12.sp, color = InkGray, modifier = Modifier.weight(1f))
                IconButton(onClick = { loadData(1) }, enabled = !busy) {
                    Icon(Icons.Outlined.Refresh, "刷新已选", tint = InkMid)
                }
            }
            errorMsg?.let { SettingsHint(it, error = true) }
            if (busy && selectedList.isEmpty()) {
                Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = BrandGreen)
                }
            } else if (selectedList.isEmpty()) {
                EmptyHint("暂无已选课程记录")
            } else {
                SettingsSection("已选课程（${selectedList.size} 门）") {
                    selectedList.forEachIndexed { idx, c ->
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
                                if (c.credit.isNotBlank()) Text("${c.credit} 学分", fontSize = 12.sp, color = BrandGreen)
                            }
                            Text(
                                listOf(c.teacher, c.time, c.place).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "教学班 ${c.jxbId}" },
                                fontSize = 12.sp,
                                color = InkGray,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                OutlinedButton(
                                    onClick = { dropConfirmTarget = c },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("退选此课", color = DangerFg, fontSize = 12.sp)
                                }
                            }
                        }
                        if (idx != selectedList.lastIndex) SettingsDivider()
                    }
                }
            }
        }

        else -> {
            // 抢课队列总控与任务列表
            Column(
                Modifier
                    .fillMaxWidth()
                    .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (grabState.running) "自动抢课监听运行中" else "抢课引擎待命",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (grabState.running) BrandGreen else InkDark,
                        )
                        Text(
                            "每轮现取动态 do_jxb_id · 间隔 ${grabState.intervalSec} 秒 + 随机抖动防风控",
                            fontSize = 11.5.sp,
                            color = InkGray,
                        )
                    }
                    GlassDropdown(
                        text = "每 ${grabState.intervalSec} 秒",
                        options = listOf(3, 5, 8, 12, 20).map { it to "每 $it 秒" },
                        selectedValue = grabState.intervalSec,
                        onPick = { grabManager.setIntervalSec(it) },
                    )
                }

                Button(
                    onClick = { if (grabState.running) grabManager.stopEngine() else grabManager.startEngine() },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (grabState.running) DangerFg else BrandGreen,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(if (grabState.running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (grabState.running) "停止全部抢课" else "开始监听抢课", fontWeight = FontWeight.SemiBold)
                }
            }

            if (grabState.tasks.isEmpty()) {
                EmptyHint("抢课队列为空，请在「可选课程」中点「加入抢课」")
            } else {
                SettingsSection("队列任务（${grabState.tasks.size} 门）") {
                    grabState.tasks.forEachIndexed { idx, task ->
                        val tint = when (task.status) {
                            GrabTaskStatus.SUCCESS -> BrandGreen
                            GrabTaskStatus.RUNNING -> Color(0xFF2563EB)
                            GrabTaskStatus.PAUSED -> InkGray
                            GrabTaskStatus.PENDING -> Color(0xFFE08A00)
                        }
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(task.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
                                StatusTag(task.status.label, tint)
                            }
                            Text(
                                "已试 ${task.attempts} 轮 · ${task.lastMessage}",
                                fontSize = 12.sp,
                                color = InkMid,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (task.status != GrabTaskStatus.SUCCESS) {
                                    OutlinedButton(
                                        onClick = { grabManager.toggleTaskPause(task.jxbId) },
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(if (task.status == GrabTaskStatus.PAUSED) "恢复" else "暂停", fontSize = 12.sp, color = InkDark)
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick = { grabManager.removeTask(task.jxbId) }) {
                                    Icon(Icons.Outlined.Delete, "移除", tint = DangerFg, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        if (idx != grabState.tasks.lastIndex) SettingsDivider()
                    }
                }
            }

            if (grabState.logs.isNotEmpty()) {
                SettingsSection("抢课实时日志") {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("最近 ${grabState.logs.size} 条", fontSize = 12.sp, color = InkGray)
                            TextButton(onClick = { grabManager.clearLogs() }) { Text("清空", fontSize = 12.sp, color = BrandGreen) }
                        }
                        grabState.logs.take(15).forEach { l ->
                            Text(l, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = InkMid)
                        }
                    }
                }
            }
        }
    }

    // 退课二次确认
    dropConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { dropConfirmTarget = null },
            containerColor = CardWhite,
            title = { Text("确认退选课程", fontWeight = FontWeight.Bold) },
            text = { Text("确定向教务系统提交退选「${target.name}」吗？退课操作会立即生效，请谨慎操作。") },
            confirmButton = {
                TextButton(onClick = {
                    val item = target
                    dropConfirmTarget = null
                    scope.launch {
                        busy = true
                        try {
                            val res = repo.dropCourse(item.jxbId, item.kchId, item.xkkzId, item.doJxbId, initialTerm.xnm, initialTerm.term)
                            Toast.makeText(context, res.optString("message").ifBlank { "已提交退课" }, Toast.LENGTH_LONG).show()
                            loadData(1)
                        } catch (e: Exception) {
                            Toast.makeText(context, e.message ?: "退课失败", Toast.LENGTH_LONG).show()
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("确认退课", color = DangerFg, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { dropConfirmTarget = null }) { Text("取消") } },
        )
    }

    if (showWebFallback) {
        CourseSelectionWebDialog(
            onDismiss = { showWebFallback = false },
        )
    }
}

@Composable
private fun SelectableCourseCard(
    course: SelectableCourse,
    onSelect: () -> Unit,
    onAddToGrab: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(course.name, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
            if (course.capacity.isNotBlank()) {
                val capLabel = "${course.selected.ifBlank { "?" }}/${course.capacity}"
                StatusTag(if (course.isFull) "已满 $capLabel" else "余量 $capLabel", if (course.isFull) DangerFg else BrandGreen)
            }
        }
        val meta = listOf(
            course.teacher,
            course.credit.takeIf { it.isNotBlank() }?.let { "${it}学分" } ?: "",
            course.time,
            course.place,
        ).filter { it.isNotBlank() }.joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(meta, fontSize = 12.sp, color = InkGray, lineHeight = 17.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onAddToGrab,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.AddAlarm, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("加入抢课", fontSize = 12.5.sp, color = BrandGreen)
            }
            Button(
                onClick = onSelect,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.CheckCircle, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("立即选课", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CourseSelectionWebDialog(
    onDismiss: () -> Unit,
) {
    val targetUrl = "https://jwglxt.haut.edu.cn/jwglxt/xsxk/zzxkyzb_cxZzxkYzbIndex.html?gnmkdm=N253512&layout=default"
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(CardWhite)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("教务系统选课原页面", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = InkDark, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "关闭", tint = InkMid) }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                        }
                        loadUrl(targetUrl)
                    }
                },
            )
        }
    }
}

private fun parseCoursesArray(obj: JSONObject): List<SelectableCourse> {
    val arr = obj.optJSONArray("items") ?: return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val jxb = o.optString("jxb_id")
            val name = o.optString("name")
            if (jxb.isBlank() || name.isBlank()) continue
            add(
                SelectableCourse(
                    jxbId = jxb,
                    kchId = o.optString("kch_id"),
                    xkkzId = o.optString("xkkz_id"),
                    doJxbId = o.optString("do_jxb_id"),
                    name = name,
                    teacher = o.optString("teacher"),
                    credit = o.optString("credit"),
                    selected = o.optString("selected"),
                    capacity = o.optString("capacity"),
                    time = o.optString("time"),
                    place = o.optString("place"),
                    stateText = o.optString("state_text"),
                ),
            )
        }
    }
}
