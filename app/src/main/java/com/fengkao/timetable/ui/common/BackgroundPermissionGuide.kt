package com.fengkao.timetable.ui.common

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fengkao.timetable.ui.profile.DangerFg
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid

/**
 * 全安卓品牌「后台无限制电池权限」识别、一键申请与品牌自启动引导。
 */
enum class PhoneBrandGroup(
    val displayName: String,
    val steps: List<String>,
) {
    XIAOMI(
        displayName = "小米 / Redmi / POCO（澎湃 / MIUI）",
        steps = listOf(
            "1. 点击下方「一键申请忽略电池优化」并允许",
            "2. 再点「前往本机品牌后台/自启动设置」→ 打开「自启动」",
            "3. 系统设置 → 省电与电池 / 应用管理 → 泥工 → 省电策略设为「无限制」",
            "4. 建议在最近任务下滑卡片锁定泥工，避免夜间被内存清理",
        ),
    ),
    HUAWEI(
        displayName = "华为（HarmonyOS / EMUI）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」设为允许",
            "2. 打开手机管家 / 设置 → 应用 → 应用启动管理 → 找到「泥工」",
            "3. 关闭「自动管理」，改为「手动管理」并全选允许自启动、关联启动、后台活动",
        ),
    ),
    HONOR(
        displayName = "荣耀（MagicOS）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」设为允许",
            "2. 设置 → 应用 → 应用启动管理 → 找到「泥工」",
            "3. 关闭「自动管理」，开启「允许自启动」「允许后台活动」",
        ),
    ),
    OPPO(
        displayName = "OPPO / 一加 / 真我（ColorOS / RealmeUI）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」设为允许",
            "2. 设置 → 应用 → 应用管理 → 泥工 → 耗电管理：开启「允许完全后台行为」及「允许后台运行」",
            "3. 同一页面或手机管家 → 权限隐私 → 自启动管理中开启「泥工」",
        ),
    ),
    VIVO(
        displayName = "vivo / iQOO（OriginOS / FuntouchOS）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」设为允许",
            "2. 设置 → 电池 → 后台耗电管理（或应用详情 → 耗电）→ 将「泥工」设为「允许后台高耗电」",
            "3. i 管家 → 应用管理 → 权限管理 → 自启动：打开「泥工」",
        ),
    ),
    SAMSUNG(
        displayName = "三星（OneUI）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」并允许",
            "2. 设置 → 应用程序 → 泥工 → 电池 → 选择「不受限制」",
            "3. 设置 → 电池和设备维护 → 电池 → 后台使用限制 → 确认未把「泥工」放进休眠应用",
        ),
    ),
    MEIZU(
        displayName = "魅族（Flyme）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」并允许",
            "2. 手机管家 → 权限管理 → 后台管理 → 将「泥工」设为「允许后台运行」",
        ),
    ),
    LENOVO_MOTO(
        displayName = "联想 / 摩托罗拉（ZUI / MyUX）",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」并允许",
            "2. 设置 → 应用管理 → 泥工 → 电池 → 设为「无限制」",
            "3. 若有「自启动 / 后台保护」开关请一并打开",
        ),
    ),
    AOSP(
        displayName = "原生 / 其他安卓机型",
        steps = listOf(
            "1. 点击「一键申请忽略电池优化」设为「允许 / 不受限制」",
            "2. 若系统安全中心另有「自启动」或「后台高耗电」开关，请同步放行「泥工」",
        ),
    ),
    ;

    companion object {
        fun detectCurrent(): PhoneBrandGroup {
            val brand = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
            return when {
                brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") || brand.contains("blackshark") -> XIAOMI
                brand.contains("honor") -> HONOR
                brand.contains("huawei") -> HUAWEI
                brand.contains("oppo") || brand.contains("oneplus") || brand.contains("realme") -> OPPO
                brand.contains("vivo") || brand.contains("iqoo") -> VIVO
                brand.contains("samsung") -> SAMSUNG
                brand.contains("meizu") -> MEIZU
                brand.contains("lenovo") || brand.contains("motorola") || brand.contains("zuk") -> LENOVO_MOTO
                else -> AOSP
            }
        }
    }
}

