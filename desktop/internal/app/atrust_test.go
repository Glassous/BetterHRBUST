package app

import (
	"net/http"
	"net/http/httptest"
	"net/url"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
)

func TestDesktopConnectionModeAndATrustStatusSync(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{
		DataDir:    dir,
		ConfigPath: dir + "/config.json",
		RunAsync:   func(fn func()) { fn() },
	})

	if got := s.ConnectionMode(); got != config.ConnectionModeDirect {
		t.Fatalf("initial mode = %q, want direct", got)
	}

	// Settings-page connection changes should not fetch a real captcha.
	s.NavID = "settings"
	// 切换到校外 aTrust 模式
	s.SetConnectionMode(config.ConnectionModeATrust)
	if got := s.ConnectionMode(); got != config.ConnectionModeATrust {
		t.Fatalf("mode after switch = %q, want atrust", got)
	}
	if s.Config.EffectiveAcademicBase() != campus.ATrustBaseURL {
		t.Fatalf("effective base = %q, want %q", s.Config.EffectiveAcademicBase(), campus.ATrustBaseURL)
	}

	// 模拟写入网关通票并刷新状态
	u, _ := url.Parse(campus.ATrustBaseURL)
	s.Campus.ATrustSession().SetCookies(u, []*http.Cookie{
		{Name: "sdp_user_token", Value: "desktop-tok", Domain: "." + atrust.DefaultPanDomain, Path: "/"},
	})
	s.Campus.ATrustSession().SetUsername("20240001")
	if err := s.Campus.ATrustSession().Save("desktop"); err != nil {
		t.Fatal(err)
	}
	s.RefreshATrustStatus()
	if !s.ATrust.Connected || !s.ATrust.HasWebProxy || s.ATrust.Username != "20240001" {
		t.Fatalf("unexpected ATrust status: %+v", s.ATrust)
	}

	// 切回校园网直连
	s.SetConnectionMode(config.ConnectionModeDirect)
	if got := s.ConnectionMode(); got != config.ConnectionModeDirect {
		t.Fatalf("mode after reset = %q, want direct", got)
	}
}

func TestCheckATrustOnlineClearsLocalSessionWhenOffline(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/passport/v1/public/authConfig":
			_, _ = w.Write([]byte(`{"code":0,"data":{"isLogin":0}}`))
		case "/passport/v1/auth/logout":
			_, _ = w.Write([]byte(`{"code":0}`))
		default:
			w.WriteHeader(http.StatusUnauthorized)
		}
	}))
	defer srv.Close()

	dir := t.TempDir()
	s := New(Options{
		DataDir:    dir,
		ConfigPath: dir + "/config.json",
		RunAsync:   func(fn func()) { fn() },
	})
	gw := s.Campus.ATrustSession()
	gw.SetHosts("127.0.0.1", "127.0.0.1")
	u, _ := url.Parse(srv.URL)
	gw.SetCookies(u, []*http.Cookie{
		{Name: "sid", Value: "s1", Path: "/"},
		{Name: "sid.sig", Value: "g1", Path: "/"},
		{Name: "sdp_user_token", Value: "tok-stale", Path: "/"},
	})
	if err := gw.Save("test"); err != nil {
		t.Fatal(err)
	}
	s.ATrust.client = atrust.NewClientWithConfig(gw, atrust.ClientConfig{
		PortalOrigin: srv.URL,
		CASOrigin:    srv.URL,
		AcademicBase: srv.URL + "/academic/",
	})
	s.RefreshATrustStatus()
	if !s.ATrust.Connected {
		t.Fatal("expected connected before CheckATrustOnline")
	}

	s.CheckATrustOnline()
	if s.ATrust.Connected || s.ATrust.HasPortal || s.ATrust.HasWebProxy {
		t.Fatalf("expected offline after CheckATrustOnline, got %+v", s.ATrust)
	}
	s.RefreshATrustStatus()
	if s.ATrust.Connected {
		t.Fatal("RefreshATrustStatus must remain disconnected after offline cleanup")
	}
}

func TestDisconnectATrustClearsFormState(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{
		DataDir:    dir,
		ConfigPath: dir + "/config.json",
		RunAsync:   func(fn func()) { fn() },
	})
	s.ATrust.Connected = true
	s.ATrust.Password = "secret"
	s.ATrust.Captcha = "1234"
	s.ATrust.CaptchaBytes = []byte{1, 2, 3}
	s.ATrust.NeedCaptcha = true
	s.ATrust.SMSSent = true
	s.ATrust.SMSMessage = "已发送"
	s.ATrust.NeedMFA = true
	s.ATrust.SMSCode = "654321"

	s.DisconnectATrust()
	if s.ATrust.Connected || s.ATrust.Password != "" || s.ATrust.Captcha != "" ||
		len(s.ATrust.CaptchaBytes) != 0 || s.ATrust.NeedCaptcha ||
		s.ATrust.SMSSent || s.ATrust.SMSMessage != "" || s.ATrust.NeedMFA || s.ATrust.SMSCode != "" {
		t.Fatalf("expected DisconnectATrust to clear all form/MFA state, got %+v", s.ATrust)
	}
}

func TestSetConnectionModeCustomShowsSettingsEditing(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{
		DataDir:    dir,
		ConfigPath: dir + "/config.json",
		RunAsync:   func(fn func()) { fn() },
	})
	s.NavID = "settings"
	s.SetConnectionMode(config.ConnectionModeCustom)
	if !s.Settings.ShowCustomBase || !s.Login.ShowAdvanced {
		t.Fatalf("expected both Settings.ShowCustomBase and Login.ShowAdvanced true, got settings=%v login=%v",
			s.Settings.ShowCustomBase, s.Login.ShowAdvanced)
	}
}
