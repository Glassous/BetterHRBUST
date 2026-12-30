package screens

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/parity"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

func wave2TestDeps(t *testing.T) ui.Deps {
	t.Helper()
	dir, err := parity.Dir()
	if err != nil {
		t.Fatalf("parity.Dir: %v", err)
	}
	content, err := os.ReadFile(filepath.Join(dir, "fixtures", "storage-full.json"))
	if err != nil {
		t.Fatalf("read fixture: %v", err)
	}
	raw := map[string]string{}
	if err := json.Unmarshal(content, &raw); err != nil {
		t.Fatal(err)
	}
	clock := query.Clock{
		Today:       academic.Date{Year: 2026, Month: 11, Day: 13},
		MinuteOfDay: 600,
		Location:    time.FixedZone("CST", 8*3600),
	}
	snap := model.New("/fixture", "/fixture/storage.json", true, "", int64(len(content)), raw)
	svc := query.New(snap, clock, "test")
	cfg := config.Default()
	cfg.UI.Theme = config.ThemeANSI16
	cfg.UI.ASCII = true

	return ui.Deps{
		Service: svc,
		Config:  cfg,
		Clock:   clock,
		Themes:  ui.NewThemeState(theme.New(theme.ANSI16, theme.TierASCII)),
		Week:    11,
	}
}

func keyRune(r rune) tea.KeyPressMsg {
	return tea.KeyPressMsg{Code: r, Text: string(r)}
}

func runSyncCmd(screen ui.Screen, cmd tea.Cmd) ui.Screen {
	if cmd == nil {
		return screen
	}
	msg := cmd()
	if msg == nil {
		return screen
	}
	next, _ := screen.Update(msg)
	return next
}

func TestProcessScreenOfflineDataAndSearch(t *testing.T) {
	deps := wave2TestDeps(t)
	s := NewProcess(deps)
	s.SetSize(120, 40)
	s = runSyncCmd(s, s.Init())

	view := s.View()
	if !strings.Contains(view, "教学进程班级") || !strings.Contains(view, "教学阶段拆解") {
		t.Fatalf("unexpected Process view:\n%s", view)
	}

	// 打开搜索输入并筛选
	s, _ = s.Update(keyRune('/'))
	if !s.WantsInput() {
		t.Fatalf("expected WantsInput during process search")
	}
	for _, r := range "软件" {
		s, _ = s.Update(keyRune(r))
	}
	s, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if s.WantsInput() {
		t.Fatalf("expected WantsInput false after enter")
	}
	view2 := s.View()
	if !strings.Contains(view2, "软件") && !strings.Contains(view2, "无匹配班级") {
		t.Fatalf("expected filtered process view, got:\n%s", view2)
	}
}

func TestResourcesScreenFilterAndDetail(t *testing.T) {
	deps := wave2TestDeps(t)
	s := NewResources(deps)
	s.SetSize(120, 40)
	s = runSyncCmd(s, s.Init())

	view := s.View()
	if !strings.Contains(view, "常用资料") || !strings.Contains(view, "资料与附件详情") {
		t.Fatalf("unexpected Resources view:\n%s", view)
	}

	// 切换分类
	s, _ = s.Update(keyRune('l'))
	view2 := s.View()
	if strings.TrimSpace(view2) == "" {
		t.Fatalf("empty view after category switch")
	}
}

