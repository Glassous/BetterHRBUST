# 推免成绩条件核对

已核实细则：哈尔滨理工大学计算机科学与技术学院，2024级起本科生，2026-10-26 发布，[学院细则](https://cs.hrbust.edu.cn/2026/1026/c3708a109329/pagem.htm)。只核对第4条两个成绩条件：非任选考试课程合格；补考、重修及不合格任选课程累计不超过两门。尚未计算推免绩点、排名及其他资格条件；结构化的推免绩点 `recommend.gpa` 保持为 `null`，普通 GPA 仍在学业统计中。

学院、年级及本科学生类别均从账号真实学籍获得。学生类别缺失、非本科、学院未知或不适用年级时，页面显示规则待确认；`policy`、`qualified`、`retakeLimit` 和 `retakeWithinLimit` 为 `null`，仍可报告已确认的必修课程通过情况与已记录补考重修门数。用户未出分或课程课号、属性缺失无法完成核对时保持待确认；已明确的挂科、超限按已匹配规则显示有条件未满足。当前两项符合不等于正式推免资格。

`recommend-status-vectors.json` 为四种实现共用的完全合成场景，包含未知学院和学生类别、非本科文字、待出分、限选/任选、历史不合格任选、重修去重、缺课号与同名不同课号。普通 GPA、均分及学业风险原口径不因匹配推免政策而变化。Go/桌面/TUI/CLI、Android、iOS、Web/油猴用同一份公开规则；现有手表没有成绩或推免界面。

- Web：`cd web && npm run test:recommend-status`；`npm run build:userscript && npm run test:recommend-status-browser`。
- Go：`go test ./...`（core、desktop、tui 各模块）。
- Kotlin：`RecommendSharedTest` 与 `RecommendAiFactsTest`。
- Swift：`ios/scripts/test-recommend-shared.sh`。
