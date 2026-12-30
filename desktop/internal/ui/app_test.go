package ui

import (
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/core/update"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func mustJSON(t *testing.T, v any) string {
	t.Helper()
	b, err := json.Marshal(v)
	if err != nil {
		t.Fatalf("marshal fixture: %v", err)
	}
	return string(b)
}

func newFixtureState(t *testing.T, reduceMotion bool) *app.State {
	t.Helper()
	return newFixture(t, reduceMotion, false)
}

func newFixture(t *testing.T, reduceMotion, persistent bool) *app.State {
	t.Helper()
	pairs := map[string]string{
		model.KeySessionFlag: "true",
		model.KeySavedNumber: "2023010101",
		model.KeyProfile: mustJSON(t, model.Profile{
			StudentNumber: "2023010101",
			RealName:      "张同学",
			College:       "计算机科学与技术学院",
			Major:         "计算机科学与技术",
			Grade:         "2023",
			ClassName:     "计科23-1班",
			StudentType:   "本科生",
			Status:        "在籍",
			IDCard:        "230102200501011234",
			Phone:         "13812345678",
			Email:         "zhangsan@hrbust.edu.cn",
			Address:       "黑龙江省哈尔滨市南岗区学府路52号",
		}),
		model.KeyTimetableCombine: mustJSON(t, model.Timetable{
			Cells: []model.TimetableCell{
				{
					ID:           "c-1",
					CourseID:     "CS101",
					Day:          1,
					SectionIndex: 1,
					CourseName:   "操作系统原理",
					Location:     "西区一号楼302",
					Teacher:      "李教授",
					Weeks:        "1-16周",
					HoursType:    "理论课",
				},
				{
					ID:           "c-2",
					CourseID:     "CS102",
					Day:          1,
					SectionIndex: 1,
					CourseName:   "编译原理实验",
					Location:     "实验楼204",
					Teacher:      "王老师",
					Weeks:        "10-16周",
					HoursType:    "实验课",
				},
				{
					ID:           "c-3",
					CourseID:     "CS201",
					Day:          3,
					SectionIndex: 3,
					CourseName:   "计算机网络",
					Location:     "西区二号楼105",
					Teacher:      "赵教授",
					Weeks:        "1-16周",
				},
			},
			Unarranged: []model.UnarrangedCourse{
				{CourseName: "专业认识实习", Teacher: "陈老师", Weeks: "第17周"},
			},
		}),
		model.KeyTimetableBase: mustJSON(t, model.Timetable{
			Cells: []model.TimetableCell{
				{
					ID:           "b-1",
					CourseID:     "CS101",
					Day:          1,
					SectionIndex: 1,
					CourseName:   "操作系统原理",
					Location:     "西区一号楼302",
					Teacher:      "李教授",
					Weeks:        "1-16周",
				},
				{
					ID:           "b-2",
					CourseID:     "CS101",
					Day:          1,
					SectionIndex: 2,
					CourseName:   "操作系统原理",
					Location:     "西区一号楼302",
					Teacher:      "李教授",
					Weeks:        "1-16周",
				},
			},
		}),
		model.KeyScores: mustJSON(t, []model.ScoreRecord{
			{Year: "2024", Term: "秋", CourseID: "MATH01", CourseName: "高等数学A", Score: "93", Credit: 5, Property: "必修", Passed: true},
			{Year: "2025", Term: "春", CourseID: "CS101", CourseName: "数据结构", Score: "86", Credit: 4, Property: "必修", Passed: true},
			{Year: "2025", Term: "秋", CourseID: "ENG01", CourseName: "大学英语", Score: "74", Credit: 2, Property: "限选", Passed: true},
			{Year: "2025", Term: "秋", CourseID: "CS109", CourseName: "离散数学", Score: "54", Credit: 3, Property: "必修", Passed: false},
		}),
		model.KeyExams: mustJSON(t, []model.ExamRecord{
			{CourseID: "CS101", CourseName: "操作系统原理", Time: "2026-10-15 09:00-11:00", Location: "西区一号楼101", Property: "必修"},
		}),
		model.KeyPlan: mustJSON(t, model.Plan{
			Groups: []model.PlanGroup{
				{
					ID:              "g1",
					Name:            "专业核心必修",
					Property:        "必修",
					RequiredCredits: 40,
					EarnedCredits:   9,
					Courses: []model.PlanCourse{
						{Code: "CS101", Name: "数据结构", Credit: 4},
						{Code: "CS201", Name: "操作系统原理", Credit: 4},
					},
				},
			},
		}),
		model.KeyCurrentCourses: mustJSON(t, []model.CurrentCourse{
			{CourseID: "CS101", CourseSeq: "01", CourseName: "操作系统原理", Teacher: "李教授", Credit: 4},
			{CourseID: "CS201", CourseSeq: "01", CourseName: "计算机网络", Teacher: "赵教授", Credit: 3.5},
		}),
		model.KeyNotices: mustJSON(t, []model.Notice{
			{Title: "关于国庆节调休停课的通知", Content: "请各位同学留意教学周安排。"},
		}),
		model.KeySyncMeta: mustJSON(t, model.SyncMeta{
			LastSyncDate: "2026-10-12",
		}),
	}

	dir := t.TempDir()
	if persistent {
		if _, err := store.NewWriter(dir).Apply(store.Patch{Set: pairs}); err != nil {
			t.Fatal(err)
		}
	}
	snap := model.NewFromPairs(dir, pairs)
	clk := query.Clock{
		Today:       academic.Date{Year: 2026, Month: 10, Day: 12}, // Monday
		MinuteOfDay: 8 * 60,
	}
	return app.New(app.Options{
		DataDir:      dir,
		ConfigPath:   filepath.Join(dir, "config.json"),
		Snapshot:     snap,
		Clock:        &clk,
		ReduceMotion: reduceMotion,
		DisableIO:    !persistent,
		RunAsync:     func(run func()) { run() },
	})
}

func TestShellNavigationAndSidebarCollapse(t *testing.T) {
	s := newFixtureState(t, true)
	tt := ui.NewTester(BuildView(s), 1280, 820)

	// 默认落在概览页（验证拆分后的独立总 GPA 卡、培养方案学分卡、学期进度与学业口径核对卡）
	if !tt.HasText("今日课程焦点") || !tt.HasText("总 GPA（五分制）") || !tt.HasText("培养方案学分") || !tt.HasText("学期进度") || !tt.HasText("学业口径核对") {
		t.Fatalf("expected dashboard bento cards on initial load, got %v", tt.Texts())
	}

	// 折叠侧栏
	if !s.SidebarExpanded {
		t.Fatalf("expected sidebar initially expanded")
	}
	if err := tt.Click("折叠导航栏"); err != nil {
		t.Fatalf("click collapse sidebar: %v", err)
	}
	if s.SidebarExpanded {
		t.Fatalf("expected sidebar to collapse")
	}
	if err := tt.Click("展开导航栏"); err != nil {
		t.Fatalf("click expand sidebar: %v", err)
	}
	if !s.SidebarExpanded {
		t.Fatalf("expected sidebar to expand again")
	}

	// 依次切换核心页面，确认无重复 key / panic 且渲染预期内容
	routes := []struct {
		nav  string
		want string
	}{
		{"timetable", "课程表"},
		{"academic", "学业中心"},
		{"plan", "培养方案"},
		{"courses", "我的课程名录"},
		{"portal", "教务门户"},
		{"notices", "教学公告与校历"},
		{"profile", "学籍档案"},
		{"settings", "外观与主题"},
	}
	for _, tc := range routes {
		s.Navigate(tc.nav)
		tt.Frame()
		if !tt.HasText(tc.want) {
			t.Fatalf("route %s missing expected text %q", tc.nav, tc.want)
		}
	}

	// 窄窗降级为底部导航栏
	tt.SetSize(480, 740)
	tt.Frame()
	tt.Advance(200 * time.Millisecond)
}

