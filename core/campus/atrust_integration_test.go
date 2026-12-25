package campus

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"testing"
	"time"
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
