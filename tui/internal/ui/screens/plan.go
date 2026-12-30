package screens

import (
	"fmt"
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// planPane 是培养方案页的面板。
type planPane int

const (
	paneGroups planPane = iota
	paneGroupDetail
	planPaneCount
)

// Plan 是培养方案页：左侧课组进度条 + 右侧课组明细。
type Plan struct {
	ui.Base
	deps  ui.Deps
	state components.State
	data  query.PlanData
	win   components.Window
	focus components.Focus

	keys struct {
		Up     key.Binding
		Down   key.Binding
		Open   key.Binding
		Filter key.Binding
	}
	filtering bool
	filter    string
}

func (s *Plan) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("培养方案", "Curriculum")
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上一个课组", "Prev group")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下一个课组", "Next group")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("聚焦明细", "Details")))
	s.keys.Filter = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", t("搜课组、课名或课号", "Filter group/course")))
}

// NewPlan 构造培养方案页。
func NewPlan(deps ui.Deps) ui.Screen {
	screen := &Plan{deps: deps}
	screen.ScreenID = ui.ScreenPlan
	screen.state = components.State{Loading: true}
	screen.focus = components.NewFocus(int(planPaneCount))
	screen.applyLocale()
	return screen
}

// Init 加载培养方案。
func (s *Plan) Init() tea.Cmd { return s.load() }

// load 查询培养方案。
func (s *Plan) load() tea.Cmd {
	options := query.Options{Group: strings.TrimSpace(s.filter)}
	return loadCmd(s.deps, ui.ScreenPlan, func(service *query.Service) any {
		return service.Plan(options)
	})
}

// Update 处理消息。
func (s *Plan) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case ui.DataMsg:
		if typed.Screen != ui.ScreenPlan {
			return s, nil
		}
		s.state.Loading = false
		if typed.Err != nil {
			s.state.Err = typed.Err
			return s, nil
		}
		s.state.Err = nil
		s.data, _ = typed.Data.(query.PlanData)
		s.data.Groups = s.data.CourseGroups()
		s.state.Empty = len(s.data.Groups) == 0
		s.state.EmptyText = i18n.Text(s.deps.Locale(), "培养方案为空：请在图形界面刷新一次", "Curriculum is empty. Sync once to load.")
		if s.data.Filter != "" {
			s.state.EmptyText = i18n.Text(s.deps.Locale(), "没有匹配的课组或课程 · / 重新搜索，Esc 清除", "No matching groups or courses · / Search, Esc Clear")
		}
		s.win.Clamp(len(s.data.Groups))
		return s, nil
	case tea.PasteMsg:
		if s.filtering {
			s.filter += strings.Join(strings.Fields(typed.Content), " ")
		}
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

// HandleEsc is called by the application before its history back action.
func (s *Plan) HandleEsc() (bool, tea.Cmd) {
	if s.filtering || s.filter != "" {
		s.filtering = false
		s.filter = ""
		s.focus.Set(int(paneGroups))
		return true, s.load()
	}
	if s.focus.Is(int(paneGroupDetail)) {
		s.focus.Set(int(paneGroups))
		return true, nil
	}
	return false, nil
}

// handleKey 处理页面按键。
func (s *Plan) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if msg.String() == "esc" {
		_, cmd := s.HandleEsc()
		return s, cmd
	}
	if s.filtering {
		switch msg.String() {
		case "enter":
			s.filtering = false
			return s, s.load()
		case "backspace":
			runes := []rune(s.filter)
			if len(runes) > 0 {
				s.filter = string(runes[:len(runes)-1])
			}
			return s, nil
		}
		if text := msg.String(); len([]rune(text)) == 1 {
			s.filter += text
		}
		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.Filter):
		s.filtering = true
		return s, nil
	case key.Matches(msg, s.keys.Open):
		s.focus.Set(int(paneGroupDetail))
		return s, nil
	}
	if s.focus.Is(int(paneGroups)) {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.win.Move(-1, len(s.data.Groups))
		case key.Matches(msg, s.keys.Down):
			s.win.Move(1, len(s.data.Groups))
		}
	}
	return s, nil
}

// WantsInput 在筛选时接管键盘。
func (s *Plan) WantsInput() bool { return s.filtering }

// CycleFocus 实现 ui.Focusable。
func (s *Plan) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(planPaneCount)) % int(planPaneCount)
	return true
}

// FocusCount 实现 ui.Focusable。
func (s *Plan) FocusCount() int { return int(planPaneCount) }

