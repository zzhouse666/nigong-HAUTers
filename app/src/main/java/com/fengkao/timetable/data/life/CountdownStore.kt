package com.fengkao.timetable.data.life

import android.content.Context
import com.fengkao.timetable.ui.academic.ExamItem
import com.fengkao.timetable.widget.WidgetUpdater
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

data class CountdownState(
    val events: List<CountdownEvent> = emptyList(),
    val notebooks: List<CountdownNotebook> = CountdownCalculator.DEFAULT_NOTEBOOKS,
)

/**
 * 倒数日本地持久化（filesDir/countdown_data.json）：
 * 与桌面小部件共用一份数据，任何增删改或切换置顶后自动请求刷新桌面小部件。
 */
class CountdownStore(context: Context) {
    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)
    private val lock = Any()

    private val _state = MutableStateFlow(readState(file))
    val state: StateFlow<CountdownState> = _state.asStateFlow()

    fun saveEvent(event: CountdownEvent) {
        synchronized(lock) {
            val cur = _state.value
            val normalizedId = event.id.ifBlank { UUID.randomUUID().toString() }
            val saving = event.copy(id = normalizedId)
            val withoutSame = cur.events.filterNot { it.id == normalizedId }.map { existing ->
                // 仅当用户显式把当前事件设为置顶时，才取消其余事件的置顶；新增未置顶事件严禁改变原有置顶状态
                if (saving.pinned && existing.pinned) existing.copy(pinned = false) else existing
            }
            val nextEvents = sortEvents(listOf(saving) + withoutSame)
            val next = cur.copy(events = nextEvents)
            writeState(file, next)
            _state.value = next
        }
        WidgetUpdater.requestUpdateAll(appContext)
    }

    fun deleteEvent(id: String) {
        synchronized(lock) {
            val cur = _state.value
            val next = cur.copy(events = cur.events.filterNot { it.id == id })
            writeState(file, next)
            _state.value = next
        }
        WidgetUpdater.requestUpdateAll(appContext)
    }

    fun togglePin(id: String) {
        synchronized(lock) {
            val cur = _state.value
            val target = cur.events.firstOrNull { it.id == id } ?: return
            val willPin = !target.pinned
            val nextEvents = sortEvents(
                cur.events.map { e ->
                    when {
                        e.id == id -> e.copy(pinned = willPin)
                        willPin && e.pinned -> e.copy(pinned = false)
                        else -> e
                    }
                },
            )
            val next = cur.copy(events = nextEvents)
            writeState(file, next)
            _state.value = next
        }
        WidgetUpdater.requestUpdateAll(appContext)
    }

    fun addNotebook(name: String, iconKey: String = "calendar", colorHex: Long = 0xFF3B82F6L): CountdownNotebook {
        val trimmed = name.trim().ifBlank { "自定义" }
        val nb = CountdownNotebook(
            id = "nb_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            iconKey = iconKey,
            colorHex = colorHex,
            builtIn = false,
        )
        synchronized(lock) {
            val cur = _state.value
            val next = cur.copy(notebooks = cur.notebooks + nb)
            writeState(file, next)
            _state.value = next
        }
        return nb
    }

    fun deleteNotebook(notebookId: String) {
        synchronized(lock) {
            val cur = _state.value
            val target = cur.notebooks.firstOrNull { it.id == notebookId } ?: return
            if (target.builtIn) return
            val nextNotebooks = cur.notebooks.filterNot { it.id == notebookId }
            val nextEvents = cur.events.map { e ->
                if (e.notebookId == notebookId) e.copy(notebookId = "life") else e
            }
            val next = CountdownState(events = nextEvents, notebooks = nextNotebooks)
            writeState(file, next)
            _state.value = next
        }
        WidgetUpdater.requestUpdateAll(appContext)
    }

    /**
     * 从考试安排一键加入倒数日（已存在同考试则更新日期时间，返回 false 表示是更新、true 表示新增）。
     */
    fun upsertFromExam(exam: ExamItem): Boolean {
        val parsedDate = CountdownCalculator.parseDate(exam.date) ?: return false
        val key = examDedupeKey(exam)
        val lunar = ChineseLunar.solarToLunar(parsedDate)
        var addedNew = true
        synchronized(lock) {
            val cur = _state.value
            val existing = cur.events.firstOrNull { it.sourceExamKey == key }
            addedNew = existing == null
            val targetHm = exam.start.trim().takeIf { it.matches(Regex("""\d{2}:\d{2}""")) } ?: "09:00"
            val updated = (existing ?: CountdownEvent(
                id = UUID.randomUUID().toString(),
                title = exam.course.trim(),
                targetDateIso = parsedDate.toString(),
                notebookId = "exam",
                colorHex = 0xFFF59E0BL,
                iconKey = "quiz",
                showExactTime = true,
                highlight = true,
                sourceExamKey = key,
            )).copy(
                title = exam.course.trim(),
                targetDateIso = parsedDate.toString(),
                targetTimeHm = targetHm,
                lunarYear = lunar.year,
                lunarMonth = lunar.month,
                lunarDay = lunar.day,
                lunarIsLeap = lunar.isLeap,
                sourceExamKey = key,
            )
            val without = cur.events.filterNot { it.id == updated.id }
            val next = cur.copy(events = sortEvents(listOf(updated) + without))
            writeState(file, next)
            _state.value = next
        }
        WidgetUpdater.requestUpdateAll(appContext)
        return addedNew
    }

    fun isExamImported(exam: ExamItem): Boolean {
        val key = examDedupeKey(exam)
        return _state.value.events.any { it.sourceExamKey == key }
    }

    companion object {
        private const val FILE_NAME = "countdown_data.json"

        fun examDedupeKey(exam: ExamItem): String =
            if (exam.id.isNotBlank()) "manual:${exam.id}" else "edu:${exam.course.trim()}:${exam.date.trim()}"

        /** 供桌面 Widget 后台刷新时直接同步读取最新倒数日排序列表 */
        fun loadComputedSync(context: Context): List<CountdownComputed> {
            val st = readState(File(context.applicationContext.filesDir, FILE_NAME))
            return sortEvents(st.events).map { CountdownCalculator.compute(it) }
        }

        fun loadNotebooksSync(context: Context): List<CountdownNotebook> =
            readState(File(context.applicationContext.filesDir, FILE_NAME)).notebooks

        /** 置顶优先，其次未过期的即将到来事件（天数少优先），最后已过去正数事件 */
        fun sortEvents(events: List<CountdownEvent>): List<CountdownEvent> {
            val today = LocalDate.now()
            return events.sortedWith(
                compareByDescending<CountdownEvent> { it.pinned }
                    .thenBy { ev ->
                        val comp = CountdownCalculator.compute(ev, today.atStartOfDay())
                        if (comp.isPast) 1 else 0
                    }
                    .thenBy { ev ->
                        val comp = CountdownCalculator.compute(ev, today.atStartOfDay())
                        comp.displayDays
                    }
                    // 同天数的未置顶事件保持按添加先后排序，避免新加日子跑到第一行
                    .thenBy { it.createdAt },
            )
        }

        private fun readState(file: File): CountdownState {
            if (!file.exists()) return CountdownState()
            return runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val nbArr = root.optJSONArray("notebooks")
                val customNotebooks = buildList {
                    if (nbArr != null) {
                        for (i in 0 until nbArr.length()) {
                            val o = nbArr.optJSONObject(i) ?: continue
                            val id = o.optString("id")
                            val name = o.optString("name")
                            if (id.isNotBlank() && name.isNotBlank() &&
                                CountdownCalculator.DEFAULT_NOTEBOOKS.none { it.id == id }
                            ) {
                                add(
                                    CountdownNotebook(
                                        id = id,
                                        name = name,
                                        iconKey = o.optString("icon_key", "calendar"),
                                        colorHex = o.optLong("color_hex", 0xFF3B82F6L),
                                        builtIn = false,
                                    ),
                                )
                            }
                        }
                    }
                }
                val evArr = root.optJSONArray("events")
                val events = buildList {
                    if (evArr != null) {
                        for (i in 0 until evArr.length()) {
                            val o = evArr.optJSONObject(i) ?: continue
                            val id = o.optString("id")
                            val title = o.optString("title")
                            val dateIso = o.optString("target_date")
                            if (id.isBlank() || title.isBlank() || dateIso.isBlank()) continue
                            add(
                                CountdownEvent(
                                    id = id,
                                    title = title,
                                    targetDateIso = dateIso,
                                    isLunar = o.optBoolean("is_lunar", false),
                                    lunarYear = o.optInt("lunar_year", 0),
                                    lunarMonth = o.optInt("lunar_month", 0),
                                    lunarDay = o.optInt("lunar_day", 0),
                                    lunarIsLeap = o.optBoolean("lunar_is_leap", false),
                                    targetTimeHm = o.optString("target_time", "00:00"),
                                    notebookId = o.optString("notebook_id", "life"),
                                    pinned = o.optBoolean("pinned", false),
                                    repeat = CountdownRepeat.of(o.optString("repeat")),
                                    hasEndDate = o.optBoolean("has_end_date", false),
                                    endDateIso = o.optString("end_date", ""),
                                    includeStartDay = o.optBoolean("include_start_day", false),
                                    showExactTime = o.optBoolean("show_exact_time", false),
                                    highlight = o.optBoolean("highlight", false),
                                    colorHex = o.optLong("color_hex", CountdownEvent.DEFAULT_COLOR_HEX),
                                    iconKey = o.optString("icon_key", "calendar"),
                                    createdAt = o.optLong("created_at", System.currentTimeMillis()),
                                    sourceExamKey = o.optString("source_exam_key", ""),
                                ),
                            )
                        }
                    }
                }
                CountdownState(
                    events = sortEvents(events),
                    notebooks = CountdownCalculator.DEFAULT_NOTEBOOKS + customNotebooks,
                )
            }.getOrElse { CountdownState() }
        }

        private fun writeState(file: File, state: CountdownState) {
            val root = JSONObject()
            val nbArr = JSONArray()
            state.notebooks.filterNot { it.builtIn }.forEach { nb ->
                nbArr.put(
                    JSONObject().apply {
                        put("id", nb.id)
                        put("name", nb.name)
                        put("icon_key", nb.iconKey)
                        put("color_hex", nb.colorHex)
                    },
                )
            }
            root.put("notebooks", nbArr)

            val evArr = JSONArray()
            state.events.forEach { ev ->
                evArr.put(
                    JSONObject().apply {
                        put("id", ev.id)
                        put("title", ev.title)
                        put("target_date", ev.targetDateIso)
                        put("is_lunar", ev.isLunar)
                        put("lunar_year", ev.lunarYear)
                        put("lunar_month", ev.lunarMonth)
                        put("lunar_day", ev.lunarDay)
                        put("lunar_is_leap", ev.lunarIsLeap)
                        put("target_time", ev.targetTimeHm)
                        put("notebook_id", ev.notebookId)
                        put("pinned", ev.pinned)
                        put("repeat", ev.repeat.name)
                        put("has_end_date", ev.hasEndDate)
                        put("end_date", ev.endDateIso)
                        put("include_start_day", ev.includeStartDay)
                        put("show_exact_time", ev.showExactTime)
                        put("highlight", ev.highlight)
                        put("color_hex", ev.colorHex)
                        put("icon_key", ev.iconKey)
                        put("created_at", ev.createdAt)
                        put("source_exam_key", ev.sourceExamKey)
                    },
                )
            }
            root.put("events", evArr)
            file.writeText(root.toString(), Charsets.UTF_8)
        }
    }
}
