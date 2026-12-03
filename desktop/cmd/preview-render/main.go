package main

import (
	"flag"
	"fmt"
	"image/png"
	"log"
	"os"
	"path/filepath"
	"time"

	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	desktopui "github.com/Glassous/BetterHRBUST/desktop/internal/ui"
)

func mockRaw() map[string]string {
	scores := `[
		{"year":"2024","term":"秋","courseId":"DEMO00","courseName":"C 语言程序设计","courseGroup":"学科基础课程","score":"91","credit":3.5,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2024","term":"春","courseId":"DEMO10","courseName":"线性代数","courseGroup":"学科基础课程","score":"87","credit":3,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"秋","courseId":"DEMO01","courseName":"高等数学","courseGroup":"学科基础课程","score":"93","credit":4,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"秋","courseId":"DEMO02","courseName":"数据结构","courseGroup":"学科基础课程","score":"95","credit":4,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"秋","courseId":"DEMO03","courseName":"离散数学","courseGroup":"学科基础课程","score":"89","credit":3,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"春","courseId":"DEMO04","courseName":"计算机网络","courseGroup":"专业核心课程","score":"90","credit":3,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"春","courseId":"DEMO05","courseName":"操作系统","courseGroup":"专业核心课程","score":"88","credit":3,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"春","courseId":"DEMO06","courseName":"软件工程","courseGroup":"专业核心课程","score":"92","credit":3,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2025","term":"春","courseId":"DEMO11","courseName":"工程伦理与实践","courseGroup":"专业核心课程","score":"优秀","credit":2,"property":"必修","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2026","term":"秋","courseId":"DEMO07","courseName":"算法设计与分析","courseGroup":"专业选修课","score":"96","credit":2,"property":"限选","examType":"正常考试","remark":"","passed":true,"pending":false},
		{"year":"2026","term":"秋","courseId":"DEMO08","courseName":"人机交互导论","courseGroup":"通识选修E类","score":"94","credit":2,"property":"任选","examType":"正常考试","remark":"","passed":true,"pending":false}
	]`
	timetable := `{
		"cells":[
			{"id":"1-1","courseId":"DEMO02","day":1,"sectionIndex":1,"sectionLabel":"第1大节","courseName":"数据结构","location":"示例楼A-110","teacher":"教师庚","weeks":"1-18周","hoursType":"讲课学时","rawLines":[]},
			{"id":"1-3","courseId":"DEMO04","day":1,"sectionIndex":3,"sectionLabel":"第3大节","courseName":"计算机网络","location":"示例楼B-203","teacher":"陈老师","weeks":"1-18周","hoursType":"讲课学时","rawLines":[]},
			{"id":"2-2","courseId":"DEMO05","day":2,"sectionIndex":2,"sectionLabel":"第2大节","courseName":"操作系统","location":"示例楼A-205","teacher":"林老师","weeks":"1-16周","hoursType":"讲课学时","rawLines":[]},
			{"id":"3-1","courseId":"DEMO06","day":3,"sectionIndex":1,"sectionLabel":"第1大节","courseName":"软件工程","location":"示例楼C-301","teacher":"陈老师","weeks":"1-18周","hoursType":"讲课学时","rawLines":[]},
			{"id":"3-3","courseId":"DEMO07","day":3,"sectionIndex":3,"sectionLabel":"第3大节","courseName":"算法设计与分析","location":"示例楼A-112","teacher":"教师庚","weeks":"2-17周","hoursType":"讲课学时","rawLines":[]},
			{"id":"4-2","courseId":"DEMO04","day":4,"sectionIndex":2,"sectionLabel":"第2大节","courseName":"计算机网络","location":"示例楼B-203","teacher":"陈老师","weeks":"1-18周","hoursType":"实验学时","rawLines":[]},
			{"id":"5-1","courseId":"DEMO01","day":5,"sectionIndex":1,"sectionLabel":"第1大节","courseName":"高等数学","location":"示例楼A-101","teacher":"张老师","weeks":"1-18周","hoursType":"讲课学时","rawLines":[]},
			{"id":"5-2","courseId":"DEMO05","day":5,"sectionIndex":2,"sectionLabel":"第2大节","courseName":"操作系统","location":"示例楼A-205","teacher":"林老师","weeks":"1-16周","hoursType":"讲课学时","rawLines":[]}
		],
		"unarranged":[{"courseId":"DEMO09","courseName":"软件工程综合实践","courseSeq":"1","teacher":"陈老师","mergeClass":"","weeks":"12-16周","day":"","location":""}]
	}`
	exams := `[
		{"courseId":"DEMO04","courseName":"计算机网络","time":"2026-10-18 09:00-11:00","location":"示例楼B-203 · 18号","property":"正常考试"},
		{"courseId":"DEMO05","courseName":"操作系统","time":"2026-10-24 14:00-16:00","location":"示例楼A-205 · 07号","property":"正常考试"},
		{"courseId":"DEMO01","courseName":"高等数学","time":"2026-09-28 09:00-11:00","location":"示例楼A-101 · 24号","property":"正常考试"}
	]`
	plan := `{
		"groups":[
			{"id":"1","name":"学科基础课程","property":"必修","requiredCredits":38,"requiredCourses":10,"earnedCredits":24,"passedCourses":6,"courses":[{"code":"DEMO01","name":"高等数学","credit":4,"hours":64,"property":"必修"},{"code":"DEMO02","name":"数据结构","credit":4,"hours":64,"property":"必修"}]},
			{"id":"2","name":"专业核心课程","property":"必修","requiredCredits":32,"requiredCourses":9,"earnedCredits":18,"passedCourses":5,"courses":[{"code":"DEMO04","name":"计算机网络","credit":3,"hours":48,"property":"必修"},{"code":"DEMO05","name":"操作系统","credit":3,"hours":48,"property":"必修"},{"code":"DEMO06","name":"软件工程","credit":3,"hours":48,"property":"必修"}]},
			{"id":"3","name":"专业选修课（示例）","property":"限选","requiredCredits":10,"requiredCourses":4,"earnedCredits":6,"passedCourses":3,"courses":[{"code":"DEMO07","name":"算法设计与分析","credit":2,"hours":32,"property":"限选"}]}
		],
		"totalRequiredCredits":160
	}`
	notices := `[
		{"title":"关于开展本学期期中教学检查的通知","content":"各学院、教学单位：现将本学期期中教学检查安排通知如下，请各班级按教学进程表做好自查与反馈。","date":"2026-10-08"},
		{"title":"关于大学英语四六级模拟与考场查询提示","content":"请各位同学提前核对准考证与考场座位信息，遵守考场纪律。","date":"2026-10-05"},
		{"title":"关于开放本学期选修课退补选的通知","content":"请同学在规定时间窗口内登录教务系统完成课程确认。","date":"2026-09-20"}
	]`
	courses := `[
		{"courseId":"DEMO02","courseSeq":"1","courseName":"数据结构","teacher":"教师庚","credit":4},
		{"courseId":"DEMO04","courseSeq":"1","courseName":"计算机网络","teacher":"陈老师","credit":3},
		{"courseId":"DEMO05","courseSeq":"2","courseName":"操作系统","teacher":"林老师","credit":3},
		{"courseId":"DEMO06","courseSeq":"1","courseName":"软件工程","teacher":"陈老师","credit":3},
		{"courseId":"DEMO07","courseSeq":"1","courseName":"算法设计与分析","teacher":"教师庚","credit":2}
	]`
	profile := `{"studentNumber":"2401234567","internalId":"preview-only","realName":"林同学","college":"计算机科学与技术学院","major":"软件工程","grade":"2024级","className":"软件24-1","studentType":"本科","status":"在籍（注册）","idCard":"230101200601010000","phone":"13800000000","email":"demo@example.edu.cn","address":"示例校区学生公寓","photoUrl":"","changes":[]}`

	return map[string]string{
		model.KeySessionFlag:      "true",
		model.KeyLastLogin:        "1791507600000",
		model.KeySavedNumber:      "2401234567",
		model.KeyProfile:          profile,
		model.KeySyncMeta:         `{"lastSyncAt":1791507600000,"lastSyncDate":"2026-10-09","lastError":""}`,
		model.KeyScores:           scores,
		model.KeyScoreYears:       `["2025","2026"]`,
		model.KeyPlan:             plan,
		model.KeyTimetableCombine: timetable,
		model.KeyTimetableBase:    timetable,
		model.KeyExams:            exams,
		model.KeyNotices:          notices,
		model.KeyCurrentCourses:   courses,
	}
}

