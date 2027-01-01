package ui

import (
	"image"
	"image/png"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

const loginFixtureLoginPage = `<html><body><form action="/academic/j_acegi_security_check"><input name="j_username"><input name="j_captcha"></form></body></html>`

// loginNoAutoFill 关闭自动填充验证码。本文件测的是登录流程本身（取消、刷新、传输切换），
// 自动填充默认开启后每张图就绪都会再排一个识别任务、打乱队列计数；这里显式关掉以保持原意。
// 识别器自身的行为由 core/captcha 与 TestLoginCaptchaAutoFill 覆盖。
func loginNoAutoFill(s *app.State) {
	assist := s.Config.Assist()
	assist.AutoFillCaptcha = false
	s.Config.LoginAssist = &assist
}
const loginFixtureScoresHTML = `<html><body>
<select name="year">
  <option value="">全部</option>
  <option value="2025">2025-2026</option>
</select>
<table class="datalist">
  <tr><th>学年</th><th>学期</th><th>课程号</th><th>课程名</th><th>课序号</th><th>课组</th>
      <th>总评</th><th>学分</th><th>学时</th><th>选课属性</th><th>备注</th><th>考试性质</th><th>及格标志</th></tr>
  <tr><td>2025-2026</td><td>1</td><td>A001</td><td>高等数学</td><td>01</td><td>学科基础</td>
      <td>85</td><td>5</td><td>80</td><td>必修</td><td></td><td>正常考试</td><td></td></tr>
  <tr><td>2025-2026</td><td>1</td><td>A002</td><td>体育</td><td>02</td><td></td>
      <td>合格</td><td>1</td><td>32</td><td>必修</td><td></td><td>考查</td><td></td></tr>
  <tr><td>2025-2026</td><td>1</td><td>A003</td><td>大学物理</td><td>03</td><td></td>
      <td>缓考</td><td>3</td><td>48</td><td>必修</td><td></td><td>正常考试</td><td></td></tr>
</table>
</body></html>`
const loginFixtureTimetableHTML = `<html><body>
<table id="timetable">
  <tr class="infolist_hr_common"><th>第一大节</th>
    <td id="1-4367">&lt;&lt;高等数学&gt;&gt;;01<br>教1-101<br>张三<br>1-16周<br>理论学时</td>
    <td id="2-5001">&lt;&lt;体育&gt;&gt;;02<br>操场<br>3-5,9-16周<br>实践学时</td>
    <td>&nbsp;</td>
  </tr>
</table>
<table id="noArrangement">
  <tr><th>课程号</th><th>课程名</th></tr>
  <tr><td>C1</td><td>军训</td><td>01</td><td>李四</td><td>合班</td><td>1-2周</td><td>周一</td><td>操场</td></tr>
</table>
</body></html>`
const loginFixtureProfileHTML = `<html><body><table class="form"><tr><th>用户名</th><td>2023000001</td><th>真实姓名</th><td>演示学生</td></tr><tr><th>所在院系</th><td>示例学院</td><th>专业</th><td>软件工程</td></tr></table></body></html>`
const loginFixtureContextHTML = `<html><body>
<a href="javascript:goto('studentid=12345&year=2025')">x</a>
<select name="term">
  <option value="1">春</option>
  <option value="2" selected>秋</option>
</select>
<table class="infolist_tab">
  <tr class="infolist_common">
    <td>C1</td><td>01</td><td>高等数学</td><td>张三</td><td>5</td><td>必修</td>
    <td>考试</td><td>闭卷</td><td>-</td><td>周一 1-2 节</td>
  </tr>
</table>
</body></html>`
const loginFixtureExamsHTML = `<html><body>
<table class="datalist">
  <tr><th>课程号</th><th>课程名称</th><th>考试时间</th><th>考试地点</th><th>考试性质</th></tr>
  <tr><td>A001</td><td>高等数学</td><td>2026-01-05 09:00</td><td>教1-101</td><td>正常考试</td></tr>
</table>
</body></html>`
const loginFixtureCalendarHTML = `<html><body>
<div class="curweek">2026 秋 第 <strong>11</strong> 周</div>
<div id="textwrapper">
  <p>关于选课的通知</p>
  <div>第二条公告</div>
</div>
</body></html>`

func loginFlowMockHandler(t *testing.T, failScore *atomic.Bool, loginPosts, captchaGets *atomic.Int64) http.Handler {
	coursePage := loginFixtureContextHTML
	t.Helper()
	mux := http.NewServeMux()

	writeHTML := func(w http.ResponseWriter, body string) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write([]byte(body))
	}
	requireSession := func(w http.ResponseWriter, r *http.Request) bool {
		if cookie, err := r.Cookie("JSESSIONID"); err != nil || cookie.Value != "ok" {
			writeHTML(w, loginFixtureLoginPage)
			return false
		}
		return true
	}

	mux.HandleFunc("/academic/getCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/png")
		captchaGets.Add(1)
		_ = png.Encode(w, image.NewRGBA(image.Rect(0, 0, 16, 8)))
	})
	mux.HandleFunc("/academic/checkCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("true"))
	})
	mux.HandleFunc("/academic/j_acegi_security_check", func(w http.ResponseWriter, r *http.Request) {
		loginPosts.Add(1)
		if err := r.ParseForm(); err != nil {
			t.Errorf("登录表单解析失败：%v", err)
		}
		if r.Method != http.MethodPost || r.PostForm.Get("j_username") != "2023000001" || r.PostForm.Get("j_password") != "pw" {
			t.Error("教务未收到预期的登录 POST 表单")
			http.Error(w, "invalid login form", http.StatusBadRequest)
			return
		}
		if r.PostForm.Get("j_captcha") != "1234" {
			writeHTML(w, `<html><body><div>验证码错误</div></body></html>`)
			return
		}
		http.SetCookie(w, &http.Cookie{Name: "JSESSIONID", Value: "ok", Path: "/academic"})
		// 教务登录成功后可能重定向至同一站点的 HTTPS，但该站点仅服务 HTTP。
		http.Redirect(w, r, "https://"+r.Host+"/academic/index_new.jsp", http.StatusFound)
	})
	mux.HandleFunc("/academic/student/currcourse/currcourse.jsdo", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, coursePage)
	})
	mux.HandleFunc("/academic/student/studentinfo/studentInfoModifyIndex.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, `<input type="hidden" name="stuUserId" value="12345">`)
	})
	mux.HandleFunc("/academic/showPersonalInfo.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, loginFixtureProfileHTML)
	})
	mux.HandleFunc("/academic/manager/score/studentOwnScore.do", func(w http.ResponseWriter, r *http.Request) {
		if failScore.Load() {
			http.Error(w, "temporary unavailable", http.StatusServiceUnavailable)
			return
		}
		if !requireSession(w, r) {
			return
		}
		if r.URL.RawQuery == "" {
			writeHTML(w, `<select name="year"><option value="">全部</option><option value="46" selected>2026</option></select>
<select name="term"><option value="1">春</option><option selected value="2">秋</option></select>`)
			return
		}
		writeHTML(w, loginFixtureScoresHTML)
	})
	mux.HandleFunc("/academic/manager/studyschedule/studentSelfSchedule.jsdo", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, `<a href="scheduleJump.jsp?link=studentScheduleLineShow.do&amp;studentId=other&amp;classId=1">按课程线</a>
<a href="/academic/manager/studyschedule/scheduleJump.jsp?link=studentScheduleShowByTerm.do&amp;studentId=term+token%2B%2F%3D&amp;classId=28008">按学期</a>`)
	})
	mux.HandleFunc("/academic/manager/studyschedule/studentScheduleShowByTerm.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		query := r.URL.Query()
		if query.Get("z") != "z" || query.Get("studentId") != "term+token+/=" || query.Get("classId") != "28008" {
			t.Errorf("应使用按学期链接的完整参数，实际：%v", query)
			http.Error(w, "wrong plan query", http.StatusBadRequest)
			return
		}
		writeHTML(w, `<select id="syt12"><option>请选择</option></select>
<select id="syt13"><option value="base">学科基础课程 选课属性：必修 学分要求=26.5 门数要求=8</option></select>`)
	})
	mux.HandleFunc("/academic/manager/examstu/studentQueryAllExam.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		if got := r.URL.Query().Get("pagingNumberPerVLID"); got != "100" {
			t.Errorf("全部考试接口应一次取完历史数据（pagingNumberPerVLID=100），实际：%q", got)
			http.Error(w, "missing pagingNumberPerVLID", http.StatusBadRequest)
			return
		}
		writeHTML(w, loginFixtureExamsHTML)
	})
	mux.HandleFunc("/academic/calendarinfo/viewCalendarInfo.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, loginFixtureCalendarHTML)
	})
	mux.HandleFunc("/academic/manager/coursearrange/showTimetable.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		if coursePage != loginFixtureContextHTML {
			query := r.URL.Query()
			if query.Get("id") != "12345" || query.Get("yearid") != "46" || query.Get("termid") != "2" {
				t.Errorf("课表没有使用学籍与成绩页提供的参数")
			}
		}
		writeHTML(w, loginFixtureTimetableHTML)
	})

	return mux
}

