package com.fengkao.timetable.data.campusnet

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class CampusNetPhase {
    NEED_CONFIG,
    NO_WIFI,
    CHECKING,
    AUTHENTICATING,
    ONLINE,
    UNREACHABLE,
    CREDENTIAL_ERROR,
    COOLING_DOWN,
    FAILED,
}

data class CampusNetState(
    val config: CampusNetConfig = CampusNetConfig(),
    val phase: CampusNetPhase = CampusNetPhase.NEED_CONFIG,
    val statusTitle: String = "未配置校园网账号",
    val statusDetail: String = "请填写校园网账号和密码并保存",
    val busy: Boolean = false,
    val lastUpdatedAt: Long = 0L,
    val logs: List<String> = emptyList(),
)

/**
 * 校园网自动认证全局管理器（AppContainer 持有，UI 与后台守护服务共享同一状态源）：
 * - 轻量监听手机 Wi-Fi 连接变化 + 前台切回事件；
 * - 使用 Mutex 串行执行探活与登录，杜绝并发重复提交导致 E2532；
 * - 遇到账号密码错误时自动暂停自动重试，防止被网关临时锁定。
 */
class CampusNetManager(context: Context) {

    private val appContext = context.applicationContext
    private val store = CampusNetStore(appContext)
    private val client = CampusNetClient(appContext)
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val opMutex = Mutex()

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<CampusNetState> = _state.asStateFlow()

    @Volatile
    private var pausedByCredentialError = false

    @Volatile
    private var cooldownUntilMs = 0L

    @Volatile
    private var lastAutoTriggerMs = 0L

    private var callbackRegistered = false

