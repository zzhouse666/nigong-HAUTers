package com.fengkao.timetable.widget

import android.content.Context
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.data.local.ScheduleCache
import com.fengkao.timetable.data.local.SettingsStore
import com.fengkao.timetable.data.model.CachedSchedule
import com.fengkao.timetable.data.model.PeriodTime
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime

private val WEEKDAY_SHORT = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val WEEKDAY_LONG = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

data class WidgetCourse(
    val key: String,
    val name: String,
    val nameShort: String,
    val place: String,
    val teacher: String,
    val startPeriod: Int,
    val endPeriod: Int,
    val start: LocalTime,
    val end: LocalTime,
    val state: Int,
    val colorIndex: Int,
) {
    val periodText: String
        get() = if (endPeriod <= startPeriod) "第${startPeriod}节" else "第${startPeriod}-${endPeriod}节"

    companion object {
        const val PAST = 0
        const val CURRENT = 1
        const val UPCOMING = 2
    }
}

enum class WidgetBoardMode {
    TODAY_COURSES,
    TOMORROW_PREVIEW,
    TODAY_FINISHED,
    TODAY_EMPTY,
    VACATION,
    NO_DATA,
}

data class WidgetDayBoard(
    val mode: WidgetBoardMode,
    val headerLeft: String,
    val headerLeftShort: String,
    val headerRight: String,
    val courses: List<WidgetCourse>,
    val emptyText: String? = null,
)

data class WidgetGridSlot(
    val startPeriod: Int,
    val endPeriod: Int,
    val startText: String,
    val endText: String,
)

data class WidgetGridColumn(
    val dayOfWeek: Int,
    val label: String,
    val isToday: Boolean,
)

data class WidgetWeekGrid(
    val weekLabel: String,
    val rangeLabel: String,
    val halfWeek: Int,
    val periodPage: Int,
    val columns: List<WidgetGridColumn>,
    val slots: List<WidgetGridSlot>,
    val cells: List<List<WidgetCourse?>>,
)

data class WidgetSnapshot(
    val board: WidgetDayBoard,
    val refreshMinutes: Int = 30,
)

/** 4×4（2）周课表网格小组件的实例翻页状态（按日自动复位到今日所在半周） */
object WidgetGridPrefs {
    private const val PREFS = "widget_grid_state"

    data class GridViewState(val halfWeek: Int, val periodPage: Int)

    fun read(context: Context, appWidgetId: Int, today: LocalDate = LocalDate.now()): GridViewState {
        val sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val todayStr = today.toString()
        val defaultHalf = if (today.dayOfWeek.value <= 4) 0 else 1
        val savedDate = sp.getString("date_$appWidgetId", null)
        if (savedDate != todayStr) {
            sp.edit()
                .putString("date_$appWidgetId", todayStr)
                .putInt("half_$appWidgetId", defaultHalf)
                .putInt("page_$appWidgetId", 0)
                .apply()
            return GridViewState(halfWeek = defaultHalf, periodPage = 0)
        }
        return GridViewState(
            halfWeek = sp.getInt("half_$appWidgetId", defaultHalf).coerceIn(0, 1),
            periodPage = sp.getInt("page_$appWidgetId", 0).coerceIn(0, 1),
        )
    }

    fun update(
        context: Context,
        appWidgetId: Int,
        halfWeek: Int? = null,
        periodPage: Int? = null,
        today: LocalDate = LocalDate.now(),
    ) {
        val cur = read(context, appWidgetId, today)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("date_$appWidgetId", today.toString())
            .putInt("half_$appWidgetId", (halfWeek ?: cur.halfWeek).coerceIn(0, 1))
            .putInt("page_$appWidgetId", (periodPage ?: cur.periodPage).coerceIn(0, 1))
            .apply()
    }

    fun delete(context: Context, appWidgetId: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("date_$appWidgetId")
            .remove("half_$appWidgetId")
            .remove("page_$appWidgetId")
            .apply()
    }
}

object WidgetData {

    suspend fun load(context: Context): WidgetSnapshot {
        val settings = runCatching { SettingsStore(context).first() }.getOrNull() ?: AppSettings()
        val currentTerm = settings.currentTerm()
        val schedule = ScheduleCache(context).loadForTermOrFallback(currentTerm)
        return buildBoardSnapshot(settings, schedule)
    }

