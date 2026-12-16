package com.fengkao.timetable.data.xuexitong

/**
 * 作业提交状态缓存。
 *
 * 来源是学习通的作业列表页（mooc1 的 .status），比从通知正文猜要准得多：
 * 通知里常常只写「还有 2 小时结束」，根本没提交没交。
 *
 * 标题做归一化后再匹配，因为同一份作业在通知里叫「第三章作业」、
 * 在作业列表里叫「第三章作业（含附加题）」，只差一点后缀。
 */
object WorkStatusCache {

    @Volatile
    private var table: Map<String, Boolean> = emptyMap()

    @Volatile
    var updatedAt: Long = 0L
        private set

    /**
     * 合并一批作业状态。
     *
     * 必须合并而不是整表替换：抓取可能只覆盖部分课程（第一次跑就失败、课程多、
     * 中途网络断了），整表替换会把没抓到的课程状态清空，界面上又退回「不知道」。
     */
    fun merge(entries: List<WorkEntry>) {
        if (entries.isEmpty()) return
        val map = HashMap<String, Boolean>(table.size + entries.size * 2)
        map.putAll(table)
        entries.forEach { e ->
            val key = normalize(e.title)
            if (key.isNotBlank()) map[key] = e.submitted
        }
        table = map
        updatedAt = System.currentTimeMillis()
    }

    fun current(): Map<String, Boolean> = table

    /** 落盘用：标题 → 是否已提交 */
    fun snapshot(): Map<String, Boolean> = table

    /** 启动时恢复上次的作业状态，避免刚打开 App 时全部退回「未知」 */
    fun load(saved: Map<String, Boolean>) {
        if (saved.isEmpty()) return
        table = HashMap(saved)
    }

    /** 是否拿到过作业列表；没拿到时不能拿它当「未提交」的依据 */
    fun ready(): Boolean = table.isNotEmpty()

    /**
     * 在缓存里找这份作业的状态。先精确匹配，再退到互相包含
     * （通知标题可能带课程前缀或书名号）。
     */
    fun lookup(title: String): Boolean? {
        val key = normalize(title)
        if (key.isBlank()) return null
        table[key]?.let { return it }
        if (key.length < 4) return null
        var best: Boolean? = null
        var bestLen = 0
        table.forEach { (k, v) ->
            if (k.length >= 4 && (k.contains(key) || key.contains(k)) && k.length > bestLen) {
                best = v
                bestLen = k.length
            }
        }
        return best
    }

    fun normalize(title: String): String = title
        .replace("《", "")
        .replace("》", "")
        .replace(Regex("""\s+"""), "")
        .replace(Regex("""[（(][^）)]{0,20}[）)]$"""), "")
        .lowercase()
}

/**
 * 学习通里的一条作业 / 考试（来自作业列表页，不是通知）。
 *
 * 字段照 xuexibutong（lmy18837613075/xuexibutong）的解析口径来：
 * 标题、状态文案、开始/截止时间、答题页链接，状态归一到「已交 / 未交」两档。
 */
data class WorkTask(
    val title: String,
    val courseName: String,
    val kind: TaskKind,
    val submitted: Boolean,
    val statusText: String,
    val startText: String = "",
    val deadlineMillis: Long? = null,
    val url: String = "",
)

/** 作业列表页里的一条记录 */
data class WorkEntry(
    val title: String,
    /** 是否已提交（待批阅 / 待互评 / 已完成 都算已交） */
    val submitted: Boolean,
    /** 原始状态文本，便于排查 */
    val statusText: String,
)
