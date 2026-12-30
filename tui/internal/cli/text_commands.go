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
)

func runTextCommand(out, errOut *Printer, opts Options, service *query.Service, dataDir string, settings config.Config) int {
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
		errOut.Line("未知命令：" + command)
		return store.ExitError
	}
}

func reportTextBlocked(errOut *Printer, readiness store.Readiness) int {
	errOut.Line("无法查询：")
	errOut.Line("  " + readiness.Message)
	errOut.Line("提示：执行 `BetterHRBUSTCLI doctor` 可查看数据文件与路径诊断。")
	return readiness.ExitCode()
}

func renderHeader(out *Printer, title string) {
	out.Line("BetterHRBUST · " + title)
}

func renderFooter(out *Printer, service *query.Service) {
	out.Blank()
	out.Line("数据同步时间：" + service.LastSyncText())
	if service.Offline() {
		out.Line("提示：当前为离线缓存（登录状态已失效），可运行 `BetterHRBUSTCLI tui` 或在图形界面重新登录刷新。")
	}
}

func renderStatusText(out *Printer, data query.StatusData, readiness store.Readiness) {
	renderHeader(out, "状态")
	loginState := "未登录"
	if data.LoggedIn {
		acct := data.Account
		if acct == "" {
			acct = "未知"
		}
		loginState = fmt.Sprintf("已登录（账号 %s）", acct)
	} else if data.SessionExpired && data.HasData {
		loginState = "离线缓存（登录状态已失效，仍可查询）"
	}

	storageState := "不存在"
	if data.StorageExists {
		storageState = "存在，" + formatBytes(data.StorageSize)
	}
	loginAt := "未记录"
	if data.LastLoginAt > 0 {
		loginAt = academic.FormatTimestamp(int64(data.LastLoginAt), time.Local)
	}

	KV(out, []Pair{
		{Label: "版本", Value: data.Version},
		{Label: "数据目录", Value: data.DataDir},
		{Label: "数据文件", Value: fmt.Sprintf("%s（%s）", data.StoragePath, storageState)},
		{Label: "登录状态", Value: loginState},
		{Label: "上次登录", Value: loginAt},
		{Label: "本地数据", Value: fmt.Sprintf(
			"成绩 %d 条 · 考试 %d 条 · 课表 %d 格 · 课组 %d 个 · 公告 %d 条 · 课程 %d 门",
			data.Counts.Scores, data.Counts.Exams, data.Counts.TimetableCells,
			data.Counts.PlanGroups, data.Counts.Notices, data.Counts.Courses,
		)},
		{Label: "上次同步", Value: data.LastSyncText},
	}, 10)

	out.Blank()
	if readiness.OK() {
		out.Line("可以查询。执行 `BetterHRBUSTCLI summary` 查看概览。")
	} else {
		out.Line(readiness.Message)
	}
}

