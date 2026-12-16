package com.fengkao.timetable.ui.widget

import android.app.Activity
import android.app.AppOpsManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark
import com.fengkao.timetable.ui.theme.SheetColor
import com.fengkao.timetable.data.life.CountdownCalculator
import com.fengkao.timetable.data.life.CountdownComputed
import com.fengkao.timetable.data.life.CountdownEvent
import com.fengkao.timetable.data.life.CountdownNotebook
import com.fengkao.timetable.data.life.CountdownStore
import com.fengkao.timetable.widget.WidgetBoardMode
import com.fengkao.timetable.widget.WidgetCommonActionsProvider
import com.fengkao.timetable.widget.WidgetCountdown2x2Provider
import com.fengkao.timetable.widget.WidgetCountdown4x2Provider
import com.fengkao.timetable.widget.WidgetData
import com.fengkao.timetable.widget.WidgetRenderer
import com.fengkao.timetable.widget.WidgetSchedule2x2Provider
import com.fengkao.timetable.widget.WidgetSchedule4x2Provider
import com.fengkao.timetable.widget.WidgetSchedule4x4GridProvider
import com.fengkao.timetable.widget.WidgetSchedule4x4ListProvider
import com.fengkao.timetable.widget.WidgetSnapshot
import com.fengkao.timetable.widget.WidgetWeekGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** 小部件更新引导版本号；递增此值可让已升级用户再次收到一次小部件引导 */
const val CURRENT_WIDGET_GUIDE_VERSION = 1

private data class WidgetPreviewBundle(
    val snap: WidgetSnapshot,
    val grid: WidgetWeekGrid,
    val countdowns: List<CountdownComputed>,
    val notebooks: List<CountdownNotebook>,
)

private fun demoCountdowns(): List<CountdownComputed> {
    val today = LocalDate.now()
    return listOf(
        CountdownEvent("demo1", "英语四六级", today.plusDays(18).toString(), notebookId = "exam", pinned = true, colorHex = 0xFF3B82F6L),
        CountdownEvent("demo2", "寒假放假", today.plusDays(34).toString(), notebookId = "life", colorHex = 0xFFF59E0BL),
        CountdownEvent("demo3", "期末考试周", today.plusDays(26).toString(), notebookId = "study", colorHex = 0xFFEC4899L),
        CountdownEvent("demo4", "相识纪念日", today.minusDays(444).toString(), notebookId = "anniversary", colorHex = 0xFF2E9F5BL),
    ).map { CountdownCalculator.compute(it) }
}

private data class WidgetCatalogEntry(
    val title: String,
    val sizeTag: String,
    val description: String,
    val recommended: Boolean,
    val provider: Class<out AppWidgetProvider>,
    val previewWidth: Dp?,
    val previewHeight: Dp,
    val renderPreview: (Context, WidgetPreviewBundle) -> RemoteViews,
)

private val WIDGET_CATALOG = listOf(
    WidgetCatalogEntry(
        title = "常用功能",
        sizeTag = "4×2",
        description = "左半 2×2 实时显示近期课程，右半一键直达学习通、空教室与身份码。",
        recommended = true,
        provider = WidgetCommonActionsProvider::class.java,
        previewWidth = null,
        previewHeight = 164.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderCommonActions(ctx, b.snap) },
    ),
    WidgetCatalogEntry(
        title = "当日课表（双行）",
        sizeTag = "4×2",
        description = "展示接下来 2 节课程与上课地点，今日上完自动预告明日课程。",
        recommended = true,
        provider = WidgetSchedule4x2Provider::class.java,
        previewWidth = null,
        previewHeight = 164.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderSchedule4x2(ctx, b.snap) },
    ),
    WidgetCatalogEntry(
        title = "倒数日总览",
        sizeTag = "4×2",
        description = "澎湃 OS 4 极微磨砂卡片，左侧展示置顶主事件，右侧平铺近期倒数日。",
        recommended = true,
        provider = WidgetCountdown4x2Provider::class.java,
        previewWidth = null,
        previewHeight = 156.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderCountdown4x2(ctx, b.countdowns, b.notebooks) },
    ),
    WidgetCatalogEntry(
        title = "倒数日小方块",
        sizeTag = "2×2",
        description = "聚焦置顶或最近一条重要日子，一目了然剩余/已过天数。",
        recommended = false,
        provider = WidgetCountdown2x2Provider::class.java,
        previewWidth = 172.dp,
        previewHeight = 172.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderCountdown2x2(ctx, b.countdowns, b.notebooks) },
    ),
    WidgetCatalogEntry(
        title = "课表小方块",
        sizeTag = "2×2",
        description = "紧凑小方块，专注展示下节课时间、教室与剩余节数。",
        recommended = false,
        provider = WidgetSchedule2x2Provider::class.java,
        previewWidth = 172.dp,
        previewHeight = 172.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderSchedule2x2(ctx, b.snap) },
    ),
    WidgetCatalogEntry(
        title = "今日课程纵览",
        sizeTag = "4×4",
        description = "超大卡片一次看清当日最多 4 节课程，适配当日课程较多的同学。",
        recommended = false,
        provider = WidgetSchedule4x4ListProvider::class.java,
        previewWidth = null,
        previewHeight = 290.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderSchedule4x4List(ctx, b.snap) },
    ),
    WidgetCatalogEntry(
        title = "周课表网格",
        sizeTag = "4×4",
        description = "马卡龙网格周视图，支持 < > 切半周、^ v 翻看第 9–10 节晚课。",
        recommended = false,
        provider = WidgetSchedule4x4GridProvider::class.java,
        previewWidth = null,
        previewHeight = 300.dp,
        renderPreview = { ctx, b -> WidgetRenderer.renderSchedule4x4Grid(ctx, b.grid, 0) },
    ),
)