func TestLoginFlowActualUIAndSyncRetry(t *testing.T) {
	var failScore atomic.Bool
	failScore.Store(true)
	var posts, gets atomic.Int64
	srv := httptest.NewServer(loginFlowMockHandler(t, &failScore, &posts, &gets))
	defer srv.Close()
	var queue []func()
	dir := t.TempDir()
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), ReduceMotion: true, RunAsync: func(fn func()) { queue = append(queue, fn) }})
	if err := s.ApplyAcademicBase(srv.URL, true); err != nil {
		t.Fatal(err)
	}
	s.Navigate("login")
	loginNoAutoFill(s)
	runNext := func() {
		t.Helper()
		if len(queue) == 0 {
			t.Fatal("async work not queued")
		}
		fn := queue[0]
		queue = queue[1:]
		fn()
	}
	tt := ui.NewTester(BuildView(s), 560, 1000)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	if !tt.HasText("连接选项") || !tt.HasText("教务账号") || !s.Login.CaptchaLoading {
		t.Fatal("connection and actual captcha stage missing")
	}
	runNext()
	tt.Frame()
	if !s.LoginCaptchaReady() || gets.Load() != 1 {
		t.Fatal("mock PNG captcha not ready")
	}

	// Wrong captcha is rejected by the actual mock endpoint; a new challenge
	// must replace the used one before a retry.
	s.Login.Username = "2023000001"
	s.Login.Password = "pw"
	s.Login.Captcha = "0000"
	tt.Frame()
	if err := tt.Click("登录并同步"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if !s.Login.Submitting || !tt.HasText("正在验证教务登录…") {
		t.Fatal("real authentication progress missing")
	}
	before := s.Campus.BaseURL()
	s.SetConnectionMode(config.ConnectionModeDirect)
	if s.Campus.BaseURL() != before {
		t.Fatal("transport changed during authentication")
	}
	runNext()
	tt.Frame()
	if !strings.Contains(s.Login.Error, "验证码") || !s.Login.CaptchaLoading || s.LoginCaptchaReady() {
		t.Fatal("wrong captcha did not start a fresh challenge")
	}
	runNext()
	tt.Frame()
	if gets.Load() != 2 || !s.LoginCaptchaReady() {
		t.Fatal("retry challenge not loaded")
	}

	// A partial sync must remain in its authenticated stage and allow retry
	// without posting the password a third time.
	s.Login.Captcha = "1234"
	tt.Frame()
	if err := tt.Click("登录并同步"); err != nil {
		t.Fatal(err)
	}
	runNext()
	tt.Frame()
	if s.NavID != "login" || !s.Login.SyncRetry || !tt.HasText("同步教务数据") || !tt.HasText("重试同步") {
		t.Fatalf("sync failure was hidden: nav=%s issue=%s", s.NavID, s.Login.SyncIssue)
	}
	if s.Snapshot.Account() != "2023000001" || !s.Snapshot.LoggedIn() || !strings.Contains(s.Login.SyncIssue, "成绩") {
		t.Fatal("authenticated cache or actual sync failure missing")
	}
	if posts.Load() != 2 {
		t.Fatalf("login posts before retry %d", posts.Load())
	}
	if s.Login.Password != "" || s.Login.ShowPassword {
		t.Fatal("unremembered secret was retained visibly after success")
	}
	failScore.Store(false)
	if err := tt.Click("重试同步"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if !s.Login.SyncingAfter || s.NavID != "login" {
		t.Fatal("retry stage must wait for actual result")
	}
	runNext()
	tt.Frame()
	if s.NavID != "dashboard" || s.Login.SyncRetry || len(s.Snapshot.Scores()) == 0 || posts.Load() != 2 {
		t.Fatalf("retry did not finish using existing authenticated session: nav=%s posts=%d", s.NavID, posts.Load())
	}
}

func TestLoginFlowATrustStagesAndNoCredentialsBeforeGateway(t *testing.T) {
	s := app.New(app.Options{DataDir: t.TempDir(), DisableIO: true, ReduceMotion: true, RunAsync: func(fn func()) { t.Fatal("unexpected network action") }})
	s.Navigate("login")
	loginNoAutoFill(s)
	s.SetConnectionMode(config.ConnectionModeATrust)
	tt := ui.NewTester(BuildView(s), 420, 1000)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	if !tt.HasText("连接选项") || !tt.HasText("统一身份认证") || tt.HasText("教务账号") || s.LoginTransportReady() {
		t.Fatal("academic credential form exposed before gateway")
	}
	s.Login.Password = "academic-demo"
	s.ATrust.Password = "gateway-demo"
	s.SubmitLogin()
	if !strings.Contains(s.Login.Error, "接入") || s.Login.Submitting {
		t.Fatal("direct call would bypass gateway")
	}
	// Seed a fake saved WebProxy token, as after a successful real gateway callback.
	gw := s.Campus.ATrustSession()
	u, _ := url.Parse(campus.ATrustBaseURL)
	gw.SetCookies(u, []*http.Cookie{{Name: "sdp_user_token", Value: "demo-gateway-cookie", Domain: "." + atrust.DefaultPanDomain, Path: "/"}})
	gw.SetUsername("2023000001")
	if err := gw.Save("test"); err != nil {
		t.Fatal(err)
	}
	s.RefreshATrustStatus()
	tt.Frame()
	if !s.LoginTransportReady() || !tt.HasText("教务账号") || tt.HasText("智慧理工密码") {
		t.Fatal("connected gateway did not reveal academic step")
	}
	if s.Login.Password != "academic-demo" || s.ATrust.Password != "gateway-demo" {
		t.Fatal("two passwords were mixed")
	}
	s.ATrust.Connected = false
	s.ATrust.HasWebProxy = false
	tt.Frame()
	if tt.HasText("教务账号") {
		t.Fatal("expired gateway did not return to connection step")
	}
}

func TestLoginFlowCaptchaGenerationAndCancel(t *testing.T) {
	makeSrv := func(wid int) *httptest.Server {
		return httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if r.URL.Path != "/academic/getCaptcha.do" {
				t.Errorf("unexpected %s", r.URL.Path)
				http.Error(w, "unexpected", 400)
				return
			}
			w.Header().Set("Content-Type", "image/png")
			_ = png.Encode(w, image.NewRGBA(image.Rect(0, 0, wid, 8)))
		}))
	}
	a, b := makeSrv(16), makeSrv(24)
	defer a.Close()
	defer b.Close()
	var q []func()
	s := app.New(app.Options{DataDir: t.TempDir(), DisableIO: true, ReduceMotion: true, RunAsync: func(fn func()) { q = append(q, fn) }})
	s.Navigate("login")
	loginNoAutoFill(s)
	if err := s.ApplyAcademicBase(a.URL, false); err != nil {
		t.Fatal(err)
	}
	s.RefreshCaptcha()
	s.SetConnectionMode(config.ConnectionModeCustom)
	if s.LoginTransportReady() || s.Login.CaptchaLoading {
		t.Fatal("editing custom connection did not invalidate previous challenge")
	}
	s.Login.CustomBaseURL = b.URL
	s.ApplyLoginCustomAddress()
	if len(q) != 2 {
		t.Fatal("new captcha attempt not queued")
	}
	q[0]()
	if !s.Login.CaptchaLoading || s.Login.CaptchaBitmap != nil {
		t.Fatal("stale result changed current loading state")
	}
	q[1]()
	if !s.LoginCaptchaReady() || !strings.Contains(s.Login.CaptchaBase, b.URL) {
		t.Fatal("new URL's image not installed")
	}
	s.RefreshCaptcha()
	s.CancelLoginCaptcha()
	if len(q) != 3 {
		t.Fatal("refresh work not queued")
	}
	q[2]()
	if s.LoginCaptchaReady() || s.Login.CaptchaLoading || s.Login.CaptchaBitmap != nil {
		t.Fatal("cancelled request reappeared")
	}
}

