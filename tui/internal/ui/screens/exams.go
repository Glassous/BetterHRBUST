package screens

import (
	"fmt"
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// examsPane 是考试页的面板。
type examsPane int

const (
	paneExamList examsPane = iota
	paneExamDetail
	examsPaneCount
)

// windowCycle 是 `d` 键切换的考试回看窗口。
var windowCycle = []int{7, 14, 30, 90}

// Exams 是考试日程页：列表 + 倒计时详情 + 月度分布。
type Exams struct {
	ui.Base
	deps  ui.Deps
	state components.State
	data  query.ExamsData
	win   components.Window
	focus components.Focus

	all  bool
	days int

	keys struct {
		Toggle key.Binding
		Days   key.Binding
		Export key.Binding
		Up     key.Binding
		Down   key.Binding
		Open   key.Binding
	}
}

func (s *Exams) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("考试日程", "Exams")
	s.keys.Toggle = key.NewBinding(key.WithKeys("a"), key.WithHelp("a", t("全部/近期", "All/Upcoming")))
	s.keys.Days = key.NewBinding(key.WithKeys("d"), key.WithHelp("d", t("时间窗口", "Window")))
	s.keys.Export = key.NewBinding(key.WithKeys("x"), key.WithHelp("x", t("导出ICS", "Export ICS")))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("聚焦详情", "Details")))
}

// NewExams 构造考试页。
func NewExams(deps ui.Deps) ui.Screen {
	screen := &Exams{deps: deps, days: 7}
	screen.ScreenID = ui.ScreenExams
	screen.state = components.State{Loading: true}
	screen.focus = components.NewFocus(int(examsPaneCount))
	screen.applyLocale()
	return screen
}

// Init 加载考试。
func (s *Exams) Init() tea.Cmd { return s.load() }

// load 按当前窗口查询。
func (s *Exams) load() tea.Cmd {
	days := s.days
	options := query.Options{All: s.all, Days: &days}
	return loadCmd(s.deps, ui.ScreenExams, func(service *query.Service) any {
		return service.Exams(options)
	})
}

// Update 处理消息。
func (s *Exams) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case ui.DataMsg:
		if typed.Screen != ui.ScreenExams {
			return s, nil
		}
		s.state.Loading = false
		if typed.Err != nil {
			s.state.Err = typed.Err
			return s, nil
		}
		s.state.Err = nil
		s.data, _ = typed.Data.(query.ExamsData)
		s.state.Empty = len(s.data.Exams) == 0
		s.state.EmptyText = i18n.Text(s.deps.Locale(), "暂无考试安排：可以按 a 查看全部，或到图形界面刷新", "No exams in this window. Press a to view all, or sync to refresh.")
		s.win.Clamp(len(s.data.Exams))
		return s, nil
	case tea.KeyPressMsg:
		switch {
		case key.Matches(typed, s.keys.Toggle):
			s.all = !s.all
			return s, s.load()
		case key.Matches(typed, s.keys.Days):
			s.days = nextWindow(s.days)
			if s.all {
				s.all = false
			}
			return s, s.load()
		case key.Matches(typed, s.keys.Export):
			return s, s.exportICS()
		case key.Matches(typed, s.keys.Open):
			s.focus.Set(int(paneExamDetail))
			return s, nil
		}
		if s.focus.Is(int(paneExamList)) {
			switch {
			case key.Matches(typed, s.keys.Up):
				s.win.Move(-1, len(s.data.Exams))
			case key.Matches(typed, s.keys.Down):
				s.win.Move(1, len(s.data.Exams))
			}
		}
	}
	return s, nil
}

// nextWindow 返回下一个回看窗口。
func nextWindow(current int) int {
	for index, value := range windowCycle {
		if value == current {
			return windowCycle[(index+1)%len(windowCycle)]
		}
	}
	return windowCycle[0]
}

// CycleFocus 实现 ui.Focusable。
func (s *Exams) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(examsPaneCount)) % int(examsPaneCount)
	return true
}

