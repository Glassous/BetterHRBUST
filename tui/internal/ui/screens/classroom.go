package screens

import (
	"context"
	"fmt"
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

type classroomPane int

const (
	paneClassroomList classroomPane = iota
	paneClassroomDetail
	classroomPaneCount
)

type classroomOptsMsg struct {
	opts campus.ClassroomQueryOptions
	err  error
}

type classroomBuildingsMsg struct {
	aid       string
	buildings []campus.NamedOption
	err       error
}

type classroomSchedMsg struct {
	buildingID string
	week       int
	sched      campus.ClassroomWeekSchedule
	err        error
}

// Classroom 是空教室与自习室查询页（对齐 Web useClassroomQuery）。
type Classroom struct {
	ui.Base
	deps  ui.Deps
	focus components.Focus
	win   components.Window

	opts        campus.ClassroomQueryOptions
	areaIdx     int
	buildingIdx int
	week        int
	dayFilter   int // 0 = 整周汇总, 1..7 = 单日空闲筛选
	minSpan     int // 2 = 连堂自习, 1 = 任意单节

	loading bool
	errText string

	sched        campus.ClassroomWeekSchedule
	summaries    []academic.ClassroomRoomSummary
	detailOffset int
	detailMax    int
	detailPage   int

	keys struct {
		Area     key.Binding
		Building key.Binding
		PrevWeek key.Binding
		NextWeek key.Binding
		Day      key.Binding
		Span     key.Binding
		Refresh  key.Binding
		Up       key.Binding
		Down     key.Binding
		Open     key.Binding
	}
}

func (s *Classroom) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("空教室", "Available Classrooms")
	s.keys.Area = key.NewBinding(key.WithKeys("a"), key.WithHelp("a", t("校区", "Campus")))
	s.keys.Building = key.NewBinding(key.WithKeys("b"), key.WithHelp("b", t("教学楼", "Building")))
	s.keys.PrevWeek = key.NewBinding(key.WithKeys("["), key.WithHelp("[", t("上周", "Prev wk")))
	s.keys.NextWeek = key.NewBinding(key.WithKeys("]"), key.WithHelp("]", t("下周", "Next wk")))
	s.keys.Day = key.NewBinding(key.WithKeys("d"), key.WithHelp("d", t("整周/按天", "Week/Day")))
	s.keys.Span = key.NewBinding(key.WithKeys("m"), key.WithHelp("m", t("连堂/单节", "Span 2/1")))
	s.keys.Refresh = key.NewBinding(key.WithKeys("r"), key.WithHelp("r", t("刷新", "Refresh")))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("详情", "Details")))
}

// NewClassroom 构造空教室查询页。
func NewClassroom(deps ui.Deps) ui.Screen {
	week := deps.Week
	if week <= 0 {
		week = 1
	}
	s := &Classroom{
		deps:    deps,
		week:    week,
		minSpan: academic.ClassroomMinFreeSpan,
	}
	s.ScreenID = ui.ScreenClassroom
	s.focus = components.NewFocus(int(classroomPaneCount))
	s.applyLocale()
	return s
}

func (s *Classroom) Init() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		return nil
	}
	return s.fetchOptions()
}

func (s *Classroom) fetchOptions() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		s.errText = i18n.Text(s.deps.Locale(), "需先在登录与同步页（按 9）登录后再在线查询空教室", "Sign in on Sign In / Sync (press 9) before querying classrooms")
		return nil
	}
	s.loading = true
	s.errText = ""
	syncSvc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		opts, err := syncSvc.ClassroomQueryOptions(ctx)
		return classroomOptsMsg{opts: opts, err: err}
	}
}

func (s *Classroom) fetchBuildings(aid string) tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		return nil
	}
	s.loading = true
	s.errText = ""
	syncSvc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		opts, err := syncSvc.ClassroomBuildings(ctx, aid)
		return classroomBuildingsMsg{aid: aid, buildings: opts.Buildings, err: err}
	}
}

