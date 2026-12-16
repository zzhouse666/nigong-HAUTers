package com.fengkao.timetable.data.xuexitong

import android.content.Context
import com.fengkao.timetable.data.local.Crypto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** 学习通账号、Cookie 与通知缓存；与教务、喝水、洗澡的凭据完全隔离。 */
class XuexitongStore(context: Context) {

    private val prefs = context.getSharedPreferences("xuexitong_account", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun phone(): String = prefs.getString(KEY_PHONE, "").orEmpty()

    fun password(): String? = prefs.getString(KEY_PASSWORD, null)
        ?.let { runCatching { Crypto.decrypt(it) }.getOrNull() }
        ?.takeIf { it.isNotBlank() }

    fun saveLogin(phone: String, password: String, cookiesJson: String) {
        val changed = phone() != phone
        val editor = prefs.edit()
            .putString(KEY_PHONE, phone)
            .putString(KEY_PASSWORD, runCatching { Crypto.encrypt(password) }.getOrDefault(""))
            .putString(KEY_COOKIES, runCatching { Crypto.encrypt(cookiesJson) }.getOrDefault(""))
            .putBoolean(KEY_SESSION_EXPIRED, false)
        if (changed) {
            editor.remove(KEY_NOTICES)
                .remove(KEY_LOCAL_READ)
                .remove(KEY_ARCHIVED)
                .remove(KEY_WORK_STATUS)
                .remove(KEY_WORKS)
                .remove(KEY_EXAMS_LEGACY)
                .remove(KEY_BASELINE_DONE)
                .remove(KEY_LAST_FETCH)
        }
        check(editor.commit()) { "学习通登录信息保存失败，请重试" }
    }

    fun cookies(): String = prefs.getString(KEY_COOKIES, null)
        ?.let { runCatching { Crypto.decrypt(it) }.getOrNull() }
        .orEmpty()

    fun saveCookies(cookiesJson: String) {
        prefs.edit()
            .putString(KEY_COOKIES, runCatching { Crypto.encrypt(cookiesJson) }.getOrDefault(""))
            .apply()
    }

    fun notices(): List<XuexitongNotice> = runCatching {
        json.decodeFromString(
            ListSerializer(XuexitongNotice.serializer()),
            prefs.getString(KEY_NOTICES, "[]").orEmpty(),
        )
    }.getOrDefault(emptyList())

    fun saveNotices(notices: List<XuexitongNotice>) {
        val encoded = runCatching {
            json.encodeToString(ListSerializer(XuexitongNotice.serializer()), notices.take(200))
        }.getOrDefault("[]")
        prefs.edit().putString(KEY_NOTICES, encoded).apply()
    }

    fun localReadIds(): Set<String> =
        prefs.getStringSet(KEY_LOCAL_READ, emptySet()).orEmpty().toSet()

    fun markLocallyRead(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val merged = localReadIds().toMutableSet().apply { addAll(ids) }
        // 不能按「当前还在缓存里的通知」裁剪：通知超过 200 条被截断后，
        // 老通知的已读记录会一起丢，下次又被当成新未读重复提醒。
        // 已读 id 是 36 字符的 uuid，量级很小，直接留全量即可。
        prefs.edit().putStringSet(KEY_LOCAL_READ, merged).apply()
    }

    /** 归档：不再出现在默认列表，但仍保留在「归档」筛选里可还原。 */
    fun archivedIds(): Set<String> = prefs.getStringSet(KEY_ARCHIVED, emptySet()).orEmpty().toSet()

    fun setArchived(ids: Collection<String>) {
        val known = notices().mapTo(mutableSetOf()) { it.id }
        val kept = ids.toSet().filterTo(mutableSetOf()) { it in known }
        prefs.edit().putStringSet(KEY_ARCHIVED, kept).apply()
    }

    /** 作业提交状态（标题归一化后的映射），进程重启后仍能判断「已提交」 */
    fun workStatus(): Map<String, Boolean> = runCatching {
        val raw = prefs.getString(KEY_WORK_STATUS, null) ?: return emptyMap()
        val obj = org.json.JSONObject(raw)
        buildMap {
            obj.keys().forEach { key -> put(key, obj.optBoolean(key, false)) }
        }
    }.getOrDefault(emptyMap())

    fun saveWorkStatus(map: Map<String, Boolean>) {
        if (map.isEmpty()) return
        val obj = org.json.JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_WORK_STATUS, obj.toString()).apply()
    }

