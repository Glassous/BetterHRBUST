package ui

import (
	"bytes"
	"image"
	"image/color"
	"image/png"
	"math"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func dashboardTestPNG(t *testing.T) []byte {
	t.Helper()
	img := image.NewRGBA(image.Rect(0, 0, 32, 18))
	for y := 0; y < 18; y++ {
		for x := 0; x < 32; x++ {
			img.Set(x, y, color.RGBA{R: uint8(40 + x*4), G: uint8(90 + y*5), B: 180, A: 255})
		}
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestDashboardCustomizeRemoveRestoreReorderAndPersistence(t *testing.T) {
	s := newFixture(t, true, true)
	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	if !tt.HasText("自定义主页") || !tt.HasText("设置封面") {
		t.Fatalf("expected dashboard customization entry actions, got %v", tt.Texts())
	}
	clickText(t, tt, "自定义主页")
	if !s.Dashboard.Customizing {
		t.Fatal("clicking 自定义主页 should enter customizing mode")
	}
	saveR, okSave := tt.Find("保存")
	resetR, okReset := tt.Find("重置预设")
	cancelR, okCancel := tt.Find("取消")
	if !okSave || !okReset || !okCancel {
		t.Fatalf("missing custom actions: save=%v reset=%v cancel=%v", okSave, okReset, okCancel)
	}
	if !(saveR.Y < resetR.Y && resetR.Y < cancelR.Y) {
		t.Fatalf("expected actions stacked top-to-bottom save/reset/cancel, got %+v %+v %+v", saveR, resetR, cancelR)
	}
	if cancelR.X < 850 {
		t.Fatalf("expected custom actions aligned right, cancel=%+v", cancelR)
	}
	saveY := saveR.Y
	tt.Scroll(800, 500, 0, 360)
	tt.Advance(200 * time.Millisecond)
	afterSave, ok := tt.Find("保存")
	if !ok || math.Abs(float64(afterSave.Y-saveY)) > 1.5 {
		t.Fatalf("custom actions should stay fixed while scrolling: before=%v after=%+v ok=%v", saveY, afterSave, ok)
	}
	s.DashboardScroll.Y = 0
	tt.Frame()

	// 移除卡片：动画结束后进入已移除集合，底部组件库出现。
	clickText(t, tt, "移除卡片：总 GPA（五分制）")
	if !s.IsDashboardItemHidden(app.DashboardCardGPA) {
		t.Fatalf("GPA card should be removed after animation, hidden=%v", s.Dashboard.DraftHidden)
	}
	if _, ok := tt.Find("移除卡片：总 GPA（五分制）"); ok {
		t.Fatal("removed card should not keep remove button in grid")
	}
	if !tt.HasText("组件库") {
		t.Fatal("library sheet should appear when components are removed")
	}

	// 移除顶部概览文字与课程表预告。
	clickText(t, tt, "移除顶部概览文字")
	clickText(t, tt, "移除课程表预告")
	if !s.IsDashboardItemHidden(app.DashboardHeaderGreeting) || !s.IsDashboardItemHidden(app.DashboardHeaderCourses) {
		t.Fatalf("header items should be removable: %v", s.Dashboard.DraftHidden)
	}
	if tt.HasText("早安，张同学") {
		t.Fatal("removed greeting should not render in scenic island")
	}

	// 展开组件库并点击追加恢复：卡片追加到末尾，顶部区组件恢复原位。
	clickText(t, tt, "组件库")
	if !s.Dashboard.LibraryExpanded {
		t.Fatal("clicking library header should expand sheet")
	}
	clickText(t, tt, "总 GPA（五分制）")
	if s.IsDashboardItemHidden(app.DashboardCardGPA) {
		t.Fatal("tapping library card should restore it")
	}
	if order := s.ActiveDashboardOrder(); order[len(order)-1] != app.DashboardCardGPA {
		t.Fatalf("tapped card should append to end, got %v", order)
	}
	clickText(t, tt, "顶部概览文字")
	if s.IsDashboardItemHidden(app.DashboardHeaderGreeting) || !tt.HasText("早安，张同学") {
		t.Fatal("restoring header greeting should bring it back in original place")
	}
	clickText(t, tt, "课程表预告")
	if s.IsDashboardItemHidden(app.DashboardHeaderCourses) || !tt.HasText("今日课程焦点") {
		t.Fatal("restoring courses preview should bring it back in original place")
	}

	// 拖拽卡片排序：把学期进度拖到近期考试倒计时所在位置。
	tt.Frame()
	semR, okSem := tt.Find("学期进度")
	examR, okExam := tt.Find("近期考试倒计时")
	if !okSem || !okExam {
		t.Fatalf("missing cards for drag: sem=%v exam=%v", okSem, okExam)
	}
	sx, sy := semR.X+semR.W/2, semR.Y+semR.H/2
	gx, gy := examR.X+examR.W/2, examR.Y+examR.H/2
	tt.Move(sx, sy)
	tt.Press(sx, sy)
	tt.Frame()
	tt.Move(gx, gy)
	tt.Frame()
	tt.Release(gx, gy)
	tt.Frame()
	if order := s.ActiveDashboardOrder(); order[0] != app.DashboardCardExam {
		t.Fatalf("drag reorder should move semester card after exam, got %v", order)
	}

	// 取消退出时存在未保存改动：弹出确认弹窗，可保存并退出。
	clickText(t, tt, "移除卡片：培养方案学分")
	clickText(t, tt, "取消")
	if !s.Dashboard.ExitConfirmOpen || !tt.HasText("退出自定义主页？") {
		t.Fatalf("expected exit confirmation dialog, state=%+v", s.Dashboard)
	}
	clickText(t, tt, "保存并退出")
	if s.Dashboard.Customizing || s.Dashboard.ExitConfirmOpen {
		t.Fatal("save-and-exit should leave customize mode")
	}
	layout := s.Dashboard.Layout
	if len(layout.Hidden) == 0 || layout.Order[0] != app.DashboardCardExam {
		t.Fatalf("layout not committed: %+v", layout)
	}
	if _, err := os.Stat(filepath.Join(s.DataDir, app.DashboardLayoutFile)); err != nil {
		t.Fatalf("dashboard layout file missing: %v", err)
	}

	// 重启后保持布局。
	reopened := app.New(app.Options{
		DataDir:      s.DataDir,
		ConfigPath:   s.ConfigPath,
		Snapshot:     s.Snapshot,
		Clock:        &s.Clock,
		ReduceMotion: true,
		RunAsync:     func(run func()) { run() },
	})
	if reopened.Dashboard.Layout.Order[0] != app.DashboardCardExam {
		t.Fatalf("order did not persist across restart: %v", reopened.Dashboard.Layout.Order)
	}
	if reopened.IsDashboardItemHidden(app.DashboardHeaderGreeting) || reopened.IsDashboardItemHidden(app.DashboardHeaderCourses) || !reopened.IsDashboardItemHidden(app.DashboardCardPlan) {
		t.Fatalf("hidden items did not persist correctly: %v", reopened.Dashboard.Layout.Hidden)
	}
	tt2 := ui.NewTester(BuildView(reopened), 1200, 900)
	tt2.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt2.Frame()
	if !tt2.HasText("今日课程焦点") || !tt2.HasText("早安，张同学") {
		t.Fatalf("restored header items should stay visible after restart, texts=%v", tt2.Texts())
	}
}

func TestDashboardCustomizeResetPresetAndHeaderResizeLongPress(t *testing.T) {
	s := newFixture(t, true, true)
	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	clickText(t, tt, "自定义主页")

	handleR, ok := tt.Find("拖动调整顶部图片高度")
	if !ok {
		t.Fatalf("expected single header resize handle, texts=%v", tt.Texts())
	}
	cx, cy := handleR.X+handleR.W/2, handleR.Y+handleR.H/2
	// 未长按直接拖动不应改变高度。
	tt.Move(cx, cy)
	tt.Press(cx, cy)
	tt.Advance(80 * time.Millisecond)
	tt.Move(cx, cy+60)
	tt.Release(cx, cy+60)
	tt.Frame()
	if s.Dashboard.DraftHeaderExtra != 0 {
		t.Fatalf("handle should require long press before dragging, extra=%v", s.Dashboard.DraftHeaderExtra)
	}

	// 长按后拖动才调整高度。
	tt.Move(cx, cy)
	tt.Press(cx, cy)
	tt.Advance(320 * time.Millisecond)
	tt.Frame()
	tt.Move(cx, cy+70)
	tt.Frame()
	tt.Release(cx, cy+70)
	tt.Frame()
	if s.Dashboard.DraftHeaderExtra <= 20 {
		t.Fatalf("long-press drag should extend header height, extra=%v resizing=%v", s.Dashboard.DraftHeaderExtra, s.Dashboard.HeaderResizing)
	}

	// 重置预设清空草稿。
	clickText(t, tt, "移除卡片：学期进度")
	clickText(t, tt, "重置预设")
	if len(s.Dashboard.DraftHidden) != 0 || s.Dashboard.DraftHeaderExtra != 0 {
		t.Fatalf("reset preset should clear draft: hidden=%v extra=%v", s.Dashboard.DraftHidden, s.Dashboard.DraftHeaderExtra)
	}
	if got := s.ActiveDashboardOrder(); len(got) == 0 || got[0] != app.DashboardCardGPA {
		t.Fatalf("reset preset should restore default order: %v", got)
	}
}

func TestDashboardCoverPickAdjustAutoSaveAndRestoreDefault(t *testing.T) {
	s := newFixture(t, false, true)
	coverPath := filepath.Join(s.DataDir, "picked-cover.png")
	if err := os.WriteFile(coverPath, dashboardTestPNG(t), 0o600); err != nil {
		t.Fatal(err)
	}
	s.OpenFile = func(_ mygo.OpenDialogOptions) ([]string, error) { return []string{coverPath}, nil }
	// 通过状态注入文件选择器，避免依赖平台对话框类型细节。
	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.Frame()
	// 先滚动到下方，验证进入调整封面时平滑滚动回顶部。
	s.DashboardScroll.Y = 420
	tt.Frame()

	// 点击「设置封面」经文件选择器载入封面并进入调整界面。
	if err := tt.Click("设置封面"); err != nil {
		t.Fatalf("click cover action: %v", err)
	}
	tt.Advance(16 * time.Millisecond)
	if !s.Dashboard.CoverEditorOpen || s.Dashboard.CoverBitmap == nil {
		t.Fatalf("cover editor should open with decoded bitmap: %+v", s.Dashboard)
	}
	if !s.DashboardScroll.Scrolling() {
		t.Fatal("entering cover editor should start smooth scroll to top")
	}
	y1 := s.DashboardScroll.Y
	if y1 <= 0 {
		t.Fatalf("scroll should not jump instantly to top, Y=%v", y1)
	}
	tt.Advance(16 * time.Millisecond)
	y2 := s.DashboardScroll.Y
	if y2 <= 0 || y2 >= y1 {
		t.Fatalf("smooth scroll should continue toward top gradually: y1=%v y2=%v", y1, y2)
	}
	// 停止平滑滚动以便后续断言。
	s.DashboardScroll.Y = 0
	tt.Frame()

	if !tt.HasText("调整封面") || !tt.HasText("莫奈取色") || !tt.HasText("恢复默认封面") || !tt.HasText("顶部高度预览") {
		t.Fatalf("cover editor controls missing: %v", tt.Texts())
	}
	monetR, okMonet := tt.Find("莫奈取色")
	restoreR, okRestore := tt.Find("恢复默认封面")
	if !okMonet || !okRestore {
		t.Fatalf("expected monet label and restore default button")
	}
	if math.Abs(float64((monetR.Y+monetR.H/2)-(restoreR.Y+restoreR.H/2))) > 24 {
		t.Fatalf("restore default cover should be on same row as monet switch: monet=%+v restore=%+v", monetR, restoreR)
	}
	if err := tt.Click("莫奈取色"); err != nil {
		t.Fatalf("click monet toggle label: %v", err)
	}
	tt.Frame()
	if !s.Dashboard.CoverDraftMonet || s.ColorSource != theme.ColorSourceMonet {
		t.Fatalf("cover monet switch should apply palette from cover: draft=%v source=%v", s.Dashboard.CoverDraftMonet, s.ColorSource)
	}
	if err := tt.Click("莫奈取色"); err != nil {
		t.Fatalf("click monet toggle label off: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverDraftMonet {
		t.Fatal("cover monet switch should toggle off")
	}

	s.Dashboard.CoverDraftZoom = 2.1
	s.Dashboard.CoverDraftOffsetX = 0.35
	s.Dashboard.CoverDraftOffsetY = -0.25
	s.Dashboard.CoverDraftExtra = 64
	tt.Frame()
	// 取消（等价返回）自动保存当前状态。
	clickText(t, tt, "取消")
	if s.Dashboard.CoverEditorOpen {
		t.Fatal("cancel should close cover editor")
	}
	if math.Abs(s.Dashboard.Layout.CoverZoom-2.1) > 0.001 || s.Dashboard.Layout.CoverOffsetX != 0.35 ||
		s.Dashboard.Layout.CoverOffsetY != -0.25 || math.Abs(float64(s.Dashboard.Layout.HeaderExtraHeight)-64) > 0.5 {
		t.Fatalf("cover editor should auto-save on cancel/back: %+v", s.Dashboard.Layout)
	}
	if s.Dashboard.Layout.CoverFile == "" {
		t.Fatal("cover file should be saved")
	}

	// 重新打开验证持久化，并恢复默认封面（清除封面文件与状态）。
	reopened := app.New(app.Options{
		DataDir:    s.DataDir,
		ConfigPath: s.ConfigPath,
		Snapshot:   s.Snapshot,
		Clock:      &s.Clock,
		RunAsync:   func(run func()) { run() },
	})
	if reopened.Dashboard.Layout.CoverFile == "" || math.Abs(reopened.Dashboard.Layout.CoverZoom-2.1) > 0.001 {
		t.Fatalf("cover state did not persist: %+v", reopened.Dashboard.Layout)
	}
	if reopened.Dashboard.Layout.CoverFile == "" {
		t.Fatal("reopened state should keep saved cover")
	}

	// 从「调整封面」重新进入编辑界面同样平滑滚动到顶部，并可在界面内恢复默认封面。
	tt.Frame()
	s.DashboardScroll.Y = 200
	tt.Frame()
	if err := tt.Click("调整封面"); err != nil {
		t.Fatalf("click adjust cover: %v", err)
	}
	tt.Advance(16 * time.Millisecond)
	if !s.Dashboard.CoverEditorOpen || !s.DashboardScroll.Scrolling() {
		t.Fatalf("adjust cover should open editor and start smooth scroll, state=%+v", s.Dashboard)
	}
	if s.DashboardScroll.Y <= 0 {
		t.Fatalf("adjust cover should not jump instantly to top, Y=%v", s.DashboardScroll.Y)
	}
	y1 = s.DashboardScroll.Y
	tt.Advance(16 * time.Millisecond)
	if y2 := s.DashboardScroll.Y; y2 <= 0 || y2 >= y1 {
		t.Fatalf("adjust cover scroll should progress smoothly: y1=%v y2=%v", y1, y2)
	}
	s.DashboardScroll.Y = 0
	tt.Frame()
	if err := tt.Click("恢复默认封面"); err != nil {
		t.Fatalf("click restore default cover: %v", err)
	}
	tt.Frame()
	if s.Dashboard.Layout.CoverFile != "" || s.Dashboard.CoverBitmap != nil || s.Dashboard.CoverEditorOpen {
		t.Fatalf("restore default should clear cover and close editor: %+v", s.Dashboard)
	}
	if _, err := os.Stat(filepath.Join(s.DataDir, app.DashboardCoverFile)); !os.IsNotExist(err) {
		t.Fatalf("cover file should be removed, err=%v", err)
	}
}

func TestDashboardLibraryLongPressDragToTargetAndAutoScroll(t *testing.T) {
	s := newFixture(t, true, true)
	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	clickText(t, tt, "自定义主页")
	if tt.HasText("组件库") {
		t.Fatal("library sheet should be hidden when no removed components exist")
	}
	clickText(t, tt, "移除卡片：总 GPA（五分制）")
	clickText(t, tt, "移除卡片：学期进度")
	if !tt.HasText("组件库") {
		t.Fatal("library sheet should appear after removals")
	}
	clickText(t, tt, "组件库")
	if !s.Dashboard.LibraryExpanded {
		t.Fatal("library should expand on header click")
	}
	libR, okLib := tt.Find("学期进度")
	targetR, okTarget := tt.Find("近期考试倒计时")
	if !okLib || !okTarget {
		t.Fatalf("missing library item or target card: lib=%v target=%v", okLib, okTarget)
	}
	lx, ly := libR.X+libR.W/2, libR.Y+libR.H/2
	tx, ty := targetR.X+targetR.W/2, targetR.Y+targetR.H/2
	tt.Move(lx, ly)
	tt.Press(lx, ly)
	tt.Advance(320 * time.Millisecond)
	tt.Frame()
	if s.Dashboard.LibraryDragKey != app.DashboardCardSemester {
		t.Fatalf("long press should start dragging library item, state=%+v", s.Dashboard)
	}
	if s.Dashboard.LibraryExpanded {
		t.Fatal("library sheet should collapse while long-press dragging")
	}
	tt.Move(tx, ty)
	tt.Frame()
	tt.Release(tx, ty)
	tt.Frame()
	if s.IsDashboardItemHidden(app.DashboardCardSemester) {
		t.Fatal("dragged library card should be restored on drop")
	}
	order := s.ActiveDashboardOrder()
	idx := -1
	for i, key := range order {
		if key == app.DashboardCardSemester {
			idx = i
		}
	}
	if idx < 0 || idx == len(order)-1 || idx == 0 {
		t.Fatalf("dragged card should insert at target position instead of append/keep original: %v", order)
	}
}

func TestDashboardDragAutoScrollIntegration(t *testing.T) {
	s := newFixture(t, true, true)
	tt := ui.NewTester(BuildView(s), 1000, 700)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	clickText(t, tt, "自定义主页")
	clickText(t, tt, "移除卡片：总 GPA（五分制）")
	tt.Frame()
	// 模拟组件库长按拖拽指针停留在靠近底部（组件库所在区域）。
	s.Dashboard.LibraryDragKey = app.DashboardCardGPA
	s.Dashboard.PointerY = 695
	s.Dashboard.ViewportBottom = 700
	s.DashboardScroll.Y = 0
	tt.Frame()
	if s.DashboardScroll.Y <= 0 {
		t.Fatalf("expected auto scroll while dragging near bottom, Y=%v", s.DashboardScroll.Y)
	}
}
