package screens

import (
	"fmt"
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type processPane int

const (
	paneProcessClasses processPane = iota
	paneProcessStages
	processPaneCount
)

type processLoadedMsg struct {
	data academic.TeachingProcessData
	err  error
}

type processFilteredClass struct {
	Candidate academic.ClassCandidate
}

// Process 是本科教学进程表（离线内嵌快照）展示页：学期切换、班级检索、阶段拆解与本周亮点。
type Process struct {
	ui.Base
	deps  ui.Deps
	focus components.Focus
	win   components.Window

	loading bool
	errText string
	data    academic.TeachingProcessData
	semIdx  int

	filtered      []processFilteredClass
	matched       string
	matchedCampus string
	search        searchBox

	keys struct {
		PrevSem key.Binding
		NextSem key.Binding
		Search  key.Binding
		Up      key.Binding
		Down    key.Binding
		Open    key.Binding
	}
}

func (s *Process) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("教学进程", "Academic Calendar")
	s.keys.PrevSem = key.NewBinding(key.WithKeys("h", "left", "["), key.WithHelp("h/[", t("上学期", "Prev term")))
	s.keys.NextSem = key.NewBinding(key.WithKeys("l", "right", "]"), key.WithHelp("l/]", t("下学期", "Next term")))
	s.keys.Search = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", t("搜班级", "Search class")))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("阶段详情", "Phase details")))
}

// NewProcess 构造教学进程页。
func NewProcess(deps ui.Deps) ui.Screen {
	s := &Process{deps: deps, loading: true}
	s.ScreenID = ui.ScreenProcess
	s.focus = components.NewFocus(int(processPaneCount))
	s.applyLocale()
	return s
}

func (s *Process) Init() tea.Cmd {
	return func() tea.Msg {
		data, err := academic.LoadTeachingProcess()
		return processLoadedMsg{data: data, err: err}
	}
}

func (s *Process) pickInitialSemesterAndClass() {
	if len(s.data.Semesters) == 0 {
		return
	}
	today := s.deps.Clock.Today
	bestIdx := 0 // The public snapshot lists the newest semester first.
	for i, sem := range s.data.Semesters {
		if _, ok := academic.ProcessWeekIndexOn(sem.Weeks, today); ok {
			bestIdx = i
			break
		}
	}
	s.semIdx = bestIdx
	s.applyFilter(true)
}

func (s *Process) currentSemester() (academic.ProcessSemester, bool) {
	if s.semIdx < 0 || s.semIdx >= len(s.data.Semesters) {
		return academic.ProcessSemester{}, false
	}
	return s.data.Semesters[s.semIdx], true
}

func (s *Process) applyFilter(autoSelectProfile bool) {
	sem, ok := s.currentSemester()
	if !ok {
		s.filtered = nil
		return
	}
	candidates := academic.SemesterClassCandidates(sem)
	s.matched, s.matchedCampus = "", ""
	if s.deps.Service != nil && s.deps.Service.Snapshot.CanSuggestProcessClass() {
		prof := s.deps.Service.Snapshot.Profile()
		if match, matched := academic.PickBestClass(&prof, candidates); matched && match.Confident {
			s.matched, s.matchedCampus = match.Name, match.Campus
		}
	}

	kw := strings.ToLower(strings.TrimSpace(s.search.text))
	out := make([]processFilteredClass, 0, len(candidates))
	for _, c := range candidates {
		if kw != "" && !strings.Contains(strings.ToLower(c.Name), kw) && !strings.Contains(strings.ToLower(c.Campus), kw) {
			continue
		}
		out = append(out, processFilteredClass{Candidate: c})
	}
	s.filtered = out
	s.win.Clamp(len(s.filtered))
	if autoSelectProfile && s.matched != "" {
		for i, item := range s.filtered {
			if item.Candidate.Name == s.matched && item.Candidate.Campus == s.matchedCampus {
				s.win.Cursor = i
				break
			}
		}
	}
}

func (s *Process) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case processLoadedMsg:
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.data = typed.data
		s.pickInitialSemesterAndClass()
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

