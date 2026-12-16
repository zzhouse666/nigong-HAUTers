package com.fengkao.timetable.data.local

import android.content.Context
import com.fengkao.timetable.ui.academic.ExamItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * 手动新增考试持久化（filesDir/manual_exams.json）：
 * 存四六级、计算机等级、考研、期末等教务系统未同步的考试安排，独立于教务账号缓存。
 */
class ManualExamStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, FILE_NAME)
    private val lock = Any()

    private val _flow = MutableStateFlow(readAll(file))
    val flow: StateFlow<List<ExamItem>> = _flow.asStateFlow()

    fun upsert(item: ExamItem) {
        synchronized(lock) {
            val id = item.id.ifBlank { "mex_${UUID.randomUUID().toString().take(10)}" }
            val saving = item.copy(id = id, manual = true)
            val next = listOf(saving) + _flow.value.filterNot { it.id == id }
            writeAll(file, next)
            _flow.value = next
        }
    }

    fun delete(id: String) {
        synchronized(lock) {
            val next = _flow.value.filterNot { it.id == id }
            writeAll(file, next)
            _flow.value = next
        }
    }

    companion object {
        private const val FILE_NAME = "manual_exams.json"

        private fun readAll(file: File): List<ExamItem> {
            if (!file.exists()) return emptyList()
            return runCatching {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id")
                        val course = o.optString("course")
                        if (id.isBlank() || course.isBlank()) continue
                        add(
                            ExamItem(
                                course = course,
                                examName = o.optString("exam_name"),
                                date = o.optString("date"),
                                start = o.optString("start"),
                                end = o.optString("end"),
                                timeRaw = o.optString("time_raw"),
                                room = o.optString("room"),
                                campus = o.optString("campus"),
                                seat = o.optString("seat"),
                                method = o.optString("method"),
                                teacher = o.optString("teacher"),
                                className = o.optString("class_name"),
                                credit = o.optString("credit"),
                                retake = o.optBoolean("retake", false),
                                id = id,
                                manual = true,
                                note = o.optString("note"),
                                termKey = o.optString("term_key"),
                            ),
                        )
                    }
                }
            }.getOrElse { emptyList() }
        }

        private fun writeAll(file: File, list: List<ExamItem>) {
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(
                    JSONObject().apply {
                        put("id", item.id)
                        put("course", item.course)
                        put("exam_name", item.examName)
                        put("date", item.date)
                        put("start", item.start)
                        put("end", item.end)
                        put("time_raw", item.timeRaw)
                        put("room", item.room)
                        put("campus", item.campus)
                        put("seat", item.seat)
                        put("method", item.method)
                        put("teacher", item.teacher)
                        put("class_name", item.className)
                        put("credit", item.credit)
                        put("retake", item.retake)
                        put("note", item.note)
                        put("term_key", item.termKey)
                    },
                )
            }
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }
}
