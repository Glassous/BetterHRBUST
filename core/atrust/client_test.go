package atrust

import (
	"context"
	"crypto/aes"
	"crypto/cipher"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func TestEncryptCASPassword(t *testing.T) {
	salt := "1234567890abcdef"
	plain := "MySecretPass!123"

	enc, err := EncryptCASPassword(plain, salt)
	if err != nil {
		t.Fatalf("EncryptCASPassword failed: %v", err)
	}
	raw, err := base64.StdEncoding.DecodeString(enc)
	if err != nil {
		t.Fatalf("invalid base64: %v", err)
	}
	if len(raw)%aes.BlockSize != 0 || len(raw) < 64+len(plain) {
		t.Fatalf("unexpected ciphertext length %d", len(raw))
	}

	// 验证 CBC 块结构：由于前 64 字节为随机前缀（4 个 AES 块），从第 5 个块起用前一块密文作 IV 即可解出原文
	block, err := aes.NewCipher([]byte(salt))
	if err != nil {
		t.Fatal(err)
	}
	tail := make([]byte, len(raw)-64)
	cipher.NewCBCDecrypter(block, raw[48:64]).CryptBlocks(tail, raw[64:])
	pad := int(tail[len(tail)-1])
	if pad <= 0 || pad > aes.BlockSize {
		t.Fatalf("invalid PKCS7 pad %d", pad)
	}
	got := string(tail[:len(tail)-pad])
	if got != plain {
		t.Fatalf("decrypted tail mismatch: got %q want %q", got, plain)
	}
}

func TestSessionCookieMatchingAndIsolation(t *testing.T) {
	dir := t.TempDir()
	now := time.Date(2026, 12, 24, 10, 0, 0, 0, time.UTC)
	sess := OpenSession(dir, func() time.Time { return now })

	portalURL, _ := url.Parse("https://atrust.hrbust.edu.cn/passport/v1/auth/cas")
	jwzxURL, _ := url.Parse("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/index.jsp")
	homeURL, _ := url.Parse("http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/homepage/index.do")

	// 1. 门户 HTTPS Cookie（Secure=true, host-only）
	sess.SetCookies(portalURL, []*http.Cookie{
		{Name: "sid", Value: "sid-abc", Path: "/", Secure: true, HttpOnly: true},
		{Name: "sid.sig", Value: "sig-xyz", Path: "/", Secure: true, HttpOnly: true},
	})
	// 2. 泛域名通票（Domain=.atrust.hrbust.edu.cn, Secure=false）与业务 JSESSIONID（必须被隔离忽略）
	sess.SetCookies(jwzxURL, []*http.Cookie{
		{Name: "sdp_user_token", Value: "tok-123", Domain: ".atrust.hrbust.edu.cn", Path: "/", Secure: false, HttpOnly: true},
		{Name: "JSESSIONID", Value: "jwzx-session", Path: "/academic"},
	})
	sess.SetUsername("2024000001")
	if err := sess.Save("desktop"); err != nil {
		t.Fatalf("Save failed: %v", err)
	}

	// 检查权限 0600
	info, err := os.Stat(filepath.Join(dir, SessionFileName))
	if err != nil {
		t.Fatalf("stat session file: %v", err)
	}
	if perm := info.Mode().Perm(); perm != 0o600 && runtime.GOOS != "windows" {
		t.Fatalf("expected 0600 perm, got %o", perm)
	}

	// 重新加载并验证匹配规则
	reloaded := OpenSession(dir, func() time.Time { return now })
	if !reloaded.HasPortalSession() || !reloaded.HasWebProxyToken() {
		t.Fatalf("expected both portal and webproxy tokens after reload, status=%+v", reloaded.Status())
	}

	// HTTP :1080 的 /academic 与 /homepage 都应收到 sdp_user_token，但绝不能收到 Secure 的 sid，也不能包含 JSESSIONID
	for _, target := range []*url.URL{jwzxURL, homeURL} {
		cks := reloaded.Cookies(target)
		names := map[string]string{}
		for _, ck := range cks {
			names[ck.Name] = ck.Value
		}
		if names["sdp_user_token"] != "tok-123" {
			t.Fatalf("%s missing sdp_user_token, got %+v", target, names)
		}
		if _, leaked := names["sid"]; leaked {
			t.Fatalf("%s leaked Secure sid cookie over HTTP!", target)
		}
		if _, leaked := names["JSESSIONID"]; leaked {
			t.Fatalf("%s unexpectedly stored JSESSIONID in atrust session!", target)
		}
	}

	// HTTPS 门户应收到 sid + sid.sig + sdp_user_token
	portalCks := reloaded.Cookies(portalURL)
	pNames := map[string]bool{}
	for _, ck := range portalCks {
		pNames[ck.Name] = true
	}
	if !pNames["sid"] || !pNames["sid.sig"] || !pNames["sdp_user_token"] {
		t.Fatalf("portal missing expected cookies: %+v", pNames)
	}
}

func TestClientFullSMSMFAAndMod1Guard(t *testing.T) {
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
			w.Header().Set("Content-Type", "image/jpeg")
			_, _ = w.Write([]byte{0xFF, 0xD8, 0xFF, 0xE0, 0x00, 0x10})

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
			if r.Header.Get("x-csrf-token") != "csrf-tok-999" || r.URL.Query().Get("clientType") != BrowserClientType {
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
	sess := OpenSession(dir, nil)
	sess.SetHosts("127.0.0.1", "127.0.0.1")

	client := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: portalSrv.URL,
		CASOrigin:    casSrv.URL,
		AcademicBase: acadSrv.URL + "/academic/",
		Source:       "test",
	})

	ctx := context.Background()
	ch, err := client.BeginLogin(ctx)
	if err != nil {
		t.Fatalf("BeginLogin failed: %v", err)
	}
	if ch.Salt != "abcdef1234567890" || ch.Execution != "e1s1" {
		t.Fatalf("unexpected challenge: %+v", ch)
	}

	// 第一次不输验证码 → 提交前预检查发现需要验证码，直接返回 StatusNeedCaptcha（不消耗 execution）
	if !strings.Contains(ch.LoginURL, "service=") {
		t.Fatalf("loginURL must keep service query parameter, got %s", ch.LoginURL)
	}
	out, err := client.SubmitPassword(ctx, ch, "20240001", "Pass1234", "")
	if err != nil {
		t.Fatalf("SubmitPassword(no captcha) returned unexpected error: %v", err)
	}
	if out.Status != StatusNeedCaptcha || len(out.CaptchaImage) == 0 || out.Challenge.Execution != "e1s1" {
		t.Fatalf("expected StatusNeedCaptcha without consuming execution, got %+v", out)
	}

	// 第二次带上验证码 → 进入 SMS MFA
	out, err = client.SubmitPassword(ctx, out.Challenge, "20240001", "Pass1234", "ABCD")
	if err != nil {
		t.Fatalf("SubmitPassword(with captcha) failed: %v", err)
	}
	if out.Status != StatusNeedMFA || out.MFA == nil || !out.MFA.SupportedSMS || out.MFA.MaskedPhone != "138****5678" {
		t.Fatalf("expected StatusNeedMFA SMS, got %+v", out)
	}

	// 触发短信下发
	smsRes, err := client.SendSMSCode(ctx, out.MFA)
	if err != nil {
		t.Fatalf("SendSMSCode failed: %v", err)
	}
	if !smsSent.Load() || smsRes.CooldownSeconds != 120 {
		t.Fatalf("unexpected sms result: %+v", smsRes)
	}

	// 提交错误短信码应报错但不破坏上下文
	if _, err := client.SubmitSMSCode(ctx, out.MFA, "000000", true); err == nil {
		t.Fatalf("expected error for wrong SMS code")
	}

	// 提交正确短信码 → 全程打通到 sdp_user_token
	finalOut, err := client.SubmitSMSCode(ctx, out.MFA, "654321", true)
	if err != nil {
		t.Fatalf("SubmitSMSCode failed: %v", err)
	}
	if finalOut.Status != StatusDone || finalOut.Online == nil || !finalOut.Online.IsOnline || !finalOut.Online.HasWebProxy {
		t.Fatalf("expected StatusDone online with webproxy, got %+v", finalOut)
	}
	if mod1Missed.Load() {
		t.Fatalf("regression: authConfig called without mod=1 after CAS callback!")
	}
	if !tokenIssued.Load() || !sess.HasWebProxyToken() {
		t.Fatalf("expected sdp_user_token to be issued and persisted")
	}

	// 验证 CheckOnline 不会误重置会话
	info, err := client.CheckOnline(ctx)
	if err != nil || !info.IsOnline || !info.HasWebProxy {
		t.Fatalf("CheckOnline failed: info=%+v err=%v", info, err)
	}
	if mod1Missed.Load() {
		t.Fatalf("regression: CheckOnline called authConfig without mod=1!")
	}

	// 模拟网关失效：CheckOnline 返回离线，EnsureWebProxyToken 返回 ErrVPNExpired
	sidValid.Store(false)
	authChecked.Store(false)
	_ = sess.Clear()
	if err := client.EnsureWebProxyToken(ctx); !errors.Is(err, ErrVPNExpired) {
		t.Fatalf("expected ErrVPNExpired when session invalid, got %v", err)
	}
}

