---
description: Android 客户端开发与 GlesCompose UI 库依赖规范
---

# Android 与 UI 库依赖规范

## 1. GlesCompose（`com.glassous:gles-ui`）联动规则
- **必须先推送再导包**：当需求同时涉及修改 `GlesCompose` 和 `BetterHRBUST` 时，严禁仅凭本地未推送的 `mavenLocal()` 产物让 `BetterHRBUST` 引用。
- **正确执行顺序**：
  1. 在 `GlesCompose` 中完成修改、递增 `gles-ui/build.gradle.kts` 版本号，并通过单测与 Release/Demo 构建。
  2. 提交改动、打注解标签 `v<version>` 并推送到远端 `origin`（`git push origin main v<version>`）。
  3. 远端推送成功后，再在 `BetterHRBUST/android/app/build.gradle.kts` 中升级 `implementation("com.glassous:gles-ui:<version>")` 并构建验证（如本地构建依赖 `mavenLocal()`，在推送后执行 `:gles-ui:publishReleasePublicationToMavenLocal`）。

## 2. Android 构建与包体规范
- **Debug / Release 隔离**：保持 Debug 包 `applicationIdSuffix ".debug"` 与 Release 分离，避免覆盖正式版数据。
- **签名安全**：正式签名仅通过环境变量或本地 `~/.gradle/gradle.properties` 注入，严禁将 keystore 或密码写入仓库文件；无密钥环境下必须保证未签名 Release 构建可通过。
- **AI 密钥与隐私**：Android 端 AI API Key 仅存本机加密位置（Keystore + `noBackupFilesDir`），不得明文写入日志或普通 SharedPreferences。
- **课表写操作**：AI 助手触发的课表新增/调课/取消/删除操作，必须先生成用户确认卡片，确认后通过 Room 事务写入覆盖层，**保留教务原始课表**并同步刷新小组件与上课提醒。
