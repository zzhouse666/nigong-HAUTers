package com.fengkao.timetable.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.fengkao.timetable.data.life.CountdownStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Widget 刷新入口：读取本地课表与设置 → 统一渲染 5 款液态玻璃桌面小部件 → 调度下一次自动刷新。
 */
object WidgetUpdater {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun requestUpdateAll(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { updateAll(app) } }
    }

    suspend fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        val snap = WidgetData.load(context)

        mgr.getAppWidgetIds(ComponentName(context, WidgetSchedule2x2Provider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderSchedule2x2(context, snap)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        mgr.getAppWidgetIds(ComponentName(context, WidgetCommonActionsProvider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderCommonActions(context, snap)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        mgr.getAppWidgetIds(ComponentName(context, WidgetSchedule4x2Provider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderSchedule4x2(context, snap)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        mgr.getAppWidgetIds(ComponentName(context, WidgetSchedule4x4ListProvider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderSchedule4x4List(context, snap)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        mgr.getAppWidgetIds(ComponentName(context, WidgetSchedule4x4GridProvider::class.java))
            ?.forEach { id ->
                val grid = WidgetData.loadGrid(context, id)
                mgr.updateAppWidget(id, WidgetRenderer.renderSchedule4x4Grid(context, grid, id))
            }

        val countdownItems = CountdownStore.loadComputedSync(context)
        val countdownNotebooks = CountdownStore.loadNotebooksSync(context)

        mgr.getAppWidgetIds(ComponentName(context, WidgetCountdown2x2Provider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderCountdown2x2(context, countdownItems, countdownNotebooks)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        mgr.getAppWidgetIds(ComponentName(context, WidgetCountdown4x2Provider::class.java))
            ?.takeIf { it.isNotEmpty() }
            ?.let { ids ->
                val views = WidgetRenderer.renderCountdown4x2(context, countdownItems, countdownNotebooks)
                ids.forEach { mgr.updateAppWidget(it, views) }
            }

        WidgetAlarm.scheduleNext(context, snap)
    }

    suspend fun updateSingleGrid(context: Context, appWidgetId: Int) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        val grid = WidgetData.loadGrid(context, appWidgetId)
        mgr.updateAppWidget(appWidgetId, WidgetRenderer.renderSchedule4x4Grid(context, grid, appWidgetId))
    }
}
