package screens

import (
	"context"
	"fmt"
	"image"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type electiveTab int

const (
	electiveTabAvailable electiveTab = iota
	electiveTabSelected
	electiveTabStats
	electiveTabCatalog
)

type electiveMode int

const (
	electiveModeNormal electiveMode = iota
	electiveModeSearch
	electiveModeSubmit
	electiveModeDropConfirm
)

type electiveOverviewMsg struct {
	overview campus.ElectiveOverview
	dataset  *campus.ElectiveDataset
	caps     map[string]campus.ElectiveCapacity
	catalog  campus.ElectiveCatalogResult
	err      error
}

type electiveCapMsg struct {
	caps map[string]campus.ElectiveCapacity
	err  error
}

type electiveCaptchaMsg struct {
	raw    []byte
	img    image.Image
	format string
	err    error
}

type electiveSubmitMsg struct {
	res campus.ElectiveSubmitResult
	err error
}

type electiveCatalogMsg struct {
	res campus.ElectiveCatalogResult
	err error
}

// Elective 是面向非 GUI 场景深度设计的选课中心工作台（快捷键 x）。
//
// 特色：
//   - 单字符状态列（*暂存 / ✓可选 / !冲突 / ○已满 / ×已修 / ·未排课）
//   - 右栏实时渲染 6×7 迷你周课表冲突热力网格（■已有 / ◆本课 / ✕冲突）
//   - Space 暂存单 + s 两步提交浮层（复用半块字符真彩色验证码 + ctrl+g 放大 + ctrl+o 系统看图器）
//   - 完整兼容闭窗态（「现在不能选课！」），自动降级为只读说明与全校开课查询
type Elective struct {
	ui.Base
	deps ui.Deps
	win  components.Window

	tab          electiveTab
	mode         electiveMode
	loading      bool
	refreshing   bool
	errText      string
	banner       string
	overview     *campus.ElectiveOverview
	dataset      *campus.ElectiveDataset
	caps         map[string]campus.ElectiveCapacity
	catalog      campus.ElectiveCatalogResult
	catalogQuery string

	query        string
	groupIdx     int // 0=全部, 1..5=A..E
	openOnly     bool
	hideConflict bool
	includeTaken bool

	staged        []campus.ElectiveCourse
	captchaRaw    []byte
	captchaImg    image.Image
	captchaFormat string
	captchaInput  string
	captchaScale  int
	submitting    bool
	dropTarget    *campus.ElectiveFinishedCourse

	keys struct {
		Up       key.Binding
		Down     key.Binding
		Stage    key.Binding
		Submit   key.Binding
		Drop     key.Binding
		Search   key.Binding
		Group    key.Binding
		OpenOnly key.Binding
		Conflict key.Binding
		Taken    key.Binding
		Refresh  key.Binding
		PrevTab  key.Binding
		NextTab  key.Binding
	}
}

var electiveGroups = []string{"", "A", "B", "C", "D", "E"}

func (s *Elective) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("选课中心", "Course Selection")
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Stage = key.NewBinding(key.WithKeys(" "), key.WithHelp("space", t("暂存", "Stage")))
	s.keys.Submit = key.NewBinding(key.WithKeys("s"), key.WithHelp("s", t("核对提交", "Submit")))
	s.keys.Drop = key.NewBinding(key.WithKeys("d"), key.WithHelp("d", t("退课", "Drop")))
	s.keys.Search = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", t("搜索", "Search")))
	s.keys.Group = key.NewBinding(key.WithKeys("g"), key.WithHelp("g", t("课组", "Group")))
	s.keys.OpenOnly = key.NewBinding(key.WithKeys("f"), key.WithHelp("f", t("仅余量", "Open only")))
	s.keys.Conflict = key.NewBinding(key.WithKeys("c"), key.WithHelp("c", t("隐藏冲突", "No conflict")))
	s.keys.Taken = key.NewBinding(key.WithKeys("o"), key.WithHelp("o", t("已修", "Taken")))
	s.keys.Refresh = key.NewBinding(key.WithKeys("r"), key.WithHelp("r", t("刷新", "Refresh")))
	s.keys.PrevTab = key.NewBinding(key.WithKeys("["), key.WithHelp("[", t("上标签", "Prev tab")))
	s.keys.NextTab = key.NewBinding(key.WithKeys("]"), key.WithHelp("]", t("下标签", "Next tab")))
}

// NewElective 构造选课中心页面。
func NewElective(deps ui.Deps) ui.Screen {
	s := &Elective{
		deps:         deps,
		caps:         map[string]campus.ElectiveCapacity{},
		captchaScale: 2,
	}
	s.ScreenID = ui.ScreenElective
	s.applyLocale()
	return s
}

