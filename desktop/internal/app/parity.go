package app

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/core/update"
	"github.com/Glassous/BetterHRBUST/desktop/internal/assets"
	"github.com/egoist/mygo/ui"
)

type LoadState[T any] struct {
	Value T
	Error string
	Busy  bool
	Ready bool
	// Stale 表示当前值来自离线缓存，尚未被一次成功的网络请求刷新。
	Stale   bool
	request *context.CancelFunc
}

func load[T any](s *State, dst *LoadState[T], timeout time.Duration, work func(context.Context) (T, error), receive func(T)) {
	if dst.request != nil {
		(*dst.request)()
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	dst.request = &cancel
	dst.Busy, dst.Error = true, ""
	// 离线缓存值在刷新期间保持可见；失败时也不清空，只提示错误。
	if !dst.Stale {
		dst.Ready = false
	}
	s.runAsync(func() {
		defer cancel()
		value, err := work(ctx)
		s.Dispatch(func() {
			if dst.request != &cancel {
				return
			}
			dst.request = nil
			dst.Busy = false
			if err != nil {
				dst.Error = err.Error()
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Connected = false
					dst.Error = "校园 VPN（aTrust）未连接或已过期，请先在登录页或设置页重新连接 aTrust"
				} else if errors.Is(err, campus.ErrSessionExpired) {
					dst.Error = "教务会话已过期，请重新登录"
					switch s.NavID {
					case "classrooms", "evaluation", "courses", "academic":
						s.OpenQuickLogin()
					}
				}
				return
			}
			dst.Value, dst.Ready, dst.Stale = value, true, false
			if receive != nil {
				receive(value)
			}
		})
	})
}

func resetLoad[T any](dst *LoadState[T]) {
	if dst.request != nil {
		(*dst.request)()
	}
	*dst = LoadState[T]{}
}

func (s *State) resetCampusPages() {
	preferred := s.Classroom.Preferred
	quickLoginOpen := s.Classroom.QuickLoginOpen
	resetLoad(&s.Classroom.Options)
	resetLoad(&s.Classroom.Buildings)
	resetLoad(&s.Classroom.Schedule)
	resetLoad(&s.Evaluation.Tasks)
	resetLoad(&s.Evaluation.Form)
	resetLoad(&s.Evaluation.Result)
	resetLoad(&s.Evaluation.Submission)
	resetLoad(&s.CourseSearch.Results)
	resetLoad(&s.SkillTests)
	s.Classroom = ClassroomState{
		Preferred:      preferred,
		MinSpan:        academic.ClassroomMinFreeSpan,
		QuickLoginOpen: quickLoginOpen,
	}
	s.Evaluation = EvaluationState{}
}

type ClassroomState struct {
	Options                            LoadState[campus.ClassroomQueryOptions]
	Buildings                          LoadState[campus.ClassroomQueryOptions]
	Schedule                           LoadState[campus.ClassroomWeekSchedule]
	Area, Building, Week, Day, MinSpan int
	RoomQuery                          string
	FreeOnly                           bool
	DetailOpen                         bool
	DetailTab                          int
	DetailSingle                       bool
	QuickLoginOpen                     bool
	QuickLoginPrompted                 bool
	Selected                           academic.ClassroomRoom
	Preferred                          string
	ListState                          ui.ListState
}

// OpenQuickLogin 打开当前页面的就地快捷登录弹窗，并自动拉取验证码（若启用 AI 识码则自动识别）。
func (s *State) OpenQuickLogin() {
	if !s.LoginTransportReady() {
		s.Navigate("login")
		return
	}
	s.QuickLoginOpen = true
	s.QuickLoginPrompted = true
	s.Classroom.QuickLoginOpen = true
	s.Classroom.QuickLoginPrompted = true
	s.Login.Error = ""
	s.EnsureLoginCaptcha()
}

// OpenClassroomQuickLogin 保留别名，打开就地快捷登录弹窗。
func (s *State) OpenClassroomQuickLogin() {
	s.OpenQuickLogin()
}

