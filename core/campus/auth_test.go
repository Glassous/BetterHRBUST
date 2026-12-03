package campus

import (
	"context"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestLooksLikeImage(t *testing.T) {
	png := []byte("\x89PNG\r\n\x1a\n....")
	jpeg := []byte{0xFF, 0xD8, 0xFF, 0xE0}
	gif := []byte("GIF89a....")
	bmp := []byte("BM\x36\x00\x00\x00")
	webp := append([]byte("RIFF\x24\x00\x00\x00WEBPVP8 "), make([]byte, 8)...)

	cases := []struct {
		name string
		body []byte
		want bool
	}{
		{"png", png, true},
		{"jpeg", jpeg, true},
		{"gif", gif, true},
		{"bmp", bmp, true},
		{"webp", webp, true},
		{"前导空白", append([]byte(" \r\n\t"), png...), true},
		{"前导零字节", append([]byte{0x00, 0x00}, jpeg...), true},
		{"UTF-8 BOM", append([]byte("\xef\xbb\xbf"), png...), true},
		{"html", []byte("<html><body>error</body></html>"), false},
		{"空体", nil, false},
		{"过短", []byte{0xFF}, false},
		{"RIFF 非 WebP", []byte("RIFF\x24\x00\x00\x00WAVEfmt "), false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := looksLikeImage(tc.body); got != tc.want {
				t.Fatalf("looksLikeImage(%q) = %v, want %v", tc.body, got, tc.want)
			}
		})
	}
}

func TestCaptchaAcceptsBrowserDecodableImages(t *testing.T) {
	bmp := append([]byte("BM"), make([]byte, 64)...)
	webp := append([]byte("RIFF\x24\x00\x00\x00WEBPVP8 "), make([]byte, 16)...)

	cases := []struct {
		name        string
		body        []byte
		contentType string
		wantErr     string
	}{
		{"BMP octet-stream", bmp, "application/octet-stream", ""},
		{"WebP 无 Content-Type", webp, "", ""},
		{"未知魔数但声明图片", []byte{0x00, 0x00, 0x01, 0x00}, "image/x-icon", ""},
		{"登录页", []byte(`<form action="j_acegi_security_check"></form>`), "text/html", "教务返回了登录页"},
		{"非图片错误页", []byte(`<html>service unavailable</html>`), "text/html", "Content-Type: text/html"},
		{"空响应", nil, "image/jpeg", "没有返回内容"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			mux := http.NewServeMux()
			mux.HandleFunc("/academic/getCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
				if tc.contentType != "" {
					w.Header().Set("Content-Type", tc.contentType)
				}
				_, _ = w.Write(tc.body)
			})
			srv := httptest.NewServer(mux)
			defer srv.Close()

			svc := NewService(t.TempDir(), time.Now)
			if err := svc.SetBaseURL(srv.URL); err != nil {
				t.Fatal(err)
			}
			raw, err := svc.Captcha(context.Background())
			if tc.wantErr != "" {
				if err == nil || !strings.Contains(err.Error(), tc.wantErr) {
					t.Fatalf("err = %v, want contains %q", err, tc.wantErr)
				}
				return
			}
			if err != nil {
				t.Fatalf("Captcha err = %v", err)
			}
			if len(raw) != len(tc.body) {
				t.Fatalf("body len = %d, want %d", len(raw), len(tc.body))
			}
		})
	}
}