func (s *Elective) WantsInput() bool {
	return s.mode == electiveModeSearch || s.mode == electiveModeSubmit
}

func (s *Elective) ConsumesKey(name string) bool {
	return s.mode == electiveModeSearch || s.mode == electiveModeSubmit || s.mode == electiveModeDropConfirm
}

func (s *Elective) HandleEsc() (bool, tea.Cmd) {
	if s.mode != electiveModeNormal {
		s.mode = electiveModeNormal
		s.dropTarget = nil
		return true, nil
	}
	return false, nil
}

func (s *Elective) Keys() []key.Binding {
	return []key.Binding{
		s.keys.Up, s.keys.Down, s.keys.Stage, s.keys.Submit,
		s.keys.Drop, s.keys.Search, s.keys.Group, s.keys.OpenOnly,
		s.keys.Conflict, s.keys.Refresh, s.keys.PrevTab, s.keys.NextTab,
	}
}

func (s *Elective) Init() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		return nil
	}
	return s.fetchAll()
}

func (s *Elective) fetchAll() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		s.errText = i18n.Text(s.deps.Locale(), "需先在登录与同步页（按 9）登录后再使用选课中心", "Sign in on Sign In / Sync (press 9) before using Course Selection")
		return nil
	}
	s.loading = true
	s.errText = ""
	svc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		ov, err := svc.ElectiveOverview(ctx)
		if err != nil {
			return electiveOverviewMsg{overview: ov, err: err}
		}
		if ov.Meta.State != campus.ElectiveStateOpen {
			cat, _ := svc.ElectiveCourseCatalog(ctx, "", "", 1, 20)
			return electiveOverviewMsg{overview: ov, catalog: cat}
		}
		ds, _ := svc.ElectiveLoadDataset(ctx, ov.Meta)
		prop := 2
		sgid := ""
		if len(ov.Meta.OpenTabs) > 0 {
			prop = ov.Meta.OpenTabs[0].Prop
			sgid = ov.Meta.OpenTabs[0].SGID
		}
		list := campus.FilterElectiveCourses(ds, ov.Meta, prop, sgid, ov.SelectedCIDs, false)
		epids := make([]string, 0, len(list))
		for _, c := range list {
			epids = append(epids, c.EPID)
		}
		caps, _ := svc.ElectiveRefreshCapacity(ctx, epids)
		return electiveOverviewMsg{overview: ov, dataset: ds, caps: caps}
	}
}

func (s *Elective) refreshCapacity() tea.Cmd {
	if s.deps.Sync == nil || s.overview == nil || s.overview.Meta.State != campus.ElectiveStateOpen {
		return s.fetchAll()
	}
	cands := s.rawCandidates()
	if len(cands) == 0 {
		return nil
	}
	epids := make([]string, 0, len(cands))
	for _, c := range cands {
		epids = append(epids, c.EPID)
	}
	s.refreshing = true
	svc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		caps, err := svc.ElectiveRefreshCapacity(ctx, epids)
		return electiveCapMsg{caps: caps, err: err}
	}
}

func (s *Elective) fetchCaptcha() tea.Cmd {
	if s.deps.Sync == nil {
		return nil
	}
	svc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		raw, _, err := svc.ElectiveCaptcha(ctx)
		if err != nil {
			return electiveCaptchaMsg{err: err}
		}
		img, format, dErr := decodeImage(raw)
		return electiveCaptchaMsg{raw: raw, img: img, format: format, err: dErr}
	}
}

func (s *Elective) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch m := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = m.Config
		s.applyLocale()
		return s, nil
	case electiveOverviewMsg:
		s.loading = false
		if m.err != nil {
			s.errText = m.err.Error()
			return s, nil
		}
		s.overview = &m.overview
		s.dataset = m.dataset
		if m.caps != nil {
			s.caps = m.caps
		}
		if len(m.catalog.Items) > 0 || len(m.catalog.Departments) > 0 {
			s.catalog = m.catalog
		}
		if m.overview.Meta.State == campus.ElectiveStateClosed {
			s.tab = electiveTabCatalog
		}
		return s, nil

	case electiveCapMsg:
		s.refreshing = false
		if m.err != nil {
			s.errText = m.err.Error()
			return s, nil
		}
		s.caps = m.caps
		s.banner = i18n.Textf(s.deps.Locale(), "已刷新实时余量（返回 %d 门）", "Refreshed live seats (%d courses)", len(m.caps))
		return s, nil

	case electiveCaptchaMsg:
		if m.err != nil {
			s.errText = i18n.Text(s.deps.Locale(), "验证码获取失败：", "Failed to fetch CAPTCHA: ") + m.err.Error()
			return s, nil
		}
		s.captchaRaw = m.raw
		s.captchaImg = m.img
		s.captchaFormat = m.format
		return s, nil

	case electiveSubmitMsg:
		s.submitting = false
		if m.err != nil {
			s.errText = m.err.Error()
			return s, nil
		}
		s.mode = electiveModeNormal
		s.dropTarget = nil
		if len(m.res.Items) > 0 {
			var parts []string
			for _, it := range m.res.Items {
				parts = append(parts, fmt.Sprintf("%s：%s", it.CourseName, it.Message))
			}
			s.banner = strings.Join(parts, "；")
		} else {
			s.banner = m.res.Message
		}
		if m.res.Status == 0 {
			s.staged = nil
			return s, s.fetchAll()
		}
		return s, nil

	case electiveCatalogMsg:
		s.loading = false
		if m.err != nil {
			s.errText = m.err.Error()
			return s, nil
		}
		s.catalog = m.res
		return s, nil

	case tea.KeyPressMsg:
		return s.handleKey(m)
	}
	return s, nil
}

