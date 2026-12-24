package update

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestVersionComparison(t *testing.T) {
	if got := NormalizeVersion("desktop-v2.1.3-beta"); got != "2.1.3" {
		t.Fatalf("NormalizeVersion = %q, want 2.1.3", got)
	}
	if CompareVersions("1.0", "1.0.0") != 0 {
		t.Fatalf("1.0 and 1.0.0 should compare equal")
	}
	if !IsNewerVersion("desktop-v1.10.0", "1.2.9") {
		t.Fatalf("1.10.0 should be newer than 1.2.9")
	}
	if IsNewerVersion("1.2.0", "v1.2.0") {
		t.Fatalf("same version should not be newer")
	}
	if IsNewerVersion("nightly", "1.0.0") || IsNewerVersion("1.0.0", "unknown") {
		t.Fatalf("unparseable versions must return false")
	}
}

func TestFetchLatestReleaseAndCheckUpdate(t *testing.T) {
	status := http.StatusOK
	body := `{"tag_name":"desktop-v2.2.0","name":"BetterHRBUST 2.2.0","body":"修复若干问题","html_url":"https://github.com/Glassous/BetterHRBUST/releases/tag/v2.2.0","published_at":"2026-10-01T08:00:00Z"}`

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("X-GitHub-Api-Version") != "2022-11-28" {
			t.Fatalf("missing GitHub API version header")
		}
		w.WriteHeader(status)
		_, _ = w.Write([]byte(body))
	}))
	defer srv.Close()

	client := NewClient(srv.URL)
	res, err := client.CheckUpdate(context.Background(), "2.1.0")
	if err != nil || !res.HasUpdate || res.Release == nil || res.Release.Version != "2.2.0" {
		t.Fatalf("CheckUpdate = %+v, err=%v", res, err)
	}

	// 无 Release（404）不视为错误
	status = http.StatusNotFound
	body = `{}`
	res404, err := client.CheckUpdate(context.Background(), "2.1.0")
	if err != nil || res404.HasUpdate || res404.Release != nil {
		t.Fatalf("expected clean no-update on 404, got %+v err=%v", res404, err)
	}

	// 429 限流明确提示
	status = http.StatusTooManyRequests
	if _, err := client.FetchLatestRelease(context.Background()); err == nil || err.Error() != "请求过于频繁，请稍后再试" {
		t.Fatalf("expected rate limit error, got %v", err)
	}
}

func TestMirrorPreferredAndFallsBackToGitHub(t *testing.T) {
	var hitMirror, hitGitHub int
	mirrorSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		hitMirror++
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{"code":0,"message":"ok","data":{
			"tagName":"v2.9.0","version":"2.9.0","name":"BetterHRBUST v2.9.0","notes":"中转说明",
			"releaseUrl":"https://github.com/Glassous/BetterHRBUST/releases/tag/v2.9.0","publishedAt":"2026-12-24T08:00:00Z","stale":false,
			"assets":[
				{"name":"BetterHRBUST-2.9.0-windows-setup.exe","downloadUrl":"https://cdn.example.com/releases/v2.9.0/win.exe"},
				{"name":"BetterHRBUST-2.9.0-android.apk","downloadUrl":"https://cdn.example.com/releases/v2.9.0/a.apk"},
				{"name":"BetterHRBUST-2.9.0-linux-amd64.deb","downloadUrl":"https://cdn.example.com/releases/v2.9.0/l.deb"}
			]
		}}`))
	}))
	defer mirrorSrv.Close()

	ghSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		hitGitHub++
		_, _ = w.Write([]byte(`{"tag_name":"v2.9.0","html_url":"https://github.com/Glassous/BetterHRBUST/releases/tag/v2.9.0"}`))
	}))
	defer ghSrv.Close()

	// 1. 中转可用：只请求中转
	c := NewClient(ghSrv.URL)
	c.MirrorURL = mirrorSrv.URL
	c.HTTP = mirrorSrv.Client()
	res, err := c.CheckUpdate(context.Background(), "2.8.0")
	if err != nil || !res.HasUpdate || res.Release == nil {
		t.Fatalf("中转优先检测失败: %+v err=%v", res, err)
	}
	if hitMirror != 1 || hitGitHub != 0 {
		t.Fatalf("中转可用时不应请求 GitHub：mirror=%d github=%d", hitMirror, hitGitHub)
	}
	if got := SelectPlatformDownloadURL(res.Release.Assets, "android", "arm64"); got != "https://cdn.example.com/releases/v2.9.0/a.apk" {
		t.Fatalf("Android 附件选择错误: %s", got)
	}
	if got := SelectPlatformDownloadURL(res.Release.Assets, "windows", "amd64"); got != "https://cdn.example.com/releases/v2.9.0/win.exe" {
		t.Fatalf("Windows 附件选择错误: %s", got)
	}
	if res.Release.DownloadTarget() != res.Release.DownloadURL && res.Release.DownloadURL == "" {
		t.Fatal("DownloadTarget 回退异常")
	}

	// 2. 中转返回 503：自动回退 GitHub 直连
	hitMirror, hitGitHub = 0, 0
	brokenMirror := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		hitMirror++
		w.WriteHeader(http.StatusBadGateway)
	}))
	defer brokenMirror.Close()
	c2 := NewClient(ghSrv.URL)
	c2.MirrorURL = brokenMirror.URL
	c2.HTTP = brokenMirror.Client()
	res2, err := c2.FetchLatestRelease(context.Background())
	if err != nil || res2 == nil || res2.Version != "2.9.0" {
		t.Fatalf("回退 GitHub 失败: %+v err=%v", res2, err)
	}
	if hitMirror != 1 || hitGitHub != 1 {
		t.Fatalf("中转失败应回退一次 GitHub：mirror=%d github=%d", hitMirror, hitGitHub)
	}

	// 3. DownloadTarget 无直链时回退 ReleaseURL
	empty := &ReleaseInfo{ReleaseURL: "https://example.com/page"}
	if empty.DownloadTarget() != "https://example.com/page" {
		t.Fatalf("DownloadTarget = %s", empty.DownloadTarget())
	}
}
