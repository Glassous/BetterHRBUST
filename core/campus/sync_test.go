package campus

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"strings"
	"sync"
	"testing"
	"time"
)

// 端到端用例：用本地假服务扮演教务系统，跑一次「登录 + 全量同步」，
// 断言写回的键、结构与图形界面读到的一致。
//
// 这里覆盖的是真实 bug 的高发区：路径拼装、GBK 判定、Cookie 传递、
// 会话失效判定、以及"哪些键在什么情况下写/不写"。

const fakeLoginPage = `<html><body><form action="/academic/j_acegi_security_check">
<input name="j_username"><input name="j_captcha"></form></body></html>`

// fakeCampus 构造一个最小可用的教务系统。
func fakeCampus(t *testing.T, coursePage string) *httptest.Server {
	t.Helper()
	return httptest.NewServer(fakeCampusHandler(t, coursePage))
}

func fakeCampusHandler(t *testing.T, coursePage string) http.Handler {
	t.Helper()
	mux := http.NewServeMux()

	writeHTML := func(w http.ResponseWriter, body string) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write([]byte(body))
	}
	requireSession := func(w http.ResponseWriter, r *http.Request) bool {
		if cookie, err := r.Cookie("JSESSIONID"); err != nil || cookie.Value != "ok" {
			writeHTML(w, fakeLoginPage)
			return false
		}
		return true
	}

	mux.HandleFunc("/academic/getCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/png")
		_, _ = w.Write([]byte("fake-image"))
	})
	mux.HandleFunc("/academic/checkCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("true"))
	})
	mux.HandleFunc("/academic/j_acegi_security_check", func(w http.ResponseWriter, r *http.Request) {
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
		writeHTML(w, profileHTML)
	})
	mux.HandleFunc("/academic/manager/score/studentOwnScore.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		if r.URL.RawQuery == "" {
			writeHTML(w, `<select name="year"><option value="">全部</option><option value="46" selected>2026</option></select>
<select name="term"><option value="1">春</option><option selected value="2">秋</option></select>`)
			return
		}
		writeHTML(w, scoresHTML)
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
		writeHTML(w, strings.Replace(examsHTML, "</body>", `<div class="classicLookSummary">共 1 条，1/1 页</div></body>`, 1))
	})
	mux.HandleFunc("/academic/calendarinfo/viewCalendarInfo.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		writeHTML(w, calendarHTML)
	})
	mux.HandleFunc("/academic/manager/coursearrange/showTimetable.do", func(w http.ResponseWriter, r *http.Request) {
		if !requireSession(w, r) {
			return
		}
		if coursePage != contextHTML {
			query := r.URL.Query()
			if query.Get("id") != "12345" || query.Get("yearid") != "46" || query.Get("termid") != "2" {
				t.Errorf("课表没有使用学籍与成绩页提供的参数")
			}
		}
		writeHTML(w, timetableHTML)
	})

	return mux
}

// patchRecorder 记录写回内容，替代真实的 storage.json。
type patchRecorder struct {
	mu   sync.Mutex
	data map[string]string
}

func newPatchRecorder() *patchRecorder {
	return &patchRecorder{data: map[string]string{}}
}

func (r *patchRecorder) apply(patch Patch) (WriteReport, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	for key, value := range patch.Set {
		r.data[key] = value
	}
	for _, key := range patch.Delete {
		delete(r.data, key)
	}
	return WriteReport{Written: len(patch.Set) + len(patch.Delete)}, nil
}

func (r *patchRecorder) get(key string) string {
	r.mu.Lock()
	defer r.mu.Unlock()
	return r.data[key]
}