func (s *Elective) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	k := msg.String()

	if s.mode == electiveModeSearch {
		switch k {
		case "enter", "esc":
			s.mode = electiveModeNormal
			if s.tab == electiveTabCatalog && k == "enter" {
				return s, s.searchCatalog(1)
			}
		case "backspace":
			target := &s.query
			if s.tab == electiveTabCatalog {
				target = &s.catalogQuery
			}
			r := []rune(*target)
			if len(r) > 0 {
				*target = string(r[:len(r)-1])
			}
		default:
			if len([]rune(msg.Text)) > 0 {
				if s.tab == electiveTabCatalog {
					s.catalogQuery += msg.Text
				} else {
					s.query += msg.Text
				}
			}
		}
		s.win.Cursor = 0
		return s, nil
	}

	if s.mode == electiveModeSubmit {
		switch k {
		case "esc":
			s.mode = electiveModeNormal
		case "ctrl+n":
			return s, s.fetchCaptcha()
		case "ctrl+g":
			s.captchaScale = (s.captchaScale % 3) + 1
		case "ctrl+o":
			if _, err := openImageBytes(s.captchaRaw, s.captchaFormat, "betterhrbust-elective-captcha", "尚无选课验证码"); err != nil {
				s.errText = err.Error()
			}
		case "backspace":
			r := []rune(s.captchaInput)
			if len(r) > 0 {
				s.captchaInput = string(r[:len(r)-1])
			}
		case "enter":
			return s, s.submitStaged()
		default:
			if len([]rune(msg.Text)) > 0 {
				s.captchaInput += msg.Text
			}
		}
		return s, nil
	}

	if s.mode == electiveModeDropConfirm {
		switch k {
		case "y", "Y":
			if s.dropTarget != nil && s.deps.Sync != nil {
				t := *s.dropTarget
				s.mode = electiveModeNormal
				s.dropTarget = nil
				svc := s.deps.Sync
				return s, func() tea.Msg {
					ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
					defer cancel()
					res, err := svc.ElectiveDrop(ctx, t.EPID, t.ScoreID)
					return electiveSubmitMsg{res: res, err: err}
				}
			}
		case "n", "N", "esc":
			s.mode = electiveModeNormal
			s.dropTarget = nil
		}
		return s, nil
	}

	list := s.filteredCourses()
	switch {
	case key.Matches(msg, s.keys.PrevTab):
		s.tab = (s.tab + 3) % 4
		s.win.Cursor = 0
		if s.tab == electiveTabCatalog && len(s.catalog.Items) == 0 {
			return s, s.searchCatalog(1)
		}
	case key.Matches(msg, s.keys.NextTab):
		s.tab = (s.tab + 1) % 4
		s.win.Cursor = 0
		if s.tab == electiveTabCatalog && len(s.catalog.Items) == 0 {
			return s, s.searchCatalog(1)
		}
	case key.Matches(msg, s.keys.Refresh):
		return s, s.refreshCapacity()
	case key.Matches(msg, s.keys.Search):
		s.mode = electiveModeSearch
	case key.Matches(msg, s.keys.Group):
		s.groupIdx = (s.groupIdx + 1) % len(electiveGroups)
		s.win.Cursor = 0
	case key.Matches(msg, s.keys.OpenOnly):
		s.openOnly = !s.openOnly
		s.win.Cursor = 0
	case key.Matches(msg, s.keys.Conflict):
		s.hideConflict = !s.hideConflict
		s.win.Cursor = 0
	case key.Matches(msg, s.keys.Taken):
		s.includeTaken = !s.includeTaken
		s.win.Cursor = 0
	case key.Matches(msg, s.keys.Up):
		s.win.Move(-1, s.currentListLen(len(list)))
	case key.Matches(msg, s.keys.Down):
		s.win.Move(1, s.currentListLen(len(list)))
	case key.Matches(msg, s.keys.Stage):
		if s.tab == electiveTabAvailable && s.overview != nil && s.overview.Meta.State == campus.ElectiveStateOpen && s.overview.Meta.CanAdd {
			if s.win.Cursor >= 0 && s.win.Cursor < len(list) {
				s.toggleStage(list[s.win.Cursor])
			}
		}
	case key.Matches(msg, s.keys.Submit):
		if len(s.staged) > 0 && s.overview != nil && s.overview.Meta.State == campus.ElectiveStateOpen {
			s.captchaInput = ""
			s.mode = electiveModeSubmit
			if s.overview.Meta.CaptchaRequired {
				return s, s.fetchCaptcha()
			}
		}
	case key.Matches(msg, s.keys.Drop):
		if s.tab == electiveTabSelected && s.overview != nil {
			fin := s.overview.Finished.Courses
			if s.win.Cursor >= 0 && s.win.Cursor < len(fin) {
				if fin[s.win.Cursor].CanDrop {
					copyItem := fin[s.win.Cursor]
					s.dropTarget = &copyItem
					s.mode = electiveModeDropConfirm
				} else {
					s.banner = fin[s.win.Cursor].DropLockReason
				}
			}
		}
	}
	return s, nil
}

