package com.fengkao.timetable.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.CardWhite

/**
 * 通用白卡：登录表单、引导页的进度块都用它。
 *
 * 原来定义在喝水页里（ui/water），那两个页面已经整体删掉，
 * 这里留一份最简实现，避免为了一张卡片把业务页再引回来。
 */
@Composable
fun AppCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().appleGlassCard(corner = 20.dp, bgColor = CardWhite)
            .padding(18.dp),
        content = content,
    )
}

/** 一行内联提示（成功/失败/说明），可带一个「重试」 */
@Composable
fun InlineMessage(
    message: String?,
    error: Boolean,
    retry: Boolean = false,
    enabled: Boolean = true,
    onRetry: () -> Unit = {},
) {
    if (message == null) return
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(
                if (error) MaterialTheme.colorScheme.errorContainer
                else MaterialTheme.colorScheme.primaryContainer
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            message,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        if (retry) {
            TextButton(onClick = onRetry, enabled = enabled) { Text("重试", fontSize = 12.sp) }
        }
    }
}