func (s *State) FetchClassroomOptions() {
	cs := &s.Classroom
	resetLoad(&cs.Buildings)
	resetLoad(&cs.Schedule)
	load(s, &cs.Options, 30*time.Second, s.Campus.ClassroomQueryOptions, func(result campus.ClassroomQueryOptions) {
		s.persistCache(model.KeyCacheClassroomOptions, result)
		cs.Area = 0
		cs.Week = 0
		week, _ := academic.TeachingWeekOn(s.Clock.Today)
		for i, option := range result.Weeks {
			if option.ID == week {
				cs.Week = i
				break
			}
		}
		if len(result.Areas) != 0 {
			s.fetchClassroomBuildings(0, true)
		}
	})
}

func (s *State) FetchClassroomBuildings(index int) {
	s.fetchClassroomBuildings(index, false)
}

func (s *State) fetchClassroomBuildings(index int, findPreferredCampus bool) {
	cs := &s.Classroom
	areas := cs.Options.Value.Areas
	if index < 0 || index >= len(areas) {
		return
	}
	cs.Area, cs.Building = index, 0
	resetLoad(&cs.Schedule)
	preferred := cs.Preferred
	selectedArea := index
	findBuilding := func(result campus.ClassroomQueryOptions) int {
		for i, building := range result.Buildings {
			if building.ID == preferred {
				return i
			}
		}
		return -1
	}
	load(s, &cs.Buildings, 30*time.Second, func(ctx context.Context) (campus.ClassroomQueryOptions, error) {
		first, err := s.Campus.ClassroomBuildings(ctx, areas[index].ID)
		if err != nil || !findPreferredCampus || preferred == "" || findBuilding(first) >= 0 {
			return first, err
		}
		for i, area := range areas {
			if i == index || ctx.Err() != nil {
				continue
			}
			result, err := s.Campus.ClassroomBuildings(ctx, area.ID)
			if err == nil && findBuilding(result) >= 0 {
				selectedArea = i
				return result, nil
			}
		}
		return first, nil
	}, func(result campus.ClassroomQueryOptions) {
		cs.Area, cs.Building = selectedArea, max(0, findBuilding(result))
		s.persistCache(model.KeyCacheClassroomBuildings, classroomBuildingsCache{
			AreaID: areas[selectedArea].ID, Options: result,
		})
		if len(result.Buildings) != 0 {
			s.FetchClassroomWeek()
		}
	})
}

func (s *State) FetchClassroomWeek() {
	cs := &s.Classroom
	options := cs.Options.Value
	buildings := cs.Buildings.Value.Buildings
	if cs.Buildings.Busy || len(options.Areas) == 0 || len(options.Weeks) == 0 || len(buildings) == 0 {
		return
	}
	area, building, week := options.Areas[cs.Area].ID, buildings[cs.Building].ID, options.Weeks[cs.Week].ID
	load(s, &cs.Schedule, 90*time.Second, func(ctx context.Context) (campus.ClassroomWeekSchedule, error) {
		return s.Campus.ClassroomWeekSchedule(ctx, area, building, week)
	}, func(result campus.ClassroomWeekSchedule) {
		s.persistCache(model.KeyCacheClassroomSchedule, classroomScheduleCache{
			AreaID: area, BuildingID: building, Week: week, Schedule: result,
		})
	})
}

func (s *State) SaveClassroomBuilding() {
	buildings := s.Classroom.Buildings.Value.Buildings
	if s.Classroom.Buildings.Busy || len(buildings) == 0 {
		return
	}
	id := buildings[s.Classroom.Building].ID
	if !s.DisableIO {
		if _, err := s.Writer.Apply(store.Patch{Set: map[string]string{model.KeyClassroomDefaultBuilding: id}}); err != nil {
			s.Toast("保存默认教学楼失败：" + err.Error())
			return
		}
	}
	s.Classroom.Preferred = id
	s.Toast("已设为默认教学楼")
}

type EvaluationState struct {
	Tasks                   LoadState[[]campus.EvaluationTask]
	Form                    LoadState[campus.EvaluationForm]
	Result                  LoadState[campus.EvaluationResultTable]
	Submission              LoadState[int]
	Selected                map[string]bool
	Settings                campus.EvaluationSettings
	ResultOpen, ConfirmOpen bool
	ShowCompleted           bool
	StopRequested           atomic.Bool
	Rating                  int
	Comment                 string
	Progress                string
	Message                 string
}

func (s *State) FetchEvaluations() {
	load(s, &s.Evaluation.Tasks, 30*time.Second, s.Campus.EvaluationTasks, func(tasks []campus.EvaluationTask) {
		s.persistCache(model.KeyCacheEvaluationTasks, tasks)
	})
}

