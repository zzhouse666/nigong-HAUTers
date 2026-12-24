package com.fengkao.timetable.ui.library

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.fengkao.timetable.data.library.WsBooking
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 图书馆约座记录长图生成与相册保存。
 */
object LibraryBookingImageExporter {

    fun renderBitmap(
        bookings: List<WsBooking>,
        activeCount: Int,
    ): Bitmap {
        val width = 1080
        val pad = 42f
        val innerW = width - pad * 2f
        val headerH = 260f
        val footerH = 110f

        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3E8F0")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4B5563")
            textSize = 27f
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 23f
        }
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        val itemPadH = 30f
        val itemPadV = 26f
        val itemGap = 20f

        data class LayoutItem(
            val booking: WsBooking,
            val seatText: String,
            val timeText: String,
            val whereText: String,
            val statusLabel: String,
            val badgeBg: Int,
            val badgeFg: Int,
            val cardHeight: Float,
        )

        val items = bookings.map { b ->
            val seatText = b.what.ifBlank { "未知座位" }
            val timeText = b.timeRangeText.ifBlank { "预约时段未知" }
            val whereText = b.where
            val statusLabel = b.statusText.ifBlank { "预约记录" }
            val (bg, fg) = when (b.status) {
                "1" -> Color.parseColor("#DBEAFE") to Color.parseColor("#1D4ED8")
                "2", "4", "1000" -> Color.parseColor("#D1FAE5") to Color.parseColor("#047857")
                "3" -> Color.parseColor("#FEF3C7") to Color.parseColor("#B45309")
                "7" -> Color.parseColor("#FEE2E2") to Color.parseColor("#B91C1C")
                else -> Color.parseColor("#F1F5F9") to Color.parseColor("#475569")
            }
            var h = itemPadV * 2f + 44f + 12f + 34f
            if (whereText.isNotBlank() && whereText != seatText) {
                h += 8f + 30f
            }
            LayoutItem(b, seatText, timeText, whereText, statusLabel, bg, fg, h)
        }

        val listTop = headerH + 28f
        val cardsTotalH = if (items.isEmpty()) {
            160f
        } else {
            items.sumOf { it.cardHeight.toDouble() }.toFloat() + itemGap * (items.size - 1)
        }
        val totalHeight = (listTop + cardsTotalH + 24f + footerH).toInt().coerceAtLeast(640)

        val bmp = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor("#F3F6FA"))

        // 顶部深蓝渐变头部
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), headerH,
                intArrayOf(Color.parseColor("#174B8E"), Color.parseColor("#2563EB")),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), headerH, headerPaint)

        val headTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DBEAFE")
            textSize = 27f
        }
        val summaryPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 255, 255, 255)
        }
        val summaryTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        canvas.drawText("河南工业大学 · 我的约座记录", pad, 92f, headTitlePaint)
        canvas.drawText("莲花街图书馆智慧空间座位预约清单", pad, 138f, headSubPaint)

        val summary = "共 ${bookings.size} 条有效记录 · 进行中 $activeCount 条"
        val summaryW = summaryTextPaint.measureText(summary) + 40f
        canvas.drawRoundRect(
            RectF(pad, 168f, pad + summaryW, 218f),
            24f, 24f, summaryPillPaint,
        )
        canvas.drawText(summary, pad + 20f, 202f, summaryTextPaint)

        var curY = listTop
        if (items.isEmpty()) {
            val rect = RectF(pad, curY, width - pad, curY + 140f)
            canvas.drawRoundRect(rect, 24f, 24f, cardBgPaint)
            canvas.drawRoundRect(rect, 24f, 24f, cardBorderPaint)
            canvas.drawText("暂无有效约座记录", pad + 32f, curY + 82f, subPaint)
            curY += 140f
        } else {
            items.forEach { item ->
                val rect = RectF(pad, curY, width - pad, curY + item.cardHeight)
                canvas.drawRoundRect(rect, 24f, 24f, cardBgPaint)
                canvas.drawRoundRect(rect, 24f, 24f, cardBorderPaint)

                val badgeW = badgeTextPaint.measureText(item.statusLabel) + 32f
                val badgeLeft = width - pad - itemPadH - badgeW
                val badgeTop = curY + itemPadV
                val badgeRect = RectF(badgeLeft, badgeTop, badgeLeft + badgeW, badgeTop + 42f)
                badgeBgPaint.color = item.badgeBg
                canvas.drawRoundRect(badgeRect, 21f, 21f, badgeBgPaint)
                badgeTextPaint.color = item.badgeFg
                canvas.drawText(item.statusLabel, badgeLeft + 16f, badgeTop + 29f, badgeTextPaint)

                val maxSeatW = badgeLeft - (pad + itemPadH) - 18f
                val seatClip = ellipsizeText(item.seatText, titlePaint, maxSeatW)
                canvas.drawText(seatClip, pad + itemPadH, curY + itemPadV + 34f, titlePaint)

                val maxTimeW = innerW - itemPadH * 2f
                val timeClip = ellipsizeText(item.timeText, subPaint, maxTimeW)
                val timeY = curY + itemPadV + 44f + 12f + 26f
                canvas.drawText(timeClip, pad + itemPadH, timeY, subPaint)

                if (item.whereText.isNotBlank() && item.whereText != item.seatText) {
                    val whereClip = ellipsizeText(item.whereText, metaPaint, maxTimeW)
                    canvas.drawText(whereClip, pad + itemPadH, timeY + 36f, metaPaint)
                }

                curY += item.cardHeight + itemGap
            }
        }

        val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 24f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "由「泥工」自动生成 · $nowStr",
            width / 2f,
            totalHeight - 44f,
            footerPaint,
        )
        return bmp
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val ellipsisW = paint.measureText(ellipsis)
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) + ellipsisW > maxWidth) {
            end--
        }
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }

    fun saveToGallery(context: Context, bmp: Bitmap): Boolean {
        val fileName = "泥工_我的约座_${System.currentTimeMillis()}.png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/泥工")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            } ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        } catch (_: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            false
        }
    }
}
