package cli

import (
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
)

var cliLocale = ""

func clit(zh, en string) string {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	return i18n.Text(loc, zh, en)
}

func clitf(zh, en string, args ...any) string {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	return i18n.Textf(loc, zh, en, args...)
}

func runTextCommand(out, errOut *Printer, opts Options, service *query.Service, dataDir string, settings config.Config) int {
	cliLocale = i18n.EffectiveLocale(settings.UI.Language)
	command := opts.Command
	if command == "sync" {
		return runSyncCommand(out, errOut, service, dataDir, settings, false)
	}

	readiness := service.Readiness()
	if dataCommands[command] && !readiness.OK() {
		return reportTextBlocked(errOut, readiness)
	}

	switch command {
	case "status":
		renderStatusText(out, service.Status(), readiness)
		return store.ExitOK
	case "summary":
		renderSummaryText(out, service, service.Summary(opts.Query))
		return store.ExitOK
	case "timetable":
		renderTimetableText(out, service, service.Timetable(opts.Query))
		return store.ExitOK
	case "scores":
		renderScoresText(out, service, service.Scores(opts.Query))
		return store.ExitOK
	case "exams":
		renderExamsText(out, service, service.Exams(opts.Query))
		return store.ExitOK
	case "plan":
		renderPlanText(out, service, service.Plan(opts.Query))
		return store.ExitOK
	case "notices":
		renderNoticesText(out, service, service.Notices(opts.Query))
		return store.ExitOK
	case "profile":
		renderProfileText(out, service, service.Profile())
		return store.ExitOK
	case "courses":
		renderCoursesText(out, service, service.Courses(opts.Query))
		return store.ExitOK
	case "doctor":
		renderDoctorText(out, service.Doctor())
		return store.ExitOK
	case "check":
		data := service.Check(opts.Query)
		renderCheckText(out, data)
		return exitCodeForCheck(data, opts.Query.Strict)
	default:
		errOut.Line(clit("未知命令：", "Unknown command: ") + command)
		return store.ExitError
	}
}

func reportTextBlocked(errOut *Printer, readiness store.Readiness) int {
	errOut.Line(clit("无法查询：", "Cannot query:"))
	errOut.Line("  " + readiness.Message)
	errOut.Line(clit("提示：执行 `BetterHRBUSTCLI doctor` 可查看数据文件与路径诊断。", "Tip: run `BetterHRBUSTCLI doctor` to inspect data files and paths."))
	return readiness.ExitCode()
}

func renderHeader(out *Printer, title string) {
	out.Line("BetterHRBUST · " + title)
}

func renderFooter(out *Printer, service *query.Service) {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	out.Blank()
	out.Line(clit("数据同步时间：", "Synced at: ") + i18n.SyncTextLabel(loc, service.LastSyncText()))
	if service.Offline() {
		out.Line(clit(
			"提示：当前为离线缓存（登录状态已失效），可运行 `BetterHRBUSTCLI tui` 或在图形界面重新登录刷新。",
			"Note: offline cache (session expired). Run `BetterHRBUSTCLI tui` or Desktop to sign in and refresh.",
		))
	}
}

