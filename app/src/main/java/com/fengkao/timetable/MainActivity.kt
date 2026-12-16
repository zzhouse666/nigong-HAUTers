package com.fengkao.timetable

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fengkao.timetable.ui.MainScaffold
import com.fengkao.timetable.ui.MainViewModel
import com.fengkao.timetable.ui.login.FetchProgressScreen
import com.fengkao.timetable.ui.login.LoginScreen
import com.fengkao.timetable.ui.theme.SageBg
import com.fengkao.timetable.ui.theme.TimetableTheme
import com.fengkao.timetable.ui.welcome.WelcomeScreen
import com.fengkao.timetable.widget.WidgetClicks
import com.fengkao.timetable.widget.WidgetUpdater

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        // 锁定字体缩放为 1.0，防止系统「大字体」模式撑爆课表格子与空教室卡片
        val config = Configuration(newBase.resources.configuration).apply {
            fontScale = 1f
        }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleWidgetIntent(intent)
        setContent {
            TimetableTheme {
                AppRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 打开 App 即回写桌面 Widget（数据可能因同步/设置变化而过期）
        WidgetUpdater.requestUpdateAll(this)
        // 切回前台时若开启了校园网自动认证，轻量检测当前 Wi-Fi 连通性
        (application as? TimetableApp)?.container?.campusNet?.onAppForeground()
        // 切回前台时轻量触发顺丰会话保活（10 分钟节流，不阻塞主线程）
        SfKeepAliveScheduler.touchIfNeeded(this)
    }

    /** 桌面 Widget / 学习通通知深链 */
    private fun handleWidgetIntent(intent: Intent?) {
        when (intent?.action) {
            WidgetClicks.ACTION_OPEN_COURSE -> {
                val key = intent.getStringExtra(WidgetClicks.EXTRA_COURSE_KEY)
                if (!key.isNullOrBlank()) viewModel.openCourseFromWidget(key)
            }
            WidgetClicks.ACTION_OPEN_ACADEMIC ->
                intent.getStringExtra(WidgetClicks.EXTRA_ACADEMIC)?.takeIf { it.isNotBlank() }
                    ?.let { viewModel.openAcademic(it) }
            WidgetClicks.ACTION_OPEN_LIFE ->
                intent.getStringExtra(WidgetClicks.EXTRA_LIFE_PAGE)?.takeIf { it.isNotBlank() }
                    ?.let { viewModel.openLifePage(it) }
            WidgetClicks.ACTION_OPEN_TAB ->
                viewModel.setTab(intent.getIntExtra(WidgetClicks.EXTRA_TAB, 0))
            WidgetClicks.ACTION_OPEN_CAMPUS ->
                viewModel.openCampusSegment(intent.getIntExtra(WidgetClicks.EXTRA_CAMPUS_SEGMENT, 0))
            com.fengkao.timetable.data.xuexitong.XuexitongNotifier.ACTION_OPEN_NOTICES ->
                viewModel.requestOpenNotices()
            com.fengkao.timetable.notify.NoteReminders.ACTION_OPEN_NOTES ->
                intent.getStringExtra(com.fengkao.timetable.notify.NoteReminders.EXTRA_COURSE)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { viewModel.openNotesForCourse(it) }
        }
    }
}

@Composable
private fun AppRoot(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    when {
        !state.bootstrapped -> Box(
            Modifier.fillMaxSize().background(SageBg),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(color = com.fengkao.timetable.ui.theme.BrandGreen) }

        !state.legalAccepted && state.legalBundle != null -> com.fengkao.timetable.ui.welcome.AgreementScreen(
            bundle = state.legalBundle!!,
            saving = state.legalSaving,
            onAgree = viewModel::acceptLegal,
            onDisagree = {
                (context as? ComponentActivity)?.finishAffinity()
                android.os.Process.killProcess(android.os.Process.myPid())
            },
        )

        !state.settings.welcomeCompleted -> WelcomeScreen(viewModel)

        !state.loggedIn -> LoginScreen(viewModel)

        // 登录后的首次课表获取：进度页（含日志），获取完成才进入主界面
        state.firstFetchActive || state.firstFetchFailed -> FetchProgressScreen(
            logs = state.fetchLogs,
            failed = state.firstFetchFailed,
            onRetry = viewModel::retryFirstFetch,
            onSkip = viewModel::skipFirstFetch,
            onCancel = viewModel::cancelFirstFetch,
        )

        else -> MainScaffold(viewModel)
    }
}
