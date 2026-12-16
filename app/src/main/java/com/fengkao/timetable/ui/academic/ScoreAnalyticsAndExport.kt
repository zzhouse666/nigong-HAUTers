package com.fengkao.timetable.ui.academic

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ScoreExportBar(
    busy: Boolean,
    onSaveGallery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BrandGreenSoft)
            .clickable(enabled = !busy, onClick = onSaveGallery)
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Download, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text("保存成绩单图片", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = BrandGreen)
    }
}

/** 渲染 1080px 宽高清成绩单长图并写入系统相册 */
internal object ScoreImageExporter {

    fun renderBitmap(report: ScoreReport, studentId: String): Bitmap {
        val width = 1080
        val rowHeight = 112
        val headerHeight = 290
        val footerHeight = 96
        val items = report.items
        val height = (headerHeight + (items.size.coerceAtLeast(1) * rowHeight) + footerHeight).coerceAtLeast(600)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(android.graphics.Color.parseColor("#F5F7FB"))

        // 顶部品牌渐变栏
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#174B8E")
        }
        c.drawRect(0f, 0f, width.toFloat(), 170f, headerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("河南工业大学成绩单", 54f, 84f, titlePaint)

        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#DCE8FA")
            textSize = 26f
        }
        val sid = if (studentId.isNotBlank()) "学号 $studentId · " else ""
        c.drawText("$sid${report.label}", 54f, 134f, subHeaderPaint)

        // 三项汇总统计卡片
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
        val statValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#174B8E")
            textSize = 40f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        val statLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#6B7280")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }

        val stats = listOf(
            "平均分" to (report.summary.avgScore?.let { "%.2f".format(it) } ?: "—"),
            "加权绩点" to (report.summary.avgPoint?.let { "%.2f".format(it) } ?: "—"),
            "已修学分" to report.summary.creditTotal.toString(),
        )
        val tileW = (width - 108f - 40f) / 3f
        stats.forEachIndexed { idx, (lbl, v) ->
            val left = 54f + idx * (tileW + 20f)
            c.drawRoundRect(RectF(left, 194f, left + tileW, 286f), 22f, 22f, cardPaint)
            c.drawText(v, left + tileW / 2f, 242f, statValPaint)
            c.drawText(lbl, left + tileW / 2f, 274f, statLblPaint)
        }

        // 课程成绩列表主体白卡
        val listTop = 310f
        val listBottom = (height - footerHeight).toFloat()
        c.drawRoundRect(RectF(44f, listTop, width - 44f, listBottom), 26f, 26f, cardPaint)

        val coursePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#14161A")
            textSize = 31f
            typeface = Typeface.DEFAULT_BOLD
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#6B7280")
            textSize = 23f
        }
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.RIGHT
        }
        val divPaint = Paint().apply {
            color = android.graphics.Color.parseColor("#EEF1F6")
            strokeWidth = 2f
        }

        items.forEachIndexed { i, item ->
            val yTop = listTop + 16f + i * rowHeight
            val title = if (item.course.length > 19) item.course.take(18) + "…" else item.course
            c.drawText(title, 80f, yTop + 44f, coursePaint)
            val meta = listOfNotNull(
                item.credit?.let { "${it}学分" },
                item.point?.let { "绩点 %.1f".format(it) },
                item.nature.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            c.drawText(meta, 80f, yTop + 80f, metaPaint)

            scorePaint.color = when {
                (item.scoreNumeric ?: 80.0) < 60.0 -> android.graphics.Color.parseColor("#D64541")
                (item.scoreNumeric ?: 80.0) >= 90.0 -> android.graphics.Color.parseColor("#174B8E")
                else -> android.graphics.Color.parseColor("#14161A")
            }
            c.drawText(item.score.ifBlank { "—" }, width - 80f, yTop + 58f, scorePaint)
            if (i != items.lastIndex) {
                c.drawLine(80f, yTop + rowHeight - 4f, width - 80f, yTop + rowHeight - 4f, divPaint)
            }
        }

        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#8A909E")
            textSize = 23f
            textAlign = Paint.Align.CENTER
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date())
        c.drawText("由「泥工」自动生成 · $ts", width / 2f, height - 38f, footPaint)
        return bmp
    }

    fun saveToGallery(context: Context, bmp: Bitmap, label: String): Boolean = runCatching {
        val filename = "nigong_scores_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/泥工")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    }.getOrDefault(false)
}
