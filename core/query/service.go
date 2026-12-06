// Package query 把缓存快照转成各命令的输出载荷。
//
// 这是终端界面**唯一**的数据出口：页面渲染、`--json` 输出、LLM 工具调用
// 三处都调用同一批方法，因此三者永远不会给出不一致的数字。
//
// 口径与 `BetterHRBUSTCLI` 对齐：字段名 camelCase、成功 / 失败结构一致、
// 退出码一致。唯一有意的差异是学籍一律打码（CLI 的 summary 会带出原始证件号，
// 那是需要修正的泄露面，不应该被复制）。
package query

import (
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
)

// Clock 是查询用的时间基准。所有涉及"今天""当前周"的判断都走它，
// 便于测试与 `--date` 复现。
type Clock struct {
	Today       academic.Date
	MinuteOfDay int
	Location    *time.Location
}

// SystemClock 返回本机当前时间。
//
// 这是整个程序里唯一读系统时钟的地方（除 doctor 的文件时间外）。
func SystemClock() Clock {
	today, minutes := academic.Now()
	return Clock{Today: today, MinuteOfDay: minutes, Location: time.Local}
}

// At 返回指定日期 00:00 的时钟，用于 `--date`。
func (c Clock) At(date academic.Date) Clock {
	return Clock{Today: date, MinuteOfDay: 0, Location: c.Location}
}

// Service 是查询入口。
type Service struct {
	// Snapshot 是只读缓存快照。
	Snapshot *model.Snapshot
	// Clock 是可注入的时间基准。
	Clock Clock
	// GeneratedAt 是本次输出的生成时刻，写进 envelope。
	GeneratedAt time.Time
	// Version 是本程序版本，写进 status / doctor。
	Version string
}

// New 构造查询服务。
func New(snapshot *model.Snapshot, clock Clock, version string) *Service {
	return &Service{
		Snapshot:    snapshot,
		Clock:       clock,
		GeneratedAt: time.Now(),
		Version:     version,
	}
}

// Readiness 返回当前就绪状态。
func (s *Service) Readiness() store.Readiness { return store.Evaluate(s.Snapshot) }

// Offline 返回是否处于「无登录态、只有本地缓存」的状态。
func (s *Service) Offline() bool { return s.Readiness().Offline }

// LoggedIn 返回是否记录了登录态。
func (s *Service) LoggedIn() bool { return s.Snapshot.LoggedIn() }

// Account 返回账号。
func (s *Service) Account() string { return s.Snapshot.Account() }

// LastSyncText 返回上次同步时间文本。
func (s *Service) LastSyncText() string {
	meta := s.Snapshot.SyncMeta()
	if meta.LastSyncAt > 0 {
		return academic.FormatTimestamp(int64(meta.LastSyncAt), s.location())
	}
	if meta.LastSyncDate != "" {
		return meta.LastSyncDate + "（仅日期）"
	}
	return "未记录"
}

// location 返回时区，缺省用本机时区。
func (s *Service) location() *time.Location {
	if s.Clock.Location != nil {
		return s.Clock.Location
	}
	return time.Local
}

// GeneratedAtText 返回 `2006-01-02 15:04` 形式的生成时刻。
func (s *Service) GeneratedAtText() string {
	return s.GeneratedAt.In(s.location()).Format("2006-01-02 15:04")
}

// Options 是命令参数，与 `BetterHRBUSTCLI` 的选项一一对应。
type Options struct {
	// Week 指定教学周（1..26）。
	Week *int
	// Day 指定星期（1..7）。
	Day *int
	// Today 只看今天剩余的课。
	Today bool
	// SingleDay 只看基准日期当天的课程（CLI `--date` / `--today` 使用）。
	SingleDay bool
	// Base 使用小节课表。
	Base bool
	// IncludeInactive 保留非本周课程。
	IncludeInactive bool
	// IncludeOverrides 保留调出与停课标注，以及本周新建和调入课程。
	IncludeOverrides bool
	// Date 指定基准日期。
	Date *academic.Date
	// Course 课程关键字。
	Course string
	// Year 成绩学年筛选。
	Year string
	// Term 成绩学期筛选。
	Term string
	// Property 选课属性筛选。
	Property *academic.Property
	// Failed 只看挂科。
	Failed bool
	// Merged 输出去重合并后的课程清单。
	Merged bool
	// Days 考试窗口天数。
	Days *int
	// All 考试返回全部。
	All bool
	// Limit 限制条数。
	Limit *int
	// Query 公告 / 课程名录关键字。
	Query string
	// Group 培养方案课组关键字。
	Group string
	// Strict 检查严格模式。
	Strict bool
}

