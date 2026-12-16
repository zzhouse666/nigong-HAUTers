package com.fengkao.timetable.ui.schedule

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fengkao.timetable.data.CALENDAR_PAGE_URL
import com.fengkao.timetable.data.SchoolCalendarCache
import com.fengkao.timetable.data.SchoolCalendarRepository
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 校历居中液态玻璃大卡片弹窗：
 * - 秒开本地缓存，无缓存时自动抓取学校官网校历页首图；
 * - 支持双指缩放、拖动、双击快速放大，以及保存相册与浏览器打开。
 */
@Composable
fun SchoolCalendarDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = remember(context) { SchoolCalendarRepository(context) }
    val scope = rememberCoroutineScope()

    var cache by remember { mutableStateOf<SchoolCalendarCache?>(repo.loadCached()) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var fullscreen by remember { mutableStateOf(false) }

    fun reloadFromNetwork() {
        if (loading) return
        scope.launch {
            loading = true
            errorMsg = null
            val res = repo.fetchLatest()
            loading = false
            res.onSuccess { updated ->
                cache = updated
                scale = 1f
                offset = Offset.Zero
            }.onFailure { err ->
                errorMsg = err.message ?: "校历加载失败，请检查网络"
            }
        }
    }

    // IO 线程按显存安全边界降采样解码，防止超大官方原图超出 Android Canvas 100MB 绘制上限崩溃；
    // 磁盘原文件保持不变，点「保存到相册」依然保存完整原画质。
    LaunchedEffect(cache?.imageFile?.absolutePath, cache?.updatedAt) {
        val file = cache?.imageFile
        if (file == null || !file.exists()) {
            bitmap = null
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            decodeSafeDisplayBitmap(file.absolutePath)
        }
        bitmap = decoded
        if (decoded == null && errorMsg == null) {
            errorMsg = "校历图片解码失败，请尝试重新刷新"
        }
    }

    // 首次打开且本地无缓存时自动拉取最新校历
    LaunchedEffect(Unit) {
        if (cache == null) {
            reloadFromNetwork()
        }
    }

    fun openInBrowser() {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(CALENDAR_PAGE_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.82f)
                .appleGlassCard(corner = 24.dp, bgColor = CardWhite),
        ) {
            // ---- 顶栏：标题 + 更新时间 + 快捷操作 ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        cache?.title?.takeIf { it.isNotBlank() } ?: "学校校历",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = when {
                        loading -> "正在同步官网最新校历…"
                        cache != null -> "缓存于 ${formatTimestamp(cache!!.updatedAt)}"
                        else -> "数据来自学校官网校历页"
                    }
                    Text(subtitle, fontSize = 11.5.sp, color = InkGray, maxLines = 1)
                }

                IconButton(onClick = { reloadFromNetwork() }, enabled = !loading) {
                    if (loading) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BrandGreen,
                        )
                    } else {
                        Icon(Icons.Outlined.Refresh, "刷新校历", tint = InkMid)
                    }
                }
                IconButton(
                    onClick = {
                        val file = cache?.imageFile ?: return@IconButton
                        scope.launch {
                            repo.saveToGallery(file)
                                .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                .onFailure { err ->
                                    Toast.makeText(context, err.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                                }
                        }
                    },
                    enabled = bitmap != null,
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        "保存到相册",
                        tint = if (bitmap != null) InkMid else InkGray.copy(alpha = 0.4f),
                    )
                }
                IconButton(onClick = ::openInBrowser) {
                    Icon(Icons.Outlined.OpenInBrowser, "在浏览器中打开", tint = InkMid)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, "关闭", tint = InkMid)
                }
            }

            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Hairline))

            // 已有缓存但后台刷新失败时，用柔和提示条保留旧图不被覆盖
            if (errorMsg != null && bitmap != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (IsDark) Color(0x33F08A8A) else Color(0xFFFFF3F2))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "刷新失败：$errorMsg",
                        fontSize = 11.5.sp,
                        color = if (IsDark) Color(0xFFFFB0AA) else Color(0xFFC0392B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandGreen,
                        modifier = Modifier.clickable { reloadFromNetwork() },
                    )
                }
            }

            // ---- 主图展示区：支持双指缩放 + 平移 + 双击缩放 ----
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(if (IsDark) Color(0xFF14151B) else Color(0xFFF6F7FA)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                when {
                    bmp != null -> {
                        val boxWidthPx = constraints.maxWidth.toFloat()
                        val boxHeightPx = constraints.maxHeight.toFloat()
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(bmp) {
                                    detectTapGestures(
                                        onTap = { fullscreen = true },
                                        onDoubleTap = {
                                            if (scale > 1.2f) {
                                                scale = 1f
                                                offset = Offset.Zero
                                            } else {
                                                scale = 2.2f
                                            }
                                        },
                                    )
                                }
                                .pointerInput(bmp, boxWidthPx, boxHeightPx) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                        val maxX = ((nextScale - 1f) * boxWidthPx * 0.5f).coerceAtLeast(0f)
                                        val maxY = ((nextScale - 1f) * boxHeightPx * 0.5f).coerceAtLeast(0f)
                                        val nextOffset = if (nextScale <= 1.01f) {
                                            Offset.Zero
                                        } else {
                                            Offset(
                                                x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                                y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                                            )
                                        }
                                        scale = nextScale
                                        offset = nextOffset
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "河南工业大学校历",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    },
                            )
                        }

                        // 底部手势提示胶囊
                        Row(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.52f))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("单击全屏 · 双指缩放 · 双击放大", fontSize = 11.sp, color = Color.White)
                            if (scale > 1.05f) {
                                Text(
                                    "还原",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF9AC6FF),
                                    modifier = Modifier.clickable {
                                        scale = 1f
                                        offset = Offset.Zero
                                    },
                                )
                            }
                        }
                    }

                    loading -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = BrandGreen, modifier = Modifier.size(28.dp))
                            Text("正在从学校官网加载最新校历…", fontSize = 13.sp, color = InkMid)
                        }
                    }

                    else -> {
                        Column(
                            Modifier.padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("校历加载失败", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                            Text(
                                errorMsg ?: "官网暂时无法访问（校园官网部分时段可能需校园网或等待恢复）",
                                fontSize = 12.5.sp,
                                color = InkGray,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = { reloadFromNetwork() },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = BrandGreen,
                                        contentColor = Color.White,
                                    ),
                                ) {
                                    Text("重试")
                                }
                                OutlinedButton(
                                    onClick = ::openInBrowser,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("浏览器打开", color = InkDark)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val fullBmp = bitmap
    if (fullscreen && fullBmp != null) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            var fullScale by remember { mutableFloatStateOf(1f) }
            var fullOffset by remember { mutableStateOf(Offset.Zero) }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                val boxWidthPx = constraints.maxWidth.toFloat()
                val boxHeightPx = constraints.maxHeight.toFloat()
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(fullBmp) {
                            detectTapGestures(
                                onTap = { fullscreen = false },
                                onDoubleTap = {
                                    if (fullScale > 1.2f) {
                                        fullScale = 1f
                                        fullOffset = Offset.Zero
                                    } else {
                                        fullScale = 2.5f
                                    }
                                },
                            )
                        }
                        .pointerInput(fullBmp, boxWidthPx, boxHeightPx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (fullScale * zoom).coerceIn(1f, 6f)
                                val maxX = ((nextScale - 1f) * boxWidthPx * 0.5f).coerceAtLeast(0f)
                                val maxY = ((nextScale - 1f) * boxHeightPx * 0.5f).coerceAtLeast(0f)
                                val nextOffset = if (nextScale <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    Offset(
                                        x = (fullOffset.x + pan.x).coerceIn(-maxX, maxX),
                                        y = (fullOffset.y + pan.y).coerceIn(-maxY, maxY),
                                    )
                                }
                                fullScale = nextScale
                                fullOffset = nextOffset
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = fullBmp.asImageBitmap(),
                        contentDescription = "河南工业大学校历全屏",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = fullScale
                                scaleY = fullScale
                                translationX = fullOffset.x
                                translationY = fullOffset.y
                            },
                    )
                }

                // 右上角全屏悬浮操作：保存相册 + 退出全屏
                Row(
                    Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 12.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable {
                                val file = cache?.imageFile ?: return@clickable
                                scope.launch {
                                    repo.saveToGallery(file)
                                        .onSuccess { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                                        .onFailure { err ->
                                            Toast.makeText(context, err.message ?: "保存失败", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Download, "保存到相册", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { fullscreen = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Close, "退出全屏", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

private fun formatTimestamp(ms: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))

/**
 * 校历展示安全降采样解码：
 * 官网原图有时高达上万像素（解压 > 200MB），直接交给 Compose Image 会触发
 * RecordingCanvas "trying to draw too large bitmap" (>100MB) 崩溃。
 * 此处将显示位图控制在长边 ≤ 3000px 且内存 ≤ 32MB，同时不改动磁盘上的原画质缓存文件。
 */
private fun decodeSafeDisplayBitmap(path: String): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    val rawW = bounds.outWidth
    val rawH = bounds.outHeight
    if (rawW <= 0 || rawH <= 0) return null

    val maxDim = 3000
    val maxBytes = 32L * 1024L * 1024L
    var sampleSize = 1
    while (
        (rawW / sampleSize > maxDim) ||
        (rawH / sampleSize > maxDim) ||
        ((rawW / sampleSize).toLong() * (rawH / sampleSize).toLong() * 4L > maxBytes)
    ) {
        sampleSize *= 2
    }

    fun tryDecode(sample: Int): Bitmap? = try {
        BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        )
    } catch (_: OutOfMemoryError) {
        null
    }

    val decoded = tryDecode(sampleSize) ?: tryDecode(sampleSize * 2) ?: return null
    val needsExtraScale =
        decoded.allocationByteCount > 40 * 1024 * 1024 ||
            decoded.width > 3200 ||
            decoded.height > 3200
    if (!needsExtraScale) return decoded

    val ratio = minOf(3000f / decoded.width, 3000f / decoded.height).coerceAtMost(1f)
    val dstW = (decoded.width * ratio).toInt().coerceAtLeast(1)
    val dstH = (decoded.height * ratio).toInt().coerceAtLeast(1)
    return try {
        val scaled = Bitmap.createScaledBitmap(decoded, dstW, dstH, true)
        if (scaled !== decoded) decoded.recycle()
        scaled
    } catch (_: OutOfMemoryError) {
        decoded
    }
}
