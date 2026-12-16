package com.fengkao.timetable.data.academic

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.fengkao.timetable.MainActivity
import com.fengkao.timetable.R
import com.fengkao.timetable.data.AcademicRepository
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.widget.WidgetClicks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

enum class GrabTaskStatus(val label: String) {
    PENDING("排队中"),
    RUNNING("监听中"),
    PAUSED("已暂停"),
    SUCCESS("已抢中"),
}

data class GrabTaskItem(
    val jxbId: String,
    val kchId: String,
    val xkkzId: String,
    val name: String,
    val teacher: String = "",
    val time: String = "",
    val place: String = "",
    val credit: String = "",
    val xnm: Int = 0,
    val term: Int = 0,
    val status: GrabTaskStatus = GrabTaskStatus.PENDING,
    val attempts: Int = 0,
    val consecutiveErrors: Int = 0,
    val lastMessage: String = "等待开启",
)

data class GrabUiState(
    val running: Boolean = false,
    val intervalSec: Int = 5,
    val tasks: List<GrabTaskItem> = emptyList(),
    val logs: List<String> = emptyList(),
)

/**
 * 守护式自动抢课引擎（AppContainer 单例）：
 * 1. 每轮现取动态 do_jxb_id 并提交，绝不缓存失效凭证；
 * 2. 轮询间隔下限 3 秒 + 0~2 秒随机抖动，同账号同一时刻仅请求一门课程防风控；
 * 3. 若教务返回非选课期/窗口关闭特征词或连续报错 ≥ 5 次，立即自动暂停并如实留痕。
 */
