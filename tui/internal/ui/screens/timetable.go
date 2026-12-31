package screens

import (
	"fmt"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// timetablePane 是课表页的面板。
type timetablePane int

const (
	paneGrid timetablePane = iota
	paneDetail
	timetablePaneCount
)

// Timetable 是课程表页：左侧周网格 + 右侧详情。
//
// 方向键在网格里移动光标，tab 在"网格 / 详情"之间换焦点——
// 与前端表格里 tab 跳出单元格、方向键在表内移动是同一套模型。
type legacyTimetableRow struct{ Key, ID, Description string }
type legacyTimetableResult struct{ err error }
type timetablePayload struct {
	Legacy  []legacyTimetableRow
	Scope   string
	Data    query.TimetableData
	Advance query.ScheduleAdvanceStatus
	Courses []model.CurrentCourse
}

type Timetable struct {
	ui.Base
	deps    ui.Deps
	state   components.State
	data    query.TimetableData
	adv     query.ScheduleAdvanceStatus
	courses []model.CurrentCourse
	focus   components.Focus

	week                   int
	autoInitialized        bool
	base                   bool
	dayView                bool
	hideWeekend            bool
	showUn                 bool
	cursorDay              int
	cursorSlot             int
	legacy                 []legacyTimetableRow
	legacyScope            string
	legacyOpen, legacyBusy bool
	legacyCursor           int
	legacyMessage          string

	keys struct {
		Legacy      key.Binding
		PrevWeek    key.Binding
		NextWeek    key.Binding
		ThisWeek    key.Binding
		Base        key.Binding
		DayView     key.Binding
		HideWeekend key.Binding
		Unarr       key.Binding
		Export      key.Binding
		Open        key.Binding
		Left        key.Binding
		Right       key.Binding
		Up          key.Binding
		Down        key.Binding
		Next        key.Binding
		Prev        key.Binding
	}
}

func (s *Timetable) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("课程表", "Timetable")
	s.keys.Legacy = key.NewBinding(key.WithKeys("e"), key.WithHelp("e", t("旧版课程", "Legacy")))
	s.keys.PrevWeek = key.NewBinding(key.WithKeys("h", "["), key.WithHelp("h/[", t("上周", "Prev wk")))
	s.keys.NextWeek = key.NewBinding(key.WithKeys("l", "]"), key.WithHelp("l/]", t("下周", "Next wk")))
	s.keys.ThisWeek = key.NewBinding(key.WithKeys("t"), key.WithHelp("t", t("本周", "Today")))
	s.keys.Base = key.NewBinding(key.WithKeys("b"), key.WithHelp("b", t("大/小节", "Block/Period")))
	s.keys.DayView = key.NewBinding(key.WithKeys("d"), key.WithHelp("d", t("周/日视图", "Week/Day")))
	s.keys.HideWeekend = key.NewBinding(key.WithKeys("w"), key.WithHelp("w", t("隐周末", "Weekend")))
	s.keys.Unarr = key.NewBinding(key.WithKeys("u"), key.WithHelp("u", t("未安排", "Unscheduled")))
	s.keys.Export = key.NewBinding(key.WithKeys("x"), key.WithHelp("x", t("导出ICS", "Export ICS")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("聚焦详情", "Details")))
	s.keys.Next = key.NewBinding(key.WithKeys("tab"), key.WithHelp("tab", t("切换面板", "Next pane")))
	s.keys.Prev = key.NewBinding(key.WithKeys("shift+tab"), key.WithHelp("shift+tab", t("上一面板", "Prev pane")))
}

// NewTimetable 构造课表页。
func NewTimetable(deps ui.Deps) ui.Screen {
	screen := &Timetable{deps: deps, cursorDay: 1, cursorSlot: 1, showUn: true, hideWeekend: false}
	screen.ScreenID = ui.ScreenTimetable
	screen.state = components.State{Loading: true}
	screen.focus = components.NewFocus(int(timetablePaneCount))
	screen.keys.Left = key.NewBinding(key.WithKeys("left"))
	screen.keys.Right = key.NewBinding(key.WithKeys("right"))
	screen.keys.Up = key.NewBinding(key.WithKeys("up", "k"))
	screen.keys.Down = key.NewBinding(key.WithKeys("down", "j"))
	screen.applyLocale()
	return screen
}

// Init 加载课表。
func (s *Timetable) Init() tea.Cmd { return s.load() }

