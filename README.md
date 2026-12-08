<div align="center">

<img src="./assets/ic_app_logo.png" width="108" height="108" alt="泥工 App 图标" />

# 泥工 · 河南工业大学校内学习生活一站式 APP

**把河工大的每一天，装进泥工 APP**

原生 Android（Kotlin + Jetpack Compose + Apple Liquid Glass）打造，无需验证码直连教务与统一身份认证，集课表管理、学习通待办、校园网自动认证、五平台快递取件码与 5 款液态玻璃桌面小部件于一体。

[![Latest Release](https://img.shields.io/github/v/release/zzhouse666/nigong-HAUTers?color=174B8E&label=%E6%9C%80%E6%96%B0%E7%89%88%E6%9C%AC)](https://github.com/zzhouse666/nigong-HAUTers/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/zzhouse666/nigong-HAUTers/total?color=10B981&label=%E7%B4%AF%E8%AE%A1%E4%B8%8B%E8%BD%BD)](https://github.com/zzhouse666/nigong-HAUTers/releases)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(arm64--v8a)-3DDC84?logo=android&logoColor=white)](https://github.com/zzhouse666/nigong-HAUTers/releases/latest)
[![Kotlin + Compose](https://img.shields.io/badge/Kotlin%202.4-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](#%E5%AE%89%E5%85%A8%E4%B8%8E%E6%8A%80%E6%9C%AF%E6%9E%B6%E6%9E%84)
[![Free & No Ads](https://img.shields.io/badge/%E5%85%8D%E8%B4%B9%E6%97%A0%E5%B9%BF%E5%91%8A-%E9%9B%B6%E5%90%8E%E5%8F%B0%E6%9C%8D%E5%8A%A1%E5%99%A8-0EA5E9)](#%E9%9A%90%E7%A7%81%E4%BF%9D%E6%8A%A4%E4%B8%8E%E6%9D%83%E9%99%90%E8%AF%B4%E6%98%8E)
[![QQ交流群](https://img.shields.io/badge/QQ%E4%BA%A4%E6%B5%81%E7%BE%A4-1139204017-12B7F5?logo=tencentqq&logoColor=white)](https://qun.qq.com/universal-share/share?ac=1&authKey=vPHl0bvfobt4IlUZ1yOSmHvWu%2FzbSot5RqWDCAHqgK16M47CHMwY9aMKYh5eOZ5D&busi_data=eyJncm91cENvZGUiOiIxMTM5MjA0MDE3IiwidG9rZW4iOiJqVmttam44R1E2Mk5WYmxLaEpUNEZDZWtsM3ZJaWJBTzNIbnNrRVlGc29oaWptbURXcElKKzc1YzVWK1JSYWtMIiwidWluIjoiMjAxMzMwNTk5NiJ9&data=NHlKI_Aq3cviJcHSHZmxLSQz8-kdPJgBZ2ZmUozFH-XSCfmVuFq18vVUTuNA5qYvQlSwXeFYJ32bL9U_y7fJKQ&svctype=4&tempid=h5_group_info)

[快速下载](#-快速下载多线路加速) •
[五大功能模块](#-五大核心模块11-还原真实体验) •
[液态玻璃小部件](#-5-款液态玻璃桌面小部件) •
[隐私与安全](#-隐私保护与权限说明) •
[常见问题 FAQ](#-常见问题-faq) •
[更新日志](#-近期更新日志) •
[QQ 交流群](#-交流反馈与-qq-群)

</div>

---

## 📦 快速下载（多线路加速）

> **系统要求**：Android 8.0（API 26）及以上，主流 64 位手机（`arm64-v8a`）；安装包约 **27.7 MB**，已安装旧版本可直接**覆盖升级**（保留课表与登录状态）。
> **提示**：如果在微信 / QQ 内打开本页，请点击右上角 **`···` →「在浏览器中打开」** 后再点下载链接。

| 下载通道 | 适用网络环境 | 安装包直链（始终指向最新正式版） |
|---|---|---|
| **CDN 主线（推荐 · 与 App 内更新同源）** | 校园网 / 移动 / 联通 / 电信通用首选 | [点击下载 nigong.apk（cdn.gh-proxy.com）](https://cdn.gh-proxy.com/https://github.com/zzhouse666/nigong-HAUTers/releases/latest/download/nigong.apk) |
| **EdgeOne 亚太加速** | 主线波动时的低延迟备用节点 | [点击下载 nigong.apk（edgeone.gh-proxy.com）](https://edgeone.gh-proxy.com/https://github.com/zzhouse666/nigong-HAUTers/releases/latest/download/nigong.apk) |
| **多线备用代理** | 国内备用加速通道 | [点击下载 nigong.apk（gh-proxy.org）](https://gh-proxy.org/https://github.com/zzhouse666/nigong-HAUTers/releases/latest/download/nigong.apk) |
| **国内备用节点** | 第三备用国内加速 | [点击下载 nigong.apk（ghfast.top）](https://ghfast.top/https://github.com/zzhouse666/nigong-HAUTers/releases/latest/download/nigong.apk) |
| **GitHub 官方直连** | 具备国际网络或前往 Releases 页面挑选历史版本 | [GitHub Releases 直连](https://github.com/zzhouse666/nigong-HAUTers/releases/latest/download/nigong.apk) · [全部历史版本](https://github.com/zzhouse666/nigong-HAUTers/releases) |

---

## ✨ 五大核心模块（1:1 对照 App 底部五栏）

App 底部采用 **Apple Liquid Glass 液态玻璃悬浮药丸底栏**（`课程` · `学习` · `生活` · `快递` · `我的`），支持左右跟手拖拽与实时背景折射，深色 / 浅色模式自动适配：

### 1. 📅 课程（课表中心）
- **双渠道免验证码同步**：原生适配 **正方教务直连**（`jwglxt.haut.edu.cn`）与 **河工大统一身份认证平台**（`portal.haut.edu.cn` → CAS 单点直连 `/sso/jhlogin`），输入一次学号密码即可自动匹配可用渠道并记住偏好。
- **后台静默保活 + 翻页不回弹**：启动自动同步 + 每 6 小时后台静默更新；翻阅其他周次时后台刷新完成不会强制跳回本周。
- **清晰周视图细节**：
  - 上午（1–4 节）/ 下午（5–8 节）/ 晚课（9–10 节）三段分隔，支持自由开启/关闭「显示周末」与「显示晚课」；
  - 顶部左侧固定胶囊「本周 / 第 X 周」，右侧「校历」按钮支持一键拉取学校官网最新校历首图并单击全屏双指缩放查看；
  - 翻看非本周课程时，底部弹出悬浮 **「今 / 本周」** 药丸按钮，一点切回当前周；
  - 支持自定义顶部问候语与左上角图标/头像，同步集成郑州实时天气与 **手动画布拖拽排课 / 课程笔记（作业·笔记·考点 + 精确闹钟提醒）**。

### 2. 🎓 学习（学习通 + 教务只读查询）
- **学习通聚合**：自动抓取待交作业、未完成测验、近期考试与课程公告；识别到「调课/改课」通知后，支持一键带入课程表画布微调。
- **正方教务只读查询**（复用课表登录会话，不向教务写回任何数据）：
  - **空闲教室**：按周次、节次与教学楼快速筛选空教室自习；
  - **成绩查询**：各学期课程成绩、学分与加权绩点一目了然；
  - **考试安排**：考场地点、时间与座位号提前看；
  - **调课通知**：汇聚教务系统调课及改课消息。

### 3. 🌐 生活（校内工具箱）
- **校园网自动认证**：内置前台守护保活服务，支持自定义轮询间隔（30 秒 / 60 秒 / 2 分钟 / 5 分钟），在寝室或教学楼断网后自动重新认证上线。

### 4. 📦 快递（快递与身份码聚合）
- **页内双段液态玻璃胶囊切换（`快递` ｜ `身份码`）**：
  - **五平台包裹汇聚**：统一管理淘宝菜鸟、拼多多、京东、顺丰、如意邻里包裹与取件码动态，支持按需授权本地扫描取件短信或快递推送通知；
  - **一键亮出身份码**：出驿站核销时无需在多个购物 App 间来回跳转，点开「身份码」自动提亮屏幕快速核销。

### 5. ⚙️ 我的（设置与小部件中心）
- 统一管理教务账号、学习通账号、快递账号、学期开学日期、作息时间表、深浅色外观与「桌面小部件中心」。
- 内置「导出诊断日志」与常驻「隐私说明 / 免责与使用说明」，出现问题可快速定位排查。

---

## 🧩 5 款液态玻璃桌面小部件

支持与系统桌面壁纸自然融合的半透明磨砂卡片；**当日课程全部上完（或今日无课）且明日有课时，自动切换为「明天课程预告」**。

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

## 🛡️ 隐私保护与权限说明

泥工 **不设任何自建后台服务器**，不接入商业统计、广告或任何第三方追踪 SDK。

- **本地密钥加密**：教务密码、学习通与各快递平台 Cookie/会话均通过 Android Keystore（AES-GCM）加密保存在本机应用私有目录，且在 `AndroidManifest.xml` 中明确设置 `android:allowBackup="false"` 禁止系统云备份导出。
- **最小网络通信范围**：仅在你触发对应功能时由本机直连河工大教务、学习通、对应电商/快递官方接口；启动时仅以只读方式读取作者维护的更新配置、学期参数与公告文本，不会上传任何用户数据。
- **更新链路安全**：只接受 `https://` 更新源，并在下载完成后强制校验证书签名与当前安装包完全一致，防止更新源被篡改。

<details>
<summary><b>点击展开：系统权限与按需使用清单</b></summary>

| 系统权限 | 用途说明 | 是否必需 |
|---|---|---|
| `INTERNET` / `ACCESS_NETWORK_STATE` | 同步教务课表、学习通、查快递及检查版本更新 | 必需 |
| `POST_NOTIFICATIONS` / `SCHEDULE_EXACT_ALARM` | 课程笔记定时提醒、学习通截止提醒与校园网守护通知 | 按需授权 |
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
- 更新到新版泥工后点击添加会自动向系统申请权限或跳转安全中心权限页，打开「桌面快捷方式」返回即可自动触发添加；也可直接在桌面空白处双指捏合 → 小部件 → 搜索「泥工」。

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

### V1.0.18（当前最新正式版）
- **新增 5 款液态玻璃桌面小部件**：上线常用功能 `4×2`、当日课表 `2×2`/`4×2`/`4×4` 与周课表网格 `4×4`，支持「明日课程预告」及引导页实时预览、小米快捷方式权限自动跳转与返回自动添加。
- **接入统一身份认证渠道**：兼容正方直连与统一认证单点 `/sso/jhlogin`，修正账号/密码键盘类型与错误密码提示误判。
- **课表交互升级**：新增顶部「校历」卡片（支持点击全屏查看）、非本周悬浮 **「本周」** 一键返回按钮、上/下午/晚课分隔条及 **「显示晚课」** 开关，修复翻周期间后台刷新跳回本周与自定义左上角丢失的问题。
- **Apple 液态玻璃底栏还原**：恢复悬浮玻璃材质并优化浅色/深色模式下课表教师教室及驿站名的对比度。

### V1.0.17
- 新增独立全屏「隐私说明」与「免责与使用说明」同意书及「我的 → 关于」常驻查看入口。
- 精简新用户 3 步初始引导，新增入学年级/学制必填限制与主页 2 步高亮引导。
- 修复课程页左上角自定义图片读取失败问题，迁移安装包分发至 GitHub Releases 多镜像加速通道。

> 更多历史版本请查看 [Releases 发布记录](https://github.com/zzhouse666/nigong-HAUTers/releases)。

---

## 💬 交流反馈与 QQ 群

遇到适配问题、Bug 反馈或希望加入新功能，欢迎进群或提交 Issue：

- **QQ 交流群（群号 `1139204017`）**：[**点击一键加入泥工 QQ 交流群**](https://qun.qq.com/universal-share/share?ac=1&authKey=vPHl0bvfobt4IlUZ1yOSmHvWu%2FzbSot5RqWDCAHqgK16M47CHMwY9aMKYh5eOZ5D&busi_data=eyJncm91cENvZGUiOiIxMTM5MjA0MDE3IiwidG9rZW4iOiJqVmttam44R1E2Mk5WYmxLaEpUNEZDZWtsM3ZJaWJBTzNIbnNrRVlGc29oaWptbURXcElKKzc1YzVWK1JSYWtMIiwidWluIjoiMjAxMzMwNTk5NiJ9&data=NHlKI_Aq3cviJcHSHZmxLSQz8-kdPJgBZ2ZmUozFH-XSCfmVuFq18vVUTuNA5qYvQlSwXeFYJ32bL9U_y7fJKQ&svctype=4&tempid=h5_group_info)
- **GitHub Issues**：[zzhouse666/nigong-HAUTers/issues](https://github.com/zzhouse666/nigong-HAUTers/issues)
- **作者邮箱**：`zzhouse666@gmail.com`

---

## 🔒 安全与技术架构

- **原生单模块架构**：基于 Kotlin 2.4 + Jetpack Compose + Material 3 + `Kyant0/backdrop` 液态玻璃渲染库，采用手写轻量化依赖容器。
- **教务解析引擎**：通过 Chaquopy 内嵌 Python 3.13 + `school_sdk` 解析正方教务 JSON/HTML 课表与教务只读数据。
- **二次开发致谢**：本项目基于 [f3ngka0/youwu](https://github.com/f3ngka0/youwu)（MIT License）二次开发；教务只读查询接口参考 [whliao5am/zfnew](https://github.com/whliao5am/zfnew)（MIT License），并遵守所有上游开源组件（`AndroidX`、`OkHttp`、`ZXing`、`school-sdk`、`backdrop` 等）许可协议。

---

## ⚖️ 免责与使用说明

本应用由个人独立开发，初衷是学习 Android 开发、网络请求与数据处理，并分享给同学交流。**本应用非学校官方产品，与河南工业大学及其任何部门、院系、社团均无隶属或合作关系，也未获得任何形式的授权或委托。**

1. **非商业**：完全免费提供，不收取任何费用，不接受赞助与打赏，不投放广告，不做付费功能或会员变现；不提供代缴费、代下单、代取件等服务。
2. **用途限定**：仅限个人学习、研究与日常自用，请勿用于商业用途、二次销售、批量分发牟利或违反学校规定与法律法规的用途。
3. **风险自担**：应用通过公开渠道获取信息，随时可能失效；使用本应用产生的后果由使用者自行承担。
4. **关于下架**：若相关单位或权利人认为本应用存在侵权或不妥，请联系 `zzhouse666@gmail.com`，收到通知后将立即停止分发、下架并删除全部相关内容，不持任何异议。
