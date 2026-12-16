package com.fengkao.timetable.data.local

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/** 启动计数快照（冷启动或从桌面/后台切回前台时实时更新） */
data class LaunchSnapshot(
    val count: Int = 0,
    val milestoneToShow: Int? = null,
)

/**
 * 启动次数与每百次赞助提醒追踪器：
 * - 监听应用级前后台切换（冷启动 & 从桌面/其他应用切回前台各计 +1）；
 * - 自动排除旋转屏幕、深浅模式配置变更与 App 内二级 Activity 跳转，防止误计数；
 * - 满 100、200、300… 次且尚未弹出过该里程碑时发出提醒信号。
 */
object LaunchSponsorTracker {
    private const val PREFS_NAME = "launch_sponsor_v1"
    private const val KEY_LAUNCH_COUNT = "launch_count"
    private const val KEY_LAST_MILESTONE_SHOWN = "last_milestone_shown"

    private val installed = AtomicBoolean(false)
    private val _snapshotFlow = MutableStateFlow(LaunchSnapshot())
    val snapshotFlow: StateFlow<LaunchSnapshot> = _snapshotFlow.asStateFlow()

    private var startedActivities = 0
    private var isChangingConfig = false

    /** 纯计算：判断是否命中未展示过的百次启动里程碑 */
    internal fun checkMilestone(launchCount: Int, lastShownMilestone: Int): Int? =
        if (launchCount >= 100 && launchCount % 100 == 0 && launchCount > lastShownMilestone) {
            launchCount
        } else {
            null
        }

    /** 在 Application.onCreate 注册一次前后台生命周期计数 */
    fun install(application: Application) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = application.applicationContext
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val initialCount = prefs.getInt(KEY_LAUNCH_COUNT, 0)
        val initialShown = prefs.getInt(KEY_LAST_MILESTONE_SHOWN, 0)
        _snapshotFlow.value = LaunchSnapshot(
            count = initialCount,
            milestoneToShow = checkMilestone(initialCount, initialShown),
        )

        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

                override fun onActivityStarted(activity: Activity) {
                    if (startedActivities == 0 && !isChangingConfig) {
                        recordForegroundEntry(appCtx)
                    }
                    isChangingConfig = false
                    startedActivities++
                }

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) {
                    isChangingConfig = activity.isChangingConfigurations
                    startedActivities = (startedActivities - 1).coerceAtLeast(0)
                }

                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    private fun recordForegroundEntry(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nextCount = prefs.getInt(KEY_LAUNCH_COUNT, 0) + 1
        val lastShown = prefs.getInt(KEY_LAST_MILESTONE_SHOWN, 0)
        prefs.edit().putInt(KEY_LAUNCH_COUNT, nextCount).apply()
        _snapshotFlow.value = LaunchSnapshot(
            count = nextCount,
            milestoneToShow = checkMilestone(nextCount, lastShown),
        )
    }

    /** 若用户先经历了隐私同意弹窗再进主页，补充检查当前启动是否命中待展示里程碑 */
    fun peekPendingMilestone(context: Context): Int? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val count = prefs.getInt(KEY_LAUNCH_COUNT, 0)
        val lastShown = prefs.getInt(KEY_LAST_MILESTONE_SHOWN, 0)
        return checkMilestone(count, lastShown)
    }

    /** 标记某百次里程碑已展示，避免重复打扰 */
    fun markMilestoneShown(context: Context, milestone: Int) {
        if (milestone <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prev = prefs.getInt(KEY_LAST_MILESTONE_SHOWN, 0)
        if (milestone > prev) {
            prefs.edit().putInt(KEY_LAST_MILESTONE_SHOWN, milestone).apply()
        }
        val cur = _snapshotFlow.value
        if (cur.milestoneToShow == milestone) {
            _snapshotFlow.value = cur.copy(milestoneToShow = null)
        }
    }
}
