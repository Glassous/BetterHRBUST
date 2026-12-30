package ui

import (
	"bytes"
	"encoding/json"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/egoist/mygo/ui"
)

func tinyPNG(t *testing.T) []byte {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, 8, 8))
	for y := 0; y < 8; y++ {
		for x := 0; x < 8; x++ {
			img.Set(x, y, color.RGBA{R: 90, G: 120, B: 210, A: 255})
		}
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestAboutDialogContributorsFetchAvatarsAndOpenProfile(t *testing.T) {
	avatarPNG := tinyPNG(t)
	var baseURL string
	mux := http.NewServeMux()
	mux.HandleFunc("/contributors", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Query().Get("page") != "1" {
			_, _ = fmt.Fprint(w, `[]`)
			return
		}
		payload := []map[string]any{
			{"login": "dependabot[bot]", "avatar_url": baseURL + "/avatar/bot.png", "contributions": 99, "type": "Bot"},
			{"login": "alice", "avatar_url": baseURL + "/avatar/alice.png", "contributions": 12, "type": "User"},
			{"login": "bob", "avatar_url": baseURL + "/avatar/bob.png", "contributions": 30, "type": "User"},
		}
		_ = json.NewEncoder(w).Encode(payload)
	})
	mux.HandleFunc("/avatar/", func(w http.ResponseWriter, _ *http.Request) {
		w.Header().Set("Content-Type", "image/png")
		_, _ = w.Write(avatarPNG)
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()
	baseURL = srv.URL

	s := newFixture(t, true, true)
	s.ContributorsAPIURL = srv.URL + "/contributors"
	var opened string
	s.OpenExternalFn = func(raw string) error {
		opened = raw
		return nil
	}
	s.Navigate("settings")
	tt := ui.NewTester(BuildView(s), 1280, 1400)
	tt.Frame()
	tt.Scroll(640, 900, 0, 280)
	tt.Frame()
	clickText(t, tt, "许可声明与开源清单")
	clickText(t, tt, "Contributors")

	if !s.Contributors.Loaded || len(s.Contributors.Result.Contributors) != 2 {
		t.Fatalf("expected two normalized contributors, got %+v", s.Contributors)
	}
	if got := s.Contributors.Result.Contributors[0].Login; got != "bob" {
		t.Fatalf("expected contributors sorted by contributions desc, first=%q", got)
	}
	if !tt.HasText("Contributors（2）") || !tt.HasText("alice") || !tt.HasText("bob") {
		t.Fatalf("contributors UI missing expected names/count: %v", tt.Texts())
	}
	if tt.HasText("dependabot") {
		t.Fatalf("bot contributor should be filtered out")
	}
	if _, err := os.Stat(filepath.Join(s.DataDir, appContributorsCacheFile())); err != nil {
		t.Fatalf("expected contributors cache file: %v", err)
	}
	avatarURL := s.Contributors.Result.Contributors[0].SmallAvatarURL()
	if s.Contributors.Avatars[avatarURL] == nil {
		t.Fatalf("expected avatar bitmap to load from %s, failed=%v", avatarURL, s.Contributors.AvatarFailed)
	}
	if !strings.Contains(avatarURL, "s=96") {
		t.Fatalf("expected small avatar URL size=96, got %q", avatarURL)
	}

	if err := tt.Click("bob"); err != nil {
		t.Fatalf("click contributor username: %v", err)
	}
	if opened != "https://github.com/bob" {
		t.Fatalf("username click should open GitHub profile, got %q", opened)
	}
	if err := tt.Click("打开 alice 的 GitHub 主页"); err != nil {
		t.Fatalf("click contributor profile button: %v", err)
	}
	if opened != "https://github.com/alice" {
		t.Fatalf("profile button should open GitHub profile, got %q", opened)
	}
}

func appContributorsCacheFile() string {
	return "contributors-cache.json"
}

func TestAboutDialogContributorsCachedFallbackAndFailureRetry(t *testing.T) {
	// 1. 网络失败但存在过期缓存：回退到最近一次缓存并标注缓存。
	badSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		http.Error(w, "upstream down", http.StatusBadGateway)
	}))
	defer badSrv.Close()

	s := newFixture(t, true, true)
	cachePath := filepath.Join(s.DataDir, appContributorsCacheFile())
	old := about.ContributorsResult{
		FetchedAt: time.Now().Add(-2 * about.ContributorsCacheTTL),
		Contributors: []about.Contributor{
			{Login: "cached-user", AvatarURL: "http://127.0.0.1:1/avatar.png", Contributions: 7, Type: "User"},
		},
	}
	if err := about.WriteContributorCache(cachePath, old); err != nil {
		t.Fatal(err)
	}
	s.ContributorsAPIURL = badSrv.URL + "/contributors"
	s.Settings.AboutDialogOpen = true
	s.Settings.AboutTab = 2
	s.Navigate("settings")
	s.LoadContributors(true)
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.Frame()

	if !s.Contributors.Loaded || !s.Contributors.Result.Stale {
		t.Fatalf("expected stale cache fallback, got %+v", s.Contributors)
	}
	if !tt.HasText("cached-user") || !tt.HasText("缓存") || !tt.HasText("当前无法连接 GitHub") {
		t.Fatalf("cached fallback annotation missing: %v", tt.Texts())
	}

	// 2. 完全没有缓存且网络失败：显示暂时无法加载与重试按钮，随后重试成功。
	s2 := newFixture(t, true, true)
	fail := atomic.Bool{}
	fail.Store(true)
	goodSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if fail.Load() {
			http.Error(w, "down", http.StatusInternalServerError)
			return
		}
		_ = json.NewEncoder(w).Encode([]map[string]any{
			{"login": "recovered", "avatar_url": "http://127.0.0.1:1/avatar.png", "contributions": 3, "type": "User"},
		})
	}))
	defer goodSrv.Close()
	s2.ContributorsAPIURL = goodSrv.URL + "/contributors"
	s2.Settings.AboutDialogOpen = true
	s2.Settings.AboutTab = 2
	s2.Navigate("settings")
	s2.LoadContributors(true)
	tt2 := ui.NewTester(BuildView(s2), 1280, 900)
	tt2.Frame()
	if s2.Contributors.Error == "" || !tt2.HasText("暂时无法加载贡献者") || !tt2.HasText("重试") {
		t.Fatalf("expected error state with retry, state=%+v texts=%v", s2.Contributors, tt2.Texts())
	}
	fail.Store(false)
	if err := tt2.Click("重试"); err != nil {
		t.Fatalf("click retry: %v", err)
	}
	tt2.Frame()
	tt2.Frame()
	if !s2.Contributors.Loaded || !tt2.HasText("recovered") || !tt2.HasText("Contributors（1）") {
		t.Fatalf("retry should load contributors, state=%+v", s2.Contributors)
	}
}

func TestAboutDialogContributorsLoadingPlaceholderAndAvatarFallback(t *testing.T) {
	s := newFixture(t, true, true)
	s.DisableIO = true
	s.Contributors.Loading = true
	s.Settings.AboutDialogOpen = true
	s.Settings.AboutTab = 2
	s.Navigate("settings")
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.Frame()
	if !tt.HasText("正在加载贡献者") {
		t.Fatalf("expected loading placeholder, got %v", tt.Texts())
	}

	// 头像加载失败时仍显示圆形首字母占位徽章。
	s.Contributors.Loading = false
	s.Contributors.Loaded = true
	s.Contributors.Result = about.ContributorsResult{
		FetchedAt: time.Now(),
		Contributors: []about.Contributor{
			{Login: "zoe", AvatarURL: "::bad-url::", Contributions: 1, Type: "User"},
		},
	}
	s.Contributors.AvatarFailed = map[string]bool{}
	tt.Frame()
	if !tt.HasText("zoe") || !tt.HasText("Z") {
		t.Fatalf("expected fallback initial avatar for failed image: %v", tt.Texts())
	}
}
