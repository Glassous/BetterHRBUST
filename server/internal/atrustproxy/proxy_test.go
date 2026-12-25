package atrustproxy

import (
	"bytes"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"testing"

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