type shotSpec struct {
	name    string
	nav     string
	aiOpen  bool
	sidebar bool
	setup   func(s *app.State)
}

func newMockState(tmpDir string, dark bool) *app.State {
	clock := &query.Clock{
		Today:       academic.Date{Year: 2026, Month: 10, Day: 9},
		MinuteOfDay: 540, // 09:00
		Location:    time.FixedZone("CST", 8*3600),
	}
	snap := model.NewFromPairs(tmpDir, mockRaw())
	s := app.New(app.Options{
		DataDir:      tmpDir,
		ConfigPath:   filepath.Join(tmpDir, "config.json"),
		Snapshot:     snap,
		Clock:        clock,
		SystemDark:   dark,
		ReduceMotion: true,
		DisableIO:    true,
		RunAsync:     func(fn func()) {},
	})
	s.Query.GeneratedAt = time.Date(2026, 10, 9, 9, 0, 0, 0, clock.Location)
	if dark {
		s.ThemeMode = app.ThemeModeDark
	} else {
		s.ThemeMode = app.ThemeModeLight
	}
	s.Timetable.Week = 6
	s.Timetable.WeekInitialized = true
	s.Timetable.HideEmptyWeekend = true
	if catalog, err := academic.LoadResources(); err != nil {
		s.Resources.Error = err.Error()
	} else {
		s.Resources.Catalog = catalog
	}

	s.Settings.AIEnabled = true
	s.Settings.AIConsent = true
	s.Settings.AIBaseURL = "https://api.deepseek.com/v1"
	s.Settings.AIModel = "deepseek-chat"
	s.Settings.AIAPIKey = "sk-demo-placeholder"
	s.Config.LLM.Enabled = true
	s.Config.LLM.Consent = true
	s.Config.LLM.BaseURL = "https://api.deepseek.com/v1"
	s.Config.LLM.Model = "deepseek-chat"
	s.Config.LLM.APIKey = "sk-demo-placeholder"
	s.AISheetWidth = 420
	s.AI.Sessions = []*app.ChatSessionRecord{
		{
			ID:        "demo-session-1",
			Title:     "GPA 统计与近期考试查询",
			UpdatedAt: 1791507600,
			Messages: []app.ChatMessage{
				{
					ID:      "u-1",
					Role:    "user",
					Content: "我目前的必修课 GPA 和学位绩点是多少？近期还有哪些考试？",
				},
				{
					ID:   "a-1",
					Role: "assistant",
					Tools: []app.ToolCallStatus{
						{Name: "query_academic_summary", Summary: "只读本地缓存", Done: true},
						{Name: "query_exams", Summary: "2 场待考", Done: true},
					},
					Content: "根据本地缓存统计（必修课口径）：\n\n- **平均学分绩点 GPA**：`4.12`（加权平均分 `91.20`）\n- **学位绩点**：`4.16`（已达标 ≥ 1.50）\n- **推免资格自检**：必修课全部合格，补考重修 `0 / 2` 门\n\n近期共有 **2 场待考**：\n1. **计算机网络**（9 天后 · 10-18 09:00 · 示例楼B-203 18号）\n2. **操作系统**（15 天后 · 10-24 14:00 · 示例楼A-205 07号）",
				},
			},
		},
	}
	s.AI.ActiveSessionID = "demo-session-1"
	return s
}