private const val PERMISSION_INSTALL_SHORTCUT = "com.android.launcher.permission.INSTALL_SHORTCUT"
private const val MIUI_OP_INSTALL_SHORTCUT = 10017

private enum class ShortcutPermissionState {
    GRANTED,
    DENIED,
    UNKNOWN,
}

private fun isMiuiDevice(): Boolean {
    val brand = Build.BRAND.orEmpty()
    val manufacturer = Build.MANUFACTURER.orEmpty()
    if (
        manufacturer.equals("Xiaomi", ignoreCase = true) ||
        brand.equals("Xiaomi", ignoreCase = true) ||
        brand.equals("Redmi", ignoreCase = true) ||
        brand.equals("POCO", ignoreCase = true)
    ) {
        return true
    }
    return runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val get = cls.getMethod("get", String::class.java)
        (get.invoke(null, "ro.miui.ui.version.name") as? String)?.isNotBlank() == true
    }.getOrDefault(false)
}

private fun checkShortcutPermission(context: Context): ShortcutPermissionState {
    if (!isMiuiDevice()) return ShortcutPermissionState.GRANTED
    return runCatching {
        val mgr = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return@runCatching ShortcutPermissionState.UNKNOWN
        val method = AppOpsManager::class.java.getMethod(
            "checkOpNoThrow",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            String::class.java,
        )
        val mode = method.invoke(mgr, MIUI_OP_INSTALL_SHORTCUT, Process.myUid(), context.packageName) as Int
        if (mode == AppOpsManager.MODE_ALLOWED) ShortcutPermissionState.GRANTED else ShortcutPermissionState.DENIED
    }.getOrDefault(ShortcutPermissionState.UNKNOWN)
}

private fun openShortcutPermissionSettings(context: Context): Boolean {
    val candidates = listOf(
        Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity",
            )
            putExtra("extra_pkgname", context.packageName)
        },
        Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            putExtra("extra_pkgname", context.packageName)
        },
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        },
    )
    for (intent in candidates) {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        if (launched) return true
    }
    return false
}

/** 尝试调用 Android 系统原生「添加到桌面」确认弹窗；若当前桌面不支持则回退展示手动指引 */
internal fun requestPinWidget(
    context: Context,
    provider: Class<out AppWidgetProvider>,
    preview: RemoteViews? = null,
    showToast: Boolean = true,
    onFallbackManual: () -> Unit,
) {
    val mgr = context.getSystemService(AppWidgetManager::class.java)
    if (mgr != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && mgr.isRequestPinAppWidgetSupported) {
        val extras = preview?.let { rv ->
            Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, rv) }
        }
        val requested = runCatching {
            mgr.requestPinAppWidget(ComponentName(context, provider), extras, null)
        }.getOrDefault(false)
        if (requested) {
            if (showToast) {
                Toast.makeText(context, "请在系统弹窗中确认添加到桌面", Toast.LENGTH_SHORT).show()
            }
            return
        }
    }
    onFallbackManual()
}

