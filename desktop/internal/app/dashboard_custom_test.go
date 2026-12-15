package app

import (
	"image"
	"image/color"
	"math"
	"slices"
	"testing"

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
