package campus

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"path"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// 全量同步。
//
// 与 `web/src/composables/useAcademicData.js` 的 syncAll 对齐：
//   1. 核对个人档案，再取课表需要的内部学生 ID 和学年学期；
//   2. 成绩 / 培养方案 / 考试 / 公告 / 课表(大节、小节) 并发拉取；
//   3. 业务接口报告未登录时，用个人档案复核再决定是否标记失效；
//   4. 最后写同步元信息，图形界面据此判断"今天已经同步过"，不会重复联网。

// ErrNoSession 表示本地没有可用的教务会话。
var ErrNoSession = errors.New("尚未登录教务系统")

// SyncOptions 是一次同步的参数。
type SyncOptions struct {
	// Account 是期望的学号，用于校验档案一致性（空则不校验）。
	Account string
}

// SyncResult 是一次同步的结果。
type SyncResult struct {
	// Failures 是各环节的非致命错误，用「；」连接后写进同步元信息。
	Failures []string
	// Expired 表示同步过程中发现会话失效。
	Expired bool
	// CompletedAt 是完成时间。
	CompletedAt time.Time
	// Written 是写回缓存的键数。
	Written int
	// Report 是写回明细。
	Report WriteReport
}

// Sync 执行一次全量同步并写回共享缓存。
func (s *Service) Sync(ctx context.Context, options SyncOptions) (SyncResult, error) {
	if !s.session.HasCookies() {
		return SyncResult{}, ErrNoSession
	}

	account := strings.TrimSpace(options.Account)
	if account == "" {
		account = s.session.StudentNumber()
	}
	profileCtx, cancelProfile := contextWithTimeout(ctx, RequestTimeout)
	profile, profileErr := s.profileForAccount(profileCtx, account)
	cancelProfile()
	if errors.Is(profileErr, ErrSessionExpired) || errors.Is(profileErr, errUnexpectedAccount) {
		return s.expire(ctx)
	}
	if profileErr != nil {
		return SyncResult{}, fmt.Errorf("无法验证教务账号：%w", profileErr)
	}

	// 上下文决定后续课表参数，必须顺序执行
	contextCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
	contextInfo, err := s.studentContext(contextCtx)
	cancel()
	patch := Patch{Set: map[string]string{}}
	var failures []string
	if err != nil {
		if errors.Is(err, ErrSessionExpired) {
			failures = append(failures, "上下文：教务拒绝读取学生上下文")
		} else {
			failures = append(failures, "上下文："+err.Error())
		}
	} else if contextInfo.Courses != nil {
		patch.Set[KeyCurrentCourses] = encodeJSON(contextInfo.Courses)
	} else if contextInfo.StudentID != "" {
		failures = append(failures, "本学期课程：教务未返回课程名录")
	}

	studentID := contextInfo.StudentID
	yearID := contextInfo.Year
	termID := contextInfo.Term
	if studentID != "" {
		profile.InternalID = studentID
		patch.Set[KeyProfile] = encodeJSON(profile)
	}

	type outcome struct {
		set  map[string]string
		err  error
		gone bool
	}

	tasks := []struct {
		label string
		run   func(context.Context) (map[string]string, error)
	}{
		{label: "成绩", run: func(ctx context.Context) (map[string]string, error) {
			result, err := s.fetchScores(ctx)
			if err != nil {
				return nil, err
			}
			return map[string]string{
				KeyScores:     encodeJSON(result.Scores),
				KeyScoreYears: encodeJSON(result.YearOptions),
			}, nil
		}},
		{label: "培养方案", run: func(ctx context.Context) (map[string]string, error) {
			plan, err := s.fetchPlan(ctx)
			if err != nil {
				return nil, err
			}
			return map[string]string{KeyPlan: encodeJSON(plan)}, nil
		}},
		{label: "考试", run: func(ctx context.Context) (map[string]string, error) {
			exams, err := s.fetchExams(ctx)
			if err != nil {
				return nil, err
			}
			return map[string]string{KeyExams: encodeJSON(exams)}, nil
		}},
		{label: "公告", run: func(ctx context.Context) (map[string]string, error) {
			info, err := s.fetchCalendar(ctx, -1)
			if err != nil {
				return nil, err
			}
			return map[string]string{KeyNotices: encodeJSON(info.Notices)}, nil
		}},
	}

	if studentID != "" && yearID != "" && termID != "" {
		for _, section := range []struct {
			label string
			kind  string
			key   string
		}{
			{label: "课表(大节)", kind: "COMBINE", key: KeyTimetableCombine},
			{label: "课表(小节)", kind: "BASE", key: KeyTimetableBase},
		} {
			section := section
			tasks = append(tasks, struct {
				label string
				run   func(context.Context) (map[string]string, error)
			}{
				label: section.label,
				run: func(ctx context.Context) (map[string]string, error) {
					timetable, err := s.fetchTimetable(ctx, studentID, yearID, termID, section.kind)
					if err != nil {
						return nil, err
					}
					return map[string]string{section.key: encodeJSON(timetable)}, nil
				},
			})
		}
	} else {
		failures = append(failures, "课表：未获取到当前学年学期，已跳过本次课表同步")
	}

	results := make([]outcome, len(tasks))
	var waitGroup sync.WaitGroup
	for index := range tasks {
		index := index
		waitGroup.Add(1)
		go func() {
			defer waitGroup.Done()
			taskCtx, taskCancel := contextWithTimeout(ctx, RequestTimeout*2)
			set, runErr := tasks[index].run(taskCtx)
			taskCancel()
			results[index] = outcome{
				set:  set,
				err:  runErr,
				gone: errors.Is(runErr, ErrSessionExpired),
			}
		}()
	}
	waitGroup.Wait()

	expired := false
	for index, result := range results {
		if result.gone {
			expired = true
			failures = append(failures, tasks[index].label+"：教务拒绝访问该接口")
			continue
		}
		if result.err != nil {
			failures = append(failures, tasks[index].label+"："+result.err.Error())
			continue
		}
		for key, value := range result.set {
			patch.Set[key] = value
		}
	}

	if expired {
		verifyCtx, cancel := contextWithTimeout(ctx, RequestTimeout)
		_, err := s.profileForAccount(verifyCtx, profile.StudentNumber)
		cancel()
		if errors.Is(err, ErrSessionExpired) || errors.Is(err, errUnexpectedAccount) {
			return s.expire(ctx)
		}
		if err != nil {
			return SyncResult{}, fmt.Errorf("无法验证教务账号：%w", err)
		}
	}
	if err := ctx.Err(); err != nil {
		return SyncResult{}, err
	}

	now := s.now()
	ctxScope := newAcademicTermContext(profile.StudentNumber, studentID, yearID, termID, now)
	scope := ctxScope.Scope
	patch.Set[model.KeyAcademicTerm] = encodeJSON(ctxScope)
	if scope != "" {
		var combine, base Timetable
		if len(failures) == 0 && json.Unmarshal([]byte(patch.Set[KeyTimetableCombine]), &combine) == nil && json.Unmarshal([]byte(patch.Set[KeyTimetableBase]), &base) == nil &&
			combine.CompleteGrid && base.CompleteGrid && (len(combine.Cells) == 0) == (len(base.Cells) == 0) {
			combine.VerifiedStudyScope = scope
			base.VerifiedStudyScope = scope
			patch.Set[KeyTimetableCombine] = encodeJSON(combine)
			patch.Set[KeyTimetableBase] = encodeJSON(base)
		}
	}
	patch.Set[KeySyncMeta] = encodeJSON(map[string]any{
		"lastSyncAt":   now.UnixMilli(),
		"lastSyncDate": now.Format("2006-01-02"),
		"lastError":    strings.Join(failures, "；"),
	})
	// 能同步成功就说明会话有效：顺手把登录标记补齐、清掉失效标记，
	// 图形界面冷启动读到的就是"已登录 + 数据新鲜"。
	patch.Set[KeySessionFlag] = "true"
	patch.Delete = append(patch.Delete, KeySessionExpired)

	report := WriteReport{}
	if s.writer != nil && !patch.Empty() {
		written, writeErr := s.writer(patch)
		if writeErr != nil {
			return SyncResult{Failures: failures, CompletedAt: now}, writeErr
		}
		report = written
	}

	return SyncResult{
		Failures:    failures,
		CompletedAt: now,
		Written:     report.Written,
		Report:      report,
	}, nil
}

