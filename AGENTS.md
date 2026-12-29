# BetterHRBUST 与 UI 库依赖规范

- **UI 库（`GlesCompose` / `com.glassous:gles-ui`）必须先推送再导包**：当需求同时涉及修改 `GlesCompose` 和 `BetterHRBUST` 时，严禁在本地直接改完 UI 库就仅凭未推送的 `mavenLocal()` 产物让 `BetterHRBUST` 引用。
- 正确顺序：
  1. 先在 `GlesCompose` 中完成修改、递增 `gles-ui/build.gradle.kts` 版本号、通过单测与 Release/Demo 构建。
  2. 提交改动、打注解标签 `v<version>` 并推送到远端 `origin`（`git push origin main v<version>`）。
  3. 远端推送成功后，再在 `BetterHRBUST/android/app/build.gradle.kts` 中升级 `implementation("com.glassous:gles-ui:<version>")` 并构建验证（如本地构建依赖 `mavenLocal()`，在推送后执行 `:gles-ui:publishReleasePublicationToMavenLocal`）。