// Validate 校验参数范围，返回可直接展示的中文错误。
func (o Options) Validate() error {
	if o.Week != nil && (*o.Week < 1 || *o.Week > 26) {
		return fmt.Errorf("--week 取值范围为 1..26")
	}
	if o.Day != nil && (*o.Day < 1 || *o.Day > 7) {
		return fmt.Errorf("--day 取值范围为 1..7")
	}
	if o.Days != nil && (*o.Days < 1 || *o.Days > 3650) {
		return fmt.Errorf("--days 取值范围为 1..3650")
	}
	if o.Limit != nil && *o.Limit < 1 {
		return fmt.Errorf("--limit 必须大于 0")
	}
	return nil
}

// anchor 返回本次查询的基准日期，以及它是否就是「今天」。
//
// `--date` 把基准日挪到指定日期；此时不再裁剪已下课的课程
// （指定日期查询的是「那一天有什么课」，不是「还剩下什么课」）。
func (s *Service) anchor(options Options) (academic.Date, bool) {
	if options.Date != nil {
		return *options.Date, options.Date.DayNumber() == s.Clock.Today.DayNumber()
	}
	return s.Clock.Today, true
}

// dayCourses 返回某天的课程（默认大节且不按课程筛选）。
func (s *Service) dayCourses(date academic.Date, dropEnded bool) []model.TimetableCell {
	week, ok := academic.TeachingWeekOn(date)
	if !ok {
		return nil
	}
	return s.dayCoursesInWeek(date, week, false, dropEnded, "")
}

// dayCoursesInWeek 返回指定日期与教学周的课程，支持大小节、已下课过滤与课程关键字筛选。
func (s *Service) dayCoursesInWeek(date academic.Date, week int, base bool, dropEnded bool, courseKeyword string) []model.TimetableCell {
	if week <= 0 {
		return nil
	}
	weekday := date.Weekday()
	minutes := 0
	if dropEnded {
		minutes = s.Clock.MinuteOfDay
	}
	keyword := strings.TrimSpace(courseKeyword)

	cells := make([]model.TimetableCell, 0, 8)
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(base))
	effectiveCells := academic.BuildEffectiveTimetableCells(
		table.Cells,
		week,
		base,
		s.Snapshot.Reschedules(),
		s.Snapshot.CustomCourses(),
		s.Snapshot.CancelledCourses(),
	)
	for _, cell := range effectiveCells {
		if cell.IsMovedOut || cell.IsCancelled || cell.Day != weekday || !academic.IsCourseActiveInWeek(cell.Weeks, week) {
			continue
		}
		if keyword != "" && !containsFold(cell.CourseName, keyword) && !containsFold(cell.CourseID, keyword) {
			continue
		}
		if dropEnded && !base && academic.HasCombineSlotEnded(cell.SectionIndex, minutes) {
			continue
		}
		cells = append(cells, cell)
	}
	sortBySection(cells)
	return cells
}

// examStatus 返回考试的相对状态。
//
// 基准日是**本次查询的锚点**而不是系统当前日期：`--date` 把基准挪到
// 2026-11-13 时，倒计时也必须相对那天计算，否则脚本拿到的数字是错的。
func (s *Service) examStatus(parsed academic.ExamTime, ok bool, today academic.Date) string {
	if !ok {
		return "时间未知"
	}
	days := parsed.Date.DayNumber() - today.DayNumber()
	switch {
	case days < 0:
		return "已结束"
	case days == 0:
		return "今日考试"
	default:
		return fmt.Sprintf("%d 天后", days)
	}
}