func (s *Elective) currentListLen(availLen int) int {
	switch s.tab {
	case electiveTabAvailable:
		return availLen
	case electiveTabSelected:
		if s.overview != nil {
			return len(s.overview.Finished.Courses)
		}
	case electiveTabStats:
		if s.overview != nil {
			return len(s.overview.CourseStats)
		}
	case electiveTabCatalog:
		return len(s.catalog.Items)
	}
	return 0
}

func (s *Elective) searchCatalog(page int) tea.Cmd {
	if s.deps.Sync == nil {
		return nil
	}
	s.loading = true
	svc := s.deps.Sync
	kw := s.catalogQuery
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		res, err := svc.ElectiveCourseCatalog(ctx, "1", kw, page, 20)
		return electiveCatalogMsg{res: res, err: err}
	}
}

func (s *Elective) toggleStage(c campus.ElectiveCourse) {
	for i, st := range s.staged {
		if st.EPID == c.EPID {
			s.staged = append(s.staged[:i], s.staged[i+1:]...)
			return
		}
	}
	maxN := 1
	if s.overview != nil && s.overview.Meta.BatchMaxNum > 0 {
		maxN = s.overview.Meta.BatchMaxNum
	}
	if len(s.staged) >= maxN {
		s.errText = i18n.Textf(s.deps.Locale(), "超过单次批量上限（最多 %d 门）", "Exceeds batch limit (max %d)", maxN)
		return
	}
	s.errText = ""
	s.staged = append(s.staged, c)
}

func (s *Elective) submitStaged() tea.Cmd {
	if s.deps.Sync == nil || len(s.staged) == 0 || s.submitting {
		return nil
	}
	needCap := s.overview != nil && s.overview.Meta.CaptchaRequired
	if needCap && strings.TrimSpace(s.captchaInput) == "" {
		s.errText = i18n.Text(s.deps.Locale(), "请输入图中验证码", "Please enter the CAPTCHA")
		return nil
	}
	epids := make([]string, 0, len(s.staged))
	for _, c := range s.staged {
		epids = append(epids, c.EPID)
	}
	code := s.captchaInput
	s.submitting = true
	svc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 25*time.Second)
		defer cancel()
		res, err := svc.ElectiveAdd(ctx, epids, code, needCap)
		return electiveSubmitMsg{res: res, err: err}
	}
}

func (s *Elective) rawCandidates() []campus.ElectiveCourse {
	if s.overview == nil || s.overview.Meta.State != campus.ElectiveStateOpen || s.dataset == nil {
		return nil
	}
	prop := 2
	sgid := ""
	if len(s.overview.Meta.OpenTabs) > 0 {
		prop = s.overview.Meta.OpenTabs[0].Prop
		sgid = s.overview.Meta.OpenTabs[0].SGID
	}
	return campus.FilterElectiveCourses(s.dataset, s.overview.Meta, prop, sgid, s.overview.SelectedCIDs, s.includeTaken)
}