func TestClientNonSMSMFAFallsBackToBrowser(t *testing.T) {
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/login":
			if r.Method == http.MethodGet {
				_, _ = w.Write([]byte(`<form id="pwdFromId"><input id="pwdEncryptSalt" value="1234567890abcdef"><input name="execution" value="e1"></form>`))
				return
			}
			http.Redirect(w, r, "/authserver/reAuthCheck/reAuthLoginView.do?service=https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas", http.StatusFound)
		case "/authserver/reAuthCheck/reAuthLoginView.do":
			_, _ = w.Write([]byte(`<script>var reAuthParams = {"service":"https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas","reAuthType":"5","isMultifactor":"true"};</script>`))
		}
	}))
	defer casSrv.Close()

	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`{"code":0,"data":{"csrfToken":"c1"}}`))
	}))
	defer portalSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	client := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: portalSrv.URL,
		CASOrigin:    casSrv.URL,
		AcademicBase: portalSrv.URL + "/academic/",
	})
	ch, err := client.BeginLogin(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	out, err := client.SubmitPassword(context.Background(), ch, "20240001", "Pass1234", "")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if out.Status != StatusFallbackBrowser || !strings.Contains(out.Message, "非短信") {
		t.Fatalf("expected StatusFallbackBrowser, got %+v", out)
	}
}

func TestEncryptCASPasswordRejectsEmptySalt(t *testing.T) {
	for _, salt := range []string{"", "   ", "\t\n"} {
		if _, err := EncryptCASPassword("secret", salt); err == nil {
			t.Fatalf("expected error for empty salt %q", salt)
		}
	}
}

func TestIsATrustHostHandlesIPv6(t *testing.T) {
	cases := map[string]bool{
		"atrust.hrbust.edu.cn":                         true,
		"atrust.hrbust.edu.cn:443":                     true,
		".atrust.hrbust.edu.cn":                        true,
		"jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn":      true,
		"jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080": true,
		"evil-atrust.hrbust.edu.cn":                    false,
		"[::1]:8080":                                   false,
		"::1":                                          false,
		"[::1]":                                        false,
		"":                                             false,
	}
	for host, want := range cases {
		if got := IsATrustHost(host); got != want {
			t.Fatalf("IsATrustHost(%q) = %v, want %v", host, got, want)
		}
	}
}

