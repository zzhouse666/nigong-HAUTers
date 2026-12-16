# 构建泥工（HAUT）

面向需要自行编译构建源码的开发者。功能介绍、架构说明与下载见 [README.md](README.md)。

## 构建环境

- **JDK**：17
- **Android SDK**：Platform 36（Android 16）、Build-Tools `36.0.0`、Platform-Tools
- **Python**：3.13（构建机，供 Chaquopy 编译 Python 依赖使用）
- **Gradle**：8.14.3（直接使用仓库自带 `./gradlew` / `.\gradlew.bat`）

在 Android Studio 中打开工程，或设置 `JAVA_HOME` 后在项目根目录创建本机 `local.properties`。

## 凭据隔离与签名配置

为了保护开发者私密配置与用户数据安全，本仓库不提交任何真实凭据或签名私钥：

1. **SDK 与可选服务配置（`local.properties`）**：
   - 将 `local.properties.example` 复制为 `local.properties`，填写本机 `sdk.dir`。
   - `webdav.user` / `webdav.password`（远端更新/公告文本源）和 `amap.js.key` / `amap.js.security`（校园地图高德 Web JS Key）均为**可选项**：留空时 App 仍可完整编译运行（校园地图页会显示配置提示，远端更新检查自动跳过）。
2. **Release 签名（`keystore.properties`）**：
   - 将 `keystore.properties.example` 复制为 `keystore.properties`，填写你自己的签名密钥库路径与口令。
   - 未提供签名密钥时将生成未签名 Release 包；真机安装与发布需要正式签名。`local.properties`、`keystore.properties`、`*.jks` 已列入 `.gitignore`，严禁提交。

## 构建命令

```powershell
# 仅编译 Release Kotlin 代码（快速校验改码）
.\gradlew.bat :app:compileReleaseKotlin --no-daemon --console=plain

# 打包 Debug APK（含 arm64-v8a 与 x86_64，适合模拟器）
.\gradlew.bat :app:assembleDebug --no-daemon --console=plain

# 打包 Release APK（默认仅打包 arm64-v8a 真机包，启用 R8 混淆与资源压缩）
.\gradlew.bat :app:assembleRelease --no-daemon --console=plain
```

- Debug 产物位于 `app/build/outputs/apk/debug/`；
- Release 产物位于 `app/build/outputs/apk/release/`；
- 内嵌的 `school-sdk`（MIT License）wheel 位于 `vendor/`，配合 `scripts/patch_pip_install.py` 完成 Chaquopy 本地依赖装配，无需额外手动下载。
