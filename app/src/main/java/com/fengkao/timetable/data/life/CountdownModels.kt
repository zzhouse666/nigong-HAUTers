package com.fengkao.timetable.data.life

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** 倒数日重复周期 */
enum class CountdownRepeat(val label: String) {
    NONE("不重复"),
    WEEKLY("每周"),
    MONTHLY("每月"),
    YEARLY("每年"),
    ;

    companion object {
        fun of(name: String): CountdownRepeat = entries.firstOrNull { it.name == name } ?: NONE
    }
}

/** 倒数本分类 */
data class CountdownNotebook(
    val id: String,
    val name: String,
    val iconKey: String = "calendar",
    val colorHex: Long = 0xFF3B82F6L,
    val builtIn: Boolean = false,
)

/** 单个倒数日事件 */
data class CountdownEvent(
    val id: String,
    val title: String,
    /** 公历目标日/起始日，格式 YYYY-MM-DD（农历事件也会同步记录对应公历日作基准） */
    val targetDateIso: String,
    val isLunar: Boolean = false,
    val lunarYear: Int = 0,
    val lunarMonth: Int = 0,
    val lunarDay: Int = 0,
    val lunarIsLeap: Boolean = false,
    /** 精确时间（HH:mm），仅当 showExactTime=true 时展示 */
    val targetTimeHm: String = "00:00",
    val notebookId: String = "life",
    val pinned: Boolean = false,
    val repeat: CountdownRepeat = CountdownRepeat.NONE,
    /** 进阶设置：结束时间 */
    val hasEndDate: Boolean = false,
    val endDateIso: String = "",
    /** 进阶设置：正数包含起始日 (+1天) */
    val includeStartDay: Boolean = false,
    /** 进阶设置：显示精确时间（天/时/分/秒） */
    val showExactTime: Boolean = false,
    /** 进阶设置：高亮突出 · 更醒目 */
    val highlight: Boolean = false,
    /** 进阶设置：事件强调色（ARGB） */
    val colorHex: Long = DEFAULT_COLOR_HEX,
    /** 进阶设置：事件图标标识 */
    val iconKey: String = "calendar",
    val createdAt: Long = System.currentTimeMillis(),
    /** 由考试安排一键导入时记录的去重键 */
    val sourceExamKey: String = "",
) {
    companion object {
        const val DEFAULT_COLOR_HEX = 0xFF3B82F6L
    }
}

/** 计算后的实时展示状态 */
data class CountdownComputed(
    val event: CountdownEvent,
    val effectiveDate: LocalDate,
    val lunarDate: LunarDate,
    /** true 表示目标日已过去（正数模式「已经 / 第 N 天」），false 表示未来或当天（倒数模式） */
    val isPast: Boolean,
    val isToday: Boolean,
    /** 重复事件是否已超过用户设定的结束时间 */
    val endedByLimit: Boolean,
    val displayDays: Long,
    val exactDays: Long,
    val exactHours: Long,
    val exactMinutes: Long,
    val exactSeconds: Long,
) {
    /** 列表前导语：如「还有」「已经」「就是今天」 */
    val prefixLabel: String
        get() = when {
            isToday -> "就是今天"
            isPast -> "已经"
            else -> "还有"
        }

    /** 日期副标题：含星期与农历信息 */
    fun formattedDateSubtitle(): String {
        val week = "一二三四五六日"[effectiveDate.dayOfWeek.value - 1]
        val lunarPart = ChineseLunar.formatLunarShort(lunarDate)
        return "$effectiveDate 星期$week · $lunarPart"
    }

    fun exactBreakdownText(): String {
        val dir = if (isPast) "已过" else "剩余"
        return "$dir ${exactDays}天 ${exactHours}时 ${exactMinutes}分 ${exactSeconds}秒"
    }
}

object CountdownCalculator {

    val DEFAULT_NOTEBOOKS = listOf(
        CountdownNotebook("life", "生活", "heart", 0xFFEC4899L, builtIn = true),
        CountdownNotebook("study", "学习", "school", 0xFF3B82F6L, builtIn = true),
        CountdownNotebook("exam", "考试", "quiz", 0xFFF59E0BL, builtIn = true),
        CountdownNotebook("anniversary", "纪念日", "favorite", 0xFFE11D48L, builtIn = true),
    )

    val PRESET_COLORS = listOf(
        0xFF3B82F6L, // 天空蓝
        0xFF2E9F5BL, // 泥工绿
        0xFFF59E0BL, // 琥珀橙
        0xFFEC4899L, // 樱花粉
        0xFF8B5CF6L, // 薰衣草紫
        0xFFE11D48L, // 玫瑰红
        0xFF0EA5E9L, // 湖水青
        0xFF14B8A6L, // 薄荷绿
        0xFF6366F1L, // 靛蓝
        0xFF64748BL, // 石墨灰
    )

