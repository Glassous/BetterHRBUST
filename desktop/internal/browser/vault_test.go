package browser

import (
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo"
)

func TestCookieVaultPersistsSessionAndIsolatesDomains(t *testing.T) {
	now := time.Date(2026, 12, 14, 15, 0, 0, 0, time.UTC)
	vaultPath := filepath.Join(t.TempDir(), "browser-cookies.json")

	v := NewCookieVault(vaultPath)
	v.now = func() time.Time { return now }

	// 1. 捕获网上办事大厅与统一身份认证的会话 Cookie（无 Expires）以及一个外部无关站点 Cookie
	changed := v.MergeFromWebView([]mygo.Cookie{
		{
			Name:     "MOD_AUTH_CAS",
			Value:    "ehall-session-token",
			Domain:   "ehall.hrbust.edu.cn",
			Path:     "/",
			Secure:   true,
			HTTPOnly: true,
			SameSite: mygo.CookieSameSiteLax,
		},
		{
			Name:     "CASTGC",
			Value:    "cas-tgt-123",
			Domain:   ".hrbust.edu.cn",
			Path:     "/",
			Expires:  now.Add(6 * time.Hour),
			Secure:   true,
			HTTPOnly: true,
		},
		{
			Name:   "tracker",
			Value:  "ignored",
			Domain: "analytics.example.com",
			Path:   "/",
		},
	}, campus.OfficialBaseURL)
	if !changed {
		t.Fatal("expected MergeFromWebView to report change")
	}

	// 2. 写入教务会话 Cookie，不应影响 ehall / .hrbust.edu.cn
	v.ReplaceAcademic(campus.OfficialHost, []campus.StoredCookie{
		{Name: "JSESSIONID", Value: "acad-1", Host: campus.OfficialHost, Path: "/academic"},
	})
	if err := v.Save(); err != nil {
		t.Fatalf("Save failed: %v", err)
	}

	// 3. 模拟重启 / 关闭窗口后重新加载 Vault
	reloaded := NewCookieVault(vaultPath)
	reloaded.now = func() time.Time { return now.Add(30 * time.Minute) }
	if err := reloaded.Load(); err != nil {
		t.Fatalf("Load failed: %v", err)
	}

	// 应包含 ehall、.hrbust.edu.cn、jwzx(/academic 和 /)，不含 analytics.example.com
	all := reloaded.CookiesForWebView()
	if len(all) != 4 {
		t.Fatalf("expected 4 cookies after reload, got %d: %+v", len(all), all)
	}
	for _, ck := range all {
		if ck.Domain == "analytics.example.com" {
			t.Fatalf("unexpected unmanaged domain persisted: %+v", ck)
		}
		if ck.Expires.IsZero() {
			t.Fatalf("expected restored session cookie %q to have persistent Expires", ck.Name)
		}
	}

	// 4. 教务退出登录：仅删除 jwzx.hrbust.edu.cn，ehall 与 .hrbust.edu.cn 必须保留
	reloaded.DeleteAcademic(campus.OfficialHost)
	ehallCookies := reloaded.CookiesForHost("ehall.hrbust.edu.cn")
	if len(ehallCookies) != 2 {
		t.Fatalf("expected 2 cookies for ehall (host + parent .hrbust.edu.cn), got %d: %+v", len(ehallCookies), ehallCookies)
	}
	if jwzx := reloaded.CookiesForHost(campus.OfficialHost); len(jwzx) != 1 || jwzx[0].Name != "CASTGC" {
		t.Fatalf("expected only parent CASTGC for jwzx after DeleteAcademic, got %+v", jwzx)
	}

	// 5. 超过 TTL 后自动淘汰过期 Cookie
	expired := NewCookieVault(vaultPath)
	expired.now = func() time.Time { return now.Add(48 * time.Hour) }
	if err := expired.Load(); err != nil {
		t.Fatalf("Load failed: %v", err)
	}
	if expired.Len() != 0 {
		t.Fatalf("expected all cookies expired after 48h, got %d", expired.Len())
	}
}
