package com.fengkao.timetable.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.fengkao.timetable.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 导出运行日志，给开发者定位问题。
 *
 * 只带环境信息（版本、机型、系统）和 AppLog 记录，不带账号密码、Cookie、课表内容。
 */
object LogExporter {

    const val DEVELOPER_EMAIL = "zzhouse666@gmail.com"

    fun export(context: Context): File? = runCatching {
        val dir = File(context.cacheDir, "logs").apply { mkdirs() }
        // 只留最近几份，避免占空间
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(Date())
        val out = File(dir, "nigong-log-$stamp.txt")
        out.writeText(buildString {
            appendLine("泥工运行日志")
            appendLine("导出时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())}")
            appendLine("版本：${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("包名：${context.packageName}")
            appendLine("机型：${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("系统：Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("ABI：${Build.SUPPORTED_ABIS.joinToString()}")
            val pickupStatus = runCatching {
                com.fengkao.timetable.data.pickup.PickupGraph.init(context.applicationContext)
                val creds = com.fengkao.timetable.data.pickup.PickupGraph.session.credentials.value
                com.fengkao.timetable.data.pickup.model.Platform.entries.joinToString(", ") { p ->
                    "${p.label}=${if (creds.containsKey(p)) "已登录" else "未登录"}"
                }
            }.getOrDefault("未初始化")
            appendLine("快递登录态：$pickupStatus")
            appendLine("────────────────────────────────")
            appendLine(AppLog.readAll().ifBlank { "（本次运行还没有日志）" })
        })
        out
    }.getOrNull()

    /** 拉起邮件客户端，把日志当附件发到开发者邮箱 */
    fun share(context: Context, file: File, subject: String = "泥工日志反馈") {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(DEVELOPER_EMAIL))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "请描述一下遇到的问题（什么时候、在哪个页面、点了什么）：\n\n")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "发送日志到 ${DEVELOPER_EMAIL}"))
        }
    }

    fun copyEmail(context: Context) {
        runCatching {
            val cm = context.getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("开发者邮箱", DEVELOPER_EMAIL))
        }
    }

    fun uriOf(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
