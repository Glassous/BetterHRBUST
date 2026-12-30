package ui

import (
	"image/png"
	"os"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
)

func TestLoginStageVisualProbe(t *testing.T) {
	out := os.Getenv("BTH_LOGIN_VISUAL")
	if out == "" {
		t.Skip("explicit screenshots")
	}
	for _, tc := range []struct {
		name           string
		w, h           int
		font           float64
		vpn, dark      bool
		connected, mfa bool
	}{
		{"direct-wide", 1180, 820, 1, false, false, false, false},
		{"direct-compact", 400, 880, 1.5, false, true, false, false},
		{"vpn-wide", 1180, 820, 1, true, false, false, false},
		{"vpn-compact", 400, 880, 1.5, true, true, false, false},
		{"vpn-connected-wide", 1180, 820, 1, true, false, true, false},
		{"vpn-connected-compact", 400, 880, 1.5, true, true, true, false},
		{"vpn-mfa-compact", 400, 880, 1.5, true, true, false, true},
	} {
		t.Run(tc.name, func(t *testing.T) {
			s := app.New(app.Options{DataDir: t.TempDir(), DisableIO: true, ReduceMotion: true, RunAsync: func(fn func()) { t.Fatal("visual probe must not make network requests") }})
			s.SetSidebarExpanded(false)
			s.Dashboard.Layout.Appearance.Font = tc.font
			if tc.dark {
				s.SetThemeMode(app.ThemeModeDark)
			} else {
				s.SetThemeMode(app.ThemeModeLight)
			}
			s.Navigate("login")
			if tc.vpn {
				s.SetConnectionMode(config.ConnectionModeATrust)
			}
			if tc.connected {
				s.ATrust.Connected = true
				s.ATrust.HasWebProxy = true
				s.ATrust.HasPortal = true
			}
			if tc.mfa {
				s.ATrust.NeedMFA = true
			}
			tt := ui.NewTester(BuildView(s), tc.w, tc.h)
			tt.SetDark(tc.dark)
			tt.SetPreferences(ui.Preferences{ReduceMotion: true})
			tt.Frame()
			if err := os.MkdirAll(out, 0755); err != nil {
				t.Fatal(err)
			}
			file, err := os.Create(filepath.Join(out, tc.name+".png"))
			if err != nil {
				t.Fatal(err)
			}
			defer file.Close()
			if err = png.Encode(file, tt.Image()); err != nil {
				t.Fatal(err)
			}
		})
	}
}
