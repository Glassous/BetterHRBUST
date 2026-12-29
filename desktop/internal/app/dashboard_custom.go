package app

import (
	"bytes"
	"encoding/json"
	"image"
	"image/color"
	"math"
	"os"
	"path/filepath"
	"strings"
	"time"

	"github.com/egoist/mygo/ui"
)

const (
	// 概览页可自定义卡片标识（声明顺序即默认顺序，用于持久化）。
	DashboardCardGPA      = "gpa"
	DashboardCardSemester = "semester"
	DashboardCardExam     = "exam"
	DashboardCardPlan     = "plan"
	DashboardCardAudit    = "audit"
	DashboardCardNotices  = "notices"

	// 概览页顶部可移除/恢复组件标识。
	DashboardHeaderGreeting = "header_greeting"
	DashboardHeaderCourses  = "header_courses"

	// DashboardLayoutFile 是桌面端概览自定义布局持久化文件名。
	DashboardLayoutFile = "dashboard.json"
	// DashboardCoverFile 是自定义封面复制到数据目录后的文件名。
	DashboardCoverFile = "dashboard-cover.img"

	// DashboardHeaderMaxExtra 是顶部封面/风景区可增加的最大高度（DIP）。
	DashboardHeaderMaxExtra float32 = 112
	// dashboardCoverEditorReserve 是封面编辑态底部把手与控件占用的保留高度（DIP）。
	dashboardCoverEditorReserve float32 = 230
	// DashboardAutoScrollEdge 是拖拽自动滚动触发边缘宽度（DIP）。
	DashboardAutoScrollEdge float32 = 96
)

// DashboardCardOrder 返回概览页卡片的默认顺序（副本）。
func DashboardCardOrder() []string {
	return []string{
		DashboardCardGPA,
		DashboardCardSemester,
		DashboardCardExam,
		DashboardCardPlan,
		DashboardCardAudit,
		DashboardCardNotices,
	}
}

// dashboardHeaderKeys 是顶部可移除组件键集合（按固定顺序）。
func dashboardHeaderKeys() []string {
	return []string{DashboardHeaderGreeting, DashboardHeaderCourses}
}

// IsDashboardCardKey 判断是否为合法卡片键。
func IsDashboardCardKey(key string) bool {
	for _, id := range DashboardCardOrder() {
		if id == key {
			return true
		}
	}
	return false
}

// IsDashboardHeaderKey 判断是否为合法顶部组件键。
func IsDashboardHeaderKey(key string) bool {
	key = strings.TrimSpace(key)
	return key == DashboardHeaderGreeting || key == DashboardHeaderCourses
}

// NormalizeDashboardOrder 保留合法且不重复的卡片顺序，缺失的新增卡片按默认顺序追加到末尾。
func NormalizeDashboardOrder(order []string) []string {
	result := make([]string, 0, len(DashboardCardOrder()))
	seen := make(map[string]bool, len(order))
	for _, raw := range order {
		key := strings.TrimSpace(raw)
		if !IsDashboardCardKey(key) || seen[key] {
			continue
		}
		seen[key] = true
		result = append(result, key)
	}
	for _, key := range DashboardCardOrder() {
		if !seen[key] {
			result = append(result, key)
		}
	}
	return result
}

// NormalizeDashboardHidden 过滤非法的已移除组件键，并以稳定顺序去重返回。
func NormalizeDashboardHidden(hidden []string) []string {
	set := make(map[string]bool, len(hidden))
	for _, raw := range hidden {
		key := strings.TrimSpace(raw)
		if IsDashboardHeaderKey(key) || IsDashboardCardKey(key) {
			set[key] = true
		}
	}
	result := make([]string, 0, len(set))
	for _, key := range dashboardHeaderKeys() {
		if set[key] {
			result = append(result, key)
		}
	}
	for _, key := range DashboardCardOrder() {
		if set[key] {
			result = append(result, key)
		}
	}
	return result
}

func dashboardHiddenContains(hidden []string, key string) bool {
	for _, item := range hidden {
		if item == key {
			return true
		}
	}
	return false
}

// MoveDashboardCard 将 fromKey 移动到 toKey 所在位置（返回新列表）。
func MoveDashboardCard(order []string, fromKey, toKey string) []string {
	if fromKey == toKey {
		return append([]string(nil), order...)
	}
	fromIdx, toIdx := -1, -1
	for i, key := range order {
		if key == fromKey {
			fromIdx = i
		}
		if key == toKey {
			toIdx = i
		}
	}
	if fromIdx < 0 || toIdx < 0 || fromIdx == toIdx {
		return append([]string(nil), order...)
	}
	next := append([]string(nil), order...)
	moved := next[fromIdx]
	next = append(next[:fromIdx], next[fromIdx+1:]...)
	next = append(next, "")
	copy(next[toIdx+1:], next[toIdx:])
	next[toIdx] = moved
	return next
}

// MoveDashboardCardToEnd 将指定卡片移至顺序末尾。
func MoveDashboardCardToEnd(order []string, cardID string) []string {
	next := make([]string, 0, len(order))
	for _, key := range order {
		if key != cardID {
			next = append(next, key)
		}
	}
	next = append(next, cardID)
	return next
}

