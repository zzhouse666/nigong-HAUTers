<div align="center">

<img src="./assets/ic_app_logo.png" width="108" height="108" alt="泥工 App 图标" />

# 泥工 · 河南工业大学校内学习生活一站式 APP

**把河工大的每一天，装进泥工 APP**

原生 Android（Kotlin + Jetpack Compose + Apple Liquid Glass）打造，无需验证码直连正方教务与统一身份认证，集课表管理、学习通待办、莲花街校园地图导航、倒数日、宿舍电费、五平台快递取件码与 7 款磨砂玻璃桌面小部件于一体。

[![Latest Release](https://img.shields.io/github/v/release/zzhouse666/nigong-HAUTers?color=174B8E&label=%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC)](https://github.com/zzhouse666/nigong-HAUTers/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/zzhouse666/nigong-HAUTers/total?color=10B981&label=%E7%B4%AF%E8%AE%A1%E4%B8%8B%E8%BD%BD)](https://github.com/zzhouse666/nigong-HAUTers/releases)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/zzhouse666/nigong-HAUTers/releases/latest)
[![Kotlin + Compose](https://img.shields.io/badge/Kotlin%202.4-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](#-%E6%BA%90%E7%A0%81%E7%BB%93%E6%9E%84%E4%B8%8E%E8%87%AA%E8%A1%8C%E6%9E%84%E5%BB%BA)
[![License: MIT](https://img.shields.io/badge/License-MIT-0EA5E9.svg)](LICENSE)
[![抖音交流群](https://img.shields.io/badge/%E6%8A%96%E9%9F%B3%E4%BA%A4%E6%B5%81%E7%BE%A4-331574908381-FE2C55?logo=tiktok&logoColor=white)](https://v.douyin.com/group/331574908381)

[快速下载](#-快速下载多线路加速) •
[五大功能模块](#-五大核心模块11-还原真实体验) •
[桌面小部件](#-7-款磨砂玻璃桌面小部件) •
[源码构建](#-源码结构与自行构建) •
[隐私与安全](#-隐私保护与权限说明) •
[更新日志](#-近期更新日志) •
[抖音交流群](#-交流反馈与抖音群)

</div>

---

## 📦 快速下载（多线路加速）

> **系统要求**：Android 8.0（API 26）及以上，主流 64 位手机（`arm64-v8a`）；`V1.0.20` 安装包约 **27.9 MB**，已安装旧版本可直接**覆盖升级**（保留课表与登录状态）。
> **提示**：如果在微信 / QQ 内打开本页，请点击右上角 **`···` →「在浏览器中打开」** 后再点下载链接。

| 下载通道 | 适用网络环境 | 安装包直链（V1.0.20 固定版本通道） |
|---|---|---|
| **CDN 主线（推荐 · 与 App 内更新同源）** | 校园网 / 移动 / 联通 / 电信通用首选 | [点击下载 nigong.apk（cdn.gh-proxy.com）](https://cdn.gh-proxy.com/https://github.com/zzhouse666/nigong-HAUTers/releases/download/V1.0.20/nigong.apk) |
| **EdgeOne 亚太加速** | 主线波动时的低延迟备用节点 | [点击下载 nigong.apk（edgeone.gh-proxy.com）](https://edgeone.gh-proxy.com/https://github.com/zzhouse666/nigong-HAUTers/releases/download/V1.0.20/nigong.apk) |
| **多线备用代理** | 国内备用加速通道 | [点击下载 nigong.apk（gh-proxy.org）](https://gh-proxy.org/https://github.com/zzhouse666/nigong-HAUTers/releases/download/V1.0.20/nigong.apk) |
| **国内备用节点** | 第三备用国内加速 | [点击下载 nigong.apk（ghfast.top）](https://ghfast.top/https://github.com/zzhouse666/nigong-HAUTers/releases/download/V1.0.20/nigong.apk) |
| **GitHub 官方直连** | 具备国际网络或前往 Releases 页面挑选历史版本 | [GitHub Releases 直连](https://github.com/zzhouse666/nigong-HAUTers/releases/download/V1.0.20/nigong.apk) · [全部历史版本](https://github.com/zzhouse666/nigong-HAUTers/releases) |

---

## ✨ 五大核心模块（1:1 对照 App 底部五栏）

App 底部采用 **Apple Liquid Glass 液态玻璃悬浮药丸底栏**（`课程` · `学习` · `生活` · `快递` · `我的`），支持左右跟手拖拽与实时背景折射，深色 / 浅色模式自动适配：

### 1. 📅 课程（课表中心）
- **双渠道免验证码同步**：原生适配 **正方教务直连**（`jwglxt.haut.edu.cn`）与 **河工大统一身份认证平台**（`portal.haut.edu.cn` → CAS 单点直连 `/sso/jhlogin`），输入一次学号密码即可自动匹配可用渠道并记住偏好。
- **后台静默保活 + 翻页不回弹**：启动自动同步 + 每 6 小时后台静默更新；翻阅其他周次时后台刷新完成不会强制跳回本周。
- **清晰周视图细节**：
  - 上午（1–4 节）/ 下午（5–8 节）/ 晚课（9–10 节）三段分隔，支持自由开启/关闭「显示周末」与「显示晚课」；
  - 课表教师名按课程框宽度自适应单行缩放，隔离系统大字体干扰；固定展示**郑州市中原区**实时天气；
  - 支持 **课前提醒** 与 **通知栏常驻上课倒计时**、顶部「校历」全屏缩放查看、非本周悬浮 **「本周」** 返回按钮，以及 **手动画布拖拽排课 / 课程笔记（作业·笔记·考点 + 精确闹钟提醒）**。

### 2. 🎓 学习（学习通 + 教务查询）
- **学习通聚合**：自动抓取待交作业、未完成测验、近期考试（精确区分待批阅已提交状态）与课程公告；识别到「调课/改课」通知后支持一键带入课程表画布微调。
- **正方教务功能**（复用课表登录会话）：
  - **空闲教室**：按周次、节次与教学楼快速筛选空教室自习；
  - **成绩查询**：各学期课程成绩、学分与加权绩点一目了然，支持一键保存成绩单图片；
  - **考试安排**：自动同步考场座位号，支持**手动新增四六级/期末等考试**并一键加入倒数日；
  - **选课与抢课 / 调课通知**：支持可选课程查询、退课与守护式选课队列及调课通知聚合。

### 3. 🌐 生活（校园生活工具箱）
- **莲花街校园地图导航**：内置校内教学楼、食堂、快递站、操场、宿舍、校门与生活服务搜索，支持实时定位朝向指示（正北朝上 ↔ 设备方向朝前切换）与校内步行导航。
- **倒数日**：支持公历/农历、正数/倒数、手动置顶大卡、荧光高亮与分类倒数本，自动同步桌面倒数日小部件。
- **宿舍电费查询**：直查宿舍剩余电费、近 7 天用电趋势，支持自定义低余额提醒阈值。
- **校园网自动认证**：内置前台守护保活服务，支持自定义轮询间隔，断网后自动重新认证上线。

### 4. 📦 快递（快递与身份码聚合）
- **页内双段液态玻璃胶囊切换（`快递` ｜ `身份码`）**：
  - **五平台包裹汇聚**：统一管理淘宝菜鸟、拼多多、京东、顺丰（支持多路后台保活与自动记住手机号）、如意邻里包裹与取件码，支持按需授权本地扫描取件短信或快递推送通知；
  - **一键亮出身份码**：出驿站核销时无需在多个购物 App 间来回跳转，支持单击卡片直接全屏亮码与手动刷新。

### 5. ⚙️ 我的（设置与小部件中心）
- 统一管理教务账号、学习通账号、快递账号、学期开学日期、作息时间表、课前提醒、深浅色外观与「桌面小部件中心」。
- 内置「导出诊断日志」与常驻「隐私说明 / 免责与使用说明 / 开源许可」。

---

## 🧩 7 款磨砂玻璃桌面小部件

全新升级 **澎湃 4 风格半透明磨砂玻璃质感**，在浅色/深色壁纸下均保持高对比度清晰可读；**当日课程全部上完（或今日无课）且明日有课时，自动切换为「明天课程预告」**。支持以下 7 款桌面小组件：

- **常用功能（4×2）** / **当日课表双行（4×2）** / **课表小方块（2×2）** / **今日课程纵览（4×4）** / **周课表网格（4×4）**
- **倒数日（2×2）** / **倒数日多事件列表（4×2）**

<table>
  <tr>
    <td width="50%" align="center">
      <b>常用功能（4×2 · 推荐）</b><br />
      <sub>左半实时显示近期课程，右半一键直达学习通、空教室与身份码</sub><br /><br />
      <img src="./assets/widget_preview_common_actions.png" width="100%" alt="常用功能 4x2 小部件预览" />
    </td>
    <td width="50%" align="center">
      <b>当日课表双行（4×2 · 推荐）</b><br />
      <sub>展示接下来 2 节课程与教室老师，今日上完自动预告明日首节</sub><br /><br />
      <img src="./assets/widget_preview_4x2.png" width="100%" alt="当日课表 4x2 小部件预览" />
    </td>
  </tr>
  <tr>
    <td colspan="2" align="center">
      <b>更多尺寸选择</b><br /><br />
      <img src="./assets/widget_preview_2x2.png" width="26%" alt="课表 2x2 小方块预览" />
      &nbsp;&nbsp;
      <img src="./assets/widget_preview_4x4_list.png" width="32%" alt="今日纵览 4x4 预览" />
      &nbsp;&nbsp;
      <img src="./assets/widget_preview_4x4_grid.png" width="32%" alt="周课表网格 4x4 预览" /><br />
      <sub>左：<b>课表小方块（2×2）</b> ｜ 中：<b>今日课程纵览（4×4）</b> ｜ 右：<b>周课表网格（4×4，支持切换半周与第 9–10 节晚课）</b></sub>
    </td>
  </tr>
</table>

> **小米 HyperOS / MIUI 添加提示**：若在引导页或「桌面小部件中心」点击添加时未弹出系统确认框，App 会自动引导开启「桌面快捷方式」权限并在返回后自动添加到桌面；也可随时在手机桌面双指捏合 → 点击「添加小部件」搜索「泥工」拖放。

---

## 🛠️ 源码结构与自行构建

本项目采用**透明开源、私有凭据彻底隔离**原则托管完整 Android 源码；`.gitignore` 排除了作者本机的 `local.properties`、`keystore.properties` 与签名私钥 `*.jks`，你可以直接拉取代码并用自己的 SDK / 密钥完成构建：

```text
.
├── app/
│   ├── src/main/java/com/fengkao/timetable/   # Kotlin + Jetpack Compose 主工程源码
│   ├── src/main/python/schedule_bridge.py     # 正方教务解析桥（Chaquopy 运行）
│   ├── src/main/assets/                       # 校园地图页、许可文本与本地资源
│   └── build.gradle.kts                       # 应用配置（从本机 local.properties 读取可选 Key）
├── vendor/                                    # 内嵌 school_sdk（MIT）wheel 包与许可
├── scripts/patch_pip_install.py               # Chaquopy 构建依赖补丁
├── web/index.html                             # 官网静态展示页
├── BUILD.md                                   # 详细环境与构建步骤说明
├── local.properties.example                   # 本机 SDK 与可选服务配置模板
├── keystore.properties.example                # Release 签名配置模板
├── LICENSE                                    # MIT 开源许可证
└── THIRD_PARTY_NOTICES.md                     # 第三方开源组件许可声明
```

详细编译步骤、签名与可选项说明请阅读 **[BUILD.md](BUILD.md)**。

---

## 🛡️ 隐私保护与权限说明

泥工 **不设任何自建后台服务器**，不接入商业统计、广告或任何第三方追踪 SDK。

- **本地密钥加密**：教务密码、学习通与各快递平台 Cookie/会话均通过 Android Keystore（AES-GCM）加密保存在本机应用私有目录，且在 `AndroidManifest.xml` 中明确设置 `android:allowBackup="false"` 禁止系统云备份导出。
- **最小网络通信范围**：仅在你触发对应功能时由本机直连河工大教务、学习通、对应电商/快递官方接口；构建者可选配自己的只读远端配置源。
- **更新链路安全**：只接受 `https://` 更新源，并在下载完成后强制校验证书签名与当前安装包完全一致，防止更新源被篡改。

<details>
<summary><b>点击展开：系统权限与按需使用清单</b></summary>

| 系统权限 | 用途说明 | 是否必需 |
|---|---|---|
| `INTERNET` / `ACCESS_NETWORK_STATE` | 同步教务课表、学习通、查快递及检查版本更新 | 必需 |
| `POST_NOTIFICATIONS` / `SCHEDULE_EXACT_ALARM` | 课前提醒、常驻上课倒计时、笔记定时提醒与学习通截止提醒 | 按需授权 |
| `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` | 仅在用户主动打开校园地图定位或步行导航时获取校内位置 | 按需授权 |
| `BIND_NOTIFICATION_LISTENER_SERVICE` | 仅在用户主动开启后，本地解析菜鸟/快递通知中的取件码 | 可选（默认关闭） |
| `READ_SMS` | 仅在用户主动点击扫描并授权后，本地提取快递短信取件码，绝不上传 | 可选（默认关闭） |
| `FOREGROUND_SERVICE` | 开启「校园网自动认证」守护开关时维持后台自动保活重连 | 可选（仅开关启用） |
| `REQUEST_INSTALL_PACKAGES` | 仅在你确认升级新版本时调起 Android 系统安装器 | 可选 |
| `INSTALL_SHORTCUT` | 在支持快捷方式的设备上唤起桌面小部件添加弹窗 | 可选 |

</details>

---

## 💡 常见问题 FAQ

<details>
<summary><b>1. 教务密码和统一身份认证密码有什么区别？登录显示错误怎么办？</b></summary>

- 泥工默认兼容两种登录渠道：**正方教务直连密码** 与 **学校统一身份认证密码**（`portal.haut.edu.cn` / CAS）。
- 首次登录会自动按序尝试并记住对你有效的通道；只有两种方式均鉴权失败时，才会提示账号或密码错误。请确认能正常登录学校教务网或信息门户网页端，并注意学号不要多带空格。

</details>

<details>
<summary><b>2. 小米 / Redmi 手机点「添加到桌面」没有弹窗怎么办？</b></summary>

- 小米 HyperOS 默认将第三方应用的「桌面快捷方式」权限设为拒绝，导致系统拦截应用内弹窗。
- 点击添加会自动向系统申请权限或跳转安全中心权限页，打开「桌面快捷方式」返回即可自动触发添加；也可直接在桌面空白处双指捏合 → 小部件 → 搜索「泥工」。

</details>

<details>
<summary><b>3. 应用内更新下载慢或者失败如何解决？</b></summary>

- 你可以使用本文顶部「快速下载」表格中的 **`cdn.gh-proxy.com`** 或 **`edgeone.gh-proxy.com`** 链接直接通过手机浏览器下载覆盖安装，保留全部本地数据。

</details>

<details>
<summary><b>4. 每次打开会自动同步课表吗？我不想看晚课或周末怎么办？</b></summary>

- 会自动同步当季官方学期并在后台每 6 小时更新一次；你在左右翻周时即使同步完成也不会打断跳回本周。
- 前往 **「我的 → 课程表设置」** 可自由开关 **「显示周末」** 与 **「显示晚课」**（关闭后隐藏第 9–10 节）。

</details>

---

## 📝 近期更新日志

### V1.0.20（当前最新正式版）
- **新增莲花街校园地图导航**：支持校内教学楼、食堂、快递站、操场、宿舍、校门与生活服务搜索及校内步行导航，支持方向指示与正北/朝前视角切换。
- **新增倒数日与澎湃 4 风格小部件**：支持公历/农历、正数/倒数、手动置顶大卡与荧光高亮；新增 2×2 / 4×2 倒数日小部件，桌面小部件全面升级磨砂玻璃质感。
- **新增宿舍电费查询与课前提醒**：直查宿舍剩余电费与近 7 天用电趋势（支持自定义低余额提醒）；支持课前提醒与通知栏常驻上课倒计时；课表天气固定为郑州中原区。
- **学习与教务增强**：支持手动新增四六级/期末等考试并一键加入倒数日；优化成绩单图片保存与教务页面排版；修复学习通待批阅考试误判。
- **顺丰强保活与升级速览引导**：新增多路后台保活与手机号自动回填，上线升级后新功能速览引导卡片。

### V1.0.19
- 新增多镜像源并发测速竞速下载器；修复拼多多快递读取、dd 身份码前缀与 10 分钟倒计时、身份码单击全屏亮码、淘宝安全验证兼容及课表教师名自适应缩放。

> 更多历史版本请查看 [Releases 发布记录](https://github.com/zzhouse666/nigong-HAUTers/releases)。

---

## 💬 交流反馈与抖音群

遇到适配问题、Bug 反馈或希望加入新功能，欢迎进群或提交 Issue：

- **抖音交流群（群号 `331574908381`）**：[**点击加入泥工抖音交流群**](https://v.douyin.com/group/331574908381)
- **GitHub Issues**：[zzhouse666/nigong-HAUTers/issues](https://github.com/zzhouse666/nigong-HAUTers/issues)
- **作者邮箱**：`zzhouse666@gmail.com`

---

## 🔒 开源许可与致谢

本项目采用 [MIT License](LICENSE) 开源，依赖与致谢声明详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)：

- 基于 [f3ngka0/youwu](https://github.com/f3ngka0/youwu)（MIT License）二次开发；
- 正方教务查询接口参考 [whliao5am/zfnew](https://github.com/whliao5am/zfnew)（MIT License）；
- 多平台快递取件码与身份码参考 [njpemo/MaShangQu-APP](https://github.com/njpemo/MaShangQu-APP)（MIT License）；
- 完美校园宿舍电费查询参考 [DHKun/xzmu-electricity-monitor](https://github.com/DHKun/xzmu-electricity-monitor)（MIT License）；
- 新版正方教务选课与抢课逻辑参考 [ceilf6/Auto_courseGrabber](https://github.com/ceilf6/Auto_courseGrabber)（MIT License）；
- 感谢 `AndroidX`、`Jetpack Compose`、`OkHttp`、`ZXing`、`school-sdk`、`Kyant0/backdrop` 等优秀开源项目。

---

## ⚖️ 免责与使用说明

本应用由个人独立开发，初衷是学习 Android 开发、网络请求与数据处理，并分享给同学交流。**本应用非学校官方产品，与河南工业大学及其任何部门、院系、社团均无隶属或合作关系，也未获得任何形式的授权或委托。**

1. **非商业**：完全免费提供，无任何广告、收费功能或会员体系；不提供代缴费、代下单、代取件等服务。
2. **用途限定**：仅限个人学习、研究与日常自用，请勿用于商业用途、二次销售或违反学校规定与法律法规的用途。
3. **风险自担**：应用通过公开渠道获取信息，随时可能失效；使用本应用产生的后果由使用者自行承担。
4. **关于下架**：若相关单位或权利人认为本应用存在侵权或不妥，请联系 `zzhouse666@gmail.com`，收到通知后将立即配合处理。
