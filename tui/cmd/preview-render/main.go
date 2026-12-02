package main

import (
	"encoding/json"
	"fmt"
	"os"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/tui/internal/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/llm"
	"github.com/Glassous/BetterHRBUST/tui/internal/model"
	"github.com/Glassous/BetterHRBUST/tui/internal/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/screens"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type outputFrame struct {
	Screen string `json:"screen"`
	Theme  string `json:"theme"`
	ANSI   string `json:"ansi"`
}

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

func pump(app *ui.App, cmd tea.Cmd) {
	queue := []tea.Cmd{cmd}
	for steps := 0; len(queue) > 0 && steps < 12; steps++ {
		c := queue[0]
		queue = queue[1:]
		if c == nil {
			continue
		}
		done := make(chan tea.Msg, 1)
		go func() { done <- c() }()
		var msg tea.Msg
		select {
		case msg = <-done:
		case <-time.After(150 * time.Millisecond):
			continue
		}
		if msg == nil {
			continue
		}
		if batch, ok := msg.(tea.BatchMsg); ok {
			for _, sub := range batch {
				queue = append(queue, sub)
			}
			continue
		}
		_, next := app.Update(msg)
		if next != nil {
			queue = append(queue, next)
		}
	}
}

func renderOne(themeName theme.Name, screenID ui.ID, openChat bool) string {
	raw := mockRaw()
	clock := query.Clock{
		Today:       academic.Date{Year: 2026, Month: 10, Day: 9},
		MinuteOfDay: 540, // 09:00
		Location:    time.FixedZone("CST", 8*3600),
	}
	tmpDir, _ := os.MkdirTemp("", "betterhrbust-tui-preview-*")
	defer os.RemoveAll(tmpDir)
	_ = llm.SaveChatSessions(tmpDir, []llm.StoredSession{
		{
			ID:        "demo-session-1",
			Title:     "GPA 统计与近期考试查询",
			UpdatedAt: 1791507600,
			Entries: []llm.StoredChatEntry{
				{Role: "user", Text: "我目前的必修课 GPA 和学位绩点是多少？近期还有哪些考试？"},
				{Role: "tool", Text: "已调用 query_academic_summary · query_exams（只读本地缓存）"},
				{Role: "assistant", Text: "根据本地缓存统计（必修课口径）：\n\n- **平均学分绩点 GPA**：`4.12`（加权平均分 `91.20`）\n- **学位绩点**：`4.16`（已达标 ≥ 1.50）\n- **推免资格自检**：必修课全部合格，补考重修 `0 / 2` 门\n\n近期共有 **2 场待考**：\n1. **计算机网络**（9 天后 · 10-18 09:00 · 示例楼B-203 18号）\n2. **操作系统**（15 天后 · 10-24 14:00 · 示例楼A-205 07号）"},
			},
		},
	})
	snapshot := model.New(tmpDir, tmpDir+"/storage.json", true, "", 8192, raw)
	service := query.New(snapshot, clock, "1.7.0")
	service.GeneratedAt = time.Date(2026, 10, 9, 9, 0, 0, 0, clock.Location)

	settings := config.Default()
	settings.UI.Theme = string(themeName)
	settings.LLM.Enabled = true
	settings.LLM.Consent = true
	settings.LLM.Model = "deepseek-chat"
	settings.LLM.BaseURL = "https://api.deepseek.com/v1"
	settings.LLM.APIKey = "sk-demo-placeholder"

	deps := ui.Deps{
		Service:       service,
		Toolset:       query.NewToolset(service),
		Config:        settings,
		Version:       "1.7.0",
		Clock:         clock,
		Themes:        ui.NewThemeState(theme.New(themeName, theme.TierUnicode)),
		Readiness:     service.Readiness(),
		SyncText:      "2026-10-09 09:00",
		Week:          6,
		SemesterLabel: "2026 秋",
		StaleDays:     0,
		Emit:          func(tea.Msg) {},
		NewChat:       screens.ChatFactory(),
		SaveConfig:    func(config.Config) error { return nil },
		Reload:        func(previous ui.Deps) ui.Deps { return previous },
	}

	app := ui.NewApp(deps, screens.Registry(), screenID)
	pump(app, app.Init())
	_, cmd := app.Update(tea.WindowSizeMsg{Width: 128, Height: 36})
	pump(app, cmd)

	if openChat {
		_, c2 := app.Update(tea.KeyPressMsg{Code: 'j', Mod: tea.ModCtrl})
		pump(app, c2)
	}
	return app.View().Content
}

func main() {
	ui.ToastTTL = time.Millisecond
	ui.CacheWatchInterval = time.Millisecond

	targets := []struct {
		name     string
		screen   ui.ID
		openChat bool
	}{
		{"dashboard", ui.ScreenDashboard, false},
		{"timetable", ui.ScreenTimetable, false},
		{"scores", ui.ScreenScores, false},
		{"exams", ui.ScreenExams, false},
		{"plan", ui.ScreenPlan, false},
		{"notices", ui.ScreenNotices, false},
		{"sync", ui.ScreenSync, false},
		{"chat", ui.ScreenDashboard, true},
	}

	var frames []outputFrame
	for _, t := range targets {
		for _, th := range []theme.Name{theme.Dark, theme.Light} {
			frames = append(frames, outputFrame{
				Screen: t.name,
				Theme:  string(th),
				ANSI:   renderOne(th, t.screen, t.openChat),
			})
		}
	}

	enc := json.NewEncoder(os.Stdout)
	enc.SetEscapeHTML(false)
	if err := enc.Encode(frames); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
}
