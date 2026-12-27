# iOS / iPad / iPhone Duo 宣传片素材清单（Issue #73）

macOS 侧采集产物，全部来自 iOS 模拟器 + `-screenshot` 脱敏演示数据，画面 100% 为 App 内内容，无桌面、无模拟器边框、无「当前为演示数据」横幅。

- 设备：iPhone（iPhone 17 Pro 模拟器）、iPad 横屏、iPhone Duo（折叠态外屏 / 展开态内屏）
- 状态栏：`axe settings status-bar preset screenshot`（9:41、满电、满格信号），浅色深图标 / 深色浅图标
- 启动参数：`-screenshot -skipGuide`（`-tab` / `-page` 定位页面）

## 静态截图 `promo/assets/screens/ios/`

| 文件 | 尺寸 (px) |
| --- | --- |
| `ios-dashboard-{light,dark}.png` | 1206×2622 |
| `ios-timetable-{light,dark}.png` | 1206×2622 |
| `ios-timetable-lesson-{light,dark}.png` | 1206×2622 |
| `ios-academic-{light,dark}.png` | 1206×2622 |
| `ios-exams-{light,dark}.png` | 1206×2622 |
| `ios-program-{light,dark}.png` | 1206×2622 |
| `ios-process-{light,dark}.png` | 1206×2622 |
| `ios-ai-{light,dark}.png` | 1206×2622 |
| `ios-ipad-landscape-dashboard-{light,dark}.png` | 2732×2048 |
| `ios-ipad-landscape-timetable-{light,dark}.png` | 2732×2048 |
| `ios-ipad-landscape-academic-{light,dark}.png` | 2732×2048 |
| `ios-ipad-landscape-ai-{light,dark}.png` | 2732×2048 |
| `ios-duo-closed-dashboard-{light,dark}.png` | 1398×2034 |
| `ios-duo-closed-timetable-{light,dark}.png` | 1398×2034 |
| `ios-duo-open-dashboard-{light,dark}.png` | 2853×2007 |
| `ios-duo-open-timetable-{light,dark}.png` | 2853×2007 |
| `ios-duo-open-academic-{light,dark}.png` | 2853×2007 |
| `ios-duo-open-ai-{light,dark}.png` | 2853×2007 |

## 录屏 `promo/assets/videos/`（合成版）

这些是可直接进宣传片编排的成品：1080×1920 / 1440×1080 竖横屏画布、30 fps 恒定帧率、首尾无黑屏白屏。

| 文件 | 时长 | 画面 | 说明 |
| --- | --- | --- | --- |
| `ios-duo-unfold-dashboard.mp4` | 6.73s | 1080×1920 | 折叠态 1.4s → 展开 → 大屏停留 2.8s → 合回折叠态 1.0s |
| `ios-duo-unfold-timetable.mp4` | 4.97s | 1080×1920 | 折叠态 1.4s → 展开 → 大屏停留 2.8s |
| `ios-duo-unfold-dashboard-dark.mp4` | 4.97s | 1080×1920 | 同上，深色星空概览 |
| `ios-iphone-lesson-swipe.mp4` | 9.60s | 1080×2348 | 课表「课」视图横向切课 4 次 |
| `ios-ipad-tabs.mp4` | 11.37s | 1440×1080 | 概览 → 课表 → 学业 → AI 助手 → 概览 |

编码统一为 H.264 / `yuv420p` / 30 fps / `-movflags +faststart` / 无音轨。

## 原始录制 `promo/assets/videos/raw/`（未加工）

模拟器 `recordVideo` 的原始输出，保留真实帧率与原始像素，未裁切、未补帧、未合成，供需要时自行重剪或核对。

| 文件 | 时长 | 画面 | 说明 |
| --- | --- | --- | --- |
| `duo-hinge-outer-raw.mp4` | 5.70s | 1398×2034 | 同一次铰链操作的**外屏**（display 1）原始录制，仅拍到折叠态 |
| `duo-hinge-inner-raw.mp4` | 7.88s | 2006×2852 | 同一次铰链操作的**内屏**（display 3）原始录制，仅拍到大屏态，需旋转 90° 观看 |
| `iphone-lesson-swipe-raw.mov` | 9.60s | 1206×2622 | 课表切课原始录制 |
| `ipad-tabs-raw.mov` | 11.37s | 2048×2732 | iPad 标签切换原始录制，带 90° 旋转元数据 |

## iPhone Duo 展开动画的两种版本

`xcrun simctl io <udid> recordVideo` 一次只绑定一块 display。Duo 的物理铰链在 15°–30° 之间会把画面从外屏（1398×2034）切到内屏（2853×2007），单流录制在切换点必然断流；内屏在 50° 以下还会输出纯黑。所以模拟器里**录不到**连续的铰链帧——`raw/` 下那两段就是证据：外屏那段只有折叠态，内屏那段只有大屏态，中间没有过渡。

因此两个版本并存，按需取用：

- **合成版**（`ios-duo-unfold-*.mp4`）：用严格对齐的同页两态重建过渡，折叠态推进虚化淡出、大屏态从虚化拉回清晰并展开到满宽，交接只发生在双方都重度模糊的区间内，避开交叉淡化重影与非等比拉伸。首尾各有静止帧便于对齐旁白，可直接进片。
- **原始版**（`raw/duo-hinge-*-raw.mp4`）：不经任何加工的两段真实录制，保留了切换点前后的完整实拍过程（含断流黑场），适合需要确认真机行为或自行决定如何衔接时使用。

真机补拍物理铰链连续帧后，直接替换合成版三个文件即可，时长与画幅保持一致。
