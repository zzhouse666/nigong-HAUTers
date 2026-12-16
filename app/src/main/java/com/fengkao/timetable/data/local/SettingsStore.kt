package com.fengkao.timetable.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.fengkao.timetable.data.model.BusyBlock
import com.fengkao.timetable.data.TermSpec
import com.fengkao.timetable.data.TermCalculator
import com.fengkao.timetable.data.model.CourseMeta
import com.fengkao.timetable.data.model.PeriodTime
import com.fengkao.timetable.data.model.defaultPeriodTimes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

const val DEFAULT_BASE_URL = "https://jwglxt.haut.edu.cn"

data class AppSettings(
    val account: String = "",
    val passwordEnc: String = "",
    val baseUrl: String = DEFAULT_BASE_URL,
    val rememberPassword: Boolean = true,
    val autoSync: Boolean = true,
    val predictiveBack: Boolean = false,
    /** 外观：system / light / dark */
    val themeMode: String = "system",
    val welcomeInitialized: Boolean = false,
    val welcomeCompleted: Boolean = false,
    val welcomeStep: Int = 0,
    /** 0 表示自动推算学期起始日 */
    val termStartEpochDay: Long = 0L,
    val termStartXnm: Int = 0,
    val termStartTerm: Int = 0,
    val lastXnm: Int = 0,
    val lastTerm: Int = 0,
    val lastSyncAt: Long = 0L,
    val periodTimesJson: String = "",
    /** 学期总周数（默认 20 周；由坚果云 term.txt 覆盖） */
    val termWeeks: Int = 20,
    /** 期末周（教学周结束，之后是考试周）；0 表示未设置，视同 termWeeks */
    val finalWeek: Int = 0,
    /** 入学年级（如 2025）；0 表示还没设置，学期范围回退为当前学年前后各一年 */
    val enrollmentYear: Int = 0,
    /** 学制年数（4 = 四年制本科）；与入学年级共同决定可选学期范围 */
    val programYears: Int = 4,
    /** 课表是否显示周六周日（默认开） */
    val showWeekend: Boolean = true,
    /** 课表是否显示第 9–10 节晚课（默认开） */
    val showEvening: Boolean = true,
    /** 本地隐藏的课程（stableKey 集合，仅影响显示，不影响同步数据） */
    val hiddenCourses: Set<String> = emptySet(),
    /** 桌面 Widget 课程显示简称（课名→简称） */
    val nameOverrides: Map<String, String> = emptyMap(),
    /** 每门课的本地标签：类型 / 学分 / 硬核标记（统计页画像用） */
    val courseMeta: Map<String, CourseMeta> = emptyMap(),
    /** 总学费（元），用于学费回本统计 */
    val tuitionFee: Int = 6000,
    /** 用户手动添加的课程（本地，与教务课表合并显示） */
    val customCourses: List<com.fengkao.timetable.data.model.CustomCourse> = emptyList(),
    /** 统计页「空闲时间块分析」：用户手动添加的每周重复事务占用 */
    val busyBlocks: List<BusyBlock> = emptyList(),
    /** 用户点了「不再提示这个版本」的版本号，同一个版本不再弹更新 */
    val skippedUpdateVersion: String = "",
    /** 上次检查更新的时间（毫秒），用于自动检查的频控 */
    val lastUpdateCheckAt: Long = 0L,
    /** 空闲教室上次选中的校区 ID（默认 "1" 莲花街校区） */
    val lastRoomCampus: String = "1",
    /** 课表页左上角自定义问候文案（空串表示用默认时段问候） */
    val scheduleHeaderText: String = "",
    /** 课表页左上角自定义图标本地路径（空串表示用默认时段表情） */
    val scheduleHeaderImagePath: String = "",
    /** 已同意的隐私说明与免责声明内容哈希（空串表示尚未同意） */
    val acceptedLegalHash: String = "",
    /** 坚果云 term.txt 下发的本学期标识（0 表示未收到，回退到 TermCalculator.autoTerm） */
    val remoteTermXnm: Int = 0,
    val remoteTermNo: Int = 0,
    /** 用户是否在设置或引导中显式选择过学制（用于引导页必选校验） */
    val programYearsSelected: Boolean = false,
    /** 已完成的主页实景聚光灯引导版本（0 = 未看过） */
    val mainGuideVersion: Int = 0,
    /** 已完成的小部件引导版本（0 = 未看过） */
    val widgetGuideVersion: Int = 0,
    /** 已完成的新功能速览引导版本（0 = 未看过） */
    val whatsNewGuideVersion: Int = 0,
    /** 课前提醒开关 */
    val classRemindEnabled: Boolean = false,
    /** 课前提前提醒分钟数 */
    val classRemindMinutes: Int = 15,
    /** 单课程关闭课前提醒的课程名集合 */
    val classRemindMutedCourses: Set<String> = emptySet(),
    /** 通知栏常驻上课倒计时开关 */
    val ongoingCountdownEnabled: Boolean = false,
) {
    /** 官方当前学期：优先使用坚果云 term.txt 下发的学期，否则回退为按今日日期推算的日历学期 */
    fun currentTerm(today: LocalDate = TermCalculator.today()): TermSpec =
        if (remoteTermXnm > 0 && remoteTermNo in 1..3) TermSpec(remoteTermXnm, remoteTermNo)
        else TermCalculator.autoTerm(today)

    fun hasTermStartFor(term: TermSpec): Boolean {
        if (termStartEpochDay <= 0) return false
        val ownerXnm = termStartXnm.takeIf { it > 0 } ?: lastXnm
        val ownerTerm = termStartTerm.takeIf { it > 0 } ?: lastTerm
        return ownerXnm == term.xnm && ownerTerm == term.term
    }

    fun termStartFor(term: TermSpec): LocalDate =
        if (hasTermStartFor(term)) runCatching { LocalDate.ofEpochDay(termStartEpochDay) }
            .getOrElse { TermCalculator.defaultTermStart(term.xnm, term.term) }
        else TermCalculator.defaultTermStart(term.xnm, term.term)

    fun periodTimes(): List<PeriodTime> =
        if (periodTimesJson.isBlank()) defaultPeriodTimes()
        else runCatching {
            json.decodeFromString(ListSerializer(PeriodTime.serializer()), periodTimesJson)
        }.getOrDefault(defaultPeriodTimes())
}

