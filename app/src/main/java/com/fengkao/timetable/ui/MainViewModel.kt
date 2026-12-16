package com.fengkao.timetable.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.fengkao.timetable.SyncScheduler
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.local.AppSettings
import com.fengkao.timetable.data.local.LaunchSponsorTracker
import com.fengkao.timetable.data.model.CachedSchedule
import com.fengkao.timetable.data.model.CourseMeta
import com.fengkao.timetable.data.model.CourseNote
import com.fengkao.timetable.data.model.CustomCourse
import com.fengkao.timetable.data.model.PeriodTime
import com.fengkao.timetable.data.remote.DailyStatsReporter
import com.fengkao.timetable.data.remote.LegalBundle
import com.fengkao.timetable.data.remote.LegalDocumentRepository
import com.fengkao.timetable.data.remote.RemoteNotice
import com.fengkao.timetable.data.update.UpdateCoordinator
import com.fengkao.timetable.data.update.UpdateInfo
import com.fengkao.timetable.data.xuexitong.ScheduleChange
import com.fengkao.timetable.ui.schedule.CourseNotesCoordinator
import com.fengkao.timetable.ui.theme.ThemeMode
import com.fengkao.timetable.ui.theme.ThemePreference
import com.fengkao.timetable.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class MainUiState(
    val bootstrapped: Boolean = false,
    val loggedIn: Boolean = false,
    val selectedTab: Int = 0,
    /** 切到「日程」页后要直接打开的页面（ProfilePage 之外的字符串键，由日程页消费） */
    val academicTarget: String? = null,
    /** 切到「生活」Tab 后直接定位的子页面键（LifePage.name） */
    val lifeTarget: String? = null,
    /** 切到「快递」Tab 后直接定位到分段（0 快递 / 1 身份码） */
    val campusSegmentTarget: Int? = null,
    val settings: AppSettings = AppSettings(),
    /** 当前展示的学期 */
    val term: TermSpec? = null,
    /** 当前展示的周次 */
    val week: Int = 1,
    /** 当前学期的课表缓存 */
    val schedule: CachedSchedule? = null,
    val syncing: Boolean = false,
    val backgroundSyncing: Boolean = false,
    val backgroundSyncError: String? = null,
    /** 课程笔记（作业 / 笔记 / 考点），全量常驻：一门课几十条，没必要按需查盘 */
    val courseNotes: List<CourseNote> = emptyList(),
    val courseNotesLoaded: Boolean = false,
    val syncMessage: String? = null,
    val loginBusy: Boolean = false,
    val loginError: String? = null,
    /** 登录后的首次课表获取：进行中（获取完才进入主界面） */
    val firstFetchActive: Boolean = false,
    /** 首次获取失败（停留进度页，可重试/跳过） */
    val firstFetchFailed: Boolean = false,
    /** 获取过程日志（进度页展示） */
    val fetchLogs: List<String> = emptyList(),
    /** 来自桌面 Widget 深链的课程 stableKey，打开详情后即消费置空 */
    val widgetCourseKey: String? = null,
    /** 学习通里点「应用调课」后要带进排课表单的异动，课程页消费后置空 */
    val pendingScheduleChange: ScheduleChange? = null,
    /** 点击学习通通知 → 首页自动打开通知中心抽屉 */
    val openNoticesRequested: Boolean = false,
    /** 点击笔记提醒 → 打开对应课程详情（值为课程名） */
    val noteCourseRequested: String? = null,
    val welcomeSaving: Boolean = false,
    val welcomeError: String? = null,
    /** 正在检查更新 */
    val updateChecking: Boolean = false,
    /** 查到新版本且用户没选「不再提示」时才非空：驱动首页弹窗 */
    val updateAvailable: UpdateInfo? = null,
    /** 手动检查更新的一次性提示（已是最新 / 检查失败），显示在关于页 */
    val updateHint: String? = null,
    /** 一次性提示是否为错误色 */
    val updateHintError: Boolean = false,
    /** 远端公告（坚果云 notice.txt），非空时弹窗 */
    val announcement: RemoteNotice? = null,
    /** 隐私说明与免责声明组合 */
    val legalBundle: LegalBundle? = null,
    /** 正在保存同意书状态 */
    val legalSaving: Boolean = false,
    /** 已复制更新链接：显示「若没有自动打开浏览器…」的二次提示 */
    val updateManualHint: Boolean = false,
    /** 正在下载更新包 */
    val updateDownloading: Boolean = false,
    /** 下载进度 0-100 */
    val updateProgress: Int = 0,
    /** 下载实时状态文案（测速、速度、切线提示等） */
    val updateStatusText: String? = null,
    /** 下载失败原因（为空表示没有错误） */
    val updateDownloadError: String? = null,
    /** 累计前后台进入启动次数 */
    val launchCount: Int = 0,
    /** 统一赞助引导弹窗是否可见 */
    val sponsorDialogVisible: Boolean = false,
    /** 若非空，表示由第 N*100 次启动里程碑自动弹出 */
    val sponsorMilestoneCount: Int? = null,
) {
    /** 仅当已同意哈希非空且与当前文本哈希完全一致时放行 */
    val legalAccepted: Boolean
        get() = legalBundle != null &&
            settings.acceptedLegalHash.isNotBlank() &&
            settings.acceptedLegalHash == legalBundle.versionHash
}

