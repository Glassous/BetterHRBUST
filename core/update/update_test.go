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