// recentExams 返回近期考试：未来全部 + 过去 days 天，按时间升序。
//
// 时间无法解析的记录一并返回——宁可显示「时间未知」也不隐藏。
func (s *Service) recentExams(today academic.Date, days int) []ExamWithStatus {
	todayNumber := today.DayNumber()
	window := int64(days)

	type entry struct {
		item   model.ExamRecord
		parsed academic.ExamTime
		ok     bool
		order  int64
	}
	entries := make([]entry, 0, len(s.Snapshot.Exams()))
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		if exam.Time != "" {
			if ok && parsed.Date.DayNumber() < todayNumber-window {
				continue
			}
		}
		order := int64(1<<62 - 1)
		if ok {
			order = parsed.Date.DayNumber()
		}
		entries = append(entries, entry{item: exam, parsed: parsed, ok: ok, order: order})
	}
	sortEntries(entries, func(left, right entry) bool { return left.order < right.order })

	out := make([]ExamWithStatus, 0, len(entries))
	for _, item := range entries {
		out = append(out, ExamWithStatus{
			Exam:   item.item,
			Status: s.examStatus(item.parsed, item.ok, today),
		})
	}
	return out
}

// allExams 返回全部考试，按考试日期倒序（越新越靠上，时间未知的排在最后）。
// 倒计时相对 `today` 计算。
func (s *Service) allExams(today academic.Date) []ExamWithStatus {
	type entry struct {
		item   model.ExamRecord
		parsed academic.ExamTime
		ok     bool
		order  int64
	}
	entries := make([]entry, 0, len(s.Snapshot.Exams()))
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		order := int64(-1 << 62)
		if ok {
			order = parsed.Date.DayNumber()
		}
		entries = append(entries, entry{item: exam, parsed: parsed, ok: ok, order: order})
	}
	sortEntries(entries, func(left, right entry) bool {
		if left.order == right.order {
			return left.item.Time > right.item.Time
		}
		return left.order > right.order
	})

	out := make([]ExamWithStatus, 0, len(entries))
	for _, item := range entries {
		out = append(out, ExamWithStatus{
			Exam:   item.item,
			Status: s.examStatus(item.parsed, item.ok, today),
		})
	}
	return out
}

// sortBySection 按大节序号升序排列。
func sortBySection(cells []model.TimetableCell) {
	for outer := 1; outer < len(cells); outer++ {
		for inner := outer; inner > 0 && cells[inner].SectionIndex < cells[inner-1].SectionIndex; inner-- {
			cells[inner], cells[inner-1] = cells[inner-1], cells[inner]
		}
	}
}

// sortEntries 是泛型插入排序，输入规模很小（考试最多几十条）。
func sortEntries[T any](items []T, less func(T, T) bool) {
	for outer := 1; outer < len(items); outer++ {
		for inner := outer; inner > 0 && less(items[inner], items[inner-1]); inner-- {
			items[inner], items[inner-1] = items[inner-1], items[inner]
		}
	}
}

// FestivalTheme 描述单个节日彩蛋的日期匹配规则与展示文案。
type FestivalTheme struct {
	ID       string
	Title    string
	Subtitle string
	Badge    string
	Match    func(academic.Date) bool
}

func fixedDateMatch(month, day int) func(academic.Date) bool {
	return func(d academic.Date) bool {
		return d.Month == month && d.Day == day
	}
}

// easterSunday 计算公历 year 年的复活节主日（Meeus/Jones/Butcher 算法）。
func easterSunday(year int) (month, day int) {
	a := year % 19
	b := year / 100
	c := year % 100
	d := b / 4
	e := b % 4
	f := (b + 8) / 25
	g := (b - f + 1) / 3
	h := (19*a + b - d - g + 15) % 30
	i := c / 4
	k := c % 4
	l := (32 + 2*e + 2*i - h - k) % 7
	m := (a + 11*h + 22*l) / 451
	n := h + l - 7*m + 114
	return n / 31, (n % 31) + 1
}