func (s *Elective) filteredCourses() []campus.ElectiveCourse {
	raw := s.rawCandidates()
	grp := electiveGroups[s.groupIdx]
	kw := strings.ToLower(strings.TrimSpace(s.query))
	var out []campus.ElectiveCourse
	for _, c := range raw {
		if grp != "" && academic.ParseElectiveGroupLetter(c.ScheduleGroup) != grp {
			continue
		}
		capInfo, hasCap := s.caps[c.EPID]
		if s.openOnly && (!hasCap || capInfo.RemainCapability <= 0) {
			continue
		}
		if s.hideConflict && len(s.conflictsFor(c)) > 0 {
			continue
		}
		if kw != "" {
			hay := strings.ToLower(c.CourseName + " " + c.PCourseID + " " + c.TeacherNames + " " + strings.Join(c.Teachers, " "))
			if !strings.Contains(hay, kw) {
				continue
			}
		}
		out = append(out, c)
	}
	return out
}

func (s *Elective) toAcademic(c campus.ElectiveCourse) academic.ElectiveCourseInput {
	slots := make([]academic.ElectiveSlotInput, 0, len(c.Arrangements))
	for _, a := range c.Arrangements {
		d := academic.ParseElectiveWeekday(a.Weeks)
		sec := academic.ParseElectiveSection(a.SectionName)
		if d > 0 && sec > 0 {
			slots = append(slots, academic.ElectiveSlotInput{
				Day: d, SectionIndex: sec, Weeks: a.HourDist, Room: a.RoomName,
			})
		}
	}
	return academic.ElectiveCourseInput{
		EPID: c.EPID, CourseCode: c.PCourseID, CourseName: c.CourseName,
		Prop: c.Prop, Credit: c.Credit, AreaID: c.AreaID,
		AlreadyTaken: c.AlreadyTaken, Slots: slots,
	}
}

func (s *Elective) conflictsFor(c campus.ElectiveCourse) []academic.ElectiveConflict {
	var cells []academic.ElectiveCourseInput
	for _, st := range s.staged {
		if st.EPID != c.EPID {
			cells = append(cells, s.toAcademic(st))
		}
	}
	var ttCells = s.deps.Service.Snapshot.Timetable(false).Cells
	return academic.DetectElectiveConflicts(s.toAcademic(c), ttCells, cells)
}

func (s *Elective) View() string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	th := s.deps.Themes.Get()
	w := s.Width
	if w <= 0 {
		w = 100
	}
	h := s.Height
	if h <= 0 {
		h = 30
	}

	// 顶部状态带
	stateLine := t("○ 尚未加载选课数据（按 r 刷新）", "○ Course selection data not loaded (press r)")
	level := ""
	if s.loading {
		stateLine = t("⋯ 正在加载选课窗口与数据…", "⋯ Loading selection window and courses…")
	} else if s.overview != nil {
		m := s.overview.Meta
		switch m.State {
		case campus.ElectiveStateOpen:
			level = "ok"
			stateLine = i18n.Textf(locale, "● 开放中 │ %s ~ %s │ 暂存 %d/%d", "● Open │ %s ~ %s │ Staged %d/%d",
				s.overview.Messages.StartTime, s.overview.Messages.EndTime, len(s.staged), maxInt(1, m.BatchMaxNum))
		case campus.ElectiveStateTimeout:
			level = "fail"
			msg := m.Message
			if msg == "" {
				msg = t("选课超时或者达到最大在线人数！", "Selection timed out or reached max online users.")
			}
			stateLine = t("● 选课通道暂不可用：", "● Unavailable: ") + msg + t("（按 r 重走模块入口重试）", " (press r to retry)")
		case campus.ElectiveStateClosed:
			level = "warn"
			msg := m.Message
			if msg == "" {
				msg = t("现在不能选课！", "Selection window is currently closed.")
			}
			stateLine = t("● 未开放：", "● Closed: ") + msg
		case campus.ElectiveStateSessionExpired:
			level = "fail"
			stateLine = t("● 会话失效：请按 9 重新登录", "● Session expired: press 9 to sign in again")
		}
	}

	tabNames := []string{
		t("待选课程", "Available"),
		t("已选课程", "Selected"),
		t("课组与规则", "Groups & Rules"),
		t("全校开课", "Catalog"),
	}
	var tabs []string
	for i, name := range tabNames {
		if electiveTab(i) == s.tab {
			tabs = append(tabs, th.Heading().Render("["+name+"]"))
		} else {
			tabs = append(tabs, th.MutedStyle().Render(" "+name+" "))
		}
	}
	headerLines := []string{stateLine, strings.Join(tabs, " ")}
	if s.banner != "" {
		headerLines = append(headerLines, th.LevelColorStyle("ok").Render(s.banner))
	}
	if s.errText != "" {
		headerLines = append(headerLines, th.LevelColorStyle("fail").Render(t("错误：", "Error: ")+s.errText))
	}
	if s.mode == electiveModeSearch {
		q := s.query
		if s.tab == electiveTabCatalog {
			q = s.catalogQuery
		}
		headerLines = append(headerLines, th.Heading().Render(t("搜索> ", "Search> ")+q+"▌")+t("  (enter确认 esc退出)", "  (Enter confirm, Esc cancel)"))
	}
	headerHeight := len(headerLines) + 2
	headerCard := components.Card{
		Title:    t("选课中心", "Course Selection"),
		Subtitle: "x",
		Body:     strings.Join(headerLines, "\n"),
		Level:    level,
		Width:    w,
		Height:   headerHeight,
	}.Render(th)

	bodyHeight := maxInt(8, h-headerHeight)
	if s.mode == electiveModeSubmit {
		return headerCard + "\n" + s.renderSubmitOverlay(th, w, bodyHeight)
	}
	if s.mode == electiveModeDropConfirm && s.dropTarget != nil {
		body := i18n.Textf(locale, "确定退选「%s」（%s）？\n\n按 y 确认退课，按 n 或 esc 取消。", "Drop \"%s\" (%s)?\n\nPress y to confirm, n or Esc to cancel.", s.dropTarget.CourseName, s.dropTarget.PCourseID)
		return headerCard + "\n" + components.Card{
			Title:   t("确认退课", "Confirm Drop"),
			Body:    body,
			Level:   "warn",
			Focused: true,
			Width:   w,
			Height:  bodyHeight,
		}.Render(th)
	}

	var main string
	switch s.tab {
	case electiveTabAvailable:
		main = s.renderAvailable(th, w, bodyHeight)
	case electiveTabSelected:
		main = s.renderSelected(th, w, bodyHeight)
	case electiveTabStats:
		main = s.renderStats(th, w, bodyHeight)
	case electiveTabCatalog:
		main = s.renderCatalog(th, w, bodyHeight)
	}
	return headerCard + "\n" + main
}