func TestLoginFlowCancelAuthentication(t *testing.T) {
	var failure atomic.Bool
	var posts, gets atomic.Int64
	srv := httptest.NewServer(loginFlowMockHandler(t, &failure, &posts, &gets))
	defer srv.Close()
	var q []func()
	s := app.New(app.Options{DataDir: t.TempDir(), ReduceMotion: true, RunAsync: func(fn func()) { q = append(q, fn) }})
	if err := s.ApplyAcademicBase(srv.URL, true); err != nil {
		t.Fatal(err)
	}
	s.Navigate("login")
	loginNoAutoFill(s)
	if len(q) != 1 {
		t.Fatalf("captcha queue %d", len(q))
	}
	q[0]()
	s.Login.Username = "2023000001"
	s.Login.Password = "pw"
	s.Login.Captcha = "1234"
	tt := ui.NewTester(BuildView(s), 560, 1000)
	tt.Frame()
	if err := tt.Click("登录并同步"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if err := tt.Click("取消"); err != nil {
		t.Fatal(err)
	}
	if !s.Login.Submitting || !strings.Contains(s.Login.StatusText, "取消") {
		t.Fatal("cancelling should wait for the real request to settle")
	}
	if len(q) != 2 {
		t.Fatalf("login queue %d", len(q))
	}
	q[1]()
	tt.Frame()
	if s.Login.Submitting || s.Snapshot.LoggedIn() || posts.Load() != 0 || !strings.Contains(s.Login.Error, "取消") {
		t.Fatal("cancelled authentication continued or reported success")
	}
}

// Verify the normal screen no longer makes a first-time user choose their
// physical location, and its disclosure is reachable from the keyboard.
func TestLoginFlowConnectionDisclosureAndRecovery(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { http.Error(w, "fixture unavailable", 503) }))
	defer srv.Close()
	var queue []func()
	s := app.New(app.Options{DataDir: t.TempDir(), DisableIO: true, ReduceMotion: true, RunAsync: func(fn func()) { queue = append(queue, fn) }})
	if err := s.ApplyAcademicBase(srv.URL, false); err != nil {
		t.Fatal(err)
	}
	s.Navigate("login")
	loginNoAutoFill(s)
	s.RefreshCaptcha()
	tt := ui.NewTester(BuildView(s), 400, 900)
	s.SetThemeMode(app.ThemeModeDark)
	s.Dashboard.Layout.Appearance.Font = 1.5
	tt.SetDark(true)
	tt.Frame()
	if tt.HasText("主导航") || tt.HasText("开关 AI 助手抽屉") || tt.HasText("离线浏览缓存") || tt.HasText("自定义地址") || tt.HasText("统一身份认证") || !tt.HasText("教务账号") {
		t.Fatal("technical choices should not dominate normal page")
	}
	for i := 0; i < 80 && !tt.Focused("连接选项"); i++ {
		tt.Key(0, ui.KeyTab)
	}
	if !tt.Focused("连接选项") {
		t.Fatal("cannot focus connection disclosure")
	}
	tt.Key(0, ui.KeyEnter)
	tt.Frame()
	if !s.Login.ShowConnectionDetails || !tt.HasText("自定义地址") {
		t.Fatal("keyboard disclosure did not expose existing methods")
	}
	if err := tt.Click("收起选项"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	queue[0]()
	tt.Frame()
	if !tt.HasText("使用 aTrust 连接") || s.LoginCaptchaReady() {
		t.Fatal("failed connection offers no alternate path or stale captcha")
	}
	if err := tt.Click("使用 aTrust 连接"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if s.ConnectionMode() != config.ConnectionModeATrust || !tt.HasText("统一身份认证") || tt.HasText("教务账号") {
		t.Fatal("recovery did not route to actual gateway form")
	}
	if tt.HasText("同步浏览器登录态") {
		t.Fatal("browser import should be hidden before browser fallback")
	}
}