func (s *Classroom) fetchSchedule() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		s.errText = i18n.Text(s.deps.Locale(), "需先在登录与同步页（按 9）登录后再在线查询空教室", "Sign in on Sign In / Sync (press 9) before querying classrooms")
		return nil
	}
	aid := s.currentAreaID()
	bld := s.currentBuildingID()
	if bld == "" {
		s.loading = false
		return nil
	}
	s.loading = true
	s.errText = ""
	week := s.week
	syncSvc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		sched, err := syncSvc.ClassroomWeekSchedule(ctx, aid, bld, week)
		return classroomSchedMsg{buildingID: bld, week: week, sched: sched, err: err}
	}
}

func (s *Classroom) currentAreaID() string {
	if s.areaIdx >= 0 && s.areaIdx < len(s.opts.Areas) {
		return s.opts.Areas[s.areaIdx].ID
	}
	return "-1"
}

func (s *Classroom) currentAreaName() string {
	if s.areaIdx >= 0 && s.areaIdx < len(s.opts.Areas) {
		return s.opts.Areas[s.areaIdx].Name
	}
	return i18n.Text(s.deps.Locale(), "默认校区", "Default Campus")
}

func (s *Classroom) currentBuildingID() string {
	if s.buildingIdx >= 0 && s.buildingIdx < len(s.opts.Buildings) {
		return s.opts.Buildings[s.buildingIdx].ID
	}
	return ""
}

func (s *Classroom) currentBuildingName() string {
	if s.buildingIdx >= 0 && s.buildingIdx < len(s.opts.Buildings) {
		return s.opts.Buildings[s.buildingIdx].Name
	}
	if s.sched.BuildingName != "" {
		return s.sched.BuildingName
	}
	return i18n.Text(s.deps.Locale(), "未选教学楼", "No Building")
}

func (s *Classroom) recomputeSummaries() {
	s.detailOffset = 0
	opts := academic.ClassroomScheduleOptions{MinSpan: s.minSpan}
	if s.dayFilter > 0 {
		s.summaries = academic.SummarizeDayClassrooms(s.sched.Rooms, s.dayFilter, opts)
	} else {
		s.summaries = academic.SummarizeClassrooms(s.sched.Rooms, opts)
	}
	s.summaries = academic.SortClassroomsByFreeTime(s.summaries)
	s.win.Clamp(len(s.summaries))
}

func (s *Classroom) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case classroomOptsMsg:
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.opts = typed.opts
		s.areaIdx = 0
		s.buildingIdx = 0
		if len(s.opts.Weeks) > 0 && (s.week < s.opts.Weeks[0].ID || s.week > s.opts.Weeks[len(s.opts.Weeks)-1].ID) {
			s.week = s.opts.Weeks[0].ID
		}
		if len(s.opts.Buildings) > 0 {
			return s, s.fetchSchedule()
		}
		if len(s.opts.Areas) > 0 {
			return s, s.fetchBuildings(s.opts.Areas[0].ID)
		}
		return s, nil
	case classroomBuildingsMsg:
		if typed.aid != s.currentAreaID() {
			return s, nil
		}
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.opts.Buildings = typed.buildings
		s.buildingIdx = 0
		return s, s.fetchSchedule()
	case classroomSchedMsg:
		if typed.buildingID != s.currentBuildingID() || typed.week != s.week {
			return s, nil
		}
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.sched = typed.sched
		s.recomputeSummaries()
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