// FocusCount 实现 ui.Focusable。
func (s *Exams) FocusCount() int { return int(examsPaneCount) }

// Keys 返回页面按键。
func (s *Exams) Keys() []key.Binding {
	return []key.Binding{s.keys.Toggle, s.keys.Days, s.keys.Export, s.keys.Open}
}

func (s *Exams) exportICS() tea.Cmd {
	loc := clockLocation(s.deps.Clock)
	events := make([]academic.IcsEvent, 0, len(s.data.Exams))
	for _, item := range s.data.Exams {
		if ev, ok := academic.BuildExamIcsEvent(item.Exam, loc); ok {
			events = append(events, ev)
		}
	}
	if len(events) == 0 {
		return func() tea.Msg {
			return ui.ToastMsg{Text: i18n.Text(s.deps.Locale(), "当前列表没有可导出到日历的考试时间", "No exportable exam times in current list"), Level: "warn"}
		}
	}
	content := academic.BuildIcsCalendar(events, "-//BetterHRBUST//Exams//ZH", clockTimestamp(s.deps.Clock))
	return exportIcsCmd("hrbust-exams.ics", content)
}

// View 渲染考试页。
func (s *Exams) View() string {
	th := s.deps.Themes.Get()
	if content, handled := s.state.Render(th, s.Width, s.Height, i18n.Text(s.deps.Locale(), "正在读取考试安排…", "Loading exams…")); handled {
		return content
	}

	if s.Width < 64 || s.Height < 14 {
		return s.renderList(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{5, 3})
	right := s.renderRight(th, widths[1], s.Height)
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderList(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: right},
	)
}

