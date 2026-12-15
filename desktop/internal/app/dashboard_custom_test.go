package app

import (
	"bytes"
	"image"
	"image/color"
	"image/png"
	"math"
	"os"
	"path/filepath"
	"slices"
	"testing"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
)

func TestDashboardCustomizationHelpers(t *testing.T) {
	order := NormalizeDashboardOrder([]string{"notices", "unknown", "gpa", "notices", "exam"})
	wantPrefix := []string{DashboardCardNotices, DashboardCardGPA, DashboardCardExam}
	if !slices.Equal(order[:3], wantPrefix) || len(order) != len(DashboardCardOrder()) {
		t.Fatalf("unexpected normalized order: %v", order)
	}
	for _, key := range DashboardCardOrder() {
		if slices.Index(order, key) < 0 {
			t.Fatalf("normalized order missing %q: %v", key, order)
		}
	}

	moved := MoveDashboardCard(order, DashboardCardGPA, DashboardCardNotices)
	if moved[0] != DashboardCardGPA || slices.Index(moved, DashboardCardNotices) != 1 {
		t.Fatalf("moveByKey result wrong: %v", moved)
	}

	base := []string{DashboardCardGPA, DashboardCardSemester, DashboardCardExam, DashboardCardPlan}
	without := []string{DashboardCardExam, DashboardCardPlan}
	inserted := MoveDashboardCardToVisibleIndex(base, DashboardCardGPA, without, 1)
	if !slices.Equal(inserted, []string{DashboardCardSemester, DashboardCardExam, DashboardCardGPA, DashboardCardPlan}) {
		t.Fatalf("moveToVisibleIndex result wrong: %v", inserted)
	}
	appended := MoveDashboardCardToVisibleIndex(base, DashboardCardGPA, without, 2)
	if appended[len(appended)-1] != DashboardCardGPA {
		t.Fatalf("moveToVisibleIndex end should append after last visible: %v", appended)
	}
	empty := MoveDashboardCardToVisibleIndex(base, DashboardCardSemester, nil, 0)
	if empty[0] != DashboardCardSemester {
		t.Fatalf("moveToVisibleIndex with empty visible list should insert at head: %v", empty)
	}

	hidden := NormalizeDashboardHidden([]string{DashboardCardExam, "bad", DashboardHeaderCourses, DashboardCardGPA, DashboardCardExam})
	if !slices.Equal(hidden, []string{DashboardHeaderCourses, DashboardCardGPA, DashboardCardExam}) {
		t.Fatalf("normalized hidden wrong: %v", hidden)
	}

	if got := DashboardHeaderExtraClamp(-5); got != 0 {
		t.Fatalf("extra clamp low = %v", got)
	}
	if got := DashboardHeaderExtraClamp(999); got != DashboardHeaderMaxExtra {
		t.Fatalf("extra clamp high = %v", got)
	}

	// 自动滚动纯函数：远离底部为 0，越接近底部越快，拖到组件库区域仍保持加速。
	viewport := float32(800)
	if DashboardAutoScrollSpeed(600, viewport, 0) != 0 {
		t.Fatal("expected no auto scroll far from bottom")
	}
	slow := DashboardAutoScrollSpeed(730, viewport, 0)
	fast := DashboardAutoScrollSpeed(780, viewport, 0)
	faster := DashboardAutoScrollSpeed(800, viewport, 0)
	if !(slow > 0 && fast > slow && faster > fast) {
		t.Fatalf("expected auto scroll speed to increase near bottom: slow=%v fast=%v faster=%v", slow, fast, faster)
	}
	if inLibrary := DashboardAutoScrollSpeed(770, viewport, 0); inLibrary <= slow {
		t.Fatalf("expected library area to remain scrolling faster: %v <= %v", inLibrary, slow)
	}
	if maxed := DashboardAutoScrollSpeed(2000, viewport, 0); maxed != DashboardAutoScrollSpeed(viewport+400, viewport, 0) {
		t.Fatalf("expected auto scroll speed to cap: %v", maxed)
	}
}