private val json = Json { ignoreUnknownKeys = true }

private val HIDDEN_SERIALIZER = ListSerializer(String.serializer())
private val strMapSerializer = MapSerializer(String.serializer(), String.serializer())
private val metaMapSerializer = MapSerializer(String.serializer(), CourseMeta.serializer())

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "timetable_settings")

class SettingsStore(private val context: Context) {

    /** 同步落盘镜像：防止应用覆盖升级或 DataStore 瞬态未落盘时丢失左上角自定义文案与头图 */
    private val headerBackupPrefs by lazy {
        context.getSharedPreferences("schedule_header_backup", Context.MODE_PRIVATE)
    }

    private fun resolveHeaderImagePath(stored: String): String {
        val candidates = buildList {
            if (stored.isNotBlank()) {
                add(File(stored))
                val name = File(stored).name
                if (name.isNotBlank()) {
                    add(File(File(context.filesDir, "schedule_header"), name))
                    add(File(context.filesDir, name))
                }
            }
            add(File(File(context.filesDir, "schedule_header"), "avatar.png"))
        }
        return candidates.firstOrNull { it.isFile && it.length() > 0L }?.absolutePath.orEmpty()
    }
    private object Keys {
        val account = stringPreferencesKey("account")
        val passwordEnc = stringPreferencesKey("password_enc")
        val baseUrl = stringPreferencesKey("base_url")
        val rememberPassword = booleanPreferencesKey("remember_password")
        val autoSync = booleanPreferencesKey("auto_sync")
        val predictiveBack = booleanPreferencesKey("predictive_back")
    val themeMode = stringPreferencesKey("theme_mode")
        val welcomeInitialized = booleanPreferencesKey("welcome_initialized")
        val welcomeCompleted = booleanPreferencesKey("welcome_completed")
        val welcomeStep = intPreferencesKey("welcome_step")
        val termStart = longPreferencesKey("term_start_epoch_day")
        val termStartXnm = intPreferencesKey("term_start_xnm")
        val termStartTerm = intPreferencesKey("term_start_term")
        val lastXnm = intPreferencesKey("last_xnm")
        val lastTerm = intPreferencesKey("last_term")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val periodTimes = stringPreferencesKey("period_times_json")
        val termWeeks = intPreferencesKey("term_weeks")
        val finalWeek = intPreferencesKey("final_week")
        val enrollmentYear = intPreferencesKey("enrollment_year")
        val programYears = intPreferencesKey("program_years")
        val showWeekend = booleanPreferencesKey("show_weekend")
        val showEvening = booleanPreferencesKey("show_evening")
        val hiddenCourses = stringPreferencesKey("hidden_courses_json")
        val nameOverrides = stringPreferencesKey("name_overrides_json")
        val courseMeta = stringPreferencesKey("course_meta_json")
        val tuitionFee = intPreferencesKey("tuition_fee")
        val customCourses = stringPreferencesKey("custom_courses_json")
        val busyBlocks = stringPreferencesKey("busy_blocks_json")
        val skippedUpdateVersion = stringPreferencesKey("skipped_update_version")
        val lastUpdateCheckAt = longPreferencesKey("last_update_check_at")
        val lastRoomCampus = stringPreferencesKey("last_room_campus")
        val scheduleHeaderText = stringPreferencesKey("schedule_header_text")
        val scheduleHeaderImagePath = stringPreferencesKey("schedule_header_image_path")
        val acceptedLegalHash = stringPreferencesKey("accepted_legal_hash")
        val remoteTermXnm = intPreferencesKey("remote_term_xnm")
        val remoteTermNo = intPreferencesKey("remote_term_no")
        val programYearsSelected = booleanPreferencesKey("program_years_selected")
        val mainGuideVersion = intPreferencesKey("main_guide_version")
        val widgetGuideVersion = intPreferencesKey("widget_guide_version")
        val whatsNewGuideVersion = intPreferencesKey("whats_new_guide_version")
        val classRemindEnabled = booleanPreferencesKey("class_remind_enabled")
        val classRemindMinutes = intPreferencesKey("class_remind_minutes")
        val classRemindMutedCourses = stringPreferencesKey("class_remind_muted_courses")
        val ongoingCountdownEnabled = booleanPreferencesKey("ongoing_countdown_enabled")
    }

