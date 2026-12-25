package browser

import (
	"path/filepath"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/atrust"
)

func TestCookieVaultReplaceAndDeleteATrust(t *testing.T) {
	dir := t.TempDir()
	vault := NewCookieVault(filepath.Join(dir, "browser-cookies.json"))
	vault.now = func() time.Time { return time.Date(2026, 12, 24, 12, 0, 0, 0, time.UTC) }

	// 写入 aTrust 门户与泛域名通票
	changed := vault.ReplaceATrust([]atrust.StoredCookie{
		{Name: "sid", Value: "sid-1", Domain: atrust.DefaultPortalHost, HostOnly: true, Path: "/", Secure: true, HTTPOnly: true},
		{Name: "sdp_user_token", Value: "tok-1", Domain: atrust.DefaultPanDomain, HostOnly: false, Path: "/", Secure: false, HTTPOnly: true},
	})
	if !changed {
		t.Fatal("expected ReplaceATrust to report changed")
	}
	if err := vault.Save(); err != nil {
		t.Fatalf("Save failed: %v", err)
	}

	// 验证泛域名教务主机能匹配到 .atrust.hrbust.edu.cn 的 sdp_user_token，但拿不到 host-only 的 sid
	jwzxCks := vault.CookiesForHost(atrust.DefaultAcademicHost)
	if len(jwzxCks) != 1 || jwzxCks[0].Name != "sdp_user_token" || jwzxCks[0].Domain != "."+atrust.DefaultPanDomain {
		t.Fatalf("unexpected academic host cookies: %+v", jwzxCks)
	}

	// 门户主机能匹配到 sid 与 sdp_user_token
	portalCks := vault.CookiesForHost(atrust.DefaultPortalHost)
	if len(portalCks) != 2 {
		t.Fatalf("expected 2 cookies for portal host, got %+v", portalCks)
	}

	// DeleteATrust 清理所有网关 Cookie
	if !vault.DeleteATrust() {
		t.Fatal("expected DeleteATrust to remove gateway cookies")
	}
	if len(vault.CookiesForHost(atrust.DefaultAcademicHost)) != 0 || len(vault.CookiesForHost(atrust.DefaultPortalHost)) != 0 {
		t.Fatal("expected all aTrust cookies removed after DeleteATrust")
	}
}
