# 成绩试算跨端规则

仅使用教务同步取得的真实课程、考核方式和已出分记录。用户输入的是假设分数，不会写回成绩单。教务给出完整的加权比例（所有项目正权重合计100%、没有未识别的附加条款）才进行分项计算和目标反推；否则只允许手填假设总评。

- 百分制输入0–100，最多两位小数。空白与真实零分分别处理。
- 百分比和输入分数采用整数百分之一单位计算，反推某项目需要的整数分数时向上取整；超过100表示目标不可达。
- 必修 GPA 采用项目已有五分制（60分=1.0，五级制成绩按原有规则折算）。待出分、缓考等未取得有效成绩的行不计入基线；零分与不合格仍是真实已出成绩。同一课程重修/补考按原有择优规则合并，不重复计算学分；任选、限选、未知属性或无可计入学分不进入必修 GPA。
- Web/油猴：已有真实学业成绩页试算（#138），可在两个实现都存在时运行 `node web/scripts/test-grade-forecast-parity.mjs`。
- Android：成绩页原生卡片；只读当前账号课程及成绩缓存。
- iOS：成绩页原生卡片。已验证的账号、教务源和教务内部学生 ID 共同确定试算来源，再按学期保存课程和成功返回的已出成绩；旧缓存缺少内部 ID 或当前登录未验证该 ID 时只显示待同步，已取得课程而未取得成绩时可计算单科总评、绩点。直连和 aTrust 共享官方账号源，自定义源独立；清理离线缓存时删除来源。
- 桌面：学业中心成绩页中打开成绩试算；输入变化即时更新，账号/课程变更清除假设。
- TUI：成绩页按 `g` 打开试算，左/右切课程，上/下选项目，Enter 输入或提交，`u` 更换反推项目。
- CLI：`BetterHRBUSTCLI forecast --json` 列出可用课程和考核方式；例如 `forecast --course Q --part 平时=90 --part 实验=80 --target 80 --unknown 期末`。完整规则缺失时使用 `--total` 手填假设总评。
- Wear OS：不传输假设成绩，不增加手表上的复杂成绩编辑；实际成绩页与试算继续在有相应交互能力的设备上操作。

回归场景集中于 `shared/grade-forecast-vectors.json`（不是 storage.json 缓存夹具）；JavaScript、Go、Kotlin 和 Swift 四端读取同一数据。实际入口测试：Go 桌面 `TestDesktopGradeForecastEntry`、TUI `TestTUIGradeForecastScoreEntry`、CLI `TestCLIGradeForecastUsesReadOnlyCache`。核心 Kotlin 测试 `./gradlew :app:testDebugUnitTest --tests '*GradeForecastTest'`；Swift `ios/scripts/test-grade-forecast.sh`。