func TestLoginAndSyncEndToEnd(t *testing.T) {
	server := fakeCampus(t, contextHTML)
	defer server.Close()

	dir := t.TempDir()
	now := time.Date(2026, 11, 15, 10, 0, 0, 0, time.Local)
	service := NewService(dir, func() time.Time { return now })
	service.client = NewClientAt(service.session, server.URL+"/academic/")

	recorder := newPatchRecorder()
	service.SetWriter(recorder.apply)

	// 验证码错误：必须把教务的中文原因透出来，且不写入任何缓存
	if _, err := service.Login(context.Background(), LoginRequest{
		Username: "2023000001", Password: "pw", Captcha: "0000", Remember: true,
	}); err == nil || !strings.Contains(err.Error(), "验证码") {
		t.Fatalf("验证码错误应返回可读原因，实际：%v", err)
	}
	if recorder.get(KeySessionFlag) != "" {
		t.Fatal("登录失败不应写入登录标记")
	}

	result, err := service.Login(context.Background(), LoginRequest{
		Username: "2023000001", Password: "pw", Captcha: "1234", Remember: true,
	})
	if err != nil {
		t.Fatalf("登录失败：%v", err)
	}
	if result.InternalID != "12345" || result.Year != "2025" || result.Term != "2" {
		t.Fatalf("登录返回的上下文不对：%+v", result)
	}
	if recorder.get(KeySessionFlag) != "true" {
		t.Fatal("登录成功必须写登录标记（图形界面据此判定已登录）")
	}
	if recorder.get(KeySavedNumber) != "2023000001" {
		t.Fatal("记住密码应写入学号")
	}
	if recorder.get(KeySavedCredential) == "" {
		t.Fatal("记住密码应写入混淆后的凭据")
	}
	if recorder.get(KeySessionExpired) != "" {
		t.Fatal("登录成功必须清掉会话失效标记")
	}
	if !service.Status().HasSession {
		t.Fatal("登录后本地应持有会话 Cookie")
	}

	syncResult, err := service.Sync(context.Background(), SyncOptions{Account: "2023000001"})
	if err != nil {
		t.Fatalf("同步失败：%v", err)
	}
	if len(syncResult.Failures) != 0 {
		t.Fatalf("不应有失败项：%v", syncResult.Failures)
	}
	if syncResult.Written == 0 {
		t.Fatal("同步应写回缓存")
	}

	// 结构与图形界面一致：按缓存键反序列化后逐字段核对
	var scores []ScoreEntry
	if err := json.Unmarshal([]byte(recorder.get(KeyScores)), &scores); err != nil {
		t.Fatalf("成绩缓存不是合法数组：%v", err)
	}
	if len(scores) != 3 || scores[0].CourseName != "高等数学" {
		t.Fatalf("成绩缓存内容错误：%+v", scores)
	}

	var exams []ExamEntry
	if err := json.Unmarshal([]byte(recorder.get(KeyExams)), &exams); err != nil || len(exams) != 1 {
		t.Fatalf("考试缓存错误：%v %+v", err, exams)
	}

	var combine Timetable
	if err := json.Unmarshal([]byte(recorder.get(KeyTimetableCombine)), &combine); err != nil {
		t.Fatalf("课表缓存错误：%v", err)
	}
	if len(combine.Cells) != 2 || combine.Cells[0].Location != "教1-101" {
		t.Fatalf("课表缓存内容错误：%+v", combine)
	}

	var plan Plan
	if err := json.Unmarshal([]byte(recorder.get(KeyPlan)), &plan); err != nil ||
		len(plan.Groups) != 1 || plan.Groups[0].RequiredCredits != 26.5 || plan.TotalRequiredCredits != nil {
		t.Fatalf("培养方案缓存错误：%v %+v", err, plan)
	}

	var profile Profile
	if err := json.Unmarshal([]byte(recorder.get(KeyProfile)), &profile); err != nil {
		t.Fatalf("档案缓存错误：%v", err)
	}
	if profile.InternalID != "12345" {
		t.Fatalf("档案应带上内部学号（图形界面依赖它请求课表）：%+v", profile)
	}

	var courses []CurrentCourse
	if err := json.Unmarshal([]byte(recorder.get(KeyCurrentCourses)), &courses); err != nil || len(courses) != 1 {
		t.Fatalf("课程名录缓存错误：%v %+v", err, courses)
	}

	var meta struct {
		LastSyncAt   int64  `json:"lastSyncAt"`
		LastSyncDate string `json:"lastSyncDate"`
		LastError    string `json:"lastError"`
	}
	if err := json.Unmarshal([]byte(recorder.get(KeySyncMeta)), &meta); err != nil {
		t.Fatalf("同步元信息错误：%v", err)
	}
	if meta.LastSyncDate != "2026-11-15" || meta.LastSyncAt != now.UnixMilli() {
		t.Fatalf("同步元信息内容错误：%+v", meta)
	}
	if meta.LastError != "" {
		t.Fatalf("无失败项时 lastError 应为空：%q", meta.LastError)
	}
}