func TestLoginFormAndStateTransitions(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("login")
	tt := ui.NewTester(BuildView(s), 1100, 760)

	if !tt.HasText("连接选项") || !tt.HasText("登录并同步") || !tt.HasText("离线浏览缓存") {
		t.Fatalf("login screen did not render expected elements")
	}

	// 密码显隐切换
	if s.Login.ShowPassword {
		t.Fatalf("password should be hidden by default")
	}
	if err := tt.Click("显示密码"); err != nil {
		t.Fatalf("click show password: %v", err)
	}
	if !s.Login.ShowPassword {
		t.Fatalf("expected ShowPassword to toggle true")
	}

	// 展开备用教务地址面板
	if err := tt.Click("连接选项"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if err := tt.Click("自定义地址"); err != nil {
		t.Fatalf("click advanced toggle: %v", err)
	}
	if !s.Login.ShowAdvanced || !tt.HasText("恢复官方地址") || tt.HasText("教务账号") {
		t.Fatalf("expected advanced academic URL panel to open")
	}

	// 表单缺验证码提交给出清晰校验提示
	if err := tt.Click("恢复官方地址"); err != nil {
		t.Fatal(err)
	}
	s.Login.Username = "2023010101"
	s.Login.Password = "secret"
	s.Login.Captcha = ""
	tt.Frame()
	if s.LoginCanSubmit() {
		t.Fatal("missing captcha must leave submit disabled")
	}
	// Guard the real action too, e.g. if Enter reaches it.
	s.SubmitLogin()
	tt.Frame()
	if !strings.Contains(s.Login.Error, "验证码") {
		t.Fatalf("expected validation error about captcha, got %q", s.Login.Error)
	}

	// 离线浏览缓存跳转回概览
	if err := tt.Click("离线浏览缓存"); err != nil {
		t.Fatalf("click offline browse: %v", err)
	}
	if s.NavID != "dashboard" || !tt.HasText("今日课程焦点") {
		t.Fatalf("expected offline browse to navigate back to dashboard")
	}
}

func TestTimetableGridAgendaAndDetailDialog(t *testing.T) {
	s := newFixtureState(t, true)
	s.Timetable.Week = 5
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 1280, 820)

	if !tt.HasText("操作系统原理") || !tt.HasText("未安排上课时间的课程（1 门）") {
		t.Fatalf("expected timetable courses and unarranged section")
	}

	// 切换小节模式（验证跨行合并与 12 行渲染）
	if err := tt.Click("小节 (12)"); err != nil {
		t.Fatalf("click base mode: %v", err)
	}
	if !s.Timetable.BaseMode {
		t.Fatalf("expected BaseMode = true")
	}

	// 切换仅看本周筛选（第 5 周时 10-16 周的编译原理实验应被过滤）
	s.Timetable.BaseMode = false
	tt.Frame()
	if err := tt.Click("仅看本周"); err != nil {
		t.Fatalf("click active only: %v", err)
	}
	if !s.Timetable.ActiveOnly {
		t.Fatalf("expected ActiveOnly = true")
	}
	if tt.HasText("编译原理实验") {
		t.Fatalf("expected non-active week course to be hidden when ActiveOnly=true")
	}

	// 切换当日日程并点击打开课程详情弹窗
	if err := tt.Click("当日日程"); err != nil {
		t.Fatalf("click agenda mode: %v", err)
	}
	s.Timetable.SelectedDay = 1
	tt.Frame()
	if !tt.HasText("操作系统原理") {
		t.Fatalf("expected Monday agenda course")
	}
	if err := tt.Click("操作系统原理"); err != nil {
		t.Fatalf("click course block: %v", err)
	}
	if !s.Timetable.DetailOpen || !tt.HasText("西区一号楼302") || !tt.HasText("4 学分") {
		t.Fatalf("expected course detail dialog with backfilled credit to open")
	}
	if err := tt.Click("知道了"); err != nil {
		t.Fatalf("close course detail dialog: %v", err)
	}
	if s.Timetable.DetailOpen {
		t.Fatalf("expected course detail dialog to close")
	}

	// 验证考试投影进对应教学周课表（2026-10-15 为第 7 周周四）
	s.Timetable.AgendaMode = false
	s.Timetable.Week = 7
	tt.Frame()
	if !tt.HasText("考试") || !tt.HasText("@西区一号楼101") {
		t.Fatalf("expected week-7 exam to project onto timetable grid")
	}
}

func TestAcademicHubScoresChartsExamsAndProfileMasking(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("academic")
	tt := ui.NewTester(BuildView(s), 1280, 820)

	if !tt.HasText("必修 GPA") || !tt.HasText("学位证资格") || !tt.HasText("推免资格自检") || !tt.HasText("学业风险预警") {
		t.Fatalf("expected scores metrics and 3 algorithm cards")
	}
	if !tt.HasText("各学期 GPA 走势") || !tt.HasText("分数段分布（去重后）") {
		t.Fatalf("expected charts cards to render")
	}

	// 考试日程已独立成页：点击侧栏入口后应切换到 /exams
	if err := tt.Click("考试日程"); err != nil {
		t.Fatalf("click exams nav: %v", err)
	}
	if s.NavID != "exams" || !tt.HasText("西区一号楼101") {
		t.Fatalf("expected standalone exams page to render exam records, nav=%s", s.NavID)
	}

	// 验证学籍档案敏感字段强制打码，原始明文绝不出现在视图中
	s.Navigate("profile")
	tt.Frame()
	joined := strings.Join(tt.Texts(), "\n")
	for _, secret := range []string{"230102200501011234", "13812345678", "zhangsan@hrbust.edu.cn", "学府路52号"} {
		if strings.Contains(joined, secret) {
			t.Fatalf("sensitive raw profile field leaked to UI: %s", secret)
		}
	}
	if !strings.Contains(joined, "显示完整信息") {
		t.Fatalf("expected privacy reveal toggle in profile view")
	}
}

