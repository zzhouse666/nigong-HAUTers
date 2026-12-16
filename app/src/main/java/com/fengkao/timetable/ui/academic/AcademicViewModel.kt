package com.fengkao.timetable.ui.academic

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fengkao.timetable.TimetableApp
import com.fengkao.timetable.data.AcademicRepository
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.TermSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.fengkao.timetable.data.life.CountdownState

/** 单类数据的加载状态。Done 带时间戳，用于判断缓存是否仍然新鲜。 */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Done<T>(val data: T, val at: Long) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class AcademicState(
    /** 缓存归属的账号；切换账号后清空全部缓存 */
    val account: String = "",
    val profile: Load<EduProfile> = Load.Idle,
    /** key = "xnm-term" */
    val scores: Map<String, Load<ScoreReport>> = emptyMap(),
    val exams: Map<String, Load<ExamReport>> = emptyMap(),
    val messages: Load<List<MessageItem>> = Load.Idle,
    /** key = EmptyRoomQuery.cacheKey */
    val emptyRooms: Map<String, Load<EmptyRoomReport>> = emptyMap(),
)

class AcademicViewModel(app: Application) : AndroidViewModel(app) {
    private val container get() = (getApplication() as TimetableApp).container
    private val repo by lazy { AcademicRepository(getApplication(), container.settings) }

    private val _state = MutableStateFlow(AcademicState())
    val state: StateFlow<AcademicState> = _state.asStateFlow()

    /** 按日历推断的当前学期：成绩/考试页的默认选中项 */
    val currentTerm: TermSpec = TermCalculator.autoTerm()

    private fun key(xnm: Int, term: Int) = "$xnm-$term"

    private fun fresh(load: Load<*>) = load is Load.Done<*> && System.currentTimeMillis() - load.at < CACHE_MS

    /**
     * 通用加载流程：置 Loading → 后台执行 → 写回结果。
     * [slot] 从当前状态里取该条目的旧值（判断是否新鲜 / 是否正在加载），[put] 把新状态写回对应条目。
     */
    private fun <T> load(
        slot: (AcademicState) -> Load<T>?,
        put: (AcademicState, Load<T>) -> AcademicState,
        force: Boolean,
        block: suspend () -> T,
    ) {
        val st = _state.value
        if (!force) slot(st)?.let { if (fresh(it) || it is Load.Loading) return }
        _state.update { put(it, Load.Loading) }
        viewModelScope.launch {
            val result: Load<T> = try {
                Load.Done(block(), System.currentTimeMillis())
            } catch (e: Exception) {
                Load.Failed(e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请稍后重试")
            }
            _state.update { put(it, result) }
        }
    }

    /** 确保缓存属于当前账号；切换账号后清空 */
    private suspend fun bindAccount() {
        val account = container.settings.flow.first().account
        if (_state.value.account != account) _state.value = AcademicState(account = account)
        if (account.isBlank()) throw AcademicRepository.NotReady("尚未绑定教务账号，请先登录")
    }

    fun loadProfile(force: Boolean = false) = load({ it.profile }, { s, v -> s.copy(profile = v) }, force) {
        bindAccount(); EduProfile.fromJson(repo.profile())
    }

    fun loadScores(term: TermSpec, force: Boolean = false) {
        val k = key(term.xnm, term.term)
        load({ it.scores[k] }, { s, v -> s.copy(scores = s.scores + (k to v)) }, force) {
            bindAccount(); ScoreReport.fromJson(repo.scores(term.xnm, term.term))
        }
    }

    fun loadExams(term: TermSpec, force: Boolean = false) {
        val k = key(term.xnm, term.term)
        load({ it.exams[k] }, { s, v -> s.copy(exams = s.exams + (k to v)) }, force) {
            bindAccount(); ExamReport.fromJson(repo.exams(term.xnm, term.term))
        }
    }

    fun loadMessages(force: Boolean = false) = load({ it.messages }, { s, v -> s.copy(messages = v) }, force) {
        bindAccount(); MessageItem.list(repo.messages())
    }

    fun loadEmptyRooms(query: EmptyRoomQuery, force: Boolean = false) {
        val k = query.cacheKey
        load({ it.emptyRooms[k] }, { s, v -> s.copy(emptyRooms = s.emptyRooms + (k to v)) }, force) {
            bindAccount()
            EmptyRoomReport.fromJson(
                repo.emptyRooms(
                    xnm = query.xnm,
                    term = query.term,
                    campusId = query.campusId,
                    week = query.week,
                    weekday = query.weekday,
                    sectionsMask = query.sectionsMask,
                ),
            )
        }
    }

    /** 手动新增考试列表（本地持久化） */
    val manualExams: StateFlow<List<ExamItem>> get() = container.manualExams.flow

    /** 倒数日状态，用于判断某场考试是否已一键加入倒数日 */
    val countdowns: StateFlow<CountdownState> get() = container.countdowns.state

    fun saveManualExam(item: ExamItem) = container.manualExams.upsert(item)

    fun deleteManualExam(id: String) = container.manualExams.delete(id)

    fun addExamToCountdown(item: ExamItem): Boolean = container.countdowns.upsertFromExam(item)

    fun saveLastRoomCampus(campusId: String) {
        viewModelScope.launch {
            container.settings.setLastRoomCampus(campusId)
        }
    }

    companion object {
        /** 内存缓存有效期：教务数据变化不快，10 分钟内不重复请求，避免高频访问触发风控 */
        const val CACHE_MS = 10 * 60 * 1000L
    }
}
