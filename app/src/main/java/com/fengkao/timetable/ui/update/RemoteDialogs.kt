package com.fengkao.timetable.ui.update

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.BuildConfig
import com.fengkao.timetable.data.remote.RemoteNotice
import com.fengkao.timetable.data.update.UpdateInfo
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid

/**
 * 更新弹窗：根据 update.txt 中的 `force` 字段区分强制更新与可选更新。
 * - `force = true`：正常仅提供「下载并安装」和「退出泥工」，仅下载失败后允许「稍后」防困死；
 * - `force = false`（缺省）：提供「忽略此版本」「稍后再说」「下载并安装」，非下载中允许关闭。
 *
 * 点「下载并安装」→ App 带坚果云认证直接下载 APK → 交给系统安装器；链接同时复制到剪贴板兜底。
 */
@Composable
fun ForceUpdateDialog(
    info: UpdateInfo,
    downloading: Boolean,
    progress: Int,
    statusText: String? = null,
    error: String?,
    manualHint: Boolean,
    onUpdate: () -> Unit,
    onCopyLink: () -> Unit,
    onConfirmCopied: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: () -> Unit,
    onExit: () -> Unit,
) {
    val isForce = info.force
    val canDismissOptional = !isForce && !downloading
    val canEscapeForceFailure = isForce && !downloading && !error.isNullOrBlank()
    AlertDialog(
        onDismissRequest = {
            when {
                canDismissOptional -> onDismiss()
                canEscapeForceFailure -> onSkip()
            }
        },
        containerColor = CardWhite,
        shape = RoundedCornerShape(20.dp),
        title = {
            Column {
                Text(
                    if (isForce) "需要更新到 ${info.version}" else "发现新版本 ${info.version}",
                    color = InkDark, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                Text("当前版本 ${BuildConfig.VERSION_NAME}", color = InkGray, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isForce) "本次为强制更新，更新后才能继续使用。" else "发现新版本，可按需选择更新。",
                    color = InkDark, fontSize = 14.sp,
                )
                if (info.notes.isNotBlank()) {
                    Text(
                        cleanNotes(info.notes),
                        color = InkMid, fontSize = 13.sp, lineHeight = 20.sp,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                    )
                }
                when {
                    downloading -> Text(
                        statusText?.takeIf { it.isNotBlank() }
                            ?: if (progress > 0) "正在下载更新包… $progress%" else "正在连接下载…",
                        color = BrandGreen, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    )
                    !error.isNullOrBlank() -> Text(error, color = DangerFg, fontSize = 12.5.sp, lineHeight = 18.sp)
                    else -> Text(
                        "点下面的按钮下载安装包，下载完成后按提示安装即可（需要允许安装未知应用）。",
                        color = InkGray, fontSize = 12.sp, lineHeight = 18.sp,
                    )
                }
                Text(
                    "下载失败可点这里复制链接",
                    color = InkGray, fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp).clickable(onClick = onCopyLink),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onUpdate, enabled = !downloading) {
                Text(
                    when {
                        downloading && progress > 0 -> "下载中 $progress%"
                        downloading -> "正在连接…"
                        !error.isNullOrBlank() -> "重新下载"
                        else -> "下载并安装"
                    },
                    color = if (downloading) InkGray else BrandGreen,
                    fontWeight = FontWeight.Medium,
                )
            }
        },
        dismissButton = {
            Row {
                if (isForce) {
                    if (canEscapeForceFailure) {
                        TextButton(onClick = onSkip) { Text("稍后", color = InkMid) }
                    }
                    TextButton(onClick = onExit) { Text("退出泥工", color = DangerFg) }
                } else {
                    TextButton(onClick = onSkip, enabled = !downloading) {
                        Text("忽略此版本", color = InkGray)
                    }
                    TextButton(onClick = onDismiss, enabled = !downloading) {
                        Text("稍后再说", color = InkMid)
                    }
                }
            }
        },
    )

    if (manualHint) {
        AlertDialog(
            onDismissRequest = onConfirmCopied,
            containerColor = CardWhite,
            shape = RoundedCornerShape(20.dp),
            title = { Text("更新链接已复制", color = InkDark, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "已复制下载链接，可直接粘贴到浏览器下载安装包；也可以点上方「重新下载」自动测速切换线路。",
                    color = InkMid, fontSize = 14.sp, lineHeight = 21.sp,
                )
            },
            confirmButton = { TextButton(onClick = onConfirmCopied) { Text("知道了", color = BrandGreen) } },
        )
    }
}

/** 公告弹窗：点「知道了」后记住这条，直到公告文本（或 id）变化才会再出现 */
@Composable
fun AnnouncementDialog(
    notice: RemoteNotice,
    onClose: () -> Unit,
) {
    AlertDialog(
        // 只认弹窗内的按钮：点四周空白、按返回键都不会关
        onDismissRequest = {},
        containerColor = CardWhite,
        shape = RoundedCornerShape(20.dp),
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        title = { Text(notice.title, color = InkDark, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                notice.text,
                color = InkMid, fontSize = 14.sp, lineHeight = 22.sp,
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
            )
        },
        // 只留一个按钮：两个按钮做同一件事只会让人犹豫点哪个
        confirmButton = { TextButton(onClick = onClose) { Text("知道了", color = BrandGreen) } },
    )
}
