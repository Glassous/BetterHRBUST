---
description: 代码修改验证命令与 Git 提交规范
---

# Git 提交与构建验证规范

## 1. 提交信息风格
遵循仓库现有的 Conventional Commits 风格，范围按端/模块标注：
- 格式：`<type>(<scope>): <简洁中文或英文说明>`
- 常见 type：`feat`、`fix`、`refactor`、`docs`、`test`、`chore`、`perf`
- 常见 scope：`web`、`android`、`desktop`、`ios`、`core`、`tui`、`server`、`admin`、`shared`、`landing`
- 示例：`fix(android): resolve post-merge compile errors across notify, widget, AI, scores, and timetable`

## 2. 按改动范围执行最小必要验证
修改代码后，在汇报完成前执行对应模块的构建或测试：
- **Web (`web/`)**：`npm run build`（如涉及学业算法，补充运行 `node scripts/test-academic-corrections.mjs`）
- **Android (`android/`)**：`.\gradlew.bat :app:testDebugUnitTest`（涉及 UI/依赖/资源时加 `.\gradlew.bat :app:assembleDebug`）
- **Core / TUI / Desktop（Go）**：在对应模块目录运行 `go test ./...`（涉及跨端算法时重点确认 `shared/parity/` 测试通过）
- **公开快照/文档索引**：改动快照数据后检查对应校验脚本（参考 `.github/workflows/validate-public-snapshots.yml`）
- **多语言词典校验**：改动文案或词典后运行 `node tools/i18n/check.mjs`

## 3. 改动边界
- 只改动与当前需求直接相关的文件，不顺手格式化无关代码。
- 避免覆盖用户本地未提交的改动，合并冲突解决后必须验证受影响端可编译通过。
