package com.fengkao.timetable.ui.pickup

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fengkao.timetable.data.pickup.PlatformRegistry
import com.fengkao.timetable.data.pickup.SessionRepository
import com.fengkao.timetable.data.pickup.model.Credential
import com.fengkao.timetable.data.pickup.model.IdentityCode
import com.fengkao.timetable.data.pickup.model.Platform
import com.fengkao.timetable.data.pickup.model.PlatformError
import com.fengkao.timetable.data.pickup.platform.api.PlatformAdapter
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** 仅展示本校需要的身份码平台：淘宝（菜鸟）与拼多多 */
val ID_CODE_PLATFORMS: List<Platform> = listOf(Platform.TAOBAO, Platform.PDD)

data class IdCodeUiState(
    /** 各平台身份码（仅淘宝、拼多多） */
    val codes: Map<Platform, IdentityCode> = emptyMap(),
    /** 该平台身份码是真实拉取（true）还是未登录（false） */
    val isReal: Map<Platform, Boolean> = emptyMap(),
    val selected: Platform = Platform.TAOBAO,
    val loading: Boolean = false,
    /** 淘宝账号在菜鸟侧无档案（waybill-5026）→ 弹「激活菜鸟驿站」引导弹窗 */
    val needCainiaoActivate: Boolean = false,
    /** 当前已登录淘宝账号脱敏提示（防错登小号） */
    val taobaoAccountHint: String = "",
    /** 最近一次淘宝身份码失败说明 */
    val taobaoErrorDetail: String? = null,
)

// v1.0.10：countdownSec 从 UiState 拆出为独立 StateFlow —— 倒计时每秒跳动原本会触发整页
// 重组（与条码重画叠加成恶性循环），现在只有倒计时徽章一个小 composable 局部 collect。