// MoveDashboardCardToVisibleIndex 将 cardID 插入到当前可见卡片列表 targetVisibleIndex 位置。
func MoveDashboardCardToVisibleIndex(order []string, cardID string, visibleWithoutCard []string, targetVisibleIndex int) []string {
	without := make([]string, 0, len(order))
	for _, key := range order {
		if key != cardID {
			without = append(without, key)
		}
	}
	if len(visibleWithoutCard) == 0 {
		return append([]string{cardID}, without...)
	}
	clamped := targetVisibleIndex
	if clamped < 0 {
		clamped = 0
	}
	if clamped > len(visibleWithoutCard) {
		clamped = len(visibleWithoutCard)
	}
	insertAt := len(without)
	if clamped >= len(visibleWithoutCard) {
		lastVisible := visibleWithoutCard[len(visibleWithoutCard)-1]
		for i, key := range without {
			if key == lastVisible {
				insertAt = i + 1
				break
			}
		}
	} else {
		anchor := visibleWithoutCard[clamped]
		for i, key := range without {
			if key == anchor {
				insertAt = i
				break
			}
		}
	}
	if insertAt < 0 {
		insertAt = 0
	}
	if insertAt > len(without) {
		insertAt = len(without)
	}
	next := make([]string, 0, len(without)+1)
	next = append(next, without[:insertAt]...)
	next = append(next, cardID)
	next = append(next, without[insertAt:]...)
	return next
}

// DashboardHeaderExtraClamp 将顶部额外高度钳制在合法范围 [0, DashboardHeaderMaxExtra]。
func DashboardHeaderExtraClamp(extra float32) float32 {
	if math.IsNaN(float64(extra)) || math.IsInf(float64(extra), 0) {
		return 0
	}
	if extra < 0 {
		return 0
	}
	if extra > DashboardHeaderMaxExtra {
		return DashboardHeaderMaxExtra
	}
	return extra
}

// DashboardAutoScrollSpeed 根据拖拽指针到视口底部的距离计算自动滚动速度（DIP/帧）。
// 越靠近底部速度越快；进入组件库所在区域后仍保持加速（上限为到达底部）。
func DashboardAutoScrollSpeed(pointerY, viewportBottom, bottomInset float32) float32 {
	trigger := viewportBottom - bottomInset - DashboardAutoScrollEdge
	if pointerY <= trigger {
		return 0
	}
	ratio := (pointerY - trigger) / DashboardAutoScrollEdge
	if ratio > 1.6 {
		ratio = 1.6
	}
	if ratio < 0 {
		return 0
	}
	return 6 + 34*ratio*ratio
}

// DashboardLayout 是持久化的概览页自定义布局。
type DashboardLayout struct {
	Appearance        Appearance `json:"appearance"`
	Order             []string   `json:"order,omitempty"`
	Hidden            []string   `json:"hidden,omitempty"`
	HeaderExtraHeight float32    `json:"header_extra_height,omitempty"`
	CoverFile         string     `json:"cover_file,omitempty"`
	CoverZoom         float64    `json:"cover_zoom,omitempty"`
	CoverOffsetX      float64    `json:"cover_offset_x,omitempty"`
	CoverOffsetY      float64    `json:"cover_offset_y,omitempty"`
	CoverMonet        bool       `json:"cover_monet,omitempty"`
	CoverKind         string     `json:"cover_kind,omitempty"`
	CoverPlayback     string     `json:"cover_playback,omitempty"`
}

// DashboardState 保存概览页自定义模式、封面编辑与拖拽交互状态。
type DashboardState struct {
	LandscapeOpen bool
	Layout        DashboardLayout

	// MenuOpen 表示概览页右上角三点液态玻璃菜单是否展开。
	MenuOpen bool

	Customizing      bool
	DraftOrder       []string
	DraftHidden      []string
	DraftHeaderExtra float32
	ExitConfirmOpen  bool

	CoverEditorOpen    bool
	CoverDraftZoom     float64
	CoverDraftOffsetX  float64
	CoverDraftOffsetY  float64
	CoverDraftExtra    float64
	CoverDraftMonet    bool
	CoverDraftPlayback string
	CoverBitmap        *ui.Bitmap
	CoverImage         image.Image
	CoverTransparent   bool
	CoverLoadedFile    string
	CoverLoadedKind    string
	CoverLoading       bool
	CoverPlayer        *ui.VideoPlayer
	CoverPlayerKey     string
	CoverBackup        *dashboardCoverBackup
	CoverDragActive    bool
	CoverLastX         float32
	CoverLastY         float32

	// HeaderWidth / HeaderHeight 记录上一帧概览头部（scenic island）的实际尺寸，用于封面采样与编辑覆盖层定位。
	HeaderWidth    float32
	HeaderHeight   float32
	ViewportHeight float32

	LibraryExpanded   bool
	LibraryPressKey   string
	LibraryPressAt    time.Time
	LibraryPressMove  bool
	LibraryStartX     float32
	LibraryStartY     float32
	LibraryDragKey    string
	LibraryDragOver   bool
	LibraryDragIndex  int
	LibraryDragTarget string

	PointerX        float32
	PointerY        float32
	ViewportBottom  float32
	CardBounds      map[string]ui.Rect
	DragCard        string
	DragStartY      float32
	DragOffsetY     float32
	DragMoved       bool
	HeaderPressOn   bool
	HeaderPressAt   time.Time
	HeaderResizing  bool
	HeaderLastY     float32
	HeaderPressMove bool
	RemovingCard    string
	RemovingAt      time.Time
}

func defaultDashboardLayout() DashboardLayout {
	return DashboardLayout{
		Appearance:        Appearance{Font: 1, Radius: 1},
		Order:             DashboardCardOrder(),
		HeaderExtraHeight: 0,
		CoverZoom:         1,
		CoverKind:         DashboardCoverKindStatic,
		CoverPlayback:     DashboardCoverPlaybackLoop,
	}
}