func renderSummaryText(out *Printer, service *query.Service, data query.SummaryData) {
	renderHeader(out, "概览")
	who := strings.TrimSpace(data.Profile.RealName)
	if who == "" {
		who = data.Profile.StudentNumber
	}
	if who == "" {
		who = "未知用户"
	}
	major := strings.TrimSpace(strings.Join(nonEmpty(data.Profile.College, data.Profile.Major), " · "))
	identity := who + gradeSuffix(data.Profile.Grade)
	if major != "" {
		identity += " · " + major
	}
	KV(out, []Pair{
		{Label: "学生", Value: identity},
		{Label: "学期", Value: formatSemesterLine(data.Date, data.Semester)},
	}, 6)

	out.Blank()
	dayTitle := fmt.Sprintf("指定日期（%s）课程", data.Date)
	if data.IsToday {
		dayTitle = "今日剩余课程"
	}
	out.Line(dayTitle + "：")
	if len(data.TodayCourses) == 0 {
		if data.Semester.Holiday {
			out.Line("  假期或未开学，无排课。")
		} else {
			out.Line("  无课程安排。")
		}
	} else {
		table := NewTable("节次", "时间", "课程", "地点", "教师").
			Indent(2).MaxWidth(2, 26).MaxWidth(3, 18).MaxWidth(4, 12)
		for _, cell := range data.TodayCourses {
			slotText := slotLabel(cell, false)
			table.Push(slotText, cellClock(cell, false), fallback(cell.CourseName, "未命名"), fallback(cell.Location, "-"), fallback(cell.Teacher, "-"))
		}
		table.Render(out)
	}

	out.Blank()
	out.Line("学业统计（必修课口径，已去重补考/重修）：")
	KV(out, []Pair{
		{Label: "GPA / 加权", Value: fmt.Sprintf("%s / %s 分（已出分 %d/%d 门必修）", academic.FormatMeasured(data.Stats.GPA, data.Stats.GPAAvailable, 2), academic.FormatMeasured(data.Stats.WeightedAvg, data.Stats.GPAAvailable, 1), data.Stats.GradedCourseCount, data.Stats.CourseCount)},
		{Label: "学分情况", Value: fmt.Sprintf("已获 %s / 应修 %s 学分 · 挂科 %d 门（%s 学分）",
			academic.FormatCredits(data.Stats.EarnedCredits),
			academic.FormatCredits(data.Stats.TotalCredits),
			data.Stats.FailedCount,
			academic.FormatCredits(data.Stats.FailedCredits),
		)},
		{Label: "推免成绩条件", Value: recommendText(data.Stats.Recommend)},
		{Label: "学位自检", Value: fmt.Sprintf("学位绩点 %s（>= %.1f %s）",
			academic.FormatMeasured(data.Stats.Degree.GPA, data.Stats.Degree.GPAAvailable, 2),
			data.Stats.Degree.Threshold,
			measuredPassWord(data.Stats.Degree.GPAAvailable, data.Stats.Degree.Qualified),
		)},
		{Label: "推免成绩条件", Value: recommendText(data.Stats.Recommend)},
		{Label: "风险预警", Value: fallback(data.Stats.Risk.Label, "正常")},
	}, 12)

	out.Blank()
	out.Line("近期考试：")
	if len(data.UpcomingExams) == 0 {
		out.Line("  近期无考试安排。")
	} else {
		table := NewTable("状态", "课程", "时间", "考场").Indent(2).MaxWidth(1, 24).MaxWidth(3, 20)
		for _, item := range data.UpcomingExams {
			table.Push(item.Status, item.Exam.CourseName, fallback(item.Exam.Time, "待定"), fallback(item.Exam.Location, "-"))
		}
		table.Render(out)
	}

	renderFooter(out, service)
}

