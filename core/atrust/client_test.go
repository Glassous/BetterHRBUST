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
	if perm := info.Mode().Perm(); perm != 0o600 {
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
					<form id="pwdFromId" method="post">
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
					"csrfToken": "csrf-tok-999",
					"isLogin":   isLogin,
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
			if !sidValid.Load() || !envReported.Load() {
				w.Header().Set("Content-Type", "application/json")
				_, _ = w.Write([]byte(`{"code":75500001,"message":"当前认证已超时"}`))
				return
			}
			authChecked.Store(true)
			w.Header().Set("Content-Type", "application/json")
			_, _ = w.Write([]byte(`{"code":0,"data":{"nextService":"","onlineInfo":{"isOnline":true,"userName":"测试同学"}}}`))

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

	// 第一次不输验证码 → 触发 StatusNeedCaptcha 并返回新 execution + 图片
	out, err := client.SubmitPassword(ctx, ch, "20240001", "Pass1234", "")
	if err != nil {
		t.Fatalf("SubmitPassword(no captcha) returned unexpected error: %v", err)
	}
	if out.Status != StatusNeedCaptcha || len(out.CaptchaImage) == 0 || out.Challenge.Execution != "e1s2" {
		t.Fatalf("expected StatusNeedCaptcha with refreshed execution, got %+v", out)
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
