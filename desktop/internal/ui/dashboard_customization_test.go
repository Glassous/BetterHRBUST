package ui

import (
	"bytes"
	"image"
	"image/color"
	"image/gif"
	"image/png"
	"math"
	"os"
	"path/filepath"
	"slices"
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

	if tt.HasText("上次同步 ") || tt.HasText("刷新同步教务数据") {
		t.Fatalf("normal dashboard state should not show last-sync or refresh UI")
	}
	if tt.HasText("自定义主页") || tt.HasText("设置封面") || tt.HasText("调整封面") {
		t.Fatalf("menu actions should be hidden before opening the three-dot menu: %v", tt.Texts())
	}
	moreInfo, okMore := tt.Access("更多选项")
	if !okMore || moreInfo.Bounds.W < 40 || moreInfo.Bounds.H < 40 {
		t.Fatalf("expected accessible three-dot menu button, got ok=%v info=%+v", okMore, moreInfo)
	}

	// 展开三点菜单：无封面时行顺序为 设置封面 → 自定义主页，且点外部关闭。
	clickText(t, tt, "更多选项")
	tt.Frame()
	if !s.Dashboard.MenuOpen {
		t.Fatal("clicking three-dot button should open the menu")
	}
	setR, okSet := tt.Find("设置封面")
	customR, okCustom := tt.Find("自定义主页")
	if !okSet || !okCustom {
		t.Fatalf("expanded menu should show cover/customize rows: set=%v custom=%v", okSet, okCustom)
	}
	if !(setR.Y < customR.Y) {
		t.Fatalf("expected 设置封面 above 自定义主页, got set=%+v custom=%+v", setR, customR)
	}
	if tt.HasText("莫奈取色") {
		t.Fatal("menu should not show monet row when there is no cover")
	}
	tt.ClickAt(600, 500)
	tt.Frame()
	if s.Dashboard.MenuOpen {
		t.Fatal("clicking outside menu should close it")
	}
	if tt.HasText("设置封面") || tt.HasText("自定义主页") {
		t.Fatal("menu rows should disappear after closing")
	}

	// 再次展开并进入自定义主页。
	clickText(t, tt, "更多选项")
	tt.Frame()
	clickText(t, tt, "自定义主页")
	if !s.Dashboard.Customizing {
		t.Fatal("clicking 自定义主页 should enter customizing mode")
	}
	if s.Dashboard.MenuOpen {
		t.Fatal("entering customize mode should close the menu")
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
	clickText(t, tt, "更多选项")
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

	// 先展开三点菜单，点击「设置封面」经文件选择器载入封面并进入调整界面。
	clickText(t, tt, "更多选项")
	tt.Frame()
	if err := tt.Click("设置封面"); err != nil {
		t.Fatalf("click cover action: %v", err)
	}
	tt.Advance(16 * time.Millisecond)
	if !s.Dashboard.CoverEditorOpen || s.Dashboard.CoverBitmap == nil {
		t.Fatalf("cover editor should open with decoded bitmap: %+v", s.Dashboard)
	}
	if s.Dashboard.MenuOpen {
		t.Fatal("opening cover editor should close the menu")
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
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	tt.Frame()

	// 新编辑覆盖层控件：取消/重选图片/确定/莫奈取色/移除封面/把手存在，旧滑块卡片文案不存在。
	for _, label := range []string{"取消", "重选图片", "确定", "莫奈取色", "移除封面", "拖动调整顶部图片高度"} {
		if !tt.HasText(label) {
			t.Fatalf("cover editor control %q missing: %v", label, tt.Texts())
		}
	}
	for _, oldLabel := range []string{"顶部高度预览", "裁切与缩放", "重新选择封面"} {
		if tt.HasText(oldLabel) {
			t.Fatalf("old cover editor control %q should be removed", oldLabel)
		}
	}
	if _, ok := tt.Find("完成"); ok {
		t.Fatal("old cover editor 完成 button should be removed")
	}
	if tt.HasText("调整封面") {
		t.Fatal("menu row 调整封面 should not be rendered while editing")
	}
	cancelR, okCancel := tt.Find("取消")
	reselectR, okReselect := tt.Find("重选图片")
	confirmR, okConfirm := tt.Find("确定")
	if !okCancel || !okReselect || !okConfirm {
		t.Fatalf("missing primary editor actions: cancel=%v reselect=%v confirm=%v", okCancel, okReselect, okConfirm)
	}
	if math.Abs(float64(cancelR.Y-reselectR.Y)) > 12 || math.Abs(float64(cancelR.Y-confirmR.Y)) > 12 {
		t.Fatalf("cancel/reselect/confirm should be on first row: %+v %+v %+v", cancelR, reselectR, confirmR)
	}
	monetR, okMonet := tt.Find("莫奈取色")
	restoreR, okRestore := tt.Find("移除封面")
	if !okMonet || !okRestore {
		t.Fatalf("expected monet label and restore default button")
	}
	if math.Abs(float64((monetR.Y+monetR.H/2)-(restoreR.Y+restoreR.H/2))) > 24 {
		t.Fatalf("restore default should be on same row as monet switch: monet=%+v restore=%+v", monetR, restoreR)
	}
	if monetR.Y <= cancelR.Y {
		t.Fatalf("secondary controls should be below primary controls: monet=%+v cancel=%+v", monetR, cancelR)
	}

	// 编辑态把手无需长按即可直接拖动调整高度。
	handleR, okHandle := tt.Find("拖动调整顶部图片高度")
	if !okHandle {
		t.Fatal("missing resize handle in cover editor")
	}
	hx, hy := handleR.X+handleR.W/2, handleR.Y+handleR.H/2
	tt.Move(hx, hy)
	tt.Press(hx, hy)
	tt.Move(hx, hy+60)
	tt.Frame()
	tt.Release(hx, hy+60)
	tt.Frame()
	if s.Dashboard.CoverDraftExtra <= 20 {
		t.Fatalf("editor resize handle should drag directly without long press, extra=%v", s.Dashboard.CoverDraftExtra)
	}

	// 莫奈取色整行可点击切换。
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

	// 在预览头部区域滚轮缩放、捏合缩放并拖拽平移，草稿 zoom/offset 应随之变化。
	greetR, okGreet := tt.Find("早安，张同学")
	if !okGreet {
		t.Fatalf("missing scenic greeting for preview gesture coordinates: %v", tt.Texts())
	}
	px, py := greetR.X+greetR.W/2, greetR.Y+greetR.H/2
	tt.Wheel(px, py, 0, -150)
	tt.Frame()
	if s.Dashboard.CoverDraftZoom <= 1.01 {
		t.Fatalf("wheel over cover preview should zoom in, zoom=%v", s.Dashboard.CoverDraftZoom)
	}
	zoomAfterWheel := s.Dashboard.CoverDraftZoom
	tt.Pinch(px, py, 1.2)
	tt.Frame()
	if s.Dashboard.CoverDraftZoom <= zoomAfterWheel {
		t.Fatalf("pinch zoom should increase draft zoom: before=%v after=%v", zoomAfterWheel, s.Dashboard.CoverDraftZoom)
	}
	beforeX, beforeY := s.Dashboard.CoverDraftOffsetX, s.Dashboard.CoverDraftOffsetY
	tt.Move(px, py)
	tt.Press(px, py)
	tt.Frame()
	tt.Move(px+60, py-35)
	tt.Frame()
	tt.Move(px+100, py-55)
	tt.Frame()
	tt.Release(px+100, py-55)
	tt.Frame()
	if s.Dashboard.CoverDraftOffsetX == beforeX && s.Dashboard.CoverDraftOffsetY == beforeY {
		t.Fatalf("dragging zoomed preview should pan cover offsets: before=(%v,%v) after=(%v,%v)",
			beforeX, beforeY, s.Dashboard.CoverDraftOffsetX, s.Dashboard.CoverDraftOffsetY)
	}
	// 拖拽结束后不应触发导航、页面滚动或关闭编辑。
	if !s.Dashboard.CoverEditorOpen || s.NavID != "dashboard" {
		t.Fatalf("dragging preview should not leave editor or navigate: editor=%v nav=%q", s.Dashboard.CoverEditorOpen, s.NavID)
	}
	if s.DashboardScroll.Y != 0 {
		t.Fatalf("dragging preview should not scroll the page, Y=%v", s.DashboardScroll.Y)
	}

	// 取消：丢弃本次编辑草稿并完整回到进入编辑前的状态（本次从未设置封面进入，应恢复为无封面）。
	if err := tt.Click("取消"); err != nil {
		t.Fatalf("click cancel: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverEditorOpen {
		t.Fatal("cancel should close cover editor")
	}
	if s.Dashboard.Layout.CoverFile != "" || s.Dashboard.Layout.CoverKind != app.DashboardCoverKindStatic ||
		s.Dashboard.Layout.CoverPlayback != app.DashboardCoverPlaybackLoop ||
		math.Abs(s.Dashboard.Layout.CoverZoom-1) > 0.001 || s.Dashboard.Layout.CoverOffsetX != 0 || s.Dashboard.Layout.CoverOffsetY != 0 ||
		s.Dashboard.Layout.HeaderExtraHeight != 0 || s.Dashboard.Layout.CoverMonet {
		t.Fatalf("cancel should restore pre-editor state: layout=%+v draft=%+v", s.Dashboard.Layout, s.Dashboard)
	}
	if s.Dashboard.CoverBitmap != nil || s.Dashboard.CoverImage != nil || s.Dashboard.CoverPlayer != nil {
		t.Fatalf("cancel should clear newly selected cover media: %+v", s.Dashboard)
	}
	if _, err := os.Stat(filepath.Join(s.DataDir, app.DashboardCoverFile)); !os.IsNotExist(err) {
		t.Fatalf("cancel should remove newly imported cover file, err=%v", err)
	}
	if s.ColorSource != theme.ColorSourceBrand {
		t.Fatalf("cancel should restore color source: %v", s.ColorSource)
	}

	// 确定：保存当前草稿状态并持久化。
	clickText(t, tt, "更多选项")
	tt.Frame()
	if err := tt.Click("设置封面"); err != nil {
		t.Fatalf("re-pick cover after cancel: %v", err)
	}
	tt.Frame()
	if !s.Dashboard.CoverEditorOpen {
		t.Fatal("re-picked cover should open editor")
	}
	s.Dashboard.CoverDraftZoom = 2.1
	s.Dashboard.CoverDraftOffsetX = 0.35
	s.Dashboard.CoverDraftOffsetY = -0.25
	s.Dashboard.CoverDraftExtra = 64
	tt.Frame()
	tt.Frame()
	if err := tt.Click("确定"); err != nil {
		t.Fatalf("click confirm: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverEditorOpen {
		t.Fatal("confirm should close cover editor")
	}
	zoomSaved := 2.1
	offXSaved := 0.35
	offYSaved := -0.25
	extraSaved := 64.0
	if math.Abs(s.Dashboard.Layout.CoverZoom-zoomSaved) > 0.001 ||
		math.Abs(s.Dashboard.Layout.CoverOffsetX-offXSaved) > 0.001 ||
		math.Abs(s.Dashboard.Layout.CoverOffsetY-offYSaved) > 0.001 ||
		math.Abs(float64(s.Dashboard.Layout.HeaderExtraHeight)-extraSaved) > 0.5 {
		t.Fatalf("confirm should save draft state: layout=%+v draft zoom=%v ox=%v oy=%v extra=%v",
			s.Dashboard.Layout, zoomSaved, offXSaved, offYSaved, extraSaved)
	}
	if s.Dashboard.Layout.CoverFile == "" {
		t.Fatal("cover file should be saved after confirm")
	}

	// 重新打开验证持久化，并验证有封面时菜单行顺序为 调整封面 → 莫奈取色 → 自定义主页。
	reopened := app.New(app.Options{
		DataDir:    s.DataDir,
		ConfigPath: s.ConfigPath,
		Snapshot:   s.Snapshot,
		Clock:      &s.Clock,
		RunAsync:   func(run func()) { run() },
	})
	if reopened.Dashboard.Layout.CoverFile == "" || math.Abs(reopened.Dashboard.Layout.CoverZoom-zoomSaved) > 0.001 {
		t.Fatalf("cover state did not persist: %+v", reopened.Dashboard.Layout)
	}
	if reopened.Dashboard.Layout.CoverFile == "" {
		t.Fatal("reopened state should keep saved cover")
	}

	tt.Frame()
	// 展开菜单检查有封面时的行顺序及菜单莫奈开关。
	clickText(t, tt, "更多选项")
	tt.Frame()
	adjustR, okAdjust := tt.Find("调整封面")
	menuMonetR, okMenuMonet := tt.Find("莫奈取色")
	menuCustomR, okMenuCustom := tt.Find("自定义主页")
	if !okAdjust || !okMenuMonet || !okMenuCustom {
		t.Fatalf("cover menu rows missing: adjust=%v monet=%v custom=%v", okAdjust, okMenuMonet, okMenuCustom)
	}
	if !(adjustR.Y < menuMonetR.Y && menuMonetR.Y < menuCustomR.Y) {
		t.Fatalf("expected menu row order 调整封面 -> 莫奈取色 -> 自定义主页, got %+v %+v %+v", adjustR, menuMonetR, menuCustomR)
	}
	beforeMonet := s.Dashboard.Layout.CoverMonet
	if err := tt.Click("莫奈取色"); err != nil {
		t.Fatalf("click menu monet row: %v", err)
	}
	tt.Frame()
	if s.Dashboard.Layout.CoverMonet == beforeMonet {
		t.Fatal("clicking menu monet row should toggle cover monet")
	}
	if err := tt.Click("莫奈取色"); err != nil {
		t.Fatalf("click menu monet row off: %v", err)
	}
	tt.Frame()
	if s.Dashboard.Layout.CoverMonet != beforeMonet {
		t.Fatalf("clicking menu monet row again should restore cover monet: before=%v layout=%v", beforeMonet, s.Dashboard.Layout.CoverMonet)
	}
	// 点外部关闭菜单后重新展开，再从「调整封面」进入编辑界面。
	tt.ClickAt(600, 500)
	tt.Frame()
	if s.Dashboard.MenuOpen {
		t.Fatal("clicking outside cover menu should close it")
	}

	tt.SetPreferences(ui.Preferences{})
	s.DashboardScroll.Y = 200
	tt.Frame()
	clickText(t, tt, "更多选项")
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
	tt.Frame()
	// 已存在封面时进入编辑：修改草稿后取消应恢复为之前保存的封面参数，而不是丢弃封面。
	s.Dashboard.CoverDraftZoom = 1.3
	s.Dashboard.CoverDraftOffsetX = -0.4
	s.Dashboard.CoverDraftExtra = 12
	tt.Frame()
	if err := tt.Click("取消"); err != nil {
		t.Fatalf("click cancel on saved cover: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverEditorOpen || s.Dashboard.Layout.CoverFile == "" {
		t.Fatalf("cancel on existing cover should close editor and keep saved cover: %+v", s.Dashboard)
	}
	if math.Abs(s.Dashboard.Layout.CoverZoom-zoomSaved) > 0.001 || math.Abs(s.Dashboard.Layout.CoverOffsetX-offXSaved) > 0.001 ||
		math.Abs(float64(s.Dashboard.Layout.HeaderExtraHeight)-extraSaved) > 0.5 {
		t.Fatalf("cancel on existing cover should restore saved params: layout=%+v", s.Dashboard.Layout)
	}
	clickText(t, tt, "更多选项")
	tt.Frame()
	if err := tt.Click("调整封面"); err != nil {
		t.Fatalf("reopen adjust cover for restore default: %v", err)
	}
	tt.Frame()
	if err := tt.Click("移除封面"); err != nil {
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
	clickText(t, tt, "更多选项")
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
	clickText(t, tt, "更多选项")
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

func TestDashboardMoreMenuAnimationAndReduceTransparency(t *testing.T) {
	s := newFixtureState(t, false)
	tt := ui.NewTester(BuildView(s), 900, 700)
	tt.Frame()
	info, ok := tt.Access("更多选项")
	if !ok || info.Role != ui.RoleButton {
		t.Fatalf("expected accessible RoleButton more menu, ok=%v info=%+v", ok, info)
	}
	if info.Bounds.W < 44 || info.Bounds.W > 52 || info.Bounds.H < 44 || info.Bounds.H > 52 {
		t.Fatalf("collapsed more button should be 48x48, got %+v", info.Bounds)
	}
	if err := tt.Click("更多选项"); err != nil {
		t.Fatalf("open more menu: %v", err)
	}
	tt.Frame()
	if !s.Dashboard.MenuOpen {
		t.Fatal("menu should be open")
	}
	// 展开过程由弹簧动画驱动：短时间推进后仍可继续动画，最终完整呈现菜单行。
	tt.Advance(40 * time.Millisecond)
	tt.Frame()
	tt.Advance(700 * time.Millisecond)
	tt.Frame()
	setR, okSet := tt.Find("设置封面")
	customR, okCustom := tt.Find("自定义主页")
	if !okSet || !okCustom {
		t.Fatalf("menu rows should be visible after opening animation: %v", tt.Texts())
	}
	if customR.Y <= setR.Y {
		t.Fatalf("menu rows should grow downward: set=%+v custom=%+v", setR, customR)
	}
	if infoOpen, ok := tt.Access("更多选项"); !ok || infoOpen.Bounds.W > 52 || infoOpen.Bounds.H > 52 {
		t.Fatalf("three-dot button hit target should stay 48x48: ok=%v info=%+v", ok, infoOpen)
	}

	// ReduceTransparency 下仍可正常展开/收起（退化为实色表面）。
	tt.SetPreferences(ui.Preferences{ReduceTransparency: true})
	tt.Frame()
	if tt.Image() == nil {
		t.Fatal("expected rendered frame under ReduceTransparency")
	}
	tt.ClickAt(450, 400)
	tt.Frame()
	if s.Dashboard.MenuOpen {
		t.Fatal("outside click should close menu")
	}
	tt.Advance(900 * time.Millisecond)
	tt.Frame()
	if tt.HasText("设置封面") || tt.HasText("自定义主页") {
		t.Fatal("menu rows should unmount after collapse")
	}
	if err := tt.Click("更多选项"); err != nil {
		t.Fatalf("reopen menu under ReduceTransparency: %v", err)
	}
	tt.Frame()
	tt.Advance(700 * time.Millisecond)
	tt.Frame()
	if !tt.HasText("设置封面") || !s.Dashboard.MenuOpen {
		t.Fatalf("menu should open under ReduceTransparency: %v", tt.Texts())
	}
}

func dashboardTestGIF(t *testing.T) []byte {
	t.Helper()
	pal := color.Palette{
		color.RGBA{R: 40, G: 90, B: 180, A: 255},
		color.RGBA{R: 200, G: 80, B: 60, A: 255},
	}
	frame1 := image.NewPaletted(image.Rect(0, 0, 24, 16), pal)
	frame2 := image.NewPaletted(image.Rect(0, 0, 24, 16), pal)
	for y := 0; y < 16; y++ {
		for x := 0; x < 24; x++ {
			if (x+y)%2 == 0 {
				frame1.SetColorIndex(x, y, 1)
				frame2.SetColorIndex(x, y, 1)
			}
		}
	}
	var buf bytes.Buffer
	err := gif.EncodeAll(&buf, &gif.GIF{
		Image:     []*image.Paletted{frame1, frame2},
		Delay:     []int{10, 10},
		LoopCount: 0,
	})
	if err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestDashboardCoverAnimatedGIFPlaybackCancelAndConfirm(t *testing.T) {
	s := newFixture(t, false, true)
	gifPath := filepath.Join(s.DataDir, "picked-cover.gif")
	if err := os.WriteFile(gifPath, dashboardTestGIF(t), 0o600); err != nil {
		t.Fatal(err)
	}
	s.OpenFile = func(_ mygo.OpenDialogOptions) ([]string, error) { return []string{gifPath}, nil }
	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	clickText(t, tt, "更多选项")
	tt.Frame()
	if err := tt.Click("设置封面"); err != nil {
		t.Fatalf("pick animated cover: %v", err)
	}
	tt.Frame()
	tt.Frame()
	if !s.Dashboard.CoverEditorOpen || s.Dashboard.Layout.CoverKind != app.DashboardCoverKindAnimated {
		t.Fatalf("animated cover should open editor with animated kind: %+v", s.Dashboard.Layout)
	}
	for _, label := range []string{"播放方式", "播完停止", "循环播放"} {
		if !tt.HasText(label) {
			t.Fatalf("animated cover editor missing %q: %v", label, tt.Texts())
		}
	}
	if s.Dashboard.CoverPlayer == nil {
		t.Fatal("animated cover should create a video/GIF player")
	}
	if err := tt.Click("播完停止"); err != nil {
		t.Fatalf("click once playback: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverDraftPlayback != app.DashboardCoverPlaybackOnce {
		t.Fatalf("draft playback should be once, got %q", s.Dashboard.CoverDraftPlayback)
	}
	if s.Dashboard.CoverPlayer != nil && s.Dashboard.CoverPlayer.Loop() {
		t.Fatal("player should not loop in 播完停止 mode")
	}
	if err := tt.Click("循环播放"); err != nil {
		t.Fatalf("click loop playback: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverDraftPlayback != app.DashboardCoverPlaybackLoop {
		t.Fatalf("draft playback should be loop, got %q", s.Dashboard.CoverDraftPlayback)
	}

	// 取消应回滚到无封面初始状态并清理导入文件。
	if err := tt.Click("取消"); err != nil {
		t.Fatalf("cancel animated cover editor: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverEditorOpen || s.Dashboard.Layout.CoverFile != "" ||
		s.Dashboard.Layout.CoverKind != app.DashboardCoverKindStatic ||
		s.Dashboard.Layout.CoverPlayback != app.DashboardCoverPlaybackLoop || s.Dashboard.CoverPlayer != nil {
		t.Fatalf("cancel should restore pre-editor state and stop player: %+v", s.Dashboard)
	}
	if _, err := os.Stat(filepath.Join(s.DataDir, "dashboard-cover.gif")); !os.IsNotExist(err) {
		t.Fatalf("cancel should remove imported gif file, err=%v", err)
	}

	// 重新导入，选择播完停止并确定保存。
	clickText(t, tt, "更多选项")
	tt.Frame()
	if err := tt.Click("设置封面"); err != nil {
		t.Fatalf("pick animated cover again: %v", err)
	}
	tt.Frame()
	tt.Frame()
	if err := tt.Click("播完停止"); err != nil {
		t.Fatalf("click once playback again: %v", err)
	}
	tt.Frame()
	if err := tt.Click("确定"); err != nil {
		t.Fatalf("confirm animated cover: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverEditorOpen || s.Dashboard.Layout.CoverKind != app.DashboardCoverKindAnimated ||
		s.Dashboard.Layout.CoverPlayback != app.DashboardCoverPlaybackOnce {
		t.Fatalf("confirm should persist animated kind and playback: %+v", s.Dashboard.Layout)
	}
	if s.Dashboard.Layout.CoverFile == "" {
		t.Fatal("animated cover file name should be saved")
	}

	reopened := app.New(app.Options{
		DataDir:    s.DataDir,
		ConfigPath: s.ConfigPath,
		Snapshot:   s.Snapshot,
		Clock:      &s.Clock,
		RunAsync:   func(run func()) { run() },
	})
	if reopened.Dashboard.Layout.CoverKind != app.DashboardCoverKindAnimated ||
		reopened.Dashboard.Layout.CoverPlayback != app.DashboardCoverPlaybackOnce {
		t.Fatalf("animated cover kind/playback did not persist: %+v", reopened.Dashboard.Layout)
	}
}

func dashboardTransparentPNG(t *testing.T) []byte {
	t.Helper()
	img := image.NewNRGBA(image.Rect(0, 0, 64, 48))
	// 全透明底，仅底部少量像素带色以形成有效图像。
	for x := 0; x < 64; x++ {
		img.Set(x, 47, color.NRGBA{R: 20, G: 30, B: 50, A: 255})
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func dashboardDistinctFrameGIF(t *testing.T) []byte {
	t.Helper()
	pal := color.Palette{
		color.RGBA{R: 0, G: 0, B: 0, A: 0},       // 0: 透明
		color.RGBA{R: 230, G: 60, B: 60, A: 255}, // 1: 红色（首帧）
		color.RGBA{R: 40, G: 200, B: 90, A: 255}, // 2: 绿色（末帧）
	}
	frame1 := image.NewPaletted(image.Rect(0, 0, 32, 24), pal)
	frame2 := image.NewPaletted(image.Rect(0, 0, 32, 24), pal)
	for y := 0; y < 24; y++ {
		for x := 0; x < 32; x++ {
			frame1.SetColorIndex(x, y, 1)
			frame2.SetColorIndex(x, y, 2)
		}
	}
	var buf bytes.Buffer
	err := gif.EncodeAll(&buf, &gif.GIF{
		Image:     []*image.Paletted{frame1, frame2},
		Delay:     []int{10, 10},
		LoopCount: 0,
	})
	if err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestDashboardCoverRoundedCornersMenuCourseOverlayTransparentAndMedia(t *testing.T) {
	s := newFixture(t, true, true)
	// 验证文件选择器首项即包含静态图、动图与视频，无需切换下拉筛选项。
	var capturedOpts mygo.OpenDialogOptions
	coverPath := filepath.Join(s.DataDir, "bright-cover.png")
	bright := image.NewRGBA(image.Rect(0, 0, 80, 60))
	for y := 0; y < 60; y++ {
		for x := 0; x < 80; x++ {
			bright.Set(x, y, color.RGBA{R: 245, G: 190, B: 110, A: 255})
		}
	}
	var brightBuf bytes.Buffer
	if err := png.Encode(&brightBuf, bright); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(coverPath, brightBuf.Bytes(), 0o600); err != nil {
		t.Fatal(err)
	}
	s.OpenFile = func(opts mygo.OpenDialogOptions) ([]string, error) {
		capturedOpts = opts
		return []string{coverPath}, nil
	}

	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	s.PickDashboardCover()
	tt.Frame()
	if len(capturedOpts.Filters) == 0 {
		t.Fatal("expected file picker filters")
	}
	for _, ext := range []string{"png", "gif", "apng", "mp4", "mov", "webm", "mkv"} {
		if !slices.Contains(capturedOpts.Filters[0].Extensions, ext) {
			t.Fatalf("first file filter should include %q so animated/video media are selectable immediately, got %v", ext, capturedOpts.Filters[0].Extensions)
		}
	}

	// 确认保存静态封面并回到正常态。
	if err := tt.Click("确定"); err != nil {
		t.Fatalf("confirm cover: %v", err)
	}
	tt.Frame()

	// 4. 右上角三点按钮应在封面容器内部，不超出容器边界。
	moreInfo, okMore := tt.Access("更多选项")
	if !okMore {
		t.Fatal("missing 更多选项 button")
	}
	islandRight := float32(1200 - 24)
	islandTop := float32(20 + 42) // TitleBar(42) + pageContainer top padding(20)
	if moreInfo.Bounds.Y < islandTop+12 || moreInfo.Bounds.X+moreInfo.Bounds.W > islandRight-12 {
		t.Fatalf("more menu button should sit inside cover container (top>=%v right<=%v), got %+v", islandTop+12, islandRight-12, moreInfo.Bounds)
	}

	// 1. 选择自定义封面后圆角保持：顶角外侧（2px,2px）应为页面底色 cs.Surface，而不是封面橙黄色。
	img := tt.Image()
	pageBg := s.CurrentTheme().Colors.Surface
	tlR, tlG, tlB, _ := img.At(int(1200-s.Dashboard.HeaderWidth-24)+2, int(islandTop)+2).RGBA()
	assertColorClose(t, "cover top-left outer corner", uint8(tlR>>8), uint8(tlG>>8), uint8(tlB>>8), pageBg)
	trR, trG, trB, _ := img.At(int(islandRight)-2, int(islandTop)+2).RGBA()
	assertColorClose(t, "cover top-right outer corner", uint8(trR>>8), uint8(trG>>8), uint8(trB>>8), pageBg)

	// 2. 课程预告文字位于液态玻璃之上且未被遮挡、可正常点击进入课表。
	courseR, okCourse := tt.Find("操作系统原理")
	if !okCourse {
		t.Fatalf("missing course preview title in header: %v", tt.Texts())
	}
	foundBrightText := false
	for py := int(courseR.Y); py < int(courseR.Y+courseR.H); py++ {
		for px := int(courseR.X); px < int(courseR.X+courseR.W); px++ {
			cr, cg, cb, _ := img.At(px, py).RGBA()
			if cr>>8 > 225 && cg>>8 > 225 && cb>>8 > 225 {
				foundBrightText = true
				break
			}
		}
		if foundBrightText {
			break
		}
	}
	if !foundBrightText {
		t.Fatal("course preview title pixels should be crisp white above course glass, not occluded")
	}
	if err := tt.Click("操作系统原理"); err != nil {
		t.Fatalf("click course preview: %v", err)
	}
	tt.Frame()
	if s.NavID != "timetable" {
		t.Fatalf("clicking course preview should navigate to timetable, got %q", s.NavID)
	}
	s.Navigate("dashboard")
	tt.Frame()

	// 7. 透明图片不填充背景与深色暗角，左侧与右上透明区域均直接显示页面底色 cs.Surface。
	transPath := filepath.Join(s.DataDir, "transparent-cover.png")
	if err := os.WriteFile(transPath, dashboardTransparentPNG(t), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.SetDashboardCoverFile(transPath); err != nil {
		t.Fatalf("set transparent png cover: %v", err)
	}
	s.CommitDashboardCoverEditor()
	tt.Frame()
	if !s.Dashboard.CoverTransparent {
		t.Fatal("expected CoverTransparent=true for transparent PNG cover")
	}
	imgTrans := tt.Image()
	sampleX := int(islandRight) - 140
	sampleY := int(islandTop) + 80
	tr, tg, tb, _ := imgTrans.At(sampleX, sampleY).RGBA()
	assertColorClose(t, "transparent cover top-right shows page surface", uint8(tr>>8), uint8(tg>>8), uint8(tb>>8), pageBg)
	leftEmptyX := int(islandRight-s.Dashboard.HeaderWidth) + 40
	leftEmptyY := int(islandTop) + 180
	lr, lg, lb, _ := imgTrans.At(leftEmptyX, leftEmptyY).RGBA()
	assertColorClose(t, "transparent cover left region shows page surface without dark gradient", uint8(lr>>8), uint8(lg>>8), uint8(lb>>8), pageBg)

	// 6. 动图播完停止停留在最后一帧（绿色），切回循环播放重新播放。
	s.Clock.MinuteOfDay = 21 * 60
	tt.SetPreferences(ui.Preferences{ReduceMotion: false})
	gifPath := filepath.Join(s.DataDir, "distinct-frames.gif")
	if err := os.WriteFile(gifPath, dashboardDistinctFrameGIF(t), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.SetDashboardCoverFile(gifPath); err != nil {
		t.Fatalf("set distinct-frame gif cover: %v", err)
	}
	s.Dashboard.CoverDraftPlayback = app.DashboardCoverPlaybackOnce
	s.CommitDashboardCoverEditor()
	tt.Frame()
	tt.Advance(450 * time.Millisecond)
	tt.Frame()
	if s.Dashboard.CoverPlayer == nil || !s.Dashboard.CoverPlayer.Ended() {
		t.Fatalf("expected once-playback GIF to reach Ended state, player=%v", s.Dashboard.CoverPlayer)
	}
	imgEnded := tt.Image()
	er, eg, eb, _ := imgEnded.At(sampleX, sampleY).RGBA()
	if eg>>8 <= er>>8 || eg>>8 <= eb>>8 {
		t.Fatalf("once-playback GIF should stay on last (green) frame instead of rewinding to first (red) frame: rgb(%d,%d,%d)", er>>8, eg>>8, eb>>8)
	}
	// 切换回循环播放时应从头恢复播放。
	s.OpenDashboardCoverEditor()
	tt.Frame()
	if err := tt.Click("循环播放"); err != nil {
		t.Fatalf("switch back to loop playback: %v", err)
	}
	tt.Frame()
	if s.Dashboard.CoverPlayer.Ended() || !s.Dashboard.CoverPlayer.Loop() || !s.Dashboard.CoverPlayer.Playing() {
		t.Fatalf("switching from ended once to loop should restart playback: loop=%v ended=%v playing=%v",
			s.Dashboard.CoverPlayer.Loop(), s.Dashboard.CoverPlayer.Ended(), s.Dashboard.CoverPlayer.Playing())
	}
}

func dashboardTransparentGIF(t *testing.T) []byte {
	t.Helper()
	pal := color.Palette{
		color.RGBA{R: 0, G: 0, B: 0, A: 0},        // 0: 透明
		color.RGBA{R: 60, G: 130, B: 240, A: 255}, // 1: 蓝色局部装饰
	}
	frame1 := image.NewPaletted(image.Rect(0, 0, 32, 24), pal)
	frame2 := image.NewPaletted(image.Rect(0, 0, 32, 24), pal)
	frame1.SetColorIndex(16, 12, 1)
	frame2.SetColorIndex(17, 12, 1)
	var buf bytes.Buffer
	err := gif.EncodeAll(&buf, &gif.GIF{
		Image:     []*image.Paletted{frame1, frame2},
		Delay:     []int{10, 10},
		LoopCount: 0,
	})
	if err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

func TestTransparentAnimatedCoverAndToastCloseButton(t *testing.T) {
	s := newFixture(t, true, true)
	gifPath := filepath.Join(s.DataDir, "transparent-cover.gif")
	if err := os.WriteFile(gifPath, dashboardTransparentGIF(t), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := s.SetDashboardCoverFile(gifPath); err != nil {
		t.Fatalf("set transparent gif cover: %v", err)
	}
	s.CommitDashboardCoverEditor()
	if !s.Dashboard.CoverTransparent {
		t.Fatal("expected CoverTransparent=true for transparent GIF cover")
	}
	// 清空编辑保存自带的提示，单独验证单条 Toast 与关闭按钮。
	s.PendingToasts = nil

	tt := ui.NewTester(BuildView(s), 1200, 900)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()

	pageBg := s.CurrentTheme().Colors.Surface
	islandRight := float32(1200 - 24)
	islandTop := float32(20 + 42)
	img := tt.Image()
	leftX := int(islandRight-s.Dashboard.HeaderWidth) + 40
	leftY := int(islandTop) + 180
	lr, lg, lb, _ := img.At(leftX, leftY).RGBA()
	assertColorClose(t, "transparent gif cover directly shows page surface", uint8(lr>>8), uint8(lg>>8), uint8(lb>>8), pageBg)

	// 测试右下角 Toast 通知带关闭按钮，且点击后可立即关闭。
	s.Toast("保存成功通知测试")
	tt.Frame()
	if !tt.HasText("保存成功通知测试") {
		t.Fatalf("expected toast message to render, texts=%v", tt.Texts())
	}
	closeInfo, okClose := tt.Access("Close")
	if !okClose {
		t.Fatal("expected Close button on bottom-right toast notification")
	}
	if closeInfo.Bounds.X < 800 || closeInfo.Bounds.Y < 700 {
		t.Fatalf("expected Close button in bottom-right corner, got %+v", closeInfo.Bounds)
	}
	if err := tt.Click("Close"); err != nil {
		t.Fatalf("click toast Close button: %v", err)
	}
	tt.Advance(250 * time.Millisecond)
	tt.Frame()
	if tt.HasText("保存成功通知测试") {
		t.Fatal("expected toast notification to dismiss after clicking Close button")
	}
}
