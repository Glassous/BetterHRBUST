package i18n

import (
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
)

func TestFromHeader(t *testing.T) {
	tests := []struct {
		name   string
		header string
		want   string
	}{
		{"empty header defaults to zh-CN", "", LocaleZH},
		{"whitespace defaults to zh-CN", "   ", LocaleZH},
		{"simple en", "en", LocaleEN},
		{"en-US with q", "en-US,en;q=0.9", LocaleEN},
		{"en_US underscore normalized", "en_US", LocaleEN},
		{"zh-CN", "zh-CN", LocaleZH},
		{"zh-CN with en fallback", "zh-CN,zh;q=0.9,en;q=0.8", LocaleZH},
		{"zh-TW maps to zh-CN", "zh-TW", LocaleZH},
		{"unsupported ja-JP defaults to zh-CN", "ja-JP", LocaleZH},
		{"unsupported then en", "ja-JP,en;q=0.8,zh;q=0.5", LocaleEN},
		{"higher q wins over order", "zh-CN;q=0.5,en-GB;q=0.9", LocaleEN},
		{"zero q ignored", "en;q=0,zh-CN;q=0.5", LocaleZH},
		{"only zero q en falls back to zh-CN", "en;q=0", LocaleZH},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := FromHeader(tc.header); got != tc.want {
				t.Fatalf("FromHeader(%q) = %q, want %q", tc.header, got, tc.want)
			}
		})
	}
}

func TestFromContext(t *testing.T) {
	gin.SetMode(gin.TestMode)

	if got := FromContext(nil); got != LocaleZH {
		t.Fatalf("FromContext(nil) = %q, want %q", got, LocaleZH)
	}

	c, _ := gin.CreateTestContext(httptest.NewRecorder())
	c.Request = httptest.NewRequest(http.MethodGet, "/", nil)
	c.Request.Header.Set("Accept-Language", "en-US,en;q=0.9")
	if got := FromContext(c); got != LocaleEN {
		t.Fatalf("FromContext(en-US) = %q, want %q", got, LocaleEN)
	}

	c2, _ := gin.CreateTestContext(httptest.NewRecorder())
	c2.Request = httptest.NewRequest(http.MethodGet, "/", nil)
	if got := FromContext(c2); got != LocaleZH {
		t.Fatalf("FromContext(no header) = %q, want %q", got, LocaleZH)
	}
}

func TestTAndParity(t *testing.T) {
	// Every key in zh-CN must exist in en and vice versa.
	for k := range messages[LocaleZH] {
		if _, ok := messages[LocaleEN][k]; !ok {
			t.Fatalf("key %q missing in en messages", k)
		}
	}
	for k := range messages[LocaleEN] {
		if _, ok := messages[LocaleZH][k]; !ok {
			t.Fatalf("key %q missing in zh-CN messages", k)
		}
	}

	if got := T(LocaleEN, "public.feedback_too_short"); got != "Feedback is too short. Please enter at least 5 characters" {
		t.Fatalf("unexpected en translation: %q", got)
	}
	if got := T(LocaleZH, "public.feedback_too_short"); got != "反馈内容太短，请至少填写 5 个字" {
		t.Fatalf("unexpected zh-CN translation: %q", got)
	}
	if got := T(LocaleEN, "feedback.reply_send_failed", "timeout"); got != "Failed to send email: timeout" {
		t.Fatalf("unexpected formatted en translation: %q", got)
	}
	if got := T("fr-FR", "common.internal_error"); got != "服务内部错误" {
		t.Fatalf("unsupported locale should fall back to zh-CN, got: %q", got)
	}
	if got := T(LocaleEN, "nonexistent.key"); got != "nonexistent.key" {
		t.Fatalf("missing key should return key itself, got: %q", got)
	}
}