    suspend fun loadGrid(context: Context, appWidgetId: Int): WidgetWeekGrid {
        val settings = runCatching { SettingsStore(context).first() }.getOrNull() ?: AppSettings()
        val currentTerm = settings.currentTerm()
        val schedule = ScheduleCache(context).loadForTermOrFallback(currentTerm)
        val viewState = if (appWidgetId > 0) {
            WidgetGridPrefs.read(context, appWidgetId)
        } else {
            WidgetGridPrefs.GridViewState(
                halfWeek = if (LocalDate.now().dayOfWeek.value <= 4) 0 else 1,
                periodPage = 0,
            )
        }
        return buildWeekGrid(settings, schedule, viewState.halfWeek, viewState.periodPage)
    }

    internal fun buildBoardSnapshot(
        settings: AppSettings,
        schedule: CachedSchedule?,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
    ): WidgetSnapshot {
        val pts = settings.periodTimes()
        if (schedule == null || schedule.isEmpty()) {
            return WidgetSnapshot(
                board = WidgetDayBoard(
                    mode = WidgetBoardMode.NO_DATA,
                    headerLeft = "今天 / ${WEEKDAY_SHORT[today.dayOfWeek.value - 1]}",
                    headerLeftShort = "今天 / ${WEEKDAY_SHORT[today.dayOfWeek.value - 1]}",
                    headerRight = "",
                    courses = emptyList(),
                    emptyText = "打开泥工同步课表",
                ),
                refreshMinutes = 30,
            )
        }

        val term = TermSpec(schedule.xnm, schedule.term)
        val termStart = settings.termStartFor(term)
        val week = TermCalculator.weekOf(termStart, today)
        val inTerm = !today.isBefore(termStart) && week in 1..settings.termWeeks

        val todayCourses = if (inTerm) coursesOfDay(schedule, settings, pts, termStart, today, today, now) else emptyList()
        val remainingToday = todayCourses.filter { it.state != WidgetCourse.PAST }

        if (remainingToday.isNotEmpty()) {
            val active = remainingToday.first()
            val mins = if (active.state == WidgetCourse.CURRENT) {
                minutesUntil(now, active.end)
            } else {
                minutesUntil(now, active.start)
            }
            val refresh = when {
                active.state == WidgetCourse.CURRENT -> 1
                mins <= 20L -> 1
                mins <= 60L -> 5
                else -> 15
            }
            return WidgetSnapshot(
                board = WidgetDayBoard(
                    mode = WidgetBoardMode.TODAY_COURSES,
                    headerLeft = "今天 / ${WEEKDAY_LONG[today.dayOfWeek.value - 1]}",
                    headerLeftShort = "今天 / ${WEEKDAY_SHORT[today.dayOfWeek.value - 1]}",
                    headerRight = "第${week}周",
                    courses = remainingToday,
                ),
                refreshMinutes = refresh,
            )
        }

        // 今日课已上完或今天无课：检查明天是否有课
        val tomorrow = today.plusDays(1)
        val tomorrowWeek = TermCalculator.weekOf(termStart, tomorrow)
        val tomorrowInTerm = !tomorrow.isBefore(termStart) && tomorrowWeek in 1..settings.termWeeks
        val tomorrowCourses = if (tomorrowInTerm) {
            coursesOfDay(schedule, settings, pts, termStart, tomorrow, today, now)
        } else {
            emptyList()
        }

        if (tomorrowCourses.isNotEmpty()) {
            val wShort = WEEKDAY_SHORT[tomorrow.dayOfWeek.value - 1]
            return WidgetSnapshot(
                board = WidgetDayBoard(
                    mode = WidgetBoardMode.TOMORROW_PREVIEW,
                    headerLeft = "明天课程预告 / $wShort",
                    headerLeftShort = "明天预告 / $wShort",
                    headerRight = "第${tomorrowWeek}周",
                    courses = tomorrowCourses,
                ),
                refreshMinutes = 30,
            )
        }

        val todayShort = WEEKDAY_SHORT[today.dayOfWeek.value - 1]
        if (!inTerm) {
            return WidgetSnapshot(
                board = WidgetDayBoard(
                    mode = WidgetBoardMode.VACATION,
                    headerLeft = "今天 / $todayShort",
                    headerLeftShort = "今天 / $todayShort",
                    headerRight = "假期中",
                    courses = emptyList(),
                    emptyText = "假期中，好好休息",
                ),
                refreshMinutes = 30,
            )
        }

        return WidgetSnapshot(
            board = WidgetDayBoard(
                mode = if (todayCourses.isNotEmpty()) WidgetBoardMode.TODAY_FINISHED else WidgetBoardMode.TODAY_EMPTY,
                headerLeft = "今天 / $todayShort",
                headerLeftShort = "今天 / $todayShort",
                headerRight = "第${week}周",
                courses = emptyList(),
                emptyText = if (todayCourses.isNotEmpty()) "今日课程已上完" else "今日暂无课程",
            ),
            refreshMinutes = 30,
        )
    }

