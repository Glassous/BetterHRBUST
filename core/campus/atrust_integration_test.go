package campus

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/atrust"
)

func TestNormalizeBaseHandlesATrustHost(t *testing.T) {
	cases := map[string]string{
		"jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn":                          ATrustBaseURL,
		"jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080":                     ATrustBaseURL,
		"https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn/academic/":        ATrustBaseURL,
		"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn/academic/":         ATrustBaseURL,
		"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/homepage/x":   ATrustBaseURL,
		"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/foo": ATrustBaseURL,
	}
	for raw, want := range cases {
		got, err := NormalizeBase(raw)
		if err != nil {
			t.Fatalf("NormalizeBase(%q) failed: %v", raw, err)
		}
		if got != want {
			t.Fatalf("NormalizeBase(%q) = %q, want %q", raw, got, want)
		}
		if !IsATrustBase(got) {
			t.Fatalf("IsATrustBase(%q) should be true", got)
		}
	}
}

func TestSessionIgnoresHomepageAndGatewayCookies(t *testing.T) {
	sess := OpenSession(t.TempDir(), time.Now)
	acadURL, _ := url.Parse(ATrustBaseURL + "showPersonalInfo.do")
	homeURL, _ := url.Parse("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/homepage/index.do")

	sess.SetCookies(acadURL, []*http.Cookie{
		{Name: "JSESSIONID", Value: "acad-1", Path: "/academic"},
		{Name: "sdp_user_token", Value: "tok-1", Path: "/"},
	})
	sess.SetCookies(homeURL, []*http.Cookie{
		{Name: "JSESSIONID", Value: "home-clobber", Path: "/homepage"},
	})

	cks := sess.Cookies(acadURL)
	if len(cks) != 1 || cks[0].Name != "JSESSIONID" || cks[0].Value != "acad-1" {
		t.Fatalf("expected only academic JSESSIONID=acad-1, got %+v", cks)
	}
}

func TestClientWithGatewayAndLogoutIsolation(t *testing.T) {
	var sawToken, sawAcad bool
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if ck, err := r.Cookie("sdp_user_token"); err == nil && ck.Value == "gw-token-1" {
			sawToken = true
		}
		if ck, err := r.Cookie("JSESSIONID"); err == nil && ck.Value == "acad-jsid-1" {
			sawAcad = true
		}
		switch r.URL.Path {
		case "/academic/ok.do":
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte("<html><body>OK</body></html>"))
		case "/academic/shell.do":
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte(`<html><head><title>Loading...</title><script src="/portal/shortcut_main.js"></script></head></html>`))
		case "/homepage/infoSingleArticle.do":
			if ck, err := r.Cookie("sdp_user_token"); err != nil || ck.Value != "gw-token-1" {
				w.Header().Set("Content-Type", "text/html; charset=utf-8")
				_, _ = w.Write([]byte(`<html><head><script src="/portal/shortcut_api.js"></script></head></html>`))
				return
			}
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte(`<html><head><title>校历通知</title></head><body><div id="article"><p>正文内容</p></div></body></html>`))
		default:
			w.WriteHeader(http.StatusOK)
		}
	}))
	defer srv.Close()

	dir := t.TempDir()
	svc := NewService(dir, time.Now)
	svc.ATrustSession().SetHosts("127.0.0.1", "127.0.0.1")
	svc.ATrustSession().SetEndpoints(srv.URL, srv.URL+"/academic/")
	if err := svc.SetBaseURL(srv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}
	u, _ := url.Parse(srv.URL + "/academic/")
	svc.ATrustSession().SetCookies(u, []*http.Cookie{
		{Name: "sdp_user_token", Value: "gw-token-1", Path: "/"},
	})
	_ = svc.ATrustSession().Save("test")
	svc.session.SetCookies(u, []*http.Cookie{
		{Name: "JSESSIONID", Value: "acad-jsid-1", Path: "/academic"},
	})
	_ = svc.session.Save()

	ctx := context.Background()
	resp, err := svc.clientFor().Get(ctx, "ok.do")
	if err != nil {
		t.Fatalf("client GET ok.do failed: %v", err)
	}
	if resp.Status != http.StatusOK || !sawToken || !sawAcad {
		t.Fatalf("expected both sdp_user_token and JSESSIONID sent: sawToken=%v sawAcad=%v", sawToken, sawAcad)
	}

	// 返回门户加载壳页应识别为 ErrVPNExpired
	if _, err := svc.clientFor().Get(ctx, "shell.do"); !errors.Is(err, ErrVPNExpired) {
		t.Fatalf("expected ErrVPNExpired on portal shell, got %v", err)
	}

	// 门户接口通过 PortalContext 携带 sdp_user_token 可正常获取正文
	art, err := FetchPortalArticle(svc.PortalContext(ctx), svc.BaseURL(), "416")
	if err != nil {
		t.Fatalf("FetchPortalArticle with PortalContext failed: %v", err)
	}
	if art.Title == "" {
		t.Fatalf("expected parsed portal title, got %+v", art)
	}

	// 未携带 PortalContext 时被模拟成壳页，返回 ErrVPNExpired
	if _, err := FetchPortalArticle(ctx, svc.BaseURL(), "416"); !errors.Is(err, ErrVPNExpired) {
		t.Fatalf("expected ErrVPNExpired without gateway cookies, got %v", err)
	}

	// 退出教务只清 academic-session.json，绝不能清除 atrust-session.json
	if err := svc.Logout(ctx); err != nil {
		t.Fatalf("Logout failed: %v", err)
	}
	if svc.session.HasCookies() {
		t.Fatal("academic session should be cleared after Logout")
	}
	if !svc.ATrustSession().HasWebProxyToken() {
		t.Fatal("aTrust gateway session must remain connected after academic Logout")
	}
}

