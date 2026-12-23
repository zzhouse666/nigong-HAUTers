package com.fengkao.timetable.data.xuexitong

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

sealed interface XuexitongRefresh {
    data class Success(
        val notices: List<XuexitongNotice>,
        val unreadCount: Int,
        val newUnread: List<XuexitongNotice>,
        /** 本次是首次抓取，只建立基线，不推系统通知。 */
        val firstBaseline: Boolean,
        /** 本次读到多少条作业记录（含以往合并的），用于回显「刷新了什么」。 */
        val workCount: Int = 0,
        /** 作业列表没取到（通常是接口临时抽风），通知本身仍然是成功的。 */
        val workFailed: Boolean = false,
    ) : XuexitongRefresh

    data class NeedLogin(val message: String) : XuexitongRefresh
    data class Failure(val message: String) : XuexitongRefresh
    data object NotConfigured : XuexitongRefresh
}

/**
 * 学习通通知仓库：登录态、通知拉取、本地已读与「新通知」判定。
 *
 * 已读状态只在本机维护：通知列表接口没有稳定的已读回写协议，直接改服务端状态
 * 反而可能影响官方 App。因此「全部已读」是本地覆盖，下一次抓取仍以服务端未读
 * 为准，但已被本地标记的通知不会再计入未读。
 */
class XuexitongRepository(context: Context) {

    private val store = XuexitongStore(context)
    private val cookieJar = XuexitongCookieJar(store.cookies()) { store.saveCookies(it) }
    private val api = XuexitongApi(cookieJar = cookieJar)
    private val mutex = Mutex()

    init {
        // 上次进程里抓到的作业状态先恢复出来，别让「已提交」在重启后凭空消失
        WorkStatusCache.load(store.workStatus())
    }

    fun phone(): String = store.phone()

    fun hasSession(): Boolean = store.phone().isNotBlank() && (store.cookies().isNotBlank() || !store.password().isNullOrBlank())

