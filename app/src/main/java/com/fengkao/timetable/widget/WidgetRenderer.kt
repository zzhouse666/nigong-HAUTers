package com.fengkao.timetable.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.fengkao.timetable.R
import com.fengkao.timetable.data.life.CountdownComputed
import com.fengkao.timetable.data.life.CountdownNotebook
import java.time.format.DateTimeFormatter

/**
 * 澎湃 OS 4 极微磨砂桌面小部件统一渲染器（7 款组件共用同一套高对比卡片视觉令牌）。
 */
object WidgetRenderer {

    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm")

    private val BAR_RES = intArrayOf(
        R.drawable.widget_bar_0,
        R.drawable.widget_bar_1,
        R.drawable.widget_bar_2,
        R.drawable.widget_bar_3,
        R.drawable.widget_bar_4,
        R.drawable.widget_bar_5,
    )

    private val BAR_TEXT_COLORS = intArrayOf(
        R.color.wg_bar_0,
        R.color.wg_bar_1,
        R.color.wg_bar_2,
        R.color.wg_bar_3,
        R.color.wg_bar_4,
        R.color.wg_bar_5,
    )

    private val DOT_IDS = intArrayOf(
        R.id.wg_dot_0,
        R.id.wg_dot_1,
        R.id.wg_dot_2,
        R.id.wg_dot_3,
    )

    private val GRID_BG_RES = intArrayOf(
        R.drawable.widget_grid_tile_0,
        R.drawable.widget_grid_tile_1,
        R.drawable.widget_grid_tile_2,
        R.drawable.widget_grid_tile_3,
        R.drawable.widget_grid_tile_4,
        R.drawable.widget_grid_tile_5,
    )

    private val GRID_FG_COLORS = intArrayOf(
        R.color.wg_grid_fg_0,
        R.color.wg_grid_fg_1,
        R.color.wg_grid_fg_2,
        R.color.wg_grid_fg_3,
        R.color.wg_grid_fg_4,
        R.color.wg_grid_fg_5,
    )

    private val GRID_SUB_COLORS = intArrayOf(
        R.color.wg_grid_sub_0,
        R.color.wg_grid_sub_1,
        R.color.wg_grid_sub_2,
        R.color.wg_grid_sub_3,
        R.color.wg_grid_sub_4,
        R.color.wg_grid_sub_5,
    )

    private data class ListRowIds(
        val row: Int,
        val times: Int,
        val start: Int,
        val end: Int,
        val bar: Int,
        val info: Int,
        val title: Int,
        val sub: Int,
    )

    private val LIST_ROWS = arrayOf(
        ListRowIds(R.id.wg_row_0, R.id.wg_row_0_times, R.id.wg_row_0_start, R.id.wg_row_0_end, R.id.wg_row_0_bar, R.id.wg_row_0_info, R.id.wg_row_0_title, R.id.wg_row_0_sub),
        ListRowIds(R.id.wg_row_1, R.id.wg_row_1_times, R.id.wg_row_1_start, R.id.wg_row_1_end, R.id.wg_row_1_bar, R.id.wg_row_1_info, R.id.wg_row_1_title, R.id.wg_row_1_sub),
        ListRowIds(R.id.wg_row_2, R.id.wg_row_2_times, R.id.wg_row_2_start, R.id.wg_row_2_end, R.id.wg_row_2_bar, R.id.wg_row_2_info, R.id.wg_row_2_title, R.id.wg_row_2_sub),
        ListRowIds(R.id.wg_row_3, R.id.wg_row_3_times, R.id.wg_row_3_start, R.id.wg_row_3_end, R.id.wg_row_3_bar, R.id.wg_row_3_info, R.id.wg_row_3_title, R.id.wg_row_3_sub),
    )

    private data class GridCellIds(val cell: Int, val title: Int, val place: Int)

    private val GRID_DAY_HEADERS = intArrayOf(
        R.id.wg_day_h_0, R.id.wg_day_h_1, R.id.wg_day_h_2, R.id.wg_day_h_3,
    )

    private val GRID_TIME_STARTS = intArrayOf(
        R.id.wg_row_t_start_0, R.id.wg_row_t_start_1, R.id.wg_row_t_start_2, R.id.wg_row_t_start_3,
    )

