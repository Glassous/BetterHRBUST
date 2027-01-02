# BetterHRBUST iOS

原生 SwiftUI 客户端，功能对齐 Android 端（含 aTrust 2.0 校外访问）。主屏幕小组件与上课提醒不在本版本范围内。

## 打开与运行

1. 安装 Xcode 27.2 或更新版本。
2. 在 `ios/` 目录执行 `xcodegen generate`。
3. 用 Xcode 打开 `BetterHRBUST.xcodeproj`，选择 iPhone 模拟器运行。

命令行构建：

```bash
cd ios
xcodegen generate
# iPhone
xcodebuild -scheme BetterHRBUST -destination 'platform=iOS Simulator,name=iPhone 27.2' -configuration Debug build
# iPad
xcodebuild -scheme BetterHRBUST -destination 'platform=iOS Simulator,name=iPad Pro 13-inch (M5)' -configuration Debug build
# iPhone Duo（折叠屏外屏 / 内屏 / 半折姿态请在 Xcode Device Hub 切换验证）
xcodebuild -scheme BetterHRBUST -destination 'platform=iOS Simulator,name=iPhone Duo' -configuration Debug build
```

## iPad 与 iPhone Duo 适配说明

- 导航壳层基于 `TabView` + `.tabViewStyle(.sidebarAdaptable)`，在大屏与展开态提供顶部标签栏/侧边栏切换与「教务查询 / 校园与服务」侧边栏快捷入口；折叠/窄屏自动无缝保留状态并回落至底栏与弹层。
- 全面以 `horizontalSizeClass`、`verticalSizeClass` 与 `GeometryReader` 实时窗口尺寸驱动布局，不使用 `UIDevice.current.userInterfaceIdiom` 或 `UIScreen.main`。
- 在 iOS 27.1+ 设备（iPhone Duo）上通过 `#available(iOS 27.1, *)` 接入 `ArrangementView(.split)` 与 `GeometryProxy.reservedRegions(kind:)` 适配物理折痕与摄像头保留区，同时向下兼容 iOS 26.0 运行时。
- 支持 iPad 外接键盘快捷键：`⌘1`–`⌘4` 切换主页面、`⇧⌘A` 打开 AI 助手、`⌘R` 同步教务数据。

## 导出所选周课表

在「课表」中选择教学周，打开右上角「课表显示与工具」，点击「导出第 N 周课表」。系统分享面板可将 `hrbust-weekN.ics` 存到「文件」或交给日历应用处理。导出只读取本机课表，无需日历权限。

文件包含该周实际安排的课程、调入课程和自定义课程，跳过停课、已调出及时间不完整的记录。与桌面端一致，课表使用本地浮动时间。考试请从「学业 → 考试日程」单独导出。

## 演示数据

登录页提供「使用演示数据进入」。演示模式使用本地样例课表、成绩、考试与门户内容，不登录真实教务系统。日常演示模式会显示「当前为演示数据」横幅。发布页截图与录屏使用 `-screenshot` 隐藏该横幅，数据仍为脱敏演示数据。

启动参数：

- `-demo` 直接进入演示模式
- `-screenshot` 进入演示模式并隐藏演示横幅，供截图与录屏使用
- `-skipGuide` 跳过首次导览
- `-login` 停留在登录页
- `-atrust` 打开登录页并选中校外 aTrust
- `-tab 0|1|2|3|4` 切换 AI、概览、课表、学业、我的
- `-page program` 等打开二级页面

iPhone、iPad 竖屏/横屏与 iPhone Duo 的截图与录屏见 `ios/scripts/capture.py`。iPad 横屏通过 Device Hub 旋转模拟器后采集。

## 依赖

- SwiftSoup 2.15.1（HTML 解析）

密码与 API Key 保存在 Keychain。教务请求按模块处理 GBK / UTF-8。