func normalizeDashboardLayout(in DashboardLayout) DashboardLayout {
	out := in
	out.Order = NormalizeDashboardOrder(in.Order)
	out.Hidden = NormalizeDashboardHidden(in.Hidden)
	out.HeaderExtraHeight = DashboardHeaderExtraClamp(in.HeaderExtraHeight)
	out.CoverFile = strings.TrimSpace(in.CoverFile)
	out.Appearance = in.Appearance.normalized(out.CoverFile != "")
	if out.CoverZoom < 1 || math.IsNaN(out.CoverZoom) || math.IsInf(out.CoverZoom, 0) {
		out.CoverZoom = 1
	}
	if out.CoverZoom > 3 {
		out.CoverZoom = 3
	}
	out.CoverOffsetX = clampFloat64(in.CoverOffsetX, -1, 1)
	out.CoverOffsetY = clampFloat64(in.CoverOffsetY, -1, 1)
	out.CoverKind = NormalizeDashboardCoverKind(in.CoverKind)
	if strings.TrimSpace(out.CoverKind) == "" || (strings.TrimSpace(in.CoverKind) == "" && out.CoverFile != "") {
		out.CoverKind = DashboardCoverKindForFile(out.CoverFile)
	}
	out.CoverPlayback = NormalizeDashboardCoverPlayback(in.CoverPlayback)
	return out
}

func clampFloat64(v, lo, hi float64) float64 {
	if math.IsNaN(v) || math.IsInf(v, 0) {
		return 0
	}
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

// DashboardLayoutPath 返回概览自定义布局的持久化路径。
func (s *State) DashboardLayoutPath() string {
	if strings.TrimSpace(s.DataDir) == "" {
		return ""
	}
	return filepath.Join(s.DataDir, DashboardLayoutFile)
}

// DashboardCoverPath 返回自定义封面图片在数据目录内的路径。
func (s *State) DashboardCoverPath() string {
	name := strings.TrimSpace(s.Dashboard.Layout.CoverFile)
	if name == "" {
		return ""
	}
	if filepath.IsAbs(name) {
		return name
	}
	if strings.TrimSpace(s.DataDir) == "" {
		return ""
	}
	return filepath.Join(s.DataDir, name)
}

func (s *State) loadDashboardLayout() {
	s.Dashboard.Layout = defaultDashboardLayout()
	if s.DisableIO {
		s.resetDashboardDraft()
		return
	}
	path := s.DashboardLayoutPath()
	if path == "" {
		s.resetDashboardDraft()
		return
	}
	data, err := os.ReadFile(path)
	if err != nil {
		s.resetDashboardDraft()
		return
	}
	var loaded DashboardLayout
	if err := json.Unmarshal(data, &loaded); err != nil {
		s.resetDashboardDraft()
		return
	}
	s.Dashboard.Layout = normalizeDashboardLayout(loaded)
	s.resetDashboardDraft()
}

func (s *State) resetDashboardDraft() {
	d := &s.Dashboard
	d.DraftOrder = append([]string(nil), NormalizeDashboardOrder(d.Layout.Order)...)
	d.DraftHidden = append([]string(nil), NormalizeDashboardHidden(d.Layout.Hidden)...)
	d.DraftHeaderExtra = DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight)
	d.ExitConfirmOpen = false
	d.CoverDraftZoom = clampFloat64(d.Layout.CoverZoom, 1, 3)
	if d.Layout.CoverZoom < 1 {
		d.CoverDraftZoom = 1
	}
	d.CoverDraftOffsetX = clampFloat64(d.Layout.CoverOffsetX, -1, 1)
	d.CoverDraftOffsetY = clampFloat64(d.Layout.CoverOffsetY, -1, 1)
	d.CoverDraftExtra = float64(DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))
	d.CoverDraftMonet = d.Layout.CoverMonet
	d.CoverDraftPlayback = NormalizeDashboardCoverPlayback(d.Layout.CoverPlayback)
}

func (s *State) persistDashboardLayout() {
	if s.DisableIO {
		return
	}
	path := s.DashboardLayoutPath()
	if path == "" {
		return
	}
	layout := normalizeDashboardLayout(s.Dashboard.Layout)
	s.Dashboard.Layout = layout
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		s.Toast("保存主页布局失败：" + err.Error())
		return
	}
	payload, err := json.MarshalIndent(layout, "", "  ")
	if err != nil {
		s.Toast("保存主页布局失败：" + err.Error())
		return
	}
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, payload, 0o600); err != nil {
		s.Toast("保存主页布局失败：" + err.Error())
		return
	}
	if err := os.Rename(tmp, path); err != nil {
		s.Toast("保存主页布局失败：" + err.Error())
	}
}

// ActiveDashboardOrder 返回当前生效的卡片顺序（自定义态使用草稿）。
func (s *State) ActiveDashboardOrder() []string {
	if s.Dashboard.Customizing {
		return NormalizeDashboardOrder(s.Dashboard.DraftOrder)
	}
	return NormalizeDashboardOrder(s.Dashboard.Layout.Order)
}

// ActiveDashboardHidden 返回当前生效的已移除组件列表。
func (s *State) ActiveDashboardHidden() []string {
	if s.Dashboard.Customizing {
		return NormalizeDashboardHidden(s.Dashboard.DraftHidden)
	}
	return NormalizeDashboardHidden(s.Dashboard.Layout.Hidden)
}

// IsDashboardItemHidden 判断组件当前是否被移除。
func (s *State) IsDashboardItemHidden(key string) bool {
	return dashboardHiddenContains(s.ActiveDashboardHidden(), key)
}

// VisibleDashboardCardKeys 返回当前可见卡片顺序。
func (s *State) VisibleDashboardCardKeys() []string {
	hidden := s.ActiveDashboardHidden()
	result := make([]string, 0, len(DashboardCardOrder()))
	for _, key := range s.ActiveDashboardOrder() {
		if !dashboardHiddenContains(hidden, key) {
			result = append(result, key)
		}
	}
	return result
}

// RemovedDashboardItems 返回组件库中按固定顺序排列的已移除组件键。
func (s *State) RemovedDashboardItems() []string {
	hidden := s.ActiveDashboardHidden()
	result := make([]string, 0, len(hidden))
	for _, key := range dashboardHeaderKeys() {
		if dashboardHiddenContains(hidden, key) {
			result = append(result, key)
		}
	}
	for _, key := range DashboardCardOrder() {
		if dashboardHiddenContains(hidden, key) {
			result = append(result, key)
		}
	}
	return result
}