// Keys 返回页面按键。
func (s *Plan) Keys() []key.Binding {
	return []key.Binding{s.keys.Up, s.keys.Down, s.keys.Open, s.keys.Filter}
}

// View 渲染培养方案。
func (s *Plan) View() string {
	th := s.deps.Themes.Get()
	if content, handled := s.state.Render(th, s.Width, s.Height, i18n.Text(s.deps.Locale(), "正在读取培养方案…", "Loading curriculum…")); handled && !s.filtering {
		return content
	}

	stripHeight := 5
	if s.Height < 24 {
		stripHeight = 4
	}
	strip := s.renderStrip(th, s.Width, stripHeight)

	bodyHeight := s.Height - stripHeight - 1
	if bodyHeight < 4 {
		bodyHeight = 4
	}
	if s.Width < 64 {
		if s.focus.Is(int(paneGroupDetail)) && len(s.data.Groups) > 0 && !s.filtering {
			return strings.Join([]string{strip, s.renderGroupDetail(th, s.Width, bodyHeight)}, "\n")
		}
		return strings.Join([]string{strip, s.renderGroups(th, s.Width, bodyHeight)}, "\n")
	}

	widths := components.ColumnWidths(s.Width-1, []int{5, 4})
	body := components.SplitHGap(bodyHeight, 1,
		components.Part{Width: widths[0], Content: s.renderGroups(th, widths[0], bodyHeight)},
		components.Part{Width: widths[1], Content: s.renderGroupDetail(th, widths[1], bodyHeight)},
	)
	return strings.Join([]string{strip, body}, "\n")
}