// load 按当前周次与视图查询。
func (s *Timetable) load() tea.Cmd {
	options := query.Options{Base: s.base}
	if s.week > 0 {
		week := s.week
		options.Week = &week
	}
	autoInit := !s.autoInitialized
	dayView := s.dayView
	return loadCmd(s.deps, ui.ScreenTimetable, func(service *query.Service) any {
		adv := service.ScheduleAdvance(service.Clock.Today, service.Clock.MinuteOfDay)
		if autoInit && options.Week == nil {
			if !dayView && adv.WeekFinished && adv.HasNextWeek {
				week := adv.NextWeek
				options.Week = &week
			} else if dayView && adv.TodayFinished && adv.HasNextDayWeek {
				week := adv.NextDayWeek
				options.Week = &week
			}
		}
		legacy := []legacyTimetableRow{}
		snap := service.Snapshot
		scope := snap.VerifiedStudyScopeAt(model.CampusDateString(time.Now()))
		if snap.LegacyOverrideOwnerMatches(scope) {
			for _, r := range snap.RawCustomCourses() {
				if r.AcademicScope == "" {
					legacy = append(legacy, legacyTimetableRow{model.KeyTimetableCustom, r.ID, fmt.Sprintf("手动课程 · %s · 第%d周", r.CourseName, r.Week)})
				}
			}
			for _, r := range snap.RawReschedules() {
				if r.AcademicScope == "" {
					legacy = append(legacy, legacyTimetableRow{model.KeyTimetableReschedules, r.ID, fmt.Sprintf("调课 · %s · 第%d周", r.SourceMatch.CourseName, r.Week)})
				}
			}
			for _, r := range snap.RawCancelledCourses() {
				if r.AcademicScope == "" {
					legacy = append(legacy, legacyTimetableRow{model.KeyTimetableCancelled, r.ID, fmt.Sprintf("停课 · %s · 第%d周", r.SourceMatch.CourseName, r.Week)})
				}
			}
		}
		return timetablePayload{
			Legacy: legacy, Scope: scope,
			Data:    service.Timetable(options),
			Advance: adv,
			Courses: snap.CurrentCourses(),
		}
	})
}

// Update 处理消息。
func (s *Timetable) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case ui.DataMsg:
		if typed.Screen != ui.ScreenTimetable {
			return s, nil
		}
		s.state.Loading = false
		if typed.Err != nil {
			s.state.Err = typed.Err
			return s, nil
		}
		s.state.Err = nil
		hadData := len(s.data.Days) > 0
		switch payload := typed.Data.(type) {
		case timetablePayload:
			s.legacy, s.legacyScope = payload.Legacy, payload.Scope
			if len(s.legacy) == 0 {
				s.legacyOpen = false
			} else {
				s.legacyCursor = minInt(s.legacyCursor, len(s.legacy)-1)
			}
			s.data = payload.Data
			s.adv = payload.Advance
			s.courses = payload.Courses
		case query.TimetableData:
			s.data = payload
		}
		s.week = s.data.Week
		if !s.autoInitialized {
			s.autoInitialized = true
			if s.dayView && s.adv.TodayFinished && s.adv.HasNextDayWeek && s.week == s.adv.NextDayWeek {
				s.cursorDay = s.adv.NextDay.Weekday()
			}
		}
		// 首次加载或当前格变成空时，自动落到第一门课上。
		if !hadData || s.cellAt(s.cursorDay, s.cursorSlot) == nil {
			s.focusFirstCourse()
		}
		s.clampCursor()
		return s, nil
	case legacyTimetableResult:
		s.legacyBusy = false
		if typed.err != nil {
			s.legacyMessage = typed.err.Error()
			return s, nil
		}
		s.legacyMessage = i18n.Text(s.deps.Locale(), "已恢复到本学期", "Restored to current term")
		if s.deps.Reload != nil {
			s.deps = s.deps.Reload(s.deps)
		}
		return s, s.load()
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