func TestAIProposalsFollowTheirMessages(t *testing.T) {
	s := newFixtureState(t, true)
	rec := s.ActiveAISession()
	rec.Messages = []app.ChatMessage{
		{ID: "u-1", Role: "user", Content: "第一问"},
		{ID: "a-1", Role: "assistant", Content: "第一答"},
		{ID: "u-2", Role: "user", Content: "第二问"},
		{ID: "a-2", Role: "assistant", Content: "第二答"},
	}
	rec.Proposals = []app.AIProposal{
		{MessageID: "a-1", Proposal: query.TimetableProposal{ID: "p-1", Title: "第一份调课提案", Status: "pending"}},
		{MessageID: "a-2", Proposal: query.TimetableProposal{ID: "p-2", Title: "第二份调课提案", Status: "pending"}},
	}
	s.AISheetOpen = true
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.Frame()

	joined := strings.Join(tt.Texts(), "\n")
	answer1 := strings.Index(joined, "第一答")
	proposal1 := strings.Index(joined, "第一份调课提案")
	answer2 := strings.Index(joined, "第二答")
	proposal2 := strings.Index(joined, "第二份调课提案")
	if answer1 < 0 || proposal1 < 0 || answer2 < 0 || proposal2 < 0 {
		t.Fatalf("expected messages and proposals to render, got:\n%s", joined)
	}
	if !(answer1 < proposal1 && proposal1 < answer2 && answer2 < proposal2) {
		t.Fatalf("proposals should follow their own assistant messages, got order answer1=%d proposal1=%d answer2=%d proposal2=%d", answer1, proposal1, answer2, proposal2)
	}
}

func TestAISideSheetDrawerAndReduceMotionConvergence(t *testing.T) {
	s := newFixtureState(t, true)
	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	// 点击侧边栏底部按钮打开 SideSheet AI 抽屉
	if err := tt.Click("打开 AI 学业助手"); err != nil {
		t.Fatalf("click open AI drawer: %v", err)
	}
	if !s.AISheetOpen {
		t.Fatalf("expected AISheetOpen = true")
	}
	if s.SidebarExpanded {
		t.Fatalf("expected sidebar to auto-collapse when AI drawer opens")
	}
	if !tt.HasText("BetterHRBUST") || !tt.HasText("配置 DeepSeek API Key") || !tt.HasText("学业进度") {
		t.Fatalf("expected Android-style AI header, setup banner, and waterfall suggestions, got: %v", tt.Texts())
	}

	// 模拟流式回复（docview.MarkdownStream）+ 推理过程折叠 + 只读工具状态
	s.AI.Streaming = true
	s.AI.StreamReasoning = "先调用 query_summary 获取今日课程与绩点。"
	s.AI.StreamContent = "### 今日学业汇总\n\n- 上午 08:10 **操作系统原理**"
	s.AI.StreamTools = []app.ToolCallStatus{
		{Name: "query_summary", Summary: "已返回：GPA 3.6", Done: true},
	}
	tt.Frame()
	if !tt.HasText("展开推理过程") || !tt.HasText("query_summary · 已返回：GPA 3.6") {
		t.Fatalf("expected reasoning toggle and tool chip in streaming AI drawer")
	}
	if err := tt.Click("展开推理过程"); err != nil {
		t.Fatalf("expand reasoning: %v", err)
	}
	if !s.AI.StreamShowReason || !tt.HasText("先调用 query_summary") {
		t.Fatalf("expected reasoning content visible after expanding")
	}

	// 关闭抽屉并验证 ReduceMotion 下动画完全收敛（FramePending == false）
	s.AI.Streaming = false
	if err := tt.Click("关闭 AI 抽屉"); err != nil {
		t.Fatalf("close AI drawer: %v", err)
	}
	if s.AISheetOpen {
		t.Fatalf("expected AISheetOpen = false")
	}
	// 切换浅/深色主题通过 AnimatedThemeScope 在 ReduceMotion 下应瞬时收敛
	s.SetThemeMode(app.ThemeModeDark)
	tt.Frame()
	s.SetThemeMode(app.ThemeModeLight)
	tt.Frame()
	tt.Advance(2 * time.Second)
	if tt.FramePending() {
		t.Fatalf("expected ReduceMotion animations to settle cleanly with FramePending() == false")
	}
}

func TestAISideSheetPushSpringEnterAndExit(t *testing.T) {
	s := newFixtureState(t, false)
	// 切到无常驻波浪进度条的页面，纯测 SideSheet 推挤开关弹簧的帧产生与收敛
	s.Navigate("profile")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	// 先让初始界面动效收敛
	tt.Advance(2 * time.Second)
	if tt.FramePending() {
		t.Fatalf("expected resting profile screen to have no pending frames")
	}

	// 打开 AI 侧边栏：宽窗推挤弹簧应产生连续帧并在 2s 内收敛
	if err := tt.Click("打开 AI 学业助手"); err != nil {
		t.Fatalf("click open AI drawer: %v", err)
	}
	if !s.AISheetOpen {
		t.Fatalf("expected AISheetOpen = true")
	}
	if !tt.FramePending() {
		t.Fatalf("expected spring enter animation frames to be pending on open")
	}
	tt.Advance(2 * time.Second)
	if tt.FramePending() {
		t.Fatalf("expected spring enter animation to settle")
	}

	// 关闭 AI 侧边栏：退场弹簧同样应产生连续帧并在 2s 内收敛卸载
	if err := tt.Click("关闭 AI 抽屉"); err != nil {
		t.Fatalf("click close AI drawer: %v", err)
	}
	if s.AISheetOpen {
		t.Fatalf("expected AISheetOpen = false")
	}
	if !tt.FramePending() {
		t.Fatalf("expected spring exit animation frames to be pending on close")
	}
	tt.Advance(2 * time.Second)
	if tt.FramePending() {
		t.Fatalf("expected spring exit animation to settle")
	}
}

func clickText(t *testing.T, tt *ui.Tester, label string) {
	t.Helper()
	if err := tt.Click(label); err != nil {
		t.Fatalf("click %q: %v", label, err)
	}
	tt.Advance(400 * time.Millisecond)
}

func setCampusTestServer(t *testing.T, s *app.State, srv *httptest.Server) {
	t.Helper()
	u, err := url.Parse(srv.URL)
	if err != nil {
		t.Fatal(err)
	}
	session := campus.OpenSession(s.DataDir, nil)
	session.SetCookies(u, []*http.Cookie{{Name: "JSESSIONID", Value: "tester", Path: "/academic"}})
	if err := session.Save(); err != nil {
		t.Fatal(err)
	}
	s.Campus = campus.NewService(s.DataDir, nil)
	if err := s.Campus.SetBaseURL(srv.URL); err != nil {
		t.Fatal(err)
	}
}

