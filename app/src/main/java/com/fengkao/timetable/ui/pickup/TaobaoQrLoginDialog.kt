package com.fengkao.timetable.ui.pickup

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder

/**
 * 淘宝官方扫码 / 一键授权登录弹窗：
 * - 展示 PC 端 havanaone 二维码，支持直接拉起本机淘宝 App 授权确认，
 *   也可保存相册或分享至另一设备扫码，从而绕过 H5 短信登录触发的空白「注册时间」验证页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaobaoQrLoginDialog(
    state: MineUiState,
    onRefresh: () -> Unit,
    onCheckNow: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    // 从淘宝 App 切回本页时立刻唤醒一次扫码状态检查
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onCheckNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val qrBitmap: Bitmap? = remember(state.tbQrContent) {
        state.tbQrContent?.let { content ->
            try {
                val size = 560
                val matrix = QRCodeWriter().encode(
                    content,
                    BarcodeFormat.QR_CODE,
                    size,
                    size,
                    mapOf(EncodeHintType.MARGIN to 2),
                )
                Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).also { bmp ->
                    for (x in 0 until size) {
                        for (y in 0 until size) {
                            bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "淘宝 · 扫码 / 一键授权登录",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRefresh) { Text("刷新") }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
            Text(
                text = state.tbQrHint ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))

            val qrContent = state.tbQrContent
            if (qrBitmap != null && !qrContent.isNullOrBlank()) {
                Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "淘宝登录二维码",
                    modifier = Modifier
                        .size(232.dp)
                        .background(androidx.compose.ui.graphics.Color.White),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { launchTaobaoAuth(context, qrContent) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("一键跳转淘宝确认登录")
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val ok = saveTbQrToGallery(context, qrBitmap)
                                Toast.makeText(
                                    context,
                                    if (ok) "已保存到相册，打开淘宝扫一扫 → 右下角相册选图即可" else "保存到相册失败",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("保存到相册") }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val ok = shareTbQrImage(context, qrBitmap)
                                if (!ok) {
                                    Toast.makeText(context, "分享失败，请改用保存到相册", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("分享二维码") }
                }
            } else {
                Spacer(Modifier.height(24.dp))
                Text("正在生成二维码…", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** 优先按 taobao:// 拉起官方淘宝 App 确认页，失败后尝试 tbopen:// 兜底 */
private fun launchTaobaoAuth(context: Context, qrContent: String) {
    val deepLink = if (qrContent.startsWith("https://", ignoreCase = true)) {
        "taobao://" + qrContent.substring("https://".length)
    } else if (qrContent.startsWith("http://", ignoreCase = true)) {
        "taobao://" + qrContent.substring("http://".length)
    } else {
        qrContent
    }
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink)).apply {
            setPackage("com.taobao.taobao")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return
    } catch (_: ActivityNotFoundException) {
    } catch (_: Exception) {
    }

    try {
        val fallbackUrl = "tbopen://m.taobao.com/tbopen/index.html?h5Url=${URLEncoder.encode(qrContent, "UTF-8")}"
        val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallbackIntent)
        return
    } catch (_: ActivityNotFoundException) {
    } catch (_: Exception) {
    }

    Toast.makeText(
        context,
        "未检测到淘宝 App，请点击「保存到相册」后用淘宝扫一扫，或分享到另一设备扫码",
        Toast.LENGTH_LONG,
    ).show()
}

/** 通过系统分享发送淘宝登录二维码 PNG（独立使用 tb_qr 缓存目录） */
private suspend fun shareTbQrImage(context: Context, bmp: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "tb_qr").apply { mkdirs() }
            val file = File(dir, "tb_login_qr.png")
            file.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "分享淘宝登录二维码").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) { context.startActivity(chooser) }
            true
        }.getOrDefault(false)
    }

/** 淘宝登录二维码存入系统相册 */
private suspend fun saveTbQrToGallery(context: Context, bmp: Bitmap): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val name = "tb_login_qr_${System.currentTimeMillis()}.png"
            MediaStore.Images.Media.insertImage(
                context.contentResolver,
                bmp,
                name,
                "淘宝登录二维码",
            ) != null
        } catch (_: Exception) {
            false
        }
    }
