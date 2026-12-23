import java.security.MessageDigest
import java.util.Properties

/** 本地私有配置（不进版本库）：网盘凭据通过编译期字节混淆后注进 BuildConfig */
val localProperties = Properties().apply {
    val config = rootProject.file("local.properties")
    if (config.exists()) config.inputStream().use { load(it) }
}
fun localProp(name: String): String = localProperties.getProperty(name)?.trim().orEmpty()
fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }
fun obfuscateHex(raw: String, mask: ByteArray): String {
    if (raw.isEmpty() || mask.isEmpty()) return ""
    val bytes = raw.toByteArray(Charsets.UTF_8)
    val out = ByteArray(bytes.size)
    for (i in bytes.indices) {
        val m = mask[i % mask.size].toInt() and 0xFF
        val salt = (i * 31 + 17) and 0xFF
        out[i] = ((bytes[i].toInt() and 0xFF) xor m xor salt).toByte()
    }
    return out.toHex()
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.chaquopy)
}

android {
    namespace = "com.fengkao.timetable"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.haut.lovez"
        minSdk = 26
        targetSdk = 36
        versionCode = 38
        versionName = "1.0.21"
        // 坚果云（配置与文本源）：账号与应用密码只存在于本机 local.properties，编译期 XOR 混淆后注入
        val webdavUser = localProp("webdav.user")
        val webdavPass = localProp("webdav.password")
        val obfMask = if (webdavUser.isNotBlank() && webdavPass.isNotBlank()) {
            MessageDigest.getInstance("SHA-256")
                .digest("$webdavUser:$webdavPass:nigong-obf-v1".toByteArray(Charsets.UTF_8))
                .copyOf(16)
        } else {
            ByteArray(0)
        }
        buildConfigField("String", "WEBDAV_MASK", "\"${obfMask.toHex()}\"")
        buildConfigField("String", "WEBDAV_USER_OBF", "\"${obfuscateHex(webdavUser, obfMask)}\"")
        buildConfigField("String", "WEBDAV_PASS_OBF", "\"${obfuscateHex(webdavPass, obfMask)}\"")

        // 高德 Web JS API Key 与安全密钥：仅从本机 local.properties 读取，编译期混淆注入
        val amapJsKey = localProp("amap.js.key")
        val amapJsSecurity = localProp("amap.js.security")
        val amapMask = if (amapJsKey.isNotBlank()) {
            MessageDigest.getInstance("SHA-256")
                .digest("$amapJsKey:$amapJsSecurity:nigong-amap-v1".toByteArray(Charsets.UTF_8))
                .copyOf(16)
        } else {
            ByteArray(0)
        }
        buildConfigField("String", "AMAP_MASK", "\"${amapMask.toHex()}\"")
        buildConfigField("String", "AMAP_JS_KEY_OBF", "\"${obfuscateHex(amapJsKey, amapMask)}\"")
        buildConfigField("String", "AMAP_JS_SECURITY_OBF", "\"${obfuscateHex(amapJsSecurity, amapMask)}\"")

        ndk {
            // debug 保留 x86_64 以便跑模拟器；release 只发 arm64-v8a 真机包。
            // 单 ABI 能省掉一整份 Python 运行时 + OpenSSL（约 20 MB）。
            // （不能和 splits.abi 同时配置，AGP 会直接报冲突，所以这里按 task 名动态选。）
            val isRelease = gradle.startParameter.taskNames.any { it.contains("Release") }
            abiFilters.addAll(
                if (isRelease) listOf("arm64-v8a")
                else listOf("arm64-v8a", "x86_64")
            )
        }
    }

    // 签名：正式密钥库文件名由 keystore.properties 指定（当前 haut-release.jks），口令只放本机。
    // 未提供密钥时生成未签名 release，绝不使用调试签名冒充正式发布。
    signingConfigs {
        create("release") {
            val propsFile = rootProject.file(
                providers.gradleProperty("releaseSigningProperties").getOrElse("keystore.properties")
            )
            val props = Properties()
            if (propsFile.exists()) {
                propsFile.inputStream().use { props.load(it) }
            }
            val sf = props.getProperty("storeFile")?.let { p -> rootProject.file(p) }
            if (sf != null && sf.exists()) {
                storeFile = sf
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            } else {
                logger.lifecycle("未找到 release 密钥库，将生成未签名 release 包")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // 私有签名凭据只从本机文件读取。
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // 注：ABI 分包（splits.abi）与 defaultConfig.ndk.abiFilters 互斥，不能并存。
    // 这里走更直接的"按 buildType 选 ABI"路线：debug 双 ABI，release 只 arm64-v8a。
    // 如果日后需要给模拟器出 release，把上面 defaultConfig.ndk 改成 isRelease 时仍含两个 ABI，
    // 并解除这行注释启用 splits + androidComponents 的 versionCode 偏移。

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// 内嵌 Python 运行时 + new-school-sdk（OpenSSL TLS 指纹可通过教务系统登录）
// vendored MIT SDK 剔除了本校适配不使用的验证码识别模型，许可见 vendor/。
chaquopy {
    defaultConfig {
        version = "3.13"
        pip {
            // 纯 Python 依赖走阿里云 PyPI 镜像，Android 原生 wheel 补充 Chaquopy 仓库
            options(
                "--index-url", "https://mirrors.aliyun.com/pypi/simple/",
                "--extra-index-url", "https://chaquo.com/pypi-13.1",
            )
            install(rootProject.file("vendor/school_sdk-1.9.0-py3-none-any.whl").absolutePath)
        }
    }
}

// （若启用 splits.abi，需在此处用 androidComponents 区分各 ABI 的 versionCode，
//  避免相同 versionCode 跨 ABI 时包管理器报冲突。当前走"按 buildType 选 ABI"路线，
//  单 ABI 不需要 versionCode 偏移。）

dependencies {
    // 学习通作业/考试聚合页是 HTML，用 jsoup 取 li[data]，比正则稳
    implementation(libs.jsoup)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // 液态玻璃：SDF 折射 + 色散 + 高光（参考 QWEA0/Liquid-Glass-Android，其 Compose 版为 Kyant0/backdrop）
    implementation(libs.backdrop)
    implementation(libs.kyant.shapes)

    // 条码渲染/解码（身份码）与快递商品图加载
    implementation(libs.zxing.core)
    implementation(libs.coil.compose)

    // 网络与序列化
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.json.test)
}

// TEMP-WORKAROUND：Chaquopy 的 pip_install.py 在本机会把 Python 依赖搬丢甚至卡死。
// 根因与修复都写在 scripts/patch_pip_install.py 的文件头注释里，这里只负责调用它 ——
// 替换串只有那一份，避免 Kotlin 字符串转义和 Python 源码两处维护走样。
//
// 挂载点说明：只在 install*PythonRequirements 的 doFirst 挂，是因为 env 里的
// pip_install.py 是 install 阶段才解压出来的；extract*PythonBuildPackages 跑完时
// 目标文件可能还不存在，doLast 会静默跳过。
tasks.matching { it.name.endsWith("PythonRequirements") }.configureEach {
    doFirst {
        val script = rootProject.file("scripts/patch_pip_install.py")
        if (!script.exists()) {
            throw org.gradle.api.GradleException("缺少 ${script.absolutePath}，Chaquopy 无法在本机构建")
        }
        for (v in listOf("debug", "release")) {
            val target = file("build/python/env/$v/Lib/site-packages/chaquopy/pip_install.py")
            if (!target.exists()) continue
            // 用同 env 自带的解释器跑，能找到 target 就说明它一定在。
            val py = file("build/python/env/$v/Scripts/python.exe")
            project.exec {
                commandLine(py.absolutePath, script.absolutePath, target.absolutePath)
                isIgnoreExitValue = false
            }
        }
    }
}