func TestClassroomsCascadeFilterDefaultAndGrid(t *testing.T) {
	s := newFixture(t, true, true)
	dayHTML, err := os.ReadFile(filepath.Join("..", "..", "..", "android", "app", "src", "test", "resources", "fixtures", "0043-classroom.week.html"))
	if err != nil {
		t.Fatal(err)
	}
	var queried atomic.Int32
	var reverseAreas atomic.Bool
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/teacher/teachresource/roomschedulequery.jsdo", func(w http.ResponseWriter, r *http.Request) {
		west, south := `<option value="1">西区</option>`, `<option value="2">南区</option>`
		areas := west + south
		if reverseAreas.Load() {
			areas = south + west
		}
		building := `<option value="584">西区一号楼</option>`
		if r.FormValue("aid") == "2" {
			building = `<option value="999">南区二号楼</option>`
		}
		_, _ = fmt.Fprint(w, `<form><select name="aid">`+areas+`</select><select name="buildingid">`+building+`</select>
<select name="whichweek"><option value="10">10</option></select></form>`)
	})
	mux.HandleFunc("/academic/teacher/teachresource/roomschedule_week.jsdo", func(w http.ResponseWriter, r *http.Request) {
		queried.Add(1)
		day := r.FormValue("week")
		replacement := map[string]string{"1": "周一", "2": "周二", "3": "周三", "4": "周四", "5": "周五", "6": "周六", "7": "周日"}[day]
		_, _ = fmt.Fprint(w, strings.Replace(string(dayHTML), "周一(11-02)", replacement+"(11-0"+day+")", 1))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()
	setCampusTestServer(t, s, srv)
	s.Navigate("classrooms")
	tt := ui.NewTester(BuildView(s), 1280, 920)
	for i := 0; i < 100 && !s.Classroom.Schedule.Ready; i++ {
		time.Sleep(10 * time.Millisecond)
		tt.Frame()
	}
	if got := queried.Load(); got != 7 || !s.Classroom.Schedule.Ready {
		t.Fatalf("classroom cascade should fetch seven days, got %d, %+v", got, s.Classroom.Schedule)
	}
	clickText(t, tt, "设为默认教学楼")
	if got, _, err := s.Writer.ReadKey(model.KeyClassroomDefaultBuilding); err != nil || got != "584" {
		t.Fatalf("default building = %q, err=%v", got, err)
	}
	reverseAreas.Store(true)
	clickText(t, tt, "加载校区和教学楼")
	if got := queried.Load(); got != 14 || s.Classroom.Area != 1 {
		t.Fatalf("preferred building in second campus was not restored: requests=%d, area=%d", got, s.Classroom.Area)
	}
	s.Classroom.Day, s.Classroom.MinSpan = 1, 12
	tt.Frame()
	if !tt.HasText("西") || !tt.HasText("教室占用矩阵") || !tt.HasText("默认楼") || !tt.HasText("仅看有空教室") {
		t.Fatal("classroom visual matrix, legend, or default building badge missing")
	}
	for _, room := range academic.SummarizeDayClassrooms(s.Classroom.Schedule.Value.Days[0].Rooms, 1, academic.ClassroomScheduleOptions{MinSpan: 12}) {
		if room.FreeSpan > 0 {
			clickText(t, tt, room.Name)
			if !s.Classroom.DetailOpen || !tt.HasText("整周占用") {
				t.Fatal("room details grid did not open")
			}
			if tt.HasText("●") || tt.HasText("○") {
				t.Fatal("room details grid should use colored visual blocks instead of text symbols")
			}
			return
		}
	}
	t.Fatal("classroom fixture has no free room")
}

func TestEvaluationTemplateGBKAndConfirmedSubmission(t *testing.T) {
	s := newFixtureState(t, true)
	var submitted atomic.Int32
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/eva/index/resultlist.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		row := `<td>未评价</td><td><a href="form.jsdo?id=42">评价</a></td>`
		if submitted.Load() > 0 {
			row = `<td>已评价</td><td><a href="../stat/resultstat_user.jsdo?id=42">查看结果</a></td>`
		}
		_, _ = fmt.Fprint(w, `<table class="infolist_tab"><tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr><tr><td>教师甲</td><td>课程甲</td>`+row+`</tr></table>`)
	})
	mux.HandleFunc("/academic/eva/index/form.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=GBK")
		_, _ = fmt.Fprint(w, `<form method="post" action="save.jsdo"><label><input type="radio" name="rating" value="4">A</label><label><input type="radio" name="rating" value="3">B</label><textarea name="comment"></textarea></form>`)
	})
	mux.HandleFunc("POST /academic/eva/index/save.jsdo", func(w http.ResponseWriter, r *http.Request) {
		if r.FormValue("rating") != "4" {
			t.Errorf("unexpected rating %q", r.FormValue("rating"))
		}
		submitted.Add(1)
		_, _ = fmt.Fprint(w, "ok")
	})
	mux.HandleFunc("/academic/eva/stat/resultstat_user.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprint(w, `<table class="infolist_tab"><tr><th>科目</th><th>评级</th></tr><tr><td>课程甲</td><td>已记录</td></tr></table>`)
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()
	setCampusTestServer(t, s, srv)
	s.Navigate("evaluation")
	tt := ui.NewTester(BuildView(s), 1280, 1000)
	clickText(t, tt, "刷新评教任务")
	clickText(t, tt, "加载问卷")
	if !s.Evaluation.Form.Ready || !tt.HasText("问卷模板") {
		t.Fatalf("form not ready: %+v", s.Evaluation.Form)
	}
	s.Evaluation.Rating = 1
	s.Evaluation.Comment = "🙂"
	tt.Frame()
	clickText(t, tt, "应用档位")
	clickText(t, tt, "应用评语")
	clickText(t, tt, "核对并提交评教")
	if s.Evaluation.ConfirmOpen || submitted.Load() != 0 || !strings.Contains(s.Evaluation.Message, "GBK") {
		t.Fatalf("invalid comment did not block confirmation: %q", s.Evaluation.Message)
	}
	s.Evaluation.Comment = "建议增加课程案例"
	tt.Frame()
	clickText(t, tt, "应用评语")
	clickText(t, tt, "核对并提交评教")
	if !s.Evaluation.ConfirmOpen || submitted.Load() != 0 {
		t.Fatal("evaluation submission escaped confirmation")
	}
	clickText(t, tt, "确认提交")
	if submitted.Load() != 1 || !tt.HasText("已完成 1 项评教") {
		t.Fatalf("expected one confirmed eval, got %d, %+v", submitted.Load(), s.Evaluation.Submission)
	}
	clickText(t, tt, "已评课程 (1)")
	clickText(t, tt, "查看评教结果")
	if !s.Evaluation.Result.Ready || !tt.HasText("已记录") {
		t.Fatalf("submitted evaluation table did not render: %+v", s.Evaluation.Result)
	}
}

func TestTeachingProcessTimelineAndResourcesDetails(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("process")
	p := &s.Process
	semester := p.Data.Semesters[p.Semester]
	p.ClassName = semester.Campuses[p.Campus].Classes[0].Name
	tt := ui.NewTester(BuildView(s), 1280, 1120)
	if !tt.HasText("本科教学进程") || !tt.HasText("第 1 周") || !tt.HasText("整学期阶段流时间轴") || !tt.HasText("彩色阶段图例与符号说明") {
		t.Fatal("teaching-process hero and colored stage timeline did not render")
	}
	clickText(t, tt, "显示同进程班级")
	if !p.ShowSame {
		t.Fatal("same-pattern filter did not toggle")
	}
	tt.Scroll(640, 900, 0, 700)
	tt.Advance(300 * time.Millisecond)
	if !tt.HasText("全表对照") || !tt.HasText("班级 / 周次") {
		t.Fatal("raw process table should be visible by default")
	}
	s.Navigate("resources")
	item := s.Resources.Catalog.Items[0]
	s.Resources.Keyword = item.Title
	tt.Frame()
	if !tt.HasText("查看原文") || !tt.HasText("打开教务处资料下载原站") {
		t.Fatal("resources view missing direct article link or official site link")
	}
	clickText(t, tt, item.Title)
	var opened string
	s.OpenExternalFn = func(raw string) error { opened = raw; return nil }
	clickText(t, tt, "浏览器打开正文")
	if opened != item.URL {
		t.Fatalf("opened %q, want %q", opened, item.URL)
	}
}

