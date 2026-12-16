package com.fengkao.timetable.ui.academic

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyRoomFilterTest {
    private fun room(
        campusId: String,
        campus: String,
        building: String,
        name: String,
        categoryId: String = "01",
        category: String = "多媒体教室",
    ) = EmptyRoomItem(
        id = "id-$name",
        code = "code-$name",
        name = name,
        shortName = name,
        buildingCode = "L02",
        building = building,
        campusId = campusId,
        campus = campus,
        categoryId = categoryId,
        category = category,
        seats = 80,
        borrowable = true,
    )

    @Test
    fun songshanBuilding2VariantsAreExcluded() {
        val variants = listOf(
            room("2", "嵩山路校区", "嵩2号教学楼", "嵩2号教学楼201", "01", "普通教室固定桌椅"),
            room("2", "嵩山路校区", "嵩 ２ 号教学楼", "嵩2号教学楼305", "02", "多媒体教室"),
            room("2", "嵩山路校区", "2号教学楼", "2号教学楼102"),
            room("2", "嵩山路校区", "嵩2号楼", "嵩2号楼401"),
            room("2", "嵩山路校区", "未分类教学楼", "嵩 ２ 号教学楼502"),
        )
        variants.forEach { item ->
            assertFalse("应排除嵩2号教学楼教室: $item", item.isStudyRoom)
        }
    }

    @Test
    fun otherSongshanBuildingsRemainIncluded() {
        val others = listOf(
            room("2", "嵩山路校区", "嵩1号教学楼", "嵩1号教学楼101"),
            room("2", "嵩山路校区", "嵩3号教学楼", "嵩3号教学楼202"),
            room("2", "嵩山路校区", "嵩12号教学楼", "嵩12号教学楼303"),
        )
        others.forEach { item ->
            assertTrue("嵩山路校区其他教学楼不应受影响: $item", item.isStudyRoom)
        }
    }

    @Test
    fun lianhuaBuildingsRemainIncluded() {
        val lianhua = listOf(
            room("1", "莲花街校区", "莲2号教学楼", "莲2号教学楼201"),
            room("1", "莲花街校区", "2号教学楼", "2号教学楼108"),
        )
        lianhua.forEach { item ->
            assertTrue("莲花街校区教学楼不应受影响: $item", item.isStudyRoom)
        }
    }
}