func (s *Process) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if s.search.Active() {
		switch msg.String() {
		case "esc":
			s.search.Clear()
			s.applyFilter(true)
			return s, nil
		case "enter":
			s.search.Close()
			s.applyFilter(false)
			return s, nil
		case "backspace":
			s.search.Backspace()
			s.applyFilter(false)
			return s, nil
		}
		if text := msg.String(); len([]rune(text)) == 1 {
			s.search.Push([]rune(text)[0])
			s.applyFilter(false)
		}
		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.Search):
		s.search.Open(i18n.Text(s.deps.Locale(), "筛选班级/校区", "Filter class/campus"))
		return s, nil
	case key.Matches(msg, s.keys.PrevSem):
		if count := len(s.data.Semesters); count > 0 {
			s.semIdx = (s.semIdx + 1) % count
			s.applyFilter(true)
		}
		return s, nil
	case key.Matches(msg, s.keys.NextSem):
		if count := len(s.data.Semesters); count > 0 {
			s.semIdx = (s.semIdx - 1 + count) % count
			s.applyFilter(true)
		}
		return s, nil
	case key.Matches(msg, s.keys.Open):
		s.focus.Set(int(paneProcessStages))
		return s, nil
	}

	if s.focus.Is(int(paneProcessClasses)) {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.win.Move(-1, len(s.filtered))
		case key.Matches(msg, s.keys.Down):
			s.win.Move(1, len(s.filtered))
		}
	}
	return s, nil
}

func (s *Process) WantsInput() bool             { return s.search.Active() }
func (s *Process) ConsumesKey(name string) bool { return s.search.Active() }
func (s *Process) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(processPaneCount)) % int(processPaneCount)
	return true
}
func (s *Process) FocusCount() int { return int(processPaneCount) }

func (s *Process) Keys() []key.Binding {
	return []key.Binding{s.keys.PrevSem, s.keys.NextSem, s.keys.Search, s.keys.Open}
}

func (s *Process) View() string {
	th := s.deps.Themes.Get()
	if s.Width < 64 || s.Height < 14 {
		return s.renderClasses(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{4, 6})
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderClasses(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: s.renderStages(th, widths[1], s.Height)},
	)
}

