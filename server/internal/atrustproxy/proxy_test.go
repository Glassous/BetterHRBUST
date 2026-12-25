package atrustproxy

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"
	"time"

	"github.com/gin-gonic/gin"
)

func TestATrustProxySessionIsolationAndSSRFGuard(t *testing.T) {
	gin.SetMode(gin.TestMode)

	var portalOrigin, academicOrigin string
	var logoutCalled bool

	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/login":
			svc := r.URL.Query().Get("service")
			if r.Method == http.MethodGet {
				_, _ = w.Write([]byte(`<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>`))
				return
			}
			_ = r.ParseForm()
			http.Redirect(w, r, svc+"&ticket=ST-"+r.FormValue("username"), http.StatusFound)
		default:
			http.NotFound(w, r)
		}
	}))
	defer casSrv.Close()

	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/passport/v1/public/authConfig":
			_ = json.NewEncoder(w).Encode(map[string]any{"code": 0, "data": map[string]any{"csrfToken": "c1", "isLogin": 1}})
		case "/passport/v1/auth/cas":
			tkt := r.URL.Query().Get("ticket")
			http.SetCookie(w, &http.Cookie{Name: "sid", Value: "sid-" + tkt, Path: "/"})
			http.SetCookie(w, &http.Cookie{Name: "sid.sig", Value: "sig-" + tkt, Path: "/"})
			http.Redirect(w, r, "/portal/shortcut.html?data="+url.QueryEscape(`{"ticket":"env1"}`), http.StatusFound)
		case "/controller/v1/public/reportEnv":
			_, _ = w.Write([]byte(`{"code":0,"message":"OK"}`))
		case "/passport/v1/auth/authCheck":
			_, _ = w.Write([]byte(`{"code":0,"data":{"onlineInfo":{"isOnline":true}}}`))
		case "/controller/v1/public/verify":
			sid, _ := r.Cookie("sid")
			if sid == nil {
				http.Redirect(w, r, portalOrigin+"/portal/shortcut.html?dest=login", http.StatusFound)
				return
			}
			http.Redirect(w, r, academicOrigin+"/academic/?sdpAppCode="+sid.Value, http.StatusFound)
		case "/passport/v1/auth/logout":
			logoutCalled = true
			_, _ = w.Write([]byte(`{"code":0,"message":"OK"}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer portalSrv.Close()
	portalOrigin = portalSrv.URL

	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if code := r.URL.Query().Get("sdpAppCode"); code != "" {
			http.SetCookie(w, &http.Cookie{Name: "sdp_user_token", Value: "tok-" + code, Path: "/"})
			http.Redirect(w, r, "/academic/", http.StatusFound)
			return
		}
		tok, err := r.Cookie("sdp_user_token")
		if err != nil {
			http.Redirect(w, r, portalOrigin+"/controller/v1/public/verify?t=1", http.StatusFound)
			return
		}
		_, _ = w.Write([]byte("OK:" + tok.Value + ":" + r.URL.Path))
	}))
	defer acadSrv.Close()
	academicOrigin = acadSrv.URL

	engine := gin.New()
	h := New(Config{
		PortalOrigin:   portalSrv.URL,
		CASOrigin:      casSrv.URL,
		AcademicOrigin: acadSrv.URL,
	})
	h.RegisterRoutes(engine)

	// CSRF 防护：跨站 Origin 即使附带 X-Requested-With 也必须被 403 拒绝
	for _, endpoint := range []string{"/__atrust/login", "/__atrust/check", "/__atrust/logout"} {
		wCSRF := httptest.NewRecorder()
		reqCSRF := httptest.NewRequest(http.MethodPost, endpoint, strings.NewReader(`{}`))
		reqCSRF.Host = "better.example.com"
		reqCSRF.Header.Set("Origin", "https://evil.example")
		reqCSRF.Header.Set("X-Requested-With", "XMLHttpRequest")
		engine.ServeHTTP(wCSRF, reqCSRF)
		if wCSRF.Code != http.StatusForbidden {
			t.Fatalf("expected 403 CSRF rejection on %s, got %d %s", endpoint, wCSRF.Code, wCSRF.Body.String())
		}
	}

	// 用户 A 登录 aTrust
	loginBody, _ := json.Marshal(map[string]string{"username": "userA", "password": "pwA"})
	wA := httptest.NewRecorder()
	reqA := httptest.NewRequest(http.MethodPost, "/__atrust/login", bytes.NewReader(loginBody))
	reqA.Header.Set("Content-Type", "application/json")
	reqA.Header.Set("X-Requested-With", "XMLHttpRequest")
	engine.ServeHTTP(wA, reqA)
	if wA.Code != http.StatusOK {
		t.Fatalf("userA login failed: %d %s", wA.Code, wA.Body.String())
	}
	var cookieA *http.Cookie
	for _, ck := range wA.Result().Cookies() {
		if ck.Name == SessionCookieName {
			cookieA = ck
		}
	}
	if cookieA == nil || !cookieA.HttpOnly {
		t.Fatalf("expected HttpOnly %s cookie, got %+v", SessionCookieName, cookieA)
	}

	// 用户 A 通过 /academic/ 和 /homepage/ 访问应携带自己的 sdp_user_token
	for _, p := range []string{"/academic/showPersonalInfo.do", "/homepage/infoSingleArticle.do"} {
		w := httptest.NewRecorder()
		req := httptest.NewRequest(http.MethodGet, p, nil)
		req.AddCookie(cookieA)
		req.Header.Set(AcademicBaseHeader, academicOrigin+"/academic/")
		engine.ServeHTTP(w, req)
		if w.Code != http.StatusOK || !strings.Contains(w.Body.String(), "tok-sid-ST-userA") {
			t.Fatalf("userA proxy %s failed: %d %s", p, w.Code, w.Body.String())
		}
	}

	// 用户 B（未登录，无 Cookie）绝对不能借用用户 A 的会话 → 必须返回 511 + VPNExpiredHeader
	wB := httptest.NewRecorder()
	reqB := httptest.NewRequest(http.MethodGet, "/academic/showPersonalInfo.do", nil)
	reqB.Header.Set(AcademicBaseHeader, academicOrigin+"/academic/")
	engine.ServeHTTP(wB, reqB)
	if wB.Code != http.StatusNetworkAuthenticationRequired || wB.Header().Get(VPNExpiredHeader) != "1" {
		t.Fatalf("expected userB rejected with 511 + VPN expired header, got %d %s", wB.Code, wB.Body.String())
	}

	// SSRF 防护：任意外部主机必须被 403 拒绝
	wSSRF := httptest.NewRecorder()
	reqSSRF := httptest.NewRequest(http.MethodGet, "/academic/evil", nil)
	reqSSRF.AddCookie(cookieA)
	reqSSRF.Header.Set(AcademicBaseHeader, "http://169.254.169.254/latest/meta-data/")
	engine.ServeHTTP(wSSRF, reqSSRF)
	if wSSRF.Code != http.StatusForbidden {
		t.Fatalf("expected 403 SSRF rejection, got %d", wSSRF.Code)
	}

	// 退出登录应尽力通知上游门户并销毁本地代理会话
	wOut := httptest.NewRecorder()
	reqOut := httptest.NewRequest(http.MethodPost, "/__atrust/logout", nil)
	reqOut.Header.Set("X-Requested-With", "BetterHRBUST")
	reqOut.AddCookie(cookieA)
	engine.ServeHTTP(wOut, reqOut)
	if wOut.Code != http.StatusOK {
		t.Fatalf("logout failed: %d %s", wOut.Code, wOut.Body.String())
	}
	if !logoutCalled {
		t.Fatalf("expected best-effort upstream portal logout to be called")
	}
	wAfter := httptest.NewRecorder()
	reqAfter := httptest.NewRequest(http.MethodGet, "/academic/showPersonalInfo.do", nil)
	reqAfter.AddCookie(cookieA)
	reqAfter.Header.Set(AcademicBaseHeader, academicOrigin+"/academic/")
	engine.ServeHTTP(wAfter, reqAfter)
	if wAfter.Code != http.StatusNetworkAuthenticationRequired {
		t.Fatalf("expected logged-out cookie to receive 511, got %d", wAfter.Code)
	}
}

func TestEncryptCASPasswordEmptySaltFailsClosed(t *testing.T) {
	if _, err := encryptCASPassword("secret123", ""); err == nil {
		t.Fatalf("expected error for empty salt")
	}
	if _, err := encryptCASPassword("secret123", "   "); err == nil {
		t.Fatalf("expected error for whitespace salt")
	}
}

func TestNewLoginClearsStaleMFA(t *testing.T) {
	gin.SetMode(gin.TestMode)
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/authserver/login" && r.Method == http.MethodGet {
			_, _ = w.Write([]byte(`<form id="pwdFromId"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e1"></form>`))
			return
		}
		if r.URL.Path == "/authserver/login" && r.Method == http.MethodPost {
			w.WriteHeader(http.StatusUnauthorized)
			_, _ = w.Write([]byte(`<div id="showErrorTip">密码错误</div>`))
			return
		}
		http.NotFound(w, r)
	}))
	defer casSrv.Close()

	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_ = json.NewEncoder(w).Encode(map[string]any{"code": 0, "data": map[string]any{"csrfToken": "c1"}})
	}))
	defer portalSrv.Close()

	engine := gin.New()
	h := New(Config{PortalOrigin: portalSrv.URL, CASOrigin: casSrv.URL, AcademicOrigin: portalSrv.URL})
	h.RegisterRoutes(engine)

	// 预先注入残留的 userA MFA 状态
	sid := "stale-mfa-sid"
	sess := &userSession{
		id:         sid,
		clientIP:   "127.0.0.1",
		lastActive: time.Now(),
		gwJar:      newScopedJar(),
		casJar:     newScopedJar(),
		mfa:        &mfaChallenge{Username: "userA", ReAuthType: "3", Service: portalSrv.URL},
		challenge:  &loginChallenge{ServiceURL: portalSrv.URL, LoginURL: casSrv.URL + "/authserver/login", Salt: "abcdef1234567890", Execution: "e1"},
	}
	h.sessions[sid] = sess

	w := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodPost, "/__atrust/login", strings.NewReader(`{"username":"userB","password":"wrong"}`))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("X-Requested-With", "BetterHRBUST")
	req.AddCookie(&http.Cookie{Name: SessionCookieName, Value: sid})
	engine.ServeHTTP(w, req)

	if sess.mfa != nil {
		t.Fatalf("expected stale s.mfa to be cleared on new login, got %+v", sess.mfa)
	}
}

