<p align="center">
  <img src="docs/assets/mascot.png" width="200" alt="BetterHRBUST 吉祥物" />
</p>

<h1 align="center">BetterHRBUST ✨</h1>

<p align="center">现代化哈理工教务在线 · 课程表 · 成绩 GPA · 考试日程 · Web / 油猴 / Windows · macOS · Linux 桌面端 / Android / 终端</p>

<p align="center">
  <a href="./LICENSE"><img src="https://img.shields.io/badge/License-MIT-blue.svg" alt="License" /></a>
  <a href="./web/"><img src="https://img.shields.io/badge/Web-Vue%203-42b883.svg" alt="Web" /></a>
  <a href="./android/"><img src="https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84.svg" alt="Android" /></a>
  <a href="./desktop/"><img src="https://img.shields.io/badge/Desktop-mygo%20%2B%20MD3E-4355B9.svg" alt="Desktop" /></a>
  <a href="./desktop/"><img src="https://img.shields.io/badge/Platform-Windows%20%7C%20macOS%20%7C%20Linux-0078D6.svg" alt="Platform" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/actions/workflows/build-desktop-native.yml"><img src="https://github.com/Glassous/BetterHRBUST/actions/workflows/build-desktop-native.yml/badge.svg" alt="Desktop CI" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/actions/workflows/build-userscript.yml"><img src="https://github.com/Glassous/BetterHRBUST/actions/workflows/build-userscript.yml/badge.svg" alt="Userscript CI" /></a>
  <a href="https://awesomemygo.dev/apps/betterhrbust"><img src="https://awesomemygo.dev/badge.svg" alt="Listed on Awesome MyGo" /></a>
</p>

<!-- 快捷下载：发版时请把下方 releases/latest/download 链接中的版本号（2.3.0）同步替换为新版本 -->
<p align="center">
  <a href="https://github.com/Glassous/BetterHRBUST/releases/latest/download/BetterHRBUST-2.3.0-desktop-all.zip"><img src="https://img.shields.io/badge/下载-桌面端全平台包-0078D6?logo=windows&logoColor=white" alt="下载桌面端全平台包" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/releases/latest"><img src="https://img.shields.io/badge/下载-Windows_安装版-0078D6?logo=windows&logoColor=white" alt="下载 Windows 安装版" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/releases/latest"><img src="https://img.shields.io/badge/下载-Windows_便携版-5C2D91?logo=windows&logoColor=white" alt="下载 Windows 便携版" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/releases/latest"><img src="https://img.shields.io/badge/下载-Android_APK-3DDC84?logo=android&logoColor=white" alt="下载 Android APK" /></a>
  <a href="https://raw.githubusercontent.com/Glassous/BetterHRBUST/dist/better-hrbust.user.js"><img src="https://img.shields.io/badge/安装-油猴脚本-990000?logo=tampermonkey&logoColor=white" alt="安装油猴脚本" /></a>
  <a href="https://github.com/Glassous/BetterHRBUST/releases"><img src="https://img.shields.io/badge/全部版本-Releases-181717?logo=github&logoColor=white" alt="全部版本" /></a>
</p>

自制的现代化哈尔滨理工大学教务在线（URP）客户端：Web / 油猴 / 桌面端（Windows · macOS · Linux）/ Android 原生 / 终端界面五端同源。

