package ui

import (
	"reflect"
	"testing"

	"github.com/egoist/mygo/ui"
)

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
			if tt.HasText("理工娘的小提示") {
				t.Fatal("first visit not quiet")
			}
			s.Navigate("settings")
			s.Navigate(tc.route)
			tt.Frame()
			if !tt.HasText("理工娘的小提示") {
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
			if tt.HasText("理工娘的小提示") {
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
			if !tt.HasText("理工娘的小提示") {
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
			if tt.HasText("理工娘的小提示") {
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
			if tt.HasText("理工娘的小提示") {
				t.Fatal("first visit should remain quiet")
			}
			s.Navigate("settings")
			s.Navigate("timetable")
			tt.Frame()
			if !tt.HasText("理工娘的小提示") {
				t.Fatal("AI discovery depends on the key or readiness")
			}
			action, text := "从理工娘提示打开 AI 设置", "有调课需求？先配置 AI，我就能帮你整理通知。"
			if tc.ready {
				action, text = "从理工娘提示打开 AI 助手", "有调课需求？把通知交给我，你确认后我再改课表。"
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