func TestCaptchaDoesNotEvictAuthenticatedSession(t *testing.T) {
	gin.SetMode(gin.TestMode)
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html") // 故意返回非图片 MIME 测试清洗
		_, _ = w.Write([]byte("fake-png-bytes"))
	}))
	defer casSrv.Close()

	engine := gin.New()
	h := New(Config{
		PortalOrigin:      casSrv.URL,
		CASOrigin:         casSrv.URL,
		AcademicOrigin:    casSrv.URL,
		MaxSessions:       2,
		MaxUnauthPerIP:    2,
		MaxUnauthSessions: 1,
	})
	h.RegisterRoutes(engine)

	// 两个已认证会话占满容量
	for _, id := range []string{"auth-1", "auth-2"} {
		h.sessions[id] = &userSession{
			id:            id,
			clientIP:      "10.0.0.1",
			authenticated: true,
			lastActive:    time.Now(),
			gwJar:         newScopedJar(),
			casJar:        newScopedJar(),
		}
	}

	w := httptest.NewRecorder()
	req := httptest.NewRequest(http.MethodGet, "/__atrust/captcha", nil)
	engine.ServeHTTP(w, req)
	if w.Code != http.StatusTooManyRequests {
		t.Fatalf("expected captcha to fail with 429 instead of evicting authenticated session, got %d", w.Code)
	}
	if h.sessions["auth-1"] == nil || h.sessions["auth-2"] == nil {
		t.Fatalf("authenticated sessions must not be evicted by unauthenticated captcha request")
	}

	// 若仍有未认证槽位，则只允许替换未认证会话，并验证 captcha Content-Type 清洗
	delete(h.sessions, "auth-2")
	wCap := httptest.NewRecorder()
	reqCap := httptest.NewRequest(http.MethodGet, "/__atrust/captcha", nil)
	engine.ServeHTTP(wCap, reqCap)
	if wCap.Code != http.StatusOK {
		t.Fatalf("expected captcha success, got %d %s", wCap.Code, wCap.Body.String())
	}
	if !strings.Contains(wCap.Body.String(), "data:image/png;base64,") {
		t.Fatalf("expected non-image captcha MIME sanitized to image/png, got %s", wCap.Body.String())
	}
	if h.sessions["auth-1"] == nil {
		t.Fatalf("authenticated session auth-1 must remain intact")
	}
}