func renderStatusText(out *Printer, data query.StatusData, readiness store.Readiness) {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	renderHeader(out, clit("状态", "Status"))
	loginState := clit("未登录", "Not signed in")
	if data.LoggedIn {
		acct := data.Account
		if acct == "" {
			acct = clit("未知", "unknown")
		}
		loginState = clitf("已登录（账号 %s）", "Signed in (%s)", acct)
	} else if data.SessionExpired && data.HasData {
		loginState = clit("离线缓存（登录状态已失效，仍可查询）", "Offline cache (session expired, still queryable)")
	}

	storageState := clit("不存在", "missing")
	if data.StorageExists {
		storageState = clit("存在，", "present, ") + formatBytes(data.StorageSize)
	}
	loginAt := clit("未记录", "Not recorded")
	if data.LastLoginAt > 0 {
		loginAt = academic.FormatTimestamp(int64(data.LastLoginAt), time.Local)
	}

	KV(out, []Pair{
		{Label: clit("版本", "Version"), Value: data.Version},
		{Label: clit("数据目录", "Data dir"), Value: data.DataDir},
		{Label: clit("数据文件", "Storage"), Value: fmt.Sprintf("%s (%s)", data.StoragePath, storageState)},
		{Label: clit("登录状态", "Session"), Value: loginState},
		{Label: clit("上次登录", "Last login"), Value: loginAt},
		{Label: clit("本地数据", "Local data"), Value: clitf(
			"成绩 %d 条 · 考试 %d 条 · 课表 %d 格 · 课组 %d 个 · 公告 %d 条 · 课程 %d 门",
			"%d grades · %d exams · %d cells · %d groups · %d notices · %d courses",
			data.Counts.Scores, data.Counts.Exams, data.Counts.TimetableCells,
			data.Counts.PlanGroups, data.Counts.Notices, data.Counts.Courses,
		)},
		{Label: clit("上次同步", "Last sync"), Value: i18n.SyncTextLabel(loc, data.LastSyncText)},
	}, 10)

	out.Blank()
	if readiness.OK() {
		out.Line(clit("可以查询。执行 `BetterHRBUSTCLI summary` 查看概览。", "Ready. Run `BetterHRBUSTCLI summary` for an overview."))
	} else {
		out.Line(readiness.Message)
	}
}

func renderSummaryText(out *Printer, service *query.Service, data query.SummaryData) {
	renderHeader(out, clit("概览", "Summary"))
	who := strings.TrimSpace(data.Profile.RealName)
	if who == "" {
		who = data.Profile.StudentNumber
	}
	if who == "" {
		who = clit("未知用户", "Unknown user")
	}
	major := strings.TrimSpace(strings.Join(nonEmpty(data.Profile.College, data.Profile.Major), " · "))
	identity := who + gradeSuffix(data.Profile.Grade)
	if major != "" {
		identity += " · " + major
	}
	KV(out, []Pair{
		{Label: clit("学生", "Student"), Value: identity},
		{Label: clit("学期", "Term"), Value: formatSemesterLine(data.Date, data.Semester)},
	}, 7)

	out.Blank()
	dayTitle := clitf("指定日期（%s）课程", "Classes on %s", data.Date)
	if data.IsToday {
		dayTitle = clit("今日剩余课程", "Remaining classes today")
	}
	out.Line(dayTitle + clit("：", ":"))
	if len(data.TodayCourses) == 0 {
		if data.Semester.Holiday {
			out.Line(clit("  假期或未开学，无排课。", "  Holiday or between terms — no classes."))
		} else {
			out.Line(clit("  无课程安排。", "  No classes scheduled."))
		}
	} else {
		table := NewTable(clit("节次", "Slot"), clit("时间", "Time"), clit("课程", "Course"), clit("地点", "Location"), clit("教师", "Teacher")).
			Indent(2).MaxWidth(2, 26).MaxWidth(3, 18).MaxWidth(4, 12)
		for _, cell := range data.TodayCourses {
			slotText := slotLabel(cell, false)
			table.Push(slotText, cellClock(cell, false), fallback(cell.CourseName, clit("未命名", "Untitled")), fallback(cell.Location, "-"), fallback(cell.Teacher, "-"))
		}
		table.Render(out)
	}

	out.Blank()
	out.Line(clit("学业统计（必修课口径，已去重补考/重修）：", "Academic metrics (required courses, retakes merged):"))
	KV(out, []Pair{
		{Label: clit("GPA / 加权", "GPA / Avg"), Value: clitf("%s / %s 分（已出分 %d/%d 门必修）", "%s / %s (%d/%d required graded)", academic.FormatMeasured(data.Stats.GPA, data.Stats.GPAAvailable, 2), academic.FormatMeasured(data.Stats.WeightedAvg, data.Stats.GPAAvailable, 1), data.Stats.GradedCourseCount, data.Stats.CourseCount)},
		{Label: clit("学分情况", "Credits"), Value: clitf("已获 %s / 应修 %s 学分 · 挂科 %d 门（%s 学分）", "Earned %s / %s · Failed %d (%s cr)",
			academic.FormatCredits(data.Stats.EarnedCredits),
			academic.FormatCredits(data.Stats.TotalCredits),
			data.Stats.FailedCount,
			academic.FormatCredits(data.Stats.FailedCredits),
		)},
		{Label: clit("推免成绩条件", "Recommendation"), Value: recommendText(data.Stats.Recommend)},
		{Label: clit("学位自检", "Degree GPA"), Value: clitf("学位绩点 %s（>= %.1f %s）", "%s (>= %.1f %s)",
			academic.FormatMeasured(data.Stats.Degree.GPA, data.Stats.Degree.GPAAvailable, 2),
			data.Stats.Degree.Threshold,
			measuredPassWord(data.Stats.Degree.GPAAvailable, data.Stats.Degree.Qualified),
		)},
		{Label: clit("风险预警", "Risk"), Value: fallback(data.Stats.Risk.Label, clit("正常", "Normal"))},
	}, 14)

	out.Blank()
	out.Line(clit("近期考试：", "Upcoming exams:"))
	if len(data.UpcomingExams) == 0 {
		out.Line(clit("  近期无考试安排。", "  No upcoming exams."))
	} else {
		loc := cliLocale
		if loc == "" {
			loc = i18n.EffectiveLocale("")
		}
		table := NewTable(clit("状态", "Status"), clit("课程", "Course"), clit("时间", "Time"), clit("考场", "Room")).Indent(2).MaxWidth(1, 24).MaxWidth(3, 20)
		for _, item := range data.UpcomingExams {
			table.Push(i18n.ExamStatusLabel(loc, item.Status), item.Exam.CourseName, fallback(item.Exam.Time, clit("待定", "TBA")), fallback(item.Exam.Location, "-"))
		}
		table.Render(out)
	}

	renderFooter(out, service)
}

