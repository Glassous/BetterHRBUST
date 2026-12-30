package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/egoist/mygo/ui"
	"net/http"
	"net/http/httptest"
	"testing"
)

func TestFeedbackDenialKeepsDraftAndSuccessDescribesTheContactActuallySent(t *testing.T) {
	// newFixtureState has no school transport. Only the feedback client is enabled, pointed at loopback.
	s := newFixtureState(t, true)
	status := http.StatusBadGateway
	response := `{"code":0,"data":{"id":"plausible","createdAt":"2030-01-10T10:20:30Z"}}`
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(status)
		fmt.Fprint(w, response)
	}))
	defer srv.Close()
	s.FeedbackClient = feedback.NewClient(srv.URL)
	s.Navigate("settings")
	s.Feedback.Open = true
	s.Feedback.Draft = feedback.Payload{Content: "仅供本机测试的反馈", Contact: "测试联系方式", Anonymous: true}
	s.SubmitFeedback()
	tt := ui.NewTester(BuildView(s), 1280, 2000)
	if s.Feedback.Receipt.Ready || s.Feedback.Draft.Content != "仅供本机测试的反馈" || !tt.HasText("未能确认反馈是否收到") {
		t.Fatal("failed response must not clear draft or show a receipt")
	}
	status = http.StatusCreated
	response = `{"code":0,"data":{"id":"local-receipt","createdAt":"2030-01-10T10:20:30Z"}}`
	s.SubmitFeedback()
	tt = ui.NewTester(BuildView(s), 1280, 2000)
	if !s.Feedback.Receipt.Ready || !tt.HasText("local-receipt") || !tt.HasText("未署名，附有联系方式") {
		t.Fatal("confirmed receipt should name included fields, not echo their values")
	}
	if tt.HasText("测试联系方式") {
		t.Fatal("receipt should not repeat private contact text")
	}
	clickText(t, tt, "再写一条")
	if s.Feedback.Draft.Contact != "" || s.Feedback.AccompanyingFields != "" || s.Feedback.Receipt.Ready {
		t.Fatal("new form reused previous receipt")
	}
}