func TestTimetableAndExamsICSExport(t *testing.T) {
	home := t.TempDir()
	downloads := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(downloads, 0o755); err != nil {
		t.Fatal(err)
	}
	t.Setenv("HOME", home)
	// Windows 的 os.UserHomeDir 读取 USERPROFILE。
	t.Setenv("USERPROFILE", home)

	deps := wave2TestDeps(t)

	// Timetable ICS export
	tt := NewTimetable(deps)
	tt.SetSize(120, 40)
	tt = runSyncCmd(tt, tt.Init())
	_, cmd := tt.Update(keyRune('x'))
	if cmd == nil {
		t.Fatalf("expected export cmd on Timetable 'x'")
	}
	msg := cmd()
	toast, ok := msg.(ui.ToastMsg)
	if !ok || toast.Level != "ok" {
		t.Fatalf("expected ok toast for timetable ICS export, got %#v", msg)
	}
	ttPath := filepath.Join(downloads, "hrbust-week11.ics")
	rawTT, err := os.ReadFile(ttPath)
	if err != nil {
		t.Fatalf("read exported timetable .ics: %v", err)
	}
	if !strings.Contains(string(rawTT), "BEGIN:VCALENDAR\r\n") || !strings.Contains(string(rawTT), "SUMMARY:示例课程A") {
		t.Fatalf("unexpected timetable ICS content:\n%s", string(rawTT))
	}

	// Exams ICS export (switch to all exams first with 'a')
	ex := NewExams(deps)
	ex.SetSize(120, 40)
	ex = runSyncCmd(ex, ex.Init())
	var toggleCmd tea.Cmd
	ex, toggleCmd = ex.Update(keyRune('a'))
	ex = runSyncCmd(ex, toggleCmd)
	_, exCmd := ex.Update(keyRune('x'))
	if exCmd == nil {
		t.Fatalf("expected export cmd on Exams 'x'")
	}
	exMsg := exCmd()
	exToast, ok := exMsg.(ui.ToastMsg)
	if !ok || exToast.Level != "ok" {
		t.Fatalf("expected ok toast for exams ICS export, got %#v", exMsg)
	}
	exPath := filepath.Join(downloads, "hrbust-exams.ics")
	rawEx, err := os.ReadFile(exPath)
	if err != nil {
		t.Fatalf("read exported exams .ics: %v", err)
	}
	if !strings.Contains(string(rawEx), "BEGIN:VALARM\r\n") {
		t.Fatalf("expected VALARM in exams ICS:\n%s", string(rawEx))
	}
}

func TestClassroomSkillTestAndCoursesWithMockSession(t *testing.T) {
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/teacher/teachresource/roomschedulequery.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`<form>
			<select name="aid"><option value="1">西区</option></select>
			<select name="buildingid"><option value="584">西区一号楼</option></select>
			<select name="whichweek"><option value="11">11</option></select>
			<select name="week"><option value="1">周一</option></select>
		</form>`))
	})
	mux.HandleFunc("/academic/teacher/teachresource/roomschedule_week.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_ = r.ParseForm()
		day := r.PostForm.Get("week")
		dayNames := map[string]string{"1": "周一", "2": "周二", "3": "周三", "4": "周四", "5": "周五", "6": "周六", "7": "周日"}
		_, _ = w.Write([]byte(`<table id="title"><tr><td><div>2026秋西区一号楼 第11周 ` + dayNames[day] + `(11-10) 教室占用</div></td></tr></table>
		<table class="infolist_tab"><tr id="tr101"><td>西1-101</td><td>120</td><td>120</td><td>60</td><td>固定</td><td>多媒体</td><td><table><tr><th>1</th></tr><tr><td>&nbsp;</td><td>&nbsp;</td></tr></table></td></tr></table>`))
	})
	mux.HandleFunc("/academic/student/queryscore/skilltestscore.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`<table><tr><th>科目</th><th>时间</th><th>成绩</th></tr><tr><td>CET-4</td><td>2026-06</td><td>580</td></tr></table>`))
	})
	mux.HandleFunc("/academic/manager/querycourse/course_list.jsdo", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`<table><tr><th>课程号</th><th>课程名</th><th>学分</th><th>总学时</th><th>院系</th></tr><tr><td>080901</td><td>操作系统</td><td>4.0</td><td>64</td><td>计算机</td></tr></table>`))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	u, _ := url.Parse(srv.URL)
	dataDir := t.TempDir()
	sessionPayload, _ := json.Marshal(map[string]any{
		"version":   1,
		"origin":    "http://jwzx.hrbust.edu.cn",
		"source":    "test",
		"updatedAt": time.Now().UnixMilli(),
		"cookies": []map[string]any{
			{"name": "JSESSIONID", "value": "ok", "path": "/academic", "host": u.Hostname()},
		},
	})
	if err := os.WriteFile(filepath.Join(dataDir, campus.SessionFileName), sessionPayload, 0o600); err != nil {
		t.Fatal(err)
	}
	syncSvc := campus.NewService(dataDir, time.Now)
	if err := syncSvc.SetBaseURL(srv.URL); err != nil {
		t.Fatal(err)
	}

	deps := wave2TestDeps(t)
	deps.Sync = syncSvc

	// Classroom: Init -> Options -> WeekSchedule
	cr := NewClassroom(deps)
	cr.SetSize(120, 40)
	cmd1 := cr.Init()
	cr, cmd2 := cr.Update(cmd1())
	if cmd2 != nil {
		cr = runSyncCmd(cr, cmd2)
	}
	if !strings.Contains(cr.View(), "西1-101") {
		t.Fatalf("expected West 1-101 in classroom view:\n%s", cr.View())
	}

	// SkillTest
	sk := NewSkillTest(deps)
	sk.SetSize(120, 40)
	sk = runSyncCmd(sk, sk.Init())
	if !strings.Contains(sk.View(), "CET-4") || !strings.Contains(sk.View(), "580") {
		t.Fatalf("expected CET-4 580 in skilltest view:\n%s", sk.View())
	}

	// Courses library search mode
	cs := NewCourses(deps)
	cs.SetSize(120, 40)
	cs = runSyncCmd(cs, cs.Init())
	cs, _ = cs.Update(keyRune('t')) // enter library mode
	cs, _ = cs.Update(keyRune('/'))
	for _, r := range "操作" {
		cs, _ = cs.Update(keyRune(r))
	}
	var searchCmd tea.Cmd
	cs, searchCmd = cs.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	cs = runSyncCmd(cs, searchCmd)
	if !strings.Contains(cs.View(), "操作系统") {
		t.Fatalf("expected 操作系统 in course library view:\n%s", cs.View())
	}
}

