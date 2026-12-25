package campus

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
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