func TestDashboardCoverGlassColorAndGeometryHelpers(t *testing.T) {
	// 采样：纯色图片应得到经 luminance gain 压暗后的基色，且玻璃 tint 应用 RGB*0.72 与 alpha 0.68。
	img := image.NewNRGBA(image.Rect(0, 0, 80, 45))
	for y := 0; y < 45; y++ {
		for x := 0; x < 80; x++ {
			img.SetNRGBA(x, y, color.NRGBA{R: 200, G: 120, B: 60, A: 255})
		}
	}
	base := SampleCourseBaseColor(img, 400, 225, 1, 0, 0)
	if base.A != 255 || base.R == 0 {
		t.Fatalf("unexpected sampled base color: %+v", base)
	}
	// 白色图片 luminance 高，gain 应为 0.30（低于 0.86 上限），结果约 0.30*255。
	white := image.NewNRGBA(image.Rect(0, 0, 8, 8))
	for y := 0; y < 8; y++ {
		for x := 0; x < 8; x++ {
			white.SetNRGBA(x, y, color.NRGBA{R: 255, G: 255, B: 255, A: 255})
		}
	}
	brightBase := SampleCourseBaseColor(white, 400, 225, 1, 0, 0)
	if math.Abs(float64(brightBase.R)-0.30*255) > 3 {
		t.Fatalf("bright cover should be limited by gain 0.30: %+v", brightBase)
	}
	tint := CourseGlassTint(ui.RGB(100, 50, 200))
	if tint.A < 170 || tint.A > 178 {
		t.Fatalf("course glass alpha should be 0.68, got %+v", tint)
	}
	if math.Abs(float64(tint.R)-(100*0.72)) > 2 || math.Abs(float64(tint.G)-(50*0.72)) > 2 || math.Abs(float64(tint.B)-(200*0.72)) > 2 {
		t.Fatalf("course glass tint RGB should be base*0.72, got %+v", tint)
	}

	// 偏移钳制与平移：放大后按 spare 余量映射，zoom=1 时无余量不生效。
	if ClampCoverOffset(2) != 1 || ClampCoverOffset(-3) != -1 {
		t.Fatal("ClampCoverOffset should clamp to [-1,1]")
	}
	if ox, oy := PanDashboardCoverBy(0, 0, 40, 20, 1, 80, 45, 400, 225); ox != 0 || oy != 0 {
		t.Fatalf("pan at zoom=1 should not move: %v %v", ox, oy)
	}
	ox, oy := PanDashboardCoverBy(0, 0, 40, -20, 2, 80, 45, 400, 225)
	if ox <= 0 || oy >= 0 {
		t.Fatalf("pan should follow drag direction when zoomed: ox=%v oy=%v", ox, oy)
	}
	// 缩放：焦点缩放后指针下的画面点保持，且偏移不超过 [-1,1]。
	z, zx, zy := ZoomDashboardCoverAt(1, 0, 0, 200, 112.5, 80, 45, 400, 225, 1.5)
	if math.Abs(float64(z-1.5)) > 1e-4 || zx != 0 || zy != 0 {
		t.Fatalf("zoom at center should keep zero offset: z=%v ox=%v oy=%v", z, zx, zy)
	}
	z2, zx2, zy2 := ZoomDashboardCoverAt(1, 0, 0, 100, 50, 80, 45, 400, 225, 2)
	if z2 != 2 || zx2 == 0 || zy2 == 0 {
		t.Fatalf("zoom around off-center point should adjust offsets: z=%v ox=%v oy=%v", z2, zx2, zy2)
	}
	if zx2 < -1 || zx2 > 1 || zy2 < -1 || zy2 > 1 {
		t.Fatalf("zoom offsets must stay clamped: %v %v", zx2, zy2)
	}
	if z3, _, _ := ZoomDashboardCoverAt(2.8, 0, 0, 200, 100, 80, 45, 400, 225, 5); z3 != 3 {
		t.Fatalf("zoom should clamp to 3, got %v", z3)
	}
}