func TestParseCASLoginPageRequiresSalt(t *testing.T) {
	_, err := parseCASLoginPage(`<form id="pwdFromId"><input name="execution" value="e1s1"></form>`, "https://svc", "https://cas/login")
	if err == nil {
		t.Fatal("expected error when pwdEncryptSalt is missing")
	}
}

func TestEnsureWebProxyTokenErrorsAndRequiresToken(t *testing.T) {
	ctx := context.Background()

	for _, status := range []int{http.StatusUnauthorized, http.StatusForbidden, http.StatusInternalServerError, http.StatusOK} {
		srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.WriteHeader(status)
			_, _ = w.Write([]byte("<html><body>ok</body></html>"))
		}))
		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		// 仅持有门户 sid/sid.sig，缺少 sdp_user_token
		portalURL, _ := url.Parse(srv.URL)
		sess.SetCookies(portalURL, []*http.Cookie{
			{Name: "sid", Value: "s1", Path: "/"},
			{Name: "sid.sig", Value: "g1", Path: "/"},
		})
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: srv.URL,
			CASOrigin:    srv.URL,
			AcademicBase: srv.URL + "/academic/",
		})
		err := cli.EnsureWebProxyToken(ctx)
		srv.Close()

		if status == http.StatusInternalServerError {
			if err == nil || errors.Is(err, ErrVPNExpired) {
				t.Fatalf("HTTP 500 should return non-ErrVPNExpired error, got %v", err)
			}
		} else {
			if !errors.Is(err, ErrVPNExpired) {
				t.Fatalf("HTTP %d without sdp_user_token should return ErrVPNExpired, got %v", status, err)
			}
		}
	}
}

func TestCompleteATrustCallbackHardening(t *testing.T) {
	ctx := context.Background()

	t.Run("isOnline false with empty nextService returns fallback", func(t *testing.T) {
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/passport/v1/auth/cas":
				http.SetCookie(w, &http.Cookie{Name: "sid", Value: "s1", Path: "/"})
				http.SetCookie(w, &http.Cookie{Name: "sid.sig", Value: "g1", Path: "/"})
				http.Redirect(w, r, "/portal/shortcut.html?nextService=auth/authCheck", http.StatusFound)
			case "/passport/v1/public/authConfig":
				_, _ = w.Write([]byte(`{"code":0,"data":{"security":{"csrfToken":"c1"}}}`))
			case "/passport/v1/auth/authCheck":
				_, _ = w.Write([]byte(`{"code":0,"data":{"nextService":""}}`))
			case "/passport/v1/user/onlineInfo":
				_, _ = w.Write([]byte(`{"code":75500002,"message":"会话无效","data":{"isOnline":false}}`))
			default:
				http.NotFound(w, r)
			}
		}))
		defer portalSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: portalSrv.URL,
			CASOrigin:    portalSrv.URL,
			AcademicBase: portalSrv.URL + "/academic/",
		})
		out, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas?ticket=ST-1", "20240001")
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		if out.Status != StatusFallbackBrowser {
			t.Fatalf("expected StatusFallbackBrowser when isOnline=false, got %+v", out)
		}
	})

	t.Run("non-JSON authConfig fails closed", func(t *testing.T) {
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/passport/v1/auth/cas":
				w.WriteHeader(http.StatusOK)
			case "/passport/v1/public/authConfig":
				_, _ = w.Write([]byte("<html>not json</html>"))
			}
		}))
		defer portalSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: portalSrv.URL,
			CASOrigin:    portalSrv.URL,
			AcademicBase: portalSrv.URL + "/academic/",
		})
		if _, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas", "20240001"); err == nil {
			t.Fatal("expected error on non-JSON authConfig")
		}
	})

	t.Run("non-JSON reportEnv fails closed", func(t *testing.T) {
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/passport/v1/auth/cas":
				scData := url.QueryEscape(`{"ticket":"env-tkt"}`)
				http.Redirect(w, r, "/portal/shortcut.html?data="+scData+"&nextService=auth/authCheck", http.StatusFound)
			case "/passport/v1/public/authConfig":
				_, _ = w.Write([]byte(`{"code":0,"data":{"csrfToken":"c1"}}`))
			case "/controller/v1/public/reportEnv":
				_, _ = w.Write([]byte("<html>not json</html>"))
			}
		}))
		defer portalSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: portalSrv.URL,
			CASOrigin:    portalSrv.URL,
			AcademicBase: portalSrv.URL + "/academic/",
		})
		if _, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas", "20240001"); err == nil {
			t.Fatal("expected error on non-JSON reportEnv")
		}
	})

	t.Run("callback redirect to portal login returns ErrVPNExpired", func(t *testing.T) {
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			http.Redirect(w, r, "/portal/shortcut.html?dest=login", http.StatusFound)
		}))
		defer portalSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: portalSrv.URL,
			CASOrigin:    portalSrv.URL,
			AcademicBase: portalSrv.URL + "/academic/",
		})
		if _, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas", "20240001"); !errors.Is(err, ErrVPNExpired) {
			t.Fatalf("expected ErrVPNExpired, got %v", err)
		}
	})
}