    private val GRID_TIME_ENDS = intArrayOf(
        R.id.wg_row_t_end_0, R.id.wg_row_t_end_1, R.id.wg_row_t_end_2, R.id.wg_row_t_end_3,
    )

    private val GRID_CELLS = arrayOf(
        arrayOf(
            GridCellIds(R.id.wg_cell_0_0, R.id.wg_cell_title_0_0, R.id.wg_cell_place_0_0),
            GridCellIds(R.id.wg_cell_0_1, R.id.wg_cell_title_0_1, R.id.wg_cell_place_0_1),
            GridCellIds(R.id.wg_cell_0_2, R.id.wg_cell_title_0_2, R.id.wg_cell_place_0_2),
            GridCellIds(R.id.wg_cell_0_3, R.id.wg_cell_title_0_3, R.id.wg_cell_place_0_3),
        ),
        arrayOf(
            GridCellIds(R.id.wg_cell_1_0, R.id.wg_cell_title_1_0, R.id.wg_cell_place_1_0),
            GridCellIds(R.id.wg_cell_1_1, R.id.wg_cell_title_1_1, R.id.wg_cell_place_1_1),
            GridCellIds(R.id.wg_cell_1_2, R.id.wg_cell_title_1_2, R.id.wg_cell_place_1_2),
            GridCellIds(R.id.wg_cell_1_3, R.id.wg_cell_title_1_3, R.id.wg_cell_place_1_3),
        ),
        arrayOf(
            GridCellIds(R.id.wg_cell_2_0, R.id.wg_cell_title_2_0, R.id.wg_cell_place_2_0),
            GridCellIds(R.id.wg_cell_2_1, R.id.wg_cell_title_2_1, R.id.wg_cell_place_2_1),
            GridCellIds(R.id.wg_cell_2_2, R.id.wg_cell_title_2_2, R.id.wg_cell_place_2_2),
            GridCellIds(R.id.wg_cell_2_3, R.id.wg_cell_title_2_3, R.id.wg_cell_place_2_3),
        ),
        arrayOf(
            GridCellIds(R.id.wg_cell_3_0, R.id.wg_cell_title_3_0, R.id.wg_cell_place_3_0),
            GridCellIds(R.id.wg_cell_3_1, R.id.wg_cell_title_3_1, R.id.wg_cell_place_3_1),
            GridCellIds(R.id.wg_cell_3_2, R.id.wg_cell_title_3_2, R.id.wg_cell_place_3_2),
            GridCellIds(R.id.wg_cell_3_3, R.id.wg_cell_title_3_3, R.id.wg_cell_place_3_3),
        ),
    )

    // ---------------------------------------------------------------- 1. 课表 2×2