func TestDashboardMenuStateAndExtraClamp(t *testing.T) {
	s := New(Options{DisableIO: true})
	s.ToggleDashboardMenu()
	if !s.Dashboard.MenuOpen {
		t.Fatal("ToggleDashboardMenu should open")
	}
	s.CloseDashboardMenu()
	if s.Dashboard.MenuOpen {
		t.Fatal("CloseDashboardMenu should close")
	}
	s.OpenDashboardMenu()
	s.EnterDashboardCustomize()
	if s.Dashboard.MenuOpen || !s.Dashboard.Customizing {
		t.Fatalf("entering customize should close menu: %+v", s.Dashboard)
	}
	s.OpenDashboardMenu()
	s.OpenDashboardCoverEditor()
	if s.Dashboard.MenuOpen {
		t.Fatal("opening cover editor should close menu")
	}
	if got := DashboardCoverExtraMax(900, 400); got != DashboardHeaderMaxExtra {
		t.Fatalf("tall viewport should allow max extra, got %v", got)
	}
	if got := DashboardCoverExtraMax(600, 450); got != 0 {
		t.Fatalf("short viewport should clamp extra to 0, got %v", got)
	}
	if got := DashboardCoverExtraMax(0, 400); got != DashboardHeaderMaxExtra {
		t.Fatalf("unknown viewport should fall back to max extra, got %v", got)
	}
}

func TestDashboardCoverMediaKindAndLimits(t *testing.T) {
	cases := map[string]string{
		"cover.png":  DashboardCoverKindStatic,
		"cover.jpg":  DashboardCoverKindStatic,
		"cover.webp": DashboardCoverKindStatic,
		"cover.gif":  DashboardCoverKindAnimated,
		"cover.apng": DashboardCoverKindAnimated,
		"cover.mp4":  DashboardCoverKindVideo,
		"cover.MOV":  DashboardCoverKindVideo,
		"cover.webm": DashboardCoverKindVideo,
	}
	for name, want := range cases {
		if got := DashboardCoverKindForFile(name); got != want {
			t.Fatalf("%s: kind=%q want %q", name, got, want)
		}
	}
	if NormalizeDashboardCoverKind("bogus") != DashboardCoverKindStatic {
		t.Fatal("unknown kind should default to static")
	}
	if NormalizeDashboardCoverKind("video") != DashboardCoverKindVideo || NormalizeDashboardCoverKind("animated") != DashboardCoverKindAnimated {
		t.Fatal("normalize cover kind failed")
	}
	if NormalizeDashboardCoverPlayback("once") != DashboardCoverPlaybackOnce ||
		NormalizeDashboardCoverPlayback("") != DashboardCoverPlaybackLoop ||
		NormalizeDashboardCoverPlayback("bogus") != DashboardCoverPlaybackLoop {
		t.Fatal("normalize cover playback failed")
	}
	if !DashboardCoverIsDynamic(DashboardCoverKindAnimated) || !DashboardCoverIsDynamic(DashboardCoverKindVideo) || DashboardCoverIsDynamic(DashboardCoverKindStatic) {
		t.Fatal("dynamic kind detection failed")
	}
	if got := DashboardCoverFileName(DashboardCoverKindStatic, "x.png"); got != DashboardCoverFile {
		t.Fatalf("static file name=%q", got)
	}
	if got := DashboardCoverFileName(DashboardCoverKindAnimated, "x.gif"); got != "dashboard-cover.gif" {
		t.Fatalf("animated file name=%q", got)
	}
	if got := DashboardCoverFileName(DashboardCoverKindVideo, "x.MP4"); got != "dashboard-cover.mp4" {
		t.Fatalf("video file name=%q", got)
	}
	if err := ValidateDashboardCoverFile(DashboardCoverKindAnimated, DashboardCoverMaxAnimatedBytes); err != nil {
		t.Fatalf("animated at limit should pass: %v", err)
	}
	if err := ValidateDashboardCoverFile(DashboardCoverKindAnimated, DashboardCoverMaxAnimatedBytes+1); err == nil {
		t.Fatal("animated over limit should fail")
	}
	if err := ValidateDashboardCoverFile(DashboardCoverKindVideo, DashboardCoverMaxVideoBytes+1); err == nil {
		t.Fatal("video over limit should fail")
	}
	if err := ValidateDashboardCoverFile(DashboardCoverKindStatic, DashboardCoverMaxVideoBytes*2); err != nil {
		t.Fatalf("static should not be limited: %v", err)
	}
}

func writeSolidPNG(t *testing.T, dir, name string, col color.RGBA) string {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, 48, 36))
	for y := 0; y < 36; y++ {
		for x := 0; x < 48; x++ {
			img.SetRGBA(x, y, col)
		}
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(dir, name)
	if err := os.WriteFile(path, buf.Bytes(), 0o600); err != nil {
		t.Fatal(err)
	}
	return path
}