// expire 在会话失效时把本地标记为离线：保留数据、清掉登录标记。
func (s *Service) expire(_ context.Context) (SyncResult, error) {
	patch := Patch{
		Set:    map[string]string{KeySessionExpired: "true"},
		Delete: []string{KeySessionFlag},
	}
	report := WriteReport{}
	if s.writer != nil {
		if written, err := s.writer(patch); err == nil {
			report = written
		}
	}
	return SyncResult{Expired: true, CompletedAt: s.now(), Report: report}, ErrSessionExpired
}

// fetchScores 拉取全部成绩与学年选项。
func (s *Service) fetchScores(ctx context.Context) (ScoresResult, error) {
	query := url.Values{}
	query.Set("year", "")
	query.Set("term", "")
	query.Set("prop", "")
	query.Set("groupName", "")
	query.Set("para", "0")
	query.Set("sortColumn", "")

	source, err := studentPage(ctx, s.clientFor(), "manager/score/studentOwnScore.do?"+query.Encode())
	if err != nil {
		return ScoresResult{}, err
	}
	scores := parseScores(source)
	if len(scores.Scores) == 0 && len(scores.YearOptions) == 0 {
		return ScoresResult{}, errors.New("教务成绩页结构无法识别，已保留本地成绩")
	}
	return scores, nil
}

