package app

import (
	"encoding/json"
	"image"
	"image/png"
	"net/http"
	"net/http/httptest"
	"net/url"
	"sync/atomic"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/config"
)

// Reuse the repository’s protocol fixture against the real desktop State
// entrypoints; this remains an isolated local network.
func TestDesktopLoginNativeATrustMFAStages(t *testing.T) {
	var (
		needCaptcha    atomic.Bool
		smsSent        atomic.Bool
		mfaVerified    atomic.Bool
		sidValid       atomic.Bool
		envReported    atomic.Bool
		authChecked    atomic.Bool
		tokenIssued    atomic.Bool
		mod1Missed     atomic.Bool
		portalOrigin   string
		academicOrigin string
	)
	needCaptcha.Store(true)

	// 1. Mock CAS server
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/login":
			service := r.URL.Query().Get("service")
			if r.Method == http.MethodGet {
				if mfaVerified.Load() {
					// 二次验证通过后直接 302 带 ST 票据回到 aTrust
					http.Redirect(w, r, service+"&ticket=ST-mock-12345", http.StatusFound)
					return
				}
				http.SetCookie(w, &http.Cookie{Name: "route", Value: "cas-node-1", Path: "/"})
				w.Header().Set("Content-Type", "text/html; charset=utf-8")
				_, _ = w.Write([]byte(`<html><body>
					<form id="pwdFromId" action="/authserver/login" method="post">
						<input type="hidden" id="pwdEncryptSalt" value="abcdef1234567890" />
						<input type="hidden" name="execution" value="e1s1" />
						<input type="hidden" name="lt" value="LT-1" />
					</form>
				</body></html>`))
				return
			}
			// POST /authserver/login
			_ = r.ParseForm()
			if needCaptcha.Load() && r.FormValue("captcha") != "ABCD" {
				w.Header().Set("Content-Type", "text/html; charset=utf-8")
				_, _ = w.Write([]byte(`<html><body>
					<span id="showErrorTip">验证码错误，请重新输入</span>
					<form id="pwdFromId" method="post">
						<input type="hidden" id="pwdEncryptSalt" value="abcdef1234567890" />
						<input type="hidden" name="execution" value="e1s2" />
						<input type="hidden" name="lt" value="LT-2" />
					</form>
				</body></html>`))
				return
			}
			// 密码与验证码通过，要求短信二次验证
			http.Redirect(w, r, "/authserver/reAuthCheck/reAuthLoginView.do?service="+url.QueryEscape(service), http.StatusFound)

		case "/authserver/checkNeedCaptcha.htl":
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]bool{"isNeed": needCaptcha.Load()})

		case "/authserver/getCaptcha.htl":
			w.Header().Set("Content-Type", "image/png")
			_ = png.Encode(w, image.NewRGBA(image.Rect(0, 0, 16, 8)))

		case "/authserver/reAuthCheck/reAuthLoginView.do":
			service := r.URL.Query().Get("service")
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte(`<html><body>
				<input id="username" value="138****5678" />
				<script>
					var reAuthParams = {"service":"` + service + `","reAuthType":"3","isMultifactor":"true"};
				</script>
			</body></html>`))

		case "/authserver/dynamicCode/getDynamicCodeByReauth.do":
			smsSent.Store(true)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"res":"success","mobile":"138****5678","returnMessage":"动态码已发送","codeTime":120}`))

		case "/authserver/reAuthCheck/reAuthSubmit.do":
			_ = r.ParseForm()
			w.Header().Set("Content-Type", "application/json")
			if r.FormValue("dynamicCode") != "654321" {
				_, _ = w.Write([]byte(`{"code":"reAuth_fail","msg":"短信验证码错误"}`))
				return
			}
			mfaVerified.Store(true)
			_, _ = w.Write([]byte(`{"code":"reAuth_success","msg":"认证成功"}`))

		default:
			http.NotFound(w, r)
		}
	}))
	defer casSrv.Close()

	// 2. Mock aTrust Portal server
	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/passport/v1/public/authConfig":
			// 复现真实网关行为：一旦已有 sid 且没带 mod=1，直接重置会话！
			if sidValid.Load() && r.URL.Query().Get("mod") != "1" {
				mod1Missed.Store(true)
				sidValid.Store(false)
			}
			isLogin := 0
			if sidValid.Load() && authChecked.Load() {
				isLogin = 1
			}
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]any{
				"code": 0,
				"data": map[string]any{
					"security": map[string]any{"csrfToken": "csrf-tok-999"},
					"isLogin":  isLogin,
				},
			})

		case "/passport/v1/auth/cas":
			if r.URL.Query().Get("ticket") != "ST-mock-12345" {
				http.Error(w, "bad ticket", http.StatusBadRequest)
				return
			}
			sidValid.Store(true)
			http.SetCookie(w, &http.Cookie{Name: "sid", Value: "sid-live", Path: "/"})
			http.SetCookie(w, &http.Cookie{Name: "sid.sig", Value: "sig-live", Path: "/"})
			http.SetCookie(w, &http.Cookie{Name: "straceid", Value: "trace-live", Path: "/"})
			scData := url.QueryEscape(`{"ticket":"env-tkt-777","env":{"need":true,"timing":"pre-login"}}`)
			http.Redirect(w, r, "/portal/shortcut.html?data="+scData+"&nextService=auth/authCheck", http.StatusFound)

		case "/controller/v1/public/reportEnv":
			if !sidValid.Load() || r.Header.Get("x-csrf-token") != "csrf-tok-999" {
				http.Error(w, `{"code":403,"message":"session not found"}`, http.StatusForbidden)
				return
			}
			envReported.Store(true)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"message":"OK"}`))

		case "/passport/v1/auth/authCheck":
			if r.Header.Get("x-csrf-token") != "csrf-tok-999" || r.URL.Query().Get("clientType") != atrust.BrowserClientType {
				w.Header().Set("Content-Type", "application/json")
				w.WriteHeader(http.StatusBadRequest)
				_, _ = w.Write([]byte(`{"code":400,"message":"missing gateway query or csrf"}`))
				return
			}
			if !sidValid.Load() || !envReported.Load() {
				w.Header().Set("Content-Type", "application/json")
				_, _ = w.Write([]byte(`{"code":75500001,"message":"当前认证已超时"}`))
				return
			}
			authChecked.Store(true)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"data":{"nextService":"","currentService":"auth/cas"}}`))

		case "/passport/v1/user/onlineInfo":
			w.Header().Set("Content-Type", "application/json")
			if !sidValid.Load() || !authChecked.Load() {
				_, _ = w.Write([]byte(`{"code":75500002,"message":"会话无效","data":{"isOnline":false}}`))
				return
			}
			_, _ = w.Write([]byte(`{"code":0,"data":{"isOnline":true,"userName":"测试同学"}}`))

		case "/controller/v1/public/verify":
			if !sidValid.Load() || !authChecked.Load() {
				http.Redirect(w, r, portalOrigin+"/portal/shortcut.html?dest=login", http.StatusFound)
				return
			}
			http.Redirect(w, r, academicOrigin+"/academic/?sdpAppCode=app1&unitId=1", http.StatusFound)

		default:
			http.NotFound(w, r)
		}
	}))
	defer portalSrv.Close()
	portalOrigin = portalSrv.URL

	// 3. Mock WebProxy academic server
	acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if !sidValid.Load() || !authChecked.Load() {
			http.Redirect(w, r, portalOrigin+"/portal/shortcut.html?dest=login", http.StatusFound)
			return
		}
		if r.URL.Query().Get("sdpAppCode") == "app1" {
			tokenIssued.Store(true)
			http.SetCookie(w, &http.Cookie{Name: "sdp_user_token", Value: "webproxy-jwt-ok", Path: "/"})
			http.Redirect(w, r, "/academic/", http.StatusFound)
			return
		}
		if ck, err := r.Cookie("sdp_user_token"); err != nil || ck.Value != "webproxy-jwt-ok" {
			http.Redirect(w, r, portalOrigin+"/controller/v1/public/verify?t=jwt", http.StatusFound)
			return
		}
		http.SetCookie(w, &http.Cookie{Name: "JSESSIONID", Value: "academic-jsid", Path: "/academic"})
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write([]byte(`<html><body><form action="j_acegi_security_check"></form></body></html>`))
	}))
	defer acadSrv.Close()
	academicOrigin = acadSrv.URL

	dir := t.TempDir()
	var queue []func()
	s := New(Options{DataDir: dir, DisableIO: true, ReduceMotion: true, RunAsync: func(fn func()) { queue = append(queue, fn) }})
	runNext := func() {
		if len(queue) == 0 {
			t.Fatal("no async protocol work")
		}
		f := queue[0]
		queue = queue[1:]
		f()
	}
	s.Navigate("login")
	s.SetConnectionMode(config.ConnectionModeATrust)
	gw := s.Campus.ATrustSession()
	gw.SetHosts("127.0.0.1", "127.0.0.1")
	s.ATrust.client = atrust.NewClientWithConfig(gw, atrust.ClientConfig{PortalOrigin: portalSrv.URL, CASOrigin: casSrv.URL, AcademicBase: acadSrv.URL + "/academic/", Source: "test"})
	s.ATrust.Username = "20240001"
	s.ATrust.Password = "Pass1234"
	s.Login.Password = "academic-separate"
	s.ATrust.ShowPassword = true
	if s.LoginTransportReady() {
		t.Fatal("gateway shown as connected early")
	}
	s.SubmitATrustPassword()
	runNext()
	if !s.ATrust.NeedCaptcha || s.ATrust.CaptchaBitmap == nil || s.LoginTransportReady() {
		t.Fatal("native CAS image challenge not installed")
	}
	s.ATrust.Captcha = "ABCD"
	s.SubmitATrustPassword()
	runNext()
	if !s.ATrust.NeedMFA || s.ATrust.MFA == nil || s.LoginTransportReady() {
		t.Fatal("academic form should wait until MFA completes")
	}
	s.SendATrustSMSCode()
	runNext()
	// Timer work has its own event loop; protocol regression asserts the initial cooldown without waiting two minutes.
	if len(queue) != 1 {
		t.Fatal("SMS cooldown not scheduled")
	}
	queue = nil
	if !smsSent.Load() || !s.ATrust.SMSSent || s.ATrust.SMSCooldown <= 0 {
		t.Fatal("native SMS stage did not update")
	}
	s.ATrust.SMSCode = "000000"
	s.SubmitATrustSMSCode()
	runNext()
	if s.ATrust.Error == "" || !s.ATrust.NeedMFA || s.LoginTransportReady() {
		t.Fatal("wrong SMS bypassed gateway")
	}
	s.ATrust.SMSCode = "654321"
	s.SubmitATrustSMSCode()
	runNext()
	if !tokenIssued.Load() || mod1Missed.Load() || !s.ATrust.HasWebProxy || !s.ATrust.Connected || !s.LoginTransportReady() {
		t.Fatal("native CAS/MFA gateway did not actually reach usable WebProxy")
	}
	if s.ATrust.Password != "" || s.ATrust.ShowPassword || s.Login.Password != "academic-separate" {
		t.Fatal("gateway credential was retained or copied into academic credentials")
	}
	sidValid.Store(false)
	authChecked.Store(false)
	s.CheckATrustOnline()
	runNext()
	if s.LoginTransportReady() || s.ConnectionMode() != config.ConnectionModeATrust {
		t.Fatalf("expired gateway: transport=%v mode=%s error=%s", s.LoginTransportReady(), s.ConnectionMode(), s.ATrust.Error)
	}
}
