# 已出分成绩统计

成绩记录仍保留教务返回的原文及 `pending` 状态。可折算成绩且带有效正学分的已出分必修课，才参与 GPA、加权平均分、优秀率、学期走势与分布。真实 0 分、五级制不合格属于已出分；免修、缓考、无可折算成绩及 0 学分不会充当 0 分。无有效成绩时 `gpaAvailable=false`，数字输出仍保持兼容，界面不呈现虚假的 0.00。

补考/重修按原有通过优先、择高规则去重，明确成绩优先于待确定记录。学位课中的通识选修按已出分的折算成绩排名，待出分暂时不能凭临时数字取代已确认高分。已获学分、教务通过状态与实际挂科学分保留原有口径，不由显示的 GPA 数字倒推资格。

`grade-measured-vectors.json` 是 Go、Web、Android、iOS 共用的语言中立夹具，包含空成绩、真实零分、待出分临时数字、未知成绩、重修、选修课取舍、最近六个有效学期。Web/油猴和桌面/TUI 共同校验趋势及分布；Android/iOS 的现有界面展示相同的 GPA、加权均分和已出分门数。Wear 当前没有成绩视图或成绩传输契约。

- Web：`cd web && npm test`，另 `npm run build:userscript && node scripts/test-gpa-measured-browser.cjs`。
- Go：`cd core && go test ./...`，桌面 `cd desktop && go test ./internal/ui`，TUI `cd tui && go test ./...`。
- Android：`GradeMeasuredSharedTest` 与原有 `GpaCalculatorTest`。
- iOS：`ios/scripts/test-grade-measured.sh`，使用实际 Swift 模型和计算器。