func (s *Classroom) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	switch {
	case key.Matches(msg, s.keys.Refresh):
		if len(s.opts.Areas) == 0 {
			return s, s.fetchOptions()
		}
		return s, s.fetchSchedule()
	case key.Matches(msg, s.keys.Area):
		if len(s.opts.Areas) > 0 {
			s.areaIdx = (s.areaIdx + 1) % len(s.opts.Areas)
			return s, s.fetchBuildings(s.currentAreaID())
		}
		return s, nil
	case key.Matches(msg, s.keys.Building):
		if len(s.opts.Buildings) > 0 {
			s.buildingIdx = (s.buildingIdx + 1) % len(s.opts.Buildings)
			return s, s.fetchSchedule()
		}
		return s, nil
	case key.Matches(msg, s.keys.PrevWeek):
		if s.week > 1 {
			s.week--
			return s, s.fetchSchedule()
		}
		return s, nil
	case key.Matches(msg, s.keys.NextWeek):
		maxW := 26
		if len(s.opts.Weeks) > 0 {
			maxW = s.opts.Weeks[len(s.opts.Weeks)-1].ID
		}
		if s.week < maxW {
			s.week++
			return s, s.fetchSchedule()
		}
		return s, nil
	case key.Matches(msg, s.keys.Day):
		s.dayFilter = (s.dayFilter + 1) % 8
		s.recomputeSummaries()
		return s, nil
	case key.Matches(msg, s.keys.Span):
		if s.minSpan == 2 {
			s.minSpan = 1
		} else {
			s.minSpan = 2
		}
		s.recomputeSummaries()
		return s, nil
	case key.Matches(msg, s.keys.Open):
		s.detailOffset = 0
		s.focus.Set(int(paneClassroomDetail))
		return s, nil
	}

	if s.focus.Is(int(paneClassroomDetail)) {
		switch msg.String() {
		case "down", "j":
			s.detailOffset++
		case "up", "k":
			s.detailOffset--
		case "pgdown", "ctrl+d":
			s.detailOffset += maxInt(1, s.detailPage)
		case "pgup", "ctrl+u":
			s.detailOffset -= maxInt(1, s.detailPage)
		case "home":
			s.detailOffset = 0
		case "end":
			s.detailOffset = s.detailMax
		}
		s.detailOffset = minInt(maxInt(0, s.detailOffset), s.detailMax)
		return s, nil
	}
	if s.focus.Is(int(paneClassroomList)) {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.win.Move(-1, len(s.summaries))
			s.detailOffset = 0
		case key.Matches(msg, s.keys.Down):
			s.win.Move(1, len(s.summaries))
			s.detailOffset = 0
		}
	}
	return s, nil
}

func (s *Classroom) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(classroomPaneCount)) % int(classroomPaneCount)
	return true
}

func (s *Classroom) FocusCount() int { return int(classroomPaneCount) }

func (s *Classroom) Keys() []key.Binding {
	return []key.Binding{s.keys.Area, s.keys.Building, s.keys.PrevWeek, s.keys.NextWeek, s.keys.Day, s.keys.Span, s.keys.Refresh}
}

func (s *Classroom) View() string {
	th := s.deps.Themes.Get()
	if s.Width < 64 || s.Height < 14 {
		if s.focus.Is(int(paneClassroomDetail)) {
			return s.renderDetail(th, s.Width, s.Height)
		}
		return s.renderList(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{5, 4})
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderList(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: s.renderDetail(th, widths[1], s.Height)},
	)
}

