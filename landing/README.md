# BetterHRBUST 发布页

Vue 3 + Vite 静态发布页。提供全端功能介绍、Windows / macOS / Linux / Android / TUI / 油猴下载、使用指南、FAQ、主题切换、响应式全屏目录与备案信息展示。

## 本地开发与构建

```bash
cd landing
npm ci
npm run dev       # 启动开发服务器（端口 5174）
npm run build     # 生成 dist 生产产物
npm run preview   # 预览构建结果
```

图片和脚本均使用相对路径（`base: './'`），支持部署在任意子路径下。

页面通过 GitHub Releases API 读取原仓库最新公开版本与附件地址（自动匹配 Windows 安装版/便携版、Linux `.deb`/`.rpm`、macOS `.pkg`/`.dmg`/`.app.zip`、全平台整合包及 Android APK）。API 不可用或尚无匹配附件时，按钮会平滑回退到正式 Releases 页面。

## 页面结构与预览机制

- **Web / 桌面端实时视图**：`ClientDemo.vue` 缩放独立预览框（`1440×900` PC 宽度），在 `ActualClientPreview.vue` 中直接复用 `web/` 的 `AppLayout`、`DashboardView`、`TimetableView`、`ScoreView`、`ProgramView`、`ResourcesView` 与 `AiChatDrawer` 等真实组件；示例数据与时间仅在 `?client-preview=` 路由内注入，所有教务请求均在本地拦截。
- **CLI 模拟输出**：「06 / 终端工作台与命令行」的上方窗口采用纯前端绘制的 `BetterHRBUSTCLI` 终端输出模拟（含 `summary` 与 `exams --json`）。
- **Android / TUI 双主题截图**：每个功能均同步展示 Android 原生端与 TUI 终端界面截图，点击可打开原生 `<dialog>` 放大预览，且随页面浅色/深色主题自动切换。
- **iOS 多形态截图**：「07 / iOS 原生多形态」展示 iPhone、iPhone Duo 展开/折叠与 iPad 横屏的概览页，浅色/深色随页面主题切换。
- **响应式目录**：宽屏（`> 1460px`）在右侧固定显示目录；窄屏（`<= 1460px`）在右下角显示悬浮「目录」按钮，点击后以平滑过渡展开全屏覆盖式目录。首屏 Hero 区域自动隐藏目录。

## 截图采集工具链（可复用）

`landing/public/screenshots/` 下的 Android、TUI 与 iOS 素材均使用完全虚构且脱敏的示例数据（如学号 `2401234567`、`林同学` / `张演示`、虚拟课程与考场）采集，严禁混入个人真实教务数据。

iOS 素材命名约定：

- 页面引用：`ios-dashboard-*`、`ios-duo-open-dashboard-*`、`ios-duo-closed-dashboard-*`、`ios-ipad-landscape-dashboard-*`。
- 素材库只收录 PNG 截图，不收录录屏视频。
- iOS 采集使用演示数据，并通过启动参数 `-screenshot` 隐藏「当前为演示数据」横幅。

### 1. 采集 TUI 终端截图（无需真实终端窗口）

依赖 Go 与 Playwright（Edge/Chromium）：

```powershell
cd landing
npm run capture:tui
```

原理：脚本调用 `tui/cmd/preview-render`（使用内存中的虚构 `storage.json` 与 `ai-chat-sessions.json`），直接渲染 `dark` 与 `light` 两套主题的真实 Bubble Tea ANSI 帧，再由 Playwright 导出高清 PNG 至 `public/screenshots/tui-*.png`。

### 2. 采集 Android 真机截图（隔离预览包，不影响日常数据）

依赖已连接 `adb` 的 Android 设备与 Android SDK：

```powershell
# 1) 构建并安装独立预览包（包名后缀 .debug.widgetpreview，与 debug/release 完全隔离）
cd android
.\gradlew.bat -PlocalWidgetPreview=true :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app\build\outputs\apk\debug\BetterHRBUST-2.2.0-android-debug.apk
adb install -r -t app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk

# 2) 运行自动化采集脚本（注入脱敏数据 + 切换浅/深双主题并拉取全部页面截图）
cd ..\landing
npm run capture:android
```

说明：`NativePreviewTest`、`MainActivity.kt` 与 `AiAssistantScreen.kt` 中的预览跳转逻辑均严格限定在 `packageName.endsWith(".widgetpreview")` 时才生效，不会对正式版（`release`）与常规调试版（`debug`）产生任何影响。

### 3. 采集 iOS 模拟器截图与录屏

依赖 macOS、Xcode Simulator、AXe 与 ffmpeg。脚本会启动 iPhone、iPad 竖屏、iPad 横屏、iPhone Duo 展开/合上五种目标，注入演示数据并隐藏演示横幅：

```bash
# 编译安装后采集截图，并把精选 PNG 写入 landing/public/screenshots
python3 ios/scripts/capture.py screenshots --build --landing

# 只录走查视频，输出到 ios/capture-output/videos，不会写入 landing
python3 ios/scripts/capture.py videos --build

# 也可在 landing 目录复用同一套截图流程
cd landing
npm run capture:ios
```

常用参数：`--forms iphone,ipad,ipad-landscape,duo-open,duo-closed`、`--out`、`--videos-out`。完整截图在 `ios/capture-output/screenshots/`，录屏默认不入库。

### 4. 一键全量采集与回归验证

```powershell
cd landing
npm run capture:all    # 重新采集 TUI + Android 全部截图（需已安装 widgetpreview 包）
npm run build
npm run test:build     # 静态资源与相对路径校验
npm run test:browser   # Playwright 1440px / 390px 双视口、双主题、动效与无障碍回归
```