// handleKey 处理页面按键。
func (s *Timetable) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if s.legacyOpen {
		if s.legacyBusy {
			return s, nil
		}
		switch {
		case key.Matches(msg, s.keys.Legacy) || msg.String() == "esc":
			s.legacyOpen = false
		case key.Matches(msg, s.keys.Up):
			s.legacyCursor = maxInt(0, s.legacyCursor-1)
		case key.Matches(msg, s.keys.Down):
			s.legacyCursor = minInt(len(s.legacy)-1, s.legacyCursor+1)
		case key.Matches(msg, s.keys.Open):
			if s.legacyScope == "" {
				s.legacyMessage = i18n.Text(s.deps.Locale(), "请先刷新完整课表，确认学期", "Sync full timetable first to confirm term")
				return s, nil
			}
			if s.legacyCursor < 0 || s.legacyCursor >= len(s.legacy) {
				return s, nil
			}
			row, scope, dir := s.legacy[s.legacyCursor], s.legacyScope, s.deps.Service.Snapshot.Dir
			s.legacyBusy = true
			return s, func() tea.Msg {
				_, err := store.NewWriter(dir).AdoptLegacyOverride(row.Key, row.ID, scope)
				return legacyTimetableResult{err}
			}
		}
		return s, nil
	}
	if len(s.legacy) > 0 && key.Matches(msg, s.keys.Legacy) {
		s.legacyOpen = true
		s.legacyMessage = ""
		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.PrevWeek):
		return s.changeWeek(-1)
	case key.Matches(msg, s.keys.NextWeek):
		return s.changeWeek(1)
	case key.Matches(msg, s.keys.ThisWeek):
		if s.data.CurrentWeek > 0 && s.week != s.data.CurrentWeek {
			s.week = s.data.CurrentWeek
			return s, s.load()
		}
		return s, nil
	case key.Matches(msg, s.keys.Base):
		s.base = !s.base
		s.cursorSlot = 1
		return s, s.load()
	case key.Matches(msg, s.keys.DayView):
		s.dayView = !s.dayView
		return s, nil
	case key.Matches(msg, s.keys.HideWeekend):
		s.hideWeekend = !s.hideWeekend
		s.clampCursor()
		return s, nil
	case key.Matches(msg, s.keys.Unarr):
		s.showUn = !s.showUn
		return s, nil
	case key.Matches(msg, s.keys.Export):
		return s, s.exportICS()
	case key.Matches(msg, s.keys.Open):
		s.focus.Set(int(paneDetail))
		return s, nil
	}

	// 方向键只在网格面板聚焦时移动光标；焦点在详情面板时不抢键。
	if s.focus.Is(int(paneGrid)) {
		switch {
		case key.Matches(msg, s.keys.Left):
			s.cursorDay--
			s.clampCursor()
		case key.Matches(msg, s.keys.Right):
			s.cursorDay++
			s.clampCursor()
		case key.Matches(msg, s.keys.Up):
			s.cursorSlot--
			s.clampCursor()
		case key.Matches(msg, s.keys.Down):
			s.cursorSlot++
			s.clampCursor()
		}
	}
	return s, nil
}

// changeWeek 切换教学周并重新加载。
func (s *Timetable) changeWeek(delta int) (ui.Screen, tea.Cmd) {
	total := s.data.TeachingWeeks
	if total <= 0 {
		total = 26
	}
	next := s.week + delta
	if next < 1 {
		next = 1
	}
	if next > total {
		next = total
	}
	if next == s.week {
		return s, nil
	}
	s.week = next
	return s, s.load()
}

// clampCursor 约束光标位置。
func (s *Timetable) clampCursor() {
	if s.cursorDay < 1 {
		s.cursorDay = 1
	}
	maxDay := s.visibleDayCount()
	if s.cursorDay > maxDay {
		s.cursorDay = maxDay
	}
	slots := s.slotCount()
	if s.cursorSlot < 1 {
		s.cursorSlot = 1
	}
	if s.cursorSlot > slots {
		s.cursorSlot = slots
	}
}

// focusFirstCourse 把光标移到本周第一门有课的格子。
//
// 打开课表时默认停在"周一第 1 节"通常是个空格子，右侧详情跟着一片空白，
// 看起来像页面坏了。直接落在第一门课上，一进来就有内容。
func (s *Timetable) focusFirstCourse() {
	for _, block := range s.data.Days {
		if len(block.Courses) == 0 {
			continue
		}
		s.cursorDay = block.Day
		s.cursorSlot = block.Courses[0].SectionIndex
		return
	}
}

// slotCount 返回当前视图的节次数。
func (s *Timetable) slotCount() int {
	if s.base {
		return 12
	}
	return 6
}

// CycleFocus 实现 ui.Focusable。
func (s *Timetable) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(timetablePaneCount)) % int(timetablePaneCount)
	return true
}

// FocusCount 实现 ui.Focusable。
func (s *Timetable) FocusCount() int { return int(timetablePaneCount) }

// Keys 返回页面按键。
func (s *Timetable) Keys() []key.Binding {
	keys := []key.Binding{
		s.keys.PrevWeek, s.keys.NextWeek, s.keys.ThisWeek,
		s.keys.Base, s.keys.DayView, s.keys.HideWeekend, s.keys.Unarr, s.keys.Export, s.keys.Open,
	}
	if len(s.legacy) > 0 {
		keys = append(keys, s.keys.Legacy)
	}
	return keys
}

