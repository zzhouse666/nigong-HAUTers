package com.fengkao.timetable.ui.academic

import org.json.JSONObject

/** 学籍信息：按教务页面的展示顺序排列的 (标题, 值) */
data class EduProfile(val fields: List<Pair<String, String>>) {
    fun valueOf(label: String): String = fields.firstOrNull { it.first == label }?.second.orEmpty()

    companion object {
        fun fromJson(raw: JSONObject): EduProfile {
            val arr = raw.optJSONArray("fields") ?: return EduProfile(emptyList())
            return EduProfile(buildList {
                for (i in 0 until arr.length()) {
                    val pair = arr.optJSONArray(i) ?: continue
                    val label = pair.optString(0)
                    val value = pair.optString(1)
                    if (label.isNotBlank() && value.isNotBlank()) add(label to value)
                }
            })
        }
    }
}

data class ScoreItem(
    val course: String,
    val code: String,
    val nature: String,
    val teacher: String,
    val className: String,
    val method: String,
    val examNature: String,
    /** 教务原始成绩：可能是数字，也可能是「良好」「缓考」这类文字 */
    val score: String,
    /** 数字成绩；等级制或非数字时为 null */
    val scoreNumeric: Double?,
    val credit: Double?,
    val point: Double?,
    val note: String,
)

data class ScoreSummary(
    val count: Int,
    val creditTotal: Double,
    val avgScore: Double?,
    val avgPoint: Double?,
)

data class ScoreReport(
    val label: String,
    val items: List<ScoreItem>,
    val summary: ScoreSummary,
) {
    companion object {
        fun fromJson(raw: JSONObject): ScoreReport {
            val arr = raw.optJSONArray("items") ?: return ScoreReport(raw.optString("label"), emptyList(), ScoreSummary(0, 0.0, null, null))
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val course = o.optString("course")
                    if (course.isBlank()) continue
                    add(
                        ScoreItem(
                            course = course,
                            code = o.optString("code"),
                            nature = o.optString("nature"),
                            teacher = o.optString("teacher"),
                            className = o.optString("class_name"),
                            method = o.optString("method"),
                            examNature = o.optString("exam_nature"),
                            score = o.optString("score"),
                            scoreNumeric = o.optDouble("score_numeric", Double.NaN).takeUnless { it.isNaN() },
                            credit = o.optDouble("credit", Double.NaN).takeUnless { it.isNaN() },
                            point = o.optDouble("point", Double.NaN).takeUnless { it.isNaN() },
                            note = o.optString("note"),
                        ),
                    )
                }
            }
            val s = raw.optJSONObject("summary") ?: JSONObject()
            fun dbl(key: String) = s.optDouble(key, Double.NaN).takeUnless { it.isNaN() }
            return ScoreReport(raw.optString("label"), items,
                ScoreSummary(s.optInt("count", items.size), s.optDouble("credit_total", 0.0), dbl("avg_score"), dbl("avg_point")))
        }
    }
}

data class ExamItem(
    val course: String,
    val examName: String,
    val date: String,
    val start: String,
    val end: String,
    val timeRaw: String,
    val room: String,
    val campus: String,
    val seat: String,
    val method: String,
    val teacher: String,
    val className: String,
    val credit: String,
    val retake: Boolean,
    val id: String = "",
    val manual: Boolean = false,
    val note: String = "",
    val termKey: String = "",
) {
    companion object {
        fun fromJson(o: JSONObject) = ExamItem(
            course = o.optString("course"),
            examName = o.optString("exam_name"),
            date = o.optString("date"),
            start = o.optString("start"),
            end = o.optString("end"),
            timeRaw = o.optString("time_raw"),
            room = o.optString("room"),
            campus = o.optString("campus"),
            seat = o.optString("seat"),
            method = o.optString("method"),
            teacher = o.optString("teacher"),
            className = o.optString("class_name"),
            credit = o.optString("credit"),
            retake = o.optBoolean("retake"),
        )
    }
}

data class ExamReport(val label: String, val items: List<ExamItem>) {
    companion object {
        fun fromJson(raw: JSONObject): ExamReport {
            val arr = raw.optJSONArray("items")
            val items = buildList {
                if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(ExamItem.fromJson(it)) }
            }
            return ExamReport(raw.optString("label"), items)
        }
    }
}

data class MessageItem(val time: String, val title: String, val content: String, val unread: Boolean) {
    companion object {
        fun list(raw: JSONObject): List<MessageItem> {
            val arr = raw.optJSONArray("items") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val content = o.optString("content")
                    if (content.isBlank()) continue
                    add(MessageItem(o.optString("time"), o.optString("title"), content, o.optBoolean("unread")))
                }
            }
        }
    }
}

/** 河工大校区选项（与正方教务 xqh_id 对应） */
data class CampusOption(val id: String, val name: String)

val HautCampuses = listOf(
    CampusOption("1", "莲花街校区"),
    CampusOption("2", "嵩山路校区"),
)