func TestPostAndGetVerifyLoopReturnErrVPNExpired(t *testing.T) {
	var sawGetOnPostPath atomic.Bool
	var portalOrigin string
	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/controller/v1/public/verify" {
			http.Redirect(w, r, r.URL.Query().Get("back"), http.StatusFound)
			return
		}
		http.NotFound(w, r)
	}))
	defer portalSrv.Close()
	portalOrigin = portalSrv.URL

	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/academic/submit.do" {
			if r.Method == http.MethodGet {
				sawGetOnPostPath.Store(true)
			}
			http.Redirect(w, r, portalOrigin+"/controller/v1/public/verify?back="+url.QueryEscape(r.URL.String()), http.StatusFound)
			return
		}
		// GET 无限重定向回 /verify 直到触达重定向上限
		http.Redirect(w, r, portalOrigin+"/controller/v1/public/verify?back="+url.QueryEscape("http://"+r.Host+r.URL.RequestURI()), http.StatusFound)
	}))
	defer acadSrv.Close()

	svc := NewService(t.TempDir(), time.Now)
	svc.ATrustSession().SetHosts("127.0.0.1", "127.0.0.1")
	if err := svc.SetBaseURL(acadSrv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}

	ctx := context.Background()
	if _, err := svc.clientFor().PostForm(ctx, "submit.do", url.Values{"k": {"v"}}); !errors.Is(err, ErrVPNExpired) {
		t.Fatalf("POST -> /verify should return ErrVPNExpired, got %v", err)
	}
	if sawGetOnPostPath.Load() {
		t.Fatal("POST -> /verify must not silently downgrade to GET")
	}
	if _, err := svc.clientFor().Get(ctx, "loop.do"); !errors.Is(err, ErrVPNExpired) {
		t.Fatalf("GET /verify redirect loop should return ErrVPNExpired, got %v", err)
	}
}

func TestLegacyGatewayCookieDoesNotShadowFreshToken(t *testing.T) {
	dir := t.TempDir()
	// 模拟旧版 academic-session.json 里残留过期 sdp_user_token 与 /homepage Cookie
	acadPath := filepath.Join(dir, SessionFileName)
	legacy := `{"version":1,"origin":"http://jwzx.hrbust.edu.cn","source":"tui","cookies":[
		{"name":"sdp_user_token","value":"stale-legacy-tok","path":"/","host":"127.0.0.1"},
		{"name":"JSESSIONID","value":"home-bad","path":"/homepage","host":"127.0.0.1"},
		{"name":"JSESSIONID","value":"acad-good","path":"/academic","host":"127.0.0.1"}
	]}`
	if err := os.WriteFile(acadPath, []byte(legacy), 0o600); err != nil {
		t.Fatal(err)
	}
	sess := OpenSession(dir, time.Now)
	u, _ := url.Parse("http://127.0.0.1/academic/ok.do")
	for _, ck := range sess.Cookies(u) {
		if ck.Name == "sdp_user_token" {
			t.Fatalf("reload should strip gateway-only cookie from academic session, got %+v", ck)
		}
		if ck.Name == "JSESSIONID" && ck.Value == "home-bad" {
			t.Fatalf("reload should strip /homepage cookie, got %+v", ck)
		}
	}

	// 再验证 academicGatewayJar.Cookies 直接注入脏数据时也优先 gw
	sess.mu.Lock()
	sess.jar[jarKey("127.0.0.1", "sdp_user_token")] = StoredCookie{Name: "sdp_user_token", Value: "stale-direct", Path: "/", Host: "127.0.0.1"}
	sess.mu.Unlock()
	gw := atrust.OpenSession(dir, time.Now)
	gw.SetHosts("127.0.0.1", "127.0.0.1")
	gw.SetCookies(u, []*http.Cookie{{Name: "sdp_user_token", Value: "fresh-gw-tok", Path: "/"}})
	jar := &academicGatewayJar{academic: sess, gateway: gw, academicHost: "127.0.0.1"}
	var gotTok string
	for _, ck := range jar.Cookies(u) {
		if ck.Name == "sdp_user_token" {
			gotTok = ck.Value
		}
	}
	if gotTok != "fresh-gw-tok" {
		t.Fatalf("expected fresh-gw-tok to win over legacy academic entry, got %q", gotTok)
	}
}

