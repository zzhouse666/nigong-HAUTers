package com.fengkao.timetable.ui.life

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.fengkao.timetable.data.life.CampusMapData
import com.fengkao.timetable.data.life.CampusPoi
import com.fengkao.timetable.data.life.CampusZone
import com.fengkao.timetable.data.life.PoiCategory
import com.fengkao.timetable.data.remote.RemoteUrls
import com.fengkao.timetable.ui.glass.appleGlassCard
import com.fengkao.timetable.ui.theme.BrandGreen
import com.fengkao.timetable.ui.theme.BrandGreenSoft
import com.fengkao.timetable.ui.theme.CardWhite
import com.fengkao.timetable.ui.theme.Hairline
import com.fengkao.timetable.ui.theme.InkDark
import com.fengkao.timetable.ui.theme.InkGray
import com.fengkao.timetable.ui.theme.InkMid
import com.fengkao.timetable.ui.theme.IsDark
import com.fengkao.timetable.ui.theme.appBackground
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

private data class WalkingPlan(
    val distanceMeters: Int,
    val durationMinutes: Int,
)

/**
 * 校内高德地图应用内不跳转导航（莲花街校区）：
 * 高德 JS API 2.0 负责校内框定区域瓦片、实时定位蓝点+设备朝向扇区与步行轨迹；
 * 点击右侧列表或地图标记点后先展开目的地卡片，用户确认后仅从「当前我的位置」发起步行导航，
 * 默认正北朝上，右侧指南针按钮可随时切换「正北朝上 / 朝向朝前」。
 */
