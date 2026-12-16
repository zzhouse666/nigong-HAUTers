package com.fengkao.timetable.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.fengkao.timetable.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget 真机预览（QA 用）：复用桌面实际 RemoteViews 渲染管线展示全部 5 款液态玻璃小部件。
 */
class WidgetPreviewActivity : ComponentActivity() {

    private lateinit var column: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val root = ScrollView(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@WidgetPreviewActivity, R.color.window_background))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        root.addView(column)
        setContentView(root)

        renderAll()
    }

    private fun renderAll() {
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            val loaded = WidgetData.load(app)
            val snap = if (loaded.board.mode == WidgetBoardMode.NO_DATA) WidgetData.demoSnapshot() else loaded
            val loadedGrid = WidgetData.loadGrid(app, 0)
            val grid = if (loadedGrid.weekLabel == "课程表") WidgetData.demoWeekGrid() else loadedGrid

            val v2x2 = WidgetRenderer.renderSchedule2x2(this@WidgetPreviewActivity, snap)
            val vActions = WidgetRenderer.renderCommonActions(this@WidgetPreviewActivity, snap)
            val v4x2 = WidgetRenderer.renderSchedule4x2(this@WidgetPreviewActivity, snap)
            val v4x4List = WidgetRenderer.renderSchedule4x4List(this@WidgetPreviewActivity, snap)
            val v4x4Grid = WidgetRenderer.renderSchedule4x4Grid(this@WidgetPreviewActivity, grid, 0)

            runOnUiThread {
                column.removeAllViews()
                addSection("课表 2×2", WidgetSchedule2x2Provider::class.java, v2x2, dp(180), dp(180))
                addSection("常用功能 4×2", WidgetCommonActionsProvider::class.java, vActions, LinearLayout.LayoutParams.MATCH_PARENT, dp(180))
                addSection("课表 4×2", WidgetSchedule4x2Provider::class.java, v4x2, LinearLayout.LayoutParams.MATCH_PARENT, dp(180))
                addSection("课表 4×4（1）今日纵览", WidgetSchedule4x4ListProvider::class.java, v4x4List, LinearLayout.LayoutParams.MATCH_PARENT, dp(330))
                addSection("课表 4×4（2）周览网格", WidgetSchedule4x4GridProvider::class.java, v4x4Grid, LinearLayout.LayoutParams.MATCH_PARENT, dp(330))
            }
        }
    }

    private fun addSection(
        title: String,
        cls: Class<*>,
        rv: android.widget.RemoteViews,
        widthPx: Int,
        heightPx: Int,
    ) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(16), 0, dp(8))
        }
        header.addView(TextView(this).apply {
            text = title
            textSize = 14f
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(Button(this).apply {
            text = "添加到桌面"
            setOnClickListener {
                getSystemService(AppWidgetManager::class.java)
                    ?.requestPinAppWidget(ComponentName(this@WidgetPreviewActivity, cls), null, null)
            }
        })
        column.addView(header)
        val slot = LinearLayout(this).apply { id = View.generateViewId() }
        column.addView(slot, LinearLayout.LayoutParams(widthPx, heightPx))
        slot.addView(rv.apply(this, slot))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