func TestSessionReloadCorruptedJSONClearsState(t *testing.T) {
	dir := t.TempDir()
	sess := OpenSession(dir, nil)
	portalURL, _ := url.Parse("https://atrust.hrbust.edu.cn/")
	sess.SetCookies(portalURL, []*http.Cookie{
		{Name: "sid", Value: "s1", Path: "/", Secure: true},
		{Name: "sid.sig", Value: "g1", Path: "/", Secure: true},
	})
	sess.SetUsername("20240001")
	if err := sess.Save("test"); err != nil {
		t.Fatal(err)
	}
	if !sess.HasPortalSession() {
		t.Fatal("expected portal session before corruption")
	}

	// 写入损坏 JSON 并推进 mtime，触发 reload
	path := filepath.Join(dir, SessionFileName)
	if err := os.WriteFile(path, []byte("{corrupted"), 0o600); err != nil {
		t.Fatal(err)
	}
	future := time.Now().Add(2 * time.Second)
	_ = os.Chtimes(path, future, future)

	sess.Refresh()
	if sess.HasPortalSession() || sess.Username() != "" || sess.Status().Source != "" {
		t.Fatalf("expected corrupted reload to clear session state, got %+v", sess.Status())
	}
	if sess.Status().LoadError == "" {
		t.Fatal("expected LoadError to be populated")
	}
}

func TestSessionImportCookiesFilteringAndUsernamePersist(t *testing.T) {
	dir := t.TempDir()
	sess := OpenSession(dir, nil)
	err := sess.ImportCookies([]StoredCookie{
		{Name: "JSESSIONID", Value: "acad-1", Domain: DefaultAcademicHost, Path: "/academic"},
		{Name: "biz_cookie", Value: "biz-1", Domain: DefaultAcademicHost, Path: "/"},
		{Name: "sid", Value: "spoofed-sid", Domain: DefaultAcademicHost, HostOnly: false, Path: "/", Secure: false},
		{Name: "sid", Value: "sid-1", Domain: DefaultPortalHost, HostOnly: false, Path: "/", Secure: false},
		{Name: "sid.sig", Value: "sig-1", Domain: DefaultPanDomain, HostOnly: false, Path: "/", Secure: false},
		{Name: "sdp_user_token", Value: "tok-1", Domain: DefaultAcademicHost, HostOnly: true, Path: "/", Secure: true},
	}, "20240009", "webview")
	if err != nil {
		t.Fatal(err)
	}
	cks := sess.ExportCookies()
	byName := map[string]StoredCookie{}
	for _, ck := range cks {
		byName[ck.Name] = ck
	}
	if _, ok := byName["JSESSIONID"]; ok {
		t.Fatal("JSESSIONID should be filtered out")
	}
	if _, ok := byName["biz_cookie"]; ok {
		t.Fatal("subsite business cookie should be filtered out")
	}
	sid := byName["sid"]
	if sid.Value != "sid-1" || sid.Domain != DefaultPortalHost || !sid.Secure || !sid.HostOnly {
		t.Fatalf("sid should come only from portalHost with Secure=true HostOnly=true, got %+v", sid)
	}
	tok := byName["sdp_user_token"]
	if tok.Domain != DefaultPanDomain || tok.Secure || tok.HostOnly {
		t.Fatalf("sdp_user_token should be wildcard panDomain non-secure, got %+v", tok)
	}

	// imported == 0 且仅变更 username 时也应落盘
	if err := sess.ImportCookies(nil, "20240010", "webview"); err != nil {
		t.Fatal(err)
	}
	reloaded := OpenSession(dir, nil)
	if reloaded.Username() != "20240010" {
		t.Fatalf("expected persisted username 20240010, got %q", reloaded.Username())
	}
}

func TestMemoryJarDomainAndHostOnlyIsolation(t *testing.T) {
	jar := newMemoryJar()
	casURL, _ := url.Parse("https://auth.hrbust.edu.cn/authserver/login")
	subURL, _ := url.Parse("https://sub.auth.hrbust.edu.cn/")
	otherURL, _ := url.Parse("https://evil.example.com/")

	jar.SetCookies(casURL, []*http.Cookie{
		{Name: "hostonly", Value: "1", Path: "/"},
		{Name: "parent", Value: "2", Domain: ".auth.hrbust.edu.cn", Path: "/"},
		{Name: "spoof", Value: "3", Domain: "evil.example.com", Path: "/"},
	})

	if got := jar.Cookies(otherURL); len(got) != 0 {
		t.Fatalf("cross-domain cookie should be rejected, got %+v", got)
	}
	subCks := jar.Cookies(subURL)
	if len(subCks) != 1 || subCks[0].Name != "parent" {
		t.Fatalf("subdomain should only receive non-HostOnly parent cookie, got %+v", subCks)
	}
	casCks := jar.Cookies(casURL)
	if len(casCks) != 2 {
		t.Fatalf("origin host should receive both HostOnly and parent cookies, got %+v", casCks)
	}
}

func TestLogoutRefreshesSessionAndUsesHeaderCSRF(t *testing.T) {
	var sawCSRF atomic.Value
	portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/passport/v1/public/authConfig":
			w.Header().Set("x-csrf-token", "hdr-csrf-42")
			_, _ = w.Write([]byte(`{"code":0,"data":{}}`))
		case "/passport/v1/auth/logout":
			sawCSRF.Store(r.Header.Get("x-csrf-token"))
			_, _ = w.Write([]byte(`{"code":0}`))
		}
	}))
	defer portalSrv.Close()

	dir := t.TempDir()
	// 另一进程写入会话文件，当前 client.session 启动时尚为空
	staleSess := OpenSession(dir, nil)
	staleSess.SetHosts("127.0.0.1", "127.0.0.1")

	writerSess := OpenSession(dir, nil)
	writerSess.SetHosts("127.0.0.1", "127.0.0.1")
	u, _ := url.Parse(portalSrv.URL)
	writerSess.SetCookies(u, []*http.Cookie{
		{Name: "sid", Value: "sid-disk", Path: "/"},
		{Name: "sid.sig", Value: "sig-disk", Path: "/"},
	})
	if err := writerSess.Save("other"); err != nil {
		t.Fatal(err)
	}

	cli := NewClientWithConfig(staleSess, ClientConfig{
		PortalOrigin: portalSrv.URL,
		CASOrigin:    portalSrv.URL,
		AcademicBase: portalSrv.URL + "/academic/",
	})
	if err := cli.Logout(context.Background()); err != nil {
		t.Fatalf("Logout failed: %v", err)
	}
	if got, _ := sawCSRF.Load().(string); got != "hdr-csrf-42" {
		t.Fatalf("expected Logout to refresh session and send header CSRF, got %q", got)
	}
}

