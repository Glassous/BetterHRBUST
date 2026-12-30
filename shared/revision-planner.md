# 期末复习计划跨端规则

所有入口读取教务考试与在修课程，生成本地可编辑任务，不修改教务系统。考试开始后不再分配当天任务，考试当天预留30分钟；时间待定但在修课程可明确匹配的记录保留，无法安全排期的分钟显示为未安排。工作量建议按学分计算（每学分90分钟、60–720分钟范围，未知为120分钟），不等于考试难度或预计分数。按考试先后排入每日15–480分钟预算，最多向后45天。

- Web 与油猴：学业 → 考试日程 → 期末复习计划，可设置预算、编辑任务、记录部分完成、展开后续安排。
- Android：考试日程中的原生卡片；本地考试尚未读取成功时等待同步。
- iOS：学业 → 考试日程。正式计划需要同一已认证账号的完整考试历史（原子 `exam-history.json`，由 iOS 完整考试历史修复提供）；旧的无归属/完整性证明缓存只显示待同步入口。
- 桌面和 TUI：考试页的复习计划入口（TUI 按 `r`）；共享由 Go 写入器原子保存的账号计划。
- CLI：`BetterHRBUSTCLI revision --json`；预算示例 `revision --budget 90`；任务操作运行 `revision --help` 查看，需要明确课程和任务 ID。
- Wear OS：仅显示手机已保存计划的今日剩余分钟及下一门课程，不在手表上重复实现任务编辑。摘要在关键考试准备时间或北京时间午夜到期。

`shared/revision-planner-vectors.json` 的所有场景由四套实际运算核心共同读取：
- `cd web && npm run test:revision-planner`
- `cd core && go test ./academic ./store ./query`
- Android `./gradlew :app:testDebugUnitTest --tests '*RevisionPlannerTest'`
- `ios/scripts/test-revision-planner.sh`

Web 实际入口回归 `npm run test:revision-planner-browser`；Go 原生入口回归分别为桌面 `TestRevisionPlanExamEntry`、TUI `TestTUIRevisionExamEntryAndPersistence`、CLI `TestCLIRevisionCommandEditsAndQueries`。