func (s *State) FetchEvaluationForm(task campus.EvaluationTask) {
	s.fetchEvaluationForm(task, false)
}

func (s *State) PrepareQuickEvaluations() {
	es := &s.Evaluation
	if es.Tasks.Busy || es.Form.Busy || es.Submission.Busy {
		return
	}
	if len(s.SelectedEvaluations()) == 0 {
		es.Selected = make(map[string]bool)
		for _, task := range es.Tasks.Value {
			if task.Pending && task.URL != "" {
				es.Selected[task.Key] = true
			}
		}
	}
	if tasks := s.SelectedEvaluations(); len(tasks) > 0 {
		s.fetchEvaluationForm(tasks[0], true)
	}
}

func (s *State) fetchEvaluationForm(task campus.EvaluationTask, quick bool) {
	es := &s.Evaluation
	load(s, &es.Form, 30*time.Second, func(ctx context.Context) (campus.EvaluationForm, error) {
		return s.Campus.EvaluationForm(ctx, task.URL)
	}, func(form campus.EvaluationForm) {
		es.Settings = campus.EvaluationSettings{
			Ratings: make([]int, len(form.Groups)), Comments: make([]string, len(form.Comments)),
		}
		for i := range es.Settings.Ratings {
			es.Settings.Ratings[i] = -1
		}
		if es.Selected == nil {
			es.Selected = make(map[string]bool)
		}
		es.Selected[task.Key] = true
		es.Comment, es.Message = "", ""
		es.Rating = 0
		if quick {
			settings, err := campus.QuickEvaluationSettings(form)
			if err != nil {
				es.Message = err.Error()
				return
			}
			es.Settings = settings
			s.ConfirmEvaluations()
		}
	})
}

func (s *State) OpenEvaluationResult(task campus.EvaluationTask) {
	s.Evaluation.ResultOpen = true
	load(s, &s.Evaluation.Result, 30*time.Second, func(ctx context.Context) (campus.EvaluationResultTable, error) {
		return s.Campus.EvaluationResult(ctx, task.ResultURL)
	}, nil)
}

func (s *State) SelectedEvaluations() []campus.EvaluationTask {
	var tasks []campus.EvaluationTask
	for _, task := range s.Evaluation.Tasks.Value {
		if task.Pending && task.URL != "" && s.Evaluation.Selected[task.Key] {
			tasks = append(tasks, task)
		}
	}
	return tasks
}

func (s *State) ConfirmEvaluations() {
	es := &s.Evaluation
	es.Message = ""
	if !es.Form.Ready || len(s.SelectedEvaluations()) == 0 {
		es.Message = "请选择待评任务并加载问卷模板"
		return
	}
	if _, err := campus.BuildEvaluationBody(es.Form.Value, es.Settings); err != nil {
		es.Message = err.Error()
		return
	}
	es.ConfirmOpen = true
}

func (s *State) SubmitEvaluations() {
	es := &s.Evaluation
	if !es.ConfirmOpen || es.Submission.Busy {
		return
	}
	es.ConfirmOpen = false
	es.StopRequested.Store(false)
	tasks, form := s.SelectedEvaluations(), es.Form.Value
	settings := campus.EvaluationSettings{
		Ratings: append([]int(nil), es.Settings.Ratings...), Comments: append([]string(nil), es.Settings.Comments...),
	}
	es.Progress = "正在核验任务与问卷"
	load(s, &es.Submission, 5*time.Minute, func(ctx context.Context) (int, error) {
		count, err := s.Campus.SubmitEvaluationBatch(ctx, tasks, form, settings, func(task campus.EvaluationTask, stage string) {
			s.Dispatch(func() {
				if ctx.Err() == nil {
					es.Progress = task.Course + " · " + task.Teacher + " · " + stage
				}
			})
		}, func() bool {
			return es.StopRequested.Load()
		})
		if err != nil {
			err = fmt.Errorf("已完成 %d 项，请刷新任务核对：%w", count, err)
		}
		return count, err
	}, func(count int) {
		es.Selected = nil
		es.StopRequested.Store(false)
		es.Progress = fmt.Sprintf("已完成 %d 项评教", count)
		s.FetchEvaluations()
	})
}

