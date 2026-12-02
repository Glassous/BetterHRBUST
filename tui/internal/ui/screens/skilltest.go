package screens

import (
	"context"
	"fmt"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type skillPane int

const (
	paneSkillList skillPane = iota
	paneSkillDetail
	skillPaneCount
)

type skillScoresMsg struct {
	scores campus.SkillTestScores
	err    error
}

// SkillTest 是等级考试成绩页（CET-4/6 / 计算机等级考试等，在线拉取）。
type SkillTest struct {
	ui.Base
	deps  ui.Deps
	focus components.Focus
	win   components.Window

	loading bool
	errText string
	data    campus.SkillTestScores

	keys struct {
		Refresh key.Binding
		Up      key.Binding
		Down    key.Binding
		Open    key.Binding
	}
}

// NewSkillTest 构造等级考试成绩页。
func NewSkillTest(deps ui.Deps) ui.Screen {
	s := &SkillTest{deps: deps}
	s.ScreenID = ui.ScreenSkillTest
	s.ScreenTitle = "等级考试"
	s.focus = components.NewFocus(int(skillPaneCount))
	s.keys.Refresh = key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "刷新"))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", "上移"))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", "下移"))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", "详情"))
	return s
}

func (s *SkillTest) Init() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		return nil
	}
	return s.fetch()
}

func (s *SkillTest) fetch() tea.Cmd {
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		s.errText = "需先在登录与同步页（按 9）登录后再查询等级考试成绩"
		return nil
	}
	s.loading = true
	s.errText = ""
	syncSvc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		scores, err := syncSvc.SkillTestScores(ctx)
		return skillScoresMsg{scores: scores, err: err}
	}
}

func (s *SkillTest) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case skillScoresMsg:
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.data = typed.scores
		s.win.Clamp(len(s.data.Rows))
		return s, nil
	case tea.KeyPressMsg:
		switch {
		case key.Matches(typed, s.keys.Refresh):
			return s, s.fetch()
		case key.Matches(typed, s.keys.Open):
			s.focus.Set(int(paneSkillDetail))
			return s, nil
		}
		if s.focus.Is(int(paneSkillList)) {
			switch {
			case key.Matches(typed, s.keys.Up):
				s.win.Move(-1, len(s.data.Rows))
			case key.Matches(typed, s.keys.Down):
				s.win.Move(1, len(s.data.Rows))
			}
		}
	}
	return s, nil
}

func (s *SkillTest) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(skillPaneCount)) % int(skillPaneCount)
	return true
}

func (s *SkillTest) FocusCount() int { return int(skillPaneCount) }

func (s *SkillTest) Keys() []key.Binding {
	return []key.Binding{s.keys.Refresh, s.keys.Open}
}

func (s *SkillTest) View() string {
	th := s.deps.Themes.Get()
	if s.Width < 64 || s.Height < 14 {
		return s.renderList(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{5, 3})
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderList(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: s.renderDetail(th, widths[1], s.Height)},
	)
}

func (s *SkillTest) renderList(th theme.Theme, width, height int) string {
	inner := maxInt(16, width-4)
	var body string
	switch {
	case s.deps.Sync == nil || !s.deps.Sync.Status().HasSession:
		body = th.MutedStyle().Render("等级考试成绩在线查询需要有效教务会话：\n请先按 9 登录教务，登录完成后按 r 刷新。")
	case s.loading:
		body = th.SubtleStyle().Render("正在拉取等级考试成绩…")
	case s.errText != "":
		body = th.LevelColorStyle("fail").Render(s.errText)
	case len(s.data.Rows) == 0:
		body = th.MutedStyle().Render("教务暂无等级考试成绩记录")
	default:
		colCount := minInt(4, len(s.data.Headers))
		if colCount == 0 {
			colCount = minInt(4, len(s.data.Rows[0]))
		}
		cols := make([]components.Column, colCount)
		for i := 0; i < colCount; i++ {
			title := fmt.Sprintf("列%d", i+1)
			if i < len(s.data.Headers) {
				title = s.data.Headers[i]
			}
			cols[i] = components.Column{Title: title, Flex: i == 0}
		}
		s.win.Size = maxInt(1, height-2-3)
		s.win.Clamp(len(s.data.Rows))
		start, end := s.win.Range(len(s.data.Rows))
		rows := make([][]string, 0, end-start)
		for _, r := range s.data.Rows[start:end] {
			row := make([]string, colCount)
			for i := 0; i < colCount; i++ {
				if i < len(r) {
					row[i] = r[i]
				}
			}
			rows = append(rows, row)
		}
		cursor := -1
		if s.focus.Is(int(paneSkillList)) {
			cursor = s.win.Cursor - start
		}
		body = components.NewTable(cols, rows, cursor, th, inner).Render()
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Scores,
		Title:    "等级考试成绩",
		Subtitle: fmt.Sprintf("%d 条", len(s.data.Rows)),
		Body:     body,
		Footer:   "r 刷新在线数据 · enter 查看完整字段",
		Focused:  s.focus.Is(int(paneSkillList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *SkillTest) renderDetail(th theme.Theme, width, height int) string {
	if s.win.Cursor < 0 || s.win.Cursor >= len(s.data.Rows) {
		return components.Card{
			Icon: th.Glyphs.Icons.Scores, Title: "成绩明细",
			Body:    th.SubtleStyle().Render("选择左侧一条成绩记录"),
			Focused: s.focus.Is(int(paneSkillDetail)), Width: width, Height: height,
		}.Render(th)
	}
	inner := maxInt(12, width-4)
	row := s.data.Rows[s.win.Cursor]
	lines := make([]string, 0, len(row))
	for i, val := range row {
		label := fmt.Sprintf("字段%d", i+1)
		if i < len(s.data.Headers) {
			label = s.data.Headers[i]
		}
		lines = append(lines, th.SubtleStyle().Render(components.PadRight(label, 12))+
			th.Body().Render(components.Truncate(orDefault(val, "—"), maxInt(4, inner-13))))
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Scores,
		Title:    "成绩明细",
		Subtitle: fmt.Sprintf("%d / %d", s.win.Cursor+1, len(s.data.Rows)),
		Body:     strings.Join(lines, "\n"),
		Focused:  s.focus.Is(int(paneSkillDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}