func TestDashboardCoverMonetSyncOnReplaceAndToastClose(t *testing.T) {
	dir := t.TempDir()
	s := New(Options{
		DataDir:    dir,
		ConfigPath: filepath.Join(dir, "config.yaml"),
		RunAsync:   func(fn func()) { fn() },
	})
	// 验证 Toast 默认启用关闭按钮。
	s.Toast("通知关闭按钮检查")
	if len(s.PendingToasts) != 1 || !s.PendingToasts[0].ShowClose {
		t.Fatalf("expected Toast to set ShowClose=true, got %+v", s.PendingToasts)
	}

	// 验证透明图像检测。
	transImg := image.NewNRGBA(image.Rect(0, 0, 16, 16))
	if !ImageHasTransparentPixels(transImg) {
		t.Fatal("expected transparent image to be detected")
	}

	// 1. 设置红色封面并开启莫奈取色。
	redPath := writeSolidPNG(t, dir, "red.png", color.RGBA{R: 220, G: 40, B: 40, A: 255})
	if err := s.SetDashboardCoverFile(redPath); err != nil {
		t.Fatalf("set red cover: %v", err)
	}
	s.Dashboard.CoverDraftMonet = true
	s.ApplyDashboardCoverMonet(true)
	s.CommitDashboardCoverEditor()
	seedRed := s.SeedColor
	themeRed := s.CurrentTheme().Colors.Primary

	// 2. 开启莫奈取色后更换为绿色封面：编辑态预览应立刻同步为绿色莫奈色。
	greenPath := writeSolidPNG(t, dir, "green.png", color.RGBA{R: 30, G: 190, B: 85, A: 255})
	if err := s.SetDashboardCoverFile(greenPath); err != nil {
		t.Fatalf("replace with green cover: %v", err)
	}
	if !s.Dashboard.CoverDraftMonet {
		t.Fatal("expected CoverDraftMonet to stay enabled when replacing cover")
	}
	seedGreen := s.SeedColor
	if seedGreen == seedRed {
		t.Fatalf("expected SeedColor to update immediately on cover replace, stayed %+v", seedGreen)
	}
	if len(s.ExtractedPalette) == 0 || s.ExtractedPalette[0] != seedGreen {
		t.Fatalf("expected ExtractedPalette to sync with new cover seed %+v, got %+v", seedGreen, s.ExtractedPalette)
	}
	if s.CurrentTheme().Colors.Primary == themeRed {
		t.Fatal("expected CurrentTheme primary color to update immediately after replacing cover")
	}

	// 3. 取消应完整回滚回红色封面及红色莫奈主题。
	s.CancelDashboardCoverEditor()
	if s.SeedColor != seedRed || s.CurrentTheme().Colors.Primary != themeRed {
		t.Fatalf("expected Cancel to rollback Monet seed to %+v, got %+v", seedRed, s.SeedColor)
	}

	// 4. 在编辑态内先勾选莫奈开关再重选蓝色图片，同样应保留莫奈开关并即时同步为蓝色莫奈。
	s.SetDashboardCoverMonet(false)
	s.OpenDashboardCoverEditor()
	s.Dashboard.CoverDraftMonet = true
	s.ApplyDashboardCoverMonet(true)
	bluePath := writeSolidPNG(t, dir, "blue.png", color.RGBA{R: 35, G: 110, B: 235, A: 255})
	if err := s.SetDashboardCoverFile(bluePath); err != nil {
		t.Fatalf("reselect blue cover in editor: %v", err)
	}
	if !s.Dashboard.CoverDraftMonet || s.ColorSource != theme.ColorSourceMonet || s.SeedColor == seedRed {
		t.Fatalf("expected draft Monet to stay on and sync to blue seed, draft=%v source=%v seed=%+v",
			s.Dashboard.CoverDraftMonet, s.ColorSource, s.SeedColor)
	}
	s.CommitDashboardCoverEditor()
	if !s.Dashboard.Layout.CoverMonet || s.Config.UI.SeedColor != theme.FormatHexColor(s.SeedColor) {
		t.Fatalf("expected committed CoverMonet & persisted SeedColor to match, layout=%v cfg=%q seed=%+v",
			s.Dashboard.Layout.CoverMonet, s.Config.UI.SeedColor, s.SeedColor)
	}
}