// renderList 渲染考试列表。
func (s *Exams) renderList(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	innerWidth := maxInt(16, width-4)
	scope := i18n.Textf(locale, "未来 + 过去 %d 天", "±%d days", s.data.Days)
	if s.data.All {
		scope = t("全部考试", "All Exams")
	}
	if len(s.data.Exams) == 0 {
		return components.Card{
			Icon: th.Glyphs.Icons.Exams, Title: t("考试安排", "Exams"), Subtitle: scope,
			Body: th.SubtleStyle().Render(s.state.EmptyText), Width: width, Height: height,
		}.Render(th)
	}

	columns := []components.Column{
		{Title: t("状态", "Status"), Min: 10, Max: 11},
		{Title: t("课程", "Course"), Flex: true},
		{Title: t("时间", "Time"), Max: 17},
		{Title: t("考场", "Room"), Max: 12},
	}
	rows := make([][]string, 0, len(s.data.Exams))
	for _, item := range s.data.Exams {
		rows = append(rows, []string{
			i18n.ExamStatusLabel(locale, item.Status),
			item.Exam.CourseName,
			compactExamTime(item.Exam.Time),
			orDefault(item.Exam.Location, "—"),
		})
	}

	s.win.Size = maxInt(1, height-2-3)
	s.win.Clamp(len(rows))
	start, end := s.win.Range(len(rows))
	cursor := -1
	if s.focus.Is(int(paneExamList)) {
		cursor = s.win.Cursor - start
	}
	table := components.NewTable(columns, rows[start:end], cursor, th, innerWidth)
	body := table.Render()
	if end-start < len(rows) {
		body += "\n" + th.SubtleStyle().Render(fmt.Sprintf("  %d-%d / %d", start+1, end, len(rows)))
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Exams,
		Title:    t("考试安排", "Exams"),
		Subtitle: scope,
		Body:     body,
		Footer:   i18n.Textf(locale, "基准日 %s · 共 %d 场", "Ref %s · %d exams", s.data.Date, len(s.data.Exams)),
		Focused:  s.focus.Is(int(paneExamList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

// compactExamTime 把 `2026-11-10 09:00-11:00` 压成 `11-10 09:00-11:00`。
//
// 列表列宽有限，年份对"近期考试"没有信息量，去掉后完整时间才放得下。
func compactExamTime(raw string) string {
	text := strings.TrimSpace(raw)
	if len(text) > 10 && text[4] == '-' {
		text = text[5:]
	}
	return text
}

// renderRight 渲染右侧：详情 + 学期分布。
func (s *Exams) renderRight(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	detailHeight := minInt(height, 11)
	if detailHeight < 8 {
		detailHeight = minInt(height, 8)
	}
	rest := height - detailHeight - 1
	parts := []components.Part{
		{Width: detailHeight, Content: s.renderDetail(th, width, detailHeight)},
	}
	if rest >= 6 {
		parts = append(parts, components.Part{Width: rest, Content: components.Card{
			Icon:     th.Glyphs.Icons.Trend,
			Title:    t("按周分布", "Weekly Distribution"),
			Subtitle: t("考试密集程度", "Exam density"),
			Body:     s.renderDistribution(th, width-4),
			Width:    width,
			Height:   rest,
		}.Render(th)})
	}
	return components.StackV(width, parts)
}

// renderDetail 渲染选中考试详情。
func (s *Exams) renderDetail(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.win.Cursor >= len(s.data.Exams) {
		return components.Card{
			Icon: th.Glyphs.Icons.Clock, Title: t("考试详情", "Exam Details"),
			Body:    th.SubtleStyle().Render(t("在左侧选择一场考试", "Select an exam on the left")),
			Focused: s.focus.Is(int(paneExamDetail)), Width: width, Height: height,
		}.Render(th)
	}
	item := s.data.Exams[s.win.Cursor]
	inner := maxInt(10, width-4)
	line := func(label, value string) string {
		return th.SubtleStyle().Render(components.PadRight(label, 6)) +
			th.Body().Render(components.Truncate(value, maxInt(4, inner-7)))
	}
	notRec := t("未记录", "Not recorded")
	statusLabel := i18n.ExamStatusLabel(locale, item.Status)

	lines := []string{
		th.Heading().Render(components.Truncate(item.Exam.CourseName, inner)),
		"",
		line(t("状态", "Status"), statusLabel),
		line(t("时间", "Time"), orDefault(item.Exam.Time, notRec)),
		line(t("考场", "Room"), orDefault(item.Exam.Location, notRec)),
		line(t("属性", "Type"), i18n.CourseAttrLabel(locale, orDefault(item.Exam.Property, notRec))),
	}
	level := examLevel(item.Status)
	return components.Card{
		Icon:     th.Glyphs.Icons.Clock,
		Title:    t("考试详情", "Exam Details"),
		Subtitle: statusLabel,
		Body:     strings.Join(lines, "\n"),
		Level:    level,
		Focused:  s.focus.Is(int(paneExamDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderDistribution 按周统计考试数量。
func (s *Exams) renderDistribution(th theme.Theme, width int) string {
	locale := s.deps.Locale()
	type bucket struct {
		label string
		count int
	}
	buckets := make([]bucket, 0, 8)
	seen := map[string]int{}
	for _, item := range s.data.Exams {
		parsed, ok := academic.ParseExamTime(item.Exam.Time)
		if !ok {
			continue
		}
		// 以"周"为单位：取该日期所在教学周，没有校历就按 ISO 周聚。
		label := i18n.Textf(locale, "%d/%02d 周", "%02d-%02d wk", parsed.Date.Month, parsed.Date.Day)
		if index, exists := seen[label]; exists {
			buckets[index].count++
			continue
		}
		seen[label] = len(buckets)
		buckets = append(buckets, bucket{label: label, count: 1})
	}
	if len(buckets) == 0 {
		return th.SubtleStyle().Render(i18n.Text(locale, "考试时间无法解析，无法统计分布", "Exam times cannot be parsed for distribution"))
	}
	items := make([]components.Distribution, 0, len(buckets))
	for _, item := range buckets {
		items = append(items, components.Distribution{Label: item.label, Count: item.count})
	}
	return components.BarChart(th, items, width)
}