func TestSubmitPasswordReusesCheckNeedCaptcha(t *testing.T) {
	var captchaHits atomic.Int32
	var postHits atomic.Int32
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/login":
			if r.Method == http.MethodGet {
				_, _ = w.Write([]byte(`<form id="pwdFromId" action="/authserver/login"><input id="pwdEncryptSalt" value="1234567890abcdef"><input name="execution" value="e1"></form>`))
				return
			}
			postHits.Add(1)
			w.WriteHeader(http.StatusUnauthorized)
			_, _ = w.Write([]byte(`<span id="showErrorTip">验证码错误，请重新输入</span><form id="pwdFromId" action="/authserver/login"><input id="pwdEncryptSalt" value="1234567890abcdef"><input name="execution" value="e2"></form>`))
		case "/authserver/checkNeedCaptcha.htl":
			_, _ = w.Write([]byte(`{"isNeed":true}`))
		case "/authserver/getCaptcha.htl":
			captchaHits.Add(1)
			w.Header().Set("Content-Type", "image/jpeg")
			_, _ = w.Write([]byte{0xFF, 0xD8, 0xFF, 0xE0})
		}
	}))
	defer casSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: casSrv.URL,
		CASOrigin:    casSrv.URL,
		AcademicBase: casSrv.URL + "/academic/",
	})
	ch, err := cli.BeginLogin(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	// 空验证码预检查：不发起 POST 直接弹出验证码
	out, err := cli.SubmitPassword(context.Background(), ch, "20240001", "wrong", "")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if out.Status != StatusNeedCaptcha || len(out.CaptchaImage) == 0 {
		t.Fatalf("expected StatusNeedCaptcha with image, got %+v", out)
	}
	if postHits.Load() != 0 {
		t.Fatalf("expected zero password POST before captcha pre-check, got %d", postHits.Load())
	}
	if got := captchaHits.Load(); got != 1 {
		t.Fatalf("expected getCaptcha.htl to be fetched exactly once, got %d", got)
	}

	// 用户已输入验证码但服务端返回 401 验证码错误：刷新 execution 并返回新验证码
	out, err = cli.SubmitPassword(context.Background(), out.Challenge, "20240001", "wrong", "9999")
	if err != nil {
		t.Fatalf("unexpected error on wrong captcha: %v", err)
	}
	if out.Status != StatusNeedCaptcha || out.Challenge.Execution != "e2" || postHits.Load() != 1 {
		t.Fatalf("expected refreshed challenge e2 after wrong captcha, got %+v", out)
	}
	if u, _ := url.Parse(out.Challenge.LoginURL); u.Query().Get("service") == "" {
		t.Fatalf("refreshed LoginURL lost service query: %s", out.Challenge.LoginURL)
	}
}

func TestSubmitSMSCodeStrictCodeMatching(t *testing.T) {
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/authserver/reAuthCheck/reAuthSubmit.do" {
			_, _ = w.Write([]byte(`{"code":"unsuccessful_check","msg":"校验未通过"}`))
			return
		}
		http.NotFound(w, r)
	}))
	defer casSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: casSrv.URL,
		CASOrigin:    casSrv.URL,
		AcademicBase: casSrv.URL + "/academic/",
	})
	_, err := cli.SubmitSMSCode(context.Background(), &MFAChallenge{Username: "u", ReAuthType: "3", SupportedSMS: true}, "123456", true)
	if err == nil {
		t.Fatal("expected code='unsuccessful_check' to be rejected")
	}
}

func TestFollowCASRedirectRejectsSubdomainAndDowngrade(t *testing.T) {
	sess := OpenSession(t.TempDir(), nil)
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: "https://atrust.hrbust.edu.cn",
		CASOrigin:    "https://auth.hrbust.edu.cn",
		AcademicBase: DefaultAcademicBaseURL,
	})
	for _, target := range []string{
		"http://atrust.hrbust.edu.cn/passport/v1/auth/cas?ticket=ST-1",
		"https://evil.atrust.hrbust.edu.cn/passport/v1/auth/cas?ticket=ST-1",
		"http://auth.hrbust.edu.cn/authserver/reAuthCheck/reAuthLoginView.do",
	} {
		out, err := cli.followCASRedirect(context.Background(), "https://auth.hrbust.edu.cn/authserver/login", target, "svc", "u")
		if err != nil {
			t.Fatalf("unexpected error for %s: %v", target, err)
		}
		if out.Status != StatusFallbackBrowser {
			t.Fatalf("expected StatusFallbackBrowser for disallowed redirect %s, got %+v", target, out)
		}
	}
}

