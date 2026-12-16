package com.fengkao.timetable.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.fengkao.timetable.MainActivity

/** Widget 点击与交互意图工厂：深链跳转课程详情、学习/空教室/身份码及网格翻页广播 */
object WidgetClicks {

    const val ACTION_OPEN_COURSE = "com.fengkao.timetable.widget.OPEN_COURSE"
    const val EXTRA_COURSE_KEY = "com.fengkao.timetable.widget.EXTRA_COURSE_KEY"
    const val ACTION_OPEN_TAB = "com.fengkao.timetable.widget.OPEN_TAB"
    const val EXTRA_TAB = "com.fengkao.timetable.widget.EXTRA_TAB"
    const val ACTION_OPEN_ACADEMIC = "com.fengkao.timetable.widget.OPEN_ACADEMIC"
    const val EXTRA_ACADEMIC = "com.fengkao.timetable.widget.EXTRA_ACADEMIC"
    const val ACTION_OPEN_LIFE = "com.fengkao.timetable.widget.OPEN_LIFE"
    const val EXTRA_LIFE_PAGE = "com.fengkao.timetable.widget.EXTRA_LIFE_PAGE"
    const val ACTION_OPEN_CAMPUS = "com.fengkao.timetable.widget.OPEN_CAMPUS"
    const val EXTRA_CAMPUS_SEGMENT = "com.fengkao.timetable.widget.EXTRA_CAMPUS_SEGMENT"

    private const val RC_OPEN_APP = 1001
    private const val RC_OPEN_COURSE_BASE = 2000
    private const val RC_OPEN_TAB_BASE = 3000
    private const val RC_OPEN_ACADEMIC_BASE = 4000
    private const val RC_OPEN_LIFE_BASE = 4500
    private const val RC_OPEN_CAMPUS_BASE = 5000
    private const val RC_GRID_ACTION_BASE = 6000

    private val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    /** 打开课程表 App 主页 */
    fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_APP,
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 打开指定一级页签（0 课程 / 1 学习 / 2 生活 / 3 快递 / 4 我的） */
    fun openTab(context: Context, tab: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_TAB_BASE + tab,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_TAB)
                .putExtra(EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 打开「学习」下的指定教务子页（如 EMPTY_ROOMS） */
    fun openAcademic(context: Context, target: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_ACADEMIC_BASE + (target.hashCode().and(0x7FFF)),
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_ACADEMIC)
                .putExtra(EXTRA_ACADEMIC, target)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 打开「生活」下的指定子页（如 COUNTDOWN / CAMPUS_MAP / SPIN_WHEEL） */
    fun openLifePage(context: Context, page: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_LIFE_BASE + (page.hashCode().and(0x7FFF)),
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_LIFE)
                .putExtra(EXTRA_LIFE_PAGE, page)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 打开「快递」Tab 下的分段（0 快递 / 1 身份码） */
    fun openCampusSegment(context: Context, segment: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_CAMPUS_BASE + segment,
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_CAMPUS)
                .putExtra(EXTRA_CAMPUS_SEGMENT, segment)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 打开指定课程详情 */
    fun openCourse(context: Context, courseKey: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            RC_OPEN_COURSE_BASE + (courseKey.hashCode().and(0x7FFFFFFF) % 100000),
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_COURSE)
                .putExtra(EXTRA_COURSE_KEY, courseKey)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            FLAGS,
        )

    /** 4×4（2）周课表网格翻页广播（< ^ v >） */
    fun gridNavBroadcast(
        context: Context,
        appWidgetId: Int,
        action: String,
        opSlot: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RC_GRID_ACTION_BASE + (appWidgetId.and(0xFFFF) * 8) + opSlot,
            Intent(context, WidgetSchedule4x4GridProvider::class.java)
                .setAction(action)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
            FLAGS,
        )
}