func TestSecurityHeadersBodySizeAndCookieIsolation(t *testing.T) {
	gin.SetMode(gin.TestMode)
	var seenCookie string
	var seenBodyLen int
	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		seenCookie = r.Header.Get("Cookie")
		buf := new(bytes.Buffer)
		_, _ = buf.ReadFrom(r.Body)
		seenBodyLen = buf.Len()
		switch r.URL.Path {
		case "/academic/svg.svg":
			w.Header().Set("Content-Type", "image/svg+xml")
			_, _ = w.Write([]byte(`<svg xmlns="http://www.w3.org/2000/svg"></svg>`))
		case "/academic/page.do":
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			w.Header().Set("Connection", "X-Hop-Secret")
			w.Header().Set("X-Hop-Secret", "should-be-stripped")
			_, _ = w.Write([]byte("<html><body>ok</body></html>"))
		case "/academic/redir":
			http.Redirect(w, r, "http://jwzx.hrbust.edu.cn/homepage/index.do?a=1", http.StatusFound)
		default:
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"ok":true}`))
		}
	}))
	defer acadSrv.Close()

	engine := gin.New()
	h := New(Config{
		PortalOrigin:   acadSrv.URL,
		CASOrigin:      acadSrv.URL,
		AcademicOrigin: acadSrv.URL,
	})
	h.RegisterRoutes(engine)

	sid := "sec-sid"
	s := &userSession{
		id:            sid,
		authenticated: true,
		lastActive:    time.Now(),
		gwJar:         newScopedJar(),
		casJar:        newScopedJar(),
	}
	u, _ := url.Parse(acadSrv.URL)
	s.gwJar.SetCookies(u, []*http.Cookie{{Name: "sdp_user_token", Value: "gw-tok", Path: "/"}})
	h.sessions[sid] = s

	// HTML 与 SVG 必须携带 nosniff + CSP sandbox + X-Frame-Options: DENY，且剥离 Connection 列出的 hop-by-hop 头
	for _, p := range []string{"/academic/page.do", "/academic/svg.svg"} {
		w := httptest.NewRecorder()
		req := httptest.NewRequest(http.MethodGet, p, nil)
		req.AddCookie(&http.Cookie{Name: SessionCookieName, Value: sid})
		req.AddCookie(&http.Cookie{Name: "bh_admin_token", Value: "secret-admin-jwt"})
		req.AddCookie(&http.Cookie{Name: "JSESSIONID", Value: "acad-jsid"})
		req.Header.Set(AcademicBaseHeader, acadSrv.URL+"/academic/")
		engine.ServeHTTP(w, req)
		if w.Code != http.StatusOK {
			t.Fatalf("%s expected 200, got %d", p, w.Code)
		}
		if w.Header().Get("X-Content-Type-Options") != "nosniff" {
			t.Fatalf("%s missing nosniff header", p)
		}
		if w.Header().Get("Content-Security-Policy") != "sandbox allow-forms" {
			t.Fatalf("%s missing CSP sandbox header, got %q", p, w.Header().Get("Content-Security-Policy"))
		}
		if w.Header().Get("X-Frame-Options") != "DENY" {
			t.Fatalf("%s missing X-Frame-Options DENY", p)
		}
		if w.Header().Get("X-Hop-Secret") != "" {
			t.Fatalf("%s should strip hop-by-hop header listed in Connection", p)
		}
		if strings.Contains(seenCookie, "bh_admin_token") || strings.Contains(seenCookie, SessionCookieName) {
			t.Fatalf("unrelated app/proxy cookies leaked upstream: %q", seenCookie)
		}
		if !strings.Contains(seenCookie, "JSESSIONID=acad-jsid") || !strings.Contains(seenCookie, "sdp_user_token=gw-tok") {
			t.Fatalf("expected JSESSIONID and gateway cookie forwarded, got %q", seenCookie)
		}
	}

	// 跨前缀 302 重定向 (/academic -> /homepage) 应改写为本地相对路径
	wRedir := httptest.NewRecorder()
	reqRedir := httptest.NewRequest(http.MethodGet, "/academic/redir", nil)
	reqRedir.AddCookie(&http.Cookie{Name: SessionCookieName, Value: sid})
	reqRedir.Header.Set(AcademicBaseHeader, acadSrv.URL+"/academic/")
	engine.ServeHTTP(wRedir, reqRedir)
	if got := wRedir.Header().Get("Location"); got != "/homepage/index.do?a=1" {
		t.Fatalf("expected cross-prefix redirect rewritten to /homepage/index.do?a=1, got %q", got)
	}

	// > 32KB 请求体在代理路由正常工作
	bigOK := bytes.Repeat([]byte("a"), 48*1024)
	wBig := httptest.NewRecorder()
	reqBig := httptest.NewRequest(http.MethodPost, "/academic/upload.do", bytes.NewReader(bigOK))
	reqBig.AddCookie(&http.Cookie{Name: SessionCookieName, Value: sid})
	reqBig.Header.Set(AcademicBaseHeader, acadSrv.URL+"/academic/")
	engine.ServeHTTP(wBig, reqBig)
	if wBig.Code != http.StatusOK || seenBodyLen != len(bigOK) {
		t.Fatalf("expected 48KB proxy request OK, got status=%d forwarded=%d", wBig.Code, seenBodyLen)
	}

	// > 12MB 请求体返回 413
	tooBig := bytes.Repeat([]byte("b"), int(maxUpstreamBodyBytes)+1)
	w413 := httptest.NewRecorder()
	req413 := httptest.NewRequest(http.MethodPost, "/academic/upload.do", bytes.NewReader(tooBig))
	req413.AddCookie(&http.Cookie{Name: SessionCookieName, Value: sid})
	req413.Header.Set(AcademicBaseHeader, acadSrv.URL+"/academic/")
	engine.ServeHTTP(w413, req413)
	if w413.Code != http.StatusRequestEntityTooLarge {
		t.Fatalf("expected 413 for >12MB request body, got %d", w413.Code)
	}

	// 缺少 Origin + Referer 且无 X-Requested-With 必须返回 403；Origin: null 也必须返回 403
	wNoHdr := httptest.NewRecorder()
	reqNoHdr := httptest.NewRequest(http.MethodPost, "/__atrust/check", strings.NewReader(`{}`))
	engine.ServeHTTP(wNoHdr, reqNoHdr)
	if wNoHdr.Code != http.StatusForbidden {
		t.Fatalf("expected 403 when Origin, Referer, and X-Requested-With are all absent, got %d", wNoHdr.Code)
	}
	wNull := httptest.NewRecorder()
	reqNull := httptest.NewRequest(http.MethodPost, "/__atrust/check", strings.NewReader(`{}`))
	reqNull.Header.Set("Origin", "null")
	engine.ServeHTTP(wNull, reqNull)
	if wNull.Code != http.StatusForbidden {
		t.Fatalf("expected 403 for Origin: null, got %d", wNull.Code)
	}
}

func TestAllowedRedirectRejectsHTTPDowngradeAndWeirdPorts(t *testing.T) {
	h := New(Config{})
	cases := []struct {
		raw  string
		want bool
	}{
		{"https://auth.hrbust.edu.cn/authserver/login", true},
		{"https://atrust.hrbust.edu.cn/passport/v1/auth/cas", true},
		{"http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/", true},
		{"http://auth.hrbust.edu.cn/authserver/login", false},
		{"http://atrust.hrbust.edu.cn/passport/v1/auth/cas", false},
		{"https://auth.hrbust.edu.cn:8443/authserver/login", false},
		{"http://evil.atrust.hrbust.edu.cn:9999/", false},
		{"https://evil.example.com/", false},
	}
	for _, tc := range cases {
		u, err := url.Parse(tc.raw)
		if err != nil {
			t.Fatalf("parse %s: %v", tc.raw, err)
		}
		if got := h.isAllowedRedirectURL(u); got != tc.want {
			t.Fatalf("isAllowedRedirectURL(%s) = %v, want %v", tc.raw, got, tc.want)
		}
	}
}

func TestAuthCheckIsOnlineFalseFails(t *testing.T) {
	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/passport/v1/auth/cas":
			http.Redirect(w, r, "/portal/shortcut.html", http.StatusFound)
		case "/passport/v1/public/authConfig":
			_, _ = w.Write([]byte(`{"code":0,"data":{"csrfToken":"c1"}}`))
		case "/passport/v1/auth/authCheck":
			_, _ = w.Write([]byte(`{"code":0,"data":{"nextService":"secondAuth","onlineInfo":{"isOnline":false}}}`))
		default:
			http.NotFound(w, r)
		}
	}))
	defer portalSrv.Close()

	h := New(Config{PortalOrigin: portalSrv.URL, CASOrigin: portalSrv.URL, AcademicOrigin: portalSrv.URL})
	s := &userSession{gwJar: newScopedJar(), casJar: newScopedJar()}
	if err := h.completeATrustCallback(t.Context(), s, portalSrv.URL+"/passport/v1/auth/cas?ticket=1", "u1"); err == nil {
		t.Fatalf("expected error when authCheck returns isOnline: false")
	}
}

func TestNormalizeDomainIPv6(t *testing.T) {
	if got := normalizeDomain("[::1]:8080"); got != "::1" {
		t.Fatalf("normalizeDomain([::1]:8080) = %q, want ::1", got)
	}
	if got := normalizeDomain("::1"); got != "::1" {
		t.Fatalf("normalizeDomain(::1) = %q, want ::1", got)
	}
	if got := normalizeDomain("JWZX.HRBUST.EDU.CN:80"); got != "jwzx.hrbust.edu.cn" {
		t.Fatalf("normalizeDomain host:port = %q", got)
	}
}