/**
 * 主界面状态中枢（门面层）：
 * 具体职责拆交给 [AuthSyncCoordinator]、[MainSettingsCoordinator]、[CourseNotesCoordinator]
 * 和 [UpdateCoordinator]，本类仅负责启动引导、跨 Tab 导航状态与对外协调。
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val container get() = (getApplication() as TimetableApp).container

    private val _state = MutableStateFlow(MainUiState())
    val state: StateFlow<MainUiState> = _state.asStateFlow()

    private val today: LocalDate = TermCalculator.today()
    /** 用户主动翻过周次后置 true，避免启动/后台刷新完成时把用户强行拉回本周 */
    private var userNavigatedWeek: Boolean = false

    private val notesCoordinator by lazy {
        CourseNotesCoordinator(getApplication(), container.notes, viewModelScope, _state)
    }

    private val settingsCoordinator by lazy {
        MainSettingsCoordinator(
            settings = container.settings,
            scope = viewModelScope,
            state = _state,
            onReloadSettings = ::reloadSettings,
            onJumpToday = ::jumpToday,
        )
    }

    private val authSyncCoordinator by lazy {
        AuthSyncCoordinator(
            app = getApplication(),
            container = container,
            scope = viewModelScope,
            state = _state,
            today = today,
            termStartOf = ::termStartOf,
            onReloadSettings = ::reloadSettings,
            onJumpToday = ::jumpToday,
            onRefreshWidgets = ::refreshWidgets,
            hasUserNavigatedWeek = { userNavigatedWeek },
        )
    }

    private val updateCoordinator by lazy {
        UpdateCoordinator(
            app = getApplication(),
            settings = container.settings,
            scope = viewModelScope,
            state = _state,
            onTermApplied = {
                val s = container.settings.first()
                val official = s.currentTerm(today)
                if (!authSyncCoordinator.manualTermSelection && _state.value.term != official) {
                    val officialCache = withContext(Dispatchers.IO) {
                        container.cache.load(official)?.takeIf { it.courses.isNotEmpty() }
                    }
                    _state.update {
                        it.copy(
                            settings = s,
                            term = official,
                            week = TermCalculator.weekOf(termStartOf(s, official), today).coerceIn(1, s.termWeeks),
                            schedule = officialCache,
                            syncMessage = null,
                        )
                    }
                    refreshWidgets()
                    if (officialCache == null && s.account.isNotBlank()) {
                        sync(official)
                    }
                } else {
                    reloadSettings()
                    if (!userNavigatedWeek) jumpToday()
                }
            },
        )
    }

    init {
        bootstrap()
        observeStoredSettings()
        observeLaunchMilestones()
        viewModelScope.launch {
            container.backgroundSyncError.collect { error ->
                _state.update { it.copy(backgroundSyncError = error) }
            }
        }
        viewModelScope.launch {
            WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(SyncScheduler.WORK_NAME).collect { work ->
                _state.update {
                    it.copy(
                        backgroundSyncing = work.any { item -> item.state == WorkInfo.State.RUNNING } &&
                            it.settings.autoSync && it.loggedIn,
                    )
                }
            }
        }
    }

    private fun observeLaunchMilestones() = viewModelScope.launch {
        state.filter { it.bootstrapped }.first()
        LaunchSponsorTracker.snapshotFlow.collect { snap ->
            _state.update { it.copy(launchCount = snap.count) }
            val milestone = snap.milestoneToShow
            if (milestone != null && _state.value.legalAccepted) {
                LaunchSponsorTracker.markMilestoneShown(getApplication(), milestone)
                _state.update {
                    it.copy(
                        sponsorDialogVisible = true,
                        sponsorMilestoneCount = milestone,
                    )
                }
            }
        }
    }

    fun openSponsorDialog() {
        _state.update {
            it.copy(
                sponsorDialogVisible = true,
                sponsorMilestoneCount = null,
            )
        }
    }

    fun dismissSponsorDialog() {
        _state.update {
            it.copy(
                sponsorDialogVisible = false,
                sponsorMilestoneCount = null,
            )
        }
    }

    private fun observeStoredSettings() = viewModelScope.launch {
        state.filter { it.bootstrapped }.first()
        container.settings.flow.collect { settings ->
            ThemePreference.mode = ThemeMode.of(settings.themeMode)
            val previous = _state.value.settings
            val targetTerm = settings.currentTerm(today)
            val fresh = if (settings.lastSyncAt > 0 && settings.lastSyncAt != previous.lastSyncAt && settings.account == previous.account) {
                withContext(Dispatchers.IO) { container.cache.load(targetTerm) }
            } else null
            _state.update {
                val selectedTerm = it.term
                val freshTerm = fresh?.let { schedule -> TermSpec(schedule.xnm, schedule.term) }
                val adopt = freshTerm != null && (selectedTerm == freshTerm ||
                    (!authSyncCoordinator.manualTermSelection && freshTerm == targetTerm))
                val shownTerm = if (adopt) freshTerm else selectedTerm
                val keepSwipedWeek = adopt && selectedTerm == freshTerm && userNavigatedWeek
                it.copy(
                    settings = settings,
                    term = shownTerm,
                    week = freshTerm?.takeIf { adopt && !keepSwipedWeek }?.let { term ->
                        TermCalculator.weekOf(termStartOf(settings, term), today).coerceIn(1, settings.termWeeks)
                    } ?: it.week.coerceIn(1, settings.termWeeks),
                    schedule = if (adopt) fresh else it.schedule,
                    syncMessage = if (adopt) null else it.syncMessage,
                )
            }
        }
    }

    private fun bootstrap() = viewModelScope.launch {
        var s = container.settings.first()
        ThemePreference.mode = ThemeMode.of(s.themeMode)
        val cached = withContext(Dispatchers.IO) { container.cache.load() }
        if (!s.welcomeInitialized) {
            container.settings.initializeWelcome(s.account.isNotBlank() || cached != null)
            s = container.settings.first()
        }
        // 启动始终锁定「本学期」（优先 term.txt，否则按今日日历推断），不被翻看过的未来学期缓存劫持
        val currentTerm = s.currentTerm(today)
        val currentCache = withContext(Dispatchers.IO) {
            container.cache.load(currentTerm)?.takeIf { it.courses.isNotEmpty() }
        }
        val legal = withContext(Dispatchers.IO) { LegalDocumentRepository.loadCachedOrBundled(getApplication()) }
        val legalAccepted = s.acceptedLegalHash.isNotBlank() && s.acceptedLegalHash == legal.versionHash
        _state.update {
            it.copy(
                bootstrapped = true,
                loggedIn = s.account.isNotBlank(),
                settings = s,
                term = currentTerm,
                week = TermCalculator.weekOf(termStartOf(s, currentTerm), today).coerceIn(1, s.termWeeks),
                schedule = currentCache,
                legalBundle = legal,
            )
        }
        // 仅在已同意当前版本隐私与免责说明后才自动后台同步，避免未授权前发起教务请求
        if (legalAccepted) {
            reportDailyActive(s.account)
            if (s.account.isNotBlank()) {
                SyncScheduler.ensure(getApplication())
                if (s.autoSync || currentCache == null) sync(currentTerm)
            }
        }
        refreshWidgets()
        refreshLegalDocuments()
    }

    private fun reportDailyActive(account: String) {
        viewModelScope.launch {
            DailyStatsReporter.reportIfNeeded(getApplication(), account)
        }
    }

    private fun refreshLegalDocuments() = viewModelScope.launch {
        runCatching { LegalDocumentRepository.refresh(getApplication()) }.getOrNull()?.let { fresh ->
            _state.update { it.copy(legalBundle = fresh) }
        }
    }

    fun acceptLegal() {
        val hash = _state.value.legalBundle?.versionHash ?: return
        if (_state.value.legalSaving) return
        _state.update { it.copy(legalSaving = true) }
        viewModelScope.launch {
            try {
                container.settings.setAcceptedLegalHash(hash)
                val settings = container.settings.first()
                _state.update { it.copy(settings = settings, legalSaving = false) }
                reportDailyActive(settings.account)
                LaunchSponsorTracker.peekPendingMilestone(getApplication())?.let { milestone ->
                    LaunchSponsorTracker.markMilestoneShown(getApplication(), milestone)
                    _state.update {
                        it.copy(
                            sponsorDialogVisible = true,
                            sponsorMilestoneCount = milestone,
                        )
                    }
                }
                if (settings.account.isNotBlank()) {
                    SyncScheduler.ensure(getApplication())
                    if (settings.autoSync) sync()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(legalSaving = false) }
            }
        }
    }

    private fun refreshWidgets() = WidgetUpdater.requestUpdateAll(getApplication())

    private suspend fun reloadSettings() {
        val s = container.settings.first()
        _state.update { it.copy(settings = s) }
        refreshWidgets()
    }

    fun termStartOf(s: AppSettings, term: TermSpec): LocalDate = s.termStartFor(term)

    // ------------------------------------------------------------ 引导流程

    fun setWelcomeStep(step: Int) = viewModelScope.launch {
        try {
            container.settings.setWelcomeStep(step)
            _state.update { it.copy(welcomeError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update { it.copy(welcomeError = "引导进度保存失败，请重试") }
        }
    }

    fun finishWelcome() {
        if (_state.value.welcomeSaving) return
        _state.update { it.copy(welcomeSaving = true, welcomeError = null) }
        viewModelScope.launch {
            try {
                container.settings.completeWelcome()
                container.settings.setWidgetGuideVersion(com.fengkao.timetable.ui.widget.CURRENT_WIDGET_GUIDE_VERSION)
                container.settings.setWhatsNewGuideVersion(com.fengkao.timetable.ui.welcome.CURRENT_WHATS_NEW_VERSION)
                val settings = container.settings.first()
                _state.update { it.copy(settings = settings, selectedTab = 0) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { it.copy(welcomeError = "设置完成状态保存失败，请重试") }
            } finally {
                _state.update { it.copy(welcomeSaving = false) }
            }
        }
    }

    fun reopenWelcome() = viewModelScope.launch {
        container.settings.restartWelcome()
        val settings = container.settings.first()
        _state.update { it.copy(settings = settings, welcomeError = null) }
    }

    /** 记录已完成主页两步聚光灯引导（先乐观更新内存态消除闪烁，再落盘） */
    fun completeMainGuide() {
        val targetVersion = com.fengkao.timetable.ui.welcome.CURRENT_MAIN_GUIDE_VERSION
        _state.update { it.copy(settings = it.settings.copy(mainGuideVersion = targetVersion)) }
        viewModelScope.launch {
            runCatching {
                container.settings.setMainGuideVersion(targetVersion)
                container.settings.first()
            }.getOrNull()?.let { latest ->
                _state.update { it.copy(settings = latest) }
            }
        }
    }

    /** 记录已完成小部件更新引导（先乐观更新内存态消除闪烁，再落盘） */
    fun completeWidgetGuide() {
        val targetVersion = com.fengkao.timetable.ui.widget.CURRENT_WIDGET_GUIDE_VERSION
        _state.update { it.copy(settings = it.settings.copy(widgetGuideVersion = targetVersion)) }
        viewModelScope.launch {
            runCatching {
                container.settings.setWidgetGuideVersion(targetVersion)
                container.settings.first()
            }.getOrNull()?.let { latest ->
                _state.update { it.copy(settings = latest) }
            }
        }
    }

    /** 记录已完成新功能速览引导（先乐观更新内存态消除闪烁，再落盘） */
    fun completeWhatsNewGuide() {
        val targetVersion = com.fengkao.timetable.ui.welcome.CURRENT_WHATS_NEW_VERSION
        _state.update { it.copy(settings = it.settings.copy(whatsNewGuideVersion = targetVersion)) }
        viewModelScope.launch {
            runCatching {
                container.settings.setWhatsNewGuideVersion(targetVersion)
                container.settings.first()
            }.getOrNull()?.let { latest ->
                _state.update { it.copy(settings = latest) }
            }
        }
    }

    // ------------------------------------------------------------ 课程笔记（委托）

    fun loadCourseNotes() = notesCoordinator.load()
    fun saveCourseNote(note: CourseNote) = notesCoordinator.save(note)
    fun deleteCourseNote(id: String) = notesCoordinator.delete(id)
    fun setCourseNoteDone(id: String, done: Boolean) = notesCoordinator.setDone(id, done)
    suspend fun importNoteImage(bytes: ByteArray): String? = notesCoordinator.importImage(bytes)

    // ------------------------------------------------------------ 登录 / 同步（委托）

    fun login(account: String, password: String, baseUrl: String, remember: Boolean) =
        authSyncCoordinator.login(account, password, baseUrl, remember)
    fun retryFirstFetch() = authSyncCoordinator.retryFirstFetch()
    fun cancelFirstFetch() = authSyncCoordinator.cancelFirstFetch()
    fun skipFirstFetch() = authSyncCoordinator.skipFirstFetch()
    fun logout() = authSyncCoordinator.logout()
    fun refresh() = authSyncCoordinator.refresh()
    fun selectTerm(term: TermSpec) {
        userNavigatedWeek = false
        authSyncCoordinator.selectTerm(term)
    }
    fun sync(term: TermSpec? = null) = authSyncCoordinator.sync(term)

    // ------------------------------------------------------------ UI 导航与周次状态

    fun setTab(index: Int) = _state.update { it.copy(selectedTab = index.coerceIn(0, 4)) }

    fun openAcademic(target: String) = _state.update { it.copy(selectedTab = 1, academicTarget = target) }
    fun consumeAcademicTarget() = _state.update { it.copy(academicTarget = null) }

    fun openLifePage(page: String) = _state.update { it.copy(selectedTab = 2, lifeTarget = page) }
    fun consumeLifeTarget() = _state.update { it.copy(lifeTarget = null) }

    fun openCampusSegment(segment: Int) = _state.update {
        it.copy(selectedTab = 3, campusSegmentTarget = segment.coerceIn(0, 1))
    }
    fun consumeCampusSegmentTarget() = _state.update { it.copy(campusSegmentTarget = null) }

    fun applyScheduleChange(change: ScheduleChange) =
        _state.update { it.copy(selectedTab = 0, pendingScheduleChange = change) }
    fun consumePendingScheduleChange() = _state.update { it.copy(pendingScheduleChange = null) }

    fun openCourseFromWidget(key: String) = _state.update { it.copy(selectedTab = 0, widgetCourseKey = key) }
    fun consumeWidgetCourseKey() = _state.update { it.copy(widgetCourseKey = null) }

    fun requestOpenNotices() = _state.update { it.copy(selectedTab = 1, openNoticesRequested = true) }
    fun consumeOpenNotices() = _state.update { it.copy(openNoticesRequested = false) }

    fun openNotesForCourse(course: String) = _state.update { it.copy(selectedTab = 0, noteCourseRequested = course) }
    fun consumeNoteCourseRequest() = _state.update { it.copy(noteCourseRequested = null) }

    fun selectWeek(week: Int) {
        userNavigatedWeek = true
        _state.update { it.copy(week = week.coerceIn(1, it.settings.termWeeks), syncMessage = null) }
    }

    fun changeWeek(delta: Int) = selectWeek(_state.value.week + delta)

    fun jumpToday() {
        userNavigatedWeek = false
        val s = _state.value.settings
        val term = _state.value.term ?: return
        _state.update {
            it.copy(week = TermCalculator.weekOf(termStartOf(s, term), today).coerceIn(1, s.termWeeks))
        }
    }

    /** 悬浮「本周」按钮：无论当前翻到哪周或切换了哪学期，一键回到官方当前学期的本周 */
    fun jumpToCurrentRealWeek() {
        userNavigatedWeek = false
        val s = _state.value.settings
        val official = s.currentTerm(today)
        val curTerm = _state.value.term
        if (curTerm != null && curTerm != official) {
            authSyncCoordinator.resetManualTermSelection()
            viewModelScope.launch {
                val cached = withContext(Dispatchers.IO) {
                    container.cache.load(official)?.takeIf { it.courses.isNotEmpty() }
                }
                _state.update {
                    it.copy(
                        term = official,
                        week = TermCalculator.weekOf(termStartOf(s, official), today).coerceIn(1, s.termWeeks),
                        schedule = cached ?: it.schedule,
                        syncMessage = null,
                    )
                }
                if (cached == null && s.account.isNotBlank()) sync(official)
            }
            return
        }
        val targetTerm = curTerm ?: official
        _state.update {
            it.copy(
                term = targetTerm,
                week = TermCalculator.weekOf(termStartOf(s, targetTerm), today).coerceIn(1, s.termWeeks),
            )
        }
    }

    // ------------------------------------------------------------ 设置与课表编辑（委托）

    fun setAutoSync(value: Boolean) = settingsCoordinator.setAutoSync(value)
    fun setPredictiveBack(value: Boolean) = settingsCoordinator.setPredictiveBack(value)
    fun setThemeMode(mode: ThemeMode) = settingsCoordinator.setThemeMode(mode)
    fun setBaseUrl(value: String) = settingsCoordinator.setBaseUrl(value)
    fun setTermStartEpochDay(value: Long) = settingsCoordinator.setTermStartEpochDay(value)
    fun setPeriodTimes(list: List<PeriodTime>) = settingsCoordinator.setPeriodTimes(list)
    fun setEnrollmentYear(year: Int) = settingsCoordinator.setEnrollmentYear(year)
    fun setProgramYears(years: Int) = settingsCoordinator.setProgramYears(years)
    fun setTermWeeks(weeks: Int) = settingsCoordinator.setTermWeeks(weeks)
    fun setShowWeekend(value: Boolean) = settingsCoordinator.setShowWeekend(value)
    fun setShowEvening(value: Boolean) = settingsCoordinator.setShowEvening(value)
    fun setClassRemindEnabled(value: Boolean) {
        settingsCoordinator.setClassRemindEnabled(value) {
            com.fengkao.timetable.notify.ClassReminders.reschedule(getApplication())
        }
    }
    fun setClassRemindMinutes(minutes: Int) {
        settingsCoordinator.setClassRemindMinutes(minutes) {
            com.fengkao.timetable.notify.ClassReminders.reschedule(getApplication())
        }
    }
    fun setOngoingCountdownEnabled(value: Boolean) {
        settingsCoordinator.setOngoingCountdownEnabled(value) {
            com.fengkao.timetable.notify.ClassReminders.reschedule(getApplication())
        }
    }
    fun toggleCourseRemindMuted(courseName: String) {
        settingsCoordinator.toggleCourseRemindMuted(courseName) {
            com.fengkao.timetable.notify.ClassReminders.reschedule(getApplication())
        }
    }
    fun setScheduleHeader(text: String, imagePath: String) = settingsCoordinator.setScheduleHeader(text, imagePath)
    suspend fun setScheduleHeaderSuspend(text: String, imagePath: String) = settingsCoordinator.setScheduleHeaderAndWait(text, imagePath)
    fun toggleCourseHidden(key: String) = settingsCoordinator.toggleCourseHidden(key)
    fun setCourseMeta(fullName: String, meta: CourseMeta) = settingsCoordinator.setCourseMeta(fullName, meta)
    fun setTuitionFee(fee: Int) = settingsCoordinator.setTuitionFee(fee)
    fun addCustomCourse(c: CustomCourse) = settingsCoordinator.addCustomCourse(c)
    fun removeCustomCourse(c: CustomCourse) = settingsCoordinator.removeCustomCourse(c)
    fun restoreAllCourses() = settingsCoordinator.restoreAllCourses()
    fun addBusyBlock(title: String, dayOfWeek: Int, startMin: Int, endMin: Int) =
        settingsCoordinator.addBusyBlock(title, dayOfWeek, startMin, endMin)
    fun removeBusyBlock(id: Long) = settingsCoordinator.removeBusyBlock(id)

    // ------------------------------------------------------------ 远端更新与公告（委托）

    fun checkUpdate(manual: Boolean = false) = updateCoordinator.checkUpdate(manual)
    fun autoCheckUpdate() = updateCoordinator.checkUpdate(manual = false)
    fun dismissAnnouncement() = updateCoordinator.dismissAnnouncement()
    fun installUpdate(context: Context) = updateCoordinator.installUpdate(context)
    fun copyUpdateLink(context: Context) = updateCoordinator.copyUpdateLink(context)
    fun hideUpdateHint() = updateCoordinator.hideUpdateHint()
    fun dismissUpdate() = updateCoordinator.dismissUpdate()
    fun skipUpdateVersion() = updateCoordinator.skipUpdateVersion()
}