func TestNormalizeBasePreservesExplicitHTTPS443(t *testing.T) {
	got, err := NormalizeBase("https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:443/academic/")
	if err != nil {
		t.Fatalf("NormalizeBase failed: %v", err)
	}
	want := "https://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:443/academic/"
	if got != want {
		t.Fatalf("got %q, want %q", got, want)
	}
}

func TestNilServicePortalHTTPClient(t *testing.T) {
	var svc *Service
	if cli := svc.PortalHTTPClient(); cli == nil {
		t.Fatal("expected non-nil http.Client even when Service is nil")
	}
}

func TestProxyDomainInAcademicURLDoesNotExpireVPN(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/academic/showPersonalInfo.do" {
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte("<p>profile</p>"))
			return
		}
		http.NotFound(w, r)
	}))
	defer srv.Close()

	svc := NewService(t.TempDir(), time.Now)
	svc.ATrustSession().SetHosts(atrust.DefaultPortalHost, "127.0.0.1")
	if err := svc.SetBaseURL(srv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}

	resp, err := svc.clientFor().Get(context.Background(), "showPersonalInfo.do?from="+atrust.DefaultAcademicHost)
	if err != nil {
		t.Fatalf("unexpected error for proxy domain in academic URL: %v", err)
	}
	if resp.HTML != "<p>profile</p>" {
		t.Fatalf("got HTML %q, want %q", resp.HTML, "<p>profile</p>")
	}
	if atrust.IsPortalLoginURL(atrust.DefaultAcademicBaseURL + "showPersonalInfo.do") {
		t.Fatal("normal academic webproxy URL must not be classified as portal login URL")
	}
}

func TestProxyLoginKeepsCookieWithoutVisitingUntrustedLandingPage(t *testing.T) {
	var posts atomic.Int32
	var landingHits atomic.Int32
	landingSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		landingHits.Add(1)
		http.Error(w, "should not visit", http.StatusInternalServerError)
	}))
	defer landingSrv.Close()

	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/academic/j_acegi_security_check":
			posts.Add(1)
			http.SetCookie(w, &http.Cookie{Name: "JSESSIONID", Value: "fresh", Path: "/academic"})
			http.Redirect(w, r, landingSrv.URL+"/landing", http.StatusFound)
		case "/academic/showPersonalInfo.do":
			ck, _ := r.Cookie("JSESSIONID")
			val := ""
			if ck != nil {
				val = ck.Name + "=" + ck.Value
			}
			_, _ = w.Write([]byte(val))
		default:
			http.NotFound(w, r)
		}
	}))
	defer acadSrv.Close()

	svc := NewService(t.TempDir(), time.Now)
	if err := svc.SetBaseURL(acadSrv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}
	client := svc.clientFor()
	if _, err := client.PostForm(context.Background(), loginFormPath, url.Values{
		"j_username": {"test"},
		"j_password": {"test"},
		"j_captcha":  {"1234"},
	}); err != nil {
		t.Fatalf("login POST failed: %v", err)
	}
	resp, err := client.Get(context.Background(), "showPersonalInfo.do")
	if err != nil {
		t.Fatalf("showPersonalInfo.do failed: %v", err)
	}
	if resp.HTML != "JSESSIONID=fresh" {
		t.Fatalf("got cookie %q, want JSESSIONID=fresh", resp.HTML)
	}
	if posts.Load() != 1 {
		t.Fatalf("posts = %d, want 1", posts.Load())
	}
	if landingHits.Load() != 0 {
		t.Fatalf("landingHits = %d, want 0", landingHits.Load())
	}
}