// EnterDashboardCustomize 进入概览自定义态，并从已保存布局初始化草稿。
func (s *State) EnterDashboardCustomize() {
	d := &s.Dashboard
	d.MenuOpen = false
	d.Customizing = true
	d.ExitConfirmOpen = false
	d.DraftOrder = append([]string(nil), NormalizeDashboardOrder(d.Layout.Order)...)
	d.DraftHidden = append([]string(nil), NormalizeDashboardHidden(d.Layout.Hidden)...)
	d.DraftHeaderExtra = DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight)
	d.LibraryExpanded = false
	d.LibraryPressKey = ""
	d.LibraryPressAt = time.Time{}
	d.LibraryDragKey = ""
	d.DragCard = ""
	d.DragOffsetY = 0
	d.HeaderPressOn = false
	d.HeaderResizing = false
	d.RemovingCard = ""
}

// OpenDashboardMenu 展开概览页右上角三点菜单。
func (s *State) OpenDashboardMenu() {
	s.Dashboard.MenuOpen = true
}

// CloseDashboardMenu 收起概览页右上角三点菜单。
func (s *State) CloseDashboardMenu() {
	s.Dashboard.MenuOpen = false
}

// ToggleDashboardMenu 在展开/收起之间切换三点菜单。
func (s *State) ToggleDashboardMenu() {
	s.Dashboard.MenuOpen = !s.Dashboard.MenuOpen
}

// DashboardCoverExtraMax 计算封面编辑态在给定视口高度下允许的最大顶部额外高度，
// 保证把手与底部控制区不会溢出窗口。
func DashboardCoverExtraMax(viewHeight, baseHeaderHeight float32) float32 {
	if viewHeight <= 0 || baseHeaderHeight <= 0 {
		return DashboardHeaderMaxExtra
	}
	limit := viewHeight - baseHeaderHeight - dashboardCoverEditorReserve
	if limit < 0 {
		limit = 0
	}
	if limit > DashboardHeaderMaxExtra {
		limit = DashboardHeaderMaxExtra
	}
	return limit
}

// HasDashboardChanges 判断草稿是否存在未保存改动。
func (s *State) HasDashboardChanges() bool {
	d := &s.Dashboard
	savedOrder := NormalizeDashboardOrder(d.Layout.Order)
	draftOrder := NormalizeDashboardOrder(d.DraftOrder)
	if len(savedOrder) != len(draftOrder) {
		return true
	}
	for i := range savedOrder {
		if savedOrder[i] != draftOrder[i] {
			return true
		}
	}
	savedHidden := NormalizeDashboardHidden(d.Layout.Hidden)
	draftHidden := NormalizeDashboardHidden(d.DraftHidden)
	if len(savedHidden) != len(draftHidden) {
		return true
	}
	for i := range savedHidden {
		if savedHidden[i] != draftHidden[i] {
			return true
		}
	}
	return math.Abs(float64(DashboardHeaderExtraClamp(d.DraftHeaderExtra)-DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight))) > 0.25
}

// SaveDashboardCustomize 保存草稿、退出自定义态并持久化布局。
func (s *State) SaveDashboardCustomize() {
	d := &s.Dashboard
	d.MenuOpen = false
	d.Layout.Order = NormalizeDashboardOrder(d.DraftOrder)
	d.Layout.Hidden = NormalizeDashboardHidden(d.DraftHidden)
	d.Layout.HeaderExtraHeight = DashboardHeaderExtraClamp(d.DraftHeaderExtra)
	d.Customizing = false
	d.ExitConfirmOpen = false
	d.LibraryExpanded = false
	d.LibraryPressKey = ""
	d.LibraryDragKey = ""
	d.DragCard = ""
	d.RemovingCard = ""
	d.HeaderPressOn = false
	d.HeaderResizing = false
	s.persistDashboardLayout()
	s.Toast("已保存主页自定义布局")
}

// CancelDashboardCustomize 放弃草稿并退出自定义态。
func (s *State) CancelDashboardCustomize() {
	d := &s.Dashboard
	d.MenuOpen = false
	d.Customizing = false
	d.ExitConfirmOpen = false
	d.LibraryExpanded = false
	d.LibraryPressKey = ""
	d.LibraryDragKey = ""
	d.DragCard = ""
	d.RemovingCard = ""
	d.HeaderPressOn = false
	d.HeaderResizing = false
	s.resetDashboardDraft()
}

// ResetDashboardDraft 将草稿恢复为默认预设（卡片默认顺序、全部显示、额外高度为 0）。
func (s *State) ResetDashboardDraft() {
	d := &s.Dashboard
	d.DraftOrder = DashboardCardOrder()
	d.DraftHidden = nil
	d.DraftHeaderExtra = 0
	d.LibraryExpanded = false
	d.LibraryPressKey = ""
	d.LibraryDragKey = ""
	d.DragCard = ""
	d.RemovingCard = ""
	s.Toast("已重置为默认布局预设")
}

// RequestExitDashboardCustomize 处理取消/返回：有未保存改动时打开确认弹窗。
func (s *State) RequestExitDashboardCustomize() {
	d := &s.Dashboard
	if !d.Customizing {
		return
	}
	if d.CoverEditorOpen {
		s.CommitDashboardCoverEditor()
		return
	}
	if s.HasDashboardChanges() {
		d.ExitConfirmOpen = true
		return
	}
	s.CancelDashboardCustomize()
}

// RemoveDashboardItem 将指定组件从当前草稿中移除。
func (s *State) RemoveDashboardItem(key string) {
	if !IsDashboardHeaderKey(key) && !IsDashboardCardKey(key) {
		return
	}
	d := &s.Dashboard
	if !dashboardHiddenContains(d.DraftHidden, key) {
		d.DraftHidden = NormalizeDashboardHidden(append(d.DraftHidden, key))
	}
}

