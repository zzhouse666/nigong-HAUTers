package com.fengkao.timetable.data.life

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class CampusZone(val id: String, val label: String, val centerLng: Double, val centerLat: Double) {
    LIANHUA("lianhua", "莲花街校区", 113.5498, 34.8308),
}

enum class PoiCategory(val label: String) {
    ALL("全部"),
    TEACHING("教学楼"),
    DINING("食堂"),
    EXPRESS("快递站"),
    PLAYGROUND("操场"),
    DORM("宿舍"),
    GATE("校门"),
    LIFE("生活服务"),
}

data class CampusPoi(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val campus: CampusZone,
    val category: PoiCategory,
    val lng: Double,
    val lat: Double,
    val summary: String,
)

/**
 * 河南工业大学莲花街校区校内地点与坐标库（GCJ-02 坐标系）。
 * 校外仅保留「朗悦公园荟」与「河南工业大学地铁站D口」两个常用出入口定位点，
 * 按 7 大分类组织，支持自由拖动与校内外联动步行导航。
 */
object CampusMapData {

    // 可发起步行导航的莲花街校区及周边服务范围（GCJ-02），包含朗悦公园荟与地铁站D口
    const val MIN_LNG = 113.5400
    const val MAX_LNG = 113.5582
    const val MIN_LAT = 34.8250
    const val MAX_LAT = 34.8355

    fun isInsideLianhuaCampus(lng: Double, lat: Double): Boolean =
        lng in MIN_LNG..MAX_LNG && lat in MIN_LAT..MAX_LAT

