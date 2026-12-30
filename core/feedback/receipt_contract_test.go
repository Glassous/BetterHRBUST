package feedback

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/cookiejar"
	"net/http/httptest"
	"net/url"
	"sync/atomic"
	"testing"
)

func TestOnlyConfirmedReceiptCountsAsSuccess(t *testing.T) {
	const valid = `{"code":0,"data":{"id":" sample-receipt ","createdAt":"2030-01-10T08:09:10.123+08:00"}}`
	for _, tt := range []struct {
		name   string
		status int
		body   string
		result string
	}{
		{"ok", 201, valid, "sample-receipt"},
		{"error with plausible data", 500, valid, "unconfirmed"},
		{"gateway page", 200, "<html>upstream unavailable</html>", "unconfirmed"},
		{"missing business code", 200, `{"data":{"id":"sample-receipt"}}`, "unconfirmed"},
		{"missing id", 200, `{"code":0,"data":{"id":"  ","createdAt":"2030-01-10T08:09:10Z"}}`, "unconfirmed"},
		{"missing time", 200, `{"code":0,"data":{"id":"sample-receipt"}}`, "unconfirmed"},
		{"invalid time", 200, `{"code":0,"data":{"id":"sample-receipt","createdAt":"刚刚"}}`, "unconfirmed"},
		{"explicit rejection", 422, `{"code":17,"message":"示例：正文太短"}`, "示例：正文太短"},
	} {
		t.Run(tt.name, func(t *testing.T) {
			srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
				w.WriteHeader(tt.status)
				_, _ = w.Write([]byte(tt.body))
			}))
			defer srv.Close()
			got, err := NewClient(srv.URL).Submit(context.Background(), Payload{Content: "合成的反馈示例", Anonymous: true})
			switch tt.result {
			case "sample-receipt":
				if err != nil || got.ID != tt.result {
					t.Fatalf("%v, %v", got, err)
				}
			case "unconfirmed":
				if !errors.Is(err, ErrUnconfirmed) {
					t.Fatalf("%v, %v", got, err)
				}
			default:
				if err == nil || err.Error() != tt.result {
					t.Fatalf("expected explicit rejection; got %v", err)
				}
			}
		})
	}
}
func TestFeedbackNeverFollowsRedirectOrSendsJarCookies(t *testing.T) {
	var forwarded atomic.Int32
	var received Payload
	dst := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { forwarded.Add(1) }))
	defer dst.Close()
	src := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Cookie") != "" {
			t.Error("cookie transmitted")
		}
		if err := json.NewDecoder(r.Body).Decode(&received); err != nil {
			t.Error(err)
		}
		http.Redirect(w, r, dst.URL, http.StatusTemporaryRedirect)
	}))
	defer src.Close()
	client := NewClient(src.URL)
	client.HTTP.Jar, _ = cookiejar.New(nil)
	u, _ := url.Parse(src.URL)
	client.HTTP.Jar.SetCookies(u, []*http.Cookie{{Name: "test-cookie", Value: "local-only"}})
	_, err := client.Submit(context.Background(), Payload{Content: "  只是本地回归  ", Contact: "示例联系渠道", Signature: "不应发送的署名", Anonymous: true})
	if !errors.Is(err, ErrUnconfirmed) || forwarded.Load() != 0 || received.Signature != "" || received.Contact != "示例联系渠道" || received.Content != "只是本地回归" {
		t.Fatalf("confirmation=%v forwarded=%d submitted=%+v", err, forwarded.Load(), received)
	}
}
func TestReceiptDescribesConfirmedFields(t *testing.T) {
	for _, tt := range []struct {
		p     Payload
		label string
	}{
		{Payload{Anonymous: true}, "仅发送正文"}, {Payload{Anonymous: true, Contact: "测试", Signature: "未使用"}, "未署名，附有联系方式"},
		{Payload{Signature: "示例姓名"}, "附有署名，未留联系方式"}, {Payload{Signature: "示例姓名", Contact: "示例"}, "附有署名和联系方式"},
	} {
		if tt.p.AccompanyingFields() != tt.label {
			t.Fatal(tt.label)
		}
	}
}