@Composable
internal fun CampusMapScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val isDark = IsDark
    val amapKey = remember { RemoteUrls.AMAP_JS_KEY }
    val amapSecurity = remember { RemoteUrls.AMAP_JS_SECURITY }
    val hasAmapKey = amapKey.isNotBlank()

    val campus = CampusZone.LIANHUA
    var category by rememberSaveable { mutableStateOf(PoiCategory.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedPoiId by remember { mutableStateOf<String?>(null) }
    var userLoc by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var showDirectory by remember { mutableStateOf(!hasAmapKey) }
    var headingUp by rememberSaveable { mutableStateOf(false) }
    var deviceHeading by remember { mutableFloatStateOf(0f) }

    var mapReady by remember { mutableStateOf(false) }
    var mapError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var locating by remember { mutableStateOf(false) }
    var routing by remember { mutableStateOf(false) }
    var walkingPlan by remember { mutableStateOf<WalkingPlan?>(null) }
    var navHint by remember { mutableStateOf<String?>(null) }
    var pendingNavPoiId by remember { mutableStateOf<String?>(null) }
    var pendingHeadingUp by remember { mutableStateOf(false) }

    val filteredPois = remember(campus, category, query) {
        CampusMapData.byCampus(campus, category, query)
    }
    val selectedPoi = remember(selectedPoiId) {
        CampusMapData.POIS.firstOrNull { it.id == selectedPoiId }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun pushPoisToMap(wv: WebView?, pois: List<CampusPoi>, zone: CampusZone) {
        if (wv == null) return
        val arr = JSONArray()
        pois.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("shortName", p.name.substringBefore("（").take(10))
                    put("lng", p.lng)
                    put("lat", p.lat)
                },
            )
        }
        val arg = JSONObject.quote(arr.toString())
        wv.evaluateJavascript("window.renderCampusPois($arg, ${zone.centerLng}, ${zone.centerLat});", null)
    }

    fun selectPoiForCard(poi: CampusPoi, fromList: Boolean) {
        selectedPoiId = poi.id
        walkingPlan = null
        routing = false
        navHint = null
        if (fromList) showDirectory = false
        webViewRef?.evaluateJavascript("window.clearRoute();", null)
        webViewRef?.evaluateJavascript("window.selectBuilding('${poi.id}', ${poi.lng}, ${poi.lat});", null)
    }

    fun launchWalkingFromCurrentLocation(target: CampusPoi, originLngLat: Pair<Double, Double>) {
        if (!CampusMapData.isInsideLianhuaCampus(originLngLat.first, originLngLat.second)) {
            val msg = "当前位置不在莲花街校区及周边步行范围内，仅支持从校内当前位置发起导航"
            navHint = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            return
        }
        navHint = null
        webViewRef?.evaluateJavascript(
            "window.updateUserLocation(${originLngLat.first}, ${originLngLat.second}, false);",
            null,
        )
        val distEst = CampusMapData.haversineMeters(originLngLat.first, originLngLat.second, target.lng, target.lat)

        if (hasAmapKey && mapReady && webViewRef != null) {
            routing = true
            walkingPlan = null
            webViewRef?.evaluateJavascript(
                "window.planWalking(${originLngLat.first}, ${originLngLat.second}, ${target.lng}, ${target.lat});",
                null,
            )
        } else {
            val mins = ceil(distEst / 72.0).toInt().coerceAtLeast(1)
            walkingPlan = WalkingPlan(distanceMeters = distEst, durationMinutes = mins)
        }
    }

    fun locateUserAndMaybeNavigate(centerMap: Boolean, targetAfterLocate: CampusPoi?, quietIfOutside: Boolean = false) {
        if (!hasLocationPermission(context)) return
        locating = true
        requestFreshLocation(context, mainHandler) { loc ->
            locating = false
            if (loc == null) {
                if (!quietIfOutside) {
                    val msg = "暂未获取到当前位置，请打开手机定位后重试"
                    if (targetAfterLocate != null) navHint = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                return@requestFreshLocation
            }
            val gcj = wgs84ToGcj02(loc.longitude, loc.latitude)
            if (CampusMapData.isInsideLianhuaCampus(gcj.first, gcj.second)) {
                userLoc = gcj
                navHint = null
                webViewRef?.evaluateJavascript(
                    "window.updateUserLocation(${gcj.first}, ${gcj.second}, $centerMap);",
                    null,
                )
                if (targetAfterLocate != null) {
                    launchWalkingFromCurrentLocation(targetAfterLocate, gcj)
                }
            } else {
                userLoc = null
                if (!quietIfOutside) {
                    val msg = "当前位置不在莲花街校区及周边步行范围内，仅支持从校内当前位置发起导航"
                    if (targetAfterLocate != null) navHint = msg
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val pendingTarget = pendingNavPoiId?.let { id -> CampusMapData.POIS.firstOrNull { it.id == id } }
        val wantsHeadingUp = pendingHeadingUp
        pendingNavPoiId = null
        pendingHeadingUp = false
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            if (wantsHeadingUp) headingUp = true
            locateUserAndMaybeNavigate(
                centerMap = pendingTarget == null,
                targetAfterLocate = pendingTarget,
            )
        } else {
            val msg = "需要定位权限才能使用当前位置导航或朝向锁定"
            if (pendingTarget != null) navHint = msg
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    fun handleStartWalkingClick(target: CampusPoi) {
        navHint = null
        if (!hasLocationPermission(context)) {
            pendingNavPoiId = target.id
            locPermLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
            return
        }
        locateUserAndMaybeNavigate(centerMap = false, targetAfterLocate = target)
    }

    // 监听手机指南针/旋转矢量传感器，为当前位置蓝点与地图朝向模式提供实时方向箭头
    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        if (sm == null) return@DisposableEffect onDispose {}

        val rotSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accSensor = if (rotSensor == null) sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val magSensor = if (rotSensor == null) sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) else null
        val accValues = FloatArray(3)
        val magValues = FloatArray(3)
        var hasAcc = false
        var hasMag = false
        val rotMatrix = FloatArray(9)
        val orient = FloatArray(3)
        var smoothedDeg: Float? = null
        var lastDispatchedDeg = -999f
        var lastPushMs = 0L

        fun emitAzimuth(rawDeg: Float) {
            val prev = smoothedDeg
            val next = if (prev == null) {
                rawDeg
            } else {
                // 处理 359° ↔ 0° 环形跳变，做平滑低通滤波
                val diff = ((rawDeg - prev + 540f) % 360f) - 180f
                ((prev + 0.25f * diff) % 360f + 360f) % 360f
            }
            smoothedDeg = next
            deviceHeading = next

            val nowMs = System.currentTimeMillis()
            val delta = abs(((next - lastDispatchedDeg + 540f) % 360f) - 180f)
            if (mapReady && nowMs - lastPushMs >= 80L && (delta >= 1.5f || lastDispatchedDeg < 0f)) {
                lastPushMs = nowMs
                lastDispatchedDeg = next
                webViewRef?.evaluateJavascript("window.updateDeviceHeading(${"%.1f".format(next)});", null)
            }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        SensorManager.getOrientation(rotMatrix, orient)
                        val deg = ((Math.toDegrees(orient[0].toDouble()).toFloat()) + 360f) % 360f
                        emitAzimuth(deg)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, accValues, 0, 3)
                        hasAcc = true
                        if (hasMag && SensorManager.getRotationMatrix(rotMatrix, null, accValues, magValues)) {
                            SensorManager.getOrientation(rotMatrix, orient)
                            val deg = ((Math.toDegrees(orient[0].toDouble()).toFloat()) + 360f) % 360f
                            emitAzimuth(deg)
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, magValues, 0, 3)
                        hasMag = true
                        if (hasAcc && SensorManager.getRotationMatrix(rotMatrix, null, accValues, magValues)) {
                            SensorManager.getOrientation(rotMatrix, orient)
                            val deg = ((Math.toDegrees(orient[0].toDouble()).toFloat()) + 360f) % 360f
                            emitAzimuth(deg)
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotSensor != null) {
            sm.registerListener(listener, rotSensor, SensorManager.SENSOR_DELAY_UI)
        } else if (accSensor != null && magSensor != null) {
            sm.registerListener(listener, accSensor, SensorManager.SENSOR_DELAY_UI)
            sm.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sm.unregisterListener(listener)
        }
    }

    // 步行导航或「朝向朝前」模式下持续刷新当前位置蓝点，锁定到屏幕中心并同步更新剩余距离
    val isNavigating = walkingPlan != null && selectedPoi != null
    val trackLocation = isNavigating || headingUp
    DisposableEffect(trackLocation, selectedPoi?.id) {
        if (!trackLocation || !hasLocationPermission(context)) {
            return@DisposableEffect onDispose {}
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@DisposableEffect onDispose {}
        val providers = listOfNotNull(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
        ).filter { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }

        val listener = LocationListener { loc ->
            val gcj = wgs84ToGcj02(loc.longitude, loc.latitude)
            if (CampusMapData.isInsideLianhuaCampus(gcj.first, gcj.second)) {
                userLoc = gcj
                webViewRef?.evaluateJavascript(
                    "window.updateUserLocation(${gcj.first}, ${gcj.second}, $headingUp);",
                    null,
                )
                selectedPoi?.let { poi ->
                    val remainDist = CampusMapData.haversineMeters(gcj.first, gcj.second, poi.lng, poi.lat)
                    walkingPlan = WalkingPlan(
                        distanceMeters = remainDist,
                        durationMinutes = ceil(remainDist / 72.0).toInt().coerceAtLeast(1),
                    )
                }
            }
        }

        @SuppressLint("MissingPermission")
        fun startUpdates() {
            providers.forEach { p ->
                runCatching { lm.requestLocationUpdates(p, 1500L, 2f, listener, mainHandler.looper) }
            }
        }
        startUpdates()

        onDispose {
            runCatching { lm.removeUpdates(listener) }
        }
    }

    LaunchedEffect(campus, category, query, mapReady) {
        if (mapReady) {
            pushPoisToMap(webViewRef, filteredPois, campus)
        }
    }

    LaunchedEffect(isDark, mapReady) {
        if (mapReady) {
            webViewRef?.evaluateJavascript("window.setMapTheme($isDark);", null)
        }
    }

    LaunchedEffect(headingUp, mapReady) {
        if (mapReady) {
            webViewRef?.evaluateJavascript("window.setHeadingUpMode($headingUp);", null)
        }
    }

    // 地图就绪且已授权定位时，静默展示当前校内位置蓝点与方向箭头
    LaunchedEffect(mapReady) {
        if (mapReady && hasLocationPermission(context)) {
            locateUserAndMaybeNavigate(centerMap = false, targetAfterLocate = null, quietIfOutside = true)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(appBackground()),
    ) {
        // 1. 底层地图画布
        if (hasAmapKey) {
            androidx.compose.runtime.key(reloadNonce) {
                AmapWebViewCanvas(
                    amapKey = amapKey,
                    amapSecurity = amapSecurity,
                    isDark = isDark,
                    initialCampus = campus,
                    onCreated = { wv -> webViewRef = wv },
                    onMapReady = {
                        mainHandler.post {
                            mapReady = true
                            mapError = null
                            pushPoisToMap(webViewRef, filteredPois, campus)
                            webViewRef?.evaluateJavascript("window.setHeadingUpMode($headingUp);", null)
                        }
                    },
                    onBuildingClicked = { id ->
                        mainHandler.post {
                            CampusMapData.POIS.firstOrNull { it.id == id }?.let { poi ->
                                selectPoiForCard(poi, fromList = true)
                            }
                        }
                    },
                    onRoutePlanned = { json ->
                        mainHandler.post {
                            routing = false
                            walkingPlan = parseWalkingPlan(json)
                        }
                    },
                    onRouteFailed = { msg ->
                        mainHandler.post {
                            routing = false
                            val current = userLoc
                            val target = selectedPoi
                            if (current != null && target != null && CampusMapData.isInsideLianhuaCampus(current.first, current.second)) {
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                val d = CampusMapData.haversineMeters(current.first, current.second, target.lng, target.lat)
                                walkingPlan = WalkingPlan(
                                    distanceMeters = d,
                                    durationMinutes = ceil(d / 72.0).toInt().coerceAtLeast(1),
                                )
                            } else {
                                navHint = msg
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onMapError = { err ->
                        mainHandler.post {
                            mapReady = false
                            mapError = err
                        }
                    },
                )
            }
        }

        // 高德底图首次加载中提示条
        if (hasAmapKey && !mapReady && mapError == null && !showDirectory) {
            Row(
                Modifier
                    .align(Alignment.Center)
                    .shadow(6.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardWhite.copy(alpha = 0.96f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = BrandGreen)
                Text("正在加载莲花街校区地图…", fontSize = 13.sp, color = InkDark)
            }
        }

        // 地点列表展开 / 无 Key / 底图异常时展示校内地点目录
        if (!hasAmapKey || showDirectory || mapError != null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (hasAmapKey && mapError == null) Modifier.background(Color.Black.copy(alpha = 0.25f))
                        else Modifier.background(appBackground()),
                    )
                    .statusBarsPadding()
                    .padding(top = 152.dp, start = 14.dp, end = 14.dp, bottom = 16.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!hasAmapKey) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .appleGlassCard(corner = 18.dp, bgColor = CardWhite)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("校内离线导航目录（高德底图待激活）", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkDark)
                        Text(
                            "在项目 local.properties 填入 amap.js.key 与 amap.js.security 并重新打包后，即可启用高德实时校内瓦片与精确步行轨迹。",
                            fontSize = 11.5.sp,
                            color = InkGray,
                            lineHeight = 16.sp,
                        )
                    }
                } else if (mapError != null) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CardWhite)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            "底图提示：$mapError",
                            fontSize = 12.sp,
                            color = Color(0xFFD64541),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "重试",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = BrandGreen,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(BrandGreenSoft)
                                .clickable {
                                    mapError = null
                                    mapReady = false
                                    reloadNonce++
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }

                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(CardWhite.copy(alpha = 0.96f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(filteredPois, key = { it.id }) { poi ->
                        val active = poi.id == selectedPoiId
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) BrandGreenSoft else Color.Transparent)
                                .clickable { selectPoiForCard(poi, fromList = true) }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(BrandGreenSoft),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.Place, null, tint = BrandGreen, modifier = Modifier.size(18.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(poi.name, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = InkDark)
                                Text(poi.summary, fontSize = 11.5.sp, color = InkGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(poi.category.label, fontSize = 11.sp, color = BrandGreen)
                        }
                    }
                }
            }
        }

        // 2. 顶部悬浮控制面板（返回 + 搜索 + 分类标签）
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .shadow(6.dp, RoundedCornerShape(18.dp))
                    .clip(RoundedCornerShape(18.dp))
                    .background(CardWhite.copy(alpha = 0.96f))
                    .border(0.75.dp, Hairline, RoundedCornerShape(18.dp))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回", tint = InkDark)
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = {
                        query = it
                        if (it.isNotBlank() && hasAmapKey) showDirectory = true
                    },
                    singleLine = true,
                    placeholder = { Text("搜教学楼、食堂、快递站、操场、宿舍、校门、生活服务…", fontSize = 13.sp, color = InkGray) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = InkGray, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Outlined.Close, "清空", tint = InkGray, modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedTextColor = InkDark,
                        unfocusedTextColor = InkDark,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PoiCategory.entries.forEach { cat ->
                    val active = category == cat
                    Text(
                        cat.label,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) Color.White else InkMid,
                        modifier = Modifier
                            .shadow(2.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) Color(0xFF174B8E) else CardWhite.copy(alpha = 0.96f))
                            .clickable { category = cat }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // 3. 右侧悬浮按钮（正北朝上/朝向朝前切换 + 列表开关 + 我的位置定位）
        if (hasAmapKey) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // 指南针视角切换按钮：默认正北朝上（headingUp = false），点按切为「朝向朝前」并把当前定位锁定在屏幕中央
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(if (headingUp) Color(0xFF174B8E) else CardWhite.copy(alpha = 0.96f))
                        .clickable {
                            if (headingUp) {
                                headingUp = false
                                Toast.makeText(context, "已切换为正北朝上", Toast.LENGTH_SHORT).show()
                            } else if (!hasLocationPermission(context)) {
                                pendingHeadingUp = true
                                locPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                    ),
                                )
                            } else {
                                headingUp = true
                                Toast.makeText(context, "已切换为朝向朝前", Toast.LENGTH_SHORT).show()
                                if (userLoc == null) {
                                    locateUserAndMaybeNavigate(centerMap = true, targetAfterLocate = null)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Explore,
                        contentDescription = if (headingUp) "朝向朝前" else "正北朝上",
                        tint = if (headingUp) Color.White else InkDark,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                rotationZ = if (headingUp) -deviceHeading else 0f
                            },
                    )
                }

                IconButton(
                    onClick = { showDirectory = !showDirectory },
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(CardWhite.copy(alpha = 0.96f)),
                ) {
                    Icon(
                        if (showDirectory) Icons.Outlined.Close else Icons.AutoMirrored.Outlined.FormatListBulleted,
                        if (showDirectory) "收起列表" else "地点列表",
                        tint = InkDark,
                    )
                }

                IconButton(
                    onClick = {
                        if (hasLocationPermission(context)) {
                            locateUserAndMaybeNavigate(centerMap = true, targetAfterLocate = null)
                        } else {
                            pendingNavPoiId = null
                            locPermLauncher.launch(
                                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                            )
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .shadow(6.dp, CircleShape)
                        .clip(CircleShape)
                        .background(CardWhite.copy(alpha = 0.96f)),
                ) {
                    Icon(Icons.Outlined.MyLocation, "定位当前位置", tint = BrandGreen)
                }
            }
        }

        // 4. 底部目的地卡片 / 极简步行导航状态栏（无繁琐逐向文字）
        AnimatedVisibility(
            visible = selectedPoi != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(12.dp),
        ) {
            selectedPoi?.let { poi ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(22.dp))
                        .clip(RoundedCornerShape(22.dp))
                        .background(CardWhite.copy(alpha = 0.98f))
                        .border(0.75.dp, Hairline, RoundedCornerShape(22.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(poi.name, fontSize = 16.5.sp, fontWeight = FontWeight.Bold, color = InkDark)
                                Text(
                                    poi.category.label,
                                    fontSize = 11.sp,
                                    color = BrandGreen,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(BrandGreenSoft)
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                            if (walkingPlan == null) {
                                Text(poi.summary, fontSize = 12.sp, color = InkGray)
                            }
                        }
                        IconButton(
                            onClick = {
                                selectedPoiId = null
                                walkingPlan = null
                                routing = false
                                navHint = null
                                webViewRef?.evaluateJavascript("window.clearRoute();window.clearSelection();", null)
                            },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(Icons.Outlined.Close, "关闭", tint = InkGray, modifier = Modifier.size(18.dp))
                        }
                    }

                    navHint?.let { hint ->
                        Text(
                            hint,
                            fontSize = 12.sp,
                            color = Color(0xFFD64541),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x14D64541))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }

                    val plan = walkingPlan
                    if (plan == null) {
                        Button(
                            onClick = { handleStartWalkingClick(poi) },
                            enabled = !routing && !locating,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                        ) {
                            if (locating || routing) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text(if (locating) "正在获取当前位置…" else "正在规划步行路线…")
                            } else {
                                Icon(Icons.AutoMirrored.Outlined.DirectionsWalk, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("开始步行导航", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(BrandGreenSoft)
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.DirectionsWalk,
                                null,
                                tint = BrandGreen,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "步行约 ${plan.distanceMeters} 米 · 约 ${plan.durationMinutes} 分钟",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrandGreen,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (headingUp) "朝向朝前" else "正北朝上",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = InkMid,
                            )
                        }
                        Button(
                            onClick = {
                                walkingPlan = null
                                webViewRef?.evaluateJavascript("window.clearRoute();", null)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandGreen, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                        ) {
                            Text("结束导航", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun AmapWebViewCanvas(
    amapKey: String,
    amapSecurity: String,
    isDark: Boolean,
    initialCampus: CampusZone,
    onCreated: (WebView) -> Unit,
    onMapReady: () -> Unit,
    onBuildingClicked: (String) -> Unit,
    onRoutePlanned: (String) -> Unit,
    onRouteFailed: (String) -> Unit,
    onMapError: (String) -> Unit,
) {
    val context = LocalContext.current
    val htmlTemplate = remember {
        runCatching {
            context.assets.open("campus_map.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrElse { "" }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                setBackgroundColor(if (isDark) 0xFF141720.toInt() else 0xFFEEF2F7.toInt())

                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                @Suppress("DEPRECATION")
                settings.databaseEnabled = true
                settings.loadsImagesAutomatically = true
                @Suppress("DEPRECATION")
                settings.setGeolocationEnabled(true)
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                        Log.w(
                            "CampusMap",
                            "[${cm.messageLevel()}] ${cm.message()} (${cm.sourceId()}:${cm.lineNumber()})",
                        )
                        return super.onConsoleMessage(cm)
                    }

                    override fun onGeolocationPermissionsShowPrompt(
                        origin: String?,
                        callback: GeolocationPermissions.Callback?,
                    ) {
                        callback?.invoke(origin, true, false)
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        // 禁止任何页面跳转到第三方浏览器或高德 App，确保全程应用内导航
                        return true
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            onMapError("底图页面加载失败：${error?.description ?: "网络异常"}")
                        }
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val keyArg = JSONObject.quote(amapKey)
                        val secArg = JSONObject.quote(amapSecurity)
                        evaluateJavascript(
                            "window.bootstrapAmap($keyArg, $secArg, $isDark, ${initialCampus.centerLng}, ${initialCampus.centerLat});",
                            null,
                        )
                    }
                }

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onMapReady() = onMapReady()

                        @JavascriptInterface
                        fun onBuildingClicked(id: String) = onBuildingClicked(id)

                        @JavascriptInterface
                        fun onRoutePlanned(json: String) = onRoutePlanned(json)

                        @JavascriptInterface
                        fun onRouteFailed(msg: String) = onRouteFailed(msg)

                        @JavascriptInterface
                        fun onMapError(msg: String) = onMapError(msg)
                    },
                    "AndroidBridge",
                )

                if (htmlTemplate.isBlank()) {
                    onMapError("未找到校内地图模板资源")
                } else {
                    // 使用 https:// baseUrl 避免 file:// 零源策略导致高德 JS API 2.0 瓦片/Worker 无法渲染
                    loadDataWithBaseURL(
                        "https://map.haut.edu.cn/",
                        htmlTemplate,
                        "text/html",
                        "UTF-8",
                        null,
                    )
                }
                onCreated(this)
            }
        },
    )
}

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun parseWalkingPlan(raw: String): WalkingPlan? = runCatching {
    val o = JSONObject(raw)
    val distance = o.optInt("distance", 0)
    val durationSec = o.optInt("duration", 0)
    WalkingPlan(
        distanceMeters = distance,
        durationMinutes = ceil(durationSec / 60.0).toInt().coerceAtLeast(1),
    )
}.getOrNull()

@SuppressLint("MissingPermission")
private fun requestFreshLocation(
    context: Context,
    handler: Handler,
    onResult: (Location?) -> Unit,
) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    if (lm == null) {
        onResult(null)
        return
    }
    val cached = queryLastBestLocation(lm)
    val now = System.currentTimeMillis()
    // 若 45 秒内已有较高精度定位，直接复用，避免用户每次点击都要等待冷启动定位
    if (cached != null && now - cached.time in 0..45_000L && cached.accuracy <= 100f) {
        onResult(cached)
        return
    }

    val provider = listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
    ).firstOrNull { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }

    if (provider == null) {
        onResult(cached)
        return
    }

    var settled = false
    fun finish(loc: Location?) {
        if (settled) return
        settled = true
        onResult(loc ?: cached)
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val signal = CancellationSignal()
        val timeoutTask = Runnable {
            signal.cancel()
            finish(null)
        }
        handler.postDelayed(timeoutTask, 5000L)
        runCatching {
            lm.getCurrentLocation(
                provider,
                signal,
                ContextCompat.getMainExecutor(context),
            ) { loc ->
                handler.removeCallbacks(timeoutTask)
                finish(loc)
            }
        }.onFailure {
            handler.removeCallbacks(timeoutTask)
            finish(null)
        }
    } else {
        var listener: LocationListener? = null
        val timeoutTask = Runnable {
            listener?.let { runCatching { lm.removeUpdates(it) } }
            finish(null)
        }
        listener = LocationListener { loc ->
            handler.removeCallbacks(timeoutTask)
            listener?.let { runCatching { lm.removeUpdates(it) } }
            finish(loc)
        }
        handler.postDelayed(timeoutTask, 5000L)
        @Suppress("DEPRECATION")
        runCatching {
            lm.requestSingleUpdate(provider, listener, handler.looper)
        }.onFailure {
            handler.removeCallbacks(timeoutTask)
            finish(null)
        }
    }
}

@SuppressLint("MissingPermission")
private fun queryLastBestLocation(lm: LocationManager): Location? {
    val providers = listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
        LocationManager.GPS_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
    )
    return providers.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
        .maxByOrNull { it.time }
}

/** WGS-84 转 GCJ-02（国内标准坐标系纠偏，确保蓝点准确落到高德校园道路上） */
private fun wgs84ToGcj02(lng: Double, lat: Double): Pair<Double, Double> {
    if (lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271) return lng to lat
    val a = 6378245.0
    val ee = 0.00669342162296594323
    fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * kotlin.math.sqrt(kotlin.math.abs(x))
        ret += (20.0 * kotlin.math.sin(6.0 * x * Math.PI) + 20.0 * kotlin.math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        ret += (20.0 * kotlin.math.sin(y * Math.PI) + 40.0 * kotlin.math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0
        ret += (160.0 * kotlin.math.sin(y / 12.0 * Math.PI) + 320.0 * kotlin.math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0
        return ret
    }
    fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * kotlin.math.sqrt(kotlin.math.abs(x))
        ret += (20.0 * kotlin.math.sin(6.0 * x * Math.PI) + 20.0 * kotlin.math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0
        ret += (20.0 * kotlin.math.sin(x * Math.PI) + 40.0 * kotlin.math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0
        ret += (150.0 * kotlin.math.sin(x / 12.0 * Math.PI) + 300.0 * kotlin.math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0
        return ret
    }
    var dLat = transformLat(lng - 105.0, lat - 35.0)
    var dLng = transformLng(lng - 105.0, lat - 35.0)
    val radLat = lat / 180.0 * Math.PI
    var magic = sin(radLat)
    magic = 1 - ee * magic * magic
    val sqrtMagic = kotlin.math.sqrt(magic)
    dLat = (dLat * 180.0) / ((a * (1 - ee)) / (magic * sqrtMagic) * Math.PI)
    dLng = (dLng * 180.0) / (a / sqrtMagic * cos(radLat) * Math.PI)
    return (lng + dLng) to (lat + dLat)
}