func TestLoginAndSyncWhenCoursePageDenied(t *testing.T) {
	const denied = `<title>提示信息</title><table><tr><td id="content_margin">您的权限不够，请联系管理员！</td></tr></table>`
	server := fakeCampus(t, denied)
	defer server.Close()

	service := NewService(t.TempDir(), nil)
	service.client = NewClientAt(service.session, server.URL+"/academic/")
	recorder := newPatchRecorder()
	const cachedCourses = `[{"courseName":"已缓存课程"}]`
	recorder.data[KeyCurrentCourses] = cachedCourses
	service.SetWriter(recorder.apply)

	ctx := context.Background()
	result, err := service.Login(ctx, LoginRequest{Username: "2023000001", Password: "pw", Captcha: "1234"})
	if err != nil {
		t.Fatal(err)
	}
	if result.InternalID != "12345" || result.Profile.InternalID != "12345" || result.Year != "46" || result.Term != "2" {
		t.Fatalf("未使用学籍页和成绩页的上下文：%+v", result)
	}
	if !service.CheckSession(ctx) {
		t.Fatal("真实会话被课程页的权限提示判定为失效")
	}
	syncResult, err := service.Sync(ctx, SyncOptions{})
	if err != nil || syncResult.Expired {
		t.Fatalf("同步失败：%+v，%v", syncResult, err)
	}
	if recorder.get(KeyTimetableBase) == "" || recorder.get(KeyTimetableCombine) == "" {
		t.Fatal("应同步两种课表")
	}
	if recorder.get(KeyCurrentCourses) != cachedCourses {
		t.Fatal("课程页返回权限提示时覆盖了已有缓存")
	}
}

func TestSyncPreservesCachedDataDuringUpstreamChanges(t *testing.T) {
	for _, tc := range []struct {
		name          string
		profileStatus int
		timetableHTML string
		noSemester    bool
	}{
		{name: "课表拒绝访问", timetableHTML: fakeLoginPage},
		{name: "课表页面改版", timetableHTML: `<title>学生课表</title><div>载入中</div>`},
		{name: "默认学期字段缺失", noSemester: true},
		{name: "个人档案暂时不可用", profileStatus: http.StatusServiceUnavailable},
	} {
		t.Run(tc.name, func(t *testing.T) {
			fallback := fakeCampusHandler(t, "")
			server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				switch r.URL.Path {
				case "/academic/student/currcourse/currcourse.jsdo":
					http.Error(w, "forbidden", http.StatusForbidden)
					return
				case "/academic/showPersonalInfo.do":
					if tc.profileStatus != 0 {
						http.Error(w, "unavailable", tc.profileStatus)
						return
					}
				case "/academic/manager/score/studentOwnScore.do":
					if tc.noSemester && r.URL.RawQuery == "" {
						_, _ = w.Write([]byte(`<select name="year"><option value="47" selected>2027</option></select>`))
						return
					}
				case "/academic/manager/coursearrange/showTimetable.do":
					if tc.noSemester {
						t.Error("学期不完整时不应请求课表")
					}
					_, _ = w.Write([]byte(tc.timetableHTML))
					return
				}
				fallback.ServeHTTP(w, r)
			}))
			defer server.Close()

			service := NewService(t.TempDir(), nil)
			service.client = NewClientAt(service.session, server.URL+"/academic/")
			service.session.SetCookies(service.client.resolve(""), []*http.Cookie{
				{Name: "JSESSIONID", Value: "ok", Path: "/academic"},
			})
			if err := service.session.Save(); err != nil {
				t.Fatal(err)
			}
			recorder := newPatchRecorder()
			recorder.data[KeySessionFlag] = "true"
			recorder.data[KeyTimetableBase] = "已有课表"
			recorder.data[KeyCurrentCourses] = "已有课程"
			service.SetWriter(recorder.apply)

			ctx := context.Background()
			if err := service.VerifySession(ctx); (err != nil) != (tc.profileStatus != 0) ||
				errors.Is(err, ErrSessionExpired) {
				t.Fatalf("会话判定错误：%v", err)
			}
			result, err := service.Sync(ctx, SyncOptions{Account: "2023000001"})
			if result.Expired || errors.Is(err, ErrSessionExpired) || recorder.get(KeySessionFlag) != "true" {
				t.Fatalf("上游模块变动不应使已登录用户掉线：%+v, %v", result, err)
			}
			if recorder.get(KeyTimetableBase) != "已有课表" || recorder.get(KeyCurrentCourses) != "已有课程" {
				t.Fatal("覆盖了已缓存的数据")
			}
			if tc.profileStatus == 0 && (err != nil || recorder.get(KeyScores) == "") {
				t.Fatalf("独立可用的成绩接口仍应同步：%v", err)
			}
		})
	}
}