class CourseGrabManager(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val repo by lazy { AcademicRepository(appContext, settings) }
    private val file = File(appContext.filesDir, "grab_tasks.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var workerJob: Job? = null

    private val _state = MutableStateFlow(loadInitial(file))
    val state: StateFlow<GrabUiState> = _state.asStateFlow()

    fun addOrResumeTask(task: GrabTaskItem) {
        synchronized(lock) {
            val cur = _state.value
            val existing = cur.tasks.firstOrNull { it.jxbId == task.jxbId }
            val updated = if (existing != null) {
                existing.copy(
                    status = GrabTaskStatus.PENDING,
                    consecutiveErrors = 0,
                    lastMessage = "已重新加入队列",
                )
            } else {
                task.copy(status = GrabTaskStatus.PENDING, lastMessage = "等待开启")
            }
            val next = cur.copy(tasks = listOf(updated) + cur.tasks.filterNot { it.jxbId == task.jxbId })
            persistAndEmit(next)
        }
    }

    fun toggleTaskPause(jxbId: String) {
        synchronized(lock) {
            val cur = _state.value
            val nextTasks = cur.tasks.map { t ->
                if (t.jxbId != jxbId || t.status == GrabTaskStatus.SUCCESS) t
                else if (t.status == GrabTaskStatus.PAUSED) {
                    t.copy(status = GrabTaskStatus.PENDING, consecutiveErrors = 0, lastMessage = "已恢复排队")
                } else {
                    t.copy(status = GrabTaskStatus.PAUSED, lastMessage = "已手动暂停")
                }
            }
            persistAndEmit(cur.copy(tasks = nextTasks))
        }
    }

    fun removeTask(jxbId: String) {
        synchronized(lock) {
            val cur = _state.value
            val next = cur.copy(tasks = cur.tasks.filterNot { it.jxbId == jxbId })
            persistAndEmit(next)
        }
    }

    fun setIntervalSec(sec: Int) {
        synchronized(lock) {
            val cur = _state.value
            persistAndEmit(cur.copy(intervalSec = sec.coerceIn(3, 30)))
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            persistAndEmit(_state.value.copy(logs = emptyList()))
        }
    }

    fun startEngine() {
        synchronized(lock) {
            val cur = _state.value
            if (cur.tasks.none { it.status == GrabTaskStatus.PENDING || it.status == GrabTaskStatus.RUNNING }) {
                appendLogLocked("队列中没有待抢课程，已跳过启动")
                return
            }
            if (workerJob?.isActive == true) return
            persistAndEmit(cur.copy(running = true))
            appendLog("抢课监听已启动（间隔 ${_state.value.intervalSec}s + 随机抖动）")
            workerJob = scope.launch { runLoop() }
        }
    }

    fun stopEngine(reason: String = "已手动停止抢课监听") {
        workerJob?.cancel()
        workerJob = null
        synchronized(lock) {
            val cur = _state.value
            val nextTasks = cur.tasks.map {
                if (it.status == GrabTaskStatus.RUNNING) it.copy(status = GrabTaskStatus.PENDING) else it
            }
            persistAndEmit(cur.copy(running = false, tasks = nextTasks))
            appendLogLocked(reason)
        }
    }

    private suspend fun runLoop() {
        var cursor = 0
        while (scope.isActive) {
            val snapshot = _state.value
            if (!snapshot.running) break
            val active = snapshot.tasks.filter {
                it.status == GrabTaskStatus.PENDING || it.status == GrabTaskStatus.RUNNING
            }
            if (active.isEmpty()) {
                stopEngine("全部队列任务已完成或暂停，引擎自动停止")
                break
            }
            val target = active[cursor % active.size]
            cursor++

            updateTask(target.jxbId) {
                it.copy(status = GrabTaskStatus.RUNNING, attempts = it.attempts + 1)
            }

            try {
                val res = repo.selectCourse(
                    jxbId = target.jxbId,
                    kchId = target.kchId,
                    xkkzId = target.xkkzId,
                    xnm = target.xnm,
                    term = target.term,
                )
                val ok = res.optBoolean("ok", false)
                val closed = res.optBoolean("closed", false)
                val msg = res.optString("message").ifBlank { if (ok) "选课成功" else "教务未返回说明" }

                when {
                    ok -> {
                        updateTask(target.jxbId) {
                            it.copy(status = GrabTaskStatus.SUCCESS, consecutiveErrors = 0, lastMessage = msg)
                        }
                        appendLog("🎉 「${target.name}」抢课成功：$msg")
                        notifyGrabSuccess(target.name, msg)
                    }
                    closed -> {
                        synchronized(lock) {
                            val cur = _state.value
                            val paused = cur.tasks.map { t ->
                                if (t.status == GrabTaskStatus.SUCCESS) t
                                else t.copy(status = GrabTaskStatus.PAUSED, lastMessage = msg)
                            }
                            persistAndEmit(cur.copy(running = false, tasks = paused))
                        }
                        appendLog("⛔ 教务提示非选课时段（$msg），已自动暂停全部任务防风控")
                        workerJob = null
                        break
                    }
                    else -> {
                        updateTask(target.jxbId) {
                            it.copy(
                                status = GrabTaskStatus.PENDING,
                                consecutiveErrors = 0,
                                lastMessage = msg,
                            )
                        }
                        appendLog("· 「${target.name}」第 ${target.attempts + 1} 轮：$msg")
                    }
                }
            } catch (e: Exception) {
                val err = e.message?.takeIf { it.isNotBlank() } ?: "网络异常"
                var autoPaused = false
                updateTask(target.jxbId) {
                    val nextErr = it.consecutiveErrors + 1
                    autoPaused = nextErr >= 5
                    it.copy(
                        status = if (autoPaused) GrabTaskStatus.PAUSED else GrabTaskStatus.PENDING,
                        consecutiveErrors = nextErr,
                        lastMessage = if (autoPaused) "连续失败5次已暂停：$err" else err,
                    )
                }
                appendLog(
                    if (autoPaused) "⚠ 「${target.name}」连续异常 5 次已暂停：$err"
                    else "· 「${target.name}」异常重试中：$err",
                )
            }

            val baseMs = _state.value.intervalSec.coerceIn(3, 30) * 1000L
            val jitterMs = Random.nextLong(250L, 2000L)
            delay(baseMs + jitterMs)
        }
    }

    private fun updateTask(jxbId: String, transform: (GrabTaskItem) -> GrabTaskItem) {
        synchronized(lock) {
            val cur = _state.value
            persistAndEmit(cur.copy(tasks = cur.tasks.map { if (it.jxbId == jxbId) transform(it) else it }))
        }
    }

    private fun appendLog(line: String) {
        synchronized(lock) { appendLogLocked(line) }
    }

    private fun appendLogLocked(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
        val cur = _state.value
        val nextLogs = (listOf("$ts $line") + cur.logs).take(60)
        persistAndEmit(cur.copy(logs = nextLogs))
    }

    private fun persistAndEmit(next: GrabUiState) {
        _state.value = next
        runCatching { writeState(file, next) }
    }

    private fun notifyGrabSuccess(courseName: String, message: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = appContext.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "自动抢课结果通知",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        }
        val pi = PendingIntent.getActivity(
            appContext,
            8401,
            Intent(appContext, MainActivity::class.java)
                .setAction(WidgetClicks.ACTION_OPEN_ACADEMIC)
                .putExtra(WidgetClicks.EXTRA_ACADEMIC, "COURSE_SELECT")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setContentTitle("抢课成功：$courseName")
            .setContentText(message)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(appContext).notify(8402 + courseName.hashCode().and(0xFF), n) }
    }

    companion object {
        private const val CHANNEL_ID = "course_grab"

        private fun loadInitial(file: File): GrabUiState {
            if (!file.exists()) return GrabUiState()
            return runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val arr = root.optJSONArray("tasks")
                val tasks = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val jxb = o.optString("jxb_id")
                            val name = o.optString("name")
                            if (jxb.isBlank() || name.isBlank()) continue
                            val stRaw = runCatching { GrabTaskStatus.valueOf(o.optString("status")) }
                                .getOrDefault(GrabTaskStatus.PENDING)
                            val st = if (stRaw == GrabTaskStatus.RUNNING) GrabTaskStatus.PENDING else stRaw
                            add(
                                GrabTaskItem(
                                    jxbId = jxb,
                                    kchId = o.optString("kch_id"),
                                    xkkzId = o.optString("xkkz_id"),
                                    name = name,
                                    teacher = o.optString("teacher"),
                                    time = o.optString("time"),
                                    place = o.optString("place"),
                                    credit = o.optString("credit"),
                                    xnm = o.optInt("xnm", 0),
                                    term = o.optInt("term", 0),
                                    status = st,
                                    attempts = o.optInt("attempts", 0),
                                    lastMessage = o.optString("last_message", "等待开启"),
                                ),
                            )
                        }
                    }
                }
                GrabUiState(
                    running = false,
                    intervalSec = root.optInt("interval_sec", 5).coerceIn(3, 30),
                    tasks = tasks,
                )
            }.getOrElse { GrabUiState() }
        }

        private fun writeState(file: File, state: GrabUiState) {
            val root = JSONObject()
            root.put("interval_sec", state.intervalSec)
            val arr = JSONArray()
            state.tasks.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("jxb_id", t.jxbId)
                        put("kch_id", t.kchId)
                        put("xkkz_id", t.xkkzId)
                        put("name", t.name)
                        put("teacher", t.teacher)
                        put("time", t.time)
                        put("place", t.place)
                        put("credit", t.credit)
                        put("xnm", t.xnm)
                        put("term", t.term)
                        put("status", t.status.name)
                        put("attempts", t.attempts)
                        put("last_message", t.lastMessage)
                    },
                )
            }
            root.put("tasks", arr)
            file.writeText(root.toString(), Charsets.UTF_8)
        }
    }
}
