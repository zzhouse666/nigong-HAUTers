package com.fengkao.timetable.ui.schedule

import android.app.Application
import com.fengkao.timetable.data.local.CourseNoteStore
import com.fengkao.timetable.data.model.CourseNote
import com.fengkao.timetable.notify.NoteReminders
import com.fengkao.timetable.ui.MainUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 课程笔记协作者：集中处理笔记读写、图片落盘与精确提醒闹钟重排。
 */
internal class CourseNotesCoordinator(
    private val app: Application,
    private val store: CourseNoteStore,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
) {

    fun load() = scope.launch {
        val notes = withContext(Dispatchers.IO) { store.all() }
        state.update { it.copy(courseNotes = notes, courseNotesLoaded = true) }
    }

    fun save(note: CourseNote) = scope.launch {
        withContext(Dispatchers.IO) {
            store.upsert(note)
            // 提醒落库后立刻重排闹钟，否则设了提醒也不会响
            NoteReminders.reschedule(app)
        }
        load()
    }

    fun delete(id: String) = scope.launch {
        withContext(Dispatchers.IO) {
            store.delete(id)
            NoteReminders.reschedule(app)
        }
        load()
    }

    fun setDone(id: String, done: Boolean) = scope.launch {
        withContext(Dispatchers.IO) {
            store.setDone(id, done)
            NoteReminders.reschedule(app)
        }
        load()
    }

    suspend fun importImage(bytes: ByteArray): String? =
        withContext(Dispatchers.IO) { store.addImageBytes(bytes) }
}