func TestTimetableOverridesAIProposalAndCalendarExport(t *testing.T) {
	s := newFixture(t, true, true)
	s.Navigate("timetable")
	var path string
	s.SaveFile = func(opts mygo.SaveDialogOptions) (string, error) {
		path = filepath.Join(s.DataDir, opts.DefaultPath)
		return path, nil
	}
	tt := ui.NewTester(BuildView(s), 1280, 950)
	clickText(t, tt, "新增自定义课程")
	s.TimetableEdit.Name = "图形实验课"
	s.TimetableEdit.Category = 1
	tt.Frame()
	if !s.TimetableEdit.Open {
		t.Fatal("manual editor did not open")
	}
	clickText(t, tt, "保存课表变更")
	if len(s.Snapshot.CustomCourses()) != 1 || !tt.HasText("图形实验课") {
		t.Fatal("manual experiment course not written or rendered")
	}

	clickText(t, tt, "导出所选周日历 (.ics)")
	raw, err := os.ReadFile(path)
	if err != nil || !strings.Contains(string(raw), "BEGIN:VCALENDAR\r\n") || !strings.Contains(string(raw), "图形实验课") {
		t.Fatalf("timetable export did not include course: path %q, %v", path, err)
	}
	clickText(t, tt, "管理课表覆写")
	clickText(t, tt, "删除自定义课程")
	if len(s.Snapshot.CustomCourses()) != 0 {
		t.Fatal("override deletion did not refresh snapshot")
	}
	clickText(t, tt, "关闭")

	s.AISheetOpen = true
	s.ActiveAISession().Proposals = []app.AIProposal{{
		Account: s.Snapshot.Account(),
		Proposal: query.TimetableProposal{
			ID: "tester-proposal", Title: "拟新增补课", Summary: "第 7 周周二第 1 大节", Type: "add_course", Status: "pending",
			Entries: []model.CustomCourseRecord{{ID: "manual-proposal", CourseName: "AI 提议补课", Week: 7, Day: 2, SlotPeriod: 1}},
		},
	}}
	tt.Frame()
	if !tt.HasText("拟新增补课") || len(s.Snapshot.CustomCourses()) != 0 {
		t.Fatal("proposal must render before any write")
	}
	clickText(t, tt, "确认应用")
	if len(s.Snapshot.CustomCourses()) != 1 || !tt.HasText("已应用到本地课表") {
		t.Fatal("confirmed AI proposal was not written")
	}
	clickText(t, tt, "关闭 AI 抽屉")
	s.Navigate("exams")
	tt.Frame()
	clickText(t, tt, "导出考试日历 (.ics)")
	raw, err = os.ReadFile(path)
	if err != nil || !strings.Contains(string(raw), "操作系统原理") {
		t.Fatalf("exam export missing its event: %v", err)
	}
}

func TestSettingsFeedbackAndUpdate(t *testing.T) {
	prevVersion := app.AppVersion
	app.AppVersion = "0.1.0-native"
	defer func() { app.AppVersion = prevVersion }()

	s := newFixtureState(t, true)
	mux := http.NewServeMux()
	mux.HandleFunc("POST /api/feedback", func(w http.ResponseWriter, r *http.Request) {
		var payload feedback.Payload
		if err := json.NewDecoder(r.Body).Decode(&payload); err != nil || !payload.Anonymous || payload.Contact != "" || payload.Signature != "" {
			t.Errorf("anonymous feedback included identifying info: %+v %v", payload, err)
		}
		_, _ = fmt.Fprint(w, `{"code":0,"data":{"id":"fb-ui-01","createdAt":"2026-12-02T10:00:00Z"}}`)
	})
	mux.HandleFunc("GET /releases/latest", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprint(w, `{"tag_name":"v2.2.0","name":"BetterHRBUST 2.2.0","body":"测试更新说明","html_url":"https://github.com/Glassous/BetterHRBUST/releases/tag/v2.2.0"}`)
	})
	server := httptest.NewServer(mux)
	defer server.Close()
	s.FeedbackClient = feedback.NewClient(server.URL)
	s.UpdateClient = update.NewClient(server.URL + "/releases/latest")
	s.Navigate("settings")
	tt := ui.NewTester(BuildView(s), 1280, 2000)
	clickText(t, tt, "检查更新")
	if !s.UpdateDialogOpen || !tt.HasText("测试更新说明") {
		t.Fatalf("expected global update dialog and release notes, got %+v", s.Update)
	}
	var dialogOpenedInApp, dialogOpenedInBrowser string
	s.OpenInAppFn = func(raw, _ string) error { dialogOpenedInApp = raw; return nil }
	s.OpenExternalFn = func(raw string) error { dialogOpenedInBrowser = raw; return nil }
	clickText(t, tt, "前往下载")
	if dialogOpenedInApp != "" || !strings.HasSuffix(dialogOpenedInBrowser, "/v2.2.0") {
		t.Fatalf("expected update dialog to open in system browser only, inApp=%q browser=%q", dialogOpenedInApp, dialogOpenedInBrowser)
	}
	s.OpenInAppFn = nil
	var opened string
	s.OpenExternalFn = func(raw string) error { opened = raw; return nil }
	clickText(t, tt, "浏览器打开下载页")
	if !strings.HasSuffix(opened, "/v2.2.0") {
		t.Fatalf("release URL %q", opened)
	}

	s.Feedback.Draft.Content = "建议增加自定义课表配色"
	s.Feedback.Draft.Signature = "原署名"
	clickText(t, tt, "意见反馈")
	if !tt.HasText("字符（至少 5 字符）") {
		t.Fatal("feedback counter missing")
	}
	tt.Scroll(710, 1060, 0, 900)
	tt.Advance(400 * time.Millisecond)
	clickText(t, tt, "提交反馈")
	if s.Feedback.Receipt.Value.ID != "fb-ui-01" || !tt.HasText("fb-ui-01") {
		t.Fatalf("feedback receipt missing: %+v", s.Feedback.Receipt)
	}
}