var festivalThemes = []FestivalTheme{
	{
		ID:       "new_year",
		Title:    "元旦快乐",
		Subtitle: "新年伊始，万事胜意，祝你元旦快乐！",
		Badge:    "元旦彩蛋",
		Match:    fixedDateMatch(1, 1),
	},
	{
		ID:       "easter",
		Title:    "复活节快乐",
		Subtitle: "春意盎然，愿惊喜与好运常伴！",
		Badge:    "复活节彩蛋",
		Match: func(d academic.Date) bool {
			m, day := easterSunday(d.Year)
			return d.Month == m && d.Day == day
		},
	},
	{
		ID:       "halloween",
		Title:    "万圣节快乐",
		Subtitle: "不给糖就捣蛋，祝你今晚开心！",
		Badge:    "万圣节彩蛋",
		Match:    fixedDateMatch(10, 31),
	},
	{
		ID:       "christmas_eve",
		Title:    "平安夜快乐",
		Subtitle: "岁岁平安，夜夜好梦，祝你平安夜快乐！",
		Badge:    "平安夜彩蛋",
		Match:    fixedDateMatch(12, 24),
	},
	{
		ID:       "christmas",
		Title:    "圣诞快乐",
		Subtitle: "愿冬日暖意与好运常伴，祝你圣诞快乐！",
		Badge:    "圣诞彩蛋",
		Match:    fixedDateMatch(12, 25),
	},
}

// ActiveFestivalOn 返回指定日期命中的节日彩蛋 ID（未命中返回空字符串）。
func ActiveFestivalOn(today academic.Date) string {
	for _, f := range festivalThemes {
		if f.Match != nil && f.Match(today) {
			return f.ID
		}
	}
	return ""
}

// FestivalThemeByID 根据节日 ID 查询主题元数据。
func FestivalThemeByID(id string) (FestivalTheme, bool) {
	for _, f := range festivalThemes {
		if f.ID == id {
			return f, true
		}
	}
	return FestivalTheme{}, false
}

// ScheduleAdvanceStatus 描述今天/本周/本学期课程是否已全部结束及自动切至下一天/下周的目标。
type ScheduleAdvanceStatus struct {
	TodayFinished           bool
	WeekFinished            bool
	SemesterCoursesFinished bool
	HasUpcomingExams        bool
	HolidaySeason           string
	ActiveFestival          string
	NextDay                 academic.Date
	NextDayWeek             int
	HasNextDayWeek          bool
	NextDayCourses          []model.TimetableCell
	NextWeek                int
	HasNextWeek             bool
}

// ScheduleAdvance 计算今天、本周与本学期的课程结束状态及推荐的下一天/下周目标。
func (s *Service) ScheduleAdvance(today academic.Date, minuteOfDay int) ScheduleAdvanceStatus {
	season := holidaySeasonOf(today)
	festival := ActiveFestivalOn(today)
	hasExams := s.hasUpcomingExamsAt(today, minuteOfDay)
	curWeek, hasWeek := academic.TeachingWeekOn(today)
	if !hasWeek {
		return ScheduleAdvanceStatus{
			TodayFinished:           true,
			WeekFinished:            true,
			SemesterCoursesFinished: true,
			HasUpcomingExams:        hasExams,
			HolidaySeason:           season,
			ActiveFestival:          festival,
			NextDay:                 today.AddDays(1),
		}
	}

	todayCourses := s.dayCoursesInWeek(today, curWeek, false, false, "")
	todayRemaining := 0
	for _, cell := range todayCourses {
		if !hasCellEndedAt(cell, minuteOfDay) {
			todayRemaining++
		}
	}
	todayFinished := todayRemaining == 0

	weekFinished := todayFinished && !s.hasCoursesInWeekAfterDay(curWeek, today.Weekday())
	totalWeeks := academic.TeachingWeeks(today)
	if totalWeeks < curWeek {
		totalWeeks = curWeek
	}
	semesterFinished := weekFinished && !s.hasCoursesInWeeksRange(curWeek+1, totalWeeks)

	nextDay := today.AddDays(1)
	nextDayWeek, hasNextDayWeek := academic.TeachingWeekOn(nextDay)
	var nextDayCourses []model.TimetableCell
	if hasNextDayWeek {
		nextDayCourses = s.dayCoursesInWeek(nextDay, nextDayWeek, false, false, "")
	}

	nextWeek := curWeek + 1
	hasNextWeek := nextWeek <= totalWeeks && !semesterFinished

	return ScheduleAdvanceStatus{
		TodayFinished:           todayFinished,
		WeekFinished:            weekFinished,
		SemesterCoursesFinished: semesterFinished,
		HasUpcomingExams:        hasExams,
		HolidaySeason:           season,
		ActiveFestival:          festival,
		NextDay:                 nextDay,
		NextDayWeek:             nextDayWeek,
		HasNextDayWeek:          hasNextDayWeek,
		NextDayCourses:          nextDayCourses,
		NextWeek:                nextWeek,
		HasNextWeek:             hasNextWeek,
	}
}

