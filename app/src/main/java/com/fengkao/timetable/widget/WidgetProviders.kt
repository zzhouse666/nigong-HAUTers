package com.fengkao.timetable.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 桌面 Widget Provider 基类（5 款液态玻璃小部件共用刷新机制）。
 */
abstract class BaseWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        refreshInBackground(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        refreshInBackground(context)
    }

    override fun onEnabled(context: Context) {
        refreshInBackground(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == WidgetAlarm.ACTION_TICK) {
            refreshInBackground(context)
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onDisabled(context: Context) {
        if (!anyBound(context)) {
            WidgetAlarm.cancel(context)
        }
    }

    protected fun refreshInBackground(context: Context) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetUpdater.updateAll(context.applicationContext)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        val ALL_PROVIDERS: List<Class<out AppWidgetProvider>> = listOf(
            WidgetSchedule2x2Provider::class.java,
            WidgetCommonActionsProvider::class.java,
            WidgetSchedule4x2Provider::class.java,
            WidgetSchedule4x4ListProvider::class.java,
            WidgetSchedule4x4GridProvider::class.java,
            WidgetCountdown2x2Provider::class.java,
            WidgetCountdown4x2Provider::class.java,
        )

        /** 当前桌面上是否有任何本 App 的 Widget */
        fun anyBound(context: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(context) ?: return false
            return ALL_PROVIDERS.any { cls ->
                mgr.getAppWidgetIds(ComponentName(context, cls))?.isNotEmpty() == true
            }
        }
    }
}

/** 课表 2×2 */
class WidgetSchedule2x2Provider : BaseWidgetProvider()

/** 常用功能 4×2（左侧 2×2 课表 + 右侧四快捷入口） */
class WidgetCommonActionsProvider : BaseWidgetProvider()

/** 课表 4×2（双行今日课程 / 明日预告） */
class WidgetSchedule4x2Provider : BaseWidgetProvider()

/** 课表 4×4（1）今日纵览 */
class WidgetSchedule4x4ListProvider : BaseWidgetProvider()

/** 倒数日 2×2 */
class WidgetCountdown2x2Provider : BaseWidgetProvider()

/** 倒数日 4×2 */
class WidgetCountdown4x2Provider : BaseWidgetProvider()

/** 课表 4×4（2）周览网格（支持 < ^ v > 切换半周与晚课） */
class WidgetSchedule4x4GridProvider : BaseWidgetProvider() {

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetGridPrefs.delete(context, it) }
        super.onDeleted(context, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        )
        if (action in GRID_ACTIONS && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val cur = WidgetGridPrefs.read(context, appWidgetId)
            when (action) {
                ACTION_GRID_PREV -> WidgetGridPrefs.update(context, appWidgetId, halfWeek = if (cur.halfWeek == 0) 1 else 0)
                ACTION_GRID_NEXT -> WidgetGridPrefs.update(context, appWidgetId, halfWeek = if (cur.halfWeek == 1) 0 else 1)
                ACTION_GRID_UP -> WidgetGridPrefs.update(context, appWidgetId, periodPage = 0)
                ACTION_GRID_DOWN -> WidgetGridPrefs.update(context, appWidgetId, periodPage = 1)
            }
            val result = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    WidgetUpdater.updateSingleGrid(context.applicationContext, appWidgetId)
                } finally {
                    result.finish()
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_GRID_PREV = "com.fengkao.timetable.widget.GRID_PREV"
        const val ACTION_GRID_NEXT = "com.fengkao.timetable.widget.GRID_NEXT"
        const val ACTION_GRID_UP = "com.fengkao.timetable.widget.GRID_UP"
        const val ACTION_GRID_DOWN = "com.fengkao.timetable.widget.GRID_DOWN"
        private val GRID_ACTIONS = setOf(ACTION_GRID_PREV, ACTION_GRID_NEXT, ACTION_GRID_UP, ACTION_GRID_DOWN)
    }
}