func TestNoticeScreenshotImportWaitsForConfirmation(t *testing.T) {
	s := newFixture(t, true, true)
	path := filepath.Join(s.DataDir, "notice.png")
	if err := os.WriteFile(path, []byte("\x89PNG\r\n\x1a\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	s.OpenFile = func(mygo.OpenDialogOptions) ([]string, error) {
		return []string{path}, nil
	}
	var imageReceived atomic.Bool
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var request struct {
			Messages []struct {
				Content json.RawMessage `json:"content"`
			} `json:"messages"`
		}
		if err := json.NewDecoder(r.Body).Decode(&request); err != nil {
			t.Error(err)
		} else if len(request.Messages) > 1 {
			imageReceived.Store(strings.Contains(string(request.Messages[1].Content), "data:image/png;base64,"))
		}
		w.Header().Set("Content-Type", "text/event-stream")
		payload := `{"action":"add","course":"嵌入式实训","classes":[],"target":{"date":"2026-10-14","unit":"combine","period":5},"room":"工程中心302"}`
		chunk := mustJSON(t, map[string]any{"choices": []any{
			map[string]any{"delta": map[string]any{"content": payload}},
		}})
		_, _ = fmt.Fprintf(w, "data: %s\n\ndata: [DONE]\n\n", chunk)
	}))
	defer server.Close()
	s.Config.LLM.Enabled, s.Config.LLM.Consent = true, true
	s.Config.LLM.BaseURL, s.Config.LLM.APIKey, s.Config.LLM.Model = server.URL+"/v1", "test-key", "gpt-4o-mini"
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 1280, 960)
	clickText(t, tt, "AI 导入调课通知")

	// The native dialog is substituted with a selected local path.
	s.PickNoticeImage()
	if s.NoticeImport.ImageName != "notice.png" {
		t.Fatal("screenshot selection not stored")
	}
	s.ParseNotice()
	tt.Frame()
	if !imageReceived.Load() || !s.NoticeImport.Result.Ready || !tt.HasText("变更预览 · 嵌入式实训") {
		t.Fatalf("screenshot preview unavailable: %+v", s.NoticeImport.Result)
	}
	if len(s.Snapshot.CustomCourses()) != 0 {
		t.Fatal("screenshot parser applied automatically")
	}
	tt.Scroll(720, 470, 0, 400)
	tt.Advance(400 * time.Millisecond)
	clickText(t, tt, "确认应用到课表")
	if len(s.Snapshot.CustomCourses()) != 1 || !s.NoticeImport.Applied {
		t.Fatal("confirmed screenshot change did not apply")
	}
}

func TestAIDrawerComposerStaysFixedWhileMessagesScroll(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("profile")
	s.AISheetOpen = true
	sess := s.ActiveAISession()
	for i := 0; i < 30; i++ {
		sess.Messages = append(sess.Messages, app.ChatMessage{
			ID: fmt.Sprint(i), Role: "user", Content: fmt.Sprintf("测试消息 %02d", i),
		})
	}
	tt := ui.NewTester(BuildView(s), 1280, 820)
	footer, ok := tt.Find("Cmd/Ctrl+J 开关抽屉")
	if !ok {
		t.Fatal("composer missing beside long history")
	}
	tt.Scroll(1120, 370, 0, 420)
	tt.Advance(400 * time.Millisecond)
	after, ok := tt.Find("Cmd/Ctrl+J 开关抽屉")
	if !ok || footer != after {
		t.Fatalf("composer moved during message scroll: %+v → %+v", footer, after)
	}
}

func TestDashboardGPADecoupledFromPlanCreditsAndNoFake100Percent(t *testing.T) {
	// 场景 1：全部已出分课程均及格（EarnedCredits == TotalCredits == 9），但尚未同步培养方案（RequiredTotal == 0）
	// 严禁回退为 9 / 9 (100%)，必须显示 / 待同步 并提示同步培养方案。
	dir := t.TempDir()
	pairs := map[string]string{
		model.KeySessionFlag: "true",
		model.KeySavedNumber: "2023010101",
		model.KeyScores: mustJSON(t, []model.ScoreRecord{
			{Year: "2024", Term: "秋", CourseID: "MATH01", CourseName: "高等数学A", Score: "90", Credit: 5, Property: "必修", Passed: true},
			{Year: "2025", Term: "春", CourseID: "CS101", CourseName: "数据结构", Score: "85", Credit: 4, Property: "必修", Passed: true},
		}),
	}
	snap := model.NewFromPairs(dir, pairs)
	clk := query.Clock{Today: academic.Date{Year: 2026, Month: 10, Day: 12}, MinuteOfDay: 9 * 60}
	s := app.New(app.Options{
		DataDir:      dir,
		ConfigPath:   filepath.Join(dir, "config.json"),
		Snapshot:     snap,
		Clock:        &clk,
		ReduceMotion: true,
		DisableIO:    true,
		RunAsync:     func(run func()) { run() },
	})

	tt := ui.NewTester(BuildView(s), 1280, 900)
	if !tt.HasText("总 GPA（五分制）") || !tt.HasText("/ 5.0") {
		t.Fatalf("expected decoupled GPA card with / 5.0 scale, got %v", tt.Texts())
	}
	if !tt.HasText("培养方案学分") || !tt.HasText("/ 待同步") || !tt.HasText("同步培养方案后计算毕业学分进度") {
		t.Fatalf("expected plan credits card to show pending sync prompt when RequiredTotal==0, got %v", tt.Texts())
	}
	if tt.HasText("已完成 100%") {
		t.Fatalf("must not display fake 100%% completion when curriculum plan total credits are missing")
	}

	// 点击 GPA 计算口径说明弹窗
	clickText(t, tt, "GPA 计算口径说明")
	if !s.DashboardGpaHelpOpen || !tt.HasText("哈理工 GPA 与学分计算口径") {
		t.Fatalf("expected GPA calculation help dialog to open")
	}
	clickText(t, tt, "知道了")

	// 学业中心同步修正校验
	s.Navigate("academic")
	tt.Frame()
	if !tt.HasText("必修 GPA（五分制）") || !tt.HasText("/ 5.0") || !tt.HasText("已获必修 / 已修必修") || !tt.HasText("未出分/非必修规则以培养方案页为准") {
		t.Fatalf("expected academic hub GPA / 5.0 and explicit required-credit wording, got %v", tt.Texts())
	}
}

