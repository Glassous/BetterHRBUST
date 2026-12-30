package ui

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"math"
	"reflect"
	"strings"
	"testing"
	"time"

	"github.com/egoist/mygo/ui"
)

func hasMascotSpeech(tt *ui.Tester) bool {
	el, ok := tt.AccessByRole(ui.RoleGroup, "理工娘的小提示")
	return ok && !el.Offscreen
}

func TestMascotTipActualEntryAndDismiss(t *testing.T) {
	for _, tc := range []struct {
		route, action string
		w, h          int
		dark          bool
	}{
		{"exams", "从理工娘提示打开配色设置", 850, 820, false}, {"timetable", "从理工娘提示打开 AI 助手", 480, 900, true},
	} {
		t.Run(tc.route, func(t *testing.T) {
			s := newFixtureState(t, true)
			if tc.route == "timetable" {
				s.Config.LLM.Enabled, s.Config.LLM.Consent = true, true
				s.Config.LLM.APIKey = "synthetic-mascot-key"
				s.Settings.AIAPIKey = "synthetic-mascot-key"
			}
			s.Navigate(tc.route)
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.SetDark(tc.dark)
			tt.Frame()
			if hasMascotSpeech(tt) {
				t.Fatal("first visit not quiet")
			}
			s.Navigate("settings")
			s.Navigate(tc.route)
			tt.Frame()
			if !hasMascotSpeech(tt) {
				t.Fatal("no nonmodal tip after independent second visit")
			}
			for _, n := range []string{tc.action, "关闭本条理工娘提示", "关闭所有理工娘提示"} {
				el, ok := tt.AccessByRole(ui.RoleButton, n)
				if !ok || el.Offscreen || el.Bounds.H <= 0 {
					t.Fatalf("unavailable keyboard/screen-reader action %s: %+v", n, el)
				}
			}
			if err := tt.Click(tc.action); err != nil {
				t.Fatal(err)
			}
			tt.Frame()
			if hasMascotSpeech(tt) {
				t.Fatal("tip should disappear")
			}
			if tc.route == "exams" && s.NavID != "settings" {
				t.Fatal("wrong settings destination")
			}
			if tc.route == "timetable" && (!s.AISheetOpen || s.AI.Streaming) {
				t.Fatal("AI opens without sending a prompt")
			}
		})
	}
}
func TestMascotTipCloseDisableAndGuide(t *testing.T) {
	for _, action := range []string{"关闭本条理工娘提示", "关闭所有理工娘提示", "打开导览", "课程详情", "系统更新"} {
		t.Run(action, func(t *testing.T) {
			s := newFixtureState(t, true)
			s.Navigate("timetable")
			s.Navigate("settings")
			s.Navigate("timetable")
			tt := ui.NewTester(BuildView(s), 1000, 820)
			tt.Frame()
			if !hasMascotSpeech(tt) {
				t.Fatal("missing tip")
			}
			switch action {
			case "打开导览":
				s.StartGuide(true)
			case "课程详情":
				s.Timetable.DetailOpen = true
			case "系统更新":
				s.UpdateDialogOpen = true
			default:
				if err := tt.Click(action); err != nil {
					t.Fatal(err)
				}
			}
			tt.Frame()
			if hasMascotSpeech(tt) {
				t.Fatal("tip still visible during blocking state or after close")
			}
			if action == "关闭所有理工娘提示" && s.MascotTipsEnabled() {
				t.Fatal("not disabled")
			}
		})
	}
}

func TestMascotTipPreferenceReopensInAppearance(t *testing.T) {
	s := newFixtureState(t, true)
	s.SetMascotTipsEnabled(false)
	s.Navigate("appearance")
	tt := ui.NewTester(BuildView(s), 1180, 1560)
	tt.Frame()
	el, ok := tt.AccessByRole(ui.RoleSwitch, "理工娘偶尔提示")
	if !ok || el.Offscreen || el.Checked {
		t.Fatalf("missing disabled preference: %+v", el)
	}
	tt.ClickAt(el.Bounds.X+el.Bounds.W/2, el.Bounds.Y+el.Bounds.H/2)
	tt.Frame()
	if !s.MascotTipsEnabled() {
		t.Fatal("cannot restore tips using the settings switch")
	}
}