func TestProxyLoginStillReadsLoginErrorsFromLoginJsp(t *testing.T) {
	var loginHits atomic.Int32
	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/academic/j_acegi_security_check":
			http.Redirect(w, r, "/academic/common/security/login.jsp;jsessionid=ABC?login_error=1", http.StatusFound)
		case "/academic/common/security/login.jsp;jsessionid=ABC":
			loginHits.Add(1)
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte(`<html><body><form action="j_acegi_security_check"><input name="j_captcha"></form><div>密码错误</div></body></html>`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer acadSrv.Close()

	svc := NewService(t.TempDir(), time.Now)
	if err := svc.SetBaseURL(acadSrv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}
	_, err := svc.Login(context.Background(), LoginRequest{
		Username: "2023000001",
		Password: "wrong",
		Captcha:  "1234",
	})
	if err == nil || !strings.Contains(err.Error(), "学号或密码错误") {
		t.Fatalf("expected password error from login.jsp, got %v", err)
	}
	if loginHits.Load() != 1 {
		t.Fatalf("loginHits = %d, want 1", loginHits.Load())
	}
}

func TestProxyLoginDoesNotHideGatewayExpiryOrReplayCredentials(t *testing.T) {
	type redirectCase struct {
		code     int
		location string
		wantVPN  bool
	}
	cases := []redirectCase{
		{http.StatusFound, atrust.DefaultPortalOrigin + "/portal/#!/login", true},
		{http.StatusFound, atrust.DefaultCASOrigin + "/authserver/login", true},
		{http.StatusFound, atrust.DefaultPortalOrigin + "/controller/v1/public/verify", true},
		{http.StatusTemporaryRedirect, "/academic/index_new.jsp", false},
		{http.StatusPermanentRedirect, "/academic/index_new.jsp", false},
	}

	var posts atomic.Int32
	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		idx := int(posts.Add(1)) - 1
		tc := cases[idx]
		w.Header().Set("Location", tc.location)
		w.WriteHeader(tc.code)
	}))
	defer acadSrv.Close()

	svc := NewService(t.TempDir(), time.Now)
	svc.ATrustSession().SetHosts(atrust.DefaultPortalHost, "127.0.0.1")
	if err := svc.SetBaseURL(acadSrv.URL + "/academic/"); err != nil {
		t.Fatal(err)
	}

	client := svc.clientFor()
	for _, tc := range cases {
		_, err := client.PostForm(context.Background(), loginFormPath, url.Values{
			"j_username": {"test"},
			"j_password": {"test"},
			"j_captcha":  {"1234"},
		})
		if tc.wantVPN {
			if !errors.Is(err, ErrVPNExpired) {
				t.Fatalf("location %q: got err %v, want ErrVPNExpired", tc.location, err)
			}
		} else {
			if err == nil || !strings.Contains(err.Error(), "避免重复提交") {
				t.Fatalf("HTTP %d: got err %v, want 避免重复提交", tc.code, err)
			}
		}
	}
	if int(posts.Load()) != len(cases) {
		t.Fatalf("posts = %d, want %d", posts.Load(), len(cases))
	}
}

func TestSessionSharesJSessionIDBetweenOfficialAndATrustOnly(t *testing.T) {
	sess := OpenSession(t.TempDir(), time.Now)
	officialURL, _ := url.Parse(OfficialBaseURL + "showPersonalInfo.do")
	atrustURL, _ := url.Parse(ATrustBaseURL + "showPersonalInfo.do")
	mirrorURL, _ := url.Parse("https://mirror.example.edu.cn/academic/showPersonalInfo.do")

	sess.SetCookies(officialURL, []*http.Cookie{
		{Name: "JSESSIONID", Value: "campus-live-1", Path: "/academic"},
	})

	// 官方直连登录的 JSESSIONID 可在切到官方 aTrust 代理时复用
	gotATrust := sess.Cookies(atrustURL)
	if len(gotATrust) != 1 || gotATrust[0].Value != "campus-live-1" {
		t.Fatalf("expected official JSESSIONID reused on aTrust host, got %+v", gotATrust)
	}
	// 第三方自定义镜像绝不能拿到官方 JSESSIONID
	if gotMirror := sess.Cookies(mirrorURL); len(gotMirror) != 0 {
		t.Fatalf("custom mirror must NOT receive official JSESSIONID, got %+v", gotMirror)
	}
	// 一旦 aTrust 代理产生自己的新 JSESSIONID，优先使用本主机 Cookie
	sess.SetCookies(atrustURL, []*http.Cookie{
		{Name: "JSESSIONID", Value: "atrust-fresh-2", Path: "/academic"},
	})
	gotATrust2 := sess.Cookies(atrustURL)
	if len(gotATrust2) != 1 || gotATrust2[0].Value != "atrust-fresh-2" {
		t.Fatalf("expected own host JSESSIONID to win, got %+v", gotATrust2)
	}
}