    val flow: Flow<AppSettings> = context.dataStore.data
        .catch { e ->
            // 文件损坏/被外部改坏：退回空偏好，至少能启动；否则每次开机都崩
            if (e is java.io.IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { p ->
        AppSettings(
            account = p[Keys.account].orEmpty(),
            passwordEnc = p[Keys.passwordEnc].orEmpty(),
            baseUrl = p[Keys.baseUrl]?.takeIf { it.isNotBlank() } ?: DEFAULT_BASE_URL,
            rememberPassword = p[Keys.rememberPassword] ?: true,
            autoSync = p[Keys.autoSync] ?: true,
            predictiveBack = p[Keys.predictiveBack] ?: false,
            themeMode = p[Keys.themeMode] ?: "system",
            welcomeInitialized = p[Keys.welcomeInitialized] ?: false,
            welcomeCompleted = p[Keys.welcomeCompleted] ?: false,
            welcomeStep = (p[Keys.welcomeStep] ?: 0).coerceIn(0, WelcomeProgress.LAST_STEP),
            termStartEpochDay = p[Keys.termStart] ?: 0L,
            termStartXnm = p[Keys.termStartXnm] ?: 0,
            termStartTerm = p[Keys.termStartTerm] ?: 0,
            lastXnm = p[Keys.lastXnm] ?: 0,
            lastTerm = p[Keys.lastTerm] ?: 0,
            lastSyncAt = p[Keys.lastSyncAt] ?: 0L,
            periodTimesJson = p[Keys.periodTimes].orEmpty(),
            termWeeks = (p[Keys.termWeeks] ?: 20).coerceIn(4, 30),
            finalWeek = (p[Keys.finalWeek] ?: 0).coerceIn(0, 30),
            enrollmentYear = (p[Keys.enrollmentYear] ?: 0).coerceIn(0, 2100),
            programYears = (p[Keys.programYears] ?: 4).coerceIn(1, 8),
            showWeekend = p[Keys.showWeekend] ?: true,
            showEvening = p[Keys.showEvening] ?: true,
            hiddenCourses = p[Keys.hiddenCourses]
                ?.let { raw -> runCatching { json.decodeFromString(HIDDEN_SERIALIZER, raw) }.getOrNull() }
                ?.toSet()
                ?: emptySet(),
            courseMeta = p[Keys.courseMeta]
                ?.let { raw ->
                    runCatching {
                        Json.decodeFromString(metaMapSerializer, raw)
                    }.getOrNull()
                }
                ?: emptyMap(),
            tuitionFee = p[Keys.tuitionFee] ?: 6000,
            customCourses = p[Keys.customCourses]
                ?.let { raw ->
                    runCatching {
                        Json.decodeFromString(ListSerializer(com.fengkao.timetable.data.model.CustomCourse.serializer()), raw)
                    }.getOrNull()
                }
                ?: emptyList(),
            nameOverrides = p[Keys.nameOverrides]
                ?.let { raw ->
                    runCatching {
                        Json.decodeFromString(strMapSerializer, raw)
                    }.getOrNull()
                }
                ?: emptyMap(),
            busyBlocks = p[Keys.busyBlocks]
                ?.let { raw ->
                    runCatching {
                        json.decodeFromString(ListSerializer(BusyBlock.serializer()), raw)
                    }.getOrNull()
                }
                ?: emptyList(),
            skippedUpdateVersion = p[Keys.skippedUpdateVersion].orEmpty(),
            lastUpdateCheckAt = p[Keys.lastUpdateCheckAt] ?: 0L,
            lastRoomCampus = p[Keys.lastRoomCampus]?.takeIf { it.isNotBlank() } ?: "1",
            scheduleHeaderText = run {
                val ds = p[Keys.scheduleHeaderText].orEmpty()
                if (ds.isNotBlank()) ds
                else if (headerBackupPrefs.getBoolean("explicit_cleared", false)) ""
                else headerBackupPrefs.getString("text", "").orEmpty()
            },
            scheduleHeaderImagePath = run {
                val ds = p[Keys.scheduleHeaderImagePath].orEmpty()
                val explicitlyCleared = headerBackupPrefs.getBoolean("explicit_cleared", false)
                when {
                    ds.isNotBlank() -> resolveHeaderImagePath(ds)
                    explicitlyCleared -> ""
                    else -> {
                        val backedName = headerBackupPrefs.getString("image_file", "").orEmpty()
                        if (backedName.isNotBlank()) resolveHeaderImagePath(backedName)
                        else ""
                    }
                }
            },
            acceptedLegalHash = p[Keys.acceptedLegalHash].orEmpty(),
            remoteTermXnm = p[Keys.remoteTermXnm] ?: 0,
            remoteTermNo = p[Keys.remoteTermNo] ?: 0,
            programYearsSelected = p[Keys.programYearsSelected] ?: false,
            mainGuideVersion = p[Keys.mainGuideVersion] ?: 0,
            widgetGuideVersion = p[Keys.widgetGuideVersion] ?: 0,
            whatsNewGuideVersion = p[Keys.whatsNewGuideVersion] ?: 0,
            classRemindEnabled = p[Keys.classRemindEnabled] ?: false,
            classRemindMinutes = (p[Keys.classRemindMinutes] ?: 15).coerceIn(5, 60),
            classRemindMutedCourses = p[Keys.classRemindMutedCourses]
                ?.let { raw -> runCatching { json.decodeFromString(HIDDEN_SERIALIZER, raw) }.getOrNull() }
                ?.toSet()
                ?: emptySet(),
            ongoingCountdownEnabled = p[Keys.ongoingCountdownEnabled] ?: false,
        )
    }

    suspend fun first(): AppSettings = flow.first()

    suspend fun initializeWelcome(hasExistingProfile: Boolean) = context.dataStore.edit { p ->
        if (p[Keys.welcomeInitialized] != true) {
            val progress = WelcomeProgress.resolve(false, false, 0, hasExistingProfile)
            p[Keys.welcomeInitialized] = true
            p[Keys.welcomeCompleted] = progress.completed
            p[Keys.welcomeStep] = progress.step
        }
    }

    suspend fun setWelcomeStep(step: Int) = context.dataStore.edit {
        it[Keys.welcomeStep] = step.coerceIn(0, WelcomeProgress.LAST_STEP)
    }

    suspend fun completeWelcome() = context.dataStore.edit {
        it[Keys.welcomeInitialized] = true
        it[Keys.welcomeCompleted] = true
        it[Keys.welcomeStep] = WelcomeProgress.LAST_STEP
    }

    suspend fun restartWelcome() = context.dataStore.edit {
        it[Keys.welcomeInitialized] = true
        it[Keys.welcomeCompleted] = false
        it[Keys.welcomeStep] = 0
    }

    suspend fun saveCredentials(account: String, password: String?, baseUrl: String, remember: Boolean) {
        context.dataStore.edit { p ->
            p[Keys.account] = account
            if (password != null && remember) {
                p[Keys.passwordEnc] = runCatching { Crypto.encrypt(password) }.getOrDefault("")
            } else {
                p.remove(Keys.passwordEnc)
            }
            p[Keys.baseUrl] = baseUrl
            p[Keys.rememberPassword] = remember
        }
    }

    suspend fun setBaseUrl(value: String) = context.dataStore.edit { it[Keys.baseUrl] = value }
    suspend fun setAutoSync(value: Boolean) = context.dataStore.edit { it[Keys.autoSync] = value }
    suspend fun setPredictiveBack(value: Boolean) = context.dataStore.edit { it[Keys.predictiveBack] = value }
    suspend fun setThemeMode(value: String) = context.dataStore.edit { it[Keys.themeMode] = value }
    suspend fun setTermStartEpochDay(value: Long, term: TermSpec) = context.dataStore.edit {
        it[Keys.termStart] = value
        it[Keys.termStartXnm] = term.xnm
        it[Keys.termStartTerm] = term.term
    }

    suspend fun setLastSync(xnm: Int, term: Int, at: Long) = context.dataStore.edit {
        val previousRank = (it[Keys.lastXnm] ?: 0) * 3 + (it[Keys.lastTerm] ?: 0)
        val incomingRank = xnm * 3 + term
        if (incomingRank > previousRank || (incomingRank == previousRank && at >= (it[Keys.lastSyncAt] ?: 0L))) {
            if ((it[Keys.termStart] ?: 0L) > 0 && it[Keys.termStartXnm] == null && previousRank > 0) {
                it[Keys.termStartXnm] = it[Keys.lastXnm] ?: 0
                it[Keys.termStartTerm] = it[Keys.lastTerm] ?: 0
            }
            it[Keys.lastXnm] = xnm
            it[Keys.lastTerm] = term
            it[Keys.lastSyncAt] = at
        }
    }

    suspend fun setPeriodTimes(list: List<PeriodTime>) = context.dataStore.edit {
        it[Keys.periodTimes] = json.encodeToString(ListSerializer(PeriodTime.serializer()), list)
    }

    suspend fun setTermWeeks(weeks: Int) = context.dataStore.edit {
        it[Keys.termWeeks] = weeks.coerceIn(4, 30)
    }

    suspend fun setFinalWeek(week: Int) = context.dataStore.edit {
        it[Keys.finalWeek] = week.coerceIn(0, 30)
    }

    /**
     * 用坚果云下发的学期参数覆盖本地：第一周周一、总周数、期末周。
     * 三个值一起写，避免只有日期更新而周数还是旧的。
     */
    suspend fun applyRemoteTerm(term: TermSpec, startEpochDay: Long, weeks: Int, finalWeek: Int) =
        context.dataStore.edit {
            it[Keys.remoteTermXnm] = term.xnm
            it[Keys.remoteTermNo] = term.term
            it[Keys.termStart] = startEpochDay
            it[Keys.termStartXnm] = term.xnm
            it[Keys.termStartTerm] = term.term
            it[Keys.termWeeks] = weeks.coerceIn(4, 30)
            it[Keys.finalWeek] = finalWeek.coerceIn(0, 30)
        }

    /** 入学年级（0 = 未设置） */
    suspend fun setEnrollmentYear(year: Int) = context.dataStore.edit {
        it[Keys.enrollmentYear] = year.coerceIn(0, 2100)
    }

    /** 学制年数（同步记录已显式选择标记，供初次引导必选校验） */
    suspend fun setProgramYears(years: Int) = context.dataStore.edit {
        it[Keys.programYears] = years.coerceIn(1, 8)
        it[Keys.programYearsSelected] = true
    }

    suspend fun setAcceptedLegalHash(hash: String) = context.dataStore.edit {
        it[Keys.acceptedLegalHash] = hash
    }

    suspend fun setMainGuideVersion(version: Int) = context.dataStore.edit {
        it[Keys.mainGuideVersion] = version
    }

    suspend fun setWidgetGuideVersion(version: Int) = context.dataStore.edit {
        it[Keys.widgetGuideVersion] = version
    }

    suspend fun setWhatsNewGuideVersion(version: Int) = context.dataStore.edit {
        it[Keys.whatsNewGuideVersion] = version
    }

    suspend fun setClassRemindEnabled(enabled: Boolean) = context.dataStore.edit {
        it[Keys.classRemindEnabled] = enabled
    }

    suspend fun setClassRemindMinutes(minutes: Int) = context.dataStore.edit {
        it[Keys.classRemindMinutes] = minutes.coerceIn(5, 60)
    }

    suspend fun setClassRemindMutedCourses(courses: Set<String>) = context.dataStore.edit {
        if (courses.isEmpty()) it.remove(Keys.classRemindMutedCourses)
        else it[Keys.classRemindMutedCourses] = json.encodeToString(HIDDEN_SERIALIZER, courses.toList())
    }

    suspend fun setOngoingCountdownEnabled(enabled: Boolean) = context.dataStore.edit {
        it[Keys.ongoingCountdownEnabled] = enabled
    }

    suspend fun setShowWeekend(value: Boolean) = context.dataStore.edit {
        it[Keys.showWeekend] = value
    }

    suspend fun setShowEvening(value: Boolean) = context.dataStore.edit {
        it[Keys.showEvening] = value
    }

    suspend fun setHiddenCourses(hidden: Set<String>) = context.dataStore.edit {
        if (hidden.isEmpty()) it.remove(Keys.hiddenCourses)
        else it[Keys.hiddenCourses] = json.encodeToString(HIDDEN_SERIALIZER, hidden.toList())
    }

    /** 设置课程标签（类型/学分/硬核） */
    suspend fun setCourseMeta(fullName: String, meta: CourseMeta) = context.dataStore.edit { p ->
        // 解不出来就别写：宁可这次设置没生效，也不能把用户已有的标签整表清空
        val raw = p[Keys.courseMeta]
        val cur = if (raw.isNullOrBlank()) emptyMap() else runCatching {
            json.decodeFromString(metaMapSerializer, raw)
        }.getOrElse { return@edit }
        p[Keys.courseMeta] = json.encodeToString(metaMapSerializer, cur + (fullName to meta))
    }

    /** 添加/删除用户手动课程 */
    suspend fun addCustomCourse(c: com.fengkao.timetable.data.model.CustomCourse) = context.dataStore.edit { p ->
        val raw = p[Keys.customCourses]
        val cur = if (raw.isNullOrBlank()) emptyList() else runCatching {
            json.decodeFromString(ListSerializer(com.fengkao.timetable.data.model.CustomCourse.serializer()), raw)
        }.getOrElse { return@edit }
        p[Keys.customCourses] = json.encodeToString(
            ListSerializer(com.fengkao.timetable.data.model.CustomCourse.serializer()),
            cur + c,
        )
    }

    suspend fun removeCustomCourse(c: com.fengkao.timetable.data.model.CustomCourse) = context.dataStore.edit { p ->
        val raw = p[Keys.customCourses]
        val cur = if (raw.isNullOrBlank()) emptyList() else runCatching {
            json.decodeFromString(ListSerializer(com.fengkao.timetable.data.model.CustomCourse.serializer()), raw)
        }.getOrElse { return@edit }
        val next = cur.filterNot { it == c }
        if (next.isEmpty()) p.remove(Keys.customCourses)
        else p[Keys.customCourses] = json.encodeToString(
            ListSerializer(com.fengkao.timetable.data.model.CustomCourse.serializer()),
            next,
        )
    }

    /** 设置总学费（元） */
    suspend fun setTuitionFee(fee: Int) = context.dataStore.edit {
        it[Keys.tuitionFee] = fee.coerceIn(0, 1_000_000)
    }

    /** 设置事务占用列表（空闲时间块分析用；空列表则清除 key） */
    suspend fun setBusyBlocks(list: List<BusyBlock>) = context.dataStore.edit {
        if (list.isEmpty()) it.remove(Keys.busyBlocks)
        else it[Keys.busyBlocks] = json.encodeToString(ListSerializer(BusyBlock.serializer()), list)
    }

    /** 设置某门课在桌面 Widget 上的显示简称（short 为空则恢复全称） */
    suspend fun setNameOverride(fullName: String, short: String) = context.dataStore.edit { p ->
        val raw = p[Keys.nameOverrides]
        val cur = if (raw.isNullOrBlank()) emptyMap() else runCatching {
            json.decodeFromString(strMapSerializer, raw)
        }.getOrElse { return@edit }
        val next = if (short.isBlank()) cur - fullName else cur + (fullName to short)
        if (next.isEmpty()) p.remove(Keys.nameOverrides)
        else p[Keys.nameOverrides] = json.encodeToString(strMapSerializer, next)
    }

    /** 记住「这个版本不再提示」，下次同版本不再弹窗 */
    suspend fun skipUpdateVersion(version: String) = context.dataStore.edit {
        it[Keys.skippedUpdateVersion] = version
    }

    /** 记录一次检查更新的时间（自动检查的频控用） */
    suspend fun setLastUpdateCheckAt(at: Long) = context.dataStore.edit {
        it[Keys.lastUpdateCheckAt] = at
    }

    /** 记住空闲教室上次选中的校区（默认莲花街校区 "1"） */
    suspend fun setLastRoomCampus(campusId: String) = context.dataStore.edit {
        it[Keys.lastRoomCampus] = campusId.ifBlank { "1" }
    }

    /** 自定义课表页左上角问候文案与图标路径（同步双写镜像，防止覆盖更新丢失） */
    suspend fun setScheduleHeader(text: String, imagePath: String) {
        val trimmed = text.trim()
        val normalizedPath = imagePath.trim()
        val fileName = if (normalizedPath.isBlank()) "" else File(normalizedPath).name
        val explicitCleared = trimmed.isEmpty() && normalizedPath.isBlank()
        headerBackupPrefs.edit()
            .putString("text", trimmed)
            .putString("image_file", fileName)
            .putBoolean("explicit_cleared", explicitCleared)
            .commit()
        context.dataStore.edit { p ->
            if (trimmed.isEmpty()) p.remove(Keys.scheduleHeaderText) else p[Keys.scheduleHeaderText] = trimmed
            if (normalizedPath.isBlank()) p.remove(Keys.scheduleHeaderImagePath) else p[Keys.scheduleHeaderImagePath] = normalizedPath
        }
    }

    suspend fun logout() = context.dataStore.edit {
        it.remove(Keys.account)
        it.remove(Keys.passwordEnc)
        it.remove(Keys.lastXnm)
        it.remove(Keys.lastTerm)
        it.remove(Keys.lastSyncAt)
    }
}
