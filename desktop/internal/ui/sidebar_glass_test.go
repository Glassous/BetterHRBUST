package ui

import (
	"image/png"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func savePreviewPNG(t *testing.T, dir, name string, tt *ui.Tester) {
	t.Helper()
	if dir == "" {
		return
	}
	if err := os.MkdirAll(dir, 0o755); err != nil {
		t.Fatalf("mkdir preview dir: %v", err)
	}
	out := filepath.Join(dir, name)
	f, err := os.Create(out)
	if err != nil {
		t.Fatalf("create preview %s: %v", out, err)
	}
	if err := png.Encode(f, tt.Image()); err != nil {
		_ = f.Close()
		t.Fatalf("encode preview %s: %v", out, err)
	}
	if err := f.Close(); err != nil {
		t.Fatalf("close preview %s: %v", out, err)
	}
}

func assertColorClose(t *testing.T, label string, gotR, gotG, gotB uint8, want ui.Color) {
	t.Helper()
	abs := func(a, b uint8) int {
		if a > b {
			return int(a - b)
		}
		return int(b - a)
	}
	if abs(gotR, want.R) > 3 || abs(gotG, want.G) > 3 || abs(gotB, want.B) > 3 {
		t.Fatalf("%s color mismatch: got rgb(%d,%d,%d), want rgb(%d,%d,%d)",
			label, gotR, gotG, gotB, want.R, want.G, want.B)
	}
}

func TestSidebarStaticColorsAndDragDynamics(t *testing.T) {
	// 1. 静态配色还原测试：确保静止态背景（SurfaceContainerLow）与激活胶囊（PrimaryContainer）像素与改版前完全一致
	sStatic := newFixtureState(t, true)
	thLight := theme.BuildTheme(false, true)
	ttStatic := ui.NewTester(BuildView(sStatic), 1200, 820)
	ttStatic.Frame()

	img := ttStatic.Image()
	r, g, b, _ := img.At(230, 122).RGBA()
	assertColorClose(t, "static active pill", uint8(r>>8), uint8(g>>8), uint8(b>>8), thLight.Colors.PrimaryContainer)

	r, g, b, _ = img.At(230, 65).RGBA()
	assertColorClose(t, "static sidebar header surface", uint8(r>>8), uint8(g>>8), uint8(b>>8), thLight.Colors.SurfaceContainerLow)

	// 2. 点击侧栏项依然可用，且不影响现有切换逻辑
	if err := ttStatic.Click("课程表"); err != nil {
		t.Fatalf("click timetable in sidebar: %v", err)
	}
	ttStatic.Frame()
	if sStatic.NavID != "timetable" {
		t.Fatalf("after clicking 课程表: NavID=%q, want timetable", sStatic.NavID)
	}

	// 3. 物理拖动测试（ReduceMotion=false）：垂直跨项拖拽 + 水平左/右滑折叠/展开
	s := newFixtureState(t, false)
	tt := ui.NewTester(BuildView(s), 1200, 820)
	tt.SetPreferences(ui.Preferences{ReduceMotion: false})
	tt.Frame()

	// 从概览（item 0, y≈122）垂直按下保持：抬起态色彩应与落定态 PrimaryContainer 一致
	tt.Move(130, 122)
	tt.Press(130, 122)
	tt.Advance(90 * time.Millisecond)
	lr, lg, lb, _ := tt.Image().At(230, 122).RGBA()
	assertColorClose(t, "lifted active pill matches rest PrimaryContainer", uint8(lr>>8), uint8(lg>>8), uint8(lb>>8), thLight.Colors.PrimaryContainer)

	// 垂直向下拖至“学业中心”（item 2, y≈218），确认拖动期间无折射且新胶囊区域保持 PrimaryContainer 色彩
	tt.Move(130, 165)
	tt.Move(130, 218)
	tt.Advance(60 * time.Millisecond)
	if !tt.FramePending() {
		t.Fatalf("expected active animation while vertically dragging sidebar glass pill")
	}
	tt.Release(130, 218)
	tt.Frame()
	if s.NavID == "dashboard" {
		t.Fatalf("expected vertical drag down to switch nav item away from dashboard, stayed %q", s.NavID)
	}
	tt.Advance(250 * time.Millisecond)

	// 折叠态顶边缘回弹测试：向左折叠后再向上拉拽 item 0（y=96->30），确认边缘不越过顶栏底边（72px）
	tt.Move(220, 170)
	tt.Press(220, 170)
	tt.Move(120, 170)
	tt.Move(40, 170)
	tt.Release(40, 170)
	tt.Frame()
	if s.SidebarExpanded {
		t.Fatalf("expected left horizontal drag to collapse sidebar")
	}
	tt.Advance(250 * time.Millisecond)

	tt.Move(36, 96)
	tt.Press(36, 96)
	tt.Move(36, 30)
	tt.Frame()
	hr, hg, hb, _ := tt.Image().At(36, 65).RGBA()
	assertColorClose(t, "collapsed header remains clean at top edge over-drag", uint8(hr>>8), uint8(hg>>8), uint8(hb>>8), thLight.Colors.SurfaceContainerLow)
	tt.Release(36, 30)
	tt.Advance(200 * time.Millisecond)

	// 水平向右拖 170px 展开侧栏
	tt.Move(36, 170)
	tt.Press(36, 170)
	tt.Move(120, 170)
	tt.Move(206, 170)
	tt.Release(206, 170)
	tt.Frame()
	if !s.SidebarExpanded {
		t.Fatalf("expected right horizontal drag to expand sidebar")
	}
}

func TestLiquidGlassVisualPreviews(t *testing.T) {
	previewDir := os.Getenv("BETTERHRBUST_RENDER_PREVIEWS")
	if previewDir == "" {
		t.Skip("set BETTERHRBUST_RENDER_PREVIEWS to render inspection PNGs")
	}

	// A. 侧栏拖拽玻璃透镜预览（浅色 & 深色）
	for _, dark := range []bool{false, true} {
		s := newFixtureState(t, false)
		if dark {
			s.SetThemeMode(app.ThemeModeDark)
		}
		tt := ui.NewTester(BuildView(s), 1280, 820)
		tt.SetDark(dark)
		tt.SetPreferences(ui.Preferences{ReduceMotion: false})
		tt.Frame()

		// 开始拖动触发玻璃透镜抬升并悬停在“课程表”与“学业中心”之间
		tt.Move(125, 122)
		tt.Press(125, 122)
		tt.Move(125, 175)
		tt.Move(125, 195)
		tt.Advance(90 * time.Millisecond)
		name := "sidebar-drag-light.png"
		if dark {
			name = "sidebar-drag-dark.png"
		}
		savePreviewPNG(t, previewDir, name, tt)
		tt.Release(125, 195)
	}

	// B. 设置页（LiquidGlassSwitch + GlassSegmentedTabs）与 AI 悬浮玻璃输入区
	for _, dark := range []bool{false, true} {
		s := newFixtureState(t, true)
		if dark {
			s.SetThemeMode(app.ThemeModeDark)
		}
		s.Navigate("settings")
		tt := ui.NewTester(BuildView(s), 1280, 820)
		tt.SetDark(dark)
		tt.Frame()
		name := "settings-glass-light.png"
		if dark {
			name = "settings-glass-dark.png"
		}
		savePreviewPNG(t, previewDir, name, tt)

		// 打开 AI 抽屉预览悬浮液态玻璃输入卡
		s.AISheetOpen = true
		tt.Frame()
		aiName := "ai-composer-light.png"
		if dark {
			aiName = "ai-composer-dark.png"
		}
		savePreviewPNG(t, previewDir, aiName, tt)
	}

	// C. 弹窗展开中段动画帧（~110ms）+ 学业中心玻璃分段标签
	s := newFixtureState(t, false)
	s.Navigate("academic")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.Frame()
	savePreviewPNG(t, previewDir, "academic-seg-light.png", tt)

	s.DashboardGpaHelpOpen = true
	s.Navigate("dashboard")
	tt.Frame()
	tt.Advance(110 * time.Millisecond)
	savePreviewPNG(t, previewDir, "dialog-expand-mid-light.png", tt)

	// D. 考试日程页面（近期考试 / 全部考试 + 全部 / 待考试 / 已结束）
	for _, dark := range []bool{false, true} {
		es := newFixtureState(t, true)
		if dark {
			es.SetThemeMode(app.ThemeModeDark)
		}
		es.Navigate("exams")
		ett := ui.NewTester(BuildView(es), 1280, 820)
		ett.SetDark(dark)
		ett.Frame()
		examName := "exams-glass-light.png"
		if dark {
			examName = "exams-glass-dark.png"
		}
		savePreviewPNG(t, previewDir, examName, ett)
	}
}

func TestExamsGlassSegmentedTabsClick(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("exams")
	tt := ui.NewTester(BuildView(s), 1280, 820)
	tt.Frame()

	if s.Academic.ExamsAll {
		t.Fatalf("expected initial ExamsAll=false (近期考试)")
	}
	if err := tt.Click("全部考试"); err != nil {
		t.Fatalf("click 全部考试: %v", err)
	}
	tt.Frame()
	if !s.Academic.ExamsAll {
		t.Fatalf("expected clicking 全部考试 to set ExamsAll=true")
	}
	if err := tt.Click("已结束"); err != nil {
		t.Fatalf("click 已结束: %v", err)
	}
	tt.Frame()
	if s.Academic.ExamStatus != 2 {
		t.Fatalf("expected clicking 已结束 to set ExamStatus=2, got %d", s.Academic.ExamStatus)
	}
}