func renderShot(outDir string, themeName string, dark bool, spec shotSpec) error {
	tmpDir, err := os.MkdirTemp("", "betterhrbust-desktop-preview-*")
	if err != nil {
		return err
	}
	defer os.RemoveAll(tmpDir)

	s := newMockState(tmpDir, dark)
	s.SidebarExpanded = spec.sidebar
	s.AISheetOpen = spec.aiOpen
	s.Navigate(spec.nav)
	if spec.setup != nil {
		spec.setup(s)
	}

	tt := ui.NewTester(desktopui.BuildView(s), 1280, 820)
	tt.SetScale(2)
	tt.SetDark(dark)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	tt.Advance(2 * time.Second)
	tt.Frame()

	img := tt.Image()
	outPath := filepath.Join(outDir, fmt.Sprintf("desktop-%s-%s.png", spec.name, themeName))
	f, err := os.Create(outPath)
	if err != nil {
		return err
	}
	defer f.Close()
	if err := png.Encode(f, img); err != nil {
		return err
	}
	fmt.Printf("Saved %s (%dx%d)\n", outPath, img.Bounds().Dx(), img.Bounds().Dy())
	return nil
}

func main() {
	outDir := flag.String("out", "../landing/public/screenshots", "output directory for desktop screenshots")
	flag.Parse()

	if err := os.MkdirAll(*outDir, 0o755); err != nil {
		log.Fatal(err)
	}

	specs := []shotSpec{
		{name: "dashboard", nav: "dashboard", sidebar: true, aiOpen: false},
		{name: "timetable", nav: "timetable", sidebar: true, aiOpen: false},
		{name: "scores", nav: "academic", sidebar: true, aiOpen: false, setup: func(s *app.State) {
			s.Academic.SubTab = 0
		}},
		{name: "plan", nav: "plan", sidebar: true, aiOpen: false},
		{name: "resources", nav: "resources", sidebar: true, aiOpen: false},
		{name: "ai", nav: "dashboard", sidebar: false, aiOpen: true},
	}

	for _, theme := range []struct {
		name string
		dark bool
	}{
		{name: "light", dark: false},
		{name: "dark", dark: true},
	} {
		for _, spec := range specs {
			if err := renderShot(*outDir, theme.name, theme.dark, spec); err != nil {
				log.Fatalf("render %s/%s: %v", spec.name, theme.name, err)
			}
		}
	}
}
