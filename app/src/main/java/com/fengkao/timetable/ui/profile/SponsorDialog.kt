package com.fengkao.timetable.ui.profile

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.fengkao.timetable.R
import com.fengkao.timetable.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一赞助引导弹窗（与「我的」首页入口及每百次启动自动提醒共用同一组件）：
 * - [milestoneCount] 非空时（满 100/200/300… 次启动），主文案精确显示百次纪念提醒；
 * - 为空时（手动从「我的」首页打开），显示温和的自愿支持说明并附带累计启动次数。
 */
@Composable
fun SponsorDialog(
    milestoneCount: Int?,
    launchCount: Int,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }

    val mainCopy = if (milestoneCount != null) {
        "你已经启动了${milestoneCount}次“泥工”啦，请作者喝杯奶茶吧~"
    } else {
        "泥工永久免费开源无广告，欢迎请作者喝杯奶茶吧~"
    }
    val subCopy = when {
        milestoneCount != null -> "完全自愿、量力而行，感谢一路陪伴~"
        launchCount > 0 -> "已陪伴你启动 $launchCount 次 · 完全自愿，量力而行"
        else -> "全部功能永久免费开放 · 完全自愿，量力而行"
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = CardWhite,
            tonalElevation = 0.dp,
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Hairline, RoundedCornerShape(24.dp)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(BrandGreenSoft)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        Icons.Outlined.LocalCafe,
                        contentDescription = null,
                        tint = BrandGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (milestoneCount != null) "第 $milestoneCount 次相遇" else "支持泥工",
                        color = BrandGreen,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = mainCopy,
                    color = InkDark,
                    fontSize = 18.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(6.dp))

                Text(
                    text = subCopy,
                    color = InkGray,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(16.dp))

                // 固定浅色容器承托微信赞赏码，保证深色模式下也能清晰识别
                Box(
                    modifier = Modifier
                        .size(216.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF1E1E1E))
                        .border(1.dp, Hairline, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_sponsor_wechat),
                        contentDescription = "微信赞赏码",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = {
                        if (saving) return@Button
                        saving = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { saveSponsorQrToGallery(context) }
                            saving = false
                            if (!ok) {
                                Toast.makeText(context, "保存图片失败，可截图后在微信扫一扫相册选图", Toast.LENGTH_SHORT).show()
                                return@launch
                            }
                            val opened = openWechatScanner(context)
                            if (opened) {
                                Toast.makeText(context, "赞赏码已存相册，可直接从相册选取扫描", Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(context, "赞赏码已保存到相册，打开微信「扫一扫」选取即可", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    enabled = !saving,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            Icons.Outlined.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("保存赞赏码并打开微信", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            if (saving) return@TextButton
                            saving = true
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { saveSponsorQrToGallery(context) }
                                saving = false
                                Toast.makeText(
                                    context,
                                    if (ok) "赞赏码已保存到系统相册" else "保存失败，请直接截图",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("仅保存图片", fontSize = 13.sp, color = InkMid)
                    }

                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (milestoneCount != null) "下次再说" else "关闭",
                            fontSize = 13.sp,
                            color = InkGray,
                        )
                    }
                }
            }
        }
    }
}

/** 将内置微信赞赏码原图无损存入系统相册 */
private fun saveSponsorQrToGallery(context: Context): Boolean = runCatching {
    val resolver = context.applicationContext.contentResolver
    val fileName = "nigong_sponsor_wechat_${System.currentTimeMillis()}.jpg"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/泥工")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        try {
            resolver.openOutputStream(uri)?.use { out ->
                context.resources.openRawResource(R.drawable.ic_sponsor_wechat).use { input ->
                    input.copyTo(out)
                }
            } ?: return@runCatching false
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (t: Throwable) {
            resolver.delete(uri, null, null)
            throw t
        }
    } else {
        // Android 8–9 走兼容插入接口，避免额外申请外部存储权限
        val bmp = BitmapFactory.decodeResource(context.resources, R.drawable.ic_sponsor_wechat)
            ?: return@runCatching false
        @Suppress("DEPRECATION")
        MediaStore.Images.Media.insertImage(resolver, bmp, "泥工微信赞赏码", "感谢支持泥工") != null
    }
}.getOrDefault(false)

/** 优先拉起微信扫一扫入口，部分机型限制直达时平稳回退打开微信主界面 */
private fun openWechatScanner(context: Context): Boolean {
    val pm = context.packageManager
    val scanIntent = pm.getLaunchIntentForPackage("com.tencent.mm")?.apply {
        putExtra("LauncherUI.From.Scaner.Shortcut", true)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    if (scanIntent != null && runCatching { context.startActivity(scanIntent) }.isSuccess) {
        return true
    }
    val fallback = pm.getLaunchIntentForPackage("com.tencent.mm")?.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return fallback != null && runCatching { context.startActivity(fallback) }.isSuccess
}
