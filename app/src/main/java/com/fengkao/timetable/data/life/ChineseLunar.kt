package com.fengkao.timetable.data.life

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 农历日期 */
data class LunarDate(
    val year: Int,
    val month: Int,
    val day: Int,
    val isLeap: Boolean = false,
)

/**
 * 纯 Kotlin 1900–2100 农历转换引擎（查表法，零外部依赖）。
 * 用于倒数日「公历 / 农历」切换及按农历年重复（如农历生日）。
 */
object ChineseLunar {

    private const val MIN_YEAR = 1900
    private const val MAX_YEAR = 2100
    private val BASE_DATE: LocalDate = LocalDate.of(1900, 1, 31)

    // 每项编码一个农历年：bit0..3 为闰月月份（0表示无闰月），bit4..15 对应12..1月大小月（1为30天），bit16 为闰月大小
    private val LUNAR_INFO = intArrayOf(
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x06e95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x055c0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x0a2e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d160,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a2d0, 0x0d150, 0x0f252,
        0x0d520,
    )

    private val MONTH_NAMES = arrayOf(
        "", "正月", "二月", "三月", "四月", "五月", "六月", "七月", "八月", "九月", "十月", "冬月", "腊月",
    )

    private val DAY_NAMES = arrayOf(
        "", "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
    )

    fun leapMonthOfYear(year: Int): Int {
        if (year !in MIN_YEAR..MAX_YEAR) return 0
        return LUNAR_INFO[year - MIN_YEAR] and 0xf
    }

    fun leapDays(year: Int): Int {
        val leap = leapMonthOfYear(year)
        if (leap == 0) return 0
        return if ((LUNAR_INFO[year - MIN_YEAR] and 0x10000) != 0) 30 else 29
    }

    fun monthDays(year: Int, month: Int): Int {
        if (year !in MIN_YEAR..MAX_YEAR || month !in 1..12) return 29
        return if ((LUNAR_INFO[year - MIN_YEAR] and (0x10000 shr month)) != 0) 30 else 29
    }

    fun yearDays(year: Int): Int {
        if (year !in MIN_YEAR..MAX_YEAR) return 354
        var sum = 348
        val info = LUNAR_INFO[year - MIN_YEAR]
        var mask = 0x8000
        while (mask > 0x8) {
            if ((info and mask) != 0) sum += 1
            mask = mask shr 1
        }
        return sum + leapDays(year)
    }

    /** 公历转农历（超出 1900–2100 范围则按边界年裁剪） */
    fun solarToLunar(date: LocalDate): LunarDate {
        val safeDate = when {
            date.isBefore(BASE_DATE) -> BASE_DATE
            date.year > MAX_YEAR -> LocalDate.of(MAX_YEAR, 12, 31)
            else -> date
        }
        var offset = ChronoUnit.DAYS.between(BASE_DATE, safeDate).toInt()
        var year = MIN_YEAR
        while (year <= MAX_YEAR) {
            val daysInYear = yearDays(year)
            if (offset < daysInYear) break
            offset -= daysInYear
            year++
        }
        if (year > MAX_YEAR) year = MAX_YEAR

        val leapMonth = leapMonthOfYear(year)
        var isLeap = false
        var month = 1
        while (month <= 12) {
            val daysInMonth = if (isLeap) leapDays(year) else monthDays(year, month)
            if (offset < daysInMonth) break
            offset -= daysInMonth
            if (leapMonth > 0 && month == leapMonth && !isLeap) {
                isLeap = true
            } else {
                isLeap = false
                month++
            }
        }
        val day = offset + 1
        return LunarDate(year, month.coerceIn(1, 12), day.coerceIn(1, 30), isLeap)
    }

    /** 农历转公历；若指定闰月当年不存在或日期超限则返回 null */
    fun lunarToSolar(year: Int, month: Int, day: Int, isLeap: Boolean = false): LocalDate? {
        if (year !in MIN_YEAR..MAX_YEAR || month !in 1..12 || day !in 1..30) return null
        val leapMonth = leapMonthOfYear(year)
        if (isLeap && leapMonth != month) return null
        val maxDay = if (isLeap) leapDays(year) else monthDays(year, month)
        if (day > maxDay) return null

        var offset = 0L
        for (y in MIN_YEAR until year) {
            offset += yearDays(y)
        }
        for (m in 1 until month) {
            offset += monthDays(year, m)
            if (leapMonth == m) offset += leapDays(year)
        }
        if (isLeap) {
            offset += monthDays(year, month)
        }
        offset += (day - 1)
        return BASE_DATE.plusDays(offset)
    }

    /**
     * 计算某农历月日在 [from]（含）之后的最近一次公历日期（用于农历生日/纪念日每年重复）。
     * 若目标年份没有对应的闰月则自动回落至平月；若遇小月无三十日则顺落二十九日。
     */
    fun nextLunarOccurrence(month: Int, day: Int, isLeap: Boolean, from: LocalDate): LocalDate {
        val approxStartYear = (from.year - 1).coerceAtLeast(MIN_YEAR)
        for (y in approxStartYear..MAX_YEAR) {
            val useLeap = isLeap && leapMonthOfYear(y) == month
            val maxDay = if (useLeap) leapDays(y) else monthDays(y, month)
            val safeDay = day.coerceIn(1, maxDay)
            val candidate = lunarToSolar(y, month, safeDay, useLeap) ?: continue
            if (!candidate.isBefore(from)) return candidate
        }
        return from
    }

    fun formatMonthDay(month: Int, day: Int, isLeap: Boolean): String {
        val mName = MONTH_NAMES.getOrElse(month) { "${month}月" }
        val dName = DAY_NAMES.getOrElse(day) { "${day}日" }
        return if (isLeap) "闰$mName$dName" else "$mName$dName"
    }

    fun formatLunarShort(lunar: LunarDate): String =
        "农历${formatMonthDay(lunar.month, lunar.day, lunar.isLeap)}"

    fun formatLunarFull(lunar: LunarDate): String =
        "${lunar.year}年${formatMonthDay(lunar.month, lunar.day, lunar.isLeap)}"
}