// fetchTimetable 拉取课表。sectionType 为 COMBINE（大节）或 BASE（小节）。
func (s *Service) fetchTimetable(
	ctx context.Context, studentID, yearID, termID, sectionType string,
) (Timetable, error) {
	query := url.Values{}
	query.Set("id", studentID)
	query.Set("yearid", yearID)
	query.Set("termid", termID)
	query.Set("timetableType", "STUDENT")
	query.Set("sectionType", sectionType)

	source, err := studentPage(ctx, s.clientFor(), "manager/coursearrange/showTimetable.do?"+query.Encode())
	if err != nil {
		return Timetable{}, err
	}
	if queryFirst(parseDocument(source), "table#timetable tr.infolist_hr_common td") == nil {
		return Timetable{}, errors.New("教务课表结构无法识别，已保留本地课表")
	}
	table := parseTimetable(source)
	expected := 6
	if sectionType == "BASE" {
		expected = 12
	}
	rows := queryAll(parseDocument(source), "table#timetable tr.infolist_hr_common")
	table.CompleteGrid = len(rows) == expected
	for _, row := range rows {
		cells := rowCells(row)
		if len(cells) != 7 {
			table.CompleteGrid = false
			break
		}
		for day, cell := range cells {
			if !strings.HasPrefix(attrOf(cell, "id"), strconv.Itoa(day+1)+"-") {
				table.CompleteGrid = false
				break
			}
		}
	}
	return table, nil
}

// fetchExams 拉取考试安排：优先全量接口，空结果时回退近期考试接口。
func (s *Service) fetchExams(ctx context.Context) ([]ExamEntry, error) {
	response, err := s.clientFor().Get(ctx, "manager/examstu/studentQueryAllExam.do?pagingNumberPerVLID=100")
	if err == nil && !isLoginPage(response.HTML) {
		if exams := parseExams(response.HTML); len(exams) > 0 {
			return exams, nil
		}
	} else if err == nil && isLoginPage(response.HTML) {
		return nil, ErrSessionExpired
	}

	fallback, fallbackErr := s.clientFor().Get(ctx, "student/exam/index.jsdo")
	if fallbackErr != nil {
		if err != nil {
			return nil, err
		}
		return nil, fallbackErr
	}
	if isLoginPage(fallback.HTML) {
		return nil, ErrSessionExpired
	}
	return parseExams(fallback.HTML), nil
}

const planByTermEndpoint = "studentScheduleShowByTerm.do"

// fetchPlan 拉取培养方案。
func (s *Service) fetchPlan(ctx context.Context) (Plan, error) {
	const schedulePath = "manager/studyschedule/"
	client := s.clientFor()
	readPage := func(endpoint string) (string, error) {
		response, err := client.Get(ctx, schedulePath+endpoint)
		if err != nil {
			return "", err
		}
		if isLoginPage(response.HTML) {
			return "", ErrSessionExpired
		}
		if response.Status < 200 || response.Status >= 300 {
			return "", fmt.Errorf("教务请求失败（HTTP %d）", response.Status)
		}
		if err := checkUrupError(response.HTML); err != nil {
			return "", fmt.Errorf("教务返回提示信息：%w", err)
		}
		return response.HTML, nil
	}

	entry, err := readPage("studentSelfSchedule.jsdo")
	if err != nil {
		return Plan{}, fmt.Errorf("入口请求失败：%w", err)
	}
	query := planByTermQuery(entry)
	if query == nil {
		return Plan{}, errors.New("入口页未提供按学期查看培养方案所需的学生查询参数")
	}

	source, err := readPage(planByTermEndpoint + "?" + query.Encode())
	if err != nil {
		return Plan{}, fmt.Errorf("详情请求失败：%w", err)
	}
	plan := parseCurriculumPlan(source)
	if len(plan.Groups) == 0 && plan.TotalRequiredCredits == nil {
		return Plan{}, errors.New("详情页未解析到课组或总学分要求，已保留原有缓存")
	}
	return plan, nil
}