    fun renderSchedule2x2(context: Context, snap: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule_2x2)
        bindCompactBoard(context, views, snap.board, R.id.widget_root)
        return views
    }

    // ---------------------------------------------------------------- 2. 常用功能 4×2

    fun renderCommonActions(context: Context, snap: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_common_actions)
        bindCompactBoard(context, views, snap.board, R.id.wg_left_panel)
        views.setOnClickPendingIntent(R.id.wg_btn_xuexitong, WidgetClicks.openTab(context, 1))
        views.setOnClickPendingIntent(R.id.wg_btn_empty_rooms, WidgetClicks.openAcademic(context, "EMPTY_ROOMS"))
        views.setOnClickPendingIntent(R.id.wg_btn_idcode, WidgetClicks.openCampusSegment(context, 1))
        views.setOnClickPendingIntent(R.id.wg_btn_soon, WidgetClicks.openApp(context))
        return views
    }

    private fun bindCompactBoard(
        context: Context,
        views: RemoteViews,
        board: WidgetDayBoard,
        clickViewId: Int,
    ) {
        views.setTextViewText(R.id.wg_header_left, board.headerLeftShort)
        views.setTextViewText(R.id.wg_header_right, board.headerRight)
        views.setViewVisibility(R.id.wg_header_right, if (board.headerRight.isBlank()) View.GONE else View.VISIBLE)

        val courses = board.courses
        if (courses.isEmpty()) {
            views.setViewVisibility(R.id.wg_content_course, View.GONE)
            views.setViewVisibility(R.id.wg_content_empty, View.VISIBLE)
            views.setTextViewText(R.id.wg_empty_text, board.emptyText ?: "今日课程已上完")
            views.setOnClickPendingIntent(clickViewId, WidgetClicks.openApp(context))
            return
        }

        val first = courses.first()
        views.setViewVisibility(R.id.wg_content_course, View.VISIBLE)
        views.setViewVisibility(R.id.wg_content_empty, View.GONE)
        views.setTextViewText(R.id.wg2_title, first.name)
        views.setTextViewText(R.id.wg2_time, "${first.start.format(TIME_FMT)}-${first.end.format(TIME_FMT)}")
        if (first.place.isNotBlank()) {
            views.setViewVisibility(R.id.wg2_room_row, View.VISIBLE)
            views.setTextViewText(R.id.wg2_room, first.place)
        } else {
            views.setViewVisibility(R.id.wg2_room_row, View.GONE)
        }
        val extraCount = (courses.size - 1).coerceAtLeast(0)
        bindFooter(views, extraCount)
        views.setOnClickPendingIntent(
            clickViewId,
            if (first.key.startsWith("demo")) WidgetClicks.openApp(context) else WidgetClicks.openCourse(context, first.key),
        )
    }

    // ---------------------------------------------------------------- 3. 课表 4×2

    fun renderSchedule4x2(context: Context, snap: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule_4x2)
        val board = snap.board
        views.setTextViewText(R.id.wg_header_left, board.headerLeft)
        views.setTextViewText(R.id.wg_header_right, board.headerRight)
        views.setViewVisibility(R.id.wg_header_right, if (board.headerRight.isBlank()) View.GONE else View.VISIBLE)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetClicks.openApp(context))

        val courses = board.courses
        if (courses.isEmpty()) {
            views.setViewVisibility(R.id.wg_list_container, View.GONE)
            views.setViewVisibility(R.id.wg_footer, View.GONE)
            views.setViewVisibility(R.id.wg_content_empty, View.VISIBLE)
            views.setTextViewText(R.id.wg_empty_text, board.emptyText ?: "今日课程已上完")
            return views
        }

        views.setViewVisibility(R.id.wg_list_container, View.VISIBLE)
        views.setViewVisibility(R.id.wg_content_empty, View.GONE)

        bindCourseRow(context, views, LIST_ROWS[0], courses[0])
        if (courses.size >= 2) {
            bindCourseRow(context, views, LIST_ROWS[1], courses[1])
        } else {
            // 仅有一节课时第二行保留半透液态玻璃空槽，视觉上平衡且对齐图 1
            val r1 = LIST_ROWS[1]
            views.setViewVisibility(r1.row, View.VISIBLE)
            views.setViewVisibility(r1.times, View.INVISIBLE)
            views.setViewVisibility(r1.bar, View.INVISIBLE)
            views.setViewVisibility(r1.info, View.INVISIBLE)
            views.setOnClickPendingIntent(r1.row, WidgetClicks.openApp(context))
        }
        bindFooter(views, (courses.size - 2).coerceAtLeast(0))
        return views
    }

    // ---------------------------------------------------------------- 4. 课表 4×4（1）今日纵览

    fun renderSchedule4x4List(context: Context, snap: WidgetSnapshot): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule_4x4_list)
        val board = snap.board
        views.setTextViewText(R.id.wg_header_left, board.headerLeft)
        views.setTextViewText(R.id.wg_header_right, board.headerRight)
        views.setViewVisibility(R.id.wg_header_right, if (board.headerRight.isBlank()) View.GONE else View.VISIBLE)
        views.setOnClickPendingIntent(R.id.widget_root, WidgetClicks.openApp(context))

        val courses = board.courses
        if (courses.isEmpty()) {
            views.setViewVisibility(R.id.wg_list_container, View.GONE)
            views.setViewVisibility(R.id.wg_footer, View.GONE)
            views.setViewVisibility(R.id.wg_content_empty, View.VISIBLE)
            views.setTextViewText(R.id.wg_empty_text, board.emptyText ?: "今日课程已上完")
            return views
        }

        views.setViewVisibility(R.id.wg_list_container, View.VISIBLE)
        views.setViewVisibility(R.id.wg_content_empty, View.GONE)

        for (i in 0 until 4) {
            if (i < courses.size) {
                bindCourseRow(context, views, LIST_ROWS[i], courses[i])
            } else {
                views.setViewVisibility(LIST_ROWS[i].row, View.GONE)
            }
        }
        bindFooter(views, (courses.size - 4).coerceAtLeast(0))
        return views
    }

    private fun bindCourseRow(
        context: Context,
        views: RemoteViews,
        ids: ListRowIds,
        c: WidgetCourse,
    ) {
        views.setViewVisibility(ids.row, View.VISIBLE)
        views.setViewVisibility(ids.times, View.VISIBLE)
        views.setViewVisibility(ids.bar, View.VISIBLE)
        views.setViewVisibility(ids.info, View.VISIBLE)
        views.setTextViewText(ids.start, c.start.format(TIME_FMT))
        views.setTextViewText(ids.end, c.end.format(TIME_FMT))
        views.setInt(ids.bar, "setBackgroundResource", BAR_RES[c.colorIndex.coerceIn(BAR_RES.indices)])
        views.setTextViewText(ids.title, c.name)
        val parts = buildList {
            add(c.periodText)
            if (c.place.isNotBlank()) add(c.place)
            if (c.teacher.isNotBlank()) add(c.teacher)
        }
        views.setTextViewText(ids.sub, parts.joinToString(" | "))
        views.setOnClickPendingIntent(
            ids.row,
            if (c.key.startsWith("demo")) WidgetClicks.openApp(context) else WidgetClicks.openCourse(context, c.key),
        )
    }

    private fun bindFooter(views: RemoteViews, extraCount: Int) {
        if (extraCount <= 0) {
            views.setViewVisibility(R.id.wg_footer, View.GONE)
            return
        }
        views.setViewVisibility(R.id.wg_footer, View.VISIBLE)
        views.setTextViewText(R.id.wg_more_text, "其他 ${extraCount} 节课程")
        val dotCount = extraCount.coerceIn(1, DOT_IDS.size)
        for (i in DOT_IDS.indices) {
            views.setViewVisibility(DOT_IDS[i], if (i < dotCount) View.VISIBLE else View.GONE)
        }
    }

    // ---------------------------------------------------------------- 5. 课表 4×4（2）周览网格

    fun renderSchedule4x4Grid(
        context: Context,
        grid: WidgetWeekGrid,
        appWidgetId: Int,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_schedule_4x4_grid)
        views.setTextViewText(R.id.wg_grid_week, grid.weekLabel)
        views.setTextViewText(R.id.wg_grid_range, grid.rangeLabel)
        views.setOnClickPendingIntent(R.id.wg_grid_header, WidgetClicks.openApp(context))

        val normalHeaderInk = ContextCompat.getColor(context, R.color.wg_text2)
        val accentInk = ContextCompat.getColor(context, R.color.wg_accent)

        for (c in 0 until 4) {
            val hId = GRID_DAY_HEADERS[c]
            val col = grid.columns.getOrNull(c)
            if (col == null) {
                views.setViewVisibility(hId, View.GONE)
            } else {
                views.setViewVisibility(hId, View.VISIBLE)
                views.setTextViewText(hId, col.label)
                views.setTextColor(hId, if (col.isToday) accentInk else normalHeaderInk)
            }
        }

        for (r in 0 until 4) {
            val slot = grid.slots.getOrNull(r)
            views.setTextViewText(GRID_TIME_STARTS[r], slot?.startText.orEmpty())
            views.setTextViewText(GRID_TIME_ENDS[r], slot?.endText.orEmpty())

            for (c in 0 until 4) {
                val ids = GRID_CELLS[r][c]
                if (c >= grid.columns.size) {
                    views.setViewVisibility(ids.cell, View.GONE)
                    continue
                }
                views.setViewVisibility(ids.cell, View.VISIBLE)
                val course = grid.cells.getOrNull(r)?.getOrNull(c)
                if (course != null) {
                    val idx = course.colorIndex.coerceIn(GRID_BG_RES.indices)
                    views.setInt(ids.cell, "setBackgroundResource", GRID_BG_RES[idx])
                    views.setViewVisibility(ids.title, View.VISIBLE)
                    views.setTextViewText(ids.title, course.nameShort)
                    views.setTextColor(ids.title, ContextCompat.getColor(context, GRID_FG_COLORS[idx]))
                    if (course.place.isNotBlank()) {
                        views.setViewVisibility(ids.place, View.VISIBLE)
                        views.setTextViewText(ids.place, "@${course.place}")
                        views.setTextColor(ids.place, ContextCompat.getColor(context, GRID_SUB_COLORS[idx]))
                    } else {
                        views.setViewVisibility(ids.place, View.GONE)
                    }
                    views.setOnClickPendingIntent(
                        ids.cell,
                        if (course.key.startsWith("demo")) WidgetClicks.openApp(context)
                        else WidgetClicks.openCourse(context, course.key),
                    )
                } else {
                    views.setInt(ids.cell, "setBackgroundResource", R.drawable.widget_grid_empty_tile)
                    views.setViewVisibility(ids.title, View.INVISIBLE)
                    views.setViewVisibility(ids.place, View.GONE)
                    views.setOnClickPendingIntent(ids.cell, WidgetClicks.openApp(context))
                }
            }
        }

        if (appWidgetId > 0) {
            views.setOnClickPendingIntent(
                R.id.wg_btn_prev,
                WidgetClicks.gridNavBroadcast(context, appWidgetId, WidgetSchedule4x4GridProvider.ACTION_GRID_PREV, 0),
            )
            views.setOnClickPendingIntent(
                R.id.wg_btn_up,
                WidgetClicks.gridNavBroadcast(context, appWidgetId, WidgetSchedule4x4GridProvider.ACTION_GRID_UP, 1),
            )
            views.setOnClickPendingIntent(
                R.id.wg_btn_down,
                WidgetClicks.gridNavBroadcast(context, appWidgetId, WidgetSchedule4x4GridProvider.ACTION_GRID_DOWN, 2),
            )
            views.setOnClickPendingIntent(
                R.id.wg_btn_next,
                WidgetClicks.gridNavBroadcast(context, appWidgetId, WidgetSchedule4x4GridProvider.ACTION_GRID_NEXT, 3),
            )
        } else {
            val open = WidgetClicks.openApp(context)
            views.setOnClickPendingIntent(R.id.wg_btn_prev, open)
            views.setOnClickPendingIntent(R.id.wg_btn_up, open)
            views.setOnClickPendingIntent(R.id.wg_btn_down, open)
            views.setOnClickPendingIntent(R.id.wg_btn_next, open)
        }
        return views
    }

    // ---------------------------------------------------------------- 6 & 7. 倒数日 2×2 & 4×2

    fun renderCountdown2x2(
        context: Context,
        items: List<CountdownComputed>,
        notebooks: List<CountdownNotebook>,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_countdown_2x2)
        val openCd = WidgetClicks.openLifePage(context, "COUNTDOWN")
        views.setOnClickPendingIntent(R.id.widget_root, openCd)

        val hero = items.firstOrNull { it.event.pinned } ?: items.firstOrNull()
        if (hero == null) {
            views.setTextViewText(R.id.wg_cd_notebook, "倒数日")
            views.setViewVisibility(R.id.wg_cd_badge, View.GONE)
            views.setViewVisibility(R.id.wg_cd_content, View.GONE)
            views.setViewVisibility(R.id.wg_cd_empty, View.VISIBLE)
            return views
        }

        val nbName = notebooks.firstOrNull { it.id == hero.event.notebookId }?.name ?: "倒数日"
        val ink = ContextCompat.getColor(context, BAR_TEXT_COLORS[barIndexForColor(hero.event.colorHex)])
        val week = "一二三四五六日"[hero.effectiveDate.dayOfWeek.value - 1]

        views.setViewVisibility(R.id.wg_cd_badge, View.VISIBLE)
        views.setViewVisibility(R.id.wg_cd_content, View.VISIBLE)
        views.setViewVisibility(R.id.wg_cd_empty, View.GONE)
        views.setTextViewText(R.id.wg_cd_notebook, nbName)
        views.setTextViewText(R.id.wg_cd_badge, hero.prefixLabel)
        views.setTextColor(R.id.wg_cd_badge, ink)
        views.setTextViewText(R.id.wg_cd_title, hero.event.title)
        views.setTextViewText(R.id.wg_cd_days, hero.displayDays.toString())
        views.setTextColor(R.id.wg_cd_days, ink)
        views.setTextViewText(R.id.wg_cd_date, "${hero.effectiveDate} · 周$week")
        return views
    }

    fun renderCountdown4x2(
        context: Context,
        items: List<CountdownComputed>,
        notebooks: List<CountdownNotebook>,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_countdown_4x2)
        val openCd = WidgetClicks.openLifePage(context, "COUNTDOWN")
        views.setOnClickPendingIntent(R.id.widget_root, openCd)

        val hero = items.firstOrNull { it.event.pinned } ?: items.firstOrNull()
        if (hero == null) {
            views.setTextViewText(R.id.wg_cd_hero_badge, "倒数日")
            views.setTextViewText(R.id.wg_cd_hero_title, "点击添加重要日子")
            views.setTextViewText(R.id.wg_cd_hero_days, "0")
            views.setTextViewText(R.id.wg_cd_hero_date, "公历 / 农历均支持")
            views.setViewVisibility(R.id.wg_cd_list_col, View.GONE)
            return views
        }

        val heroInk = ContextCompat.getColor(context, BAR_TEXT_COLORS[barIndexForColor(hero.event.colorHex)])
        val nbName = notebooks.firstOrNull { it.id == hero.event.notebookId }?.name ?: "倒数日"
        views.setTextViewText(R.id.wg_cd_hero_badge, "$nbName · ${hero.prefixLabel}")
        views.setTextColor(R.id.wg_cd_hero_badge, heroInk)
        views.setTextViewText(R.id.wg_cd_hero_title, hero.event.title)
        views.setTextViewText(R.id.wg_cd_hero_days, hero.displayDays.toString())
        views.setTextColor(R.id.wg_cd_hero_days, heroInk)
        views.setTextViewText(R.id.wg_cd_hero_date, hero.effectiveDate.toString())

        val tail = items.filterNot { it.event.id == hero.event.id }.take(3)
        if (tail.isEmpty()) {
            views.setViewVisibility(R.id.wg_cd_list_col, View.GONE)
            return views
        }

        views.setViewVisibility(R.id.wg_cd_list_col, View.VISIBLE)
        val rowIds = arrayOf(
            Triple(R.id.wg_cd_item_0, R.id.wg_cd_bar_0, Pair(R.id.wg_cd_name_0, R.id.wg_cd_val_0)),
            Triple(R.id.wg_cd_item_1, R.id.wg_cd_bar_1, Pair(R.id.wg_cd_name_1, R.id.wg_cd_val_1)),
            Triple(R.id.wg_cd_item_2, R.id.wg_cd_bar_2, Pair(R.id.wg_cd_name_2, R.id.wg_cd_val_2)),
        )
        for (i in rowIds.indices) {
            val (itemId, barId, texts) = rowIds[i]
            val item = tail.getOrNull(i)
            if (item == null) {
                views.setViewVisibility(itemId, View.INVISIBLE)
            } else {
                views.setViewVisibility(itemId, View.VISIBLE)
                val idx = barIndexForColor(item.event.colorHex)
                views.setInt(barId, "setBackgroundResource", BAR_RES[idx])
                views.setTextViewText(texts.first, "${item.event.title}${if (item.isToday) "" else item.prefixLabel}")
                views.setTextViewText(texts.second, if (item.isToday) "今天" else "${item.displayDays}天")
                views.setTextColor(texts.second, ContextCompat.getColor(context, BAR_TEXT_COLORS[idx]))
            }
        }
        return views
    }

    private fun barIndexForColor(colorHex: Long): Int = when (colorHex) {
        0xFF3B82F6L, 0xFF0EA5E9L, 0xFF6366F1L -> 0
        0xFF14B8A6L -> 1
        0xFFF59E0BL -> 2
        0xFFEC4899L, 0xFFE11D48L -> 3
        0xFF2E9F5BL -> 4
        0xFF8B5CF6L -> 5
        else -> 0
    }
}