    /**
     * 作业列表页抓到的全部作业 / 考试。
     *
     * 待办页现在以这份数据为准：通知只会覆盖「发了提醒的那几条」，
     * 没发通知的作业在通知里根本不存在，所以必须用作业列表当主数据源。
     */
    fun works(): List<WorkTask> = runCatching {
        val arr = org.json.JSONArray(prefs.getString(KEY_WORKS, "[]") ?: "[]")
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            WorkTask(
                title = o.optString("title"),
                courseName = o.optString("course"),
                kind = when (o.optString("kind")) {
                    "EXAM" -> TaskKind.EXAM
                    "TASK" -> TaskKind.TASK
                    else -> TaskKind.HOMEWORK
                },
                submitted = o.optBoolean("submitted", false),
                statusText = o.optString("status"),
                startText = o.optString("start"),
                deadlineMillis = o.optLong("deadline").takeIf { it > 0 },
                url = o.optString("url"),
            )
        }
    }.getOrDefault(emptyList())

    fun saveWorks(list: List<WorkTask>) {
        val arr = org.json.JSONArray()
        list.take(60).forEach { t ->
            arr.put(
                org.json.JSONObject().apply {
                    put("title", t.title)
                    put("course", t.courseName)
                    put("kind", t.kind.name)
                    put("submitted", t.submitted)
                    put("status", t.statusText)
                    put("start", t.startText)
                    put("deadline", t.deadlineMillis ?: 0L)
                    put("url", t.url)
                },
            )
        }
        prefs.edit().putString(KEY_WORKS, arr.toString()).apply()
    }

    fun baselineDone(): Boolean = prefs.getBoolean(KEY_BASELINE_DONE, false)

    fun setBaselineDone() {
        prefs.edit().putBoolean(KEY_BASELINE_DONE, true).apply()
    }

    fun lastFetchAt(): Long = prefs.getLong(KEY_LAST_FETCH, 0L)

    fun setLastFetchAt(value: Long) {
        prefs.edit().putLong(KEY_LAST_FETCH, value).apply()
    }

    fun notifyEnabled(): Boolean = prefs.getBoolean(KEY_NOTIFY_ENABLED, true)

    fun setNotifyEnabled(value: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFY_ENABLED, value).apply()
    }

    fun sessionExpired(): Boolean = prefs.getBoolean(KEY_SESSION_EXPIRED, false)

    fun setSessionExpired(value: Boolean) {
        prefs.edit().putBoolean(KEY_SESSION_EXPIRED, value).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val KEY_PHONE = "phone"
        const val KEY_PASSWORD = "password_enc"
        const val KEY_COOKIES = "cookies_enc"
        const val KEY_NOTICES = "notices_json"
        const val KEY_LOCAL_READ = "local_read"
        const val KEY_ARCHIVED = "archived_ids"
        const val KEY_WORK_STATUS = "work_status_json"
        const val KEY_WORKS = "works_json"
        /** 旧版本的考试缓存，升级后清掉 */
        const val KEY_EXAMS_LEGACY = "exams_json"
        const val KEY_BASELINE_DONE = "baseline_done"
        const val KEY_LAST_FETCH = "last_fetch_at"
        const val KEY_NOTIFY_ENABLED = "notify_enabled"
        const val KEY_SESSION_EXPIRED = "session_expired"
    }
}