func (s *Elective) renderAvailable(th theme.Theme, w, h int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.overview == nil || s.overview.Meta.State != campus.ElectiveStateOpen {
		return components.Card{
			Title:  t("待选课程", "Available Courses"),
			Body:   th.MutedStyle().Render(t("当前选课未开放或未登录。可按 ] 切至「全校开课」浏览开课目录，或按 r 重新检查窗口。", "Course selection is closed or signed out. Press ] for Catalog, or r to recheck.")),
			Width:  w,
			Height: h,
		}.Render(th)
	}
	grpLabel := electiveGroups[s.groupIdx]
	if grpLabel == "" {
		grpLabel = t("全部", "All")
	}
	list := s.filteredCourses()
	footer := i18n.Textf(locale, "g课组:%s  f余量:%v  c冲突:%v  o已修:%v  space暂存  s提交  /搜索", "g Group:%s  f Open:%v  c NoConf:%v  o Taken:%v  space Stage  s Submit  / Search",
		grpLabel, s.openOnly, s.hideConflict, s.includeTaken)

	if w >= 88 {
		widths := components.ColumnWidths(w-1, []int{6, 5})
		leftCard := s.renderCourseListCard(th, widths[0], h, list, footer)
		var rightCard string
		if s.win.Cursor >= 0 && s.win.Cursor < len(list) {
			rightCard = s.renderCourseDetailAndGrid(th, widths[1], h, list[s.win.Cursor])
		} else {
			rightCard = components.Card{Title: t("详情与冲突预览", "Details & Conflicts"), Body: th.MutedStyle().Render(t("选择左侧课程查看安排与周课表冲突热力图", "Select a course on the left to preview schedule conflicts")), Width: widths[1], Height: h}.Render(th)
		}
		return components.SplitHGap(h, 1,
			components.Part{Width: widths[0], Content: leftCard},
			components.Part{Width: widths[1], Content: rightCard},
		)
	}
	return s.renderCourseListCard(th, w, h, list, footer)
}

func (s *Elective) renderCourseListCard(th theme.Theme, w, h int, list []campus.ElectiveCourse, footer string) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var body string
	if len(list) == 0 {
		body = th.MutedStyle().Render(t("当前筛选条件下没有可选课程。", "No courses match the current filter."))
	} else {
		s.win.Size = maxInt(1, h-3)
		s.win.Clamp(len(list))
		start, end := s.win.Range(len(list))
		lines := make([]string, 0, end-start)
		for i := start; i < end; i++ {
			c := list[i]
			sym := s.symbolFor(c)
			capInfo, hasCap := s.caps[c.EPID]
			capText := t("未排", "TBA")
			if hasCap {
				capText = fmt.Sprintf("%d/%d", capInfo.RemainCapability, capInfo.CourseCapability)
			}
			grp := academic.ParseElectiveGroupLetter(c.ScheduleGroup)
			if grp == "" {
				grp = "-"
			}
			row := fmt.Sprintf("%s %s [%s] %.1f  %-7s  %s", sym, c.CourseName, grp, c.Credit, capText, c.AreaName)
			if i == s.win.Cursor {
				lines = append(lines, th.Heading().Render("▸ "+row))
			} else {
				lines = append(lines, "  "+row)
			}
		}
		body = strings.Join(lines, "\n")
	}
	return components.Card{
		Title:    i18n.Textf(locale, "待选课程 (%d)", "Available (%d)", len(list)),
		Subtitle: t("*暂存 ✓可选 !冲突 ○满 ×修 ·未开", "*Staged ✓Open !Conflict ○Full ×Taken ·Closed"),
		Body:     body,
		Footer:   footer,
		Focused:  true,
		Width:    w,
		Height:   h,
	}.Render(th)
}

