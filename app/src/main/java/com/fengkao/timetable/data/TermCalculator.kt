package com.fengkao.timetable.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** 学年 + 学期序号（xnm：如 2025 表示 2025-2026 学年；term：1/2/3） */
data class TermSpec(val xnm: Int, val term: Int) {
    /** Academic order, independent of the calendar year in which a term ends. */
    val rank: Int get() = xnm * 3 + term
    val label: String
        get() = "$xnm-${xnm + 1}学年 第${term}学期"
}

object TermCalculator {
    fun shouldReplaceLatest(existing: TermSpec?, incoming: TermSpec): Boolean =
        existing == null || incoming.rank >= existing.rank

    /**
     * 自动同步始终以当前官方/日历学期为目标，不再被曾翻看过的未来学期缓存劫持。
     */
    fun automaticTarget(calendar: TermSpec, cached: TermSpec?): TermSpec = calendar

    fun today(): LocalDate = LocalDate.now()

    /**
     * 按校历规则推断“当前”学期：
     * 9月起秋季学期（当年学年第1学期，如 2026-09-01 → 2026-2027 学年第1学期）；
     * 3月起春季学期（上学年第2学期，如 2027-03-05 → 2026-2027 学年第2学期）；
     * 1月–2月（寒假/秋季学期考试周）归上学年秋季学期。
     */
    fun autoTerm(today: LocalDate = today()): TermSpec {
        val month = today.monthValue
        return when {
            month >= 9 -> TermSpec(today.year, 1)
            month >= 3 -> TermSpec(today.year - 1, 2)
            else -> TermSpec(today.year - 1, 1)
        }
    }

    /** 学期起始日默认推算：第1学期=8月末的第一个周一；第2学期=2月末的第一个周一 */
    fun defaultTermStart(xnm: Int, term: Int): LocalDate {
        val anchor = when (term) {
            2 -> LocalDate.of(xnm + 1, 2, 23)
            3 -> LocalDate.of(xnm + 1, 6, 1)
            else -> LocalDate.of(xnm, 8, 26)
        }
        return anchor.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
    }

    /** 今天处于第几周（寒假等超出范围时夹取到 1..30） */
    fun weekOf(termStart: LocalDate, today: LocalDate = today()): Int {
        val days = ChronoUnit.DAYS.between(termStart, today)
        if (days < 0) return 1
        return (days / 7).toInt() + 1
    }

    fun weekStart(termStart: LocalDate, week: Int): LocalDate =
        termStart.plusDays(((week - 1) * 7L).coerceAtLeast(0))

    /**
     * 可选学年：入学年级 + 学制决定「从入学到毕业」的区间。
     * 未设置年级（<=0）时回退为当前学年前后各一年，保证选项不会空。
     */
    fun academicYears(centerXnm: Int, enrollmentYear: Int, programYears: Int): List<Int> =
        if (enrollmentYear in 1990..2100 && programYears in 1..8) {
            (enrollmentYear until enrollmentYear + programYears).toList()
        } else {
            (centerXnm - 1..centerXnm + 1).toList()
        }

    /** 学年学期可选项：按年级与学制裁剪，2025 级四年制 → 2025-2026 到 2028-2029 共 8 个学期 */
    fun selectableTerms(center: TermSpec, enrollmentYear: Int = 0, programYears: Int = 4): List<TermSpec> =
        academicYears(center.xnm, enrollmentYear, programYears).flatMap { listOf(TermSpec(it, 1), TermSpec(it, 2)) }

    /** 毕业时间文案：入学年级 + 学制 */
    fun graduationLabel(enrollmentYear: Int, programYears: Int): String =
        if (enrollmentYear in 1990..2100) "${enrollmentYear + programYears} 年毕业（${programYears} 年制）" else ""
}
