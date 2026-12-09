package app

import (
	"testing"

	"github.com/egoist/mygo"
)

func TestIsNekoHubDownloadURL(t *testing.T) {
	tests := []struct {
		name string
		raw  string
		want bool
	}{
		{
			name: "s3 presigned attachment",
			raw:  "https://oss.example.com/bucket/123.pdf?X-Amz-Algorithm=AWS4-HMAC-SHA256&response-content-disposition=attachment%3B%20filename%2A%3DUTF-8%27%27%25E5%25A4%258D%25E5%258F%2598%25E5%2587%25BD%25E6%2595%25B0.pdf",
			want: true,
		},
		{
			name: "blob url",
			raw:  "blob:https://hrbustnekohub.vodyanitsa.top/550e8400-e29b-41d4-a716-446655440000",
			want: true,
		},
		{
			name: "inline preview",
			raw:  "https://oss.example.com/bucket/123.pdf?response-content-disposition=inline%3B%20filename%3Da.pdf",
			want: false,
		},
		{
			name: "external webpage",
			raw:  "https://github.com/Glassous/BetterHRBUST",
			want: false,
		},
		{
			name: "empty",
			raw:  "   ",
			want: false,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := isNekoHubDownloadURL(tc.raw); got != tc.want {
				t.Fatalf("isNekoHubDownloadURL(%q) = %v, want %v", tc.raw, got, tc.want)
			}
		})
	}
}

func TestIsAbortedNekoHubLoad(t *testing.T) {
	if !isAbortedNekoHubLoad(&mygo.LoadError{Code: 9, Description: "COREWEBVIEW2_WEB_ERROR_STATUS 9"}) {
		t.Fatal("expected WebView2 code 9 to be treated as aborted load")
	}
	if !isAbortedNekoHubLoad(&mygo.LoadError{Code: -3, Description: "ERR_ABORTED"}) {
		t.Fatal("expected Chromium ERR_ABORTED (-3) to be treated as aborted load")
	}
	if isAbortedNekoHubLoad(&mygo.LoadError{Code: -105, Description: "ERR_NAME_NOT_RESOLVED"}) {
		t.Fatal("did not expect DNS failure to be treated as aborted load")
	}
}

func TestResolveDesktopDownloadFileName(t *testing.T) {
	presigned := "https://oss.example.com/bucket/raw-key?response-content-disposition=attachment%3B%20filename%2A%3DUTF-8%27%27%25E5%25A4%258D%25E5%258F%2598%25E5%2587%25BD%25E6%2595%25B0%25E6%2594%25BB%25E7%2595%25A5.pdf"
	if got := resolveDesktopDownloadFileName(presigned, "", ""); got != "复变函数攻略.pdf" {
		t.Fatalf("got %q, want %q", got, "复变函数攻略.pdf")
	}
	if got := resolveDesktopDownloadFileName("https://oss.example.com/a", `attachment; filename="高数笔记.zip"`, ""); got != "高数笔记.zip" {
		t.Fatalf("got %q, want %q", got, "高数笔记.zip")
	}
}

func TestStartNekoHubDownloadDeduplicatesActiveURL(t *testing.T) {
	s := &State{DisableIO: true}
	url := "https://oss.example.com/bucket/a.pdf?response-content-disposition=attachment%3B%20filename%3Da.pdf"
	s.StartNekoHubDownload(url, "")
	if s.NekoHub.nextDownloadID != 1 {
		t.Fatalf("expected 1st download ID=1, got %d", s.NekoHub.nextDownloadID)
	}
	s.StartNekoHubDownload(url, "")
	if s.NekoHub.nextDownloadID != 1 {
		t.Fatalf("expected duplicate active URL to be ignored, got ID=%d", s.NekoHub.nextDownloadID)
	}
}