// planByTermQuery 从按学期链接读取教务签发的查询参数，兼容跳转链接和直接链接。
func planByTermQuery(source string) url.Values {
	doc := parseDocument(source)
	for _, anchor := range queryAll(doc, "a[href]") {
		target, err := url.Parse(strings.TrimSpace(attrOf(anchor, "href")))
		if err != nil {
			continue
		}
		// 教务有时直接在链接中写 Base64 的 +，表单解析会把它当成空格。
		params, err := url.ParseQuery(strings.ReplaceAll(target.RawQuery, "+", "%2B"))
		if err != nil || strings.TrimSpace(params.Get("studentId")) == "" {
			continue
		}
		endpoint := path.Base(target.Path)
		if endpoint != planByTermEndpoint &&
			(endpoint != "scheduleJump.jsp" || params.Get("link") != planByTermEndpoint) {
			continue
		}
		query := url.Values{"z": {"z"}, "studentId": {params.Get("studentId")}}
		if params.Has("classId") {
			query.Set("classId", params.Get("classId"))
		}
		return query
	}
	return nil
}

// NoticesForWeek 拉取指定教学周的教学运行公告（week > 0）。
func (s *Service) NoticesForWeek(ctx context.Context, week int) ([]Notice, error) {
	if week <= 0 {
		return nil, errors.New("教学周必须大于 0")
	}
	info, err := s.fetchCalendar(ctx, week)
	if err != nil {
		return nil, err
	}
	return info.Notices, nil
}

// fetchCalendar 拉取校历与公告。week <= 0 表示不带周次参数。
func (s *Service) fetchCalendar(ctx context.Context, week int) (CalendarInfo, error) {
	path := "calendarinfo/viewCalendarInfo.do"
	if week > 0 {
		path += "?week=" + strconv.Itoa(week)
	}
	response, err := s.clientFor().Get(ctx, path)
	if err != nil {
		return CalendarInfo{}, err
	}
	if isLoginPage(response.HTML) {
		return CalendarInfo{}, ErrSessionExpired
	}

	today := s.today()
	semester, hasSemester := academic.SemesterOn(today)
	teachingWeek, hasWeek := academic.TeachingWeekOn(today)
	var info *SemesterInfo
	if hasSemester {
		info = &SemesterInfo{Label: semester.Label, TeachingWeeks: semester.TeachingWeeks}
	}
	return parseCalendarInfo(response.HTML, info, teachingWeek, hasWeek), nil
}

// today 返回当前日期（复用 academic 的日期类型）。
func (s *Service) today() academic.Date {
	now := s.now()
	return academic.Date{Year: now.Year(), Month: int(now.Month()), Day: now.Day()}
}

func newAcademicTermContext(account, studentID, year, term string, now time.Time) model.AcademicTermContext {
	local := now.In(time.FixedZone("HRBUST", 8*60*60))
	date := academic.Date{Year: local.Year(), Month: int(local.Month()), Day: local.Day()}
	result := model.AcademicTermContext{Scope: model.MakeAcademicScope(account, studentID, year, term), StartDate: date.String(), ThroughDate: date.String()}
	yearNumber, err := strconv.Atoi(strings.TrimSpace(year))
	if err != nil || yearNumber <= 0 || (term != "1" && term != "2") {
		result.Scope = ""
		return result
	}
	if semester, ok := academic.SemesterOn(date); ok {
		if yearNumber < 200 {
			yearNumber += 1980
		}
		season := "秋"
		if term == "1" {
			season = "春"
		}
		if strings.TrimSpace(semester.Label) != fmt.Sprintf("%d %s", yearNumber, season) {
			result.Scope = ""
			return result
		}
		result.CalendarLabel = semester.Label
		result.StartDate = semester.StartDate
		result.ThroughDate = semester.PeriodEndDate
	}
	return result
}
