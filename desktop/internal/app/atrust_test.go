package app

import (
	"net/http"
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