// RestoreDashboardItem 恢复被移除组件；卡片追加到末尾，顶部组件回到原位。
func (s *State) RestoreDashboardItem(key string) {
	d := &s.Dashboard
	nextHidden := make([]string, 0, len(d.DraftHidden))
	for _, item := range d.DraftHidden {
		if item != key {
			nextHidden = append(nextHidden, item)
		}
	}
	d.DraftHidden = NormalizeDashboardHidden(nextHidden)
	if IsDashboardCardKey(key) {
		d.DraftOrder = MoveDashboardCardToEnd(NormalizeDashboardOrder(d.DraftOrder), key)
	}
}

// StartRemoveDashboardCard 开始卡片移除动画。
func (s *State) StartRemoveDashboardCard(key string, now time.Time) {
	d := &s.Dashboard
	if !IsDashboardCardKey(key) || d.RemovingCard != "" {
		return
	}
	d.RemovingCard = key
	d.RemovingAt = now
}

// TickDashboardGestures 推进移除动画、长按计时与拖拽状态；返回是否还需要下一帧。
func (s *State) TickDashboardGestures(now time.Time) bool {
	d := &s.Dashboard
	needFrame := false
	if d.RemovingCard != "" {
		if now.Sub(d.RemovingAt) >= 180*time.Millisecond {
			key := d.RemovingCard
			d.RemovingCard = ""
			d.RemovingAt = time.Time{}
			if d.Customizing {
				s.RemoveDashboardItem(key)
			}
		} else {
			needFrame = true
		}
	}
	if d.HeaderPressOn {
		if d.HeaderPressAt.IsZero() {
			d.HeaderPressAt = now
			needFrame = true
		} else if !d.HeaderResizing {
			if now.Sub(d.HeaderPressAt) >= 260*time.Millisecond {
				d.HeaderResizing = true
				d.HeaderPressMove = false
			} else {
				needFrame = true
			}
		}
	}
	if d.LibraryPressKey != "" && d.LibraryDragKey == "" {
		if d.LibraryPressAt.IsZero() {
			d.LibraryPressAt = now
			needFrame = true
		} else if now.Sub(d.LibraryPressAt) >= 210*time.Millisecond {
			d.LibraryDragKey = d.LibraryPressKey
			d.LibraryPressKey = ""
			d.LibraryPressAt = time.Time{}
			d.LibraryExpanded = false
			d.LibraryDragOver = true
			needFrame = true
		} else {
			needFrame = true
		}
	}
	if d.LibraryDragKey != "" || d.DragCard != "" {
		needFrame = true
	}
	return needFrame
}

// ============================================================================
// 卡片拖拽排序
// ============================================================================

// BeginDashboardCardDrag 开始拖动卡片。
func (s *State) BeginDashboardCardDrag(key string, pointerX, pointerY float32) {
	if !IsDashboardCardKey(key) {
		return
	}
	d := &s.Dashboard
	d.DragCard = key
	d.DragStartY = pointerY
	d.DragOffsetY = 0
	d.DragMoved = false
	d.PointerX = pointerX
	d.PointerY = pointerY
}

// UpdateDashboardCardDrag 更新拖动位置并在指针覆盖其他卡片时即时交换顺序。
func (s *State) UpdateDashboardCardDrag(pointerX, pointerY float32) {
	d := &s.Dashboard
	d.PointerX = pointerX
	d.PointerY = pointerY
	if d.DragCard == "" {
		return
	}
	dy := pointerY - d.DragStartY
	d.DragOffsetY = dy
	if math.Abs(float64(dy)) > 4 {
		d.DragMoved = true
	}
	if target, ok := s.dashboardCardAt(pointerX, pointerY); ok && target != d.DragCard {
		d.DraftOrder = MoveDashboardCard(NormalizeDashboardOrder(d.DraftOrder), d.DragCard, target)
		d.DragStartY = pointerY
		d.DragOffsetY = 0
	}
}

// EndDashboardCardDrag 结束卡片拖动。
func (s *State) EndDashboardCardDrag() {
	d := &s.Dashboard
	d.DragCard = ""
	d.DragOffsetY = 0
	d.DragStartY = 0
	d.DragMoved = false
}

func (s *State) dashboardCardAt(x, y float32) (string, bool) {
	d := &s.Dashboard
	for _, key := range s.VisibleDashboardCardKeys() {
		if key == d.DragCard {
			continue
		}
		if r, ok := d.CardBounds[key]; ok && r.W > 0 && r.H > 0 && r.Contains(x, y) {
			return key, true
		}
	}
	return "", false
}

// ============================================================================
// 组件库：长按拖入、点击恢复与自动滚动
// ============================================================================

// BeginLibraryPress 记录组件库项目按下。
func (s *State) BeginLibraryPress(key string, pointerX, pointerY float32) {
	d := &s.Dashboard
	if d.LibraryDragKey != "" {
		return
	}
	d.LibraryPressKey = key
	d.LibraryPressAt = time.Time{}
	d.LibraryPressMove = false
	d.LibraryStartX = pointerX
	d.LibraryStartY = pointerY
	d.PointerX = pointerX
	d.PointerY = pointerY
}

// UpdateLibraryPressPointer 更新组件库按压/拖拽指针；移动过大会取消尚未生效的长按。
func (s *State) UpdateLibraryPressPointer(pointerX, pointerY float32) {
	d := &s.Dashboard
	d.PointerX = pointerX
	d.PointerY = pointerY
	if d.LibraryDragKey != "" {
		target, idx, over := s.LibraryDropTargetAt(pointerX, pointerY)
		d.LibraryDragTarget = target
		d.LibraryDragIndex = idx
		d.LibraryDragOver = over
	}
}

// CancelLibraryPress 取消尚未开始拖拽的长按。
func (s *State) CancelLibraryPress(key string) {
	d := &s.Dashboard
	if d.LibraryDragKey == "" && d.LibraryPressKey == key {
		d.LibraryPressKey = ""
		d.LibraryPressAt = time.Time{}
	}
}