object BackgroundPermissionHelper {
    private const val PREFS_NAME = "bg_perm_guide_prefs"
    private const val KEY_DISMISSED = "battery_guide_dismissed"

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    fun shouldAutoPrompt(context: Context): Boolean {
        if (isBatteryOptimizationIgnored(context)) return false
        return !context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISMISSED, false)
    }

    fun markDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DISMISSED, true)
            .apply()
    }

    fun requestIgnoreBatteryOptimization(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val direct = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, direct)) return

            val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, listIntent)) return
        }
        openAppDetails(context)
    }

    fun openOemBackgroundSettings(context: Context) {
        val brand = PhoneBrandGroup.detectCurrent()
        val pkg = context.packageName
        val candidates = when (brand) {
            PhoneBrandGroup.XIAOMI -> listOf(
                Intent().apply {
                    component = ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                },
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
                Intent().apply {
                    component = ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
                    putExtra("package_name", pkg)
                    putExtra("package_label", "泥工")
                },
            )
            PhoneBrandGroup.HUAWEI -> listOf(
                Intent().apply {
                    component = ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
                },
                Intent().apply {
                    component = ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity")
                },
            )
            PhoneBrandGroup.HONOR -> listOf(
                Intent().apply {
                    component = ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")
                },
            )
            PhoneBrandGroup.OPPO -> listOf(
                Intent().apply {
                    component = ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity")
                },
            )
            PhoneBrandGroup.VIVO -> listOf(
                Intent().apply {
                    component = ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
                },
                Intent().apply {
                    component = ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
                },
                Intent().apply {
                    component = ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
                },
            )
            PhoneBrandGroup.SAMSUNG -> listOf(
                Intent().apply {
                    component = ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
                },
                Intent().apply {
                    component = ComponentName("com.samsung.android.sm_cn", "com.samsung.android.sm.ui.ram.AutoRunActivity")
                },
            )
            PhoneBrandGroup.MEIZU -> listOf(
                Intent("com.meizu.safe.security.SHOW_APPSEC").apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    putExtra("packageName", pkg)
                },
            )
            PhoneBrandGroup.LENOVO_MOTO -> listOf(
                Intent().apply {
                    component = ComponentName("com.zui.safecenter", "com.lenovo.safecenter.MainTab.LeSafeMainActivity")
                },
            )
            PhoneBrandGroup.AOSP -> emptyList()
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(context, intent)) return
        }

        if (openAppDetails(context)) {
            Toast.makeText(context, "请在「应用详情 → 电池/省电策略」设为无限制", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "请前往系统设置 → 应用管理 → 泥工 → 电池中设为无限制", Toast.LENGTH_LONG).show()
        }
    }

    private fun openAppDetails(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return tryStart(context, intent)
    }

    private fun tryStart(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

/**
 * 全安卓品牌通用的「后台无限制电池权限」申请与引导弹窗。
 */
@Composable
fun BackgroundPermissionGuideDialog(
    visible: Boolean,
    showDontAskAgain: Boolean = false,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val detectedBrand = remember { PhoneBrandGroup.detectCurrent() }
    var previewBrand by remember { mutableStateOf(detectedBrand) }
    var batteryIgnored by remember { mutableStateOf(BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryIgnored = BackgroundPermissionHelper.isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                "后台保活与电池权限引导",
                fontWeight = FontWeight.Bold,
                color = InkDark,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (batteryIgnored) BrandGreenSoft else Color(0x14D97706))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "识别机型：${detectedBrand.displayName}",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InkDark,
                        )
                        Text(
                            if (batteryIgnored) "系统电池优化：已设为无限制 / 允许忽略 ✓"
                            else "系统电池优化：尚未放行（后台易被冻结掉线或漏闹钟）",
                            fontSize = 11.5.sp,
                            color = if (batteryIgnored) BrandGreen else DangerFg,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                Text(
                    "查看其他品牌设置路径：",
                    fontSize = 11.5.sp,
                    color = InkGray,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PhoneBrandGroup.entries.forEach { brand ->
                        val shortLabel = when (brand) {
                            PhoneBrandGroup.XIAOMI -> "小米/澎湃"
                            PhoneBrandGroup.HUAWEI -> "华为"
                            PhoneBrandGroup.HONOR -> "荣耀"
                            PhoneBrandGroup.OPPO -> "OPPO/一加/真我"
                            PhoneBrandGroup.VIVO -> "vivo/iQOO"
                            PhoneBrandGroup.SAMSUNG -> "三星"
                            PhoneBrandGroup.MEIZU -> "魅族"
                            PhoneBrandGroup.LENOVO_MOTO -> "联想/摩托"
                            PhoneBrandGroup.AOSP -> "原生/其他"
                        }
                        FilterChip(
                            selected = previewBrand == brand,
                            onClick = { previewBrand = brand },
                            label = { Text(shortLabel, fontSize = 11.5.sp) },
                        )
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x0D64748B))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        previewBrand.displayName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkDark,
                    )
                    previewBrand.steps.forEach { step ->
                        Text(step, fontSize = 12.sp, lineHeight = 18.sp, color = InkMid)
                    }
                }

                Button(
                    onClick = { BackgroundPermissionHelper.requestIgnoreBatteryOptimization(context) },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (batteryIgnored) "已允许忽略电池优化 ✓（可再次核查）" else "一键申请忽略电池优化")
                }

                OutlinedButton(
                    onClick = { BackgroundPermissionHelper.openOemBackgroundSettings(context) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("前往本机品牌自启动 / 省电设置", color = BrandGreen)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("我知道了", color = BrandGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = if (showDontAskAgain) {
            {
                TextButton(
                    onClick = {
                        BackgroundPermissionHelper.markDismissed(context)
                        onDismiss()
                    },
                ) { Text("不再提示", color = InkGray) }
            }
        } else null,
    )
}