func (s *Elective) symbolFor(c campus.ElectiveCourse) string {
	for _, st := range s.staged {
		if st.EPID == c.EPID {
			return "*"
		}
	}
	if c.AlreadyTaken {
		return "×"
	}
	if len(s.conflictsFor(c)) > 0 {
		return "!"
	}
	capInfo, hasCap := s.caps[c.EPID]
	if !hasCap {
		return "·"
	}
	if capInfo.RemainCapability <= 0 {
		return "○"
	}
	return "✓"
}

func (s *Elective) renderCourseDetailAndGrid(th theme.Theme, w, h int, c campus.ElectiveCourse) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var body strings.Builder
	teachers := strings.Join(c.Teachers, ", ")
	if teachers == "" {
		teachers = c.TeacherNames
	}
	fmt.Fprintf(&body, i18n.Text(locale, "课程：%s（%s · 序%s）\n教师：%s │ %.1f学分 │ %s\n", "Course: %s (%s · #%s)\nTeacher: %s │ %.1f cr │ %s\n"),
		c.CourseName, c.PCourseID, c.CSeq, teachers, c.Credit, c.AreaName)
	for _, a := range c.Arrangements {
		fmt.Fprintf(&body, i18n.Text(locale, "安排：%s %s %s %s\n", "Time: %s %s %s %s\n"), a.HourDist, a.Weeks, a.SectionName, a.RoomName)
	}
	conflicts := s.conflictsFor(c)
	if len(conflicts) > 0 {
		for _, cf := range conflicts {
			fmt.Fprintf(&body, i18n.Text(locale, "! 冲突：%s（周%d 第%d大节 · %s）\n", "! Conflict: %s (%s Block %d · %s)\n"), cf.OtherName, i18n.Text(locale, fmt.Sprintf("%d", cf.Day), i18n.WeekdayShort(locale, cf.Day)), cf.SectionIndex, academic.FormatWeekRanges(cf.OverlapWeeks))
		}
	} else {
		body.WriteString(t("✓ 与本地课表无时间冲突\n", "✓ No conflicts with local timetable\n"))
	}

	grid := academic.BuildConflictGrid(s.deps.Service.Snapshot.Timetable(false).Cells, s.toAcademic(c))
	body.WriteString(t("\n      一 二 三 四 五 六 日\n", "\n      M  T  W  T  F  S  S\n"))
	secLabels := []string{"1-2 ", "3-4 ", "5-6 ", "7-8 ", "9-10", "11-2"}
	for r := 0; r < 6; r++ {
		fmt.Fprintf(&body, "%s  ", secLabels[r])
		for d := 0; d < 7; d++ {
			switch grid[r][d] {
			case academic.GridExisting:
				body.WriteString("■  ")
			case academic.GridCandidate:
				body.WriteString("◆  ")
			case academic.GridConflict:
				body.WriteString("✕  ")
			default:
				body.WriteString("·  ")
			}
		}
		body.WriteByte('\n')
	}
	return components.Card{
		Title:    t("详情与冲突预览", "Details & Conflicts"),
		Subtitle: t("■已有 ◆本课 ✕冲突", "■Busy ◆This ✕Conflict"),
		Body:     strings.TrimRight(body.String(), "\n"),
		Width:    w,
		Height:   h,
	}.Render(th)
}

func (s *Elective) renderSelected(th theme.Theme, w, h int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.overview == nil || len(s.overview.Finished.Courses) == 0 {
		return components.Card{
			Title:  t("已选课程", "Selected Courses"),
			Body:   th.MutedStyle().Render(t("当前暂无已选课程记录。", "No selected courses yet.")),
			Width:  w,
			Height: h,
		}.Render(th)
	}
	var lines []string
	for i, c := range s.overview.Finished.Courses {
		status := t("可退(d)", "Drop (d)")
		if !c.CanDrop {
			status = c.DropLockReason
		}
		row := i18n.Textf(locale, "%s · %s · %s学分 · %s", "%s · %s · %s cr · %s", c.CourseName, i18n.CourseAttrLabel(locale, c.CourseProp), c.Credit, status)
		if i == s.win.Cursor {
			lines = append(lines, th.Heading().Render("▸ "+row))
		} else {
			lines = append(lines, "  "+row)
		}
	}
	return components.Card{
		Title:   t("已选课程", "Selected Courses"),
		Body:    strings.Join(lines, "\n"),
		Footer:  t("d 退课（受当前阶段开关控制）", "d Drop (subject to active selection phase)"),
		Focused: true,
		Width:   w,
		Height:  h,
	}.Render(th)
}