Android 源码版本为 **2.3.0（versionCode 17）**，上课提醒升级为全设备可用的「上课提示」：小米澎湃 OS 3 呈现为超级岛、Android 16 设备走实况通知，其余设备回落为普通通知；设置页移除适配自检，调试包内置模拟提醒入口。资料索引来自教务处公开下载栏目，包含 **9 个分类、97 条资料及 126 个附件链接**；网页与 Android 使用同一份索引。正式安装包以 [Releases](https://github.com/Glassous/BetterHRBUST/releases) 中已经发布的文件为准。

新版发布页位于 [`landing/`](landing/README.md)，提供浅色/深色主题、平台下载入口和使用指南。GitHub Pages 工作流只在原仓库 `Glassous/BetterHRBUST` 的 `main` 分支部署，PR 和 fork 只构建验证。

哈理工教务在线（`http://jwzx.hrbust.edu.cn/academic/`）基于清华教育在线 / 优慕课 URP 架构，为早期 JSP 应用：缺乏公开 API 与官方文档、网页编码不统一（GBK / UTF-8 混用）、真实功能路径深藏于模块调度器后。

**BetterHRBUST** 致力于将其重塑为现代、优雅、跨平台且具备离线体验的教务工作台：100% 真实教务直连，零模拟假数据，并提供完整的逆向接口文档与自动化探测工具。

```
BetterHRBUST/
├── docs/api/        # 接口逆向文档（13 篇，手写整理，详细踩坑记录）
├── tools/probe/     # 接口探测与逆向工具（零依赖 Node.js CLI + 网页控制台）
├── web/             # 现代化 Web 客户端（Vue 3 + Vite + Tailwind CSS）
├── server/          # 意见反馈服务端（Go + Gin + MongoDB，Redis 限流）
├── admin/           # 意见反馈管理端（Vue 3 + Vite + Tailwind CSS，独立部署）
├── android/         # Android 原生客户端（Kotlin + Jetpack Compose + Room）
├── tui/             # 终端界面（Go + Bubble Tea v2，可独立登录同步 + 内置 AI 对话）+ --json CLI
├── shared/          # 跨端共享数据（校历、资料索引、parity 一致性向量）
└── desktop/         # 桌面端（Go + mygo + MD3E，Windows / macOS / Linux）+ 内置 WebView 浏览器
```

---

## 🌟 核心特性

- **教学评价助手**：支持一键读取问卷、预填评分和评语，供确认或修改后逐门提交。Web、油猴、Android 和原生桌面端均支持，也可手动配置问卷。每门课程重新取得隐藏字段，提交后读取学校列表核对；问卷结构不同、记录重复或状态未确认时停止，不自动重发 POST。学校未开放评价或返回空列表时，不能进行真实提交。
- **资料查找**：按标题与分类检索教学管理、教务管理、学籍管理、实践教学等公开资料，打开学校原文和附件。不复制附件文件、不处理登录 Cookie；目录索引可离线搜索，访问原文及下载仍需网络。抓取时间显示在页面内。

- **100% 真实教务直连**：不使用任何模拟数据，数据全部直连哈理工教务在线系统，保障准确性。
- **自定义教务地址（Web / 桌面端 / 终端界面）**：教务在线地址默认是官方 `http://jwzx.hrbust.edu.cn/academic/`，也可以在设置页指向其他 URP 部署（例如 `https://jwzx.example.edu.cn/homepage/index.do`），随时一键恢复默认；地址只替换 scheme / host / port，`/academic/` 路径约定与全部业务逻辑保持不变。网页版**优先直连**该地址；浏览器拦下跨域响应时自动改由本地 `/academic` 转发（`npm run dev` / `npm run preview` 内置，运行中换地址无需重启，登录会话与 302 跳转照常可用），油猴经 `GM_xmlhttpRequest` 跨域；桌面端由 Rust 反代按 `storage.json` 的配置逐请求选择上游（302 收敛回本地、会话 Cookie 按站点隔离）；终端界面用设置页「教务地址」行或 `--base-url` 临时覆盖，并与桌面端共用同一份配置。切换地址不会删除既有会话与缓存。
- **独立现代化登录**：简洁高效的单列登录面板，支持验证码实时刷新、记住密码（账号密码混淆后仅存本机，重新登录自动填入，取消勾选立即清除）与会话快速切换；切换前结束旧会话并刷新验证码，核对返回的学号后才更新身份与缓存，旧同步结果不会覆盖新账号；按服务端实际错误区分学号/密码错误、账号不存在与验证码错误，表单标签不会覆盖错误原因。
- **登录即全量同步 · 之后只读本地**：登录成功后一次性拉取全部教务数据并持久化；日常打开与切换页面只读本地缓存，**不再自动请求教务**。仅在「每天首次打开」与「手动刷新」时联网，刷新入口位于顶栏（Android 为「更多」页首行）。
- **离线持久化与柔性会话提示**：教务 Session 失效或断网时自动无缝加载本地缓存；会话失效提示按周节流——刚登录一周内不打扰，仅在登录页告知已失效，手动刷新则要求重新登录。
- **概览工作台**：
  - 今日剩余课程展示（课程下课后不再计入，全部结束后显示 0 门）
  - 近期考试速览（智能时间过滤：未来考试与过去 7 天内考试，历史状态统一为“已结束”）
  - 学业核心指标（已获得学分 / 培养方案总学分、平均学分绩点 GPA、挂科门数），其中已获得学分与培养方案页**同口径**（同一门课只计一次、已通过的课程按方案归集），并附学位绩点 / 补考重修 / 挂科学分三项特色算法摘要，以及可展开的 GPA 公式与统计口径说明
- **智能课程表**：支持按周次切换、当前周高亮、单双周过滤、节次时段分布与课程详情。
- **成绩与 GPA 分析**：历年成绩汇总、按学期/课程性质筛选、不及格标记；采用**哈理工官方五分制绩点**（60 分 = 1 绩点，90—100 分 = 4.0—5.0；五级制 优秀 4.5 / 良好 3.5 / 中等 2.5 / 及格 1.5），重修与补考记录自动合并去重。
- **学业统计仅统计必修课**：GPA、加权平均分、优秀率、不及格门数、累计挂科学分与学业风险预警**全部只统计必修课**，限选与任选不参与上述基础指标；学位绩点采用独立的两门通识选修规则，培养方案按已通过课程归集，避免选修课拉低或虚高学业指标。
- **特色学业算法**：除标准 GPA 外，另提供**学位证算法**（学业课加最高 E 类一门、再加剩余 A–E 类最高一门，排除 0 学分；平均学分绩点 ≥ 1.5）、**推免资格自检**（必修课全部合格、补考重修累计 ≤ 2 门）、**学业风险预警**（必修课累计挂科学分判定留降级 / 退学），阈值以学校教务处口径为准。
- **培养方案与学分进度**：与教务培养方案深度对齐，直观展示各课组学分要求与已获进度；读取方案真实总要求，不虚构 160 学分。专业选修按该份教务方案展示候选课与实际门数要求；例如要求 10 学分、4 门，就分别核对两项，不把所有候选课的学分相加。课组页按完整课号核对已公布成绩，显示还差的学分或门数，单组达标不等于毕业审核通过。
- **考试日程与倒计时**：清晰掌握考场、座号、时间及考试倒计时。
- **空教室检索**：按校区、教学楼、周次推算空闲自习教室。
- **教学进程与阶段（Web / 桌面端 / 油猴）**：把教务处「本科教学进程表」这张 33 个学期、每学期数十行 × 二十多个符号的 Excel 网格重新分层——按学期与校区整理，进度相同的班级合并成一组，再把逐周符号合并成「第 5 周运动会、第 10–11 周技能训练、第 12–19 周综合实践、第 20 周起放假」这样的阶段区间；指定自己的班级后置顶显示该班阶段时间轴，标注当前教学周；课程表页也会显示所选周次对应的教务阶段。数据是随应用打包的公开快照（默认最近 8 个学期），离线可查，页面标注原站更新日期与原文链接。
- **学籍档案与我的课程名录**：学籍关键信息一览，查看自己本学期修读的课程。
- **原生 Android 客户端**：Kotlin + Jetpack Compose 原生实现，Material You 动态取色与深浅色主题、边到边全屏 + 悬浮胶囊导航坞、自适应双栏成绩页（列表 / 明细）、下拉刷新；Room 本地持久化 + DataStore 会话偏好，离线同样可用。
- **版本更新检测**：桌面端（设置页底部）与 Android 端（「更多」页底部）内置基于 GitHub Release 的更新检测——启动时静默检查一次（按天节流），并提供手动「检查更新」；发现新版本时展示版本号与更新日志，一键跳转 Release 页面自行下载。网页与油猴版不显示该模块。
- **桌面端命令行模式**：安装包附带独立控制台程序 `BetterHRBUSTCLI.exe`，在终端查询概览、课表、成绩与 GPA、考试、培养方案、公告、学籍与课程名录，支持 `--json` 供脚本与 AI 工具解析；安装时自动把安装目录写入用户 PATH。命令行只读本地缓存、不联网（登录交给交互式终端界面或图形界面完成），未登录且无本地数据时以退出码 `2` 给出提示。设置页内置命令文档与可一键复制的 AI SKILL。
- **终端界面（TUI）**：基于 Go + Charm（Bubble Tea v2 / Lip Gloss / Glamour）的全屏终端客户端，十一个页面按**卡片栅格**排版——概览页六张卡片同屏呈现学籍、学期进度、学业指标、今日与本周课程、近期考试、缓存健康；课表页左侧周网格右侧当日时间轴；成绩页带学期绩点走势、分数分布与待关注清单。交互上 `tab` 在卡片间换焦点、方向键在卡片内移动、`enter` 下钻，配合命令面板、三套主题（深色 / 浅色 / 16 色兼容）与**三档字形**（Unicode / 纯 ASCII / Nerd Font 图标）。**终端可以完全独立使用**：按 `9` 打开「登录与同步」，学号 / 密码 / 图片验证码（验证码以半块真彩色铺在页面底部整宽渲染，可 `ctrl+g` 放大、`ctrl+o` 交给系统看图器）一次输入，登录成功即全量同步，写回与图形界面共用的那份 `storage.json`；之后打开图形界面，登录态、会话 Cookie 与全部数据都已在，用户没有任何"先后顺序"要记。`--json` 非交互模式的结构与退出码与 `BetterHRBUSTCLI` 完全一致，并额外提供 `--json sync`。
- **Android 对话式 AI 教务助手**：在底部导航栏最左侧独立 AI 圆形按钮（平板端位于左侧导航栏上方）或课表选项菜单进入对话式 AI 助手，支持**打字输入、系统原生语音输入与图片/通知截图（可框选裁剪范围）**。密钥由 Android Keystore 加密存于本机 `noBackupFilesDir`（可在 AI 设置面板或「我的 → 教务工具 → DeepSeek API Key」管理，默认直连 DeepSeek 官方 `deepseek-flash`，亦支持切换模型或 OpenAI 兼容接口）。助手通过 Function Calling 调用本机缓存查询工具，直接回答 GPA、学位绩点、学分进度、今日/本周课表、考试安排、在修课程、校园公告与脱敏学籍等问题；同时支持自然语言或截图识别**新增课程、跨周调课/换教室、取消某次排课、删除自定义课与还原**，所有课表写操作均先在对话流内生成交互式确认卡片，经用户确认后经 Room 事务写入本地覆盖层（保留教务原始课表）并同步刷新桌面小组件与上课提醒。
- **原生 LLM 接入（Web / 桌面端 / 终端界面）**：三端共用同一套 AI 配置（`base_url` / `model` / `api_key` / 温度 / 轮次 / 超时 / 发送学籍）与同一份系统提示词，对接任意 OpenAI 兼容服务（DeepSeek / OpenAI / Ollama / vLLM / 智谱 / Moonshot），通过 function calling 调用九个**只读**查询工具——工具与页面共用同一批缓存与统计函数，因此模型给出的数字与界面永远一致。需要「启用」与「同意数据出网」双开关，打开时弹确认框；学籍字段在离开进程前已打码（参数表与 TUI 完全一致），关闭「发送学籍」时模型连调用入口都没有；对话不落盘。桌面端由 Rust 内置服务以**同源代理**（`/__app/ai/chat`）转发，页面 CSP 不必为任意 base_url 放行，API Key 也不进入 JS 上下文；配置落在独立的 `ai-config.json`，与 `storage.json` 分开存放。终端界面只读同一份配置，在图形界面填过一次即可用。
- **跨端口径一致性向量**：`shared/parity/` 存放 13 类语言中立的黄金用例（GPA、学位绩点、推免、风险预警、学分进度、教学周、周次、节次、考试时间、课表拆解、就绪状态、打码、命令输出），由 Web / 桌面端 / 终端界面共读；任何一端改了算法而没同步期望值，它自己的测试就会红。
- **五端统一口径**：Web、油猴、桌面端、Android 与终端界面共用同一套业务口径（API 路径、解析规则、五分制绩点与特色算法、缓存与刷新策略），任一端的结果可互相印证；算法黄金用例固化在 `shared/parity/` 由多端共读。

---

## 🚀 快速上手

### 1. 网页客户端 (`web/`)

运行现代 Web 界面：

```bash
# 进入前端目录
cd web

# 安装依赖
npm install

# 启动开发服务器（已配置教务在线反向代理）
npm run dev
```

启动后访问提示的本地地址（如 `http://localhost:5173/`）。

> [!TIP]
> 哈理工教务在线运行于校园网环境。在校外访问时，请确保已连接校园 VPN 或校园 WebVPN。

构建生产版本：

```bash
npm run build
```

---

### 2. Android 客户端 (`android/`)

在「更多」页进入「教学评价助手」或「资料查找」。Android 网络层保留 HTTP，限制同源跳转，禁止自动重放表单 POST；教学评价采用 GBK 编码并刷新每门课程的隐藏令牌。

Kotlin + Jetpack Compose 编写的原生 Android 客户端，与 Web 端共用同一套业务口径（接口路径、HTML 解析规则、五分制绩点与特色算法、缓存与刷新策略）。

**环境要求**：Android Studio（或 JDK 21）+ Android SDK；运行设备 **Android 11（API 30）及以上**。

```bash
cd android

# 构建 Debug 安装包（产物：app/build/outputs/apk/debug/BetterHRBUST-2.3.0-android-debug.apk）
./gradlew :app:assembleDebug

# 构建正式安装包（产物：app/build/outputs/apk/release/BetterHRBUST-2.3.0-android.apk）
./gradlew :app:assembleRelease

# 运行单元测试（JVM）
./gradlew :app:testDebugUnitTest
```

Windows 下把 `./gradlew` 换成 `gradlew.bat` 即可：

```powershell
cd android
.\gradlew.bat :app:assembleDebug
```

Debug 与 Release 完全分离：Debug 包带有 `applicationIdSuffix ".debug"`（安装后包名为 `com.glassous.betterhrbust.debug`），可与正式版在同一台设备共存、互不覆盖，版本号显示为 `2.3.0-debug`；正式版覆盖升级仍只依赖同一份正式签名。

构建完成后用 `adb install -r app\build\outputs\apk\debug\BetterHRBUST-2.3.0-android-debug.apk` 安装到设备，或直接在 Android Studio 中运行。
开启 R8 压缩后 Release 包体量约 **3.8 MB**（产物 `BetterHRBUST-<version>-android.apk`；未提供密钥时为未签名包，文件名不变），Debug 包约 66 MB（含调试符号与未压缩资源）。

> [!NOTE]
> Release 构建（`./gradlew :app:assembleRelease`）已启用 R8 代码压缩与资源压缩（规则见 `app/src/main/keepRules/`）。
> 签名配置位于 `app/build.gradle.kts` 的 `signingConfigs`，从环境变量 / Gradle 属性读取密钥；未提供密钥时退回未签名包，
> 因此无密钥的 PR 构建依然可以通过。因教务在线为 `http` 明文站点，Manifest 中显式开启了 `usesCleartextTraffic`。

**正式签名（保证旧版本可直接覆盖升级）**

正式分发必须**始终使用同一份密钥**签名，否则设备会因「签名不一致」拒绝覆盖安装。仓库已在 CI 中接入该密钥，只需一次性配置以下 Secrets（仓库 Settings → Secrets and variables → Actions）：

| Secret | 说明 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 正式 keystore（`.jks`）文件的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码（storePassword） |
| `ANDROID_KEY_ALIAS` | 密钥别名（keyAlias） |
| `ANDROID_KEY_PASSWORD` | 别名密码（keyPassword） |

生成 Base64（Windows，写入剪贴板后粘贴为 Secret 值）：

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("D:\path\to\release.jks")) | Set-Clipboard
```

同一份密钥也可用于本地签名，写入 `~/.gradle/gradle.properties`（不入库）：

```properties
androidKeystorePath=D:\\path\\to\\release.jks
androidKeystorePassword=xxxx
androidKeyAlias=xxxx
androidKeyPassword=xxxx
```

发布前可用 `apksigner verify --print-certs BetterHRBUST-<版本>-android.apk` 核对新旧安装包的签名证书指纹是否一致。

> [!IMPORTANT]
> **安装包命名格式**：`./gradlew :app:assembleRelease` 直接产出 `BetterHRBUST-<版本>-android.apk`
> （如 `BetterHRBUST-2.3.0-android.apk`，命名规则见 `app/build.gradle.kts` 的 `androidComponents` 块，版本号取自同一处的 `appVersionName`，无需手动重命名），
> 与桌面端安装版 `BetterHRBUST-<版本>-windows-setup.exe`、便携版 `BetterHRBUST-<版本>-windows-portable.zip`
> 保持同一命名格式，便于用户识别与 README 快捷下载链接对齐。
> 详见「[发布 Release 与更新检测](#5-发布-release-与更新检测)」。

**客户端特性**：

| 模块 | 说明 |
| --- | --- |
| 登录 | 学号 / 密码 / 验证码，支持验证码点击刷新与记住密码（账号密码混淆后仅存本机，下次自动填入）；会话 Cookie 由自定义 `CookieJar` 托管 |
| 概览 | 学生信息卡（姓名、学号、学院专业、当前教学周）、五分制 GPA / 已获学分 / 未通过门数、特色算法摘要、近期考试倒计时、今日课程、功能九宫格 |
| 课程表 | 周次滑杆切换、按天查看、单双周过滤、课程详情底部弹窗 |
| 成绩 | **自适应双栏**（平板 / 横屏为列表 + 明细并排）、课程搜索、选课属性与及格状态筛选、补考重修合并标记、成绩明细 |
| 考试 | 近期考试倒计时轮播 + 全部考试清单 |
| 培养方案 | 毕业进度总览、各课组「已获 / 要求」学分对照、课组内课程展开 |
| 空教室 / 我的课程名录 / 学籍档案 | 教室占用推算、本人本学期课程查询、学籍基本信息与异动记录 |
| 更多与设置 | 首行**手动刷新数据**按钮、教务公告、深浅色主题（系统 / 浅色 / 深色）、Material You 动态取色、清理离线缓存、退出登录 |

> [!TIP]
> 与 Web 端一致，Android 端也在**登录时一次性全量拉取并持久化**，之后仅「每天首次打开」与「手动刷新」联网；
> 会话失效提示同样按周节流，不会反复打扰。

---

### 3. 油猴脚本客户端（Tampermonkey）

无需本地启动 dev server：可一键将整个客户端打包为**单文件油猴脚本**，安装后直接访问教务在线（`http://jwzx.hrbust.edu.cn/`）即自动接管旧版 JSP 页面。所有请求与原版教务系统完全同源（Cookie 会话、验证码、GBK 解码行为一致），无任何中转服务。