func (s *Timetable) exportICS() tea.Cmd {
	var cells []model.TimetableCell
	for _, block := range s.data.Days {
		cells = append(cells, block.Courses...)
	}
	if len(cells) == 0 {
		return func() tea.Msg {
			return ui.ToastMsg{Text: i18n.Text(s.deps.Locale(), "本周课表暂无课程可导出", "No classes this week to export"), Level: "warn"}
		}
	}
	today := s.deps.Clock.Today
	if today.Year <= 0 {
		today = academic.Date{Year: 2026, Month: 9, Day: 1}
	}
	events := academic.BuildTimetableIcsEvents(
		cells, s.data.CurrentWeek, s.week, s.base, today, clockLocation(s.deps.Clock),
	)
	if len(events) == 0 {
		return func() tea.Msg {
			return ui.ToastMsg{Text: i18n.Textf(s.deps.Locale(), "未匹配到第 %d 周对应校历日期，无法导出 ICS", "No calendar dates matched for Week %d", s.week), Level: "warn"}
		}
	}
	content := academic.BuildIcsCalendar(events, "-//BetterHRBUST//Timetable//ZH", clockTimestamp(s.deps.Clock))
	return exportIcsCmd(fmt.Sprintf("hrbust-week%d.ics", s.week), content)
}

// View 渲染课表。
func (s *Timetable) View() string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	th := s.deps.Themes.Get()
	if s.legacyOpen {
		lines := []string{t("旧记录没有学期信息。选择后按 Enter 恢复到本学期，e/Esc 返回。", "Legacy entries lack term info. Press Enter to restore to current term, e/Esc to go back.")}
		if s.legacyScope == "" {
			lines = append(lines, t("请先刷新完整课表。", "Sync full timetable first."))
		}
		if s.legacyMessage != "" {
			lines = append(lines, s.legacyMessage)
		}
		size := maxInt(1, s.Height-7-len(lines))
		start := maxInt(0, s.legacyCursor-size+1)
		end := minInt(len(s.legacy), start+size)
		for i := start; i < end; i++ {
			r := s.legacy[i]
			line := "  " + r.Description
			if i == s.legacyCursor {
				line = "> " + r.Description
			}
			lines = append(lines, line)
		}
		return components.Card{Title: t("旧版本的本地课程", "Legacy Local Overrides"), Body: strings.Join(lines, "\n"), Width: s.Width, Height: s.Height, Subtitle: fmt.Sprintf("%d / %d", s.legacyCursor+1, len(s.legacy))}.Render(th)
	}
	if content, handled := s.state.Render(th, s.Width, s.Height, t("正在读取课表…", "Loading timetable…")); handled {
		return content
	}
	if s.Width < 56 || s.Height < 12 {
		return components.Card{
			Icon: th.Glyphs.Icons.Timetable, Title: t("课程表", "Timetable"),
			Body:  s.renderGridBody(th, maxInt(20, s.Width-4), maxInt(4, s.Height-2)),
			Width: s.Width, Height: s.Height,
		}.Render(th)
	}

	widths := components.ColumnWidths(s.Width-1, []int{7, 3})

	// 统计卡按内容高度放底部，网格吃掉剩余高度：网格是这一页的主角，
	// 多出来的行用"节间留白"摊开，比在底部留一大块空白自然得多。
	statsHeight := minInt(s.Height, 3+len(s.data.Days))
	if statsHeight < 5 {
		statsHeight = minInt(s.Height, 5)
	}
	gridHeight := s.Height
	stackStats := s.Height-statsHeight-1 >= 10
	if stackStats {
		gridHeight = s.Height - statsHeight - 1
	}

	title := labelWeekLocale(locale, s.week, s.data.CurrentWeek)
	if s.adv.SemesterCoursesFinished && !s.data.Holiday {
		title += t(" · 本学期已结课 [假期快乐]", " · Term Ended [Break]")
	} else if !s.dayView && s.adv.WeekFinished && s.adv.HasNextWeek && s.week == s.adv.NextWeek {
		title += t(" · 本周已结束 [下周]", " · Week Ended [Next]")
	} else if s.dayView && s.adv.TodayFinished && s.adv.HasNextDayWeek && s.week == s.adv.NextDayWeek && s.cursorDay == s.adv.NextDay.Weekday() {
		title += t(" · 今日已结束 [明日]", " · Today Ended [Tomorrow]")
	}

	gridCard := components.Card{
		Icon:     th.Glyphs.Icons.Timetable,
		Title:    title,
		Subtitle: s.gridSubtitle(),
		Body:     s.renderGridBody(th, widths[0]-4, gridHeight-2),
		Focused:  s.focus.Is(int(paneGrid)),
		Width:    widths[0],
		Height:   gridHeight,
	}.Render(th)

	left := gridCard
	if stackStats {
		stats := components.Card{
			Icon: th.Glyphs.Icons.Spark, Title: t("本周统计", "Week Summary"),
			Body:  s.renderWeekStats(th, widths[0]-4),
			Width: widths[0], Height: statsHeight,
		}.Render(th)
		left = components.StackV(widths[0], []components.Part{
			{Width: gridHeight, Content: gridCard},
			{Width: statsHeight, Content: stats},
		})
	}

	right := s.renderSide(th, widths[1])
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: left},
		components.Part{Width: widths[1], Content: right},
	)
}

