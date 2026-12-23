package com.fengkao.timetable.data

import android.content.Context
import com.chaquo.python.PyException
import com.fengkao.timetable.data.local.Crypto
import com.fengkao.timetable.data.local.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 教务只读查询仓库：复用课表同步的登录会话，通过 PythonBridge 调用 schedule_bridge 里的查询函数。
 *
 * 查询范围：学籍信息、成绩、考试安排、教务消息、空闲教室。全部是读取，不向教务系统写入任何数据。
 * Python 侧统一返回 JSON 字符串，这里只负责取回并解析。
 */
class AcademicRepository(
    private val context: Context,
    private val settings: SettingsStore,
) {
    /** 未绑定账号 / 本地密码不可用时抛出，界面直接展示原因 */
    class NotReady(message: String) : IllegalStateException(message)

    private suspend fun call(function: String, vararg extra: Any): String = withContext(Dispatchers.IO) {
        val s = settings.first()
        if (s.account.isBlank()) throw NotReady("尚未绑定教务账号，请先登录")
        // 同课表同步：没有密码时靠磁盘会话；两边都没有 Python 会抛「登录已失效」
        val password = runCatching { Crypto.decrypt(s.passwordEnc) }.getOrNull().orEmpty()
        val bridge = PythonBridge.bridge(context)
        val args = arrayOf(s.account, password, *extra)
        val app = context.applicationContext as? com.fengkao.timetable.TimetableApp

        suspend fun runOnce(): String = PythonBridge.mutex.withLock {
            try {
                bridge.callAttr(function, *args).toJava(String::class.java)
            } catch (e: PyException) {
                val raw = e.message.orEmpty()
                throw IllegalStateException(raw.substringAfter(": ", raw).ifBlank { "教务查询失败" })
            }
        }

        try {
            runOnce()
        } catch (firstErr: IllegalStateException) {
            val webVpn = app?.container?.webVpn
            if (webVpn != null && looksLikeNetworkOrVpnBlock(firstErr.message)) {
                val ticket = webVpn.ensureTicket(s.account).getOrNull()
                if (!ticket.isNullOrBlank()) {
                    PythonBridge.mutex.withLock {
                        runCatching { bridge.callAttr("set_webvpn_ticket", ticket) }
                        runCatching { bridge.callAttr("invalidate_user", s.account) }
                    }
                    return@withContext runOnce()
                }
            }
            throw firstErr
        }
    }

    private fun looksLikeNetworkOrVpnBlock(msg: String?): Boolean {
        val m = msg.orEmpty().lowercase()
        return listOf(
            "timeout", "timed out", "connection", "resolve", "max retries",
            "网络", "超时", "连接", "vpn", "权限", "无法访问", "unreachable",
        ).any { m.contains(it) }
    }

    /** 学籍信息（仅学业身份字段，隐私内容 Python 侧不会返回） */
    suspend fun profile(): JSONObject = JSONObject(call("fetch_profile"))

    suspend fun scores(xnm: Int, term: Int): JSONObject = JSONObject(call("fetch_scores", xnm, term))

    suspend fun exams(xnm: Int, term: Int): JSONObject = JSONObject(call("fetch_exams", xnm, term))

    suspend fun messages(): JSONObject = JSONObject(call("fetch_messages"))

    suspend fun emptyRooms(
        xnm: Int,
        term: Int,
        campusId: String,
        week: Int,
        weekday: Int,
        sectionsMask: Int,
    ): JSONObject = JSONObject(
        call("fetch_empty_rooms", xnm, term, campusId, week, weekday, sectionsMask),
    )

    suspend fun selectionList(xnm: Int, term: Int, keyword: String = ""): JSONObject =
        JSONObject(call("fetch_course_selection_list", xnm, term, keyword))

    suspend fun selectedCourses(xnm: Int, term: Int): JSONObject =
        JSONObject(call("fetch_selected_courses", xnm, term))

    suspend fun selectCourse(
        jxbId: String,
        kchId: String,
        xkkzId: String = "",
        xnm: Int = 0,
        term: Int = 0,
    ): JSONObject = JSONObject(call("submit_course_select", jxbId, kchId, xkkzId, xnm, term))

    suspend fun dropCourse(
        jxbId: String,
        kchId: String,
        xkkzId: String = "",
        doJxbId: String = "",
        xnm: Int = 0,
        term: Int = 0,
    ): JSONObject = JSONObject(call("submit_course_drop", jxbId, kchId, xkkzId, doJxbId, xnm, term))

}