func TestCheckOnlineRequiresCodeZeroAndStatusReflectsConfiguredEndpoints(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`{"code":401,"data":{"isLogin":true}}`))
	}))
	defer srv.Close()

	sess := OpenSession(t.TempDir(), nil)
	sess.SetHosts("127.0.0.1", "127.0.0.1")
	u, _ := url.Parse(srv.URL)
	sess.SetCookies(u, []*http.Cookie{
		{Name: "sid", Value: "s1", Path: "/"},
		{Name: "sid.sig", Value: "g1", Path: "/"},
	})
	customAcad := srv.URL + "/academic/"
	_ = NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: srv.URL,
		CASOrigin:    srv.URL,
		AcademicBase: customAcad,
	})
	st := sess.Status()
	if st.GatewayBaseURL != srv.URL || st.AcademicBaseURL != customAcad {
		t.Fatalf("expected configured origins in Status(), got %+v", st)
	}
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: srv.URL,
		CASOrigin:    srv.URL,
		AcademicBase: customAcad,
	})
	info, err := cli.CheckOnline(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	if info.IsOnline {
		t.Fatalf("expected IsOnline=false when code != 0, got %+v", info)
	}
}

func TestCASRedirectExceptionMessageRecoversChallenge(t *testing.T) {
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/login":
			if r.Method == http.MethodPost {
				loc := "/authserver/login?service=" + url.QueryEscape("https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874") +
					"&exception.message=" + url.QueryEscape("A problem occurred restoring the flow execution with key 'e1s1'")
				http.Redirect(w, r, loc, http.StatusFound)
				return
			}
			w.Header().Set("Content-Type", "text/html; charset=utf-8")
			_, _ = w.Write([]byte(`<html><body><form id="pwdFromId" action="/authserver/login" method="post"><input id="pwdEncryptSalt" value="abcdef1234567890"><input name="execution" value="e9s1"></form></body></html>`))
		case "/authserver/checkNeedCaptcha.htl":
			_, _ = w.Write([]byte(`{"isNeed":false}`))
		}
	}))
	defer casSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: "https://atrust.hrbust.edu.cn",
		CASOrigin:    casSrv.URL,
		AcademicBase: casSrv.URL + "/academic/",
	})
	ch, err := cli.BeginLogin(context.Background())
	if err != nil {
		t.Fatal(err)
	}
	out, err := cli.SubmitPassword(context.Background(), ch, "20240001", "Pass1234", "")
	if err == nil {
		t.Fatalf("expected error describing expired flow execution, got out=%+v", out)
	}
	if out == nil || out.Challenge == nil || out.Challenge.Execution != "e9s1" {
		t.Fatalf("expected refreshed challenge e9s1, got %+v", out)
	}
	if strings.Contains(err.Error(), "浏览器") || !strings.Contains(err.Error(), "会话") {
		t.Fatalf("expected session-expired message instead of generic browser fallback, got %v", err)
	}
}

func TestCompleteATrustCallbackCommonErrorAndConcurrencyRetry(t *testing.T) {
	ctx := context.Background()

	t.Run("common_error redirect surfaces gateway reason", func(t *testing.T) {
		errInfo := `{"errorTitle":"认证失败","errorMessage":"获取关键信息失败，请重新登录","errorCode":75500000}`
		loc := "/portal/shortcut.html?dest=%23!%2Fcommon_info&type=common_error&source=logout_cas&err_info=" + url.QueryEscape(errInfo)
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			http.Redirect(w, r, loc, http.StatusFound)
		}))
		defer portalSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		cli := NewClientWithConfig(sess, ClientConfig{PortalOrigin: portalSrv.URL, CASOrigin: portalSrv.URL})
		_, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas?ticket=ST-bad", "20240001")
		if err == nil || !strings.Contains(err.Error(), "获取关键信息失败") || !strings.Contains(err.Error(), "75500000") {
			t.Fatalf("expected detailed gateway error, got %v", err)
		}
	})

	t.Run("concurrency retry and PASSPORT_ALREADY_LOGIN finish via onlineInfo", func(t *testing.T) {
		var chkHits atomic.Int32
		portalSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			switch r.URL.Path {
			case "/passport/v1/auth/cas":
				http.SetCookie(w, &http.Cookie{Name: "sid", Value: "s-ok", Path: "/"})
				http.SetCookie(w, &http.Cookie{Name: "sid.sig", Value: "g-ok", Path: "/"})
				http.Redirect(w, r, "/portal/shortcut.html", http.StatusFound)
			case "/passport/v1/public/authConfig":
				_, _ = w.Write([]byte(`{"code":0,"data":{"security":{"csrfToken":"csrf-real"}}}`))
			case "/passport/v1/auth/authCheck":
				if r.Header.Get("x-csrf-token") != "csrf-real" || r.URL.Query().Get("clientType") != BrowserClientType || r.URL.Query().Get("lang") != "zh-CN" {
					t.Errorf("authCheck missing gateway params/headers: query=%v headers=%v", r.URL.Query(), r.Header)
				}
				if chkHits.Add(1) == 1 {
					_, _ = w.Write([]byte(`{"code":75500001,"message":"failed in concurrency login"}`))
					return
				}
				_, _ = w.Write([]byte(`{"code":75500006,"message":"already login","data":{"nextService":""}}`))
			case "/passport/v1/user/onlineInfo":
				_, _ = w.Write([]byte(`{"code":0,"data":{"isOnline":true,"displayName":"张三"}}`))
			default:
				http.NotFound(w, r)
			}
		}))
		defer portalSrv.Close()

		acadSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			http.SetCookie(w, &http.Cookie{Name: "sdp_user_token", Value: "tok-web", Path: "/"})
			_, _ = w.Write([]byte(`<html><body>ok</body></html>`))
		}))
		defer acadSrv.Close()

		sess := OpenSession(t.TempDir(), nil)
		sess.SetHosts("127.0.0.1", "127.0.0.1")
		cli := NewClientWithConfig(sess, ClientConfig{
			PortalOrigin: portalSrv.URL,
			CASOrigin:    portalSrv.URL,
			AcademicBase: acadSrv.URL + "/academic/",
		})
		out, err := cli.completeATrustCallback(ctx, portalSrv.URL+"/passport/v1/auth/cas?ticket=ST-ok", "20240001")
		if err != nil {
			t.Fatalf("expected callback success after retry, got %v", err)
		}
		if out.Status != StatusDone || out.Online == nil || out.Online.DisplayName != "张三" {
			t.Fatalf("unexpected outcome: %+v", out)
		}
		if chkHits.Load() != 2 {
			t.Fatalf("expected authCheck retried once on concurrency login, got %d", chkHits.Load())
		}
	})
}