func renderTimetableText(out *Printer, service *query.Service, data query.TimetableData) {
	scope := "大节"
	if data.Base {
		scope = "小节"
	}
	title := fmt.Sprintf("课程表（第 %d/%d 周 · %s）", data.Week, data.TeachingWeeks, scope)
	if data.Holiday && data.CurrentWeek == 0 {
		title = fmt.Sprintf("课程表（第 %d 周 · %s · 当前不在教学周）", data.Week, scope)
	}
	if data.CourseFilter != nil {
		title += " · 筛选：" + *data.CourseFilter
	}
	renderHeader(out, title)

	hasAny := false
	for _, day := range data.Days {
		if data.SingleDay || len(day.Courses) > 0 {
			hasAny = true
			out.Blank()
			heading := day.Weekday
			if day.Date != "" {
				heading += " " + day.Date
			}
			out.Line(heading + "：")
			if len(day.Courses) == 0 {
				out.Line("  无排课。")
				continue
			}
			table := NewTable("节次", "时间", "课程", "地点", "教师", "周次").
				Indent(2).MaxWidth(2, 24).MaxWidth(3, 18).MaxWidth(4, 12).MaxWidth(5, 16)
			for _, cell := range day.Courses {
				note := fallback(cell.Location, "-")
				if cell.IsRescheduled {
					note += " [调入]"
				} else if cell.IsCustom {
					note += " [自定义]"
				}
				table.Push(slotLabel(cell, data.Base), cellClock(cell, data.Base), fallback(cell.CourseName, "未命名"), note, fallback(cell.Teacher, "-"), fallback(cell.Weeks, "-"))
			}
			table.Render(out)
		}
	}
	if !hasAny {
		out.Blank()
		out.Line("本查询范围内无排课。")
	}

	if len(data.Unarranged) > 0 {
		out.Blank()
		out.Line("未安排时间的课程：")
		table := NewTable("课程", "教师", "合班/备注", "周次").Indent(2).MaxWidth(0, 26).MaxWidth(2, 24)
		for _, item := range data.Unarranged {
			table.Push(item.CourseName, fallback(item.Teacher, "-"), fallback(item.MergeClass, "-"), fallback(item.Weeks, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderScoresText(out *Printer, service *query.Service, data query.ScoresData) {
	renderHeader(out, "成绩与 GPA")
	KV(out, []Pair{
		{Label: "GPA / 加权", Value: fmt.Sprintf("%s / %s 分（已出分 %d/%d 门必修）", academic.FormatMeasured(data.Stats.GPA, data.Stats.GPAAvailable, 2), academic.FormatMeasured(data.Stats.WeightedAvg, data.Stats.GPAAvailable, 1), data.Stats.GradedCourseCount, data.Stats.CourseCount)},
		{Label: "学分 / 挂科", Value: fmt.Sprintf("已获 %s / %s 学分（%.1f%%）· 挂科 %d 门（%s 学分）",
			academic.FormatCredits(data.Stats.EarnedCredits),
			academic.FormatCredits(data.Stats.TotalCredits),
			data.Stats.EarnedRatio*100,
			data.Stats.FailedCount,
			academic.FormatCredits(data.Stats.FailedCredits),
		)},
		{Label: "推免成绩条件", Value: recommendText(data.Stats.Recommend)},
		{Label: "学位自检", Value: fmt.Sprintf("学位绩点 %s（>= %.1f %s）",
			academic.FormatMeasured(data.Stats.Degree.GPA, data.Stats.Degree.GPAAvailable, 2), data.Stats.Degree.Threshold,
			measuredPassWord(data.Stats.Degree.GPAAvailable, data.Stats.Degree.Qualified),
		)},
	}, 12)

	var activeFilters []string
	if data.Filters.Year != nil {
		activeFilters = append(activeFilters, "学年="+*data.Filters.Year)
	}
	if data.Filters.Term != nil {
		activeFilters = append(activeFilters, "学期="+*data.Filters.Term)
	}
	if data.Filters.Course != nil {
		activeFilters = append(activeFilters, "课程="+*data.Filters.Course)
	}
	if data.Filters.Property != nil {
		activeFilters = append(activeFilters, "属性="+*data.Filters.Property)
	}
	if data.Filters.Failed {
		activeFilters = append(activeFilters, "仅挂科")
	}
	if data.Filters.Merged {
		activeFilters = append(activeFilters, "去重合并")
	}
	if len(activeFilters) > 0 {
		out.Line("筛选条件：" + strings.Join(activeFilters, " · "))
	}

	out.Blank()
	if data.Filters.Merged {
		if len(data.Courses) == 0 {
			out.Line("没有符合条件的课程成绩。")
		} else {
			table := NewTable("学年", "学期", "课程", "属性", "学分", "成绩", "结果", "修读次数").
				RightAlign(4, 5, 7).MaxWidth(2, 28)
			for _, item := range data.Courses {
				r := item.Record
				table.Push(r.Year, r.Term, r.CourseName, fallback(r.Property, "-"),
					academic.FormatCredits(r.Credit), academic.FormatScore(r.Score),
					scoreOutcome(r), fmt.Sprintf("%d", item.RecordCount))
			}
			table.Render(out)
		}
	} else {
		if len(data.Scores) == 0 {
			out.Line("没有符合条件的成绩记录。")
		} else {
			table := NewTable("学年", "学期", "课程", "属性", "学分", "成绩", "性质", "结果").
				RightAlign(4, 5).MaxWidth(2, 28)
			for _, r := range data.Scores {
				table.Push(r.Year, r.Term, r.CourseName, fallback(r.Property, "-"),
					academic.FormatCredits(r.Credit), academic.FormatScore(r.Score),
					fallback(r.ExamType, "-"), scoreOutcome(r))
			}
			table.Render(out)
		}
	}
	renderFooter(out, service)
}

func renderExamsText(out *Printer, service *query.Service, data query.ExamsData) {
	title := fmt.Sprintf("考试日程（基准 %s · 近 %d 天）", data.Date, data.Days)
	if data.All {
		title = fmt.Sprintf("全部考试日程（基准 %s · 共 %d 场）", data.Date, data.Total)
	}
	if data.CourseFilter != nil {
		title += " · 筛选：" + *data.CourseFilter
	}
	renderHeader(out, title)
	out.Blank()

	if len(data.Exams) == 0 {
		out.Line("当前范围内没有考试安排。加 `--all` 可查看全部已缓存考试。")
	} else {
		table := NewTable("状态", "课程", "时间", "考场", "性质").MaxWidth(1, 26).MaxWidth(3, 22)
		for _, item := range data.Exams {
			table.Push(item.Status, item.Exam.CourseName, fallback(item.Exam.Time, "待定"),
				fallback(item.Exam.Location, "-"), fallback(item.Exam.Property, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderPlanText(out *Printer, service *query.Service, data query.PlanData) {
	renderHeader(out, "培养方案与学分进度")
	KV(out, []Pair{
		{Label: "总学分进度", Value: fmt.Sprintf("[%s] %d%%（%s / %s 学分）",
			ProgressBar(data.Progress.EarnedTotal, data.Progress.RequiredTotal, 20),
			data.Progress.CompletionPercent,
			academic.FormatCredits(data.Progress.EarnedTotal),
			academic.FormatCredits(data.Progress.RequiredTotal),
		)},
	}, 12)

	if len(data.Progress.Categories) > 0 {
		out.Blank()
		out.Line("分类汇总：")
		table := NewTable("分类", "已修学分", "要求学分", "进度").Indent(2).RightAlign(1, 2)
		for _, cat := range data.Progress.Categories {
			table.Push(cat.Name, academic.FormatCredits(cat.Earned), academic.FormatCredits(cat.Required),
				ProgressBar(cat.Earned, cat.Required, 12))
		}
		table.Render(out)
	}

	out.Blank()
	if len(data.Groups) == 0 {
		out.Line("未匹配到培养方案课组。")
	} else {
		table := NewTable("课组", "属性", "已修/要求学分", "通过/要求门数", "候选课程").
			RightAlign(2, 3, 4).MaxWidth(0, 28)
		for _, g := range data.Groups {
			creditsText := fmt.Sprintf("%s / %s", academic.FormatCredits(g.EarnedCredits), academic.FormatCredits(g.RequiredCredits))
			coursesText := fmt.Sprintf("%d / %d", g.PassedCourses, g.RequiredCourses)
			table.Push(g.Name, fallback(g.Property, "-"), creditsText, coursesText, fmt.Sprintf("%d", len(g.Courses)))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderNoticesText(out *Printer, service *query.Service, data query.NoticesData) {
	renderHeader(out, "教学公告")
	var meta []string
	if data.Week != nil {
		meta = append(meta, academic.WeekLabel(*data.Week))
	}
	if data.Query != nil {
		meta = append(meta, "关键字="+*data.Query)
	}
	if len(meta) > 0 {
		out.Line("筛选：" + strings.Join(meta, " · "))
	}
	out.Blank()

	if len(data.Notices) == 0 {
		if data.Empty {
			out.Line("该筛选范围内确认无公告。")
		} else {
			out.Line("暂无已缓存的教学公告。")
		}
	} else {
		for idx, item := range data.Notices {
			out.Line(fmt.Sprintf("%d. %s", idx+1, fallback(item.Title, "无标题")))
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
	renderHeader(out, "学籍档案（敏感字段已打码）")
	p := data.Profile
	KV(out, []Pair{
		{Label: "姓名", Value: fallback(p.RealName, "未记录")},
		{Label: "学号", Value: fallback(p.StudentNumber, "未记录")},
		{Label: "学院", Value: fallback(p.College, "未记录")},
		{Label: "专业", Value: fallback(strings.Join(nonEmpty(p.Major, p.Direction), " / "), "未记录")},
		{Label: "年级/班级", Value: fallback(strings.Join(nonEmpty(p.Grade, p.ClassName), " · "), "未记录")},
		{Label: "培养层次", Value: fallback(p.StudentType, "未记录")},
		{Label: "学籍状态", Value: fallback(p.Status, "未记录")},
		{Label: "身份证号", Value: fallback(p.IDCard, "未记录")},
		{Label: "手机号", Value: fallback(p.Phone, "未记录")},
		{Label: "邮箱", Value: fallback(p.Email, "未记录")},
		{Label: "地址", Value: fallback(p.Address, "未记录")},
		{Label: "邮编", Value: fallback(p.PostalCode, "未记录")},
	}, 12)

	if len(p.Changes) > 0 {
		out.Blank()
		out.Line("学籍异动记录：")
		table := NewTable("日期", "类型", "原因", "备注").Indent(2).MaxWidth(2, 24).MaxWidth(3, 24)
		for _, ch := range p.Changes {
			table.Push(fallback(ch.Date, "-"), fallback(ch.Kind, "-"), fallback(ch.Reason, "-"), fallback(ch.Remark, "-"))
		}
		table.Render(out)
	}
	renderFooter(out, service)
}

func renderCoursesText(out *Printer, service *query.Service, data query.CoursesData) {
	title := fmt.Sprintf("本学期课程名录（共 %d 门）", data.Total)
	if data.Query != nil {
		title += " · 筛选：" + *data.Query
	}
	renderHeader(out, title)
	out.Blank()

	if len(data.Courses) == 0 {
		out.Line("未匹配到课程。")
	} else {
		table := NewTable("课程号", "课序号", "课程名称", "教师", "学分", "学时").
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
	renderHeader(out, "数据与环境诊断")
	KV(out, []Pair{
		{Label: "版本", Value: data.Version},
		{Label: "数据目录", Value: data.DataDir},
		{Label: "存储文件", Value: fmt.Sprintf("%s（存在=%v，大小=%s）", data.StoragePath, data.StorageExists, formatBytes(data.StorageSize))},
		{Label: "读盘状态", Value: fallback(data.LoadError, "正常")},
		{Label: "就绪判定", Value: fmt.Sprintf("%s（%s）", data.Readiness, fallback(data.ReadinessNote, "可查询"))},
		{Label: "校历状态", Value: formatCalendarDoctor(data)},
	}, 10)

	if len(data.Keys) > 0 {
		out.Blank()
		out.Line("缓存键检查（敏感键值永不展示）：")
		table := NewTable("键名", "状态", "大小", "敏感").Indent(2).RightAlign(2)
		for _, k := range data.Keys {
			state := "缺失"
			sizeText := "-"
			if k.Present {
				state = "存在"
				if k.Sensitive {
					sizeText = "已隐藏"
				} else {
					sizeText = formatBytes(int64(k.Bytes))
				}
			}
			sens := "否"
			if k.Sensitive {
				sens = "是"
			}
			table.Push(k.Key, state, sizeText, sens)
		}
		table.Render(out)
	}
}

func renderCheckText(out *Printer, data query.CheckData) {
	renderHeader(out, fmt.Sprintf("完整性自检（通过 %d · 注意 %d · 失败 %d）", data.Summary.OK, data.Summary.Warn, data.Summary.Fail))
	out.Blank()
	table := NewTable("级别", "项目", "说明", "建议").MaxWidth(2, 36).MaxWidth(3, 36)
	for _, item := range data.Checks {
		table.Push(strings.ToUpper(item.Level), item.Title, fallback(item.Detail, "-"), fallback(item.Hint, "-"))
	}
	table.Render(out)
}

func formatCalendarDoctor(data query.DoctorData) string {
	if !data.CalendarOK {
		return "失败：" + data.CalendarError
	}
	if data.Calendar.Label != nil && data.Calendar.TeachingWeek != nil {
		return fmt.Sprintf("正常 · %s 第 %d/%d 周", *data.Calendar.Label, *data.Calendar.TeachingWeek, derefInt(data.Calendar.TeachingWeeks))
	}
	if data.Calendar.Label != nil {
		return fmt.Sprintf("正常 · %s（假期）", *data.Calendar.Label)
	}
	return "正常 · 当前不在已知校历范围内"
}

func formatSemesterLine(date string, sem query.SemesterBlock) string {
	if sem.Label != nil && sem.TeachingWeek != nil {
		return fmt.Sprintf("%s · %s 第 %d/%d 周", date, *sem.Label, *sem.TeachingWeek, derefInt(sem.TeachingWeeks))
	}
	if sem.Label != nil {
		return fmt.Sprintf("%s · %s（假期）", date, *sem.Label)
	}
	return date + " · 非教学周"
}

func slotLabel(cell model.TimetableCell, base bool) string {
	if cell.SectionLabel != "" {
		return cell.SectionLabel
	}
	if base {
		return fmt.Sprintf("第%d小节", cell.SectionIndex)
	}
	return fmt.Sprintf("第%d大节", cell.SectionIndex)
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
		return "待认定"
	}
	if r.Passed {
		return "通过"
	}
	return "未通过"
}

func passWord(ok bool) string {
	if ok {
		return "达标"
	}
	return "未达标"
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
		return "待出分"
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