// StopEvaluations 请求在处理完当前课程后停止批量评教。
func (s *State) StopEvaluations() {
	if !s.Evaluation.Submission.Busy {
		return
	}
	s.Evaluation.StopRequested.Store(true)
	s.Evaluation.Progress = "将在当前课程处理完成后停止"
}

type ProcessState struct {
	Data                 academic.TeachingProcessData
	Error                string
	Semester, Campus     int
	ClassName, Filter    string
	GuessedClass         string
	GuessedCampus        string
	GuessConfirmed       bool
	ShowSame, ShowLegend bool
	ShowAllClasses       bool
	ShowRawTable         bool
	RawScroll            ui.ScrollState
	PickerOpen           bool
}

type ResourceState struct {
	Catalog        academic.ResourceCatalog
	Error          string
	Category, Page int
	Keyword        string
	DetailOpen     bool
	Selected       academic.ResourceItem
}

func (s *State) initOfflinePages() {
	data, err := academic.LoadTeachingProcess()
	s.Process.Data = data
	if err != nil {
		s.Process.Error = err.Error()
	}
	for i, semester := range data.Semesters {
		if _, ok := academic.ProcessWeekIndexOn(semester.Weeks, s.Clock.Today); ok {
			s.Process.Semester = i
			break
		}
	}
	s.MatchProcessClass()
	catalog, err := academic.LoadResources()
	s.Resources.Catalog = catalog
	if err != nil {
		s.Resources.Error = err.Error()
	}
}

func (s *State) MatchProcessClass() {
	p := &s.Process
	if len(p.Data.Semesters) == 0 {
		return
	}
	p.Campus, p.ClassName, p.Filter = 0, "", ""
	p.GuessedClass, p.GuessedCampus, p.GuessConfirmed = "", "", false
	semester := p.Data.Semesters[p.Semester]
	if s.restoreProcessClass(semester) {
		return
	}
	// A guest may browse and pin a class but must not inherit a previous profile as a suggestion.
	if !s.Snapshot.CanSuggestProcessClass() {
		return
	}
	profile := s.Snapshot.Profile()
	match, ok := academic.PickBestClass(&profile, academic.SemesterClassCandidates(semester))
	if !ok || !match.Confident {
		return
	}
	for i, campus := range semester.Campuses {
		if campus.Name == match.Campus {
			p.Campus, p.ClassName = i, match.Name
			p.GuessedClass, p.GuessedCampus = match.Name, match.Campus
			break
		}
	}
}

// PreviewProcessClass switches the public detail view without changing the saved class.
func (s *State) PreviewProcessClass(name string) {
	p := &s.Process
	p.ClassName, p.GuessConfirmed = name, false
	p.GuessedClass, p.GuessedCampus = "", ""
}

// SetProcessClass 记录「我的班级」并持久化（与 Web 同键同格式）；空名称清除记录。
func (s *State) SetProcessClass(name string) {
	p := &s.Process
	key := s.Snapshot.ProcessClassChoiceKey()
	if key == "" {
		return
	}
	p.ClassName, p.GuessConfirmed = name, name != ""
	if s.DisableIO {
		return
	}
	if name == "" {
		_, _ = s.Writer.Apply(store.Patch{Delete: []string{key}})
		return
	}
	campusName := ""
	if p.Semester >= 0 && p.Semester < len(p.Data.Semesters) {
		semester := p.Data.Semesters[p.Semester]
		if p.Campus >= 0 && p.Campus < len(semester.Campuses) {
			campusName = semester.Campuses[p.Campus].Name
		}
	}
	raw, err := json.Marshal(map[string]string{"name": name, "campus": campusName})
	if err != nil {
		return
	}
	_, _ = s.Writer.Apply(store.Patch{Set: map[string]string{key: string(raw)}})
}

// restoreProcessClass 优先恢复用户持久化过的班级选择，找不到才回退学籍推测。
func (s *State) restoreProcessClass(semester academic.ProcessSemester) bool {
	key := s.Snapshot.ProcessClassChoiceKey()
	if key == "" {
		return false
	}
	raw, ok := s.Snapshot.Get(key)
	if !s.DisableIO {
		if fresh, found, err := s.Writer.ReadKey(key); err == nil {
			raw, ok = fresh, found
		}
	}
	if !ok || raw == "" {
		return false
	}
	var saved struct {
		Name   string `json:"name"`
		Campus string `json:"campus"`
	}
	if json.Unmarshal([]byte(raw), &saved) != nil || saved.Name == "" {
		return false
	}
	found := -1
	for i, camp := range semester.Campuses {
		if saved.Campus != "" && camp.Name != saved.Campus {
			continue
		}
		for _, cls := range camp.Classes {
			if cls.Name != saved.Name {
				continue
			}
			if found >= 0 {
				return false
			}
			found = i
		}
	}
	if found < 0 {
		return false
	}
	s.Process.Campus, s.Process.ClassName, s.Process.GuessConfirmed = found, saved.Name, true
	return true
}