func TestDirectCASLoginAndWebViewRewrite(t *testing.T) {
	service := "https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874"
	wantDirect := "https://auth.hrbust.edu.cn/authserver/login?service=" + url.QueryEscape(service)
	if got := DirectCASLoginURL(DefaultPortalOrigin, DefaultCASDomain); got != wantDirect {
		t.Fatalf("DirectCASLoginURL = %q, want %q", got, wantDirect)
	}

	cases := []struct {
		in   string
		want string
	}{
		{
			in:   "https://atrust.hrbust.edu.cn/passport/v1/public/casLogin?sfDomain=cas98874&clientType=SDPBrowserClient",
			want: wantDirect,
		},
		{
			in:   "http://auth-hrbust-edu-cn-s.atrust.hrbust.edu.cn:1080/authserver/login?service=" + url.QueryEscape(service),
			want: "https://auth.hrbust.edu.cn/authserver/login?service=" + url.QueryEscape(service),
		},
		{
			in:   "http://auth.hrbust.edu.cn/authserver/getCaptcha.htl?_t=123",
			want: "https://auth.hrbust.edu.cn/authserver/getCaptcha.htl?_t=123",
		},
		{
			// WebProxy 地址缺失 service 时自动补齐官方 service
			in:   "http://auth-hrbust-edu-cn-s.atrust.hrbust.edu.cn:1080/authserver/login",
			want: "https://auth.hrbust.edu.cn/authserver/login?service=" + url.QueryEscape(service),
		},
		// 门户首页、门户 SPA 与已直连的 HTTPS CAS 页面保持不变
		{in: "https://atrust.hrbust.edu.cn/portal/", want: ""},
		{in: "https://atrust.hrbust.edu.cn/passport/v1/auth/cas?ticket=ST-1", want: ""},
		{in: "https://auth.hrbust.edu.cn/authserver/login?service=" + url.QueryEscape(service), want: ""},
	}
	for _, tc := range cases {
		if got := RewriteWebViewAuthURL(tc.in); got != tc.want {
			t.Fatalf("RewriteWebViewAuthURL(%q) = %q, want %q", tc.in, got, tc.want)
		}
	}
}

func TestSubmitSMSCodeSendsExecutionAndRetriesWithoutSkipTmpReAuth(t *testing.T) {
	var (
		sawExecution atomic.Bool
		sawLT        atomic.Bool
		skipAttempts atomic.Int32
		noSkipHits   atomic.Int32
	)
	casSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/reAuthCheck/reAuthSubmit.do":
			_ = r.ParseForm()
			if r.FormValue("execution") == "re-e1s1" {
				sawExecution.Store(true)
			}
			if r.FormValue("lt") == "LT-re" {
				sawLT.Store(true)
			}
			w.Header().Set("Content-Type", "application/json")
			if r.FormValue("skipTmpReAuth") == "true" {
				skipAttempts.Add(1)
				_, _ = w.Write([]byte(`{"code":"reAuth_fail","msg":"当前环境不支持免二次验证"}`))
				return
			}
			noSkipHits.Add(1)
			if r.FormValue("dynamicCode") != "654321" {
				_, _ = w.Write([]byte(`{"code":"reAuth_fail","msg":"短信验证码错误"}`))
				return
			}
			_, _ = w.Write([]byte(`{"code":"reAuth_success","msg":"认证成功"}`))
		case "/authserver/login":
			// 用非 CAS/门户地址结束，避免测试依赖完整 aTrust 回调链路。
			http.Redirect(w, r, "https://example.invalid/done", http.StatusFound)
		default:
			http.NotFound(w, r)
		}
	}))
	defer casSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: "https://atrust.hrbust.edu.cn",
		CASOrigin:    casSrv.URL,
		AcademicBase: casSrv.URL + "/academic/",
	})
	mfa := &MFAChallenge{
		Service:       "https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874",
		ReAuthType:    "3",
		IsMultifactor: "true",
		Username:      "20240001",
		SupportedSMS:  true,
		Execution:     "re-e1s1",
		LT:            "LT-re",
		ViewURL:       casSrv.URL + "/authserver/reAuthCheck/reAuthLoginView.do",
	}
	out, err := cli.SubmitSMSCode(context.Background(), mfa, "654321", true)
	if err != nil {
		t.Fatalf("SubmitSMSCode failed: %v", err)
	}
	if out == nil || out.Status != StatusFallbackBrowser {
		t.Fatalf("expected follow-up redirect to non-CAS host to fall back, got %+v", out)
	}
	if !sawExecution.Load() || !sawLT.Load() {
		t.Fatalf("expected execution/lt from reAuth page to be submitted, execution=%v lt=%v", sawExecution.Load(), sawLT.Load())
	}
	if skipAttempts.Load() != 1 || noSkipHits.Load() != 1 {
		t.Fatalf("expected one skipTmpReAuth=true attempt then one false retry, got skip=%d noSkip=%d", skipAttempts.Load(), noSkipHits.Load())
	}

	// 解析阶段应提取 reAuth 页面中的 execution / lt。
	parsed := parseReAuthPage(`<html><body>
		<form id="reAuthForm">
			<input type="hidden" name="reAuthType" value="3" />
			<input type="hidden" name="isMultifactor" value="true" />
			<input type="hidden" name="execution" value="re-e1s1" />
			<input type="hidden" name="lt" value="LT-re" />
		</form>
	</body></html>`, "https://auth.hrbust.edu.cn/authserver/reAuthCheck/reAuthLoginView.do", "svc", "20240001")
	if parsed.Execution != "re-e1s1" || parsed.LT != "LT-re" {
		t.Fatalf("parseReAuthPage lost execution/lt: %+v", parsed)
	}
}

