package ui

import (
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

func TestAppearanceRouteAndSliderPersistence(t *testing.T) {
	s := newFixture(t, true, true)
	s.Navigate("settings")
	tt := ui.NewTester(BuildView(s), 1120, 1000)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	clickText(t, tt, "界面设置")
	tt.Advance(time.Second)
	tt.Frame()
	if s.Router.Path() != app.RouteAppearance || !tt.HasText("下一节课") {
		t.Fatalf("route=%s %v", s.Router.Path(), tt.Texts())
	}
	for _, name := range []string{"字号", "圆角"} {
		access, ok := tt.Access(name)
		if !ok {
			t.Fatalf("missing slider: %s", name)
		}
		b := access.Bounds
		tt.Press(b.X+b.W*.5, b.Y+b.H*.5)
		tt.Frame()
		tt.Move(b.X+b.W*.83, b.Y+b.H*.5)
		tt.Frame()
		tt.Release(b.X+b.W*.83, b.Y+b.H*.5)
		tt.Frame()
	}
	a := s.Dashboard.Layout.Appearance
	if a.Font <= 1.1 || a.Radius <= 1.1 {
		t.Fatalf("unchanged %v", a)
	}
	reloaded := app.New(app.Options{DataDir: s.DataDir})
	if a != reloaded.Dashboard.Layout.Appearance {
		t.Fatalf("persistence %v vs %v", a, reloaded.Dashboard.Layout.Appearance)
	}
	if s.CurrentTheme().Shapes.Full != 9999 {
		t.Fatal("pill shape changed")
	}
	clickText(t, tt, "返回设置")
	tt.Frame()
	if s.Router.Path() != app.RouteSettings {
		t.Fatal("return route")
	}
}

func TestAppearancePreviews(t *testing.T) {
	s := newFixture(t, true, false)
	s.Navigate("appearance")
	for _, size := range []int{780, 1140} {
		if size == 780 {
			s.Dashboard.Layout.Appearance.Font = 1.5
			s.Dashboard.Layout.Appearance.Radius = 2
		} else {
			s.ResetAppearance()
		}
		tt := ui.NewTester(BuildView(s), size, 1050)
		tt.Frame()
		if !tt.HasText("计算机组成原理") || !tt.HasText("节能模式") {
			t.Fatal(tt.Texts())
		}
		if size == 780 {
			captureAppearance(t, tt, "large.png")
		} else {
			captureAppearance(t, tt, "appearance.png")
		}
	}
	s.Navigate("dashboard")
	s.Dashboard.LandscapeOpen = true
	tt := ui.NewTester(BuildView(s), 1140, 900)
	tt.Frame()
	if !tt.HasText("星空") {
		t.Fatal(tt.Texts())
	}
	captureAppearance(t, tt, "themes.png")
	clickText(t, tt, "星空")
	tt.Frame()
	if s.Dashboard.Layout.Appearance.Landscape != "stars" {
		t.Fatal("preset selection failed")
	}
	if app.Landscapes[0].ID != "custom" {
		t.Fatalf("expected custom landscape first, got %s", app.Landscapes[0].ID)
	}
}

func TestAIChatPanelExpandAndAssistantNameCustomization(t *testing.T) {
	s := newFixture(t, true, true)
	s.AISheetOpen = true
	tt := ui.NewTester(BuildView(s), 1280, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	// 验证顶部居中名称胶囊与中间瀑布流卡片
	if !tt.HasText("BetterHRBUST") || !tt.HasText("学业进度") || !tt.HasText("今明课表") || !tt.HasText("一句话加课") {
		t.Fatalf("missing Android-style AI suggestions or header: %v", tt.Texts())
	}
	// 点击头像区域展开历史记录/设置面板
	clickText(t, tt, "AI 助手头像")
	tt.Frame()
	if !s.AI.PanelOpen {
		t.Fatal("clicking assistant avatar should expand AI panel")
	}
	if !tt.HasText("历史记录") || !tt.HasText("设置") {
		t.Fatalf("expected history and settings tabs in expanded panel: %v", tt.Texts())
	}
	// 修改自定义助手名称
	s.SetAssistantName("工大小助手")
	tt.Frame()
	if !tt.HasText("工大小助手") {
		t.Fatalf("expected custom assistant name in panel header: %v", tt.Texts())
	}
	// 返回对话态，顶部名称同步更新
	clickText(t, tt, "返回对话")
	tt.Frame()
	if s.AI.PanelOpen {
		t.Fatal("clicking back button should close expanded AI panel")
	}
	if !tt.HasText("工大小助手") {
		t.Fatalf("expected custom assistant name in top header: %v", tt.Texts())
	}
}

func captureAppearance(t *testing.T, tt *ui.Tester, name string) {
	t.Helper()
	if dir := os.Getenv("BHR_APPEARANCE_SHOTS"); dir != "" {
		f, err := os.Create(filepath.Join(dir, name))
		if err != nil {
			t.Fatal(err)
		}
		defer f.Close()
		if err := png.Encode(f, tt.Image()); err != nil {
			t.Fatal(err)
		}
	}
}

func TestAppearanceLargeTextPages(t *testing.T) {
	s := newFixture(t, true, false)
	s.Dashboard.Layout.Appearance = app.Appearance{Font: 1.5, Radius: 2, Landscape: "city"}
	for _, nav := range []string{"dashboard", "timetable"} {
		s.Navigate(nav)
		tt := ui.NewTester(BuildView(s), 840, 950)
		tt.Frame()
		tt.Advance(time.Second)
		tt.Frame()
		if !tt.HasText("操作系统原理") {
			t.Fatalf("%s missing course at max scale: %v", nav, tt.Texts())
		}
		captureAppearance(t, tt, nav+".png")
	}
}