class IdCodeViewModel constructor(
    registry: PlatformRegistry,
    private val session: SessionRepository,
    context: Context,
) : ViewModel() {

    private val adapters: Map<Platform, PlatformAdapter> = registry.adapters

    /** 菜鸟激活引导「不再展示」等轻量 UI 偏好 */
    private val prefs = context.getSharedPreferences("idcode_prefs", Context.MODE_PRIVATE)

    /** 有真实登录态返回凭据，否则 null（UI 提示未登录，不做 Mock 兜底） */
    private fun credentialFor(p: Platform): Credential? = session.credentials.value[p]

    /** 上次全量刷新时间，ON_RESUME 自动刷新用 30s 节流 */
    private var lastRefreshAt = 0L

    private fun formatTaobaoHint(cred: Credential?): String {
        if (cred == null) return ""
        val rawNick = cred.extra["tracknick"].orEmpty()
        val nick = runCatching { URLDecoder.decode(rawNick, "UTF-8") }.getOrDefault(rawNick).trim()
        val mobile = cred.extra["mobile"].orEmpty().trim()
        val maskedMobile = if (mobile.length >= 7) mobile.take(3) + "****" + mobile.takeLast(4) else mobile
        val unb = cred.extra["unb"].orEmpty().trim()
        return listOfNotNull(
            nick.takeIf { it.isNotBlank() },
            maskedMobile.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank {
            unb.takeIf { it.isNotBlank() }?.let { "UID $it" }.orEmpty()
        }
    }

    /**
     * 全量刷新。force=true（下拉/单击刷新）强制执行并显示 loading；
     * 默认（ON_RESUME 自动刷新）30s 内节流跳过，已有缓存时静默刷新不闪 loading，
     * 避免切页转场期的重组风暴造成卡顿。
     */
    fun refreshAll(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRefreshAt < 30_000) return
        lastRefreshAt = now
        val silent = !force && _state.value.codes.isNotEmpty()
        val prevCodes = _state.value.codes
        val activePlatform = _state.value.selected
        val tbHint = formatTaobaoHint(credentialFor(Platform.TAOBAO))
        viewModelScope.launch {
            if (!silent) _state.value = _state.value.copy(loading = true, taobaoAccountHint = tbHint)
            val fetched = mutableMapOf<Platform, IdentityCode>()
            val real = mutableMapOf<Platform, Boolean>()
            val tbErrorRef = AtomicReference<String?>(null)
            // 仅并行拉取淘宝与拼多多身份码
            coroutineScope {
                for (p in ID_CODE_PLATFORMS) {
                    val adapter = adapters[p] ?: continue
                    launch {
                        val cred = credentialFor(p)
                        if (cred == null) {
                            real[p] = false // 未登录：不拉码
                            return@launch
                        }
                        try {
                            fetched[p] = adapter.fetchIdentityCode(cred)
                            real[p] = true
                            session.markAlive(p)
                            if (p == Platform.TAOBAO) tbErrorRef.set(null)
                        } catch (e: PlatformError.NeedRelogin) {
                            real[p] = false // 凭据失效：不展示码
                            session.markNeedRelogin(p)
                            if (p == Platform.TAOBAO) tbErrorRef.set("淘宝登录已失效，请重新登录")
                        } catch (e: PlatformError.NeedActivate) {
                            real[p] = false
                            com.fengkao.timetable.data.pickup.platform.api.PickupLog.w("IdCode", "${p.label} fetchIdentityCode: ${e.detail}")
                            if (p == Platform.TAOBAO) {
                                tbErrorRef.set(e.detail)
                                if (!prefs.getBoolean(KEY_CAINIAO_HIDDEN, false)) {
                                    _state.value = _state.value.copy(needCainiaoActivate = true)
                                }
                            }
                        } catch (e: Exception) {
                            com.fengkao.timetable.data.pickup.platform.api.PickupLog.w(
                                "IdCode",
                                "${p.label} fetchIdentityCode exception: ${e.message}",
                                e,
                            )
                            if (p == Platform.TAOBAO) tbErrorRef.set(e.message ?: "获取失败")
                        }
                    }
                }
            }
            // 已登录平台若单次刷新临时失败保留旧码，未登录/失效（real==false）则清掉
            val mergedCodes = buildMap {
                for (p in ID_CODE_PLATFORMS) {
                    val fresh = fetched[p]
                    if (fresh != null) {
                        put(p, fresh)
                    } else if (real[p] != false) {
                        prevCodes[p]?.let { put(p, it) }
                    }
                }
            }
            _state.value = if (silent) {
                // 静默刷新：按平台合并，拉取失败的平台保留旧码
                _state.value.copy(
                    codes = mergedCodes,
                    isReal = real,
                    taobaoAccountHint = tbHint,
                    taobaoErrorDetail = tbErrorRef.get(),
                )
            } else {
                _state.value.copy(
                    codes = mergedCodes,
                    isReal = real,
                    loading = false,
                    selected = _state.value.selected,
                    taobaoAccountHint = tbHint,
                    taobaoErrorDetail = tbErrorRef.get(),
                )
            }
            if (force) {
                val msg = when {
                    fetched[activePlatform] != null -> {
                        if (activePlatform == Platform.PDD &&
                            prevCodes[Platform.PDD]?.content == fetched[Platform.PDD]?.content
                        ) {
                            "已与服务端同步（拼多多有效期内码号每 10 分钟换新）"
                        } else {
                            "${activePlatform.label}身份码已刷新"
                        }
                    }
                    real[activePlatform] == false -> "${activePlatform.label}未登录或登录已失效"
                    else -> "${activePlatform.label}刷新失败，请稍后重试"
                }
                _toastMessage.tryEmit(msg)
            }
            tick()
        }
    }

    private val _state = MutableStateFlow(IdCodeUiState())
    val state: StateFlow<IdCodeUiState> = _state.asStateFlow()

    /** 倒计时（秒）：独立流，每秒只更新这里，UI 徽章局部 collect，整页零重组 */
    private val _countdown = MutableStateFlow<Long?>(null)
    val countdown: StateFlow<Long?> = _countdown.asStateFlow()

    /** 手动刷新反馈提示（拼多多有效期内码号不变时给出明确同步提示） */
    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    /** 单平台到期自动刷新去重与冷却（防止每秒 tick 对同一平台重复发起请求） */
    private val refreshingOne = mutableSetOf<Platform>()
    private val lastRefreshOneAt = mutableMapOf<Platform, Long>()

    init {
        // restore 已移至 SessionRepository 构造（默认启动页为快递页，凭据须更早就绪）。
        // 进入「快递」页时 IdCodeViewModel 会与 ExpressViewModel 同步实例化，因此不在这里立即抢跑
        // refreshAll(force = true) / verifyAll，交由用户切到「身份码」标签后通过 IdCodeScreen 的
        // ON_RESUME 触发刷新，避免与拼多多快递列表拉取并发撞 54001 限频。
        // 淘宝或拼多多登录/登出后同步刷新身份码，切回「校园生活」立刻生效
        viewModelScope.launch {
            var prevPair = session.credentials.value[Platform.TAOBAO] to session.credentials.value[Platform.PDD]
            session.credentials.drop(1).collect { creds ->
                val curPair = creds[Platform.TAOBAO] to creds[Platform.PDD]
                if (curPair != prevPair) {
                    prevPair = curPair
                    lastRefreshAt = 0L
                    if (curPair.first == null && curPair.second == null) {
                        _state.value = _state.value.copy(codes = emptyMap(), isReal = emptyMap(), loading = false)
                    } else {
                        refreshAll(force = true)
                    }
                }
            }
        }
        // 每秒 tick 更新倒计时；到期自动重取该平台身份码
        viewModelScope.launch {
            while (true) {
                delay(1000)
                tick()
            }
        }
    }

    fun select(platform: Platform) {
        if (platform !in ID_CODE_PLATFORMS) return
        _state.value = _state.value.copy(selected = platform)
        tick()
    }

    /** 关闭「激活菜鸟驿站」引导弹窗 */
    fun dismissCainiaoActivate() {
        _state.value = _state.value.copy(needCainiaoActivate = false)
    }

    /** 「不再展示」菜鸟激活引导：持久化标记，此后淘宝身份码获取失败也不再弹窗 */
    fun neverShowCainiaoActivate() {
        prefs.edit().putBoolean(KEY_CAINIAO_HIDDEN, true).apply()
        _state.value = _state.value.copy(needCainiaoActivate = false)
    }

    private companion object {
        const val KEY_CAINIAO_HIDDEN = "cainiao_never_show"
    }

    private fun tick() {
        val s = _state.value
        val selected = s.codes[s.selected]
        if (selected == null) {
            _countdown.value = null
            return
        }
        val remain = selected.expireAt?.let { (it - System.currentTimeMillis()) / 1000 }
        _countdown.value = remain?.coerceAtLeast(0)
        if (remain != null && remain <= 0) {
            refreshOne(s.selected)
        }
    }

    private fun refreshOne(platform: Platform) {
        val now = System.currentTimeMillis()
        // 刷新失败或接口仍返回已过期时间戳时，至少冷却 15s 再允许下次自动重试
        if (platform in refreshingOne) return
        if (now - (lastRefreshOneAt[platform] ?: 0L) < 15_000L) return
        refreshingOne += platform
        lastRefreshOneAt[platform] = now
        viewModelScope.launch {
            try {
                val cred = credentialFor(platform) ?: return@launch
                try {
                    val code = adapters.getValue(platform).fetchIdentityCode(cred)
                    session.markAlive(platform)
                    _state.value = _state.value.copy(
                        codes = _state.value.codes + (platform to code),
                        isReal = _state.value.isReal + (platform to true),
                    )
                    tick()
                } catch (e: PlatformError.NeedRelogin) {
                    session.markNeedRelogin(platform)
                    _state.value = _state.value.copy(
                        isReal = _state.value.isReal + (platform to false),
                    )
                } catch (e: PlatformError.NeedActivate) {
                    com.fengkao.timetable.data.pickup.platform.api.PickupLog.w("IdCode", "${platform.label} fetchIdentityCode: ${e.detail}")
                    if (platform == Platform.TAOBAO && !prefs.getBoolean(KEY_CAINIAO_HIDDEN, false)) {
                        _state.value = _state.value.copy(needCainiaoActivate = true)
                    }
                } catch (e: Exception) {
                    com.fengkao.timetable.data.pickup.platform.api.PickupLog.w(
                        "IdCode",
                        "${platform.label} fetchIdentityCode refreshOne exception: ${e.message}",
                        e,
                    )
                }
            } finally {
                refreshingOne -= platform
            }
        }
    }
}