type CatalogSearchState struct {
	Mode, KeywordType int
	Keyword           string
	Results           LoadState[campus.CourseSearchResult]
	Selected          *campus.CourseSearchItem
	DetailOpen        bool
}

func (s *State) SearchCourses() {
	draft := &s.CourseSearch
	keyword := strings.TrimSpace(draft.Keyword)
	if keyword == "" {
		draft.Results.Error = "请输入课程名称或课程号"
		return
	}
	kind := campus.CourseKeywordName
	keywordType := draft.KeywordType
	if keywordType == 1 {
		kind = campus.CourseKeywordID
	}
	load(s, &draft.Results, 30*time.Second, func(ctx context.Context) (campus.CourseSearchResult, error) {
		return s.Campus.SearchCourses(ctx, keyword, kind)
	}, func(result campus.CourseSearchResult) {
		s.persistCache(model.KeyCacheCourseSearch, courseSearchCache{
			Keyword: keyword, KeywordType: keywordType, Result: result,
		})
	})
}

func (s *State) FetchSkillTests() {
	load(s, &s.SkillTests, 30*time.Second, s.Campus.SkillTestScores, func(scores campus.SkillTestScores) {
		s.persistCache(model.KeyCacheSkillTests, scores)
	})
}

type FeedbackState struct {
	Open               bool
	Draft              feedback.Payload
	Receipt            LoadState[feedback.Receipt]
	AccompanyingFields string
}

// ResetFeedback 清空提交回执，回到可再次填写的状态。
func (s *State) ResetFeedback() {
	resetLoad(&s.Feedback.Receipt)
	s.Feedback.Draft = feedback.Payload{Anonymous: true}
	s.Feedback.AccompanyingFields = ""
}

func (s *State) SubmitFeedback() {
	draft := s.Feedback.Draft
	if draft.Anonymous {
		// 匿名只隐藏姓名；联系方式是用户主动填写的可选回联方式，保留。
		draft.Signature = ""
	}
	if s.Feedback.Receipt.Busy {
		return
	}
	if err := feedback.ValidatePayload(draft); err != nil {
		s.Feedback.Receipt.Error = err.Error()
		return
	}
	load(s, &s.Feedback.Receipt, 30*time.Second, func(ctx context.Context) (feedback.Receipt, error) {
		return s.FeedbackClient.Submit(ctx, draft)
	}, func(feedback.Receipt) {
		s.Feedback.AccompanyingFields = draft.AccompanyingFields()
		s.Feedback.Draft = feedback.Payload{Anonymous: true}
	})
}

const keyIgnoredUpdateVersion = "desktop.ignored_update_version"

func (s *State) CheckUpdate() {
	s.checkUpdate(false)
}

func (s *State) checkUpdate(auto bool) {
	if !auto && s.IgnoredUpdateVersion != "" {
		s.IgnoredUpdateVersion = ""
		if !s.DisableIO {
			_, _ = s.Writer.Apply(store.Patch{Delete: []string{keyIgnoredUpdateVersion}})
		}
	}
	load(s, &s.Update, 30*time.Second, func(ctx context.Context) (update.CheckResult, error) {
		return s.UpdateClient.CheckUpdate(ctx, AppVersion)
	}, func(res update.CheckResult) {
		s.UpdateCheckedAt = time.Now().UnixMilli()
		if !s.DisableIO {
			_, _ = s.Writer.Apply(store.Patch{Set: map[string]string{
				model.KeyUpdateCheckedAt: strconv.FormatInt(s.UpdateCheckedAt, 10),
			}})
		}
		if res.HasUpdate && res.Release != nil {
			if !auto || res.Release.Version != s.IgnoredUpdateVersion {
				s.UpdateDialogOpen = true
			}
		}
	})
}