/** 泥工桌面小部件中心：展示全部 7 款澎湃 OS 4 极微磨砂桌面小部件实时预览并一键添加到桌面 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetCenterSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showManualTip by remember { mutableStateOf(false) }
    var pendingPermissionEntry by remember { mutableStateOf<WidgetCatalogEntry?>(null) }
    var pendingPinAfterSettings by remember { mutableStateOf<WidgetCatalogEntry?>(null) }
    var pinAttemptEntry by remember { mutableStateOf<WidgetCatalogEntry?>(null) }
    var pinAttemptStartMs by remember { mutableLongStateOf(0L) }

    val previewData by produceState<WidgetPreviewBundle?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            val loaded = runCatching { WidgetData.load(context) }.getOrNull()
            val snap = if (loaded == null || loaded.board.mode == WidgetBoardMode.NO_DATA) {
                WidgetData.demoSnapshot()
            } else {
                loaded
            }
            val loadedGrid = runCatching { WidgetData.loadGrid(context, 0) }.getOrNull()
            val grid = if (loadedGrid == null || loadedGrid.weekLabel == "课程表") {
                WidgetData.demoWeekGrid()
            } else {
                loadedGrid
            }
            val cds = runCatching { CountdownStore.loadComputedSync(context) }.getOrNull().orEmpty()
                .ifEmpty { demoCountdowns() }
            val nbs = runCatching { CountdownStore.loadNotebooksSync(context) }.getOrNull().orEmpty()
                .ifEmpty { CountdownCalculator.DEFAULT_NOTEBOOKS }
            WidgetPreviewBundle(snap, grid, cds, nbs)
        }
    }

    fun triggerPin(entry: WidgetCatalogEntry, showToast: Boolean = true) {
        val previewRv = previewData?.let { entry.renderPreview(context, it) }
        requestPinWidget(
            context = context,
            provider = entry.provider,
            preview = previewRv,
            showToast = showToast,
        ) {
            showManualTip = true
        }
    }

    fun launchPermissionSettingsWithTip(entry: WidgetCatalogEntry) {
        pendingPinAfterSettings = entry
        if (openShortcutPermissionSettings(context)) {
            Toast.makeText(context, "请开启「桌面快捷方式」权限后返回，将自动添加到桌面", Toast.LENGTH_LONG).show()
        } else {
            pendingPinAfterSettings = null
            showManualTip = true
        }
    }

    val shortcutPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val entry = pendingPermissionEntry ?: return@rememberLauncherForActivityResult
        pendingPermissionEntry = null
        if (checkShortcutPermission(context) == ShortcutPermissionState.GRANTED) {
            triggerPin(entry, showToast = true)
        } else {
            launchPermissionSettingsWithTip(entry)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver

            // 1) 从「桌面快捷方式」权限设置页返回：若已放行则延迟等窗口恢复焦点后自动添加
            val fromSettings = pendingPinAfterSettings
            if (fromSettings != null) {
                pendingPinAfterSettings = null
                if (checkShortcutPermission(context) != ShortcutPermissionState.DENIED) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        triggerPin(fromSettings, showToast = true)
                    }, 260L)
                } else {
                    Toast.makeText(
                        context,
                        "尚未开启「桌面快捷方式」权限，开启后重试或长按桌面手动添加",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                return@LifecycleEventObserver
            }

            // 2) 当状态无法提前读出时，小米被拒会毫秒级静默退出 AddItemActivity 回到本页
            val attempt = pinAttemptEntry
            val startMs = pinAttemptStartMs
            if (attempt != null && startMs > 0L) {
                pinAttemptEntry = null
                pinAttemptStartMs = 0L
                val elapsed = SystemClock.elapsedRealtime() - startMs
                if (isMiuiDevice() && elapsed in 1L..350L) {
                    launchPermissionSettingsWithTip(attempt)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SheetColor,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "泥工桌面小部件",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                    )
                    Text(
                        "澎湃 OS 4 极微磨砂质感，不透壁纸更清晰",
                        fontSize = 12.5.sp,
                        color = InkGray,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, "关闭", tint = InkMid)
                }
            }

            Spacer(Modifier.height(10.dp))

            val data = previewData
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WIDGET_CATALOG.forEach { item ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .appleGlassCard(corner = 20.dp, bgColor = CardWhite)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                item.title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkDark,
                            )
                            Text(
                                item.sizeTag,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = InkMid,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (IsDark) Color(0xFF2B2D38) else Color(0xFFEEF1F6))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                            if (item.recommended) {
                                Text(
                                    "推荐",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BrandGreen,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BrandGreenSoft)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }

                        Text(
                            item.description,
                            fontSize = 12.5.sp,
                            color = InkMid,
                            lineHeight = 18.sp,
                        )

                        // 模拟桌面浅灰/深海壁纸底，衬出澎湃 OS 4 极微磨砂卡片质感
                        if (data != null) {
                            val rv = remember(item.title, data) {
                                item.renderPreview(context, data)
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (IsDark) Color(0xFF10131C) else Color(0xFFDCE4F0))
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                val previewMod = if (item.previewWidth != null) {
                                    Modifier.width(item.previewWidth).height(item.previewHeight)
                                } else {
                                    Modifier.fillMaxWidth().height(item.previewHeight)
                                }
                                SafeRemoteWidgetPreview(remoteViews = rv, modifier = previewMod)
                            }
                        }

                        Button(
                            onClick = {
                                when (checkShortcutPermission(context)) {
                                    ShortcutPermissionState.DENIED -> {
                                        // 先直接向系统申请桌面快捷方式权限，不通过再跳设置页并在返回时自动添加
                                        pendingPermissionEntry = item
                                        runCatching {
                                            shortcutPermLauncher.launch(PERMISSION_INSTALL_SHORTCUT)
                                        }.onFailure {
                                            pendingPermissionEntry = null
                                            launchPermissionSettingsWithTip(item)
                                        }
                                    }
                                    ShortcutPermissionState.GRANTED -> {
                                        triggerPin(item, showToast = true)
                                    }
                                    ShortcutPermissionState.UNKNOWN -> {
                                        pinAttemptEntry = item
                                        pinAttemptStartMs = SystemClock.elapsedRealtime()
                                        triggerPin(item, showToast = !isMiuiDevice())
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandGreen,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Icon(Icons.Outlined.AddToHomeScreen, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("添加到桌面", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showManualTip) {
        AlertDialog(
            onDismissRequest = { showManualTip = false },
            containerColor = CardWhite,
            title = { Text("手动添加桌面小部件") },
            text = {
                Text(
                    "当前系统桌面暂不支持直接应用内弹窗添加，请按以下步骤操作：\n\n" +
                        "1. 返回手机桌面，长按空白区域（或双指捏合）\n" +
                        "2. 点底部「添加小部件 / 微件」\n" +
                        "3. 搜索或找到「泥工」，拖放所需尺寸小部件到桌面",
                    color = InkMid,
                    fontSize = 13.5.sp,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showManualTip = false }) {
                    Text("我知道了", color = BrandGreen)
                }
            },
        )
    }
}

/** 安全承载 RemoteViews 实时预览：若桌面布局膨胀异常则兜底文字提示，避免整页闪退 */
@Composable
internal fun SafeRemoteWidgetPreview(
    remoteViews: RemoteViews,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            FrameLayout(ctx).apply {
                addPreviewSafely(this, remoteViews)
            }
        },
        update = { container ->
            addPreviewSafely(container, remoteViews)
        },
    )
}

