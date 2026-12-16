package com.fengkao.timetable.ui

import android.app.Application
import com.fengkao.timetable.AppContainer
import com.fengkao.timetable.SyncScheduler
import com.fengkao.timetable.data.PythonBridge
import com.fengkao.timetable.data.ScheduleRepository
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * 教务登录、登出与课表同步协作者：
 * 集中管理首次抓取的可取消 Job、登出时的会话与磁盘清理，以及多学期切换与静默同步。
 */
internal class AuthSyncCoordinator(
    private val app: Application,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MainUiState>,
    private val today: LocalDate,
    private val termStartOf: (AppSettings, TermSpec) -> LocalDate,
    private val onReloadSettings: suspend () -> Unit,
    private val onJumpToday: () -> Unit,
    private val onRefreshWidgets: () -> Unit,
    private val hasUserNavigatedWeek: () -> Boolean = { false },
) {

    var manualTermSelection: Boolean = false
        private set

    fun resetManualTermSelection() {
        manualTermSelection = false
    }

    private var firstFetchJob: Job? = null

    fun login(account: String, password: String, baseUrl: String, remember: Boolean) {
        if (state.value.loginBusy || state.value.firstFetchActive || state.value.syncing) return
        if (account.isBlank() || password.isBlank()) {
            state.update { it.copy(loginError = "请输入学号和密码") }
            return
        }
        state.update { it.copy(loginBusy = true, loginError = null) }
        firstFetchJob = scope.launch {
            try {
                container.settings.saveCredentials(account, password.takeIf { remember }, baseUrl, remember)
                withContext(Dispatchers.IO) { container.cache.clear() }
                val s = container.settings.first()
                val term = s.currentTerm(today)
                state.update {
                    it.copy(
                        loggedIn = true,
                        loginBusy = false,
                        settings = s,
                        term = term,
                        week = TermCalculator.weekOf(termStartOf(s, term), today).coerceIn(1, s.termWeeks),
                        firstFetchActive = true,
                        firstFetchFailed = false,
                        fetchLogs = emptyList(),
                    )
                }
                SyncScheduler.ensure(app)
                logTo("连接教务系统，登录账号…")
                val outcome = doSync(
                    term = null,
                    passwordOverride = password,
                    forceRelogin = true,
                ) { msg -> logTo(msg) }
                if (outcome is ScheduleRepository.SyncOutcome.Failure) {
                    logTo("获取失败：${outcome.message}")
                    state.update { it.copy(firstFetchActive = false, firstFetchFailed = true) }
                } else {
                    onReloadSettings()
                    onJumpToday()
                    state.update { it.copy(firstFetchActive = false, firstFetchFailed = false) }
                }
                onRefreshWidgets()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logTo("登录过程出错：${e.message ?: e.javaClass.simpleName}")
                state.update {
                    it.copy(
                        loginBusy = false,
                        firstFetchActive = false,
                        firstFetchFailed = true,
                        loginError = e.message ?: "登录失败，请重试",
                    )
                }
            } finally {
                state.update { it.copy(loginBusy = false, firstFetchActive = false) }
            }
        }
    }

    fun retryFirstFetch() {
        if (state.value.firstFetchActive) return
        scope.launch {
            state.update { it.copy(firstFetchActive = true, firstFetchFailed = false, fetchLogs = emptyList()) }
            logTo("连接教务系统，登录账号…")
            val outcome = doSync(null) { msg -> logTo(msg) }
            if (outcome is ScheduleRepository.SyncOutcome.Failure) {
                logTo("获取失败：${outcome.message}")
                state.update { it.copy(firstFetchActive = false, firstFetchFailed = true) }
            } else {
                onReloadSettings()
                onJumpToday()
                state.update { it.copy(firstFetchActive = false, firstFetchFailed = false) }
            }
            onRefreshWidgets()
        }
    }

    fun cancelFirstFetch() {
        firstFetchJob?.cancel()
        firstFetchJob = null
        state.update {
            it.copy(
                firstFetchActive = false,
                firstFetchFailed = false,
                loginBusy = false,
                syncing = false,
                fetchLogs = it.fetchLogs + "已取消获取，可稍后重新同步",
            )
        }
    }

    fun skipFirstFetch() = state.update { it.copy(firstFetchActive = false, firstFetchFailed = false) }

    fun logout() {
        scope.launch {
            container.backgroundSyncError.value = null
            val account = state.value.settings.account
            container.settings.logout()
            withContext(Dispatchers.IO) {
                container.cache.clear()
                // 教务会话存在 files/zf_session 里，退出登录必须连 Python 内存与磁盘一起清理
                runCatching {
                    val py = PythonBridge.bridge(app)
                    if (account.isNotBlank()) py.callAttr("invalidate_user", account)
                }
                runCatching { File(app.filesDir, "zf_session").deleteRecursively() }
            }
            state.update {
                MainUiState(
                    bootstrapped = true,
                    loggedIn = false,
                    settings = it.settings.copy(account = "", passwordEnc = ""),
                )
            }
            onRefreshWidgets()
        }
    }

    fun refresh() {
        sync(state.value.term)
    }

    fun selectTerm(term: TermSpec) {
        if (term == state.value.term) return
        manualTermSelection = true
        val s = state.value.settings
        scope.launch {
            val cached = withContext(Dispatchers.IO) { container.cache.load(term) }
            if (cached == null) {
                sync(term)
                return@launch
            }
            state.update {
                it.copy(
                    term = term,
                    week = TermCalculator.weekOf(termStartOf(s, term), today).coerceIn(1, s.termWeeks),
                    schedule = cached,
                    syncMessage = null,
                )
            }
            sync(term)
        }
    }

    fun sync(term: TermSpec? = null) = scope.launch { doSync(term) }

    private suspend fun doSync(
        term: TermSpec? = null,
        passwordOverride: String? = null,
        forceRelogin: Boolean = false,
        onLog: (String) -> Unit = {},
    ): ScheduleRepository.SyncOutcome {
        if (state.value.syncing) {
            return ScheduleRepository.SyncOutcome.Failure("已有同步任务在进行")
        }
        state.update { it.copy(syncing = true, syncMessage = null) }
        val outcome = try {
            container.repository.sync(
                requested = term,
                passwordOverride = passwordOverride,
                forceRelogin = forceRelogin,
                onLog = onLog,
            )
        } catch (e: CancellationException) {
            state.update { it.copy(syncing = false) }
            throw e
        } catch (e: Exception) {
            state.update { it.copy(syncing = false) }
            ScheduleRepository.SyncOutcome.Failure(e.message ?: "同步失败，请稍后重试")
        }
        when (outcome) {
            is ScheduleRepository.SyncOutcome.Success -> {
                container.backgroundSyncError.value = null
                val s = container.settings.first()
                val fresh = outcome.schedule
                state.update {
                    val freshTerm = TermSpec(fresh.xnm, fresh.term)
                    val adopt = term != null || !manualTermSelection
                    val show = if (adopt) fresh else it.schedule
                    val shownTerm = if (adopt) freshTerm else it.term
                    val keepSwipedWeek = adopt && shownTerm == it.term && hasUserNavigatedWeek()
                    it.copy(
                        syncing = false,
                        settings = s,
                        term = shownTerm,
                        week = when {
                            keepSwipedWeek -> it.week.coerceIn(1, s.termWeeks)
                            adopt -> TermCalculator.weekOf(termStartOf(s, freshTerm), today).coerceIn(1, s.termWeeks)
                            else -> it.week
                        },
                        schedule = show,
                        syncMessage = null,
                    )
                }
                onRefreshWidgets()
            }
            is ScheduleRepository.SyncOutcome.Failure ->
                state.update { it.copy(syncing = false, syncMessage = outcome.message) }
        }
        return outcome
    }

    private fun logTo(msg: String) =
        state.update { s -> s.copy(fetchLogs = (s.fetchLogs + msg).takeLast(10)) }
}