func TestMascotTipAIDiscoveryWithoutSetup(t *testing.T) {
	for _, tc := range []struct {
		name                                     string
		enabled, consent, configured, env, ready bool
	}{
		{name: "brand new"},
		{name: "missing key", enabled: true, consent: true},
		{name: "awaiting consent", enabled: true, configured: true},
		{name: "ready key", enabled: true, consent: true, configured: true, ready: true},
		{name: "ready env", enabled: true, consent: true, env: true, ready: true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			t.Setenv("BTH_MASCOT_FAKE_KEY", "synthetic-env-key")
			s := newFixtureState(t, true)
			s.Config.LLM.Enabled, s.Config.LLM.Consent = tc.enabled, tc.consent
			s.Config.LLM.APIKey, s.Config.LLM.APIKeyEnv = "", ""
			if tc.configured {
				s.Config.LLM.APIKey = "synthetic-mascot-key"
			}
			if tc.env {
				s.Config.LLM.APIKeyEnv = "BTH_MASCOT_FAKE_KEY"
			}
			s.Settings.AIAPIKey = s.Config.LLM.APIKey
			s.Settings.AIAPIKeyEnv = s.Config.LLM.APIKeyEnv
			s.Settings.AIConsent = tc.consent
			s.Settings.AIEnabled = tc.enabled
			s.Settings.ShowAPIKey = true // old panel state; setup should reopen masked.
			saved := s.Config.LLM
			before := len(s.ActiveAISession().Messages)
			s.Navigate("timetable")
			tt := ui.NewTester(BuildView(s), 1180, 900)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.Frame()
			if hasMascotSpeech(tt) {
				t.Fatal("first visit should remain quiet")
			}
			s.Navigate("settings")
			s.Navigate("timetable")
			tt.Frame()
			if !hasMascotSpeech(tt) {
				t.Fatal("AI discovery depends on the key or readiness")
			}
			action, text := "从理工娘提示打开 AI 设置", "要调课？配好 AI，我帮你整理通知。"
			if tc.ready {
				action, text = "从理工娘提示打开 AI 助手", "有调课通知？交给我，确认后再改课表。"
			}
			if !tt.HasText(text) {
				t.Fatalf("expected readiness-specific wording: %s", text)
			}
			if err := tt.Click(action); err != nil {
				t.Fatal(err)
			}
			tt.Frame()
			if !s.AISheetOpen || s.AI.Streaming || s.Settings.TestingAI || len(s.ActiveAISession().Messages) != before {
				t.Fatal("discovery should open the existing UI without sending or testing")
			}
			if tc.ready && (s.AI.PanelOpen || !tt.HasText("今明课表")) {
				t.Fatal("configured user should directly see the chat welcome")
			}
			if !tc.ready && (!s.AI.PanelOpen || s.AI.PanelTab != 1 || s.Settings.ShowAPIKey || !tt.HasText("AI 模型设置") || !tt.HasText("DeepSeek API Key")) {
				t.Fatal("unconfigured user should directly reach the sealed original settings")
			}
			if !reflect.DeepEqual(saved, s.Config.LLM) || s.Settings.AIEnabled != tc.enabled || s.Settings.AIConsent != tc.consent {
				t.Fatal("discovery changed credentials, enabled status or consent")
			}
		})
	}
}

func TestMascotTipSpeechGrowsFromActualAvatar(t *testing.T) {
	for _, tc := range []struct {
		name           string
		w, h           int
		font           float64
		expanded, dark bool
	}{
		{"expanded", 1180, 820, 1, true, false},
		{"collapsed", 850, 900, 1.5, false, true},
		{"compact", 400, 880, 1.5, true, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			s := newFixtureState(t, true)
			s.SetSidebarExpanded(tc.expanded)
			s.Dashboard.Layout.Appearance.Font = tc.font
			s.Navigate("timetable")
			s.Navigate("settings")
			s.Navigate("timetable")
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetDark(tc.dark)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.Frame()
			tt.Frame()
			anchorName := "开关 AI 助手抽屉"
			above := tc.expanded && tc.w >= 600
			if above {
				anchorName = "打开 AI 学业助手"
			}
			a, ok := tt.AccessByRole(ui.RoleButton, anchorName)
			if !ok || a.Offscreen {
				t.Fatalf("actual AI avatar absent: %s %+v", anchorName, a)
			}
			bubble, ok := tt.AccessByRole(ui.RoleGroup, "理工娘的小提示")
			if !ok || bubble.Offscreen {
				t.Fatal("speech not attached or offscreen")
			}
			want, got := a.Bounds.Y+a.Bounds.H, bubble.Bounds.Y
			if above {
				want, got = a.Bounds.Y, bubble.Bounds.Y+bubble.Bounds.H
			}
			if math.Abs(float64(want-got)) > 2 || bubble.Bounds.X < 0 || bubble.Bounds.X+bubble.Bounds.W > float32(tc.w)+1 {
				t.Fatalf("bubble is detached or outside: avatar=%+v bubble=%+v", a.Bounds, bubble.Bounds)
			}
			for _, label := range []string{"从理工娘提示打开 AI 设置", "关闭本条理工娘提示", "关闭所有理工娘提示"} {
				el, ok := tt.AccessByRole(ui.RoleButton, label)
				if !ok || el.Offscreen {
					t.Fatalf("unreachable %s", label)
				}
			}
			// Its overlay does not put a modal barrier over the underlying route.
			current := s.Timetable.Week
			wantWeek := "下一周"
			if current >= 20 {
				wantWeek = "上一周"
			}
			if err := tt.Click(wantWeek); err != nil {
				t.Fatal(err)
			}
			tt.Frame()
			if s.Timetable.Week == current {
				t.Fatal("overlay blocks the original timetable control")
			}
			tt.Key(0, ui.KeyEscape)
			tt.Frame()
			if hasMascotSpeech(tt) {
				t.Fatal("speech did not close with Escape")
			}
		})
	}
}

