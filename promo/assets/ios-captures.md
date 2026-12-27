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

## 录屏 `promo/assets/videos/`

| 文件 | 时长 | 画面 | 说明 |
| --- | --- | --- | --- |
| `ios-duo-unfold-dashboard.mp4` | 6.73s | 1080×1920 | 折叠态 1.4s → 展开 → 大屏停留 2.8s → 合回折叠态 1.0s |
| `ios-duo-unfold-timetable.mp4` | 4.97s | 1080×1920 | 折叠态 1.4s → 展开 → 大屏停留 2.8s |
| `ios-duo-unfold-dashboard-dark.mp4` | 4.97s | 1080×1920 | 同上，深色星空概览 |
| `ios-iphone-lesson-swipe.mp4` | 9.60s | 1080×2348 | 课表「课」视图横向切课 4 次 |
| `ios-ipad-tabs.mp4` | 11.37s | 1440×1080 | 概览 → 课表 → 学业 → AI 助手 → 概览 |

编码统一为 H.264 / `yuv420p` / 30 fps / `-movflags +faststart` / 无音轨。

## iPhone Duo 展开动画的录制说明

`xcrun simctl io <udid> recordVideo` 一次只绑定一块 display。iPhone Duo 的物理铰链在 15°–30° 之间会把画面从外屏（display 1，1398×2034）切到内屏（display 3，2853×2007），单流录制在切换点必然断流，且内屏在 50° 以下会输出纯黑，因此**无法**在模拟器里录到连续的铰链帧。

按 Issue 第二节的兜底方案，展开片用**严格对齐的两个状态**重建：同一页面、同一主题、同一演示会话下的 `duo-closed` 与 `duo-open` 截图，在 1080×1920 竖屏画布上做模糊交接过渡——折叠态推进虚化淡出，大屏态从虚化拉回清晰并放大到满宽，两态交接只发生在双方都处于重度模糊的区间内，避免交叉淡化时的重影与非等比拉伸。首尾各有一段静止帧，可直接对齐旁白节拍。

若后续需要在真机上补拍物理铰链连续帧，替换这三个文件即可，时长与画幅保持一致。