    internal fun buildWeekGrid(
        settings: AppSettings,
        schedule: CachedSchedule?,
        halfWeek: Int,
        periodPage: Int,
        today: LocalDate = LocalDate.now(),
    ): WidgetWeekGrid {
        val pts = settings.periodTimes()
        val days = if (halfWeek == 0) listOf(1, 2, 3, 4) else listOf(5, 6, 7)
        val slotPairs = if (periodPage == 0) {
            listOf(1 to 2, 3 to 4, 5 to 6, 7 to 8)
        } else {
            listOf(3 to 4, 5 to 6, 7 to 8, 9 to 10)
        }
        val slots = slotPairs.map { (sp, ep) ->
            WidgetGridSlot(
                startPeriod = sp,
                endPeriod = ep,
                startText = pts.getOrNull(sp - 1)?.startText() ?: "",
                endText = pts.getOrNull(ep - 1)?.endText() ?: "",
            )
        }

        if (schedule == null || schedule.isEmpty()) {
            return WidgetWeekGrid(
                weekLabel = "课程表",
                rangeLabel = if (periodPage == 0) "1-8节" else "3-10节",
                halfWeek = halfWeek,
                periodPage = periodPage,
                columns = days.map { d -> WidgetGridColumn(d, WEEKDAY_SHORT[d - 1], today.dayOfWeek.value == d) },
                slots = slots,
                cells = slots.map { days.map { null } },
            )
        }

        val term = TermSpec(schedule.xnm, schedule.term)
        val termStart = settings.termStartFor(term)
        val rawWeek = TermCalculator.weekOf(termStart, today)
        val displayWeek = rawWeek.coerceIn(1, settings.termWeeks)
        val weekStart = TermCalculator.weekStart(termStart, displayWeek)

        val weekCourses = (schedule.courses + settings.customCourses.map { it.toCourseBlock() }).asSequence()
            .filter { displayWeek in it.weeks && it.stableKey !in settings.hiddenCourses }
            .mapNotNull { c ->
                val st = pts.getOrNull(c.startPeriod - 1)?.let { LocalTime.of(it.startHour, it.startMinute) }
                    ?: return@mapNotNull null
                val en = pts.getOrNull(c.endPeriod - 1)?.let { LocalTime.of(it.endHour, it.endMinute) }
                    ?: return@mapNotNull null
                val cleaned = WidgetText.cleanName(c.name)
                WidgetCourse(
                    key = c.stableKey,
                    name = cleaned,
                    nameShort = WidgetText.shortName(cleaned, settings.nameOverrides),
                    place = WidgetText.abbrRoom(c.place),
                    teacher = c.teacher.trim(),
                    startPeriod = c.startPeriod,
                    endPeriod = c.endPeriod,
                    start = st,
                    end = en,
                    state = WidgetCourse.UPCOMING,
                    colorIndex = ((cleaned.hashCode().and(0x7FFFFFFF)) % 6),
                ) to c.dayOfWeek
            }
            .toList()

        val columns = days.map { d ->
            val date = weekStart.plusDays((d - 1).toLong())
            WidgetGridColumn(
                dayOfWeek = d,
                label = WEEKDAY_SHORT[d - 1],
                isToday = date == today,
            )
        }
        val cells = slots.map { slot ->
            days.map { day ->
                weekCourses.firstOrNull { (wc, d) ->
                    d == day && wc.startPeriod <= slot.endPeriod && wc.endPeriod >= slot.startPeriod
                }?.first
            }
        }
        return WidgetWeekGrid(
            weekLabel = "第${displayWeek}周",
            rangeLabel = if (periodPage == 0) "1-8节" else "3-10节",
            halfWeek = halfWeek,
            periodPage = periodPage,
            columns = columns,
            slots = slots,
            cells = cells,
        )
    }