// IgnoreUpdateVersion 忽略指定版本的新版本全局弹窗提醒，直到有更高版本或手动重新检测。
func (s *State) IgnoreUpdateVersion(ver string) {
	ver = strings.TrimSpace(ver)
	s.UpdateDialogOpen = false
	if ver == "" {
		return
	}
	s.IgnoredUpdateVersion = ver
	if !s.DisableIO {
		_, _ = s.Writer.Apply(store.Patch{Set: map[string]string{
			keyIgnoredUpdateVersion: ver,
		}})
	}
	s.Toast("已忽略版本 " + ver + "，手动检测更新后可恢复提醒")
}

// FetchNoticesWeek 按教学周现拉公告并写入共享的周次缓存。
func (s *State) FetchNoticesWeek(week int) {
	if week <= 0 || s.Portal.NoticeWeekBusy || s.DisableIO {
		return
	}
	s.Portal.NoticeWeekBusy = true
	s.Portal.NoticeWeekError = ""
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		list, err := s.Campus.NoticesForWeek(ctx, week)
		s.Dispatch(func() {
			s.Portal.NoticeWeekBusy = false
			if err != nil {
				if errors.Is(err, campus.ErrSessionExpired) {
					s.Portal.NoticeWeekError = "教务会话已过期，请重新登录"
				} else {
					s.Portal.NoticeWeekError = err.Error()
				}
				return
			}
			s.persistNoticesWeek(week, list)
			s.ReloadSnapshot()
		})
	}()
}

func (s *State) persistNoticesWeek(week int, list []campus.Notice) {
	existing := map[string][]campus.Notice{}
	if raw, ok, err := s.Writer.ReadKey(model.KeyNoticeWeeks); err == nil && ok && raw != "" {
		_ = json.Unmarshal([]byte(raw), &existing)
	}
	existing[strconv.Itoa(week)] = list
	encoded, err := json.Marshal(existing)
	if err != nil {
		return
	}
	_, _ = s.Writer.Apply(store.Patch{Set: map[string]string{model.KeyNoticeWeeks: string(encoded)}})
}

// FetchPortalDownloads 拉取门户「资料下载」聚合栏目并按子栏目分组。
func (s *State) FetchPortalDownloads() {
	load(s, &s.Portal.Downloads, 30*time.Second, func(ctx context.Context) ([]campus.PortalDownloadGroup, error) {
		return campus.FetchPortalDownloads(s.Campus.PortalContext(ctx), s.Config.EffectiveAcademicBase())
	}, func(groups []campus.PortalDownloadGroup) {
		if s.portalCache == nil {
			s.portalCache = &portalCache{}
		}
		s.portalCache.Downloads = groups
		s.persistCache(model.KeyCachePortal, s.portalCache)
	})
}

// FetchProfilePhoto 拉取并解码学籍照片（需要有效会话）。
func (s *State) FetchProfilePhoto() {
	profile := s.Snapshot.Profile()
	url := profile.PhotoURL
	if url == "" {
		return
	}
	if s.ProfilePhotoURL == url && (s.ProfilePhoto.Ready || s.ProfilePhoto.Busy) {
		return
	}
	s.ProfilePhotoURL = url
	load(s, &s.ProfilePhoto, 30*time.Second, func(ctx context.Context) ([]byte, error) {
		return s.Campus.StudentPhoto(ctx, url)
	}, func(raw []byte) {
		bitmap, err := ui.DecodeBitmap(raw)
		if err != nil {
			s.ProfilePhoto.Error = "学籍照片解码失败：" + err.Error()
			return
		}
		s.ProfileBitmap = bitmap
	})
}

// CLIInfo 是设置页「命令行模式」卡片展示的本地状态。
type CLIInfo struct {
	Path           string
	Installed      bool
	LoggedIn       bool
	HasData        bool
	Account        string
	Scores         int
	Exams          int
	TimetableCell  int
	LastSyncError  string
	SkillSavedPath string
	Loaded         bool
}