func (s *Classroom) renderList(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(16, width-4)
	scope := t("整周汇总", "Full Week")
	if s.dayFilter >= 1 && s.dayFilter <= 7 {
		scope = i18n.WeekdayShort(locale, s.dayFilter)
	}
	sub := i18n.Textf(locale, "第%d周 · %s · >=%d节", "Week %d · %s · >=%dp", s.week, scope, s.minSpan)
	footer := i18n.Textf(locale, "a:%s  b:%s  [/]周次  d:整周/单日  m:连堂", "a:%s  b:%s  [/]Week  d:Day  m:Span",
		s.currentAreaName(), s.currentBuildingName())

	var body string
	switch {
	case s.deps.Sync == nil || !s.deps.Sync.Status().HasSession:
		body = th.MutedStyle().Render(t("空教室查询需要有效教务会话：\n请按 9 前往登录与同步，登录后按 r 加载。", "Available classroom lookup requires an active Academic Portal session:\nPress 9 to sign in, then press r to load."))
	case s.loading:
		body = th.SubtleStyle().Render(t("正在拉取教学楼教室占用矩阵…", "Loading classroom occupancy matrix…"))
	case s.errText != "":
		body = th.LevelColorStyle("fail").Render(s.errText)
	case len(s.summaries) == 0:
		body = th.MutedStyle().Render(t("当前条件未查询到教室记录（可按 a/b 切换校区或教学楼）", "No classrooms found (press a/b to switch campus/building)"))
	default:
		columns := []components.Column{
			{Title: t("教室", "Room"), Min: 8, Max: 14},
			{Title: t("座", "Seats"), Align: components.Right, Min: 3},
			{Title: t("类型", "Type"), Max: 10},
			{Title: t("空闲节次预览", "Free Slots"), Flex: true},
		}
		s.win.Size = maxInt(1, height-2-3)
		s.win.Clamp(len(s.summaries))
		start, end := s.win.Range(len(s.summaries))
		rows := make([][]string, 0, end-start)
		for _, r := range s.summaries[start:end] {
			preview := t("满课", "Full")
			if len(r.FreeSlotLabels) > 0 {
				n := minInt(2, len(r.FreeSlotLabels))
				preview = strings.Join(r.FreeSlotLabels[:n], " / ")
			}
			seats := "—"
			if r.Seats > 0 {
				seats = fmt.Sprintf("%d", r.Seats)
			}
			rows = append(rows, []string{r.Name, seats, orDefault(r.RoomType, "—"), preview})
		}
		cursor := -1
		if s.focus.Is(int(paneClassroomList)) {
			cursor = s.win.Cursor - start
		}
		body = components.NewTable(columns, rows, cursor, th, inner).Render()
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("空教室查询", "Available Classrooms"),
		Subtitle: sub,
		Body:     body,
		Footer:   components.Truncate(footer, inner),
		Focused:  s.focus.Is(int(paneClassroomList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Classroom) renderDetail(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.win.Cursor < 0 || s.win.Cursor >= len(s.summaries) {
		return components.Card{
			Icon: th.Glyphs.Icons.Courses, Title: t("教室详情", "Room Details"),
			Body:    th.SubtleStyle().Render(t("选择左侧教室查看 7×12 节空闲详情", "Select a room on the left for 7×12 availability")),
			Focused: s.focus.Is(int(paneClassroomDetail)), Width: width, Height: height,
		}.Render(th)
	}
	room := s.summaries[s.win.Cursor]
	inner := maxInt(14, width-4)
	lines := []string{
		th.Heading().Render(components.Truncate(room.Name, inner)),
		th.SubtleStyle().Render(i18n.Textf(locale, "座位 %d · 排课 %d · 考场 %d · %s", "Seats %d · Class %d · Exam %d · %s",
			room.Seats, room.ScheduleCapacity, room.ExamCapacity, orDefault(room.RoomType, t("教室", "Classroom")))),
		th.SubtleStyle().Render(i18n.Textf(locale, "本周空闲 %d 小节 · 已占 %d 小节", "Week free: %d periods · Occupied: %d periods", room.FreeSpan, room.OccupiedCount)),
		"",
	}

	for d, segs := range room.Days {
		if d >= 7 {
			break
		}
		var parts []string
		for _, seg := range segs {
			end := seg.Section + seg.Span - 1
			tag := t("空", "Free")
			if seg.State == academic.ClassroomCellOccupied {
				tag = orDefault(seg.Label, t("占", "Busy"))
			}
			parts = append(parts, fmt.Sprintf("%d-%d:%s", seg.Section, end, tag))
		}
		lines = append(lines, th.Body().Render(components.Truncate(i18n.WeekdayShort(locale, d+1)+"  "+strings.Join(parts, " "), inner)))
	}

	if len(room.FreeSlotLabels) > 0 {
		lines = append(lines, "", th.Title().Render(t("可自习空闲时段", "Free Study Slots")))
		joined := strings.Join(room.FreeSlotLabels, " · ")
		lines = append(lines, components.Wrap(joined, inner)...)
	}

	// Card clips its body to the viewport. Keep all wrapped lines reachable by keyboard.
	var rows []string
	for _, line := range lines {
		if line == "" {
			rows = append(rows, "")
			continue
		}
		rows = append(rows, components.Wrap(line, inner)...)
	}
	s.detailPage = maxInt(1, height-3)
	s.detailMax = maxInt(0, len(rows)-s.detailPage)
	s.detailOffset = minInt(maxInt(0, s.detailOffset), s.detailMax)
	end := minInt(len(rows), s.detailOffset+s.detailPage)
	footer := ""
	if s.detailMax > 0 {
		footer = i18n.Textf(locale, "↑↓ 翻看 · %d–%d/%d 行", "↑↓ Scroll · %d–%d/%d lines", s.detailOffset+1, end, len(rows))
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("教室占用详情", "Room Occupancy"),
		Subtitle: fmt.Sprintf("%d / %d", s.win.Cursor+1, len(s.summaries)),
		Body:     strings.Join(rows[s.detailOffset:end], "\n"),
		Footer:   footer,
		Focused:  s.focus.Is(int(paneClassroomDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}