// EndLibraryPress 处理松手：短按则恢复/追加；长按拖拽则按目标位置插入。
func (s *State) EndLibraryPress(key string) bool {
	d := &s.Dashboard
	if d.LibraryDragKey != "" {
		if d.LibraryDragKey != key {
			return false
		}
		target, idx, over := s.LibraryDropTargetAt(d.PointerX, d.PointerY)
		dragKey := d.LibraryDragKey
		d.LibraryDragKey = ""
		d.LibraryDragOver = false
		d.LibraryDragTarget = ""
		if over {
			s.dropLibraryItem(dragKey, target, idx)
		}
		return true
	}
	if d.LibraryPressKey != key {
		return false
	}
	d.LibraryPressKey = ""
	d.LibraryPressAt = time.Time{}
	if !d.LibraryPressMove {
		s.RestoreDashboardItem(key)
	}
	return true
}

// LibraryDropTargetAt 根据指针位置解析组件库拖入目标：命中卡片则插到其位置，否则按最近卡片/追加处理。
func (s *State) LibraryDropTargetAt(x, y float32) (string, int, bool) {
	return s.libraryDropTargetAt(x, y)
}

func (s *State) libraryDropTargetAt(x, y float32) (string, int, bool) {
	d := &s.Dashboard
	visible := s.VisibleDashboardCardKeys()
	if len(visible) == 0 {
		over := y < s.libraryCancelZoneY()
		return "", 0, over
	}
	bestID := ""
	bestIdx := 0
	bestDist := float32(math.MaxFloat32)
	for i, key := range visible {
		if key == d.LibraryDragKey {
			continue
		}
		r, ok := d.CardBounds[key]
		if !ok || r.W <= 0 || r.H <= 0 {
			continue
		}
		if r.Contains(x, y) {
			return key, i, true
		}
		cx, cy := r.X+r.W/2, r.Y+r.H/2
		dx, dy := cx-x, cy-y
		dist := dx*dx + dy*dy
		if dist < bestDist {
			bestDist = dist
			bestID = key
			bestIdx = i
		}
	}
	if bestID != "" {
		r := d.CardBounds[bestID]
		if y > r.Y+r.H*0.5 {
			return bestID, bestIdx + 1, true
		}
		return bestID, bestIdx, true
	}
	return "", len(visible), y < s.libraryCancelZoneY()
}

func (s *State) libraryCancelZoneY() float32 {
	d := &s.Dashboard
	bottom := d.ViewportBottom
	if bottom <= 0 {
		bottom = 800
	}
	return bottom - 68
}

func (s *State) dropLibraryItem(key, targetCard string, insertIndex int) {
	if !IsDashboardHeaderKey(key) && !IsDashboardCardKey(key) {
		return
	}
	d := &s.Dashboard
	if IsDashboardHeaderKey(key) {
		// 顶部区组件恢复到原位。
		s.RestoreDashboardItem(key)
		return
	}
	hidden := make([]string, 0, len(d.DraftHidden))
	for _, item := range d.DraftHidden {
		if item != key {
			hidden = append(hidden, item)
		}
	}
	visibleWithout := make([]string, 0, len(d.DraftOrder))
	for _, item := range NormalizeDashboardOrder(d.DraftOrder) {
		if item == key {
			continue
		}
		if !dashboardHiddenContains(hidden, item) {
			visibleWithout = append(visibleWithout, item)
		}
	}
	idx := insertIndex
	if targetCard != "" {
		for i, id := range visibleWithout {
			if id == targetCard {
				idx = i
				r := d.CardBounds[targetCard]
				if d.PointerY > r.Y+r.H*0.5 {
					idx = i + 1
				}
				break
			}
		}
	}
	d.DraftOrder = MoveDashboardCardToVisibleIndex(NormalizeDashboardOrder(d.DraftOrder), key, visibleWithout, idx)
	d.DraftHidden = NormalizeDashboardHidden(hidden)
}

// ============================================================================
// 顶部高度调节
// ============================================================================

// EffectiveDashboardHeaderExtra 返回当前应渲染的顶部额外高度。
func (s *State) EffectiveDashboardHeaderExtra() float32 {
	d := &s.Dashboard
	if d.CoverEditorOpen {
		return DashboardHeaderExtraClamp(float32(d.CoverDraftExtra))
	}
	if d.Customizing {
		return DashboardHeaderExtraClamp(d.DraftHeaderExtra)
	}
	return DashboardHeaderExtraClamp(d.Layout.HeaderExtraHeight)
}

// ============================================================================
// 概览封面
// ============================================================================

// EnsureDashboardCoverLoaded 按需从数据目录加载封面位图、原始图像与动态媒体播放器。
func (s *State) EnsureDashboardCoverLoaded() {
	d := &s.Dashboard
	file := strings.TrimSpace(d.Layout.CoverFile)
	if file == "" {
		d.CoverBitmap = nil
		d.CoverImage = nil
		d.CoverTransparent = false
		d.CoverLoadedFile = ""
		d.CoverLoadedKind = ""
		s.closeDashboardCoverPlayer()
		return
	}
	kind := NormalizeDashboardCoverKind(d.Layout.CoverKind)
	if d.CoverLoadedFile == file && d.CoverLoadedKind == kind {
		s.EnsureDashboardCoverPlayer()
		return
	}
	path := s.DashboardCoverPath()
	if path == "" {
		s.closeDashboardCoverPlayer()
		return
	}
	data, err := os.ReadFile(path)
	if err != nil {
		s.closeDashboardCoverPlayer()
		d.CoverBitmap = nil
		d.CoverImage = nil
		d.CoverTransparent = false
		d.CoverLoadedFile = file
		d.CoverLoadedKind = kind
		return
	}
	if kind == DashboardCoverKindVideo {
		d.CoverBitmap = nil
		d.CoverImage = nil
		d.CoverTransparent = false
	} else {
		bmp, berr := decodeCoverBitmap(data)
		if berr != nil {
			s.closeDashboardCoverPlayer()
			d.CoverBitmap = nil
			d.CoverImage = nil
			d.CoverTransparent = false
			d.CoverLoadedFile = file
			d.CoverLoadedKind = kind
			return
		}
		img, _, imgErr := image.Decode(bytes.NewReader(data))
		if imgErr != nil {
			img = nil
		}
		d.CoverBitmap = bmp
		d.CoverImage = img
		d.CoverTransparent = ImageHasTransparentPixels(img)
	}
	d.CoverLoadedFile = file
	d.CoverLoadedKind = kind
	s.EnsureDashboardCoverPlayer()
}