func TestEvaluationRatingLabelsPortalNativeCardsAndCoursesHeader(t *testing.T) {
	s := newFixtureState(t, true)
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/eva/index/resultlist.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprint(w, `<table class="infolist_tab"><tr><th>教师</th><th>课程</th><th>状态</th><th>操作</th></tr><tr><td>教师乙</td><td>算法设计</td><td>未评价</td><td><a href="form.jsdo?id=99">评价</a></td></tr></table>`)
	})
	mux.HandleFunc("/academic/eva/index/form.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprint(w, `<form method="post" action="save.jsdo"><p>教学态度</p><label><input type="radio" name="r1" value="5">非常满意</label><label><input type="radio" name="r1" value="4">满意</label></form>`)
	})
	mux.HandleFunc("/academic/student/queryscore/skilltestscore.jsdo", func(w http.ResponseWriter, _ *http.Request) {
		_, _ = fmt.Fprint(w, `<table class="infolist_tab"><tr><th>考试名称</th><th>总分</th><th>考试时间</th><th>准考证号</th></tr><tr><td>全国大学英语四级(CET4)</td><td>568</td><td>2025-12</td><td>230101001</td></tr></table>`)
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()
	setCampusTestServer(t, s, srv)

	// 1. 评教统一评分档位显示问卷实际文字标签（非常满意）而非数字
	s.Navigate("evaluation")
	tt := ui.NewTester(BuildView(s), 1280, 1000)
	clickText(t, tt, "刷新评教任务")
	clickText(t, tt, "加载问卷")
	s.Evaluation.Rating = 1
	tt.Frame()
	if !tt.HasText("非常满意") {
		t.Fatalf("expected real rating option label 非常满意 in evaluation form, got %v", tt.Texts())
	}

	// 2. 我的课程页切换全校开课查询时，主标题常驻不消失
	s.Navigate("courses")
	tt.Frame()
	if !tt.HasText("我的课程名录") || !tt.HasText("全部已修/在修") {
		t.Fatal("expected courses headline and scope filter on current-semester tab")
	}
	if !tt.HasText("高等数学A") {
		t.Fatal("expected historical score courses to be merged into the course directory")
	}
	clickText(t, tt, "全校开课查询")
	if !tt.HasText("我的课程名录") || !tt.HasText("全校课程库检索") {
		t.Fatalf("expected courses headline to persist when switching to course library tab")
	}

	// 3. 教务门户：原生功能 2 列卡片与处长信箱
	s.Navigate("portal")
	tt.Frame()
	if !tt.HasText("教务原站功能") || !tt.HasText("教务原站") || !tt.HasText(campus.PortalMailbox) {
		t.Fatalf("expected portal native entry bento cards and mailbox")
	}
	clickText(t, tt, "机构与制度")
	if !tt.HasText("教务处组织架构") {
		t.Fatalf("expected structured organization section card in portal")
	}

	// 4. 学业中心 → 等级考试卡片展示
	s.Navigate("academic")
	s.Academic.SubTab = 1
	tt.Frame()
	clickText(t, tt, "刷新等级考试成绩")
	if !tt.HasText("全国大学英语四级(CET4)") || !tt.HasText("568") {
		t.Fatalf("expected skill test score card to render exam name and score badge")
	}
}

func TestPortalMajorsLocalTableDialog(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("portal")
	tt := ui.NewTester(BuildView(s), 1280, 1000)
	clickText(t, tt, "机构与制度")
	clickText(t, tt, "专业设置")

	art := s.Portal.ActiveArticle
	if art == nil || art.Table != "majors" || s.Portal.DetailLoading || s.Portal.DetailError != "" {
		t.Fatalf("majors page should open local table without network: %+v", art)
	}
	if !tt.HasText("共 70 个专业 · 32 个专业建设成果 · 8 个学科门类") {
		t.Fatalf("majors summary line missing, got %v", tt.Texts())
	}
	if !tt.HasText("机械设计制造及其自动化") || !tt.HasText("机械动力工程学院") {
		t.Fatal("majors table first rows missing")
	}
	if !tt.HasText("专业建设成果图例") || !tt.HasText("国家级一流本科专业建设点") {
		t.Fatal("majors honor legend missing")
	}
	clickText(t, tt, "关闭")
	if s.Portal.DetailOpen {
		t.Fatal("majors dialog did not close")
	}
}

func TestTimetableHideEmptyWeekendSettingAndGridColumns(t *testing.T) {
	s := newFixture(t, true, true)
	s.Timetable.Week = 5
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	hasExact := func(target string) bool {
		for _, text := range tt.Texts() {
			if text == target {
				return true
			}
		}
		return false
	}

	// 默认开启智能隐藏无课周末：无周末课程时只显示周一~周五
	if !s.Timetable.HideEmptyWeekend || !tt.HasText("智能隐藏无课周末") {
		t.Fatalf("expected HideEmptyWeekend default true and setting chip visible")
	}
	if !hasExact("周一") || !hasExact("周五") || hasExact("周六") || hasExact("周日") {
		t.Fatalf("expected Mon-Fri visible and Sat-Sun hidden when weekend has no courses, texts=%v", tt.Texts())
	}

	// 关闭「智能隐藏无课周末」后立即展开周六、周日并持久化
	clickText(t, tt, "智能隐藏无课周末")
	if s.Timetable.HideEmptyWeekend {
		t.Fatalf("expected HideEmptyWeekend to toggle false")
	}
	if !hasExact("周六") || !hasExact("周日") {
		t.Fatalf("expected Sat-Sun to appear after disabling hide empty weekend")
	}
	if raw, ok, err := s.Writer.ReadKey(model.KeyTimetableHideEmptyWeekend); err != nil || !ok || raw != "false" {
		t.Fatalf("expected persisted hide empty weekend = false, got ok=%v raw=%q err=%v", ok, raw, err)
	}

	// 重新开启，再次隐藏无课周末
	clickText(t, tt, "智能隐藏无课周末")
	if !s.Timetable.HideEmptyWeekend || hasExact("周六") || hasExact("周日") {
		t.Fatalf("expected Sat-Sun hidden again after re-enabling HideEmptyWeekend")
	}

	// 写入一门第 10-16 周周六的课程：全学期视图下自动展示周末；第 5 周开启「仅看本周」后再次智能隐藏
	if _, err := s.Writer.Apply(store.Patch{
		Set: map[string]string{
			model.KeyTimetableCombine: mustJSON(t, model.Timetable{
				Cells: []model.TimetableCell{
					{ID: "c-1", CourseID: "CS101", Day: 1, SectionIndex: 1, CourseName: "操作系统原理", Weeks: "1-16周"},
					{ID: "c-sat", CourseID: "CS301", Day: 6, SectionIndex: 2, CourseName: "周末双创实训", Weeks: "10-16周"},
				},
			}),
		},
	}); err != nil {
		t.Fatal(err)
	}
	s.ReloadSnapshot()
	tt.Frame()
	if !tt.HasText("周末双创实训") || !hasExact("周六") || !hasExact("周日") {
		t.Fatalf("expected weekend columns to appear when Saturday has a course")
	}

	clickText(t, tt, "仅看本周")
	if tt.HasText("周末双创实训") || hasExact("周六") || hasExact("周日") {
		t.Fatalf("expected inactive Saturday course filtered in week 5 and weekend hidden again")
	}

	// 切到第 12 周（周末双创实训在本周活跃），即使同时开启「智能隐藏无课周末」和「仅看本周」也应自动展开周末
	s.Timetable.Week = 12
	tt.Frame()
	if !tt.HasText("周末双创实训") || !hasExact("周六") || !hasExact("周日") {
		t.Fatalf("expected week 12 active Saturday course to auto-expand weekend columns")
	}
}

func TestNarrowWindowTimetableGridAndPortalTabs(t *testing.T) {
	// 课程表：窄窗口下日列保留最小可读宽度，超出部分改为横向滚动
	s := newFixture(t, true, true)
	s.Timetable.Week = 5
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 440, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	center := func(label string) (ui.Rect, float32) {
		t.Helper()
		r, ok := tt.Find(label)
		if !ok {
			t.Fatalf("expected %q in narrow timetable", label)
		}
		return r, r.X + r.W/2
	}
	_, monCenter := center("周一")
	_, tueCenter := center("周二")
	if gap := tueCenter - monCenter; gap < 84 {
		t.Fatalf("expected narrow timetable day columns to keep at least 84 DIP, got %.1f", gap)
	}
	course, _ := center("操作系统原理")
	if course.W < 64 {
		t.Fatalf("expected course block text to stay readable in narrow window, got width %.1f", course.W)
	}

	// 网格横向滚动可用，且纵向滚轮仍交给整页滚动
	mon, _ := center("周一")
	tt.Move(course.X+course.W/2, course.Y+course.H/2)
	tt.Wheel(course.X+course.W/2, course.Y+course.H/2, 80, 0)
	tt.Frame()
	monAfter, _ := tt.Find("周一")
	if monAfter.X >= mon.X {
		t.Fatalf("expected timetable grid to scroll horizontally, x stayed %.1f", mon.X)
	}
	gridX := s.TimetableGridScroll.X
	tt.Wheel(200, 700, 0, 120)
	tt.Frame()
	if s.TimetableScroll.Y <= 0 {
		t.Fatalf("expected vertical wheel to scroll the page")
	}
	if s.TimetableGridScroll.X != gridX {
		t.Fatalf("expected vertical wheel to leave grid scroll untouched, got %.1f", s.TimetableGridScroll.X)
	}

	// 教务门户：窄窗口隐藏分段图标并等分铺满，四个栏目选项完整落在页面内而不被窗口右缘裁切
	s2 := newFixture(t, true, true)
	s2.Navigate("portal")
	tt2 := ui.NewTester(BuildView(s2), 440, 900)
	tt2.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt2.Frame()
	pageRight := float32(440 - 24)
	for _, label := range []string{"栏目", "机构与制度", "常用文档", "站内搜索"} {
		r, ok := tt2.Find(label)
		if !ok {
			t.Fatalf("expected portal section tab %q", label)
		}
		if right := r.X + r.W; right > pageRight {
			t.Fatalf("expected portal section tab %q to fit inside the page, right=%.1f", label, right)
		}
	}
}

func TestDashboardHeaderDeduplicationAndMonetQuickSwitch(t *testing.T) {
	s := newFixtureState(t, true)
	// 先验证周日（今日无课但明日周一有课）时自动切至「明日」预告并带标识
	s.Clock.Today = academic.Date{Year: 2026, Month: 10, Day: 18}
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)
	ttTomorrow := ui.NewTester(BuildView(s), 1280, 820)
	ttTomorrow.SetPreferences(ui.Preferences{ReduceMotion: true})
	ttTomorrow.Frame()
	if !ttTomorrow.HasText("明日第一节") {
		t.Fatalf("expected tomorrow hero on Sunday when Monday has classes")
	}

	// 切到假期日期以完整覆盖空态 Hero 卡与概览顶部栏的右上角区域
	s.Clock.Today = academic.Date{Year: 2026, Month: 8, Day: 18}
	s.Query = query.New(s.Snapshot, s.Clock, app.AppVersion)

	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	// 右上角去重验证：概览顶栏不再重复出现「完整课表」和「刷新同步」重按钮，仅空态 Hero 保留一处「完整课表」
	// 注：md3e.Button 会同时产出按钮 Label 与内部文字节点，因此单按钮对应 2 条文本记录（与「自习教室」一致）。
	fullTimetableCount := 0
	classroomBtnCount := 0
	for _, txt := range tt.Texts() {
		if txt == "完整课表" {
			fullTimetableCount++
		}
		if txt == "自习教室" {
			classroomBtnCount++
		}
		if txt == "刷新同步" {
			t.Fatalf("dashboard header should not show redundant '刷新同步' filled button")
		}
	}
	if fullTimetableCount != classroomBtnCount || fullTimetableCount == 0 {
		t.Fatalf("expected single '完整课表' button matching '自习教室' count (%d), got %d", classroomBtnCount, fullTimetableCount)
	}
	if tt.HasText("上次同步 ") || tt.HasText("刷新同步教务数据") {
		t.Fatalf("dashboard header should not render last-sync status or refresh capsule")
	}
	if _, ok := tt.Access("更多选项"); !ok {
		t.Fatalf("expected three-dot more menu button on dashboard header")
	}

	// 顶部栏不再显示调色盘；前往设置页切换「松烟苔绿」并验证主题与色彩风格变化
	brandPrimary := s.CurrentTheme().Colors.Primary
	if tt.HasText("莫奈取色与主题配色") {
		t.Fatalf("expected topbar palette button to be removed")
	}
	s.Navigate("settings")
	tt.Frame()
	clickText(t, tt, "具体风格设置")
	if !s.Settings.MonetDialogOpen || !tt.HasText("莫奈动态取色（Material You HCT）") {
		t.Fatalf("expected settings Monet dialog to be visible")
	}
	clickText(t, tt, "松烟苔绿")
	if s.ColorSource != theme.ColorSourceMonet || s.CurrentTheme().Colors.Primary == brandPrimary {
		t.Fatalf("expected Monet swatch click to apply pine seed color")
	}
	clickText(t, tt, "表现力")
	if s.ColorVariant != tokens.Expressive {
		t.Fatalf("expected Monet variant Expressive, got %v", s.ColorVariant)
	}

	// 在设置页一键恢复品牌默认，并确认 ReduceMotion 下动画干净收敛
	clickText(t, tt, "恢复品牌默认")
	if s.ColorSource != theme.ColorSourceBrand || s.CurrentTheme().Colors.Primary != brandPrimary {
		t.Fatalf("expected settings reset button to restore brand theme")
	}
	tt.Advance(2 * time.Second)
	if tt.FramePending() {
		t.Fatalf("expected ReduceMotion theme transitions to settle cleanly")
	}
}