private fun addPreviewSafely(container: FrameLayout, rv: RemoteViews) {
    container.removeAllViews()
    val applied = runCatching { rv.apply(container.context, container) }.getOrNull()
    if (applied != null) {
        container.addView(applied)
    } else {
        container.addView(
            TextView(container.context).apply {
                text = "小部件预览加载失败，可直接添加到桌面查看"
                textSize = 12f
                gravity = Gravity.CENTER
            }
        )
    }
}

/** 在引导步骤与更新弹窗内复用：直观展示「常用功能 4×2」与「当日课表 4×2」液态玻璃小部件实时预览 */
@Composable
internal fun WidgetHighlightPreviewStrip(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val snap by produceState<WidgetSnapshot?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            val loaded = runCatching { WidgetData.load(context) }.getOrNull()
            if (loaded == null || loaded.board.mode == WidgetBoardMode.NO_DATA) {
                WidgetData.demoSnapshot()
            } else {
                loaded
            }
        }
    }
    val curSnap = snap ?: return
    val rvCommon = remember(curSnap) { WidgetRenderer.renderCommonActions(context, curSnap) }
    val rvToday = remember(curSnap) { WidgetRenderer.renderSchedule4x2(context, curSnap) }
    val frameBg = if (IsDark) Color(0xFF10131C) else Color(0xFFDCE4F0)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(frameBg)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("常用功能 · 4×2（推荐）", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
            SafeRemoteWidgetPreview(
                remoteViews = rvCommon,
                modifier = Modifier.fillMaxWidth().height(148.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(frameBg)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("当日课表 / 明日预告 · 4×2", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = InkMid)
            SafeRemoteWidgetPreview(
                remoteViews = rvToday,
                modifier = Modifier.fillMaxWidth().height(148.dp),
            )
        }
    }
}

/** 老用户更新后的单次弹窗：指引添加「常用功能」与「当日课表」小部件并直接展示真实预览 */
@Composable
fun WidgetGuideDialog(
    onOpenWidgetCenter: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.90f)
                .appleGlassCard(corner = 24.dp, bgColor = CardWhite)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(BrandGreenSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Widgets, null, tint = BrandGreen, modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("全新澎湃 OS 4 风格桌面小部件", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    Text("把课表、倒数日与常用工具搬到桌面", fontSize = 12.sp, color = InkGray)
                }
            }

            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WidgetHighlightPreviewStrip()

                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (IsDark) Color(0xFF242632) else Color(0xFFF3F6FB))
                        .border(0.5.dp, Hairline, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("还提供倒数日 2×2/4×2、课表小方块、今日纵览与周课表网格：", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                    Text(
                        "点下方按钮可浏览全部 7 款实时预览并一键添加到桌面。",
                        fontSize = 12.sp,
                        color = InkMid,
                        lineHeight = 18.sp,
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text("暂不添加", color = InkGray)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onOpenWidgetCenter,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                ) {
                    Text("添加桌面小部件", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
