package com.fengkao.timetable.ui.schedule

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.fengkao.timetable.util.AppLog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.SheetColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * 课程页左上角自定义抽屉：支持修改顶部问候文案与上传本地图片，支持一键恢复默认时段表情与问候。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleHeaderCustomizeSheet(
    currentText: String,
    currentImagePath: String,
    defaultEmoji: String,
    defaultGreeting: String,
    weatherLine: String,
    onDismiss: () -> Unit,
    onSave: suspend (text: String, imagePath: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember(currentText) { mutableStateOf(currentText) }
    var draftBytes by remember { mutableStateOf<ByteArray?>(null) }
    var clearImage by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val activeSavedPath = if (clearImage) "" else currentImagePath
    val previewBitmap = remember(draftBytes, activeSavedPath) {
        when {
            draftBytes != null -> runCatching {
                BitmapFactory.decodeByteArray(draftBytes, 0, draftBytes!!.size)
            }.getOrNull()
            activeSavedPath.isNotBlank() -> runCatching {
                BitmapFactory.decodeFile(activeSavedPath)
            }.getOrNull()
            else -> null
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val pngBytes = withContext(Dispatchers.IO) { decodeScaledPng(context, uri) }
            if (pngBytes == null) {
                Toast.makeText(context, "图片读取失败，请换一张重试", Toast.LENGTH_SHORT).show()
            } else {
                draftBytes = pngBytes
                clearImage = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("自定义左上角文案与图标", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkDark)

            // 实时预览区：与课表顶部保持同一排版比例
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardWhite)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "自定义图标预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Text(
                            defaultEmoji,
                            fontSize = 32.sp,
                            fontFamily = FontFamily(
                                android.graphics.Typeface.create("sans-serif-emoji", android.graphics.Typeface.NORMAL)
                            ),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text.trim().ifEmpty { defaultGreeting },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (weatherLine.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            weatherLine,
                            fontSize = 12.sp,
                            color = InkGray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) {
                    Icon(Icons.Outlined.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (previewBitmap == null) "选择图片" else "更换图片")
                }
                if (previewBitmap != null) {
                    TextButton(onClick = {
                        draftBytes = null
                        clearImage = true
                    }) {
                        Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(16.dp), tint = InkGray)
                        Spacer(Modifier.width(4.dp))
                        Text("恢复默认表情", color = InkGray)
                    }
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 24) text = it },
                singleLine = true,
                label = { Text("自定义文案（留空则用默认问候）") },
                placeholder = { Text(defaultGreeting) },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        text = ""
                        draftBytes = null
                        clearImage = true
                    },
                    enabled = !saving,
                ) {
                    Text("全部恢复默认", color = InkGray)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss, enabled = !saving) {
                    Text("取消", color = InkGray)
                }
                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        scope.launch {
                            val saveResult = when {
                                draftBytes != null -> withContext(Dispatchers.IO) {
                                    runCatching { saveHeaderImageFile(context, draftBytes!!) }
                                }
                                clearImage -> {
                                    withContext(Dispatchers.IO) { deleteHeaderImageFiles(context) }
                                    Result.success("")
                                }
                                else -> Result.success(currentImagePath)
                            }
                            saveResult.onSuccess { finalPath ->
                                runCatching { onSave(text.trim(), finalPath) }
                                    .onSuccess {
                                        saving = false
                                        onDismiss()
                                    }
                                    .onFailure { err ->
                                        saving = false
                                        AppLog.w("ScheduleHeader", "保存设置失败：${err.message}")
                                        Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                                    }
                            }.onFailure { err ->
                                saving = false
                                AppLog.w("ScheduleHeader", "保存头图失败：${err.message}")
                                Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                ) {
                    Text(if (saving) "保存中…" else "保存")
                }
            }
        }
    }
}

private const val HEADER_FILE_PREFIX = "schedule_header_"
private const val HEADER_DIR_NAME = "schedule_header"
private const val HEADER_AVATAR_NAME = "avatar.png"

private fun decodeScaledPng(context: Context, uri: Uri): ByteArray? {
    val resolver = context.contentResolver
    // API 28+ 优先走 ImageDecoder：原生处理 EXIF 旋转与 HEIF/WebP，且无需两次打开流
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val decoded = runCatching {
            val source = ImageDecoder.createSource(resolver, uri)
            val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val rawMax = max(info.size.width, info.size.height)
                if (rawMax > 360) {
                    val ratio = 360f / rawMax
                    decoder.setTargetSize(
                        (info.size.width * ratio).toInt().coerceAtLeast(1),
                        (info.size.height * ratio).toInt().coerceAtLeast(1),
                    )
                }
            }
            compressPngAndRecycle(bmp)
        }.onFailure {
            AppLog.w("ScheduleHeader", "ImageDecoder 读取失败，尝试兼容解码：${it.message}")
        }.getOrNull()
        if (decoded != null) return decoded
    }

    // 兜底：一次性读入字节数组，避免两次 openInputStream 在部分 ContentProvider 下失效；
    // inJustDecodeBounds=true 时 decodeByteArray 固定返回 null，不能对返回值判空拦截
    return runCatching {
        val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val rawMax = max(bounds.outWidth, bounds.outHeight)
        if (rawMax <= 0) return null

        var sample = 1
        while (rawMax / sample > 720) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts) ?: return null

        // 限制最长边 ≤ 360px，避免大图在 Compose 顶部栏占用过多内存
        val scaled = if (max(bmp.width, bmp.height) > 360) {
            val ratio = 360f / max(bmp.width, bmp.height)
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * ratio).toInt().coerceAtLeast(1),
                (bmp.height * ratio).toInt().coerceAtLeast(1),
                true,
            ).also { if (it != bmp) bmp.recycle() }
        } else bmp

        compressPngAndRecycle(scaled)
    }.onFailure {
        AppLog.w("ScheduleHeader", "兼容解码头图失败：${it.message}")
    }.getOrNull()
}

private fun compressPngAndRecycle(bmp: Bitmap): ByteArray {
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    bmp.recycle()
    return out.toByteArray()
}

private fun saveHeaderImageFile(context: Context, pngBytes: ByteArray): String {
    val dir = File(context.filesDir, HEADER_DIR_NAME).apply { mkdirs() }
    val tmp = File(dir, "avatar.tmp")
    val target = File(dir, HEADER_AVATAR_NAME)
    tmp.writeBytes(pngBytes)
    if (!tmp.renameTo(target)) {
        tmp.copyTo(target, overwrite = true)
        tmp.delete()
    }
    // 清理旧版时间戳命名的头图文件
    context.filesDir.listFiles { _, name -> name.startsWith(HEADER_FILE_PREFIX) }
        ?.forEach { it.delete() }
    return target.absolutePath
}

private fun deleteHeaderImageFiles(context: Context) {
    File(File(context.filesDir, HEADER_DIR_NAME), HEADER_AVATAR_NAME).delete()
    context.filesDir.listFiles { _, name -> name.startsWith(HEADER_FILE_PREFIX) }
        ?.forEach { it.delete() }
}