func TestResourceFilenameSearchAndOpenExactAttachment(t *testing.T) {
	for _, mode := range []app.ThemeMode{app.ThemeModeLight, app.ThemeModeDark} {
		s := newFixtureState(t, true)
		s.SetThemeMode(mode)
		s.Navigate("resources")
		needle := "政教发[2018] 15号附件2"
		var expected string
		for _, item := range s.Resources.Catalog.Items {
			for _, file := range item.Attachments {
				if file.Title == needle {
					expected = file.URL
				}
			}
		}
		if expected == "" {
			t.Fatal("no matching fixture in public catalog")
		}
		s.Resources.Keyword = "政教发［２０１８］ 15号附件2"
		for i, cat := range s.Resources.Catalog.Categories {
			if cat.Name != "教学管理" {
				s.Resources.Category = i + 1
				break
			}
		}
		var opened string
		s.OpenInAppFn = func(url, _ string) error { opened = url; return nil }
		panel := ui.NewTester(BuildView(s), 1000, 960)
		if !panel.HasText("搜索全部分类") {
			t.Fatal("missing scope recovery action")
		}
		clickText(t, panel, "搜索全部分类")
		if s.Resources.Keyword == "" || panel.HasText("政教发[2018] 15号附件1") || !panel.HasText(needle) {
			t.Fatal("scope recovery failed or sibling file leaked")
		}
		clickText(t, panel, needle)
		if opened != expected {
			t.Fatalf("opened %q; expected %q", opened, expected)
		}
	}
}
