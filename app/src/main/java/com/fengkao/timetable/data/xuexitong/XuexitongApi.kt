package com.fengkao.timetable.data.xuexitong

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class XuexitongLoginResult(val ok: Boolean, val message: String)

class XuexitongSessionExpired(message: String = "学习通登录已失效，请重新登录") : IOException(message)

/**
 * 学习通（超星）只读接口：手机号/账号 + 密码登录，以及通知中心列表。
 *
 * 协议参考 DanMo661/Xuexitong-mcp（MIT）：登录走 passport2.chaoxing.com/fanyalogin，
 * 通知走 notice.chaoxing.com/pc/notice/getNoticeList，列表正文 content 即全文。
 */
class XuexitongApi(
    private val passportBase: String = "https://passport2.chaoxing.com",
    private val noticeBase: String = "https://notice.chaoxing.com",
    private val cookieJar: XuexitongCookieJar,
    client: OkHttpClient? = null,
) {

    private val http: OkHttpClient = (client ?: OkHttpClient())
        .newBuilder()
        .cookieJar(cookieJar)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun login(account: String, password: String): XuexitongLoginResult {
        val form = FormBody.Builder()
            .add("fid", "-1")
            .add("uname", XuexitongCrypto.encrypt(account))
            .add("password", XuexitongCrypto.encrypt(password))
            .add("refer", "https%3A%2F%2Fi.chaoxing.com")
            .add("t", "true")
            .add("forbidotherlogin", "0")
            .add("validate", "")
            .add("doubleFactorLogin", "0")
            .add("independentId", "0")
            .build()
        val request = Request.Builder()
            .url(passportBase.trimEnd('/') + "/fanyalogin")
            .header("User-Agent", USER_AGENT)
            .post(form)
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return XuexitongLoginResult(false, "登录服务暂时不可用（${response.code}）")
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return XuexitongLoginResult(
                    false,
                    if (body.trimStart().startsWith("<")) "学习通触发了安全验证，请稍后重试或先在官方 App 登录一次"
                    else "登录响应异常，请检查网络",
                )
            val ok = json.optBoolean("status", false)
            val message = json.optString("msg2").ifBlank {
                if (ok) "登录成功" else "账号或密码错误"
            }
            return XuexitongLoginResult(ok, message)
        }
    }

    /** 读取最近的通知（默认最多两页），列表已按服务端顺序倒序返回。 */
    fun fetchNotices(maxPages: Int = 2): List<XuexitongNotice> {
        val result = mutableListOf<XuexitongNotice>()
        var lastId = ""
        var page = 0
        while (page < maxPages.coerceAtLeast(1)) {
            val form = FormBody.Builder()
                .add("type", "0")
                .add("notice_type", "0")
                .add("lastValue", lastId)
                .add("sort", "0")
                .add("folderUUID", "")
                .add("kw", "")
                .add("startTime", "")
                .add("endTime", "")
                .add("gKw", "")
                .add("gName", "")
                .add("year", "")
                .add("tag", "")
                .add("fidsCode", "")
                .add("filterSenderPuids", "")
                .add("filterTags", "")
                .build()
            val request = Request.Builder()
                .url(noticeBase.trimEnd('/') + "/pc/notice/getNoticeList")
                .header("User-Agent", USER_AGENT)
                .header("Referer", "https://notice.chaoxing.com/pc/notice/myNotice")
                .post(form)
                .build()
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.request.url.host.contains("passport") ||
                    body.trimStart().startsWith("<")
                ) {
                    throw XuexitongSessionExpired()
                }
                if (!response.isSuccessful) throw IOException("通知服务暂时不可用（${response.code}）")
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: throw IOException("通知接口返回异常")
                if (!json.optBoolean("status", false)) {
                    val message = json.optString("msg")
                    if (message.contains("登录") || message.contains("失效") || message.contains("未授权")) {
                        throw XuexitongSessionExpired()
                    }
                    throw IOException(message.ifBlank { "通知接口返回失败" })
                }
                val notices = json.optJSONObject("notices") ?: JSONObject()
                val list = notices.optJSONArray("list") ?: JSONArray()
                for (i in 0 until list.length()) {
                    list.optJSONObject(i)?.let { result += parseNotice(it) }
                }
                val next = notices.optString("lastGetId")
                val lastPage = notices.optBoolean("lastPage", false)
                page++
                if (lastPage || next.isBlank() || next == lastId || list.length() == 0) {
                    lastId = ""
                    page = maxPages
                } else {
                    lastId = next
                }
            }
        }
        return result.distinctBy { it.id }
    }

    private fun parseNotice(item: JSONObject): XuexitongNotice {
        val title = NoticeFormat.stripHtml(text(item, "title"))
        val content = NoticeFormat.stripHtml(text(item, "content"))
        val sender = NoticeFormat.stripHtml(text(item, "createrName"))
        val timeText = text(item, "completeTime")
        val id = listOf("idCode", "uuid", "id", "noticeId", "noticeid", "notice_id", "noticeID")
            .map { text(item, it) }
            .firstOrNull { it.isNotBlank() }
            ?: hashOf("$title|$timeText|$sender")
        val attachment = parseAttachment(text(item, "attachment"))
        return XuexitongNotice(
            id = id,
            title = title,
            content = content,
            sender = sender,
            timeText = timeText,
            timeMillis = NoticeFormat.parseTime(timeText),
            serverUnread = isUnread(item),
            category = NoticeFormat.classify(title, content),
            deadline = NoticeFormat.extractDeadline(title, content),
            attachmentName = attachment?.name.orEmpty(),
            attachmentUrl = attachment?.url.orEmpty(),
            attachmentKind = attachment?.kind.orEmpty(),
            attachmentSize = attachment?.size.orEmpty(),
        )
    }

    private data class Attachment(
        val name: String,
        val url: String,
        val kind: String,
        val size: String,
    )

    private fun parseAttachment(raw: String): Attachment? {
        if (raw.isBlank() || raw == "[]" || raw == "null") return null
        val first = runCatching {
            when {
                raw.trimStart().startsWith("[") -> JSONArray(raw).optJSONObject(0)
                else -> JSONObject(raw)
            }
        }.getOrNull() ?: return null
        val web = first.optJSONObject("att_web")
        val disk = first.optJSONObject("att_clouddisk")
        return when {
            web != null -> Attachment(
                name = web.optString("title").ifBlank { web.optString("atypeName") },
                url = web.optString("url"),
                kind = web.optString("examOrWork").ifBlank { "work" },
                size = "",
            )
            disk != null -> Attachment(
                name = disk.optString("name"),
                url = disk.optString("downPath"),
                kind = "file",
                size = disk.optString("fileSize"),
            )
            else -> null
        }
    }

    private fun isUnread(item: JSONObject): Boolean {
        val value = item.opt("isread") ?: return true
        if (value == JSONObject.NULL) return true
        return when (value) {
            is Boolean -> !value
            is Number -> value.toInt() == 0
            is String -> value == "0" || value.equals("false", ignoreCase = true)
            else -> true
        }
    }

    private fun text(item: JSONObject, key: String): String {
        val value = item.opt(key) ?: return ""
        return if (value == JSONObject.NULL) "" else value.toString()
    }

    private fun hashOf(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }


    // ──────────────────────────────── 作业 / 考试（xuexibutong 链路）

    /**
     * 按 xuexibutong 的链路抓作业与考试。
     *
     * 关键点：作业接口的 `enc` 是服务端现签的，自己拼参数拿不到数据。
     * 正确做法是从课程门户页里抠出那条**已经带签名的** `/work/getAllWork?...` 路径，
     * 拼到 `/mooc-ans` 后面再请求；页面上每门课间隔 260ms，避免风控。
     *
     * 解析口径也照它来：`titTxt` 切块 → `inspectTask` / `selectWorkQuestionYiPiYue` 取标题与 workId
     * → `<strong>` 取状态、`开始时间/截止时间` 取时间 → 归类成「已交 / 未交」。
     */
    fun fetchWorks(maxCourses: Int = Int.MAX_VALUE): List<WorkTask> {
        // 先走「聚合页」：一次请求拿到全部课程的作业与考试（Edge / xuexibutong 都这么做）
        val aggregated = runCatching { aggregatedWorks() }.getOrElse {
            com.fengkao.timetable.util.AppLog.w("Xuexitong", "作业聚合页失败：${it.message}")
            emptyList()
        }
        if (aggregated.isNotEmpty()) {
            com.fengkao.timetable.util.AppLog.i("Xuexitong", "作业聚合页：${aggregated.size} 条")
            return aggregated
        }
        // 兜底：逐门课程门户页（老链路，慢但能覆盖个别学校）
        val courses = (coursesFromApi() + coursesFromPage())
            .distinctBy { it.courseId + "-" + it.clazzId }
        com.fengkao.timetable.util.AppLog.i("Xuexitong", "作业扫描：${courses.size} 门，本次 ${minOf(courses.size, maxCourses)} 门")
        if (courses.isEmpty()) return emptyList()

        val out = mutableListOf<WorkTask>()
        courses.take(maxCourses).forEachIndexed { index, course ->
            if (index > 0) runCatching { Thread.sleep(260) }
            runCatching {
                val got = worksViaPortal(course)
                out += got
                com.fengkao.timetable.util.AppLog.i(
                    "Xuexitong",
                    "  ${course.name.ifBlank { course.courseId }}：${got.size} 条" +
                        "（已交 ${got.count { it.submitted }}，考试 ${got.count { it.kind == TaskKind.EXAM }}）",
                )
            }.onFailure {
                com.fengkao.timetable.util.AppLog.w("Xuexitong", "  ${course.name} 作业扫描失败：${it.message}")
            }
        }
        return out
    }

    /** 考试聚合页（独立于作业页），一次拿到全部课程的考试任务 */
    fun fetchExams(): List<WorkTask> = runCatching { aggregatedExams() }.getOrElse {
        com.fengkao.timetable.util.AppLog.w("Xuexitong", "考试聚合页失败：${it.message}")
        emptyList()
    }

    /**
     * 课堂任务：逐门课程拉 activelist（插件里的「任务」页签同款接口）。
     *
     * 只保留「活动类任务」——随堂练习、问卷、讨论、选人、投票等；
     * 签到 / 签退（activeType 2 / 74）是即时行为，不算待办，直接丢掉。
     */
    fun fetchTasks(maxCourses: Int = 20): List<WorkTask> {
        val courses = (coursesFromApi() + coursesFromPage())
            .distinctBy { it.courseId + "-" + it.clazzId }
        if (courses.isEmpty()) return emptyList()
        val out = mutableListOf<WorkTask>()
        courses.take(maxCourses).forEachIndexed { index, course ->
            if (index > 0) runCatching { Thread.sleep(150) }
            runCatching {
                out += activitiesOfCourse(course)
            }.onFailure {
                com.fengkao.timetable.util.AppLog.w("Xuexitong", "  ${course.name} 任务抓取失败：${it.message}")
            }
        }
        com.fengkao.timetable.util.AppLog.i("Xuexitong", "课堂任务：${out.size} 条")
        return out
    }

    /** 活动类型：2/74 是签到/签退，不进待办 */
    private val taskTypes = setOf(4, 5, 11, 14, 23, 35, 42, 43, 50, 68, 82)

    private fun activitiesOfCourse(course: CourseRef): List<WorkTask> {
        val url = "https://mobilelearn.chaoxing.com/v2/apis/active/student/activelist" +
            "?fid=405&courseId=${course.courseId}&classId=${course.clazzId}&showNotStartedActive=0"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://mobilelearn.chaoxing.com/page/active/stuActiveList")
            .header("Accept", "application/json, text/plain, */*")
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        val body = http.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (res.request.url.host.contains("passport") ||
                (text.contains("用户登录") && text.contains("手机号"))
            ) {
                throw XuexitongSessionExpired()
            }
            if (!res.isSuccessful) return emptyList()
            text
        }
        val json = runCatching { org.json.JSONObject(body) }.getOrNull() ?: return emptyList()
        if (json.optInt("result") != 1) return emptyList()
        val list = json.optJSONObject("data")?.optJSONArray("activeList") ?: return emptyList()
        val now = System.currentTimeMillis()
        val out = mutableListOf<WorkTask>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val type = o.optInt("activeType", o.optInt("type", 0))
            if (type !in taskTypes) continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            val label = taskLabel(type)
            val title = o.optString("nameOne").trim().ifBlank { label }
            val logo = o.optString("logo")
            val status = o.optInt("status", 0)
            val expired = logo.contains("_gray.png") || status == 2
            if (expired) continue
            val end = o.optLong("endTime", 0L)
            val deadline = end.takeIf { it > now }
            out += WorkTask(
                title = title,
                courseName = course.name,
                kind = TaskKind.TASK,
                submitted = false,
                statusText = label,
                startText = "",
                deadlineMillis = deadline,
                url = taskUrl(type, id, course),
            )
        }
        return out
    }

    private fun taskLabel(type: Int): String = when (type) {
        4 -> "抢答"; 5, 50 -> "主题讨论"; 11 -> "选人"; 14 -> "问卷"
        23 -> "评分"; 35 -> "分组任务"; 42 -> "随堂练习"; 43 -> "投票"; 68 -> "互动练习"
        82 -> "分组讨论"; else -> "任务"
    }

    private fun taskUrl(type: Int, activeId: String, course: CourseRef): String {
        val q = "courseId=${course.courseId}&classId=${course.clazzId}&activeId=$activeId&fid=405&timetable=0"
        val base = when (type) {
            4 -> "https://mobilelearn.chaoxing.com/page/answer/stuAnswer"
            11 -> "https://mobilelearn.chaoxing.com/page/selectperson/stuSelectPerson"
            14 -> "https://mobilelearn.chaoxing.com/page/quiz/stu/answerQuestion"
            23 -> "https://mobilelearn.chaoxing.com/page/score/stuScoreAnswer"
            42 -> "https://mobilelearn.chaoxing.com/page/interactivepractice/stu/answerQu"
            43 -> "https://mobilelearn.chaoxing.com/page/qvote/stu/answerQvote"
            else -> "https://mobilelearn.chaoxing.com/page/active/stuActiveList"
        }
        // 讨论类没有独立答题页，回课程活动列表让用户自己点
        return if (!base.endsWith("stuActiveList")) "$base?$q"
        else "https://mobilelearn.chaoxing.com/page/active/stuActiveList" +
            "?courseid=${course.courseId}&clazzid=${course.clazzId}&fid=405&ut=s"
    }

    /** 兼容旧调用：只要「标题 → 是否已交」 */
    fun fetchWorkStatus(maxCourses: Int = Int.MAX_VALUE): List<WorkEntry> =
        fetchWorks(maxCourses).map { WorkEntry(it.title, it.submitted, it.statusText) }

    private data class CourseRef(
        val courseId: String,
        val clazzId: String,
        val cpi: String,
        val name: String = "",
    )

    /** 频道接口：一次拿到全部课程，最省请求 */
    private fun coursesFromApi(): List<CourseRef> {
        val body = runCatching {
            getText("https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1")
        }.getOrNull().orEmpty()
        if (body.isBlank()) return emptyList()
        val json = runCatching { JSONObject(body.trimStart('@')) }.getOrNull() ?: return emptyList()
        val list = json.optJSONArray("channelList") ?: return emptyList()
        val out = mutableListOf<CourseRef>()
        for (i in 0 until list.length()) {
            val content = list.optJSONObject(i)?.optJSONObject("content") ?: continue
            val classId = content.optString("id")
            val cpi = content.optString("cpi")
            if (classId.isBlank()) continue
            // course.data 可能是多项，只取第一项会漏课
            val data = content.optJSONObject("course")?.optJSONArray("data") ?: continue
            for (j in 0 until data.length()) {
                val c = data.optJSONObject(j) ?: continue
                val courseId = c.optString("id")
                if (courseId.isBlank()) continue
                out += CourseRef(courseId, classId, cpi, c.optString("name"))
            }
        }
        return out
    }

    /** 课程页补充：频道接口偶尔漏掉新加入的课（xuexibutong 也走 /visit/courses） */
    private fun coursesFromPage(): List<CourseRef> {
        val html = runCatching {
            getText("https://mooc1.chaoxing.com/visit/courses")
        }.getOrNull().orEmpty()
        if (html.isBlank()) return emptyList()
        val out = mutableListOf<CourseRef>()
        Regex("""stucoursemiddle\?([^"'<>]+)""").findAll(html).forEach { m ->
            val q = m.groupValues[1].replace("&amp;", "&")
            val courseId = param(q, "courseid", "courseId")
            val clazzId = param(q, "clazzid", "clazzId")
            if (courseId.isNotBlank() && clazzId.isNotBlank()) {
                out += CourseRef(courseId, clazzId, param(q, "cpi"))
            }
        }
        return out
    }

    private fun param(query: String, vararg names: String): String {
        names.forEach { name ->
            val m = Regex("""(?:^|&)${Regex.escape(name)}=([^&]*)""").find(query)
            if (m != null && m.groupValues[1].isNotBlank()) return m.groupValues[1]
        }
        return ""
    }

    private fun worksViaPortal(course: CourseRef): List<WorkTask> {
        val portalUrl = "https://mooc1.chaoxing.com/visit/stucoursemiddle" +
            "?courseid=${course.courseId}&clazzid=${course.clazzId}&vc=1&cpi=${course.cpi}"
        val portal = getText(portalUrl)
        val exams = parsePortalExams(portal, course.name)
        val path = workLinkRe.find(portal)?.groupValues?.get(1)?.replace("&amp;", "&")
        if (path == null) {
            // 学校这套是 mooc2 版：门户页里没有 getAllWork 链接，退回 mooc2 的作业列表接口。
            // 两条链路互不完全兼容，所以先试新的，再兜底老的。
            com.fengkao.timetable.util.AppLog.w("Xuexitong", "  ${course.name}：无 getAllWork 链接，走 mooc2 兜底")
            return legacyWorksOfCourse(course) + exams
        }
        // 门户页给的路径可能自带 start/size，重复参数服务端只认第一个，先剥掉再补
        val cleanPath = path
            .replace(Regex("[?&]start=\\d+"), "")
            .replace(Regex("[?&]size=\\d+"), "")
        val listUrl = "https://mooc1.chaoxing.com/mooc-ans" + cleanPath + "&start=0&size=100"
        val html = getText(listUrl)
        val works = parseWorkTasks(html, course.name).toMutableList()
        if (works.isEmpty()) {
            // 新版页面解析不到 titTxt 时也回退，避免整门课丢掉
            com.fengkao.timetable.util.AppLog.w("Xuexitong", "  ${course.name}：getAllWork 页面解析为空，回退 mooc2")
            works += legacyWorksOfCourse(course)
        }
        // 考试不一定出现在作业列表里：门户页上的考试入口也收进来（没有截止时间）
        works += exams
        return works
    }

    private val workLinkRe = Regex("""(/work/getAllWork\?[^'"\s]+)""")
    private val inspectRe = Regex(
        """class="inspectTask"[^>]*?data="(\d+)"[^>]*?data2="(\d+)"[^>]*?data3="(\d+)"[^>]*?title="([^"]+)""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val yiPiYueRe = Regex(
        """selectWorkQuestionYiPiYue\?[^"]*workId=(\d+)&workAnswerId=(\d+)[^"]*"[^>]*title="([^"]+)""",
    )
    private val strongRe = Regex("""<strong>\s*([^<]+?)\s*</strong>""")
    private val endRe = Regex("""截止时间：</span>([^<]+)""")
    private val startRe = Regex("""开始时间：</span>([^<]+)""")
    private val encRe = Regex("""enc=([0-9a-fA-F]{32})""")

    private fun parseWorkTasks(html: String, courseName: String): List<WorkTask> {
        if (html.isBlank() || !html.contains("titTxt")) return emptyList()
        val out = mutableListOf<WorkTask>()
        val blocks = html.split("<div class=\"titTxt\"")
        for (i in 1 until blocks.size) {
            val blk = blocks[i]
            var workId = ""
            var title = ""
            inspectRe.find(blk)?.let {
                workId = it.groupValues[1]
                title = it.groupValues[4]
            }
            if (workId.isBlank() || title.isBlank()) {
                yiPiYueRe.find(blk)?.let {
                    workId = it.groupValues[1]
                    title = it.groupValues[3]
                }
            }
            title = cleanText(title)
            if (workId.isBlank() || title.isBlank()) continue
            if (title.contains("分组任务") || title.contains("PBL")) continue

            val status = strongRe.find(blk)?.groupValues?.get(1)?.let(::cleanText).orEmpty()
            val start = startRe.find(blk)?.groupValues?.get(1)?.let(::cleanText).orEmpty()
            val end = endRe.find(blk)?.groupValues?.get(1)?.let(::cleanText).orEmpty()
            val enc = encRe.find(blk)?.groupValues?.get(1).orEmpty()
            val url = "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew" +
                "?courseId=&workId=$workId" + if (enc.isBlank()) "" else "&enc=$enc"

            out += WorkTask(
                title = title,
                courseName = courseName,
                kind = if (isExamTitle(title)) TaskKind.EXAM else TaskKind.HOMEWORK,
                submitted = classifySubmitted(status),
                statusText = status,
                startText = start,
                deadlineMillis = parseWorkTime(end),
                url = url,
            )
        }
        return out
    }

    /** 门户页里含 exam 的链接（xuexibutong 的口径：文本要像考试，最多 5 条） */
    private fun parsePortalExams(portal: String, courseName: String): List<WorkTask> {
        val re = Regex("href=\"([^\"]*exam[^\"]*)\"[^>]*>([^<]{2,60})<")
        val keys = listOf("考试", "测验", "期中", "期末", "测试")
        return re.findAll(portal).mapNotNull { m ->
            val href = m.groupValues[1].replace("&amp;", "&")
            val text = cleanText(m.groupValues[2])
            if (href.contains("/work/")) return@mapNotNull null
            if (keys.none { text.contains(it) }) return@mapNotNull null
            WorkTask(
                title = text,
                courseName = courseName,
                kind = TaskKind.EXAM,
                submitted = false,
                statusText = "",
                url = if (href.startsWith("http")) href else "https://mooc1.chaoxing.com$href",
            )
        }.distinctBy { it.title }.take(5).toList()
    }

    private fun isExamTitle(title: String): Boolean {
        val keys = listOf("考试", "测验", "期中", "期末", "测试", "补考", "随堂测")
        return keys.any { title.contains(it) }
    }

    /** 先判「已提交/待批阅」，再判「已批阅/已完成」——顺序和 xuexibutong 一致 */
    private fun classifySubmitted(status: String): Boolean {
        val s = status.trim()
        if (s.contains("待批") || s.contains("已提交") || s.contains("已上交")) return true
        if (s.contains("已批") || s.contains("已完成")) return true
        return false
    }

    /** 「2026-11-25 23:59」「11-25 23:59」都认；没有年份时按今年/明年推 */
    private fun parseWorkTime(text: String): Long? {
        val raw = text.trim().replace("　", " ")
        if (raw.isBlank()) return null
        val zone = java.time.ZoneId.of("Asia/Shanghai")
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
            "MM-dd HH:mm", "MM-dd",
        )
        for (p in patterns) {
            runCatching {
                val fmt = java.time.format.DateTimeFormatter.ofPattern(p, java.util.Locale.CHINA)
                var date = java.time.LocalDateTime.parse(raw, fmt)
                if (p.startsWith("MM")) {
                    val now = java.time.LocalDateTime.now(zone)
                    date = date.withYear(now.year)
                    if (date.isBefore(now.minusMonths(6))) date = date.plusYears(1)
                }
                return date.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return null
    }

    private fun cleanText(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("""\s+"""), " ")
        .trim()

    // ──────────────────────────────── 作业 / 考试聚合页（插件同款）

    /**
     * 作业聚合页：`mooc1-api/work/stu-work`。
     *
     * 页面里每个 `<li data="...">` 就是一条作业，一条请求覆盖所有课程，
     * 不依赖通知、也不需要逐门课算 enc，所以不会「识别不全」。
     */
    private fun aggregatedWorks(): List<WorkTask> {
        val html = getText("https://mooc1-api.chaoxing.com/work/stu-work")
        if (!html.contains("taskrefId") && !html.contains("workRelationId")) return emptyList()
        val doc = org.jsoup.Jsoup.parse(html)
        return doc.select("li[data]").mapNotNull { li ->
            val data = li.attr("data")
            if (!data.contains("taskrefId") && !data.contains("workRelationId")) return@mapNotNull null
            val title = li.selectFirst("p[aria-hidden=true]")?.text()?.trim().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            val status = li.selectFirst(".status")?.text()?.trim().orEmpty()
            val course = li.select("span").firstOrNull { it.text().contains("《") }
                ?.text()?.trim()?.trim('《', '》').orEmpty()
            val remainText = li.selectFirst(".fr")?.text()?.trim().orEmpty()
            val expired = li.selectFirst("img")?.attr("src")?.contains("task-work-gray") == true
            WorkTask(
                title = cleanText(title),
                courseName = course,
                kind = if (isExamTitle(title)) TaskKind.EXAM else TaskKind.HOMEWORK,
                submitted = !isPendingStatus(status),
                statusText = status,
                startText = remainText,
                deadlineMillis = remainTextToDeadline(remainText),
                // 聚合页给的是「作业卡片」页，页内那个「继续答题」按钮走的是学习通 App 的桥接，
                // 在 WebView 里点不动。这里直接用卡片链接里的参数拼出真正的答题页，跳过中间页。
                url = answerUrlOf(data) ?: absoluteWorkUrl(data),
            ).takeUnless { expired && it.deadlineMillis == null }
        }
    }

    /**
     * 考试聚合页：`mooc1-api/exam-ans/exam/phone/examcode`。
     * 结构同作业页，只是状态/时间在 .ks_state / dd / .ks_text[aria-label] 里。
     */
    private fun aggregatedExams(): List<WorkTask> {
        val html = runCatching {
            getText("https://mooc1-api.chaoxing.com/exam-ans/exam/phone/examcode")
        }.getOrNull().orEmpty()
        if (!html.contains("task-exam")) return emptyList()
        val doc = org.jsoup.Jsoup.parse(html)
        return doc.select("li[data]").mapNotNull { li ->
            val data = li.attr("data")
            if (!data.contains("task-exam")) return@mapNotNull null
            val title = li.selectFirst("dt")?.text()?.trim()
                ?: li.attr("title").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val status = li.selectFirst(".ks_state")?.text()?.trim().orEmpty()
            // 考试聚合页会把往年、已交卷的考试也列出来：过期图标 / 已完成状态一律跳过
            val expired = li.selectFirst("img")?.attr("src")?.contains("ks_02") == true
            if (expired) return@mapNotNull null
            if (Regex("已完成|已结束|已批阅|已交卷|已提交|已过期|待批阅|待批改|待阅卷|待互评|待评分").containsMatchIn(status)) {
                return@mapNotNull null
            }
            val remainText = li.selectFirst("dd")?.text()?.trim().orEmpty().ifBlank {
                Regex("剩余时间[:：]\\s*([^;；]*)")
                    .find(li.selectFirst(".ks_text")?.attr("aria-label").orEmpty())
                    ?.groupValues?.get(1)?.trim().orEmpty()
            }
            val deadline = remainTextToDeadline(remainText)
            // 没有截止时间又没有「待考」状态的多半是历史条目，不进列表
            if (deadline == null && !isPendingStatus(status)) return@mapNotNull null
            WorkTask(
                title = cleanText(title),
                courseName = "",
                kind = TaskKind.EXAM,
                submitted = false,
                statusText = status,
                startText = remainText,
                deadlineMillis = deadline,
                url = absoluteWorkUrl(data),
            )
        }
    }

    /** 未提交 / 未交 / 待完成 / 进行中 才算「还没交」；其余（含空）按已交处理 */
    private fun isPendingStatus(status: String): Boolean =
        Regex("未提交|未交|待完成|进行中|未开始").containsMatchIn(status)

    /** 「剩余时间：2 天 3 小时」→ 从现在起算的截止时间；「已截止」→ 现在 */
    private fun remainTextToDeadline(text: String): Long? {
        if (text.isBlank()) return null
        if (Regex("已截止|已结束|已过期|已失效|已关闭").containsMatchIn(text)) {
            return System.currentTimeMillis()
        }
        val units = mapOf("天" to 86_400_000L, "小时" to 3_600_000L, "时" to 3_600_000L,
            "分钟" to 60_000L, "分" to 60_000L, "秒" to 1_000L)
        val re = Regex("(\\d+(?:\\.\\d+)?)\\s*(天|小时|时|分钟|分|秒)")
        var total = 0.0
        var found = false
        re.findAll(text).forEach { m ->
            found = true
            total += (m.groupValues[1].toDoubleOrNull() ?: 0.0) * (units[m.groupValues[2]] ?: 0L)
        }
        return if (found) System.currentTimeMillis() + total.toLong() else null
    }

    /**
     * 从 `data` 里抽 courseId / classId / workId(+enc) 拼答题页。
     *
     * 学习通网页版的「继续答题」是 JS 桥接调用，WebView 里点不动；
     * 换成 doHomeWorkNew 直链后，打开就是答题界面本身。
     */
    private fun answerUrlOf(data: String): String? {
        val query = data.substringAfter("?", "").ifBlank { return null }
        val q = query.split("&").mapNotNull { pair ->
            val k = pair.substringBefore("=", "")
            val v = pair.substringAfter("=", "")
            if (k.isBlank() || v.isBlank()) null else k to v
        }.toMap()
        val courseId = q["courseId"] ?: q["courseid"] ?: return null
        val classId = q["classId"] ?: q["clazzId"] ?: q["clazzid"] ?: return null
        val workId = q["workId"] ?: q["taskrefId"] ?: q["workRelationId"] ?: return null
        val enc = q["enc"].orEmpty()
        return "https://mooc1.chaoxing.com/mooc-ans/work/doHomeWorkNew" +
            "?courseId=$courseId&classId=$classId&workId=$workId" +
            (if (enc.isBlank()) "" else "&enc=$enc")
    }

    private fun absoluteWorkUrl(data: String): String = when {
        data.startsWith("http") -> data
        data.startsWith("/") -> "https://mooc1-api.chaoxing.com" + data
        else -> "https://mooc1-api.chaoxing.com/" + data
    }

    // ──────────────────────────────── mooc2 兜底链路（老实现，保留）

    private fun legacyWorksOfCourse(course: CourseRef): List<WorkTask> {
        val tokens = tokensOf(course) ?: return emptyList()
        val first = workListHtml(course, tokens, 1)
        val out = parseWorks(first).toMutableList()
        val pages = totalPages(first)
        for (p in 2..minOf(pages, 3)) {
            runCatching { out += parseWorks(workListHtml(course, tokens, p)) }
        }
        return out.map { it.copy(courseName = course.name) }
    }

    private fun tokensOf(course: CourseRef): Pair<String, String>? {
        val urls = listOf(
            "https://mooc1.chaoxing.com/visit/stucoursemiddle" +
                "?courseid=${course.courseId}&clazzid=${course.clazzId}&vc=1&cpi=${course.cpi}&ismooc2=1&v=2",
            "https://mooc2-ans.chaoxing.com/mooc2-ans/mycourse/stu" +
                "?courseid=${course.courseId}&clazzid=${course.clazzId}&cpi=${course.cpi}&vc=1",
        )
        for (url in urls) {
            val page = runCatching { getPage(url) }.getOrNull() ?: continue
            val html = page.body
            if (html.isBlank()) continue
            val workEnc = encPatterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1) }
                ?: Regex("[?&]enc=([a-f0-9]{32})").find(page.url)?.groupValues?.get(1)
            if (workEnc.isNullOrBlank()) continue
            val stuenc = Regex("[?&]stuenc=([a-f0-9]{32})").find(html)?.groupValues?.get(1)
                ?: Regex("[?&]stuenc=([a-f0-9]{32})").find(page.url)?.groupValues?.get(1).orEmpty()
            return workEnc to stuenc
        }
        return null
    }

    private val encPatterns = listOf(
        Regex("(?i)id=[\"']workEnc[\"'][^>]{0,80}value=[\"']([a-f0-9]{32})[\"']"),
        Regex("(?i)value=[\"']([a-f0-9]{32})[\"'][^>]{0,80}id=[\"']workEnc[\"']"),
        Regex("(?i)workEnc[\"']?\\s*[:=]\\s*[\"']?([a-f0-9]{32})"),
        Regex("(?i)name=[\"']enc[\"'][^>]{0,60}value=[\"']([a-f0-9]{32})[\"']"),
    )

    private fun workListHtml(course: CourseRef, tokens: Pair<String, String>, page: Int): String =
        getText(
            "https://mooc1.chaoxing.com/mooc-ans/mooc2/work/list" +
                "?courseId=${course.courseId}&classId=${course.clazzId}&cpi=${course.cpi}" +
                "&ut=s&enc=${tokens.first}&t=${System.currentTimeMillis()}" +
                (if (tokens.second.isNotBlank()) "&stuenc=${tokens.second}" else "") +
                "&isdisplaytable=2&pageNum=$page",
        )

    private fun totalPages(html: String): Int {
        val nums = Regex("pageNum=(\\d+)").findAll(html).mapNotNull { it.groupValues[1].toIntOrNull() }
        val liNums = Regex("<li[^>]*>\\s*(\\d{1,2})\\s*</li>").findAll(html)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
        return (nums + liNums).maxOrNull() ?: 1
    }

    private fun parseWorks(html: String): List<WorkTask> {
        if (html.isBlank()) return emptyList()
        val out = mutableListOf<WorkTask>()
        val item = Regex("<li[^>]*data=\"([^\"]*)\"[^>]*>(.*?)</li>", RegexOption.DOT_MATCHES_ALL)
        for (m in item.findAll(html)) {
            val block = m.groupValues[2]
            val status = Regex("class=\"[^\"]*status[^\"]*\"[^>]*>([^<]*)<")
                .find(block)?.groupValues?.get(1)?.trim().orEmpty()
            if (status.isBlank()) continue
            val title = Regex("class=\"[^\"]*overHidden2[^\"]*\"[^>]*>([^<]*)<")
                .find(block)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
                ?: Regex("<p[^>]*>([^<]{2,80})</p>")
                    .find(block)?.groupValues?.get(1)?.trim().orEmpty()
            if (title.isBlank()) continue
            out += WorkTask(
                title = cleanText(title),
                courseName = "",
                kind = if (isExamTitle(title)) TaskKind.EXAM else TaskKind.HOMEWORK,
                submitted = classifySubmitted(status),
                statusText = status,
            )
        }
        return out
    }

    private data class Page(val url: String, val body: String)

    private fun getPage(url: String): Page {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://mooc1.chaoxing.com/")
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()
        return http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.request.url.host.contains("passport") ||
                (body.contains("用户登录") && body.contains("手机号"))
            ) {
                throw XuexitongSessionExpired()
            }
            if (!response.isSuccessful) throw IOException("请求返回 ${response.code}")
            Page(response.request.url.toString(), body)
        }
    }

    private fun getText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://mooc1.chaoxing.com/")
            .header("Accept", "text/html,application/json,application/xhtml+xml")
            .get()
            .build()
        return http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.request.url.host.contains("passport") ||
                (body.contains("用户登录") && body.contains("手机号"))
            ) {
                throw XuexitongSessionExpired()
            }
            if (!response.isSuccessful) throw IOException("请求返回 ${response.code}")
            body
        }
    }

    private fun postForm(url: String): String {
        val form = FormBody.Builder()
            .add("courseType", "1")
            .add("courseFolderId", "0")
            .add("baseEducation", "0")
            .add("superstarClass", "0")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://mooc1.chaoxing.com/")
            .post(form)
            .build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("课程页返回 ${response.code}")
            response.body?.string().orEmpty()
        }
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/118.0.0.0 Mobile Safari/537.36"
    }
}