// renderStrip 渲染总进度带。
func (s *Plan) renderStrip(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	progress := s.data.Progress
	inner := maxInt(20, width-4)

	columns := components.ColumnWidths(inner, []int{1, 1, 1, 1})
	cellHeight := 2
	if height >= 5 {
		cellHeight = 3
	}
	cell := func(label, value, detail, level string) string {
		return components.RenderMiniStat(th, components.MiniStat{
			Label: label, Value: value, Detail: detail, Level: level,
		}, columns[0], cellHeight)
	}

	body := components.SplitH(cellHeight,
		components.Part{Width: columns[0], Content: cell(t("已获学分", "Earned Credits"),
			academic.FormatCredits(progress.EarnedTotal), t("按要求口径归集", "By requirement"), "")},
		components.Part{Width: columns[1], Content: cell(t("要求学分", "Required Credits"),
			academic.FormatCredits(progress.RequiredTotal), t("读取方案真实值", "From curriculum"), "")},
		components.Part{Width: columns[2], Content: cell(t("完成度", "Completion"),
			fmt.Sprintf("%d%%", progress.CompletionPercent), t("已获 / 要求", "Earned / Req"),
			okIf(progress.CompletionPercent >= 100))},
		components.Part{Width: columns[3], Content: cell(t("课组数", "Course Groups"),
			i18n.Textf(locale, "%d 组", "%d groups", len(s.data.Groups)), t("已归集", "Grouped"), "")},
	)
	if height >= 5 {
		body += "\n" + th.SubtleStyle().Render(t("总进度 ", "Overall ")) +
			components.Meter(th, float64(progress.CompletionPercent)/100, maxInt(6, inner-8))
	}

	subtitle := t("全部课组", "All Groups")
	if s.filter != "" {
		subtitle = t("筛选：", "Filter: ") + s.filter
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Plan,
		Title:    t("学分进度", "Credit Progress"),
		Subtitle: subtitle,
		Body:     body,
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderGroups 渲染课组列表。
func (s *Plan) renderGroups(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(16, width-4)
	if len(s.data.Groups) == 0 {
		footer := ""
		if s.filtering {
			footer = "/ " + s.filter + th.Glyphs.Cursor
		}
		return components.Card{
			Icon: th.Glyphs.Icons.Plan, Title: t("课组", "Groups"),
			Body: th.SubtleStyle().Render(s.state.EmptyText), Footer: footer, Width: width, Height: height,
		}.Render(th)
	}

	s.win.Size = maxInt(1, height-2)
	s.win.Clamp(len(s.data.Groups))
	start, end := s.win.Range(len(s.data.Groups))

	lines := make([]string, 0, end-start)
	for index := start; index < end; index++ {
		group := s.data.Groups[index]
		selected := index == s.win.Cursor && s.focus.Is(int(paneGroups))
		lines = append(lines, s.renderGroupRow(th, group, inner, selected))
	}
	body := strings.Join(lines, "\n")
	if end-start < len(s.data.Groups) {
		body += "\n" + th.SubtleStyle().Render(fmt.Sprintf("  %d-%d / %d",
			start+1, end, len(s.data.Groups)))
	}

	footer := t("要求学分读取方案原始数值", "Required credits read directly from curriculum")
	if s.filtering {
		footer = "/ " + s.filter + th.Glyphs.Cursor
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Plan,
		Title:    t("课组完成度", "Group Progress"),
		Subtitle: i18n.Textf(locale, "%d 组", "%d groups", len(s.data.Groups)),
		Body:     body,
		Footer:   footer,
		Focused:  s.focus.Is(int(paneGroups)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderGroupRow 渲染单个课组（两行：进度条 + 门数说明）。
func (s *Plan) renderGroupRow(th theme.Theme, group model.PlanGroup, width int, selected bool) string {
	marker := "  "
	style := th.Body()
	if selected {
		marker = th.Glyphs.Selected + " "
		style = th.SelectedRow()
	}
	row, ok := s.data.GroupGaps[academic.PlanGroupKey(group)]
	note := i18n.Text(s.deps.Locale(), "暂无已公布成绩可核对", "No published grades to check yet")
	if ok {
		note = row.Label()
	}
	line1 := marker + style.Render(components.Truncate(group.Name, width-4))
	if ok && row.CreditGap != nil && group.RequiredCredits > 0 && width >= 38 {
		required := group.RequiredCredits
		earned := max(0, min(required, required-*row.CreditGap))
		barWidth := minInt(12, maxInt(6, width/4))
		nameWidth := maxInt(8, width-barWidth-18)
		name := components.PadRight(components.Truncate(group.Name, nameWidth), nameWidth)
		credits := academic.FormatCredits(earned) + "/" + academic.FormatCredits(required)
		line1 = marker + style.Render(name) + " " +
			components.Meter(th, earned/required, barWidth) + " " +
			th.Title().Render(components.PadLeft(credits, 11))
	}
	line2 := "    " + th.SubtleStyle().Render(components.Truncate(note, width-4))

	return line1 + "\n" + line2
}

// renderGroupDetail 渲染选中课组的候选课程。
func (s *Plan) renderGroupDetail(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.win.Cursor < 0 || s.win.Cursor >= len(s.data.Groups) {
		return components.Card{
			Icon: th.Glyphs.Icons.Courses, Title: t("课组明细", "Group Details"),
			Body:    th.SubtleStyle().Render(t("在左侧选择一个课组", "Select a course group on the left")),
			Focused: s.focus.Is(int(paneGroupDetail)), Width: width, Height: height,
		}.Render(th)
	}
	group := s.data.Groups[s.win.Cursor]
	inner := maxInt(10, width-4)

	header := []string{
		th.Heading().Render(components.Truncate(group.Name, inner)),
		th.SubtleStyle().Render(components.Truncate(i18n.CourseAttrLabel(locale, orDefault(group.Property, t("未分类", "Uncategorized")))+" · "+academic.PlanGroupRequirementLabel(group), inner)),
		"",
	}

	if row, ok := s.data.GroupGaps[academic.PlanGroupKey(group)]; ok {
		header = append(header, components.Wrap(row.Label(), inner)...)
	}
	if len(group.Courses) == 0 {
		header = append(header, th.SubtleStyle().Render(t("该课组没有候选课程明细", "No candidate courses in this group")))
		return components.Card{
			Icon: th.Glyphs.Icons.Courses, Title: t("课组明细", "Group Details"),
			Subtitle: group.Name, Body: strings.Join(header, "\n"),
			Focused: s.focus.Is(int(paneGroupDetail)), Width: width, Height: height,
		}.Render(th)
	}

	budget := maxInt(1, height-2-len(header))
	lines := header
	for index, course := range group.Courses {
		if index >= budget {
			lines = append(lines, th.SubtleStyle().Render(i18n.Textf(locale,
				"…… 另有 %d 门候选课程", "… %d more courses", len(group.Courses)-budget)))
			break
		}
		lines = append(lines, th.MutedStyle().Render(components.PadRight(course.Code, 10))+
			" "+th.Body().Render(components.Truncate(course.Name, maxInt(4, inner-22)))+
			th.SubtleStyle().Render("  "+academic.FormatCredits(course.Credit)+t(" 学分", " cr")))
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("课组明细", "Group Details"),
		Subtitle: i18n.Textf(locale, "%d 门候选", "%d candidates", len(group.Courses)),
		Body:     strings.Join(lines, "\n"),
		Focused:  s.focus.Is(int(paneGroupDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}
