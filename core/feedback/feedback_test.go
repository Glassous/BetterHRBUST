package feedback

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"
)

func TestTextLengthTruncateAndFormat(t *testing.T) {
	text := "好😀世界"
	if got := TextLength(text); got != 4 {
		t.Fatalf("TextLength = %d, want 4", got)
	}
	if got := TruncateCodePoints(text, 2); got != "好😀" {
		t.Fatalf("TruncateCodePoints = %q, want 好😀", got)
	}
	if got := TruncateCodePoints(text, 0); got != "" {
		t.Fatalf("TruncateCodePoints(0) = %q", got)
	}

	loc := time.FixedZone("UTC+8", 8*3600)
	if got := FormatSubmittedAt("2026-09-01T00:05:06Z", loc); got != "2026/9/1 08:05:06" {
		t.Fatalf("FormatSubmittedAt = %q", got)
	}
	if got := FormatSubmittedAt("not-a-time", loc); got != "刚刚" {
		t.Fatalf("FormatSubmittedAt fallback = %q", got)
	}
}

func TestValidateAndSubmitFeedback(t *testing.T) {
	if err := ValidatePayload(Payload{Content: "太短", Anonymous: true}); err == nil {
		t.Fatalf("expected min length validation error")
	}
	if err := ValidatePayload(Payload{Content: strings.Repeat("a", MaxContentLength+1)}); err == nil {
		t.Fatalf("expected max content validation error")
	}

	var gotPayload Payload
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/feedback" || r.Method != http.MethodPost {
			w.WriteHeader(http.StatusNotFound)
			return
		}
		_ = json.NewDecoder(r.Body).Decode(&gotPayload)
		if gotPayload.Signature == "bad" {
			_, _ = w.Write([]byte(`{"code":400,"message":"内容触发审核规则"}`))
			return
		}
		_, _ = w.Write([]byte(`{"code":0,"data":{"id":"fb-101","createdAt":"2026-09-01T12:00:00Z"}}`))
	}))
	defer srv.Close()

	client := NewClient(srv.URL)
	receipt, err := client.Submit(context.Background(), Payload{
		Content:   "课表导出非常顺滑，希望继续加油！",
		Contact:   "foo@example.com",
		Anonymous: true,
	})
	if err != nil {
		t.Fatalf("Submit failed: %v", err)
	}
	if receipt.ID != "fb-101" || !gotPayload.Anonymous || gotPayload.Contact != "foo@example.com" {
		t.Fatalf("unexpected receipt/payload: receipt=%+v payload=%+v", receipt, gotPayload)
	}

	_, err = client.Submit(context.Background(), Payload{
		Content:   "测试服务端业务错误透传",
		Signature: "bad",
	})
	if err == nil || err.Error() != "内容触发审核规则" {
		t.Fatalf("expected server message propagation, got %v", err)
	}
}
