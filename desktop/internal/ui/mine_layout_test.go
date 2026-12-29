package ui

import (
	"testing"

	"github.com/egoist/mygo/ui"
)

func TestSettingsPrimaryEntriesStayDiscoverable(t *testing.T) {
	for _, tc := range []struct {
		name string
		w, h int
		font float64
		dark bool
		wide bool
	}{
		{"wide", 1280, 820, 1, false, true},
		{"compact", 480, 1000, 1.5, false, false},
		{"medium-dark", 850, 1000, 1.5, true, false},
	} {
		t.Run(tc.name, func(t *testing.T) {
			s := newFixtureState(t, true)
			s.Dashboard.Layout.Appearance.Font = tc.font
			s.SystemDark = tc.dark
			s.Navigate("settings")
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetDark(tc.dark)
			tt.Frame()
			guide, ok1 := tt.AccessByRole(ui.RoleButton, "开始导览")
			ai, ok2 := tt.AccessByRole(ui.RoleButton, "配置 AI 助手")
			if !ok1 || !ok2 || guide.Offscreen || ai.Offscreen || guide.Bounds.H <= 0 || ai.Bounds.H <= 0 {
				t.Fatalf("guide and AI config must both be visible on the settings landing viewport: guide=%+v AI=%+v", guide, ai)
			}
			if tc.wide && ai.Bounds.X <= guide.Bounds.X {
				t.Fatalf("wide content should place the two independent entry cards side by side: guide=%+v AI=%+v", guide.Bounds, ai.Bounds)
			}
			if !tc.wide && ai.Bounds.Y <= guide.Bounds.Y {
				t.Fatalf("compact/medium should stack entries in reading order: guide=%+v AI=%+v", guide.Bounds, ai.Bounds)
			}
			appearance, ok3 := tt.Find("外观与主题")
			if !ok3 || appearance.Y <= ai.Bounds.Y {
				t.Fatalf("existing appearance card should remain directly after AI/guide: %+v", appearance)
			}
		})
	}
}

func TestSettingsAiConfigurationKeepsKeyPrivateAndActions(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("settings")
	s.Dashboard.Layout.Appearance.Font = 1.5
	fakeKey := "demo-key-do-not-use"
	s.Settings.AIAPIKey = fakeKey
	// Re-entering settings after having explicitly revealed the key earlier
	// must start with the key masked again.
	s.Settings.ShowAPIKey = true
	tt := ui.NewTester(BuildView(s), 480, 1000)
	if err := tt.Click("配置 AI 助手"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if !s.Settings.AIDialogOpen || s.Settings.ShowAPIKey {
		t.Fatal("AI entry did not open masked settings")
	}
	foundPassword := false
	for _, node := range tt.AccessAll() {
		if node.Password {
			foundPassword = true
			if node.Value == fakeKey {
				t.Fatal("masked key exposed in accessibility value")
			}
		}
	}
	if !foundPassword || tt.HasText(fakeKey) {
		t.Fatal("secret field not masked")
	}
	testButton, ok := tt.AccessByRole(ui.RoleButton, "测试 AI 连接")
	if !ok || testButton.Offscreen || testButton.Bounds.H <= 0 {
		t.Fatalf("test connection should be reachable alongside model/key without scrolling advanced parameters: %+v", testButton)
	}
	if _, ok := tt.Find("数据出网与隐私同意"); !ok {
		t.Fatal("existing consent explanation must remain")
	}
	if err := tt.Click("完成"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if s.Settings.AIDialogOpen || s.Settings.AIAPIKey != fakeKey {
		t.Fatal("closing settings changed the key")
	}
	if err := tt.Click("开始导览"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	if !s.Guide.Active {
		t.Fatal("guide entry no longer starts the live guide")
	}
}