func holidaySeasonOf(today academic.Date) string {
	if sem, ok := academic.SemesterOn(today); ok {
		if strings.Contains(sem.Label, "秋") {
			return "winter"
		}
		if strings.Contains(sem.Label, "春") {
			return "summer"
		}
	}
	if today.Month >= 11 || today.Month <= 3 {
		return "winter"
	}
	return "summer"
}

func (s *Service) hasUpcomingExamsAt(today academic.Date, minuteOfDay int) bool {
	todayNum := today.DayNumber()
	for _, exam := range s.Snapshot.Exams() {
		parsed, ok := academic.ParseExamTime(exam.Time)
		if !ok {
			if strings.TrimSpace(exam.Time) == "" {
				return true
			}
			continue
		}
		days := parsed.Date.DayNumber() - todayNum
		if days > 0 {
			return true
		}
		if days == 0 {
			if !parsed.HasEnd || parsed.EndHour*60+parsed.EndMinute >= minuteOfDay {
				return true
			}
		}
	}
	return false
}

func (s *Service) hasCoursesInWeekAfterDay(week int, afterDay int) bool {
	if week <= 0 || afterDay >= 7 {
		return false
	}
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
	effectiveCells := academic.BuildEffectiveTimetableCells(
		table.Cells,
		week,
		false,
		s.Snapshot.Reschedules(),
		s.Snapshot.CustomCourses(),
		s.Snapshot.CancelledCourses(),
	)
	for _, cell := range effectiveCells {
		if cell.IsMovedOut || cell.IsCancelled || cell.Day <= afterDay {
			continue
		}
		if academic.IsCourseActiveInWeek(cell.Weeks, week) {
			return true
		}
	}
	return false
}

func (s *Service) hasCoursesInWeeksRange(startWeek, endWeek int) bool {
	if startWeek > endWeek {
		return false
	}
	table := academic.NormalizeTimetable(s.Snapshot.Timetable(false))
	reschedules := s.Snapshot.Reschedules()
	customCourses := s.Snapshot.CustomCourses()
	cancelled := s.Snapshot.CancelledCourses()
	for week := startWeek; week <= endWeek; week++ {
		effectiveCells := academic.BuildEffectiveTimetableCells(
			table.Cells,
			week,
			false,
			reschedules,
			customCourses,
			cancelled,
		)
		for _, cell := range effectiveCells {
			if !cell.IsMovedOut && !cell.IsCancelled && academic.IsCourseActiveInWeek(cell.Weeks, week) {
				return true
			}
		}
	}
	return false
}

func hasCellEndedAt(cell model.TimetableCell, minuteOfDay int) bool {
	if text := strings.TrimSpace(cell.CustomTime); text != "" {
		if idx := strings.LastIndex(text, "-"); idx >= 0 {
			endPart := strings.TrimSpace(text[idx+1:])
			if parts := strings.SplitN(endPart, ":", 2); len(parts) == 2 {
				var h, m int
				if _, err := fmt.Sscanf(endPart, "%d:%d", &h, &m); err == nil && h >= 0 && h <= 23 && m >= 0 && m <= 59 {
					return minuteOfDay >= h*60+m
				}
			}
		}
	}
	return academic.HasCombineSlotEnded(cell.SectionIndex, minuteOfDay)
}
