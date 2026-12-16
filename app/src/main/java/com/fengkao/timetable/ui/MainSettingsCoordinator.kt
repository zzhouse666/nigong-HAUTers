package com.fengkao.timetable.ui

import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.model.BusyBlock
import com.fengkao.timetable.data.model.CourseMeta
import com.fengkao.timetable.data.model.CustomCourse
import com.fengkao.timetable.data.model.PeriodTime
import com.fengkao.timetable.ui.theme.ThemeMode
import com.fengkao.timetable.ui.theme.ThemePreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * 设置与本地课表编辑协作者：
 * 统一承载课表偏好、自定义课程、隐藏课程与空闲事务块的持久化修改，并在写入后刷新设置与小组件。
 */
internal class MainSettingsCoordinator(
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val onReloadSettings: suspend () -> Unit,
    private val onJumpToday: () -> Unit,
) {

    fun setAutoSync(value: Boolean) = updateSetting { settings.setAutoSync(value) }

    fun setPredictiveBack(value: Boolean) = scope.launch { settings.setPredictiveBack(value) }

    fun setThemeMode(mode: ThemeMode) {
        // 先落内存偏好，界面立即切换；随后写入设置供冷启动读取
        ThemePreference.mode = mode
        scope.launch { settings.setThemeMode(mode.stored) }
    }

    fun setBaseUrl(value: String) = updateSetting { settings.setBaseUrl(value.trim()) }

    fun setTermStartEpochDay(value: Long) = updateSetting(jumpTodayAfter = true) {
        val term = state.value.term ?: TermCalculator.autoTerm()
        settings.setTermStartEpochDay(value, term)
    }

    fun setPeriodTimes(list: List<PeriodTime>) = updateSetting { settings.setPeriodTimes(list) }

    fun setEnrollmentYear(year: Int) = updateSetting(jumpTodayAfter = true) {
        settings.setEnrollmentYear(year)
    }

    fun setProgramYears(years: Int) = updateSetting { settings.setProgramYears(years) }

    fun setTermWeeks(weeks: Int) = updateSetting(jumpTodayAfter = true) {
        settings.setTermWeeks(weeks)
    }

    fun setShowWeekend(value: Boolean) = updateSetting { settings.setShowWeekend(value) }

    fun setShowEvening(value: Boolean) = updateSetting { settings.setShowEvening(value) }

    fun setClassRemindEnabled(value: Boolean, onCommitted: (suspend () -> Unit)? = null) =
        updateSetting(onAfterReload = onCommitted) { settings.setClassRemindEnabled(value) }

    fun setClassRemindMinutes(minutes: Int, onCommitted: (suspend () -> Unit)? = null) =
        updateSetting(onAfterReload = onCommitted) { settings.setClassRemindMinutes(minutes) }

    fun setOngoingCountdownEnabled(value: Boolean, onCommitted: (suspend () -> Unit)? = null) =
        updateSetting(onAfterReload = onCommitted) { settings.setOngoingCountdownEnabled(value) }

    fun toggleCourseRemindMuted(courseName: String, onCommitted: (suspend () -> Unit)? = null) =
        updateSetting(onAfterReload = onCommitted) {
            val s = settings.first()
            val next = if (courseName in s.classRemindMutedCourses) s.classRemindMutedCourses - courseName
            else s.classRemindMutedCourses + courseName
            settings.setClassRemindMutedCourses(next)
        }

    fun setScheduleHeader(text: String, imagePath: String) = updateSetting {
        settings.setScheduleHeader(text, imagePath)
    }

    suspend fun setScheduleHeaderAndWait(text: String, imagePath: String) {
        settings.setScheduleHeader(text, imagePath)
        onReloadSettings()
    }

    fun toggleCourseHidden(key: String) = updateSetting {
        val s = settings.first()
        val next = if (key in s.hiddenCourses) s.hiddenCourses - key else s.hiddenCourses + key
        settings.setHiddenCourses(next)
    }

    fun restoreAllCourses() = updateSetting { settings.setHiddenCourses(emptySet()) }

    fun setCourseMeta(fullName: String, meta: CourseMeta) = updateSetting {
        settings.setCourseMeta(fullName, meta)
    }

    fun setTuitionFee(fee: Int) = updateSetting { settings.setTuitionFee(fee) }

    fun addCustomCourse(c: CustomCourse) = updateSetting { settings.addCustomCourse(c) }

    fun removeCustomCourse(c: CustomCourse) = updateSetting { settings.removeCustomCourse(c) }

    fun addBusyBlock(title: String, dayOfWeek: Int, startMin: Int, endMin: Int) {
        if (title.isBlank() || endMin <= startMin) return
        updateSetting {
            val s = settings.first()
            val nextId = (s.busyBlocks.maxOfOrNull { it.id } ?: 0L) + 1
            val block = BusyBlock(
                id = nextId,
                title = title.trim(),
                dayOfWeek = dayOfWeek.coerceIn(1, 7),
                startMin = startMin.coerceIn(0, 24 * 60),
                endMin = endMin.coerceIn(0, 24 * 60),
            )
            settings.setBusyBlocks(s.busyBlocks + block)
        }
    }

    fun removeBusyBlock(id: Long) = updateSetting {
        val s = settings.first()
        settings.setBusyBlocks(s.busyBlocks.filterNot { it.id == id })
    }

    private fun updateSetting(
        jumpTodayAfter: Boolean = false,
        onAfterReload: (suspend () -> Unit)? = null,
        block: suspend () -> Unit,
    ) = scope.launch {
        block()
        onReloadSettings()
        onAfterReload?.invoke()
        if (jumpTodayAfter) onJumpToday()
    }
}