func (s *Process) renderClasses(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(16, width-4)
	sem, ok := s.currentSemester()
	sub := t("离线快照", "Offline Snapshot")
	if ok {
		sub = sem.Label
	}
	footer := s.search.Render(th, inner, t("h/l 切学期 · / 搜班级", "h/l Term · / Search class"))

	var body string
	switch {
	case s.loading:
		body = th.SubtleStyle().Render(t("正在加载离线教学进程…", "Loading offline academic calendar…"))
	case s.errText != "":
		body = th.LevelColorStyle("fail").Render(s.errText)
	case len(s.filtered) == 0:
		body = th.MutedStyle().Render(t("无匹配班级", "No matching classes"))
	default:
		cols := []components.Column{
			{Title: t("班级", "Class"), Flex: true},
			{Title: t("校区", "Campus"), Max: 6},
			{Title: t("学时", "Hours"), Align: components.Right, Min: 4},
		}
		s.win.Size = maxInt(1, height-2-3)
		s.win.Clamp(len(s.filtered))
		start, end := s.win.Range(len(s.filtered))
		rows := make([][]string, 0, end-start)
		for _, item := range s.filtered[start:end] {
			name := item.Candidate.Name
			if name == s.matched && item.Candidate.Campus == s.matchedCampus {
				name = "* " + name
			}
			rows = append(rows, []string{name, item.Candidate.Campus, fmt.Sprintf("%d", item.Candidate.Hours)})
		}
		cursor := -1
		if s.focus.Is(int(paneProcessClasses)) {
			cursor = s.win.Cursor - start
		}
		body = components.NewTable(cols, rows, cursor, th, inner).Render()
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Plan,
		Title:    t("教学进程班级", "Calendar Classes"),
		Subtitle: sub,
		Body:     body,
		Footer:   footer,
		Focused:  s.focus.Is(int(paneProcessClasses)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Process) renderStages(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	sem, semOK := s.currentSemester()
	if !semOK || s.win.Cursor < 0 || s.win.Cursor >= len(s.filtered) {
		return components.Card{
			Icon: th.Glyphs.Icons.Plan, Title: t("阶段拆解", "Phase Breakdown"),
			Body:    th.SubtleStyle().Render(t("在左侧选择班级查看教学阶段", "Select a class on the left to view phases")),
			Focused: s.focus.Is(int(paneProcessStages)), Width: width, Height: height,
		}.Render(th)
	}
	cand := s.filtered[s.win.Cursor].Candidate
	inner := maxInt(16, width-4)
	var encoded string
	if cand.PatternIndex >= 0 && cand.PatternIndex < len(s.data.Patterns) {
		encoded = s.data.Patterns[cand.PatternIndex]
	}
	cells := academic.DecodeProcessPattern(encoded)
	segments := academic.BuildProcessSegments(cells)
	progress := academic.ProcessTermOn(sem.Weeks, s.deps.Clock.Today)
	currentWeek := progress.Week
	insights := academic.AnalyzeProcessStageInsights(segments, currentWeek, len(sem.Weeks))

	lines := []string{
		th.Heading().Render(components.Truncate(i18n.Textf(locale, "%s (%s · 周学时 %d)", "%s (%s · %d hrs/wk)", cand.Name, cand.Campus, cand.Hours), inner)),
	}
	if currentWeek == 0 {
		lines = append(lines, th.SubtleStyle().Render(components.Truncate(progress.Label(), inner)))
	}
	if currentWeek > 0 && insights.Current != nil {
		lines = append(lines, th.Body().Render(components.Truncate(i18n.Textf(locale, "当前第%d周：%s（剩余 %d 周）", "Week %d: %s (%d wk left)",
			currentWeek, insights.Current.Label, insights.CurrentRemaining), inner)))
	}
	if currentWeek > 0 && insights.Next != nil {
		lines = append(lines, th.SubtleStyle().Render(components.Truncate(i18n.Textf(locale, "下一阶段：%s（%d 周后开始）", "Next: %s (starts in %d wk)",
			insights.Next.Label, insights.NextIn), inner)))
	}
	if currentWeek > 0 && insights.Vacation != nil {
		lines = append(lines, th.SubtleStyle().Render(components.Truncate(i18n.Textf(locale, "距离放假：%d 周（%s）", "Vacation in: %d wk (%s)",
			insights.VacationIn, academic.FormatProcessWeekRange(*insights.Vacation)), inner)))
	}

	// 周次图标时间条（ASCII 安全：过滤宽装饰符）
	strip := make([]string, 0, len(cells))
	for i, c := range cells {
		sym := strings.TrimSpace(c)
		if sym == "" {
			sym = "."
		}
		if th.Tier == theme.TierASCII {
			sym = sanitizeASCIIProcessGlyph(sym)
		}
		strip = append(strip, fmt.Sprintf("%02d:%s", i+1, sym))
	}
	lines = append(lines, "", th.Title().Render(t("周次符号序列", "Weekly Symbol Strip")))
	lines = append(lines, components.Wrap(strings.Join(strip, " "), inner)...)

	lines = append(lines, "", th.Title().Render(t("阶段安排明细", "Phase Schedule")))
	for _, seg := range segments {
		if seg.Group == "idle" {
			continue
		}
		status := academic.ProcessStageStatus(seg, currentWeek)
		note := ""
		if seg.Note != "" {
			note = " [" + seg.Note + "]"
		}
		row := i18n.Textf(locale, "%-14s %-12s %4g周%s (%s)", "%-14s %-12s %4gwk%s (%s)",
			academic.FormatProcessWeekRange(seg), seg.Label, seg.WeekCount, note, status)
		lines = append(lines, th.Body().Render(components.Truncate(row, inner)))
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Plan,
		Title:    t("教学阶段拆解", "Academic Phase Breakdown"),
		Subtitle: i18n.Textf(locale, "共 %d 周", "%d Weeks", len(sem.Weeks)),
		Body:     strings.Join(lines, "\n"),
		Focused:  s.focus.Is(int(paneProcessStages)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func sanitizeASCIIProcessGlyph(sym string) string {
	r := strings.NewReplacer(
		"─", "-", "╭", "+", "│", "|", "▸", ">", "▎", "|",
		"█", "#", "░", ".", "›", ">", "✓", "v", "✗", "x",
	)
	return r.Replace(sym)
}
