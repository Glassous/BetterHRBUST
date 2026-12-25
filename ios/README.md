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
xcodebuild -scheme BetterHRBUST -destination 'platform=iOS Simulator,name=iPhone 27.2' -configuration Debug build
```

## 演示数据

登录页提供「使用演示数据进入」。演示模式使用本地样例课表、成绩、考试与门户内容，不登录真实教务系统。截图与录屏均应标明演示数据。

启动参数：

- `-demo` 直接进入演示模式
- `-skipGuide` 跳过首次导览
- `-login` 停留在登录页
- `-atrust` 打开登录页并选中校外 aTrust
- `-tab 0|1|2|3` 切换四个主标签
- `-page program` 等打开二级页面

## 依赖

- SwiftSoup 2.15.1（HTML 解析）

密码与 API Key 保存在 Keychain。教务请求按模块处理 GBK / UTF-8。