    internal fun coursesOfDay(
        schedule: CachedSchedule,
        settings: AppSettings,
        pts: List<PeriodTime>,
        termStart: LocalDate,
        day: LocalDate,
        today: LocalDate,
        now: LocalTime,
    ): List<WidgetCourse> {
        val w = TermCalculator.weekOf(termStart, day)
        if (w < 1 || w > settings.termWeeks) return emptyList()
        return (schedule.courses + settings.customCourses.map { it.toCourseBlock() }).asSequence()
            .filter {
                it.dayOfWeek == day.dayOfWeek.value &&
                    w in it.weeks &&
                    it.stableKey !in settings.hiddenCourses
            }
            .mapNotNull { c ->
                val st = pts.getOrNull(c.startPeriod - 1)?.let { LocalTime.of(it.startHour, it.startMinute) }
                    ?: return@mapNotNull null
                val en = pts.getOrNull(c.endPeriod - 1)?.let { LocalTime.of(it.endHour, it.endMinute) }
                    ?: return@mapNotNull null
                val state = when {
                    day != today -> WidgetCourse.UPCOMING
                    now.isBefore(st) -> WidgetCourse.UPCOMING
                    now.isAfter(en) -> WidgetCourse.PAST
                    else -> WidgetCourse.CURRENT
                }
                val cleaned = WidgetText.cleanName(c.name)
                WidgetCourse(
                    key = c.stableKey,
                    name = cleaned,
                    nameShort = WidgetText.shortName(cleaned, settings.nameOverrides),
                    place = WidgetText.abbrRoom(c.place),
                    teacher = c.teacher.trim(),
                    startPeriod = c.startPeriod,
                    endPeriod = c.endPeriod,
                    start = st,
                    end = en,
                    state = state,
                    colorIndex = ((cleaned.hashCode().and(0x7FFFFFFF)) % 6),
                )
            }
            .sortedBy { it.start }
            .toList()
    }

    private fun minutesUntil(now: LocalTime, target: LocalTime): Long =
        ((Duration.between(now, target).toMillis() + 59_999) / 60_000).coerceAtLeast(1L)

    /** 预览用示例数据（当用户尚未同步课表时在小部件中心预览也能直观展示效果） */
    fun demoSnapshot(): WidgetSnapshot {
        val c1 = WidgetCourse("demo_1", "大学英语", "大学英语", "教三楼3-217", "蔡老师", 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 40), WidgetCourse.UPCOMING, 0)
        val c2 = WidgetCourse("demo_2", "高等数学", "高等数学", "教三楼4-317", "王老师", 3, 4, LocalTime.of(10, 0), LocalTime.of(11, 40), WidgetCourse.UPCOMING, 1)
        val c3 = WidgetCourse("demo_3", "高级语言程序设计", "高级语言", "教学楼 A-4", "齐老师", 5, 6, LocalTime.of(14, 0), LocalTime.of(15, 40), WidgetCourse.UPCOMING, 4)
        val c4 = WidgetCourse("demo_4", "离散数学", "离散数学", "教三楼 H-10", "蔡老师", 7, 8, LocalTime.of(16, 0), LocalTime.of(17, 40), WidgetCourse.UPCOMING, 2)
        return WidgetSnapshot(
            board = WidgetDayBoard(
                mode = WidgetBoardMode.TODAY_COURSES,
                headerLeft = "今天 / 星期四",
                headerLeftShort = "今天 / 周四",
                headerRight = "第5周",
                courses = listOf(c1, c2, c3, c4),
            ),
            refreshMinutes = 15,
        )
    }

    fun demoWeekGrid(): WidgetWeekGrid {
        val slots = listOf(
            WidgetGridSlot(1, 2, "08:00", "09:40"),
            WidgetGridSlot(3, 4, "10:00", "11:40"),
            WidgetGridSlot(5, 6, "14:00", "15:40"),
            WidgetGridSlot(7, 8, "16:00", "17:40"),
        )
        val cols = listOf(
            WidgetGridColumn(1, "周一", false),
            WidgetGridColumn(2, "周二", true),
            WidgetGridColumn(3, "周三", false),
            WidgetGridColumn(4, "周四", false),
        )
        val c00 = WidgetCourse("d1", "食品物性学", "食品物性学", "四教北312", "张老师", 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 40), 2, 3)
        val c01 = WidgetCourse("d2", "大学英语", "大学英语", "六教中209", "蔡老师", 1, 2, LocalTime.of(8, 0), LocalTime.of(9, 40), 2, 0)
        val c12 = WidgetCourse("d3", "高等数学", "高等数学", "四教北312", "王老师", 3, 4, LocalTime.of(10, 0), LocalTime.of(11, 40), 2, 1)
        val c23 = WidgetCourse("d4", "思想道德", "思想道德", "四教北312", "李老师", 5, 6, LocalTime.of(14, 0), LocalTime.of(15, 40), 2, 2)
        return WidgetWeekGrid(
            weekLabel = "第5周",
            rangeLabel = "1-8节",
            halfWeek = 0,
            periodPage = 0,
            columns = cols,
            slots = slots,
            cells = listOf(
                listOf(c00, c01, null, c23),
                listOf(c00, c01, c12, null),
                listOf(null, c01, c12, c23),
                listOf(c00, null, null, c12),
            ),
        )
    }
}