// RefreshCLIStatus 探测随安装包分发的 BetterHRBUSTCLI 与共享缓存状态。
func (s *State) RefreshCLIStatus() {
	info := CLIInfo{
		LoggedIn:       s.Snapshot.LoggedIn(),
		Account:        s.Snapshot.Account(),
		SkillSavedPath: s.CLI.SkillSavedPath,
	}
	info.Scores = len(s.Snapshot.Scores())
	info.Exams = len(s.Snapshot.Exams())
	info.TimetableCell = len(academic.NormalizeTimetable(s.Snapshot.Timetable(false)).Cells)
	info.HasData = info.Scores > 0 || info.Exams > 0 || info.TimetableCell > 0
	info.LastSyncError = s.Snapshot.SyncMeta().LastError
	if exe, err := os.Executable(); err == nil {
		dir := filepath.Dir(exe)
		for _, name := range []string{"BetterHRBUSTCLI.exe", "BetterHRBUSTCLI", "betterhrbust-cli"} {
			candidate := filepath.Join(dir, name)
			if stat, err := os.Stat(candidate); err == nil && !stat.IsDir() {
				info.Path = candidate
				break
			}
		}
	}
	if info.Path == "" {
		for _, name := range []string{"BetterHRBUSTCLI", "betterhrbust-cli"} {
			if path, err := exec.LookPath(name); err == nil {
				info.Path = path
				break
			}
		}
	}
	info.Installed = info.Path != ""
	info.Loaded = true
	s.CLI = info
}

// DownloadCLISkill 将 BetterHRBUSTCLI 的 SKILL.md 一键保存到用户的下载目录。
func (s *State) DownloadCLISkill() {
	home, err := os.UserHomeDir()
	if err != nil || strings.TrimSpace(home) == "" {
		s.Toast("无法定位用户下载目录")
		return
	}
	downloadsDir := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(downloadsDir, 0o755); err != nil {
		s.Toast("创建下载目录失败：" + err.Error())
		return
	}
	target := filepath.Join(downloadsDir, "BetterHRBUST-SKILL.md")
	if err := os.WriteFile(target, assets.CLISkillDoc(), 0o644); err != nil {
		s.Toast("保存 SKILL 失败：" + err.Error())
		return
	}
	s.CLI.SkillSavedPath = target
	s.Toast("已保存 SKILL 到下载目录：" + target)
}

// MaybeAutoCheckUpdate 启动时自动静默检查一次更新（不可关闭；已忽略版本不弹窗）。
func (s *State) MaybeAutoCheckUpdate() {
	if s.DisableIO {
		return
	}
	s.checkUpdate(true)
}

func (s *State) SearchPortal() {
	keyword := strings.TrimSpace(s.Portal.Keyword)
	if keyword == "" {
		s.Portal.Search.Error = "请输入搜索关键词"
		return
	}
	base := s.Config.EffectiveAcademicBase()
	load(s, &s.Portal.Search, 30*time.Second, func(ctx context.Context) ([]campus.PortalArticleItem, error) {
		return campus.SearchPortal(s.Campus.PortalContext(ctx), base, keyword, "")
	}, nil)
}

func (s *State) OpenPortalPage(page campus.PortalPage) {
	base := s.Config.EffectiveAcademicBase()
	s.Portal.ActiveArticle = nil
	s.Portal.ActiveURL = campus.HomepageBaseFromAcademic(base) + "info.do?columnId=" + strconv.Itoa(page.ColumnID)
	s.Portal.DetailOpen = true
	s.Portal.DetailLoading, s.Portal.DetailError = true, ""
	s.Portal.DetailStale = false
	if page.Key == "majors" {
		// 门户 majors 栏目正文只有整表图片，三端统一用本地转录表格，不发网络请求。
		s.Portal.ActiveArticle = &campus.PortalArticleDetail{
			Title: campus.Majors2025Title,
			Meta:  "转录自教务处门户 2025-06-29 发布的专业设置整表",
			Table: "majors",
		}
		s.Portal.DetailLoading = false
		return
	}
	cacheKey := "column:" + strconv.Itoa(page.ColumnID)
	if cached, ok := s.portalArticleCache(cacheKey); ok {
		s.Portal.ActiveArticle = &cached
		s.Portal.DetailStale = true
	}
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		result, err := campus.FetchPortalColumnPage(s.Campus.PortalContext(ctx), base, strconv.Itoa(page.ColumnID))
		s.Dispatch(func() {
			s.Portal.DetailLoading = false
			if err != nil {
				s.Portal.DetailError = err.Error()
			} else if result.Article == nil {
				s.Portal.DetailError = "此栏目请在浏览器查看"
			} else {
				s.Portal.ActiveArticle = result.Article
				s.Portal.DetailStale = false
				s.persistPortalArticle(cacheKey, *result.Article)
			}
		})
	})
}