// linesPerSlot 返回每节占用的行数。
func (s *Timetable) linesPerSlot(width int) int {
	if width < 60 {
		return 1
	}
	return 2
}

// renderWeekStats 渲染本周统计：每天门数与总门数。
func (s *Timetable) renderWeekStats(th theme.Theme, width int) string {
	locale := s.deps.Locale()
	counts := make([]components.Distribution, 0, 7)
	total := 0
	for _, block := range s.data.Days {
		count := len(block.Courses)
		total += count
		counts = append(counts, components.Distribution{
			Label: i18n.WeekdayShortFromZh(locale, block.Weekday), Count: count, Level: "",
		})
	}
	header := th.MutedStyle().Render(i18n.Textf(locale, "共 %d 门课 · 每天分布", "%d classes · Daily distribution", total))
	chart := components.BarChart(th, counts, width)
	if chart == "" {
		return header
	}
	return header + "\n" + chart
}

// gridSubtitle 返回网格卡副标题。
func (s *Timetable) gridSubtitle() string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	mode := t("大节", "Blocks")
	if s.base {
		mode = t("小节", "Periods")
	}
	if s.data.Holiday {
		return mode + t(" · 假期", " · Break")
	}
	return i18n.Textf(locale, "%s · 共 %d 周", "%s · %d Weeks", mode, s.data.TeachingWeeks)
}

// labelWeekLocale 返回本地化周次标签。
func labelWeekLocale(locale string, week, current int) string {
	switch {
	case week <= 0:
		return i18n.WeekLabel(locale, 1)
	case week == current:
		return i18n.WeekLabel(locale, week) + i18n.Text(locale, " · 本周", " · Current")
	default:
		return i18n.WeekLabel(locale, week)
	}
}

// labelWeek 返回周次标签。
func labelWeek(week, current int) string {
	return labelWeekLocale(i18n.ZhCN, week, current)
}

// renderSide 渲染右侧列：课程详情 + 当日课程 + 未安排时间。
//
// 右侧从"一张大卡"改成"三张按内容高度的卡"：网格里课程名会被截断，
// 这里的当日列表给全名，正好补上网格的短板，也把竖向空间用满。
func (s *Timetable) renderSide(th theme.Theme, width int) string {
	detailHeight := minInt(s.Height, 11)
	if detailHeight < 8 {
		detailHeight = minInt(s.Height, 8)
	}
	remaining := s.Height - detailHeight - 1

	parts := []components.Part{
		{Width: detailHeight, Content: s.renderDetailCard(th, width, detailHeight)},
	}

	unarrangedHeight := 0
	if s.showUn && len(s.data.Unarranged) > 0 {
		want := len(s.data.Unarranged) + 2
		if want > 6 {
			want = 6
		}
		if remaining-want-1 >= 5 {
			unarrangedHeight = want
		}
	}

	dayHeight := remaining - unarrangedHeight
	if unarrangedHeight > 0 {
		dayHeight--
	}
	if dayHeight >= 4 {
		parts = append(parts, components.Part{Width: dayHeight, Content: s.renderDayCard(th, width, dayHeight)})
	}
	if unarrangedHeight > 0 {
		locale := s.deps.Locale()
		parts = append(parts, components.Part{
			Width: unarrangedHeight,
			Content: components.Card{
				Icon: th.Glyphs.Icons.Courses, Title: i18n.Text(locale, "未安排时间", "Unscheduled"),
				Subtitle: i18n.Textf(locale, "%d 门", "%d", len(s.data.Unarranged)),
				Body:     s.renderUnarrangedBody(th, width-4),
				Width:    width, Height: unarrangedHeight,
			}.Render(th),
		})
	}
	return components.StackV(width, parts)
}