func (s *Elective) renderStats(th theme.Theme, w, h int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.overview == nil || len(s.overview.CourseStats) == 0 {
		return components.Card{
			Title:  t("课组与规则", "Groups & Rules"),
			Body:   th.MutedStyle().Render(t("暂无课组修读统计数据。", "No course group statistics available.")),
			Width:  w,
			Height: h,
		}.Render(th)
	}
	var lines []string
	for _, st := range s.overview.CourseStats {
		bar := "··········"
		if st.ReqCredit > 0 {
			ratio := st.PassedCredit / st.ReqCredit
			if ratio > 1 {
				ratio = 1
			}
			filled := int(ratio * 10)
			bar = strings.Repeat("█", filled) + strings.Repeat("░", 10-filled)
		}
		lines = append(lines, i18n.Textf(locale, "%s\n  [%s] 已过 %.1f/%.1f 学分 · %d/%d 门", "%s\n  [%s] %.1f/%.1f cr · %d/%d courses",
			st.CourseGroupName, bar, st.PassedCredit, st.ReqCredit, st.PassedAmount, st.ReqAmount))
	}
	return components.Card{
		Title:  t("通识任选课组统计", "General Elective Group Progress"),
		Body:   strings.Join(lines, "\n"),
		Width:  w,
		Height: h,
	}.Render(th)
}

func (s *Elective) renderCatalog(th theme.Theme, w, h int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var lines []string
	if len(s.catalog.Items) == 0 {
		lines = append(lines, t("按 / 输入课程名或课程号回车查询全校开课（闭窗期亦可用）。", "Press / to search all offered courses (available even when closed)."))
	} else {
		for _, it := range s.catalog.Items {
			lines = append(lines, i18n.Textf(locale, "%s（%s·序%s） %s %s %s/%s", "%s (%s·#%s) %s %s %s/%s",
				it.CourseName, it.CourseCode, it.Seq, it.Department, it.Campus, it.Amount, it.Capacity))
		}
	}
	return components.Card{
		Title:    i18n.Textf(locale, "全校开课 (%d/%d页)", "Course Catalog (%d/%d)", s.catalog.Page, maxInt(1, s.catalog.TotalPages)),
		Body:     strings.Join(lines, "\n"),
		Footer:   t("/ 搜索全校开课  [ / ] 切换标签", "/ Search catalog  [ / ] Switch tab"),
		Focused:  true,
		Width:    w,
		Height:   h,
	}.Render(th)
}

func (s *Elective) renderSubmitOverlay(th theme.Theme, w, h int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var body strings.Builder
	body.WriteString(t("待提交课程：\n", "Courses to submit:\n"))
	for _, c := range s.staged {
		fmt.Fprintf(&body, i18n.Text(locale, "  · %s（%s · %.1f学分）\n", "  · %s (%s · %.1f cr)\n"), c.CourseName, c.PCourseID, c.Credit)
	}
	if s.overview != nil && s.overview.Meta.CaptchaRequired {
		body.WriteString(t("\n验证码（ctrl+n 换图 · ctrl+g 放大 · ctrl+o 系统看图器）：\n", "\nCAPTCHA (ctrl+n refresh · ctrl+g zoom · ctrl+o open):\n"))
		if s.captchaImg != nil {
			lines := renderImage(upscale(s.captchaImg, s.captchaScale), maxInt(20, w-8))
			for _, ln := range lines {
				body.WriteString(ln + "\n")
			}
		} else {
			body.WriteString(t("  正在加载验证码...\n", "  Loading CAPTCHA...\n"))
		}
		fmt.Fprintf(&body, i18n.Text(locale, "\n输入验证码> %s▌  (enter 单次提交 · esc 取消)", "\nCAPTCHA> %s▌  (Enter submit · Esc cancel)"), s.captchaInput)
	} else {
		body.WriteString(t("\n按 enter 单次提交 · esc 取消", "\nPress Enter to submit · Esc to cancel"))
	}
	return components.Card{
		Title:   t("核对并提交选课", "Review & Submit"),
		Body:    body.String(),
		Focused: true,
		Width:   w,
		Height:  h,
	}.Render(th)
}