    /**
     * 当复用学习通会话的业务子模块（如体育场馆）碰到 Cookie 过期时，
     * 若本机存有学习通账号与加密密码，自动静默重登一次刷新 Cookie。
     */
    suspend fun reloginIfSaved(): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val phone = store.phone().trim()
            val pwd = store.password().orEmpty()
            if (phone.isBlank() || pwd.isBlank()) return@withContext false
            val res = api.login(phone, pwd)
            if (res.ok) {
                store.saveCookies(cookieJar.dump())
                store.setSessionExpired(false)
                true
            } else {
                false
            }
        }
    }

    /**
     * 供体育场馆等复用学习通（passport2 / .chaoxing.com）登录态的子模块读取 Cookie 请求头。
     * 仅对 chaoxing.com 域生效，避免将学习通凭据泄露给其它站点。
     */
    fun cookieHeaderFor(url: String): String {
        val target = runCatching { url.toHttpUrl() }.getOrNull() ?: return ""
        if (!target.host.endsWith("chaoxing.com", ignoreCase = true)) return ""
        val merged = LinkedHashMap<String, String>()
        cookieJar.loadForRequest(target).forEach { merged[it.name] = it.value }
        // 若部分旧会话按 hostOnly 落在 passport2.chaoxing.com，补齐同系认证字段
        val passportCookies = cookieJar.loadForRequest("https://passport2.chaoxing.com/".toHttpUrl())
        val authKeys = setOf("_uid", "UID", "fid", "uf", "_d", "vc3", "lv", "DSSTASH_LOG", "k8s", "route", "jrose", "sso_puid", "fanyamoocs")
        passportCookies.forEach { cookie ->
            if (cookie.name in authKeys && !merged.containsKey(cookie.name)) {
                merged[cookie.name] = cookie.value
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun sessionExpired(): Boolean = store.sessionExpired()

    fun notices(): List<XuexitongNotice> = store.notices()

    fun localReadIds(): Set<String> = store.localReadIds()

    fun unreadCount(): Int {
        val read = store.localReadIds()
        val archived = store.archivedIds()
        return store.notices().count { it.serverUnread && it.id !in read && it.id !in archived }
    }

    fun lastFetchAt(): Long = store.lastFetchAt()

    /** 最近抓到的考试任务（已提交的不算） */
    fun works(): List<WorkTask> = store.works()

    fun notifyEnabled(): Boolean = store.notifyEnabled()

    fun setNotifyEnabled(value: Boolean) = store.setNotifyEnabled(value)

    fun markRead(id: String) {
        store.markLocallyRead(listOf(id))
    }

    fun markAllRead() {
        store.markLocallyRead(store.notices().map { it.id })
    }

    // ---------------------------------------------------------------- 归档

    fun archivedIds(): Set<String> = store.archivedIds()

    /** 归档一条通知：同时视为已读，否则未读角标会一直挂着一条看不见的通知。 */
    fun archive(id: String) {
        store.setArchived(store.archivedIds() + id)
        store.markLocallyRead(listOf(id))
    }

    fun unarchive(id: String) {
        store.setArchived(store.archivedIds() - id)
    }

    /** 归档「全部已读」：把当前所有未读一次性收进归档，列表立刻清爽。 */
    fun archiveAllRead() {
        val read = store.localReadIds()
        val targets = store.notices()
            .filter { !it.serverUnread || it.id in read }
            .map { it.id }
        if (targets.isEmpty()) return
        store.setArchived(store.archivedIds() + targets)
    }

    suspend fun login(account: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val name = account.trim()
                if (name.isBlank() || password.isBlank()) {
                    throw IOException("请输入学习通账号和密码")
                }
                val switching = store.phone().isNotBlank() && store.phone() != name
                val previousCookies = cookieJar.dump()
                if (switching) cookieJar.clear()
                val result = api.login(name, password)
                if (!result.ok) {
                    // 换号失败时恢复旧账号的登录态，避免把原有会话一并清掉。
                    if (switching) {
                        cookieJar.load(previousCookies)
                        store.saveCookies(previousCookies)
                    }
                    throw IOException(result.message)
                }
                store.saveLogin(name, password, cookieJar.dump())
                store.setSessionExpired(false)
            }
        }
    }

    /**
     * @param deep 手动刷新：把所有课程的作业列表都扫一遍，提交状态才准；
     *             后台轮询走 false，只扫前几门，省时间也不容易触发风控。
     */
    suspend fun refresh(deep: Boolean = false): XuexitongRefresh = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!hasSession()) return@withLock XuexitongRefresh.NotConfigured
            try {
                val first = !store.baselineDone()
                // 首次多取一页建立较完整的历史；日常轮询只取第一页，降低风控与流量。
                val fetched = fetchWithRelogin(if (first) 2 else 1)
                val old = store.notices()
                val read = store.localReadIds()
                val merged = mergeNotices(fetched, old, read, first, store.archivedIds())
                store.saveNotices(merged.notices)
                // 作业的「提交状态」只信作业列表：通知正文常常只有倒计时，判断不出交没交。
                // 这一步失败不影响通知本身，所以单独包 runCatching。
                var workCount = 0
                var workFailed = false
                runCatching {
                    // 每门课最多 3 个请求、读超时 20s：一定要有上限，
                    // 否则课程多 + 弱网时会把「刷新」变成几分钟的等待。
                    val homework = api.fetchWorks(maxCourses = if (deep) 40 else 8)
                    val exams = api.fetchExams()
                    val tasks = api.fetchTasks(maxCourses = if (deep) 20 else 6)
                    val works = (homework + exams + tasks)
                        .distinctBy { "${it.kind}|${it.courseName}|${it.title}" }
                    workCount = works.size
                    if (works.isNotEmpty()) {
                        WorkStatusCache.merge(
                            homework.map { WorkEntry(it.title, it.submitted, it.statusText) },
                        )
                        store.saveWorkStatus(WorkStatusCache.snapshot())
                        // 整份作业列表都存下来：待办/考试都从它派生，不再依赖通知覆盖率
                        store.saveWorks(
                            works.sortedWith(
                                compareBy({ it.submitted }, { it.deadlineMillis ?: Long.MAX_VALUE }),
                            ),
                        )
                    }
                    com.fengkao.timetable.util.AppLog.i(
                        "Xuexitong",
                        "作业列表：${works.size} 条，已交 ${works.count { it.submitted }}，考试 ${works.count { it.kind == TaskKind.EXAM }}",
                    )
                }.onFailure {
                    workFailed = true
                    com.fengkao.timetable.util.AppLog.w("Xuexitong", "作业列表抓取失败：${it.message}")
                }
                store.setLastFetchAt(System.currentTimeMillis())
                if (fetched.isNotEmpty()) store.setBaselineDone()
                store.setSessionExpired(false)
                XuexitongRefresh.Success(
                    notices = merged.notices,
                    unreadCount = merged.unreadCount,
                    newUnread = merged.newUnread,
                    firstBaseline = first,
                    workCount = workCount,
                    workFailed = workFailed,
                )
            } catch (e: XuexitongSessionExpired) {
                store.setSessionExpired(true)
                XuexitongRefresh.NeedLogin(e.message ?: "学习通登录已失效，请重新登录")
            } catch (e: Exception) {
                XuexitongRefresh.Failure(e.message ?: "学习通通知抓取失败")
            }
        }
    }

    private fun fetchWithRelogin(pages: Int): List<XuexitongNotice> {
        return try {
            api.fetchNotices(maxPages = pages)
        } catch (first: XuexitongSessionExpired) {
            val phone = store.phone()
            val password = store.password() ?: throw first
            val result = api.login(phone, password)
            if (!result.ok) throw XuexitongSessionExpired("学习通登录已失效，请重新登录")
            store.saveCookies(cookieJar.dump())
            api.fetchNotices(maxPages = pages)
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        mutex.withLock {
            cookieJar.clear()
            store.clear()
        }
    }
}