func TestExamExportKeyKeepsUnknownTimes(t *testing.T) {
	home := t.TempDir()
	t.Setenv("HOME", home)
	t.Setenv("USERPROFILE", home)
	dir := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(dir, 0755); err != nil {
		t.Fatal(err)
	}
	ex := NewExams(wave2TestDeps(t))
	var exams []query.ExamWithStatus
	for _, raw := range []string{"2027-01-05", "2027-01-06 15:30", "2027-02-30", "待定"} {
		exams = append(exams, query.ExamWithStatus{Exam: model.ExamRecord{CourseName: "示例", Time: raw}})
	}
	ex, _ = ex.Update(ui.DataMsg{Screen: ui.ScreenExams, Data: query.ExamsData{Exams: exams}})
	_, cmd := ex.Update(keyRune('x'))
	if cmd == nil {
		t.Fatal("no export command")
	}
	if toast, ok := cmd().(ui.ToastMsg); !ok || toast.Level != "ok" {
		t.Fatalf("export: %#v", toast)
	}
	b, err := os.ReadFile(filepath.Join(dir, "hrbust-exams.ics"))
	if err != nil {
		t.Fatal(err)
	}
	ics := string(b)
	if strings.Count(ics, "BEGIN:VEVENT") != 2 || strings.Count(ics, "BEGIN:VALARM") != 1 ||
		strings.Contains(ics, "DTEND:") || !strings.Contains(ics, "DTSTART;VALUE=DATE:20270105\r\n") ||
		!strings.Contains(ics, "DTSTART:20270106T073000Z\r\n") {
		t.Fatal(ics)
	}
}

func TestResourcesNarrowSearchPastedFilenameAndReadDetail(t *testing.T) {
	s := NewResources(wave2TestDeps(t))
	s.SetSize(58, 14)
	s = runSyncCmd(s, s.Init())
	s, _ = s.Update(keyRune('/'))
	s, _ = s.Update(tea.PasteMsg{Content: "政教发［２０１８］ 15号附件2"})
	s, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	s, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	panel := s.(*Resources)
	if !strings.Contains(s.View(), "资料与附件详情") || len(panel.items) != 1 || len(panel.items[0].Attachments) != 1 {
		t.Fatalf("narrow detail did not show matching record: %s", s.View())
	}
	seen := ""
	for i := 0; i < 18; i++ {
		seen += s.View()
		s, _ = s.Update(keyRune('j'))
	}
	url := panel.items[0].Attachments[0].URL
	if !strings.Contains(seen, "政教发[2018] 15号附件2") || !strings.Contains(seen, "downloadTheolFile") || !strings.Contains(seen, url[len(url)-8:]) || strings.Contains(seen, "15号附件1") {
		t.Fatal("wrong filename or beginning/end of URL missing from scroll range")
	}
	if handled, _ := panel.HandleEsc(); !handled || !strings.Contains(s.View(), "常用资料") {
		t.Fatal("Esc must return to the same search")
	}
}