func TestMascotTipShortWindowAndKeyboard(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("timetable")
	s.Navigate("settings")
	s.Navigate("timetable")
	tt := ui.NewTester(BuildView(s), 400, 320)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	if hasMascotSpeech(tt) {
		t.Fatal("short window should not be covered")
	}
	tt.SetSize(400, 880)
	tt.Frame()
	tt.Frame()
	if !hasMascotSpeech(tt) {
		t.Fatal("short viewport consumed unseen hint")
	}
	// Focus order follows the avatar, then the actionable speech bubble.
	for i := 0; i < 60 && !tt.Focused("从理工娘提示打开 AI 设置"); i++ {
		tt.Key(0, ui.KeyTab)
	}
	if !tt.Focused("从理工娘提示打开 AI 设置") {
		t.Fatal("tab cannot reach actual anchored operation")
	}
	tt.Key(0, ui.KeyEnter)
	tt.Frame()
	if !s.AISheetOpen || !s.AI.PanelOpen || s.AI.PanelTab != 1 {
		t.Fatal("keyboard operation did not open AI settings")
	}
}

func TestMascotOpensRealExamPageForMissingRoom(t *testing.T) {
	now := time.Now().In(time.FixedZone("Harbin", 8*3600))
	s := newFixtureState(t, true)
	s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag: "true",
		model.KeySyncMeta:    mustJSON(t, model.SyncMeta{LastSyncAt: uint64(now.UnixMilli())}),
		model.KeyExams:       mustJSON(t, []model.ExamRecord{{CourseID: "Q", CourseName: "示例", Time: now.AddDate(0, 0, 1).Format("2006-01-02") + " 10:10--11:50", Location: "待通知"}}),
	})
	s.Navigate("settings")
	s.Navigate("dashboard")
	v := ui.NewTester(BuildView(s), 1150, 850)
	v.Frame()
	if hasMascotSpeech(v) {
		t.Fatal("first dashboard visit must stay quiet")
	}
	s.Navigate("settings")
	s.Navigate("dashboard")
	v.SetDark(true)
	v.Frame()
	if !hasMascotSpeech(v) {
		t.Fatal("missing room discovery should appear on a return visit")
	}
	if err := v.Click("从理工娘提示打开考试日程"); err != nil {
		t.Fatal(err)
	}
	v.Frame()
	if s.NavID != "exams" || hasMascotSpeech(v) {
		t.Fatalf("destination=%s or stale bubble", s.NavID)
	}
}

func TestMascotExamOverlapTakesPriorityAndLinksToBothRows(t *testing.T) {
	now := time.Now().In(time.FixedZone("Harbin", 8*3600))
	s := newFixtureState(t, true)
	s.Snapshot = model.NewFromPairs(t.TempDir(), map[string]string{
		model.KeySessionFlag: "true",
		model.KeySyncMeta:    mustJSON(t, model.SyncMeta{LastSyncAt: uint64(now.UnixMilli())}),
		model.KeyExams:       mustJSON(t, []model.ExamRecord{{CourseID: "Q", CourseName: "示例", Time: now.AddDate(0, 0, 1).Format("2006-01-02") + " 10:10--11:50", Location: "待通知"}, {CourseID: "B", CourseName: "数据库", Time: now.AddDate(0, 0, 1).Format("2006-01-02") + " 11:00--12:00", Location: "A310"}}),
	})
	s.Navigate("settings")
	s.Navigate("dashboard")
	v := ui.NewTester(BuildView(s), 1150, 850)
	v.Frame()
	if hasMascotSpeech(v) {
		t.Fatal("first dashboard visit must stay quiet")
	}
	s.Navigate("settings")
	s.Navigate("dashboard")
	v.SetDark(true)
	v.Frame()
	if !hasMascotSpeech(v) || !strings.Contains(s.MascotExamOverlapLabel(), "11:00–11:50 重叠") {
		t.Fatal("expected the overlap and its exact intersection, not missing room")
	}
	if err := v.Click("从理工娘提示核对考试时间"); err != nil {
		t.Fatal(err)
	}
	v.Frame()
	if s.NavID != "exams" || hasMascotSpeech(v) || !v.HasText("两场考试时间重叠") {
		t.Fatalf("destination=%s or stale bubble", s.NavID)
	}
}