    private val wifiCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val cfg = _state.value.config
            if (cfg.autoAuthOnWifi && cfg.hasCredentials && !pausedByCredentialError) {
                scope.launch { checkAndAuth(forceAuth = false, source = "Wi-Fi 连接触发") }
            }
        }

        override fun onLost(network: Network) {
            val cfg = _state.value.config
            if (!cfg.hasCredentials) return
            if (client.findWifiNetwork() == null) {
                _state.update {
                    it.copy(
                        phase = CampusNetPhase.NO_WIFI,
                        statusTitle = "未连接 Wi-Fi",
                        statusDetail = "当前处于移动网络或离线，连上校园网 Wi-Fi 后将自动检测",
                        lastUpdatedAt = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private fun buildInitialState(): CampusNetState {
        val cfg = store.loadConfig()
        val logs = store.loadLogs()
        return if (cfg.hasCredentials) {
            CampusNetState(
                config = cfg,
                phase = CampusNetPhase.NO_WIFI,
                statusTitle = "待检测",
                statusDetail = "点击「检测状态」或「立即认证」测试当前 Wi-Fi 网络",
                logs = logs,
            )
        } else {
            CampusNetState(
                config = cfg,
                phase = CampusNetPhase.NEED_CONFIG,
                statusTitle = "未配置校园网账号",
                statusDetail = "请填写校园网账号和密码并保存",
                logs = logs,
            )
        }
    }

    /** App 启动时调用：注册轻量 Wi-Fi 监听，并在用户上次开启了守护时尝试拉起前台服务 */
    fun startMonitoring() {
        registerWifiCallback()
        val cfg = _state.value.config
        if (cfg.backgroundGuard && cfg.hasCredentials) {
            startGuardServiceSafely()
        }
    }

    /** MainActivity 回到前台时调用：轻量 15 秒防抖自动检测认证 */
    fun onAppForeground() {
        val cfg = _state.value.config
        if (!cfg.autoAuthOnWifi || !cfg.hasCredentials || pausedByCredentialError) return
        val now = System.currentTimeMillis()
        if (now - lastAutoTriggerMs < FOREGROUND_THROTTLE_MS) return
        lastAutoTriggerMs = now
        scope.launch { checkAndAuth(forceAuth = false, source = "回到应用触发") }
    }

    private fun registerWifiCallback() {
        if (callbackRegistered) return
        runCatching {
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            cm.registerNetworkCallback(req, wifiCallback)
            callbackRegistered = true
        }
    }

    fun saveAccountConfig(
        account: String,
        password: String,
        portal: String,
        checkIntervalSec: Int,
    ) {
        val prev = _state.value.config
        val updated = store.saveConfig(
            prev.copy(
                account = account,
                password = password,
                portal = portal,
                checkIntervalSec = checkIntervalSec,
            ),
        )
        // 用户修正账密后解除错误锁定，恢复自动认证能力
        pausedByCredentialError = false
        cooldownUntilMs = 0L
        val logs = store.appendLog("已更新校园网配置（门户：${updated.portal}，间隔：${updated.checkIntervalSec}s）")
        _state.update {
            it.copy(
                config = updated,
                phase = if (updated.hasCredentials) CampusNetPhase.NO_WIFI else CampusNetPhase.NEED_CONFIG,
                statusTitle = if (updated.hasCredentials) "配置已保存" else "未配置校园网账号",
                statusDetail = if (updated.hasCredentials) "可以点击「立即认证」验证连接" else "账号或密码为空",
                logs = logs,
            )
        }
        if (updated.hasCredentials && (updated.autoAuthOnWifi || updated.backgroundGuard)) {
            scope.launch { checkAndAuth(forceAuth = false, source = "配置更新触发") }
        }
        if (updated.backgroundGuard && updated.hasCredentials) {
            startGuardServiceSafely()
        } else if (!updated.hasCredentials && updated.backgroundGuard) {
            stopGuardService()
        }
    }

    fun setAutoAuthOnWifi(enabled: Boolean) {
        val updated = store.saveConfig(_state.value.config.copy(autoAuthOnWifi = enabled))
        val logs = store.appendLog(if (enabled) "已开启自动认证（连上 Wi-Fi / 回到应用触发）" else "已关闭自动认证")
        _state.update { it.copy(config = updated, logs = logs) }
        if (enabled && updated.hasCredentials) {
            pausedByCredentialError = false
            scope.launch { checkAndAuth(forceAuth = false, source = "开启自动认证") }
        }
    }

    fun setBackgroundGuard(enabled: Boolean) {
        val prev = _state.value.config
        if (enabled && !prev.hasCredentials) {
            val logs = store.appendLog("开启后台守护失败：请先配置并保存校园网账号密码")
            _state.update {
                it.copy(
                    phase = CampusNetPhase.NEED_CONFIG,
                    statusTitle = "请先配置账号密码",
                    statusDetail = "填好校园网账号和密码并保存后，再开启后台自动守护",
                    logs = logs,
                )
            }
            return
        }
        val updated = store.saveConfig(prev.copy(backgroundGuard = enabled))
        val logs = store.appendLog(
            if (enabled) "已开启后台自动守护（每 ${updated.checkIntervalSec}s 检测）" else "已关闭后台自动守护",
        )
        _state.update { it.copy(config = updated, logs = logs) }
        if (enabled) {
            pausedByCredentialError = false
            startGuardServiceSafely()
        } else {
            stopGuardService()
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = store.clearLogs()) }
    }

    fun checkStatusNow() {
        scope.launch {
            opMutex.withLock {
                val cfg = _state.value.config
                val wifi = client.findWifiNetwork()
                if (wifi == null) {
                    val logs = store.appendLog("检测结果：当前未连接 Wi-Fi")
                    _state.update {
                        it.copy(
                            busy = false,
                            phase = CampusNetPhase.NO_WIFI,
                            statusTitle = "未连接 Wi-Fi",
                            statusDetail = "请先连接到学校校园网 Wi-Fi",
                            lastUpdatedAt = System.currentTimeMillis(),
                            logs = logs,
                        )
                    }
                    return@withLock
                }
                _state.update { it.copy(busy = true, phase = CampusNetPhase.CHECKING, statusTitle = "正在检测外网连通性…") }
                val online = client.checkOnline(wifi)
                val msg = if (online) "检测结果：已连接外网" else "检测结果：外网未放行（需要校园网认证）"
                val logs = store.appendLog(msg)
                _state.update {
                    it.copy(
                        busy = false,
                        phase = if (online) CampusNetPhase.ONLINE else if (cfg.hasCredentials) CampusNetPhase.FAILED else CampusNetPhase.NEED_CONFIG,
                        statusTitle = if (online) "校园网已在线" else "尚未认证或需要重连",
                        statusDetail = if (online) "当前 Wi-Fi 已正常放行外网" else "可点击「立即认证」登录深澜门户",
                        lastUpdatedAt = System.currentTimeMillis(),
                        logs = logs,
                    )
                }
            }
        }
    }

    fun authenticateNow() {
        pausedByCredentialError = false
        cooldownUntilMs = 0L
        scope.launch { checkAndAuth(forceAuth = true, source = "手动认证") }
    }

    /**
     * 执行一次「先探活、离线再认证、后复核」流程；供前端按钮、Wi-Fi 回调与守护服务共用。
     * @return 是否处于账号错误暂停状态（用于守护服务降低轮询频率或提示用户）
     */
    suspend fun checkAndAuth(forceAuth: Boolean, source: String): CampusNetPhase {
        return opMutex.withLock {
            val cfg = _state.value.config
            if (!cfg.hasCredentials) {
                _state.update {
                    it.copy(
                        busy = false,
                        phase = CampusNetPhase.NEED_CONFIG,
                        statusTitle = "未配置校园网账号",
                        statusDetail = "请先填写并保存校园网账号密码",
                    )
                }
                return@withLock CampusNetPhase.NEED_CONFIG
            }
            val now = System.currentTimeMillis()
            if (!forceAuth && pausedByCredentialError) {
                return@withLock CampusNetPhase.CREDENTIAL_ERROR
            }
            if (!forceAuth && now < cooldownUntilMs) {
                return@withLock CampusNetPhase.COOLING_DOWN
            }

            val wifi = client.findWifiNetwork()
            if (wifi == null) {
                _state.update {
                    it.copy(
                        busy = false,
                        phase = CampusNetPhase.NO_WIFI,
                        statusTitle = "未连接 Wi-Fi",
                        statusDetail = "仅在连接校园网 Wi-Fi 时执行认证",
                        lastUpdatedAt = now,
                    )
                }
                return@withLock CampusNetPhase.NO_WIFI
            }

            _state.update {
                it.copy(
                    busy = true,
                    phase = CampusNetPhase.CHECKING,
                    statusTitle = "正在检测网络…",
                    statusDetail = source,
                )
            }

            if (client.checkOnline(wifi)) {
                val logs = if (forceAuth || _state.value.phase != CampusNetPhase.ONLINE) {
                    store.appendLog("$source：外网已连通，无需重复登录")
                } else {
                    _state.value.logs
                }
                _state.update {
                    it.copy(
                        busy = false,
                        phase = CampusNetPhase.ONLINE,
                        statusTitle = "校园网已在线",
                        statusDetail = "当前 Wi-Fi 已正常访问外网",
                        lastUpdatedAt = System.currentTimeMillis(),
                        logs = logs,
                    )
                }
                return@withLock CampusNetPhase.ONLINE
            }

            _state.update {
                it.copy(
                    busy = true,
                    phase = CampusNetPhase.AUTHENTICATING,
                    statusTitle = "正在向网关提交认证…",
                    statusDetail = cfg.portal,
                )
            }

            val outcome = client.loginAttempt(wifi, cfg.portal, cfg.account, cfg.password)
            val resultPhase: CampusNetPhase
            val title: String
            val detail: String
            val logLine: String

            when (outcome) {
                is LoginOutcome.Ok -> {
                    Thread.sleep(1500)
                    val verified = client.checkOnline(wifi)
                    resultPhase = CampusNetPhase.ONLINE
                    title = if (verified) "认证成功，已恢复外网" else "网关已放行，外网复核中"
                    detail = outcome.message
                    logLine = if (verified) {
                        "$source：登录成功（${outcome.message}），外网已恢复"
                    } else {
                        "$source：网关返回成功（${outcome.message}），外网暂未通，将在下轮复查"
                    }
                }
                is LoginOutcome.AlreadyOnline -> {
                    resultPhase = CampusNetPhase.ONLINE
                    title = "账号已在线"
                    detail = outcome.message
                    logLine = "$source：${outcome.message}"
                }
                is LoginOutcome.CredentialError -> {
                    pausedByCredentialError = true
                    resultPhase = CampusNetPhase.CREDENTIAL_ERROR
                    title = "账号或密码错误"
                    detail = "已暂停自动重试，请修改后点击保存。${outcome.message}"
                    logLine = "$source：${outcome.message}（已暂停自动重试）"
                }
                is LoginOutcome.WaitShort -> {
                    cooldownUntilMs = System.currentTimeMillis() + 15_000L
                    resultPhase = CampusNetPhase.COOLING_DOWN
                    title = "请求过于频繁"
                    detail = outcome.message
                    logLine = "$source：${outcome.message}，15 秒后允许再次尝试"
                }
                is LoginOutcome.WaitLong -> {
                    cooldownUntilMs = System.currentTimeMillis() + 300_000L
                    resultPhase = CampusNetPhase.COOLING_DOWN
                    title = "触发网关频率限制"
                    detail = outcome.message
                    logLine = "$source：${outcome.message}，5 分钟后恢复"
                }
                is LoginOutcome.Unreachable -> {
                    resultPhase = CampusNetPhase.UNREACHABLE
                    title = "未检测到校园网网关"
                    detail = "当前可能不是校园网 Wi-Fi 或网关暂不可达"
                    logLine = "$source：${outcome.message}"
                }
                is LoginOutcome.Fail -> {
                    resultPhase = CampusNetPhase.FAILED
                    title = "认证未成功"
                    detail = outcome.message
                    logLine = "$source：${outcome.message}"
                }
            }

            val updatedLogs = store.appendLog(logLine)
            _state.update {
                it.copy(
                    busy = false,
                    phase = resultPhase,
                    statusTitle = title,
                    statusDetail = detail,
                    lastUpdatedAt = System.currentTimeMillis(),
                    logs = updatedLogs,
                )
            }
            return@withLock resultPhase
        }
    }

    private fun startGuardServiceSafely() {
        runCatching {
            val intent = Intent(appContext, CampusNetGuardService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
        }
    }

    private fun stopGuardService() {
        runCatching {
            appContext.stopService(Intent(appContext, CampusNetGuardService::class.java))
        }
    }

    companion object {
        private const val FOREGROUND_THROTTLE_MS = 15_000L
    }
}