func TestHRBUSTRealReAuthNullMultifactorAndSleepAccountAndJSVerifyRedirect(t *testing.T) {
	// 1. 复现哈理工线上 reAuthLoginView.do：isMultifactor=null、isSleepAccount="1"，
	//    必须发送 isMultifactor=（空串）且不发送 skipTmpReAuth。
	reAuthHTML := `<html><script>var reAuthParams = {"reAuthType":"3","isMultifactor":null,"isSleepAccount":"1","reAuthUserId":"20240001","service":"https://atrust.hrbust.edu.cn:443/passport/v1/auth/cas?sfDomain=cas98874"};</script><input name="dynamicCode"/></html>`
	parsed := parseReAuthPage(reAuthHTML, "https://auth.hrbust.edu.cn/authserver/reAuthCheck/reAuthLoginView.do", "fallback", "")
	if parsed.IsMultifactor != "" {
		t.Fatalf("expected empty IsMultifactor for null, got %q", parsed.IsMultifactor)
	}
	if parsed.IsSleepAccount != "1" {
		t.Fatalf("expected IsSleepAccount=1, got %q", parsed.IsSleepAccount)
	}
	if parsed.Username != "20240001" {
		t.Fatalf("expected reAuthUserId parsed as username, got %q", parsed.Username)
	}

	var portalSrv, acadSrv *httptest.Server
	portalSrv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/authserver/reAuthCheck/reAuthSubmit.do":
			_ = r.ParseForm()
			if r.Form.Get("isMultifactor") != "" {
				_, _ = w.Write([]byte(`{"code":"reAuth_failed","msg":"认证失败"}`))
				return
			}
			if _, hasSkip := r.Form["skipTmpReAuth"]; hasSkip {
				_, _ = w.Write([]byte(`{"code":"reAuth_failed","msg":"unexpected skipTmpReAuth"}`))
				return
			}
			_, _ = w.Write([]byte(`{"code":"reAuth_success","msg":"认证成功"}`))
		case "/authserver/login":
			http.Redirect(w, r, portalSrv.URL+"/passport/v1/auth/cas?sfDomain=cas98874&ticket=ST-999", http.StatusFound)
		case "/passport/v1/auth/cas":
			http.SetCookie(w, &http.Cookie{Name: "sid", Value: "SID_LIVE", Path: "/"})
			http.SetCookie(w, &http.Cookie{Name: "straceid", Value: "41d841ab-6e1e-4e22-8ab2-074e1688e549_4453aa0a-ff71-4ba8-963c-92a442d61234", Path: "/"})
			http.Redirect(w, r, portalSrv.URL+"/portal/shortcut.html?source=auth_cas", http.StatusFound)
		case "/passport/v1/public/authConfig":
			// 复现线上行为：x-sdp-traceid 带了 73 位 straceid Cookie 必返 401
			tid := r.Header.Get("x-sdp-traceid")
			if len(tid) != 16 || strings.Contains(tid, "-") {
				w.WriteHeader(http.StatusUnauthorized)
				return
			}
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"data":{"isLogin":1,"security":{"csrfToken":"CSRF_LIVE"}}}`))
		case "/passport/v1/auth/authCheck":
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"data":{"nextService":""}}`))
		case "/passport/v1/user/onlineInfo":
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"data":{"isOnline":true}}`))
		case "/controller/v1/public/verify":
			http.SetCookie(w, &http.Cookie{Name: "sdp_user_token", Value: "TOK_JS_VERIFY", Path: "/"})
			http.Redirect(w, r, acadSrv.URL+"/academic/?sdpAppCode=CODE_JS", http.StatusFound)
		default:
			http.NotFound(w, r)
		}
	}))
	defer portalSrv.Close()

	acadSrv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// 复现线上 WebProxy 返回 HTTP 200 + JS var locationUrl = .../controller/v1/public/verify?t=...
		if strings.Contains(r.Header.Get("Cookie"), "sdp_user_token=TOK_JS_VERIFY") {
			_, _ = w.Write([]byte(`<html><body><form action="j_acegi_security_check"></form></body></html>`))
			return
		}
		_, _ = w.Write([]byte(`<html><head><script>var sfDomainParam = ""; var locationUrl = "` + portalSrv.URL + `/controller/v1/public/verify?t=JWT_1"; location.replace(locationUrl + sfDomainParam);</script></head></html>`))
	}))
	defer acadSrv.Close()

	sess := OpenSession(t.TempDir(), nil)
	sess.SetHosts("127.0.0.1", "127.0.0.1")
	cli := NewClientWithConfig(sess, ClientConfig{
		PortalOrigin: portalSrv.URL,
		CASOrigin:    portalSrv.URL,
		AcademicBase: acadSrv.URL + "/academic/",
	})
	parsed.Service = portalSrv.URL + "/passport/v1/auth/cas?sfDomain=cas98874"
	out, err := cli.SubmitSMSCode(context.Background(), parsed, "123456", true)
	if err != nil {
		t.Fatalf("SubmitSMSCode end-to-end failed: %v", err)
	}
	if out == nil || out.Status != StatusDone {
		t.Fatalf("expected StatusDone, got %+v", out)
	}
	if !sess.HasWebProxyToken() {
		t.Fatalf("expected sdp_user_token persisted after HTTP 200 JS /verify redirect")
	}
}