// ImageHasTransparentPixels 判断封面图像是否包含透明像素（用于透明静态图/动图保持页面底色）。
func ImageHasTransparentPixels(img image.Image) bool {
	if img == nil {
		return false
	}
	if op, ok := img.(interface{ Opaque() bool }); ok && op.Opaque() {
		return false
	}
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	if w <= 0 || h <= 0 {
		return false
	}
	const grid = 32
	for gy := 0; gy <= grid; gy++ {
		y := b.Min.Y + gy*(h-1)/grid
		for gx := 0; gx <= grid; gx++ {
			x := b.Min.X + gx*(w-1)/grid
			if _, _, _, a := img.At(x, y).RGBA(); a < 0xf800 {
				return true
			}
		}
	}
	return false
}

// CoverCourseBaseColor 按当前封面裁切参数采样画面下方区域，返回用于课程预告液态玻璃的基色。
func (s *State) CoverCourseBaseColor(frameW, frameH float32) ui.Color {
	d := &s.Dashboard
	if d.CoverImage == nil || frameW <= 0 || frameH <= 0 {
		return ui.Color{}
	}
	zoom, offsetX, offsetY := s.CoverRenderParams()
	return SampleCourseBaseColor(d.CoverImage, frameW, frameH, zoom, offsetX, offsetY)
}

// SampleCourseBaseColor 采样封面裁切后画面下方 band（frame y=0.69..0.96 的 10x4 采样点），
// 平均后按 luminance 限制增益，对齐 Android Bitmap.courseBackground。
func SampleCourseBaseColor(img image.Image, frameW, frameH, zoom, offsetX, offsetY float32) ui.Color {
	if img == nil || frameW <= 0 || frameH <= 0 {
		return ui.Color{}
	}
	bounds := img.Bounds()
	iw, ih := float32(bounds.Dx()), float32(bounds.Dy())
	if iw <= 0 || ih <= 0 {
		return ui.Color{}
	}
	z := float32(clampFloat64(float64(zoom), 1, 3))
	scale := max(frameW/iw, frameH/ih) * z
	if scale <= 0 {
		return ui.Color{}
	}
	dw, dh := iw*scale, ih*scale
	spareX := max(float32(0), (dw-frameW)*0.5)
	spareY := max(float32(0), (dh-frameH)*0.5)
	originX := (frameW-dw)*0.5 + float32(clampFloat64(float64(offsetX), -1, 1))*spareX
	originY := (frameH-dh)*0.5 + float32(clampFloat64(float64(offsetY), -1, 1))*spareY
	var sumR, sumG, sumB float32
	maxX, maxY := bounds.Dx()-1, bounds.Dy()-1
	for row := 0; row < 4; row++ {
		fy := frameH * (0.69 + float32(row)*0.09)
		for col := 0; col < 10; col++ {
			fx := frameW * (float32(col) + 0.5) / 10
			ix := int((fx - originX) / scale)
			iy := int((fy - originY) / scale)
			if ix < 0 {
				ix = 0
			} else if ix > maxX {
				ix = maxX
			}
			if iy < 0 {
				iy = 0
			} else if iy > maxY {
				iy = maxY
			}
			c := color.NRGBAModel.Convert(img.At(bounds.Min.X+ix, bounds.Min.Y+iy)).(color.NRGBA)
			alpha := float32(c.A) / 255
			sumR += float32(c.R) / 255 * alpha
			sumG += float32(c.G) / 255 * alpha
			sumB += float32(c.B) / 255 * alpha
		}
	}
	avgR, avgG, avgB := sumR/40, sumG/40, sumB/40
	luminance := 0.2126*srgbLinear(avgR) + 0.7152*srgbLinear(avgG) + 0.0722*srgbLinear(avgB)
	if luminance < 0.001 {
		luminance = 0.001
	}
	gain := min(float32(0.86), 0.30/float32(math.Sqrt(float64(luminance))))
	return ui.RGB(
		channelByte(avgR*gain),
		channelByte(avgG*gain),
		channelByte(avgB*gain),
	)
}

func srgbLinear(v float32) float32 {
	if v <= 0.04045 {
		return v / 12.92
	}
	return float32(math.Pow(float64((v+0.055)/1.055), 2.4))
}

func channelByte(v float32) uint8 {
	if math.IsNaN(float64(v)) || v <= 0 {
		return 0
	}
	if v >= 1 {
		return 255
	}
	return uint8(v*255 + 0.5)
}

// CourseGlassTint 根据基色计算 Android CourseGlass 的 tint（RGB * 0.72，alpha 0.68）。
func CourseGlassTint(base ui.Color) ui.Color {
	return ui.RGBA(
		channelByte(float32(base.R)/255*0.72),
		channelByte(float32(base.G)/255*0.72),
		channelByte(float32(base.B)/255*0.72),
		0.68,
	)
}

// ClampCoverOffset 将封面归一化偏移限制在 [-1, 1]。
func ClampCoverOffset(v float64) float64 {
	return clampFloat64(v, -1, 1)
}

