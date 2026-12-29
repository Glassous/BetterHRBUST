package ui

import (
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