    val POIS: List<CampusPoi> = listOf(
        // ---------------- 1. 教学楼（含学院楼、图书馆、事务中心与实验/办公楼宇） ----------------
        CampusPoi("lh_lib", "图书馆", listOf("中心图书馆", "自习室"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.551391, 34.831027, "莲花街校区中心馆，设自习室、阅览室与藏书区"),
        CampusPoi("lh_b3", "3号教学楼", listOf("3号楼", "三教", "博识楼", "管理学院", "经贸学院", "法学院"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.554250, 34.829100, "东侧主教学区，靠近管理、经贸与法学院"),
        CampusPoi("lh_b4", "4号教学楼", listOf("4号楼", "四教", "博学楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.552500, 34.829100, "中轴东侧常用公共教学楼"),
        CampusPoi("lh_b5", "5号教学楼", listOf("5号楼", "五教", "博闻楼", "外语学院", "新闻与传播学院"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.552724, 34.830131, "靠近外语学院与新闻与传播学院"),
        CampusPoi("lh_b6", "6号教学楼", listOf("6号楼", "六教", "惟学楼", "信息学院", "信息科学与工程学院", "人工智能与大数据学院"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.550747, 34.829042, "中轴西侧教学楼，毗邻信息与大数据学院"),
        CampusPoi("lh_b7", "7号教学楼（机电学院）", listOf("7号楼", "七教", "惟明楼", "机电工程学院", "机电楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.550536, 34.830300, "机电工程学院所在教学实验楼"),
        CampusPoi("lh_b8", "8号教学楼（粮油食品学院）", listOf("8号楼", "八教", "惟实楼", "食品楼", "粮油楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.548468, 34.828984, "粮油食品学院与公共教学楼"),
        CampusPoi("lh_b9", "9号教学楼（化环学院）", listOf("9号楼", "九教", "惟新楼", "化学化工学院", "环境工程学院"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.548280, 34.829978, "化学化工与环境工程学院教学实验楼"),
        CampusPoi("lh_b24", "24号楼", listOf("24号教学楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.552594, 34.832682, "靠近钟楼与生活区的教学办公楼"),
        CampusPoi("lh_b25", "25号楼（学生综合事务中心）", listOf("25号楼", "尚华楼", "事务中心", "一站式服务"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.551528, 34.832621, "办理校园卡、证明与各类学生综合事务"),
        CampusPoi("lh_b31", "31号教学楼（材料学院）", listOf("31号楼", "惟志楼", "材料科学与工程学院", "材料楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.546670, 34.829215, "材料科学与工程学院教学楼"),
        CampusPoi("lh_b32", "32号楼（土木建筑学院）", listOf("32号楼", "惟勤楼", "土木楼", "建工楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.544968, 34.829236, "土木建筑学院教学楼"),
        CampusPoi("lh_b34", "34号楼（生物工程学院）", listOf("34号楼", "惟德楼", "生物楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.545110, 34.827874, "生物工程学院教学实验楼"),
        CampusPoi("lh_b35", "35号楼", listOf("35号教学楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.543718, 34.830441, "西侧教学实验楼，近工程训练中心"),
        CampusPoi("lh_b38", "38号楼（土木实验中心）", listOf("38号楼", "土木实验楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.544033, 34.829317, "土木与结构实验教学中心"),
        CampusPoi("lh_train", "工程训练中心", listOf("工训中心", "金工实习"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.544136, 34.830303, "金工实习与工程实践教学基地"),
        CampusPoi("lh_design", "设计艺术学院", listOf("设艺楼", "设计楼", "博雅楼", "18号楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.554294, 34.831288, "设计艺术学院与设计研究院所在楼宇"),
        CampusPoi("lh_hall", "学术报告厅", listOf("报告厅", "大礼堂"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.553701, 34.828168, "学术讲座与校级大型活动会场"),
        CampusPoi("lh_office", "办公楼（行政楼）", listOf("行政楼", "1号楼", "教务处"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.553055, 34.827988, "学校行政与教务办公所在地"),
        CampusPoi("lh_bell", "钟楼", listOf("工大钟楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.552939, 34.832567, "莲花街校区标志性建筑"),
        CampusPoi("lh_tech", "科创楼", listOf("科技楼", "科创中心", "粮食科创实验中心", "2号楼"), CampusZone.LIANHUA, PoiCategory.TEACHING, 113.550500, 34.828050, "南侧近莲花街与南门的科创教学办公楼"),

        // ---------------- 2. 食堂 ----------------
        CampusPoi("lh_c1", "第一餐厅（知味餐厅）", listOf("一餐", "知味餐厅", "第一食堂"), CampusZone.LIANHUA, PoiCategory.DINING, 113.554760, 34.832180, "东生活区主力学生餐厅，多层风味窗口齐全"),
        CampusPoi("lh_c_zhiya", "第四餐厅（知雅餐厅）", listOf("四餐", "知雅餐厅", "新餐厅", "第四食堂", "西区新餐"), CampusZone.LIANHUA, PoiCategory.DINING, 113.546525, 34.831225, "西区三层现代化综合学生餐厅（知雅餐厅 / 四餐）"),
        CampusPoi("lh_c_zhiyuan", "知苑餐厅", listOf("知菀餐厅", "东门餐厅"), CampusZone.LIANHUA, PoiCategory.DINING, 113.555541, 34.829413, "靠近东门与东侧教学区的餐厅"),

        // ---------------- 3. 快递站 ----------------
        CampusPoi("lh_exp_d", "洗浴中心北菜鸟驿站", listOf("菜鸟驿站", "东区菜鸟", "工大天猫二楼驿站", "多多买菜", "洗浴中心北侧"), CampusZone.LIANHUA, PoiCategory.EXPRESS, 113.556019, 34.832235, "洗浴中心北侧，东生活区集中取件点"),
        CampusPoi("lh_exp_b31", "31号楼北驿站", listOf("北快递驿站", "31号楼驿站", "西区快递"), CampusZone.LIANHUA, PoiCategory.EXPRESS, 113.546325, 34.829950, "31号教学楼北侧，西区综合快递取件站"),

        // ---------------- 4. 操场 ----------------
        CampusPoi("lh_field_w", "西操场", listOf("西田径场", "西区操场"), CampusZone.LIANHUA, PoiCategory.PLAYGROUND, 113.546880, 34.833650, "标准400米塑胶跑道与足球田径场"),
        CampusPoi("lh_field_e", "东操场", listOf("东田径场", "东区操场"), CampusZone.LIANHUA, PoiCategory.PLAYGROUND, 113.548205, 34.833649, "西操场东侧田径场与室外运动区"),
        CampusPoi("lh_gym", "体育训练中心（体育馆）", listOf("体育馆", "综合体育馆", "室内馆"), CampusZone.LIANHUA, PoiCategory.PLAYGROUND, 113.545417, 34.831200, "校内综合室内体育场馆"),
        CampusPoi("lh_courts", "篮球场", listOf("室外篮球场", "球场"), CampusZone.LIANHUA, PoiCategory.PLAYGROUND, 113.546744, 34.832135, "行健路附近室外篮球运动场地"),
        CampusPoi("lh_pe", "体育学院", listOf("体院"), CampusZone.LIANHUA, PoiCategory.PLAYGROUND, 113.549032, 34.833604, "东操场旁体育教学与活动区域"),

        // ---------------- 5. 宿舍 ----------------
        CampusPoi("lh_dorm_a", "学生公寓A区", listOf("A区", "A01", "A02", "A03", "A04"), CampusZone.LIANHUA, PoiCategory.DORM, 113.550348, 34.833580, "北区学生公寓A区组团"),
        CampusPoi("lh_dorm_b", "学生公寓B区", listOf("B区", "B01", "B02", "B03", "B04"), CampusZone.LIANHUA, PoiCategory.DORM, 113.552255, 34.833584, "北区学生公寓B区组团"),
        CampusPoi("lh_dorm_c", "学生公寓C区", listOf("C区", "C01", "C02", "C03", "C04"), CampusZone.LIANHUA, PoiCategory.DORM, 113.554147, 34.833484, "北区学生公寓C区组团"),
        CampusPoi("lh_dorm_d", "学生公寓D区", listOf("D区", "D01", "D02", "D03", "D04"), CampusZone.LIANHUA, PoiCategory.DORM, 113.556086, 34.833312, "东北生活区学生公寓D区组团"),
        CampusPoi("lh_dorm_e", "学生公寓E区", listOf("E区", "E01", "E02", "E03", "E04"), CampusZone.LIANHUA, PoiCategory.DORM, 113.543904, 34.831821, "西生活区学生公寓E区组团"),
        CampusPoi("lh_dorm_f", "学生公寓F区", listOf("F区", "高层公寓"), CampusZone.LIANHUA, PoiCategory.DORM, 113.544014, 34.832747, "西生活区高层学生公寓F区"),
        CampusPoi("lh_dorm_xingzhi", "行知公寓", listOf("行知楼", "行知宿舍"), CampusZone.LIANHUA, PoiCategory.DORM, 113.556650, 34.828850, "校医院正南侧、启宁路东侧学生公寓"),

        // ---------------- 6. 校门 ----------------
        CampusPoi("lh_gate_s", "南门", listOf("莲花街南门", "正门"), CampusZone.LIANHUA, PoiCategory.GATE, 113.551488, 34.827640, "莲花街主校门，面向莲花街与中轴教学区"),
        CampusPoi("lh_gate_e", "东门", listOf("莲花街东门", "雪松路东门"), CampusZone.LIANHUA, PoiCategory.GATE, 113.557100, 34.829990, "雪松路侧校门，近东生活区与东侧教学楼"),
        CampusPoi("lh_gate_w", "西门", listOf("莲花街西门", "长椿路西门"), CampusZone.LIANHUA, PoiCategory.GATE, 113.542765, 34.830825, "长椿路侧校门，近西生活区与地铁1号线工大站方向"),

        // ---------------- 7. 生活服务 ----------------
        CampusPoi("lh_life_hospital", "校医院", listOf("河南工业大学医院", "医务室", "卫生所"), CampusZone.LIANHUA, PoiCategory.LIFE, 113.556555, 34.829733, "东门西南侧求是路旁，校内门诊与医疗服务"),
        CampusPoi("lh_life_bath", "洗浴中心", listOf("澡堂", "河工大洗浴中心", "东区洗浴中心"), CampusZone.LIANHUA, PoiCategory.LIFE, 113.556219, 34.831549, "东生活区校内公共洗浴中心，紧邻洗浴中心北菜鸟驿站南侧"),
        CampusPoi("lh_life_street", "商业街", listOf("校内商业街", "E区商业街", "西门商业街"), CampusZone.LIANHUA, PoiCategory.LIFE, 113.542925, 34.831925, "西生活区校内商业街，含餐饮、便利店与生活配套"),
        CampusPoi("lh_ext_park", "朗悦公园荟", listOf("公园荟", "新悦荟", "西门商场"), CampusZone.LIANHUA, PoiCategory.LIFE, 113.541172, 34.830852, "西门对面商业综合体，餐饮购物与生活休闲"),
        CampusPoi("lh_ext_subway_d", "河南工业大学地铁站D口", listOf("地铁站D口", "地铁D口", "1号线D口", "工大地铁站"), CampusZone.LIANHUA, PoiCategory.LIFE, 113.541798, 34.825934, "郑州地铁1号线河南工业大学站D出入口"),
    )

    fun byCampus(campus: CampusZone, category: PoiCategory = PoiCategory.ALL, query: String = ""): List<CampusPoi> {
        val q = query.trim().lowercase()
        return POIS.filter { poi ->
            poi.campus == campus &&
                (category == PoiCategory.ALL || poi.category == category) &&
                (q.isEmpty() ||
                    poi.name.lowercase().contains(q) ||
                    poi.summary.lowercase().contains(q) ||
                    poi.aliases.any { it.lowercase().contains(q) })
        }
    }

    /** Haversine 球面距离（米），用于实时计算剩余距离 */
    fun haversineMeters(lng1: Double, lat1: Double, lng2: Double, lat2: Double): Int {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLng / 2) * sin(dLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (r * c).roundToInt()
    }
}