    val ICON_OPTIONS = listOf(
        "calendar" to "日历",
        "school" to "学业",
        "quiz" to "考试",
        "favorite" to "纪念日",
        "cake" to "生日",
        "flight" to "出行",
        "star" to "目标",
        "celebration" to "节日",
        "work" to "工作",
        "fitness" to "运动",
        "timer" to "打卡",
        "music" to "娱乐",
    )

    fun parseDate(iso: String): LocalDate? =
        runCatching { LocalDate.parse(iso.trim()) }.getOrNull()

    fun parseTime(hm: String): LocalTime {
        val parts = hm.trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 0
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        return LocalTime.of(h, m)
    }

    fun compute(event: CountdownEvent, now: LocalDateTime = LocalDateTime.now()): CountdownComputed {
        val today = now.toLocalDate()
        val baseSolar = resolveBaseSolarDate(event, today)
        val endLimit = if (event.hasEndDate) parseDate(event.endDateIso) else null
        var endedByLimit = false

        val effectiveDate = when (event.repeat) {
            CountdownRepeat.NONE -> baseSolar
            CountdownRepeat.WEEKLY -> advanceByWeeks(baseSolar, today)
            CountdownRepeat.MONTHLY -> advanceByMonths(baseSolar, today)
            CountdownRepeat.YEARLY -> {
                if (event.isLunar && event.lunarMonth in 1..12 && event.lunarDay in 1..30) {
                    ChineseLunar.nextLunarOccurrence(event.lunarMonth, event.lunarDay, event.lunarIsLeap, today)
                } else {
                    advanceByYears(baseSolar, today)
                }
            }
        }.let { candidate ->
            if (endLimit != null && candidate.isAfter(endLimit)) {
                endedByLimit = true
                endLimit
            } else {
                candidate
            }
        }

        val lunar = ChineseLunar.solarToLunar(effectiveDate)
        val rawDays = ChronoUnit.DAYS.between(today, effectiveDate)
        val isToday = rawDays == 0L
        val isPast = rawDays < 0L
        val displayDays = when {
            isToday -> if (event.includeStartDay) 1L else 0L
            isPast -> kotlin.math.abs(rawDays) + if (event.includeStartDay) 1L else 0L
            else -> rawDays
        }

        val targetDateTime = LocalDateTime.of(effectiveDate, parseTime(event.targetTimeHm))
        val durSeconds = kotlin.math.abs(Duration.between(now, targetDateTime).seconds)
        val exactDays = durSeconds / 86400
        val exactHours = (durSeconds % 86400) / 3600
        val exactMinutes = (durSeconds % 3600) / 60
        val exactSeconds = durSeconds % 60

        return CountdownComputed(
            event = event,
            effectiveDate = effectiveDate,
            lunarDate = lunar,
            isPast = isPast,
            isToday = isToday,
            endedByLimit = endedByLimit,
            displayDays = displayDays,
            exactDays = exactDays,
            exactHours = exactHours,
            exactMinutes = exactMinutes,
            exactSeconds = exactSeconds,
        )
    }

    private fun resolveBaseSolarDate(event: CountdownEvent, fallback: LocalDate): LocalDate {
        if (event.isLunar && event.lunarYear in 1900..2100 && event.lunarMonth in 1..12 && event.lunarDay in 1..30) {
            ChineseLunar.lunarToSolar(event.lunarYear, event.lunarMonth, event.lunarDay, event.lunarIsLeap)?.let {
                return it
            }
        }
        return parseDate(event.targetDateIso) ?: fallback
    }

    private fun advanceByWeeks(base: LocalDate, today: LocalDate): LocalDate {
        if (!base.isBefore(today)) return base
        val diff = ChronoUnit.DAYS.between(base, today)
        val weeks = (diff + 6) / 7
        return base.plusWeeks(weeks)
    }

    private fun advanceByMonths(base: LocalDate, today: LocalDate): LocalDate {
        var cursor = base
        var months = 0L
        while (cursor.isBefore(today) && months < 2400) {
            months++
            cursor = base.plusMonths(months)
        }
        return cursor
    }

    private fun advanceByYears(base: LocalDate, today: LocalDate): LocalDate {
        var cursor = base
        var years = 0L
        while (cursor.isBefore(today) && years < 200) {
            years++
            cursor = base.plusYears(years)
        }
        return cursor
    }
}