func TestFetchPlanDistinguishesUrupErrorsFromEmptyResults(t *testing.T) {
	const entryLink = `<a href="studentScheduleShowByTerm.do?z=z&amp;studentId=term%2Btoken&amp;classId=">按学期</a>`
	const errorPage = `<title>提示信息</title><table><tr><td id="content_margin">For input string</td></tr></table>`
	tests := []struct {
		name, entry, detail, message string
		urup, detailsRequested       bool
	}{
		{"入口错误页", errorPage, "", "入口请求失败：教务返回提示信息", true, false},
		{"缺少按学期链接", `<a href="scheduleJump.jsp?link=studentScheduleLineShow.do&studentId=other">按课程线</a>`, "", "入口页未提供按学期查看培养方案所需的学生查询参数", false, false},
		{"详情错误页", entryLink, errorPage, "详情请求失败：教务返回提示信息", true, true},
		{"详情解析为空", entryLink, `<title>教学计划</title>`, "详情页未解析到课组或总学分要求", false, true},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			mux := http.NewServeMux()
			mux.HandleFunc("/academic/manager/studyschedule/studentSelfSchedule.jsdo", func(w http.ResponseWriter, _ *http.Request) {
				w.Header().Set("Content-Type", "text/html; charset=utf-8")
				_, _ = w.Write([]byte(tc.entry))
			})
			mux.HandleFunc("/academic/manager/studyschedule/studentScheduleShowByTerm.do", func(w http.ResponseWriter, r *http.Request) {
				if !tc.detailsRequested {
					t.Error("入口无有效参数时不应请求详情")
				}
				query := r.URL.Query()
				if query.Get("studentId") != "term+token" || !query.Has("classId") || query.Get("classId") != "" {
					t.Errorf("直接链接的参数错误：%v", query)
				}
				w.Header().Set("Content-Type", "text/html; charset=utf-8")
				_, _ = w.Write([]byte(tc.detail))
			})
			server := httptest.NewServer(mux)
			defer server.Close()
			service := NewService(t.TempDir(), time.Now)
			service.client = NewClientAt(service.session, server.URL+"/academic/")

			_, err := service.fetchPlan(context.Background())
			if err == nil || !strings.Contains(err.Error(), tc.message) {
				t.Fatalf("期望 %q，实际：%v", tc.message, err)
			}
			var urup *UrupError
			if errors.As(err, &urup) != tc.urup || (tc.urup && urup.Code != "For input string") {
				t.Fatalf("教务错误页分类错误：%v", err)
			}
		})
	}
}

// TestCaptchaRejectsNonImageBody 保证"返回登录页 / 错误页"时给出可读原因，
// 而不是把 HTML 当成图片丢给解码器（那会变成"验证码无法识别"）。
func TestCaptchaRejectsNonImageBody(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(fakeLoginPage))
	}))
	defer server.Close()

	service := NewService(t.TempDir(), time.Now)
	service.client = NewClientAt(service.session, server.URL+"/academic/")

	_, err := service.Captcha(context.Background())
	if err == nil {
		t.Fatal("返回 HTML 时应报错")
	}
	if strings.Contains(err.Error(), "不是图片") == false && strings.Contains(err.Error(), "登录页") == false {
		t.Fatalf("错误信息应可读：%v", err)
	}
}

func TestSyncMarksOfflineWhenSessionExpired(t *testing.T) {
	server := fakeCampus(t, contextHTML)
	defer server.Close()

	dir := t.TempDir()
	service := NewService(dir, time.Now)
	service.client = NewClientAt(service.session, server.URL+"/academic/")

	recorder := newPatchRecorder()
	service.SetWriter(recorder.apply)

	// 没有会话：直接拒绝，且不产生任何写入
	if _, err := service.Sync(context.Background(), SyncOptions{}); err == nil {
		t.Fatal("没有会话时同步应失败")
	}
	if len(recorder.data) != 0 {
		t.Fatalf("没有会话时不应写缓存：%#v", recorder.data)
	}

	// 有 Cookie 但教务已判定失效（响应是登录页）
	if err := writeSessionCookie(service, "expired"); err != nil {
		t.Fatal(err)
	}
	recorder.data[KeySessionFlag] = "true"

	result, err := service.Sync(context.Background(), SyncOptions{})
	if !result.Expired {
		t.Fatalf("应判定为会话失效：%+v", result)
	}
	if err == nil {
		t.Fatal("会话失效应返回错误")
	}
	if recorder.get(KeySessionFlag) != "" {
		t.Fatal("会话失效必须清除登录标记（图形界面据此进入离线模式）")
	}
	if recorder.get(KeySessionExpired) != "true" {
		t.Fatal("会话失效必须写入失效标记")
	}
}

// writeSessionCookie 直接往会话里塞一个 Cookie（绕过登录流程）。
func writeSessionCookie(service *Service, value string) error {
	service.session.SetCookies(nil, []*http.Cookie{
		{Name: "JSESSIONID", Value: value, Path: "/academic"},
	})
	return service.session.Save()
}