```bash
cd web
npm ci
npm run build:userscript   # 产物: web/dist-userscript/better-hrbust.user.js（单文件，样式与图片全内联）
```

安装与使用说明见 [`web/USERSCRIPT.md`](./web/USERSCRIPT.md)。合并后 GitHub Actions 会自动构建并发布到 `dist` 分支，普通用户可直接从下面的 raw 地址一键安装（油猴凭 `@updateURL` 自动检查更新）：

```
https://raw.githubusercontent.com/Glassous/BetterHRBUST/dist/better-hrbust.user.js
```

> [!TIP]
> 油猴版与 Web 版共用同一套业务代码（client / api / parser / views），**零改动**。
> 选课等写操作请通过油猴菜单「查看原版教务系统」回到官方页面办理。

---

### 4. 桌面端 Windows / macOS / Linux (`desktop/`)

纯 Go + [mygo](https://github.com/egoist/mygo) + MD3E 的原生桌面客户端：
零 CGO、无 Node / Rust 运行时，界面由 mygo 直接绘制；教务请求由 Go 直连，
本地数据与终端界面共用同一份 `storage.json`。内置 MD3E 主题、莫奈取色、
AI 学业助手与 WebView 浏览器窗口（Windows / macOS 外链优先在应用内打开，
Linux 保持零 WebView 依赖并回退系统浏览器）。

```bash
cd desktop
go tool mygo build                          # 当前平台开发构建（macOS 得到 .app）
make release-bundle VERSION=2.3.0           # 本机发布包（Linux / macOS）
```

```powershell
# Windows 安装包 + 便携包
powershell -File .\packaging\windows\build-installer.ps1 `
  -AppVersion 2.3.0 -PackageVersion 2.3.0 -Arch amd64
```

Linux 用 `desktop/packaging/linux/install.sh` 与 `desktop/cmd/packlinux` 生成
tar.gz / deb / rpm；macOS 用 `desktop/packaging/macos/build-pkg.sh`（或 `make release-bundle`）
生成 `.app.zip` / `.dmg` / `.pkg`。详细步骤见 [`desktop/README.md`](./desktop/README.md)。
CI 的 `build-desktop-native.yml` 会构建 Windows（amd64 / arm64）、
Linux（amd64 / arm64）与 macOS arm64，并合并为 `BetterHRBUST-<版本>-desktop-all.zip`
Actions 产物；也可在 Actions 中手动 `workflow_dispatch`。

安装版与便携版都附带命令行程序（安装时自动写入用户 PATH），数据与图形界面同源：

```powershell
BetterHRBUSTCLI status                  # 登录状态与本地数据概览
BetterHRBUSTCLI summary                 # 今日课程、近期考试、学业指标
BetterHRBUSTCLI timetable --date 2026-11-13   # 指定某天的课程
BetterHRBUSTCLI scores --course 线性代数 --merged  # 单门课记录与合并结论
BetterHRBUSTCLI scores --json           # 成绩与 GPA（机器可读，供脚本 / AI 工具）
BetterHRBUSTCLI check                   # 错误检查（数据完整性、会话、同步失败项）
BetterHRBUSTCLI skill --save .          # 导出给 AI 工具使用的 SKILL
```

命令行严格只读本地缓存、不联网；登录（图片验证码）仍需在图形界面完成。
架构、体积/内存目标、开发与分发细节、命令与退出码语义见
桌面端源码目录 [`desktop/`](./desktop/)。

---

### 5. 终端界面 (`tui/`)

在终端里浏览全部教务数据（需要 Go 1.26+）：

```bash
cd tui
make build
./bin/betterhrbust-tui
```

不需要任何前置步骤：按 `9` 打开「登录与同步」，输入学号、密码与终端里直接渲染出来的图片验证码，登录成功会自动全量同步。也可以在桌面端或网页端登录一次，终端随后直接复用同一份会话与缓存。

常用按键：`1`–`9`/`0`/`,` 切换页面 · `9` 登录与同步 · `ctrl+p` 命令面板 · `ctrl+j` AI 对话 · `ctrl+r` 重读缓存 · `ctrl+t` 换主题 · `?` 帮助。

非交互模式与桌面端命令行完全兼容，输出结构与退出码一致：

```bash
./bin/betterhrbust-tui --json summary --date 2026-11-13
./bin/betterhrbust-tui --json scores --failed --property 必修
./bin/betterhrbust-tui --json check --strict
./bin/betterhrbust-tui --json sync          # 用已保存的会话立即同步一次
```

AI 对话默认关闭，在设置页（`,`）填写接口地址、模型与 API Key 后开启。细节见 [`tui/README.md`](tui/README.md)。

教务地址同样在设置页修改：`教务地址` 行填自定义站点（可粘贴主页链接或只填域名，留空即官方默认），`恢复默认教务地址` 行带确认；修改即写入 `config.json`，本次运行立即生效。只想临时换一次、不动配置文件时用：

```bash
./bin/betterhrbust-tui --base-url https://jwzx.example.edu.cn
```

图形端设置页改过地址后，终端只在自身未配置时只读复用该值。

### 6. 服务端、意见反馈与管理端

意见反馈由独立服务端承载（Web 端同源反代 `/api`；桌面端与 Android 端直连服务端；油猴端不提供入口），管理端用于阅读反馈。
服务端不代理教务请求、不保存任何学生信息，详见「隐私、安全与合规声明」。

```bash
# ① 启动依赖（本地开发：MongoDB + Redis）
docker run -d --name bh-mongo -p 27017:27017 mongo:7
docker run -d --name bh-redis -p 6379:6379 redis:7-alpine

# ② 启动服务端（默认 http://127.0.0.1:9191）
cd server
cp .env.example .env      # 按需修改，生产环境务必替换 JWT_SECRET
                          # 该文件是服务端配置的唯一来源，容器部署也复用它
go test ./...             # 单元测试
go run ./cmd/server

# ③ 创建初始超级管理员（无 -password 时自动生成口令并打印一次）
go run ./cmd/seed-admin -username admin -nickname 超级管理员

# ④ 启动 Web 端（会自动把 /api 代理到服务端）
cd ../web && npm install && npm run dev        # http://localhost:5173

# ⑤ 启动管理端（独立部署，不进入容器）
cd ../admin && npm install && npm run dev      # http://localhost:5174
```

**容器化部署（web + server + MongoDB + Redis，不含管理端）**：

```bash
cp server/.env.example server/.env   # 必须替换 JWT_SECRET；容器直接复用这份服务端配置
cp .env.example .env                 # 可选：仅用于调整对外映射端口（默认 9191 / 8080）
docker compose up -d --build
docker compose exec server seed-admin -username admin -nickname 超级管理员
# Web: http://localhost:8080   |   接口: http://localhost:9191/api/healthz
```

> 服务端配置只维护 `server/.env` 一处：本地开发由 `config.Load()` 直接读取，
> 容器内由 `docker-compose.yml` 的 `env_file` 注入。仅 `MONGO_URI`、`REDIS_ADDR`、
> `PORT`、`TRUSTED_PROXIES` 会在容器内被 compose 覆盖为容器内网取值；
> `JWT_SECRET`、SMTP 等其余配置对本地与容器完全一致，不再需要两处同步。
>
> **版本信息中转与附件转存 COS**（`.env` 完整注释见 `server/.env.example`）：
> - `GITHUB_WEBHOOK_SECRET`：GitHub 仓库 Settings → Webhooks 添加 `https://bthadmin.vodyanitsa.top/api/hooks/github-release`
>   （`application/json`，勾选 **Release** 事件），Secret 与该变量一致；HMAC-SHA256 校验失败或非本仓库事件会被拒绝。
> - `COS_REGION` / `COS_BUCKET` / `COS_SECRET_ID` / `COS_SECRET_KEY`：建议使用 CAM 子账号，最小权限仅授予专用桶 `releases/*` 前缀的读写。
>   桶设为公有读（或绑定 CDN 加速域名并用 `COS_PUBLIC_BASE_URL` 指定），客户端下载直连 COS，不经服务端中转，支持断点续传。
> - `COS_PUBLIC_BASE_URL`：可选 CDN 域名；`RELEASE_POLL_INTERVAL_MINUTES`（默认 12 分钟）与 `RELEASE_KEEP_VERSIONS`（默认保留最新 2 版）可调。
> - COS 未完整配置时版本中转接口 `GET /api/release/latest` 仍可用（返回 GitHub 直链）；GitHub 拉取失败时返回缓存并标记 `stale`。
> - 运维提醒：COS 下行流量按量计费，上线后请在腾讯云控制台为该桶配置 CDN 缓存策略与**用量 / 费用告警**；
>   生产 `.env` 修改后需重启服务端（1Panel systemd 部署执行 `systemctl restart betterhrbust-server`）。

管理端可构建为静态产物后由任意静态服务器托管，并把 `/api` 反向代理到服务端
（或在 `admin/.env.local` 中设置 `VITE_API_BASE` 指向服务端地址）：

```bash
cd admin && npm run build   # 产物：admin/dist
```

---

### 7. 发布 Release 与更新检测

桌面端与 Android 端的更新检测优先读取自建中转接口 `GET https://bthadmin.vodyanitsa.top/api/release/latest`
（数据来自服务端缓存的 GitHub latest Release，附件链接已按 COS 转存状态逐个切换为 COS 或 GitHub 直链），
中转失败或超时自动回退 `https://api.github.com/repos/Glassous/BetterHRBUST/releases/latest`（请求按天节流与版本比较口径不变）。
发现新版本后浏览器下载入口指向本平台附件直链（无匹配附件时回退 Release 页面）。landing 页面同样中转优先、GitHub 回退，
双通道均不可用时使用 `landing/src/links.js` 中指向真实 tag 的兜底链接。

| 端 | 更新检测入口 | 当前版本来源 |
| --- | --- | --- |
| 桌面端（Windows / macOS / Linux） | 设置页「服务与工具 → 版本更新」卡片 | 构建时注入的桌面端版本号（`desktop/internal/version`） |
| Android | 「更多」页最底部「关于与更新」 | `app/build.gradle.kts` 的 `appVersionName`（即 `versionName`） |
| Web / 油猴 | 不显示更新模块（油猴凭 `@updateURL` 自动更新） | — |

**Release 产物命名**（统一格式 `BetterHRBUST-<version>-<平台>[-<形态>].<扩展名>`）：

| 平台 | 文件名 | 生成方式 |
| --- | --- | --- |
| 桌面端全平台包 | `BetterHRBUST-<version>-desktop-all.zip` | `build-desktop-native.yml`（含 Windows / Linux / macOS 全部产物） |
| Windows amd64 安装版 | `BetterHRBUST-<version>-windows-setup.exe` | `build-installer.ps1 -Arch amd64` |
| Windows amd64 便携版 | `BetterHRBUST-<version>-windows-portable.zip` | 同上（安装包同目录三个 exe 压缩） |
| Windows arm64 安装版 | `BetterHRBUST-<version>-windows-arm64-setup.exe` | `build-installer.ps1 -Arch arm64` |
| Windows arm64 便携版 | `BetterHRBUST-<version>-windows-arm64-portable.zip` | 同上 |
| Linux（Debian / Ubuntu） | `BetterHRBUST-<version>-linux-amd64.deb` / `-linux-arm64.deb` | `build-desktop-native.yml` |
| Linux（RHEL / Fedora / openSUSE） | `BetterHRBUST-<version>-linux-x86_64.rpm` / `-linux-aarch64.rpm` | 同上 |
| macOS（Apple Silicon） | `BetterHRBUST-<version>-macos-arm64.pkg` / `.dmg` / `.app.zip` | `packaging/macos/build-pkg.sh` / `make release-bundle` |
| Android | `BetterHRBUST-<version>-android.apk` | `./gradlew :app:assembleRelease`（构建脚本自动命名，见 `app/build.gradle.kts`） |

**发布流程**：

1. 桌面端可在 Actions 的 `build-desktop-native.yml` 运行记录中下载各平台产物；Android 从 Actions 的 `BetterHRBUST-Android` 下载 CI 已签名、已按 `BetterHRBUST-<version>-android.apk` 命名的 APK；
2. 打 tag `v<version>`（如 `v2.3.0`）并创建 Release，标题建议 `BetterHRBUST v<version>`，正文填写更新日志；
3. 桌面端产物由 `build-desktop-native.yml` 生成 Actions Artifact（`workflow_dispatch` 可手动跑），按需上传到该次 Release；Android 产物手动上传；
4. 把 README 顶部「快捷下载」徽章与 `landing/src/links.js` 中的 `FALLBACK_RELEASE_TAG` / `FALLBACK_RELEASE_VERSION` 同步替换为新版本（仅作双通道均不可用时的兜底；正常展示与下载链接由服务端实时下发）。

> [!TIP]
> **tag 统一用 `v<version>`**：桌面端与 Android 共用同一个 Release（内含三份产物）。
> 检测逻辑走 `/releases/latest`，tag 前缀（`v` / `desktop-v` / `android-v`）都会被正确剥离比较；
> 但若为单端单独打 tag 发 Release，另一端会把该版本误判为自己的更新，故保持统一 tag。

客户端以 `tag_name` 做版本比较、以 Release 正文作为更新日志、以 `html_url` 作为跳转下载地址；
仓库尚无 Release 时检测按「暂无更新」静默处理。

---

### 8. 接口探测工具 (`tools/probe/`)

教务系统改版或需验证底层接口时，可直接运行逆向探测工具：

```bash
# 方式一：网页控制台（推荐，零依赖，浏览器内登录）
node tools/probe/server.mjs --open

# 方式二：命令行探测
node tools/probe/probe.mjs --user 你的学号
```

**探测工具亮点**：
- **模块调度揭示**：自动跟随 `accessModule.do` 302 重定向揭示真实功能路径。
- **参数收割补测**：自动从响应中提取 `studentId`、`cid` 等关键标识进行缺参补测。
- **自动隐私脱敏**：落盘前自动对学号、姓名、证件号、手机号等关键个人隐私进行星号脱敏。
- **零外部依赖**：仅需 Node.js ≥ 18。

---

## 📚 接口逆向文档 (`docs/api/`)

在深入代码前，推荐先阅读手写接口文档中心 [`docs/api/README.md`](./docs/api/README.md) 与全局总览 [`00-overview.md`](./docs/api/00-overview.md)：

| 文档 | 对应业务 | 关键接口与说明 |
| --- | --- | --- |
| [00-overview.md](./docs/api/00-overview.md) | 全局总览 | 架构、编码异构、会话失效机制、内部 ID 机制 |
| [01-auth.md](./docs/api/01-auth.md) | 认证与会话 | `getCaptcha.do` 验证码拉取、`j_acegi_security_check` 登录认证 |
| [02-score.md](./docs/api/02-score.md) | 成绩与 GPA | `studentOwnScore.do` 历年成绩、GPA 及排名 |
| [03-timetable.md](./docs/api/03-timetable.md) | 课程表 | `showTimetable.do` 学期课表、周次与单双周 |
| [04-program.md](./docs/api/04-program.md) | 培养方案 | `programTree.do` 课组层级、学分要求与毕业审核 |
| [05-exam.md](./docs/api/05-exam.md) | 考试日程 | `studentQueryAllExam.do` 考场安排、座号与时间 |
| [06-classroom.md](./docs/api/06-classroom.md) | 空教室查询 | `roomschedule*.jsdo` 教学楼自习教室空闲占用推算 |
| [07-calendar.md](./docs/api/07-calendar.md) | 校历与周次 | `viewCalendarInfo.do` 当前教学周、真实开学日期 |
| [08-profile.md](./docs/api/08-profile.md) | 学籍档案 | `showPersonalInfo.do` 个人学籍与学籍异动记录 |
| [09-notice.md](./docs/api/09-notice.md) | 教学公告 | `calendarViewList.do` 教务在线通知列表 |
| [10-course.md](./docs/api/10-course.md) | 课程查询接口 | `courseSearch.do` 课程库检索 |
| [11-selection.md](./docs/api/11-selection.md) | 选课相关 | 选课批次与选课状态提示（查询类） |
| [12-portal.md](./docs/api/12-portal.md) | 门户与上下文 | `studentContext.do`、`menu.do` 上下文与菜单树 |

---

## 🔒 隐私、安全与合规声明

1. **隐私安全至上**：
   - 网页客户端采用纯前端直连与本地缓存架构，所有会话凭证（Cookie）及个人信息**仅保存在用户本地浏览器内**，不上传到任何服务器。
   - Android 客户端同样为直连架构：会话 Cookie 由本地 `CookieJar` 持有，教务数据落盘于应用私有目录（Room 数据库），登录态与偏好存于 DataStore，**不请求任何第三方服务**，卸载应用即清除全部本地数据。
   - 探测工具默认启用自动脱敏逻辑，测试数据落盘前自动屏蔽敏感隐私字段。
2. **服务端只保存意见反馈文本**（`server/`，服务于 Web / Android / 桌面端的「意见反馈」功能）：
   - 服务端不代理教务请求、不接触教务会话，**不建立任何学生实体**：数据库中不存在学号、教务内部 ID、成绩、课表、Cookie、设备信息等字段。
   - 反馈记录只包含：反馈正文、用户选填的联系方式、开启「实名发布」时随反馈一并提交的姓名文本、是否匿名、阅读状态与提交时间。姓名仅作为该条反馈的一部分存放，不与任何账号建立关联。
   - 访问日志只记录方法、路径、状态码与耗时，**不记录 IP、User-Agent 与请求体**；限流计数保存在 Redis 中且仅保存来源地址的加盐哈希，并随过期时间自动清除，不做持久化。
   - 提交入口仅在已登录教务时开放，但登录凭证不会随反馈上传；管理端账号口令以 bcrypt 哈希存储。
2. **只读保护原则**：
   - 本项目核心目标为**改善信息查询与日程体验**。
   - 任何涉及修改教务数据的高风险写操作（如选课、退课、修改学籍等）均不在客户端内提供，请登录官方教务系统原站办理。
3. **友好访问原则**：
   - 接口请求均采用防抖与按需加载策略，配合本地持久化缓存，有效减少对学校教务服务器的不必要请求与访问负担。

---

## 🛠️ 技术栈

### Web 端 (`web/`)

- **框架**：Vue 3 (Composition API / `<script setup>`)
- **构建工具**：Vite 5
- **样式方案**：Tailwind CSS v4
- **工具链**：Node.js 原生 ES Modules
- **持久化**：存储门面 `services/storage.js` 按环境自动选择——Web 版 localStorage /
  油猴版 GM 扩展存储（`GM_getValue` 等，清理站点数据不丢）/ 桌面版 Rust 后端
  落盘 `storage.json`（经本地服务 `/__app/storage` 端点）；承载教务数据缓存 + 会话与时间戳 +
  「记住密码」凭证（密码经 XOR + Base64 混淆后落盘，不存明文）

### Android 端 (`android/`)

- **语言**：Kotlin 2.3.21（Java 21 目标）
- **UI**：Jetpack Compose（Compose BOM 2026.09）+ Material 3 + Material You 动态取色
- **导航与自适应**：Navigation Compose 2.10 + Material 3 Adaptive（`ListDetailPaneScaffold` 双栏成绩页）
- **网络与解析**：OkHttp 4.12（自定义 `CookieJar` 托管 JSESSIONID）+ Jsoup 1.18（HTML 解析，GBK / UTF-8 双解码自适应）
- **本地持久化**：Room 2.8（课表 / 成绩 / 考试 / 档案 / 培养方案 / 公告 分表缓存）+ DataStore Preferences（登录态、时间戳、主题偏好、「记住密码」凭证）；凭证不参与系统云备份与换机迁移
- **序列化与并发**：kotlinx.serialization 1.7 + kotlinx.coroutines 1.9
- **构建**：AGP 9.3 · `compileSdk 37` / `minSdk 30`（Android 11+）/ `targetSdk 36` · Release 启用 R8 代码与资源压缩
- **测试**：JUnit4 + kotlinx-coroutines-test（JVM 用例：解析器对抗性用例、Cookie 会话、GBK/UTF-8 解码、五分制绩点、学位选修规则、课程时间与学分统计边界）

### 终端界面 (`tui/`)

- **语言与模块**：Go 1.26（独立模块 `github.com/Glassous/BetterHRBUST/tui`，不依赖 Rust 工具链）
- **TUI 框架**：Bubble Tea v2（`charm.land/bubbletea/v2`）+ Lip Gloss v2（样式与布局）+ Bubbles v2（按键绑定）
- **Markdown 渲染**：Glamour v2（AI 回复最终渲染，流式期间走纯文本以避免每帧重排版）
- **状态管理**：`Screen` 接口 + 注册表；外壳 `Update` 为固定五段链（尺寸 → 全局 → 浮层 → 数据 → 当前页）
- **数据层**：读 `storage.json`，同步时合并写回（只改自己负责的键，其余原样保留；临时文件 + 原子改名；解析不了的文件绝不覆盖）；宽松反序列化（数字/字符串/布尔互通，坏记录只丢自己）；Windows / macOS / Linux 三平台目录解析一次做对
- **教务同步**：`internal/campus` 独立实现 HTTP（Cookie Jar + GBK 自适应）、验证码、登录与七类数据解析（`x/net/html`，逐字段对齐 `parser.js`）；会话与图形界面共用 `academic-session.json`，写入时若图形界面在线则同时推给它的 `/__app/storage`，避免被内存镜像覆盖
- **LLM**：手写 OpenAI 兼容客户端（`net/http` + 自实现 SSE 解析，无 SDK 依赖），支持工具调用多轮循环、看门狗超时与推理流分离
- **测试**：13 类跨端黄金向量 + 每页视图快照（含「每行不超过终端宽度」的 CJK 对齐断言）+ 假 SSE 服务覆盖协议边界
### 桌面端 (`desktop/`)

- **容器**：mygo 原生窗口 + MD3E 组件（纯 Go，零 CGO、无 WebView 主界面）
- **数据层**：直接复用 `core/` 的教务客户端、同步与查询服务，与 TUI / CLI 共用 `storage.json`
- **命令行**：`BetterHRBUSTCLI.exe` / `BetterHRBUSTTUI.exe` 与主程序同目录，
  安装器写入 PATH；只读本地缓存，输出结构与 TUI `--json` 一致
- **浏览器**：Windows / macOS 使用 mygo `WebView` 打开外链；Linux 回退系统默认浏览器

### 服务端 (`server/`)

- **语言与框架**：Go 1.26 + Gin（默认监听 `9191`）
- **数据库**：MongoDB（`go.mongodb.org/mongo-driver`，仅 `feedback` / `admins` 两个集合）
- **限流**：Redis（固定窗口计数，故障自动降级放行；仅保存来源地址的加盐哈希）
- **鉴权**：JWT（HS256）+ bcrypt；改密／暂停会递增令牌版本，使已签发令牌立即失效
- **接口**：`POST /api/feedback` 公开提交；`/api/admin/*` 管理端登录、反馈阅读、管理员管理
- **初始化**：`go run ./cmd/seed-admin` 创建初始超级管理员（未指定口令时自动生成并一次性打印）

### 管理端 (`admin/`)

- 与 Web 端同技术栈（Vue 3 + Vite 5 + Tailwind CSS v4）、同 UI 组件与视觉风格
- 独立部署，不进入容器编排：权限分「超级管理员（可创建／暂停管理员、可删除反馈）」与
  「管理员（仅阅读反馈、可标记已读）」，首次登录强制改密


### 显示与账号切换

概览统计卡片按内容区域的实际宽度排列，适配高 DPI 和浏览器缩放。“GPA 计算说明”可展开查看五分制换算、加权公式、两门通识选修、0 学分排除及补考重修口径。

切换账号会调用原站 `logout_security_check`，并确认受保护页面已返回登录页，再重新取得验证码；退出失败时不会继续提交新账号凭证。身份页请求禁用 HTTP 缓存，避免复用旧账号档案；客户端核对学校返回的学号后才确认登录。旧账号缓存会清理，尚未完成的旧同步结果不再写回新账号。学号输入示例为 `2401234567`。

### Android 自适应课表组件与账号隔离

账号切换统一使用教务原站的退出地址，并在新验证码会话中重新认证。网页与油猴共享登录 Cookie、禁用私有数据 HTTP 缓存；Android 只读取当前账号的档案缓存，切号后丢弃旧登录轮次的异步结果，避免姓名、成绩与课表串号。诊断工具按服务端实际错误文字区分账号密码错误与验证码错误。

保留现有周视图与日视图组件，并新增标准桌面双日课表组件，左侧今天、右侧明天：离线读取已验证账号的课表，支持浅深色、按尺寸显示课程、点击进入课表；教学周优先使用教务处公布的校历，其他未收录学期按可靠同步日期推进。系统后台更新可能延迟，组件显示更新时间，不承诺准点刷新。本地 Android 单元测试、Lint、Debug 与 Release 构建已通过；组件在 Android 模拟器的尺寸、主题、字号、空态、独立滚动与账号隔离测试中已通过；红米 K80 Pro / HyperOS 4.0.0.10 真机验证仍待完成。

本地组件测试可使用 `./gradlew assembleDebug -PlocalWidgetPreview=true`，生成独立包名的调试包，可与维护者签名的正式版共存；默认构建的包名不变。

课表组件左右两列分别支持纵向滚动，时间标签复用应用课表的课程配色。今天只显示尚未结束的课程，页眉包含星期，右下角显示今天已上课的门数 / 当天总门数。课程结束及午夜触发本地刷新；系统未允许精确闹钟时，后台更新可能被延后，可在「更多」中的「课表组件准点更新」开启系统授权。

推免自检将两个条件分别呈现：补考与重修累计门数为 0、1、2 时，门数状态均为良好；是否有未合格的必修成绩单独显示，不用总资格判断给门数标红。

Android 课表小组件默认占用 4 列 × 2 行，支持拖动调整尺寸：宽布局显示今天与明天，窄布局只显示今天，单行布局只显示下一节课（今天没有剩余课时显示明天的第一节）。两列可独立滚动，结束的课程自动隐藏；背景在浅深色切换和缓存更新时保持不透明。实际网格尺寸由桌面启动器决定。

三个固定尺寸的 Glance 课表组件（周视图 4×4、日视图 2×3 / 4×4）已补齐 12 小时周期刷新与浅色/深色预览图；周视图与宽版按 vivo 原子组件的 4×4 尺寸（280dp），窄版改为 2×3（120×190dp，vivo 官方三档网格之外）的「今日剩余课程」紧凑列表，不再显示节次数字列，课程名占满整行。`vivo_widget` / `vivoWidgetVersion` / `vivo.widget.description` 以注释块留在清单中，等通过 vivo 原子组件平台审核后再启用——未审核时声明会让组件从桌面「应用挂件」列表消失，转入只收录审核组件的「原子组件」库。可缩放的双日课表保持普通 AppWidget。原子岛属于 vivo 白名单能力，未上架应用无法接入，调研结论与真机验证方法见 [`docs/research/2026-11-vivo-originos-adaptation.md`](docs/research/2026-11-vivo-originos-adaptation.md)。

课表星期表头增加月/日，随所选教学周变化；周视图、日视图及双日桌面组件也显示对应日期。单行组件显示下一节课所属日期，而不是固定显示今天。未收录的学期缺少可靠日期锚点时提示同步，不推测学期起点。

### 校历、课程交互与真实界面展示

已核对[教务处 2026–2027 学年校历](http://jwzx.hrbust.edu.cn/homepage/infoSingleArticle.do?articleId=416)：秋季 2026-08-31 至 2027-01-10、春季 2027-03-01 至 2027-07-11，均为 19 个教学周（含考试）。校历表中的第 20–26 周包含假期，不能作为课表教学周。网页、油猴和 Android 共用同一份校历数据；旧缓存中的第 26 周不会再覆盖实际当前周。从组件点击进入时定位当前教学周与日期，课程卡片使用短暂缩放反馈，关闭详情后恢复原配色。

培养方案查询先读取原站学生查询参数，再取得方案结果；没有返回有效学分要求时保留原缓存并报告同步失败，不能把已修课程学分当作毕业要求。历史成绩单未提供教师字段的课程明确显示“未提供教师信息”。网页、油猴和桌面端都支持顶栏浅深色切换；桌面外部链接通过现有导航守卫交给系统浏览器。成绩表短表头和属性标签不拆字，窄窗口使用表格内部横向滚动。

发布页直接复用客户端的布局、概览、课表、成绩、资料查找与教学评价助手组件，仅注入虚构数据。多端区域使用实际客户端渲染截图，Android 图片由独立测试包在模拟器中渲染并截图，浅深色各一张。截图中没有真实学生账号数据；教学评价助手会先要求配置和确认，再逐门提交与核对结果。

---

## 📦 开源库声明

BetterHRBUST 建立在众多开源项目之上。以下列出直接驱动各端功能、或随构建产物一同分发的主要开源组件；版权归各项目作者所有，均按各自许可证使用，完整条款与版权声明见对应项目仓库。间接依赖（npm / Gradle / Go modules 的传递依赖）同样遵循各自的许可证。

### Web · 管理端 · 发布页（`web/` · `admin/` · `landing/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [Vue 3](https://github.com/vuejs/core) | 前端框架（Composition API / SFC） | MIT |
| [Vite](https://github.com/vitejs/vite) | 构建与开发服务器 | MIT |
| [Tailwind CSS](https://github.com/tailwindlabs/tailwindcss) | 原子化样式方案 | MIT |
| [@vitejs/plugin-vue](https://github.com/vitejs/vite-plugin-vue) | Vue 单文件组件编译 | MIT |
| [GSAP](https://github.com/greensock/GSAP) | 页面过渡动画与发布页动效 | GSAP Standard "No Charge" License |

> GSAP 采用官方标准免费许可（自 3.13 起核心与全部插件免费）；其余组件均为 MIT。

### Android（`android/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [Kotlin](https://github.com/JetBrains/kotlin) | 开发语言与标准库 | Apache-2.0 |
| [Jetpack Compose](https://github.com/androidx/androidx)（UI / Foundation / Material 3 / Material Icons） | 声明式原生 UI | Apache-2.0 |
| [AndroidX](https://github.com/androidx/androidx)（Core / Activity / Lifecycle / Navigation / Adaptive） | 基础组件与自适应布局 | Apache-2.0 |
| [Glance](https://developer.android.com/jetpack/androidx/releases/glance) | 桌面课表小组件 | Apache-2.0 |
| [Room](https://developer.android.com/jetpack/androidx/releases/room) | 本地数据库缓存 | Apache-2.0 |
| [DataStore](https://developer.android.com/jetpack/androidx/releases/datastore) | 偏好与登录态存储 | Apache-2.0 |
| [OkHttp](https://github.com/square/okhttp) | HTTP 请求与 Cookie 会话 | Apache-2.0 |
| [Jsoup](https://github.com/jhy/jsoup) | HTML 解析（GBK / UTF-8） | MIT |
| [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) / [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines) | 序列化与协程并发 | Apache-2.0 |
| [Kyant0 Backdrop](https://github.com/Kyant0/AndroidLiquidGlass) | 液态玻璃背景效果 | Apache-2.0 |
| [JUnit 4](https://github.com/junit-team/junit4) | JVM 单元测试 | EPL-1.0 |
| [AndroidX Test](https://github.com/androidx/androidx) / [Espresso](https://github.com/androidx/androidx) | 仪器测试 | Apache-2.0 |

### 终端界面（`tui/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [Bubble Tea v2](https://github.com/charmbracelet/bubbletea) / [Bubbles v2](https://github.com/charmbracelet/bubbles) | TUI 框架与组件 | MIT |
| [Lip Gloss v2](https://github.com/charmbracelet/lipgloss) | 终端样式与布局 | MIT |
| [Glamour v2](https://github.com/charmbracelet/glamour) | Markdown 渲染 | MIT |
| [Chroma](https://github.com/alecthomas/chroma) / [Goldmark](https://github.com/yuin/goldmark) / [Bluemonday](https://github.com/microcosm-cc/bluemonday) | 语法高亮 / Markdown 解析 / HTML 清洗（间接依赖） | MIT / MIT / BSD-3-Clause |
| [golang.org/x/sys](https://pkg.go.dev/golang.org/x/sys) · [x/net](https://pkg.go.dev/golang.org/x/net) · [x/text](https://pkg.go.dev/golang.org/x/text) | 系统调用、HTML 解析与文本编码 | BSD-3-Clause |

### 桌面端（`desktop/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [mygo](https://github.com/egoist/mygo) | 原生窗口、UI 绘制与 WebView | MIT |
| [mygo-md3e](https://github.com/imicola/mygo-md3e) | MD3E 主题组件 | MIT |
| [go.digitalxero.dev/rpm](https://pkg.go.dev/go.digitalxero.dev/rpm) | RPM 安装包生成 | MIT |
| [golang.org/x/image](https://pkg.go.dev/golang.org/x/image) · [x/sys](https://pkg.go.dev/golang.org/x/sys) | 图像处理与系统调用 | BSD-3-Clause |

### 服务端（`server/`）

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [Gin](https://github.com/gin-gonic/gin) | HTTP 框架 | MIT |
| [golang-jwt/jwt v5](https://github.com/golang-jwt/jwt) | JWT 鉴权 | MIT |
| [go-redis](https://github.com/redis/go-redis) | Redis 客户端与限流 | MIT |
| [MongoDB Go Driver](https://github.com/mongodb/mongo-go-driver) | 反馈数据存储 | Apache-2.0 |
| [golang.org/x/crypto](https://pkg.go.dev/golang.org/x/crypto)（bcrypt） | 管理员口令哈希 | BSD-3-Clause |
| [cos-go-sdk-v5](https://github.com/tencentyun/cos-go-sdk-v5) | 腾讯云 COS 附件上传 / 校验 / 清理 | MIT |

### 开源致谢

感谢 Leisurelybear 的 [Hrbust-Auto-Eva](https://github.com/Leisurelybear/Hrbust-Auto-Eva)（MIT）。教学评价助手的一键预填参考了该项目的问卷填写和评分组合。

### 说明

- **本项目自身**以 [MIT 许可证](./LICENSE) 开源；上述第三方组件的版权与许可条款保持不变，不因本项目许可证而变更。
- **桌面端与终端界面**为 Go 静态编译产物，随二进制附带 Go 运行时（BSD-3-Clause）；Android 包内含 Kotlin 标准库（Apache-2.0）。Apache-2.0 组件如附带 `NOTICE` 文件，其声明随依赖一同保留。
- **MongoDB 与 Redis** 仅作为服务端运行依赖（Docker 镜像 / 外部服务）使用，不随本项目源码分发，请分别遵循其自身的服务端许可条款。
- **接口探测工具**（`tools/probe/`）为零第三方依赖的 Node.js 脚本；`shared/` 的校历、资料索引与黄金用例均为本项目自制数据。
