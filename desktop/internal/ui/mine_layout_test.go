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
	}{
		{"wide", 1280, 820, 1, false},
		{"compact", 480, 1000, 1.5, false},
		{"medium-dark", 850, 1000, 1.5, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			s := newFixtureState(t, true)
			s.Dashboard.Layout.Appearance.Font = tc.font
			s.SystemDark = tc.dark
			s.Navigate("settings")
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetDark(tc.dark)
			tt.Frame()
			if _, ok := tt.Find("外观与主题"); !ok {
				t.Fatal("appearance card is missing from the settings page")
			}
			for _, label := range []string{"开始导览", "配置 AI 助手"} {
				for n := 0; n < 8; n++ {
					entry, ok := tt.AccessByRole(ui.RoleButton, label)
					if ok && !entry.Offscreen && entry.Bounds.H > 0 {
						break
					}
					if n == 7 {
						t.Fatalf("settings entry %q is not reachable", label)
					}
					tt.Scroll(float32(tc.w)/2, float32(tc.h)/2, 0, 300)
					tt.Frame()
				}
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
	tt.Scroll(240, 500, 0, 900)
	tt.Frame()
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
	for n := 0; n < 10; n++ {
		if entry, ok := tt.AccessByRole(ui.RoleButton, "开始导览"); ok && !entry.Offscreen && entry.Bounds.H > 0 {
			if err := tt.Click("开始导览"); err != nil {
				t.Fatal(err)
			}
			break
		}
		tt.Scroll(240, 500, 0, -200)
		tt.Frame()
	}
	tt.Frame()
	if !s.Guide.Active {
		t.Fatal("guide entry no longer starts the live guide")
	}
}