// renderDayCard 渲染选中那天的完整时间轴。
//
// 列出全部节次（没课的显示"空闲"），而不是只列有课的几门：
// 时间轴的用途正是让人一眼看出"哪几节空着"，这比看网格空格更直观。
func (s *Timetable) renderDayCard(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var block query.DayBlock
	if s.cursorDay-1 < len(s.data.Days) {
		block = s.data.Days[s.cursorDay-1]
	}

	bySection := map[int]model.TimetableCell{}
	for _, cell := range block.Courses {
		bySection[cell.SectionIndex] = cell
	}

	slots := s.slotCount()
	// 高度够就每节两行（课程 + 地点），不够就压成一行。
	linesPerSlot := 2
	if slots*3 > height-2 {
		linesPerSlot = 1
	}
	lines := make([]string, 0, slots*linesPerSlot)
	for slot := 1; slot <= slots; slot++ {
		start := academic.CombineSlotStartTime(slot)
		if start == "" {
			start = fmt.Sprintf("%d", slot)
		}
		cell, ok := bySection[slot]
		label := th.SubtleStyle().Render(components.PadRight(start, 6))
		if !ok {
			lines = append(lines, label+" "+th.SubtleStyle().Render(t("空闲", "Free")))
			for extra := 1; extra < linesPerSlot; extra++ {
				lines = append(lines, "")
			}
			continue
		}
		style := th.Body()
		if slot == s.cursorSlot {
			style = th.SelectedRow()
		}
		lines = append(lines, label+" "+style.Render(
			components.Truncate(cell.CourseName, maxInt(4, width-13))))
		if linesPerSlot > 1 {
			lines = append(lines, "       "+th.SubtleStyle().Render(
				components.Truncate(orDefault(cell.Location, cell.HoursType), maxInt(4, width-11))))
		}
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Calendar,
		Title:    i18n.WeekdayShort(locale, s.cursorDay) + t(" 时间轴", " Timeline"),
		Subtitle: i18n.Textf(locale, "%d 门课", "%d classes", len(block.Courses)),
		Body:     strings.Join(lines, "\n"),
		Focused:  s.focus.Is(int(paneDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Timetable) renderFullDayTimeline(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	var block query.DayBlock
	if s.cursorDay-1 >= 0 && s.cursorDay-1 < len(s.data.Days) {
		block = s.data.Days[s.cursorDay-1]
	}
	header := i18n.Textf(locale, "%s %s（共 %d 门课 · ←/→ 切换星期 · d 返回周网格）", "%s %s (%d classes · ←/→ Day · d Week grid)",
		i18n.WeekdayShort(locale, s.cursorDay), block.Date, len(block.Courses))
	lines := []string{th.Heading().Render(components.Truncate(header, width)), ""}

	bySection := map[int][]model.TimetableCell{}
	for _, cell := range block.Courses {
		bySection[cell.SectionIndex] = append(bySection[cell.SectionIndex], cell)
	}

	slots := s.slotCount()
	for slot := 1; slot <= slots; slot++ {
		timeRange := academic.CombineSlotTime(slot)
		if s.base && slot-1 < len(academic.BaseSlots) {
			timeRange = academic.BaseSlots[slot-1]
		}
		slotLabel := i18n.Textf(locale, "第%2d大节 %-13s", "B%02d %-13s", slot, timeRange)
		if s.base {
			slotLabel = i18n.Textf(locale, "第%2d小节 %-13s", "P%02d %-13s", slot, timeRange)
		}
		cells := bySection[slot]
		if len(cells) == 0 {
			lines = append(lines, th.SubtleStyle().Render(slotLabel+t(" · 空闲", " · Free")))
			continue
		}
		for _, cell := range cells {
			style := th.Body()
			if slot == s.cursorSlot {
				style = th.SelectedRow()
			}
			extra := strings.TrimSpace(cell.Location + " " + cell.Teacher)
			if extra != "" {
				extra = " · " + extra
			}
			lines = append(lines, style.Render(components.Truncate(slotLabel+" "+cell.CourseName+extra, width)))
		}
	}
	if len(lines) > height {
		lines = lines[:height]
	}
	return strings.Join(lines, "\n")
}

// renderDetailCard 渲染当前格详情。
func (s *Timetable) renderDetailCard(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	cell := s.cellAt(s.cursorDay, s.cursorSlot)
	title := t("课程详情", "Class Details")
	subtitle := i18n.WeekdayShort(locale, s.cursorDay)
	body := ""
	if cell == nil {
		body = th.SubtleStyle().Render(i18n.Textf(locale,
			"%s 第 %d 节没有课程", "%s slot %d has no class", i18n.WeekdayShort(locale, s.cursorDay), s.cursorSlot))
	} else {
		subtitle = cell.CourseName
		inner := maxInt(8, width-4)
		line := func(label, value string) string {
			return th.SubtleStyle().Render(components.PadRight(label, 6)) +
				th.Body().Render(components.Truncate(value, maxInt(4, inner-7)))
		}
		notRec := t("未记录", "Not recorded")
		lines := []string{
			th.Heading().Render(components.Truncate(cell.CourseName, inner)),
			"",
			line(t("时间", "Time"), i18n.WeekdayShort(locale, s.cursorDay)+" "+slotLabelLocale(locale, cell, s.base)),
			line(t("地点", "Room"), orDefault(cell.Location, notRec)),
			line(t("教师", "Teacher"), orDefault(cell.Teacher, notRec)),
			line(t("周次", "Weeks"), orDefault(cell.Weeks, t("全学期", "Full term"))),
			line(t("学时", "Type"), orDefault(cell.HoursType, notRec)),
		}
		if examWay := lookupCourseExamWay(s.courses, cell); examWay != "" {
			lines = append(lines, line(t("考核", "Exam"), examWay))
		}
		if cell.CourseSeq != "" {
			lines = append(lines, line(t("课序", "Seq"), cell.CourseSeq))
		}
		body = strings.Join(lines, "\n")
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Clock,
		Title:    title,
		Subtitle: subtitle,
		Body:     body,
		Focused:  s.focus.Is(int(paneDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func lookupCourseExamWay(courses []model.CurrentCourse, cell *model.TimetableCell) string {
	if len(courses) == 0 || cell == nil {
		return ""
	}
	name := strings.TrimSpace(cell.CourseName)
	seq := strings.TrimSpace(cell.CourseSeq)
	id := strings.TrimSpace(cell.CourseID)

	byKey := map[string]bool{}
	byID := map[string]bool{}
	byName := map[string]bool{}
	for _, c := range courses {
		way := strings.TrimSpace(c.ExamWay)
		if way == "" {
			continue
		}
		cn := strings.TrimSpace(c.CourseName)
		cs := strings.TrimSpace(c.CourseSeq)
		cid := strings.TrimSpace(c.CourseID)
		if cn == name && cs == seq {
			byKey[way] = true
		}
		if id != "" && cid == id {
			byID[way] = true
		}
		if cn == name {
			byName[way] = true
		}
	}
	if len(byKey) == 1 {
		for k := range byKey {
			return k
		}
	}
	if len(byID) == 1 {
		for k := range byID {
			return k
		}
	}
	if seq == "" && len(byName) == 1 {
		for k := range byName {
			return k
		}
	}
	return ""
}

// renderUnarrangedBody 渲染未安排课程清单。
func (s *Timetable) renderUnarrangedBody(th theme.Theme, width int) string {
	lines := make([]string, 0, len(s.data.Unarranged))
	for _, course := range s.data.Unarranged {
		lines = append(lines, components.RenderListRow(th, components.ListRow{
			Text:   course.CourseName,
			Detail: orDefault(course.Teacher, course.Location),
			Meta:   orDefault(course.Weeks, "—"),
		}, width))
	}
	return strings.Join(lines, "\n")
}

func (s *Timetable) weekendEmpty() bool {
	if len(s.data.Days) < 7 {
		return false
	}
	return len(s.data.Days[5].Courses) == 0 && len(s.data.Days[6].Courses) == 0
}

func (s *Timetable) visibleDayCount() int {
	if !s.dayView && s.hideWeekend && s.weekendEmpty() {
		return 5
	}
	return 7
}

// renderGridBody 渲染周网格主体（或日视图时间轴，不含卡片边框）。
func (s *Timetable) renderGridBody(th theme.Theme, width, height int) string {
	if s.dayView {
		return s.renderFullDayTimeline(th, width, height)
	}
	slots := s.slotCount()
	linesPerSlot := s.linesPerSlot(width)
	dayCount := s.visibleDayCount()

	gutterWidth := 9
	if width < 70 {
		gutterWidth = 7
	}
	dayWidth := (width - 1 - dayCount - gutterWidth) / dayCount
	if dayWidth < 4 {
		dayWidth = 4
	}

	gutter := make([]string, 0, slots*linesPerSlot+1)
	gutter = append(gutter, th.SubtleStyle().Render(components.PadRight(i18n.Text(s.deps.Locale(), "节次", "Slot"), gutterWidth)))
	for slot := 1; slot <= slots; slot++ {
		label := academic.CombineSlotStartTime(slot)
		if label == "" {
			label = fmt.Sprintf("%d", slot)
		}
		gutter = append(gutter, th.MutedStyle().Render(components.PadRight(label, gutterWidth)))
		for extra := 1; extra < linesPerSlot; extra++ {
			gutter = append(gutter, "")
		}
	}

	columns := make([][]string, 0, dayCount+1)
	widths := make([]int, 0, dayCount+1)
	columns = append(columns, gutter)
	widths = append(widths, gutterWidth)
	for day := 1; day <= dayCount; day++ {
		columns = append(columns, s.renderDayColumn(th, day, slots, linesPerSlot, dayWidth))
		widths = append(widths, dayWidth)
	}

	// 节间留白：把多余行数摊到各节之间，既填满高度又让网格透气。
	spacing := 0
	if perSlot := linesPerSlot + 1; perSlot > 0 {
		available := height - 1 - slots*linesPerSlot
		if available > 0 {
			spacing = available / slots
			if spacing > 2 {
				spacing = 2
			}
		}
	}
	if spacing > 0 {
		columns = insertSpacing(columns, slots, linesPerSlot, spacing)
		gutter = insertSpacing([][]string{gutter}, slots, linesPerSlot, spacing)[0]
	}

	rows := len(gutter)
	out := make([]string, 0, rows)
	for row := 0; row < rows && row < height; row++ {
		cells := make([]string, 0, len(columns))
		for index, column := range columns {
			text := ""
			if row < len(column) {
				text = column[row]
			}
			cells = append(cells, components.PadRight(
				components.Truncate(text, widths[index]), widths[index]))
		}
		out = append(out, strings.Join(cells, " "))
	}
	return strings.Join(out, "\n")
}

// insertSpacing 在每节之后插入若干空行。
//
// `columns` 的第一列是节次栏，各列的节边界一致，因此可以按同样规则插入。
func insertSpacing(columns [][]string, slots, linesPerSlot, spacing int) [][]string {
	out := make([][]string, len(columns))
	for index, column := range columns {
		if len(column) == 0 {
			out[index] = column
			continue
		}
		built := make([]string, 0, len(column)+slots*spacing)
		built = append(built, column[0]) // 表头
		cursor := 1
		for slot := 0; slot < slots; slot++ {
			for line := 0; line < linesPerSlot && cursor < len(column); line++ {
				built = append(built, column[cursor])
				cursor++
			}
			for blank := 0; blank < spacing; blank++ {
				built = append(built, "")
			}
		}
		for ; cursor < len(column); cursor++ {
			built = append(built, column[cursor])
		}
		out[index] = built
	}
	return out
}

// renderDayColumn 渲染某一天的所有节次。
func (s *Timetable) renderDayColumn(th theme.Theme, day, slots, linesPerSlot, width int) []string {
	locale := s.deps.Locale()
	header := i18n.WeekdayShort(locale, day)
	if day-1 < len(s.data.Days) && s.data.Days[day-1].Date != "" {
		date := s.data.Days[day-1].Date
		// 列宽够就写「周一 11/09」，不够就用「一 11/09」，
		// 再不够只留日号——总之不能把日期截成 "11.."。
		switch {
		case width >= 10:
			header = header + " " + date
		case width >= 7:
			if i18n.IsEn(locale) {
				header = header + " " + date
			} else {
				header = strings.TrimSuffix(header, "周") + " " + date
			}
		default:
			header = date
		}
	}
	out := make([]string, 0, slots*linesPerSlot+1)
	if day == s.cursorDay && s.focus.Is(int(paneGrid)) {
		out = append(out, th.Title().Render(components.PadRight(components.Truncate(header, width), width)))
	} else if day == s.cursorDay {
		out = append(out, th.Body().Render(components.PadRight(components.Truncate(header, width), width)))
	} else {
		out = append(out, th.MutedStyle().Render(components.PadRight(components.Truncate(header, width), width)))
	}

	for slot := 1; slot <= slots; slot++ {
		focused := day == s.cursorDay && slot == s.cursorSlot && s.focus.Is(int(paneGrid))
		cell := s.cellAt(day, slot)
		if cell == nil {
			out = append(out, components.PadRight("", width))
			for extra := 1; extra < linesPerSlot; extra++ {
				out = append(out, "")
			}
			continue
		}
		name := components.Truncate(cell.CourseName, maxInt(1, width-1))
		style := th.Body()
		if focused {
			style = th.SelectedRow()
			name = th.Glyphs.Selected + " " + components.Truncate(cell.CourseName, maxInt(1, width-2))
		}
		out = append(out, style.Render(components.PadRight(name, width)))
		if linesPerSlot > 1 {
			place := cell.Location
			if place == "" {
				place = cell.HoursType
			}
			out = append(out, th.SubtleStyle().Render(
				components.PadRight(components.Truncate(place, width), width)))
		}
	}
	return out
}

// cellAt 查找某天某节的课程。
func (s *Timetable) cellAt(day, slot int) *model.TimetableCell {
	if day-1 >= len(s.data.Days) {
		return nil
	}
	block := s.data.Days[day-1]
	for index := range block.Courses {
		if block.Courses[index].SectionIndex == slot {
			return &block.Courses[index]
		}
	}
	return nil
}

// slotLabelLocale 返回本地化节次描述。
func slotLabelLocale(locale string, cell *model.TimetableCell, base bool) string {
	if base {
		return i18n.Textf(locale, "第 %d 节", "Period %d", cell.SectionIndex)
	}
	if text := academic.CombineSlotTime(cell.SectionIndex); text != "" {
		return i18n.Textf(locale, "第 %d 大节 %s", "Block %d %s", cell.SectionIndex, text)
	}
	return orDefault(cell.SectionLabel, i18n.Textf(locale, "第 %d 节", "Period %d", cell.SectionIndex))
}

// slotLabel 返回节次描述。
func slotLabel(cell *model.TimetableCell, base bool) string {
	return slotLabelLocale(i18n.ZhCN, cell, base)
}
