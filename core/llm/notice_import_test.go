package llm

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestExtractNoticeDraftAndDateToWeekDay(t *testing.T) {
	raw := "```json\n{\"action\":\"add\",\"course\":\"程序设计实验\",\"classes\":[\"软件24-1\"],\"target\":{\"date\":\"2026-09-14\",\"unit\":\"base\",\"period\":9,\"span\":2,\"start\":\"18:00\",\"end\":\"19:40\"},\"room\":\"E102\"}\n```"
	draft, err := ExtractNoticeDraft(raw)
	if err != nil {
		t.Fatalf("ExtractNoticeDraft failed: %v", err)
	}
	if draft.Action != "add" || draft.Course != "程序设计实验" || len(draft.Classes) != 1 || draft.Target == nil {
		t.Fatalf("unexpected draft: %+v", draft)
	}

	if _, err := ExtractNoticeDraft("纯文字无JSON"); err == nil {
		t.Fatalf("expected error on missing JSON")
	}

	// 2026-08-31 是 2026秋 第一周周一（见 school-calendar.json）
	w, d, ok := DateToWeekDay("2026-09-14", 1)
	if !ok || w != 3 || d != 1 {
		t.Fatalf("DateToWeekDay = week=%d day=%d ok=%v, want week=3 day=1", w, d, ok)
	}
}

func TestResolveNoticeDraftMoveAddCancel(t *testing.T) {
	rawCells := []model.TimetableCell{
		{
			ID:           "cell-math",
			CourseID:     "071001",
			CourseName:   "高等数学A",
			CourseSeq:    "01",
			Teacher:      "李教授",
			Location:     "西1-101",
			Day:          1,
			SectionIndex: 1,
			Weeks:        "1-16周",
		},
	}

	// move
	moveRes, err := ResolveNoticeDraft(NoticeDraft{
		Action: "move",
		Course: "高等数学",
		Source: &NoticeDraftSlot{Date: "2026-08-31", Unit: "combine", Period: 1},
		Target: &NoticeDraftSlot{Date: "2026-09-09", Unit: "base", Period: 5},
		Room:   "新1-202",
	}, 1, rawCells, 1000)
	if err != nil || moveRes.Record == nil {
		t.Fatalf("move failed: %v", err)
	}
	if moveRes.Record.Week != 1 || moveRes.Record.TargetWeek != 2 || moveRes.Record.TargetDay != 3 || moveRes.Record.TargetBaseSection != 5 || moveRes.Record.Location != "新1-202" {
		t.Fatalf("move record = %+v", moveRes.Record)
	}

	// cancel
	cancelRes, err := ResolveNoticeDraft(NoticeDraft{
		Action: "cancel",
		Course: "高等数学",
		Source: &NoticeDraftSlot{Date: "2026-08-31", Unit: "combine", Period: 1},
		Reason: "国庆调休",
	}, 1, rawCells, 1000)
	if err != nil || cancelRes.Cancel == nil || cancelRes.Cancel.Reason != "国庆调休" {
		t.Fatalf("cancel failed: %+v, err=%v", cancelRes, err)
	}

	// unknown rejected
	if _, err := ResolveNoticeDraft(NoticeDraft{Action: "unknown", Reason: "日期存在歧义"}, 1, rawCells, 1000); err == nil || !strings.Contains(err.Error(), "日期存在歧义") {
		t.Fatalf("expected unknown reason rejection, got %v", err)
	}
}

func TestParseNoticeWithAIImageDataURL(t *testing.T) {
	var sawImagePart bool
	var gotTemp float64
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		var body map[string]any
		_ = json.NewDecoder(r.Body).Decode(&body)
		if tVal, ok := body["temperature"].(float64); ok {
			gotTemp = tVal
		}
		msgs, _ := body["messages"].([]any)
		if len(msgs) >= 2 {
			uMsg, _ := msgs[1].(map[string]any)
			if parts, ok := uMsg["content"].([]any); ok {
				for _, p := range parts {
					pm, _ := p.(map[string]any)
					if pm["type"] == "image_url" {
						sawImagePart = true
					}
				}
			}
		}
		w.Header().Set("Content-Type", "text/event-stream")
		payload := `{"action":"add","course":"嵌入式实训","classes":[],"target":{"date":"2026-09-14","unit":"combine","period":5},"room":"工程中心302"}`
		chunk, _ := json.Marshal(map[string]any{
			"choices": []any{
				map[string]any{"delta": map[string]any{"content": payload}},
			},
		})
		_, _ = fmt.Fprintf(w, "data: %s\n\ndata: [DONE]\n\n", chunk)
	}))
	defer srv.Close()

	client := NewClient(srv.URL+"/v1", "sk-test", "gpt-4o-mini", 0.7, 5*time.Second)
	res, err := ParseNoticeWithAI(context.Background(), client, NoticeImportRequest{
		ImageDataURL: EncodeImageDataURL("image/png", []byte("png-bytes")),
		PublishDate:  "2026-09-10",
		CurrentWeek:  2,
		NowMillis:    2000,
	})
	if err != nil {
		t.Fatalf("ParseNoticeWithAI failed: %v", err)
	}
	if !sawImagePart {
		t.Fatalf("expected multimodal image_url content part in request")
	}
	if gotTemp != 0 {
		t.Fatalf("expected temperature=0 in request, got %v (caller client temp=%v)", gotTemp, client.Temperature)
	}
	if res.Entry == nil || res.Entry.CourseName != "嵌入式实训" || res.Entry.Week != 3 || res.Entry.Day != 1 || res.Entry.Location != "工程中心302" {
		t.Fatalf("unexpected result: %+v", res.Entry)
	}
}

func TestInvalidNoticeDateNeverBecomesAnotherDay(t *testing.T) {
	cell := model.TimetableCell{ID: "t", CourseName: "实验课", CourseID: "T", Day: 1, SectionIndex: 1, Weeks: "1-18周"}
	for _, action := range []string{"add", "move"} {
		for _, raw := range []string{"2026-11-31", "2026-09-14x", "2026-09-140", "下个月某天"} {
			draft := NoticeDraft{Action: action, Course: "实验课", Source: &NoticeDraftSlot{Date: "2026-09-14", Period: 1}, Target: &NoticeDraftSlot{Date: raw, Period: 2}}
			got, err := ResolveNoticeDraft(draft, 3, []model.TimetableCell{cell}, 1000)
			if err == nil || got.Entry != nil || got.Record != nil {
				t.Errorf("%s %q produced %q (err=%v)", action, raw, got.Summary, err)
			}
		}
	}
	// 只改节次且没有另指日期时，应继续沿用周一。
	got, err := ResolveNoticeDraft(NoticeDraft{Action: "move", Course: "实验课", Source: &NoticeDraftSlot{Date: "2026-09-14", Period: 1}, Target: &NoticeDraftSlot{Period: 2}}, 3, []model.TimetableCell{cell}, 1000)
	if err != nil || got.Record == nil || got.Record.TargetDay != 1 || got.Record.TargetWeek != 3 || got.Record.TargetCombineSection != 2 {
		t.Fatalf("same-day time change: %+v %v", got, err)
	}
}
