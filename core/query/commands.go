package query

import (
	"sort"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// SemesterBlock 是概览页的学期信息。
type SemesterBlock struct {
	Label         *string `json:"label"`
	TeachingWeek  *int    `json:"teachingWeek"`
	TeachingWeeks *int    `json:"teachingWeeks"`
	Holiday       bool    `json:"holiday"`
}

// ExamWithStatus 是带相对状态的考试。
type ExamWithStatus struct {
	Exam   model.ExamRecord `json:"exam"`
	Status string           `json:"status"`
}

// SummaryData 是概览载荷。
type SummaryData struct {
	Profile       model.Profile          `json:"profile"`
	Date          string                 `json:"date"`
	IsToday       bool                   `json:"isToday"`
	Semester      SemesterBlock          `json:"semester"`
	Stats         academic.AcademicStats `json:"stats"`
	TodayCourses  []model.TimetableCell  `json:"todayCourses"`
	UpcomingExams []ExamWithStatus       `json:"upcomingExams"`
}

// Summary 组装概览数据。
//
// 学籍在这里就打码：概览是 LLM 最常调用的命令，绝不能让原始证件号
// 顺着工具结果流进模型上下文。
func (s *Service) Summary(options Options) SummaryData {
	today, isToday := s.anchor(options)
	days := 7
	if options.Days != nil {
		days = *options.Days
	}

	block := SemesterBlock{Holiday: true}
	if semester, ok := academic.SemesterOn(today); ok {
		label := semester.Label
		block.Label = &label
		weeks := semester.TeachingWeeks
		block.TeachingWeeks = &weeks
	}
	if week, ok := academic.TeachingWeekOn(today); ok {
		block.TeachingWeek = &week
		block.Holiday = false
	}

	courses := s.dayCourses(today, isToday)
	if courses == nil {
		courses = []model.TimetableCell{}
	}

	return SummaryData{
		Profile:       academic.MaskProfile(s.Snapshot.Profile()),
		Date:          today.String(),
		IsToday:       isToday,
		Semester:      block,
		Stats:         academic.BuildAcademicStats(s.Snapshot.Scores(), s.recommendProfile()),
		TodayCourses:  courses,
		UpcomingExams: s.recentExams(today, days),
	}
}

// WeekdayNames 是 ISO 星期到中文名的映射（1 起）。
var WeekdayNames = [8]string{"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"}

// DayBlock 是课表里的某一天。
type DayBlock struct {
	Day     int                   `json:"day"`
	Weekday string                `json:"weekday"`
	Date    string                `json:"date"`
	Courses []model.TimetableCell `json:"courses"`
}

// TimetableData 是课程表载荷。
type TimetableData struct {
	Week          int                      `json:"week"`
	CurrentWeek   int                      `json:"currentWeek"`
	TeachingWeeks int                      `json:"teachingWeeks"`
	Base          bool                     `json:"base"`
	Today         bool                     `json:"today"`
	Date          string                   `json:"date"`
	SingleDay     bool                     `json:"singleDay"`
	CourseFilter  *string                  `json:"courseFilter"`
	Holiday       bool                     `json:"holiday"`
	Days          []DayBlock               `json:"days"`
	Unarranged    []model.UnarrangedCourse `json:"unarranged"`
}

// Timetable 组装课程表数据。
//
// 周次优先级：`--week` > 当前教学周 > 第 1 周（假期时）。
//
// `--day` 只保留指定星期；`--today` 只保留今天的剩余课程（与概览页同口径）；
// `SingleDay`（CLI `--date` / `--today`）返回基准日单天视图。
func (s *Service) Timetable(options Options) TimetableData {
	today, isToday := s.anchor(options)
	currentWeek, hasWeek := academic.TeachingWeekOn(today)
	teachingWeeks := academic.TeachingWeeks(today)
	keyword := strings.TrimSpace(options.Course)
	var courseFilter *string
	if keyword != "" {
		value := keyword
		courseFilter = &value
	}

	week := currentWeek
	if !hasWeek {
		week = 1
	}
	if options.Week != nil {
		week = *options.Week
	}

	var days []DayBlock
	singleDay := options.Today || options.SingleDay
	var unarranged []model.UnarrangedCourse
	if singleDay {
		// 单日视图（「今日剩余课程」或 `--date` 指定某天）：共用当天筛选逻辑。
		dropEnded := options.Today && isToday && !options.Base
		var remaining []model.TimetableCell
		if hasWeek || options.Week != nil {
			remaining = s.dayCoursesInWeek(today, week, options.Base, dropEnded, keyword)
		}
		if remaining == nil {
			remaining = []model.TimetableCell{}
		}
		days = []DayBlock{{
			Day:     today.Weekday(),
			Weekday: WeekdayNames[today.Weekday()],
			Date:    today.String(),
			Courses: remaining,
		}}
		if options.Week == nil {
			week = currentWeek
		}
	} else {
		table := academic.NormalizeTimetable(s.Snapshot.Timetable(options.Base))
		effectiveCells := academic.BuildEffectiveTimetableCells(
			table.Cells,
			week,
			options.Base,
			s.Snapshot.Reschedules(),
			s.Snapshot.CustomCourses(),
			s.Snapshot.CancelledCourses(),
		)
		days = make([]DayBlock, 0, 7)
		for day := 1; day <= 7; day++ {
			block := DayBlock{
				Day:     day,
				Weekday: WeekdayNames[day],
				Courses: []model.TimetableCell{},
			}
			if hasWeek {
				block.Date = academic.TimetableDayDate(currentWeek, week, day, today)
			}
			days = append(days, block)
		}
		for _, cell := range effectiveCells {
			if cell.Day < 1 || cell.Day > 7 || (!options.IncludeOverrides && (cell.IsMovedOut || cell.IsCancelled)) {
				continue
			}
			override := cell.IsMovedOut || cell.IsCancelled || cell.IsRescheduled || cell.IsCustom
			if !options.IncludeInactive && !(options.IncludeOverrides && override) && !academic.IsCourseActiveInWeek(cell.Weeks, week) {
				continue
			}
			if keyword != "" && !containsFold(cell.CourseName, keyword) && !containsFold(cell.CourseID, keyword) {
				continue
			}
			block := &days[cell.Day-1]
			block.Courses = append(block.Courses, cell)
		}
		for _, block := range days {
			sortBySection(block.Courses)
		}

		if options.Day != nil {
			if *options.Day >= 1 && *options.Day <= 7 {
				days = days[*options.Day-1 : *options.Day]
			}
		} else {
			for _, course := range table.Unarranged {
				if keyword != "" && !containsFold(course.CourseName, keyword) && !containsFold(course.CourseID, keyword) {
					continue
				}
				unarranged = append(unarranged, course)
			}
		}
	}
	if unarranged == nil {
		unarranged = []model.UnarrangedCourse{}
	}

	return TimetableData{
		Week:          week,
		CurrentWeek:   currentWeek,
		TeachingWeeks: teachingWeeks,
		Base:          options.Base,
		Today:         options.Today,
		Date:          today.String(),
		SingleDay:     singleDay,
		CourseFilter:  courseFilter,
		Holiday:       !hasWeek,
		Days:          days,
		Unarranged:    unarranged,
	}
}

// CourseEntry 是去重合并后的一门课。
//
// 包装成 `{record, isRetake, recordCount}` 而不是把字段塞进记录本身：
// 原始记录形状必须与缓存一致，否则 `--json` 的消费方会误以为缓存里多了字段。
type CourseEntry struct {
	Record      model.ScoreRecord `json:"record"`
	IsRetake    bool              `json:"isRetake"`
	RecordCount int               `json:"recordCount"`
}

// ScoresData 是成绩载荷。
type ScoresData struct {
	Stats        academic.AcademicStats `json:"stats"`
	Scores       []model.ScoreRecord    `json:"scores"`
	Courses      []CourseEntry          `json:"courses"`
	Total        int                    `json:"total"`
	DedupedCount int                    `json:"dedupedCount"`
	Filters      FiltersBlock           `json:"filters"`
	Years        []model.YearOption     `json:"years"`
}

// FiltersBlock 记录本次成绩筛选条件，便于调用方判断结果口径。
type FiltersBlock struct {
	Year     *string `json:"year"`
	Term     *string `json:"term"`
	Course   *string `json:"course"`
	Property *string `json:"property"`
	Failed   bool    `json:"failedOnly"`
	Merged   bool    `json:"merged"`
}

// Scores 组装成绩数据。
//
// 三个字段的口径必须分清（与 SKILL 文档一致）：
//   - `stats` 始终按**全部成绩**统计，不受筛选影响；
//   - `scores` 是筛选后的原始记录，同一门课可能多条；
//   - `courses` 是筛选后再去重合并的课程清单，带 isRetake / recordCount。
func (s *Service) Scores(options Options) ScoresData {
	all := s.Snapshot.Scores()

	yearKeyword := strings.TrimSpace(options.Year)
	termKeyword := strings.TrimSpace(options.Term)
	keyword := strings.TrimSpace(options.Course)
	records := make([]model.ScoreRecord, 0, len(all))
	for _, record := range all {
		if yearKeyword != "" && !strings.Contains(record.Year, yearKeyword) {
			continue
		}
		if termKeyword != "" && !strings.Contains(record.Term, termKeyword) {
			continue
		}
		if keyword != "" && !containsFold(record.CourseName, keyword) &&
			!containsFold(record.CourseID, keyword) {
			continue
		}
		if options.Property != nil && academic.ResolveProperty(record.Property) != *options.Property {
			continue
		}
		if options.Failed && (record.Passed || record.Pending) {
			continue
		}
		records = append(records, record)
	}
	sortScores(records)

	deduped := academic.Dedupe(records)
	courses := make([]CourseEntry, 0, len(deduped))
	for _, record := range deduped {
		courses = append(courses, CourseEntry{
			Record:      record,
			IsRetake:    record.IsRetake,
			RecordCount: record.RecordCount,
		})
	}

	var yearFilter, termFilter, courseFilter *string
	if yearKeyword != "" {
		value := yearKeyword
		yearFilter = &value
	}
	if termKeyword != "" {
		value := termKeyword
		termFilter = &value
	}
	if keyword != "" {
		value := keyword
		courseFilter = &value
	}
	var propertyFilter *string
	if options.Property != nil {
		value := options.Property.Label()
		propertyFilter = &value
	}

	return ScoresData{
		Stats:        academic.BuildAcademicStats(all, s.recommendProfile()),
		Scores:       records,
		Courses:      courses,
		Total:        len(all),
		DedupedCount: len(courses),
		Filters: FiltersBlock{
			Year:     yearFilter,
			Term:     termFilter,
			Course:   courseFilter,
			Property: propertyFilter,
			Failed:   options.Failed,
			Merged:   options.Merged,
		},
		Years: s.Snapshot.ScoreYears(),
	}
}

// sortScores 按学期时间轴倒序（最近的在前），同学期内保持稳定。
func sortScores(sorted []model.ScoreRecord) {
	sort.SliceStable(sorted, func(left, right int) bool {
		leftKey := academic.SemesterSortKey(sorted[left].Year, sorted[left].Term)
		rightKey := academic.SemesterSortKey(sorted[right].Year, sorted[right].Term)
		return leftKey > rightKey
	})
}

// ExamsData 是考试载荷。
type ExamsData struct {
	Date         string           `json:"date"`
	Filter       string           `json:"filter"`
	All          bool             `json:"all"`
	Days         int              `json:"days"`
	WindowDays   *int             `json:"windowDays"`
	CourseFilter *string          `json:"courseFilter"`
	Total        int              `json:"total"`
	Exams        []ExamWithStatus `json:"exams"`
}

// Exams 组装考试数据。
func (s *Service) Exams(options Options) ExamsData {
	today, _ := s.anchor(options)
	days := 7
	if options.Days != nil {
		days = *options.Days
	}
	filter := "recent"
	var windowDays *int
	var list []ExamWithStatus
	if options.All {
		filter = "all"
		list = s.allExams(today)
	} else {
		list = s.recentExams(today, days)
		windowDays = &days
	}
	keyword := strings.TrimSpace(options.Course)
	var courseFilter *string
	if keyword != "" {
		value := keyword
		courseFilter = &value
		filtered := make([]ExamWithStatus, 0, len(list))
		for _, item := range list {
			if containsFold(item.Exam.CourseName, keyword) || containsFold(item.Exam.CourseID, keyword) {
				filtered = append(filtered, item)
			}
		}
		list = filtered
	}
	if list == nil {
		list = []ExamWithStatus{}
	}
	return ExamsData{
		Date:         today.String(),
		Filter:       filter,
		All:          options.All,
		Days:         days,
		WindowDays:   windowDays,
		CourseFilter: courseFilter,
		Total:        len(s.Snapshot.Exams()),
		Exams:        list,
	}
}

// PlanData 是培养方案载荷。
type PlanData struct {
	Filter               string                          `json:"-"` // display context, never changes degree totals
	GroupGaps            map[string]academic.PlanGroupGap `json:"groupGaps,omitempty"`
	Groups               []model.PlanGroup                `json:"groups"`
	Progress             academic.CreditsProgress         `json:"progress"`
	TotalRequiredCredits *float64                         `json:"totalRequiredCredits"`
}

// CourseGroups excludes the school's total rows from the interactive group list.
// Groups remains the unmodified public query payload for JSON consumers.
func (data PlanData) CourseGroups() []model.PlanGroup {
	groups := make([]model.PlanGroup, 0, len(data.Groups))
	for _, g := range data.Groups {
		if !academic.IsPlanSummaryGroup(g) {
			groups = append(groups, g)
		}
	}
	return groups
}

// Plan 组装培养方案数据。
func (s *Service) Plan(options Options) PlanData {
	plan := s.Snapshot.Plan()
	groups := plan.Groups
	if groups == nil {
		groups = []model.PlanGroup{}
	}
	keyword := strings.TrimSpace(options.Group)
	filtered := make([]model.PlanGroup, 0, len(groups))
	for _, group := range groups {
		next, ok := filterGroupCourses(group, keyword)
		if ok {
			filtered = append(filtered, next)
		}
	}
	// 学分进度始终按完整方案计算，不受 --group 筛选影响。
	progress := academic.ComputeCreditsProgress(
		s.Snapshot.Scores(), groups, plan.TotalRequiredCredits, academic.EarnedCreditsRequiredOnly)

	return PlanData{Filter: keyword, Groups: filtered, Progress: progress, GroupGaps: academic.ComparePlanGroups(groups, s.Snapshot.Scores(), s.Snapshot.Profile().Major), TotalRequiredCredits: plan.TotalRequiredCredits}
}

// filterGroupCourses 在按课组名筛选时保留全部候选课程；
// 按课程关键字筛选时只保留命中课程，避免把无关候选一起显示。
func filterGroupCourses(group model.PlanGroup, keyword string) (model.PlanGroup, bool) {
	if keyword == "" || containsFold(group.Name, keyword) || containsFold(group.Property, keyword) {
		if group.Courses == nil {
			group.Courses = []model.PlanCourse{}
		}
		return group, true
	}
	kept := make([]model.PlanCourse, 0, len(group.Courses))
	for _, course := range group.Courses {
		if containsFold(course.Name, keyword) || containsFold(course.Code, keyword) {
			kept = append(kept, course)
		}
	}
	group.Courses = kept
	return group, len(kept) > 0
}

// NoticesData 是公告载荷。
type NoticesData struct {
	Notices []model.Notice `json:"notices"`
	Week    *int           `json:"week"`
	Weeks   []int          `json:"weeks"`
	Query   *string        `json:"query"`
	Limit   *int           `json:"limit"`
	Total   int            `json:"total"`
	// Empty 为真表示该周已缓存但确实没有公告（与「未缓存」区分）。
	Empty bool `json:"empty"`
}

// Notices 组装公告数据。
//
// 日期一律清空：来源没有日期字段，前端也做同样清洗，这里不臆造。
func (s *Service) Notices(options Options) NoticesData {
	weeksMap := s.Snapshot.NoticeWeeks()
	weeks := make([]int, 0, len(weeksMap))
	for key := range weeksMap {
		if week, ok := parseWeekKey(key); ok {
			weeks = append(weeks, week)
		}
	}
	sort.Ints(weeks)

	var list []model.Notice
	empty := false
	if options.Week != nil {
		key := itoa(*options.Week)
		if cached, ok := weeksMap[key]; ok {
			list = cached
			empty = len(cached) == 0
		} else {
			empty = true
		}
	} else {
		list = s.Snapshot.Notices()
	}
	list = academic.SanitizeNotices(list)

	keyword := strings.TrimSpace(options.Query)
	if keyword != "" {
		kept := make([]model.Notice, 0, len(list))
		for _, notice := range list {
			if containsFold(notice.Title, keyword) || containsFold(notice.Content, keyword) {
				kept = append(kept, notice)
			}
		}
		list = kept
	}
	if list == nil {
		list = []model.Notice{}
	}
	total := len(list)
	if options.Limit != nil && len(list) > *options.Limit {
		list = list[:*options.Limit]
	}

	var query *string
	if keyword != "" {
		query = &keyword
	}
	return NoticesData{
		Notices: list,
		Week:    options.Week,
		Weeks:   weeks,
		Query:   query,
		Limit:   options.Limit,
		Total:   total,
		Empty:   empty,
	}
}

// parseWeekKey 把周次键转成整数。
func parseWeekKey(key string) (int, bool) {
	value := 0
	if key == "" {
		return 0, false
	}
	for _, r := range key {
		if r < '0' || r > '9' {
			return 0, false
		}
		value = value*10 + int(r-'0')
	}
	return value, true
}

// itoa 把正整数转成字符串。
func itoa(value int) string {
	if value == 0 {
		return "0"
	}
	digits := make([]byte, 0, 4)
	for value > 0 {
		digits = append([]byte{byte('0' + value%10)}, digits...)
		value /= 10
	}
	return string(digits)
}

// ProfileData 是学籍载荷。
type ProfileData struct {
	Profile model.Profile `json:"profile"`
	Masked  []string      `json:"masked"`
}

// MaskedProfileFields 是学籍里被打码的字段名，顺序固定。
var MaskedProfileFields = []string{"idCard", "phone", "email", "address"}

// Profile 返回打码后的学籍档案。
func (s *Service) Profile() ProfileData {
	return ProfileData{
		Profile: academic.MaskProfile(s.Snapshot.Profile()),
		Masked:  MaskedProfileFields,
	}
}

// CoursesData 是课程名录载荷。
type CoursesData struct {
	Total   int                   `json:"total"`
	Limit   *int                  `json:"limit"`
	Query   *string               `json:"query"`
	Courses []model.CurrentCourse `json:"courses"`
}

// Courses 组装本学期课程名录。
func (s *Service) Courses(options Options) CoursesData {
	all := s.Snapshot.CurrentCourses()
	keyword := strings.TrimSpace(options.Query)
	if keyword == "" {
		keyword = strings.TrimSpace(options.Course)
	}
	list := make([]model.CurrentCourse, 0, len(all))
	for _, course := range all {
		if keyword != "" && !containsFold(course.CourseName, keyword) &&
			!containsFold(course.CourseID, keyword) {
			continue
		}
		list = append(list, course)
	}
	if options.Limit != nil && len(list) > *options.Limit {
		list = list[:*options.Limit]
	}
	var query *string
	if keyword != "" {
		query = &keyword
	}
	return CoursesData{Total: len(all), Limit: options.Limit, Query: query, Courses: list}
}

// containsFold 是大小写无关的子串判断。
func containsFold(text, keyword string) bool {
	return strings.Contains(strings.ToLower(text), strings.ToLower(keyword))
}

// The saved login may change before profile synchronization finishes. Do not
// apply the previous account's college policy to the current score records.
func (s *Service) recommendProfile() model.Profile {
	profile := s.Snapshot.Profile()
	if saved, ok := s.Snapshot.Get(model.KeySavedNumber); ok && strings.TrimSpace(saved) != "" && strings.TrimSpace(saved) != strings.TrimSpace(profile.StudentNumber) {
		return model.Profile{}
	}
	return profile
}