func renderTimetableText(out *Printer, service *query.Service, data query.TimetableData) {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	scope := clit("大节", "Block")
	if data.Base {
		scope = clit("小节", "Period")
	}
	title := clitf("课程表（第 %d/%d 周 · %s）", "Timetable (Week %d/%d · %s)", data.Week, data.TeachingWeeks, scope)
	if data.Holiday && data.CurrentWeek == 0 {
		title = clitf("课程表（第 %d 周 · %s · 当前不在教学周）", "Timetable (Week %d · %s · Outside teaching weeks)", data.Week, scope)
	}
	if data.CourseFilter != nil {
		title += clit(" · 筛选：", " · Filter: ") + *data.CourseFilter
	}
	renderHeader(out, title)

	hasAny := false
	for _, day := range data.Days {
		if data.SingleDay || len(day.Courses) > 0 {
			hasAny = true
			out.Blank()
			heading := i18n.WeekdayShortFromZh(loc, day.Weekday)
			if day.Date != "" {
				heading += " " + day.Date
			}
			out.Line(heading + clit("：", ":"))
			if len(day.Courses) == 0 {
				out.Line(clit("  无排课。", "  No classes."))
				continue
			}
			table := NewTable(clit("节次", "Slot"), clit("时间", "Time"), clit("课程", "Course"), clit("地点", "Location"), clit("教师", "Teacher"), clit("周次", "Weeks")).
				Indent(2).MaxWidth(2, 24).MaxWidth(3, 18).MaxWidth(4, 12).MaxWidth(5, 16)
			for _, cell := range day.Courses {
				note := fallback(cell.Location, "-")
				if cell.IsRescheduled {
					note += clit(" [调入]", " [moved]")
				} else if cell.IsCustom {
					note += clit(" [自定义]", " [custom]")
				}
				table.Push(slotLabel(cell, data.Base), cellClock(cell, data.Base), fallback(cell.CourseName, clit("未命名", "Untitled")), note, fallback(cell.Teacher, "-"), fallback(cell.Weeks, "-"))
			}
			table.Render(out)
		}
	}
	if !hasAny {
		out.Blank()
		out.Line(clit("本查询范围内无排课。", "No classes in this range."))
	}

	if len(data.Unarranged) > 0 {
		out.Blank()
		out.Line(clit("未安排时间的课程：", "Unscheduled courses:"))
		table := NewTable(clit("课程", "Course"), clit("教师", "Teacher"), clit("合班/备注", "Class/Note"), clit("周次", "Weeks")).Indent(2).MaxWidth(0, 26).MaxWidth(2, 24)
		for _, item := range data.Unarranged {
			table.Push(item.CourseName, fallback(item.Teacher, "-"), fallback(item.MergeClass, "-"), fallback(item.Weeks, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderScoresText(out *Printer, service *query.Service, data query.ScoresData) {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	renderHeader(out, clit("成绩与 GPA", "Grades & GPA"))
	KV(out, []Pair{
		{Label: clit("GPA / 加权", "GPA / Avg"), Value: clitf("%s / %s 分（已出分 %d/%d 门必修）", "%s / %s (%d/%d required graded)", academic.FormatMeasured(data.Stats.GPA, data.Stats.GPAAvailable, 2), academic.FormatMeasured(data.Stats.WeightedAvg, data.Stats.GPAAvailable, 1), data.Stats.GradedCourseCount, data.Stats.CourseCount)},
		{Label: clit("学分 / 挂科", "Credits / Failed"), Value: clitf("已获 %s / %s 学分（%.1f%%）· 挂科 %d 门（%s 学分）", "Earned %s / %s cr (%.1f%%) · Failed %d (%s cr)",
			academic.FormatCredits(data.Stats.EarnedCredits),
			academic.FormatCredits(data.Stats.TotalCredits),
			data.Stats.EarnedRatio*100,
			data.Stats.FailedCount,
			academic.FormatCredits(data.Stats.FailedCredits),
		)},
		{Label: clit("推免成绩条件", "Recommendation"), Value: recommendText(data.Stats.Recommend)},
		{Label: clit("学位自检", "Degree GPA"), Value: clitf("学位绩点 %s（>= %.1f %s）", "%s (>= %.1f %s)",
			academic.FormatMeasured(data.Stats.Degree.GPA, data.Stats.Degree.GPAAvailable, 2), data.Stats.Degree.Threshold,
			measuredPassWord(data.Stats.Degree.GPAAvailable, data.Stats.Degree.Qualified),
		)},
	}, 16)

	var activeFilters []string
	if data.Filters.Year != nil {
		activeFilters = append(activeFilters, clit("学年=", "year=")+*data.Filters.Year)
	}
	if data.Filters.Term != nil {
		activeFilters = append(activeFilters, clit("学期=", "term=")+*data.Filters.Term)
	}
	if data.Filters.Course != nil {
		activeFilters = append(activeFilters, clit("课程=", "course=")+*data.Filters.Course)
	}
	if data.Filters.Property != nil {
		activeFilters = append(activeFilters, clit("属性=", "attr=")+*data.Filters.Property)
	}
	if data.Filters.Failed {
		activeFilters = append(activeFilters, clit("仅挂科", "failed-only"))
	}
	if data.Filters.Merged {
		activeFilters = append(activeFilters, clit("去重合并", "merged"))
	}
	if len(activeFilters) > 0 {
		out.Line(clit("筛选条件：", "Filters: ") + strings.Join(activeFilters, " · "))
	}

	out.Blank()
	if data.Filters.Merged {
		if len(data.Courses) == 0 {
			out.Line(clit("没有符合条件的课程成绩。", "No matching course grades."))
		} else {
			table := NewTable(clit("学年", "Year"), clit("学期", "Term"), clit("课程", "Course"), clit("属性", "Attr"), clit("学分", "Credits"), clit("成绩", "Score"), clit("结果", "Result"), clit("修读次数", "Attempts")).
				RightAlign(4, 5, 7).MaxWidth(2, 28)
			for _, item := range data.Courses {
				r := item.Record
				table.Push(r.Year, r.Term, r.CourseName, i18n.CourseAttrLabel(loc, fallback(r.Property, "-")),
					academic.FormatCredits(r.Credit), i18n.GradeLabel(loc, academic.FormatScore(r.Score)),
					scoreOutcome(r), fmt.Sprintf("%d", item.RecordCount))
			}
			table.Render(out)
		}
	} else {
		if len(data.Scores) == 0 {
			out.Line(clit("没有符合条件的成绩记录。", "No matching grade records."))
		} else {
			table := NewTable(clit("学年", "Year"), clit("学期", "Term"), clit("课程", "Course"), clit("属性", "Attr"), clit("学分", "Credits"), clit("成绩", "Score"), clit("性质", "Type"), clit("结果", "Result")).
				RightAlign(4, 5).MaxWidth(2, 28)
			for _, r := range data.Scores {
				table.Push(r.Year, r.Term, r.CourseName, i18n.CourseAttrLabel(loc, fallback(r.Property, "-")),
					academic.FormatCredits(r.Credit), i18n.GradeLabel(loc, academic.FormatScore(r.Score)),
					fallback(r.ExamType, "-"), scoreOutcome(r))
			}
			table.Render(out)
		}
	}
	renderFooter(out, service)
}

func renderExamsText(out *Printer, service *query.Service, data query.ExamsData) {
	loc := cliLocale
	if loc == "" {
		loc = i18n.EffectiveLocale("")
	}
	title := clitf("考试日程（基准 %s · 近 %d 天）", "Exams (base %s · next %d days)", data.Date, data.Days)
	if data.All {
		title = clitf("全部考试日程（基准 %s · 共 %d 场）", "All Exams (base %s · %d total)", data.Date, data.Total)
	}
	if data.CourseFilter != nil {
		title += clit(" · 筛选：", " · Filter: ") + *data.CourseFilter
	}
	renderHeader(out, title)
	out.Blank()

	if len(data.Exams) == 0 {
		out.Line(clit("当前范围内没有考试安排。加 `--all` 可查看全部已缓存考试。", "No exams in this range. Pass `--all` to view all cached exams."))
	} else {
		table := NewTable(clit("状态", "Status"), clit("课程", "Course"), clit("时间", "Time"), clit("考场", "Room"), clit("性质", "Type")).MaxWidth(1, 26).MaxWidth(3, 22)
		for _, item := range data.Exams {
			table.Push(i18n.ExamStatusLabel(loc, item.Status), item.Exam.CourseName, fallback(item.Exam.Time, clit("待定", "TBA")),
				fallback(item.Exam.Location, "-"), fallback(item.Exam.Property, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderPlanText(out *Printer, service *query.Service, data query.PlanData) {
	renderHeader(out, clit("培养方案与学分进度", "Curriculum & Credit Progress"))
	KV(out, []Pair{
		{Label: clit("总学分进度", "Total credits"), Value: clitf("[%s] %d%%（%s / %s 学分）", "[%s] %d%% (%s / %s cr)",
			ProgressBar(data.Progress.EarnedTotal, data.Progress.RequiredTotal, 20),
			data.Progress.CompletionPercent,
			academic.FormatCredits(data.Progress.EarnedTotal),
			academic.FormatCredits(data.Progress.RequiredTotal),
		)},
	}, 13)

	if len(data.Progress.Categories) > 0 {
		out.Blank()
		out.Line(clit("分类汇总：", "Summary by category:"))
		table := NewTable(clit("分类", "Category"), clit("已修学分", "Earned"), clit("要求学分", "Required"), clit("进度", "Progress")).Indent(2).RightAlign(1, 2)
		for _, cat := range data.Progress.Categories {
			table.Push(cat.Name, academic.FormatCredits(cat.Earned), academic.FormatCredits(cat.Required),
				ProgressBar(cat.Earned, cat.Required, 12))
		}
		table.Render(out)
	}

	out.Blank()
	groups := data.CourseGroups()
	if len(groups) == 0 {
		out.Line(clit("未匹配到培养方案课组。", "No matching course groups."))
	} else {
		table := NewTable(clit("课组", "Course Group"), clit("方案要求", "Required"), clit("按已公布成绩核对", "Check vs Published Grades")).MaxWidth(0, 28)
		for _, g := range groups {
			note := clit("暂无已公布成绩可核对", "No published grades to check")
			if checked, ok := data.GroupGaps[academic.PlanGroupKey(g)]; ok {
				note = checked.Label()
			}
			table.Push(g.Name, academic.PlanGroupRequirementLabel(g), note)
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderNoticesText(out *Printer, service *query.Service, data query.NoticesData) {
	renderHeader(out, clit("教学公告", "Academic Notices"))
	var meta []string
	if data.Week != nil {
		loc := cliLocale
		if loc == "" {
			loc = i18n.EffectiveLocale("")
		}
		meta = append(meta, i18n.WeekLabel(loc, *data.Week))
	}
	if data.Query != nil {
		meta = append(meta, clit("关键字=", "query=")+*data.Query)
	}
	if len(meta) > 0 {
		out.Line(clit("筛选：", "Filter: ") + strings.Join(meta, " · "))
	}
	out.Blank()

	if len(data.Notices) == 0 {
		if data.Empty {
			out.Line(clit("该筛选范围内确认无公告。", "No notices in this range."))
		} else {
			out.Line(clit("暂无已缓存的教学公告。", "No cached notices."))
		}
	} else {
		for idx, item := range data.Notices {
			out.Line(fmt.Sprintf("%d. %s", idx+1, fallback(item.Title, clit("无标题", "Untitled"))))
			content := academic.CollapseWhitespace(item.Content)
			if content != "" {
				for _, line := range Wrap(content, 76) {
					out.Line("   " + line)
				}
			}
			if idx < len(data.Notices)-1 {
				out.Blank()
			}
		}
	}
	renderFooter(out, service)
}

func renderProfileText(out *Printer, service *query.Service, data query.ProfileData) {
	renderHeader(out, clit("学籍档案（敏感字段已打码）", "Enrollment Record (sensitive fields redacted)"))
	p := data.Profile
	na := clit("未记录", "Not recorded")
	KV(out, []Pair{
		{Label: clit("姓名", "Name"), Value: fallback(p.RealName, na)},
		{Label: clit("学号", "Student ID"), Value: fallback(p.StudentNumber, na)},
		{Label: clit("学院", "College"), Value: fallback(p.College, na)},
		{Label: clit("专业", "Major"), Value: fallback(strings.Join(nonEmpty(p.Major, p.Direction), " / "), na)},
		{Label: clit("年级/班级", "Grade/Class"), Value: fallback(strings.Join(nonEmpty(p.Grade, p.ClassName), " · "), na)},
		{Label: clit("培养层次", "Level"), Value: fallback(p.StudentType, na)},
		{Label: clit("学籍状态", "Status"), Value: fallback(p.Status, na)},
		{Label: clit("身份证号", "ID Card"), Value: fallback(p.IDCard, na)},
		{Label: clit("手机号", "Phone"), Value: fallback(p.Phone, na)},
		{Label: clit("邮箱", "Email"), Value: fallback(p.Email, na)},
		{Label: clit("地址", "Address"), Value: fallback(p.Address, na)},
		{Label: clit("邮编", "Postal"), Value: fallback(p.PostalCode, na)},
	}, 12)

	if len(p.Changes) > 0 {
		out.Blank()
		out.Line(clit("学籍异动记录：", "Status changes:"))
		table := NewTable(clit("日期", "Date"), clit("类型", "Type"), clit("原因", "Reason"), clit("备注", "Remark")).Indent(2).MaxWidth(2, 24).MaxWidth(3, 24)
		for _, ch := range p.Changes {
			table.Push(fallback(ch.Date, "-"), fallback(ch.Kind, "-"), fallback(ch.Reason, "-"), fallback(ch.Remark, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderCoursesText(out *Printer, service *query.Service, data query.CoursesData) {
	title := clitf("本学期课程名录（共 %d 门）", "Courses (%d total)", data.Total)
	if data.Query != nil {
		title += clit(" · 筛选：", " · Filter: ") + *data.Query
	}
	renderHeader(out, title)
	out.Blank()

	if len(data.Courses) == 0 {
		out.Line(clit("未匹配到课程。", "No matching courses."))
	} else {
		table := NewTable(clit("课程号", "Code"), clit("课序号", "Seq"), clit("课程名称", "Course"), clit("教师", "Teacher"), clit("学分", "Credits"), clit("学时", "Hours")).
			RightAlign(4, 5).MaxWidth(2, 28).MaxWidth(3, 14)
		for _, c := range data.Courses {
			table.Push(fallback(c.CourseID, "-"), fallback(c.CourseSeq, "-"),
				c.CourseName, fallback(c.Teacher, "-"),
				academic.FormatCredits(c.Credit), academic.FormatCredits(c.Hours))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderDoctorText(out *Printer, data query.DoctorData) {
	renderHeader(out, clit("数据与环境诊断", "Diagnostics"))
	KV(out, []Pair{
		{Label: clit("版本", "Version"), Value: data.Version},
		{Label: clit("数据目录", "Data dir"), Value: data.DataDir},
		{Label: clit("存储文件", "Storage"), Value: fmt.Sprintf("%s (exists=%v, size=%s)", data.StoragePath, data.StorageExists, formatBytes(data.StorageSize))},
		{Label: clit("读盘状态", "Load"), Value: fallback(data.LoadError, clit("正常", "OK"))},
		{Label: clit("就绪判定", "Readiness"), Value: fmt.Sprintf("%s (%s)", data.Readiness, fallback(data.ReadinessNote, clit("可查询", "ready")))},
		{Label: clit("校历状态", "Calendar"), Value: formatCalendarDoctor(data)},
	}, 10)

	if len(data.Keys) > 0 {
		out.Blank()
		out.Line(clit("缓存键检查（敏感键值永不展示）：", "Cache keys (sensitive values hidden):"))
		table := NewTable(clit("键名", "Key"), clit("状态", "State"), clit("大小", "Size"), clit("敏感", "Sensitive")).Indent(2).RightAlign(2)
		for _, k := range data.Keys {
			state := clit("缺失", "missing")
			sizeText := "-"
			if k.Present {
				state = clit("存在", "present")
				if k.Sensitive {
					sizeText = clit("已隐藏", "hidden")
				} else {
					sizeText = formatBytes(int64(k.Bytes))
				}
			}
			sens := clit("否", "no")
			if k.Sensitive {
				sens = clit("是", "yes")
			}
			table.Push(k.Key, state, sizeText, sens)
		}
		table.Render(out)
	}
}

func renderCheckText(out *Printer, data query.CheckData) {
	renderHeader(out, clitf("完整性自检（通过 %d · 注意 %d · 失败 %d）", "Integrity check (ok %d · warn %d · fail %d)", data.Summary.OK, data.Summary.Warn, data.Summary.Fail))
	out.Blank()
	table := NewTable(clit("级别", "Level"), clit("项目", "Item"), clit("说明", "Detail"), clit("建议", "Hint")).MaxWidth(2, 36).MaxWidth(3, 36)
	for _, item := range data.Checks {
		table.Push(strings.ToUpper(item.Level), item.Title, fallback(item.Detail, "-"), fallback(item.Hint, "-"))
	}
	table.Render(out)
}

func formatCalendarDoctor(data query.DoctorData) string {
	if !data.CalendarOK {
		return clit("失败：", "failed: ") + data.CalendarError
	}
	if data.Calendar.Label != nil && data.Calendar.TeachingWeek != nil {
		return clitf("正常 · %s 第 %d/%d 周", "OK · %s Week %d/%d", *data.Calendar.Label, *data.Calendar.TeachingWeek, derefInt(data.Calendar.TeachingWeeks))
	}
	if data.Calendar.Label != nil {
		return clitf("正常 · %s（假期）", "OK · %s (holiday)", *data.Calendar.Label)
	}
	return clit("正常 · 当前不在已知校历范围内", "OK · outside known calendar range")
}

func formatSemesterLine(date string, sem query.SemesterBlock) string {
	if sem.Label != nil && sem.TeachingWeek != nil {
		return clitf("%s · %s 第 %d/%d 周", "%s · %s Week %d/%d", date, *sem.Label, *sem.TeachingWeek, derefInt(sem.TeachingWeeks))
	}
	if sem.Label != nil {
		return clitf("%s · %s（假期）", "%s · %s (holiday)", date, *sem.Label)
	}
	return date + clit(" · 非教学周", " · Non-teaching week")
}

func slotLabel(cell model.TimetableCell, base bool) string {
	if cell.SectionLabel != "" {
		return cell.SectionLabel
	}
	if base {
		return clitf("第%d小节", "P%d", cell.SectionIndex)
	}
	return clitf("第%d大节", "B%d", cell.SectionIndex)
}

func cellClock(cell model.TimetableCell, base bool) string {
	if cell.CustomTime != "" {
		return cell.CustomTime
	}
	if base {
		if cell.SectionIndex >= 1 && cell.SectionIndex <= len(academic.BaseSlots) {
			return academic.BaseSlots[cell.SectionIndex-1]
		}
		return "-"
	}
	if t := academic.CombineSlotTime(cell.SectionIndex); t != "" {
		return t
	}
	return "-"
}

func scoreOutcome(r model.ScoreRecord) string {
	if r.Pending {
		return clit("待认定", "Pending")
	}
	if r.Passed {
		return clit("通过", "Pass")
	}
	return clit("未通过", "Fail")
}

func passWord(ok bool) string {
	if ok {
		return clit("达标", "Met")
	}
	return clit("未达标", "Not Met")
}

func gradeSuffix(grade string) string {
	text := academic.CollapseWhitespace(grade)
	if text == "" {
		return ""
	}
	if strings.HasSuffix(text, "级") {
		return "（" + text + "）"
	}
	return "（" + text + "级）"
}

func formatBytes(size int64) string {
	if size < 1024 {
		return fmt.Sprintf("%d B", size)
	}
	if size < 1024*1024 {
		return fmt.Sprintf("%.1f KB", float64(size)/1024.0)
	}
	return fmt.Sprintf("%.2f MB", float64(size)/(1024.0*1024.0))
}

func fallback(text, alt string) string {
	if strings.TrimSpace(text) == "" {
		return alt
	}
	return text
}

func nonEmpty(items ...string) []string {
	var out []string
	for _, s := range items {
		if trimmed := strings.TrimSpace(s); trimmed != "" {
			out = append(out, trimmed)
		}
	}
	return out
}

func derefInt(p *int) int {
	if p == nil {
		return 0
	}
	return *p
}

func measuredPassWord(available, qualified bool) string {
	if !available {
		return clit("待出分", "Pending")
	}
	return passWord(qualified)
}

func recommendText(r academic.RecommendStats) string {
	parts := []string{r.StatusLabel(), r.ScopeLabel(), r.RetakeLabel() + " " + r.RetakeText(), r.PassText()}
	if pending := r.PendingText(); pending != "" {
		parts = append(parts, pending)
	}
	if r.Policy != nil {
		parts = append(parts, "第4条两项成绩条件 · "+r.Policy.Reference)
	}
	return strings.Join(parts, " · ")
}