/** 空闲教室查询键：相同参数命中同一份缓存 */
data class EmptyRoomQuery(
    val xnm: Int,
    val term: Int,
    val campusId: String,
    val week: Int,
    val weekday: Int,
    val sectionsMask: Int,
) {
    val cacheKey: String get() = "$xnm-$term-$campusId-$week-$weekday-$sectionsMask"
}

private val ROOM_PREFIX_RE = Regex(
    "^.*?(?:教学楼|实训楼|实验楼|学生事务中心|工程训练中心|图书馆阅览室|办公楼(?:\\([^)]*\\))?|号楼(?:\\([^)]*\\))?)"
)
private val ROOM_TAIL_NUM_RE = Regex("(\\d+)[^\\d]*$")
private val STUDY_CATEGORY_IDS = setOf("01", "02", "03", "09", "13")
private val WHITESPACE_RE = Regex("\\s+")

private fun String.normalizeBuilding(): String = replace(WHITESPACE_RE, "").replace('２', '2')

data class EmptyRoomItem(
    val id: String,
    val code: String,
    val name: String,
    val shortName: String,
    val buildingCode: String,
    val building: String,
    val campusId: String,
    val campus: String,
    val categoryId: String,
    val category: String,
    val seats: Int?,
    val borrowable: Boolean,
) {
    val displayBuilding: String get() = building.ifBlank { "未分组场地" }

    /** 排除不可用/已下线的教学楼（当前：嵩山路校区「嵩2号教学楼」） */
    private val isExcludedBuilding: Boolean
        get() {
            val b = building.normalizeBuilding()
            val n = name.normalizeBuilding()
            val isSongshan = campusId == "2" || campus.contains("嵩山路")
            return b.contains("嵩2号教学楼") ||
                n.contains("嵩2号教学楼") ||
                (isSongshan && (b == "2号教学楼" || b == "嵩2号楼"))
        }

    /** 过滤虚拟考场（9999座/XN4）、办公室、实验室、操场、无楼号场地及嵩山路校区「嵩2号教学楼」，只留适合自习的教室 */
    val isStudyRoom: Boolean
        get() {
            val categoryOk = categoryId in STUDY_CATEGORY_IDS ||
                category.contains("多媒体") ||
                category.contains("普通教室") ||
                category.contains("智慧教室")
            val buildingOk = building.isNotBlank() &&
                building != "无楼号" &&
                buildingCode != "XN4" &&
                !building.contains("虚拟") &&
                !name.contains("虚拟")
            val seatsOk = seats == null || seats in 1..999
            return categoryOk && buildingOk && seatsOk && !isExcludedBuilding
        }

    /** 在楼栋分组卡片内去掉重复楼名，仅保留教室号或简称 */
    val displayRoomLabel: String
        get() {
            val byExactBuilding = if (building.isNotBlank() && name.startsWith(building)) {
                name.removePrefix(building).trim().trimStart('-', '—')
            } else ""
            if (byExactBuilding.length >= 2) return byExactBuilding
            val stripped = ROOM_PREFIX_RE.replace(name, "").trim().trimStart('-', '—')
            return if (stripped.length >= 2) stripped else name
        }

    /** 按楼层/房号自然升序排序 */
    val roomSortKey: Pair<Int, String>
        get() = (ROOM_TAIL_NUM_RE.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE) to name

    val shortCategory: String
        get() = when (category) {
            "普通教室固定桌椅" -> "普通教室"
            "普通教室活动桌椅" -> "活动桌椅"
            "多媒体教室活动桌椅" -> "多媒体·活动"
            "多媒体教室" -> "多媒体"
            "智慧教室" -> "智慧教室"
            else -> category.ifBlank { "未分类" }
        }

    companion object {
        fun fromJson(o: JSONObject) = EmptyRoomItem(
            id = o.optString("id"),
            code = o.optString("code"),
            name = o.optString("name"),
            shortName = o.optString("short_name"),
            buildingCode = o.optString("building_code"),
            building = o.optString("building"),
            campusId = o.optString("campus_id"),
            campus = o.optString("campus"),
            categoryId = o.optString("category_id"),
            category = o.optString("category"),
            seats = if (o.isNull("seats")) null else o.optInt("seats", -1).takeIf { it >= 0 },
            borrowable = o.optBoolean("borrowable"),
        )
    }
}

data class EmptyRoomReport(
    val campusId: String,
    val week: Int,
    val weekday: Int,
    val sectionsMask: Int,
    val items: List<EmptyRoomItem>,
) {
    companion object {
        fun fromJson(raw: JSONObject): EmptyRoomReport {
            val arr = raw.optJSONArray("items")
            val items = buildList {
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("name").isNotBlank()) add(EmptyRoomItem.fromJson(o))
                }
            }
            return EmptyRoomReport(
                campusId = raw.optString("campus_id"),
                week = raw.optInt("week"),
                weekday = raw.optInt("weekday"),
                sectionsMask = raw.optInt("sections_mask"),
                items = items,
            )
        }
    }
}