func coverSpare(zoom, imageW, imageH, frameW, frameH float32) (float32, float32) {
	if imageW <= 0 || imageH <= 0 || frameW <= 0 || frameH <= 0 {
		return 0, 0
	}
	z := max(zoom, 1)
	scale := max(frameW/imageW, frameH/imageH) * z
	return max(float32(0), (imageW*scale-frameW)*0.5), max(float32(0), (imageH*scale-frameH)*0.5)
}

// PanDashboardCoverBy 将像素位移映射为归一化封面偏移，仅当放大后存在可移动余量时生效。
func PanDashboardCoverBy(offsetX, offsetY float64, dx, dy, zoom, imageW, imageH, frameW, frameH float32) (float64, float64) {
	nx, ny := ClampCoverOffset(offsetX), ClampCoverOffset(offsetY)
	spareX, spareY := coverSpare(zoom, imageW, imageH, frameW, frameH)
	if spareX > 0.5 {
		nx += float64(dx / spareX)
	}
	if spareY > 0.5 {
		ny += float64(dy / spareY)
	}
	return ClampCoverOffset(nx), ClampCoverOffset(ny)
}

// ZoomDashboardCoverAt 以指针位置为焦点缩放封面，返回新的缩放与偏移（缩放 1..3，偏移保持不露边）。
func ZoomDashboardCoverAt(zoom float32, offsetX, offsetY float64, px, py, imageW, imageH, frameW, frameH, factor float32) (float32, float64, float64) {
	oldZoom := float32(clampFloat64(float64(zoom), 1, 3))
	if math.IsNaN(float64(factor)) || math.IsInf(float64(factor), 0) || factor <= 0 {
		return oldZoom, ClampCoverOffset(offsetX), ClampCoverOffset(offsetY)
	}
	newZoom := float32(clampFloat64(float64(oldZoom*factor), 1, 3))
	oldSpareX, oldSpareY := coverSpare(oldZoom, imageW, imageH, frameW, frameH)
	newSpareX, newSpareY := coverSpare(newZoom, imageW, imageH, frameW, frameH)
	ratio := newZoom / oldZoom
	nx, ny := ClampCoverOffset(offsetX), ClampCoverOffset(offsetY)
	if newSpareX > 0.5 && frameW > 0 {
		centerDx := (px - frameW*0.5) - float32(nx)*oldSpareX
		newDx := centerDx * ratio
		nx = ClampCoverOffset(float64((px - frameW*0.5 - newDx) / newSpareX))
	}
	if newSpareY > 0.5 && frameH > 0 {
		centerDy := (py - frameH*0.5) - float32(ny)*oldSpareY
		newDy := centerDy * ratio
		ny = ClampCoverOffset(float64((py - frameH*0.5 - newDy) / newSpareY))
	}
	if newSpareX <= 0.5 {
		nx = 0
	}
	if newSpareY <= 0.5 {
		ny = 0
	}
	return newZoom, nx, ny
}

// coverImageSize 返回当前封面图像的像素尺寸（缺失时回退到 16:9）。
func (s *State) coverImageSize() (float32, float32) {
	d := &s.Dashboard
	if d.CoverImage != nil {
		b := d.CoverImage.Bounds()
		if b.Dx() > 0 && b.Dy() > 0 {
			return float32(b.Dx()), float32(b.Dy())
		}
	}
	if d.CoverBitmap != nil {
		if w, h := ui.ImageSize(d.CoverBitmap); w > 0 && h > 0 {
			return w, h
		}
	}
	if d.CoverPlayer != nil {
		if w, h := d.CoverPlayer.Size(); w > 0 && h > 0 {
			return float32(w), float32(h)
		}
	}
	return 16, 9
}

// PanDashboardCover 在封面编辑态按像素位移平移草稿偏移。
func (s *State) PanDashboardCover(dx, dy, frameW, frameH float32) {
	d := &s.Dashboard
	if !d.CoverEditorOpen {
		return
	}
	iw, ih := s.coverImageSize()
	d.CoverDraftOffsetX, d.CoverDraftOffsetY = PanDashboardCoverBy(
		d.CoverDraftOffsetX, d.CoverDraftOffsetY, dx, dy,
		float32(clampFloat64(d.CoverDraftZoom, 1, 3)), iw, ih, frameW, frameH,
	)
}

// ZoomDashboardCover 在封面编辑态以指针位置为焦点缩放草稿缩放与偏移。
func (s *State) ZoomDashboardCover(px, py, frameW, frameH, factor float32) {
	d := &s.Dashboard
	if !d.CoverEditorOpen {
		return
	}
	iw, ih := s.coverImageSize()
	z, ox, oy := ZoomDashboardCoverAt(
		float32(clampFloat64(d.CoverDraftZoom, 1, 3)),
		d.CoverDraftOffsetX, d.CoverDraftOffsetY,
		px, py, iw, ih, frameW, frameH, factor,
	)
	d.CoverDraftZoom = float64(z)
	d.CoverDraftOffsetX = ox
	d.CoverDraftOffsetY = oy
}

// CoverRenderParams 返回当前渲染使用的缩放/偏移（编辑态取草稿）。
func (s *State) CoverRenderParams() (zoom, offsetX, offsetY float32) {
	d := &s.Dashboard
	if d.CoverEditorOpen {
		zoom = float32(clampFloat64(d.CoverDraftZoom, 1, 3))
		offsetX = float32(clampFloat64(d.CoverDraftOffsetX, -1, 1))
		offsetY = float32(clampFloat64(d.CoverDraftOffsetY, -1, 1))
		return
	}
	z := d.Layout.CoverZoom
	if z < 1 {
		z = 1
	}
	return float32(clampFloat64(z, 1, 3)),
		float32(clampFloat64(d.Layout.CoverOffsetX, -1, 1)),
		float32(clampFloat64(d.Layout.CoverOffsetY, -1, 1))
}
