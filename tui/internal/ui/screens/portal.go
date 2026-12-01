package screens

import (
	"context"
	"fmt"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"charm.land/lipgloss/v2"

	"github.com/Glassous/BetterHRBUST/tui/internal/campus"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
)

type portalListMsg struct {
	colIdx int
	page   int
	items  []campus.PortalArticleItem
	err    error
}

type portalArticleMsg struct {
	detail campus.PortalArticleDetail
	err    error
}

// Portal 是教务处门户页（免登录浏览公告/新闻/成果/双创与全文阅读）。
type Portal struct {
	ui.Base
	deps ui.Deps

	colIdx   int
	page     int
	items    []campus.PortalArticleItem
	cursor   int
	loading  bool
	listErr  string

	articleLoading bool
	articleErr     string
	article        *campus.PortalArticleDetail
	articleOffset  int

	focus components.Focus

	keys struct {
		PrevCol  key.Binding
		NextCol  key.Binding
		PrevPage key.Binding
		NextPage key.Binding
		Refresh  key.Binding
		Open     key.Binding
		Up       key.Binding
		Down     key.Binding
	}
}

// NewPortal 构造教务处门户页。
func NewPortal(deps ui.Deps) ui.Screen {
	s := &Portal{deps: deps, page: 1}
	s.ScreenID = ui.ScreenPortal
	s.ScreenTitle = "教务门户"
	s.focus = components.NewFocus(2)
	s.keys.PrevCol = key.NewBinding(key.WithKeys("h", "left"), key.WithHelp("←/h", "上个栏目"))
	s.keys.NextCol = key.NewBinding(key.WithKeys("l", "right"), key.WithHelp("→/l", "下个栏目"))
	s.keys.PrevPage = key.NewBinding(key.WithKeys("["), key.WithHelp("[", "上页"))
	s.keys.NextPage = key.NewBinding(key.WithKeys("]"), key.WithHelp("]", "下页"))
	s.keys.Refresh = key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "刷新"))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", "阅读全文"))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"))
	return s
}

func (s *Portal) Init() tea.Cmd {
	return s.fetchList()
}

func (s *Portal) fetchList() tea.Cmd {
	s.loading = true
	s.listErr = ""
	colIdx := s.colIdx
	page := s.page
	base := s.deps.Config.EffectiveAcademicBase()
	colID := campus.PortalColumns[colIdx].ID
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		items, err := campus.FetchPortalColumn(ctx, base, colID, page)
		return portalListMsg{colIdx: colIdx, page: page, items: items, err: err}
	}
}

func (s *Portal) fetchArticle(articleID string) tea.Cmd {
	s.articleLoading = true
	s.articleErr = ""
	s.articleOffset = 0
	base := s.deps.Config.EffectiveAcademicBase()
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		detail, err := campus.FetchPortalArticle(ctx, base, articleID)
		return portalArticleMsg{detail: detail, err: err}
	}
}

func (s *Portal) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case portalListMsg:
		if typed.colIdx != s.colIdx || typed.page != s.page {
			return s, nil
		}
		s.loading = false
		if typed.err != nil {
			s.listErr = typed.err.Error()
			return s, nil
		}
		s.items = typed.items
		s.cursor = 0
		if len(s.items) > 0 {
			return s, s.fetchArticle(s.items[0].ID)
		}
		return s, nil
	case portalArticleMsg:
		s.articleLoading = false
		if typed.err != nil {
			s.articleErr = typed.err.Error()
			return s, nil
		}
		d := typed.detail
		s.article = &d
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

func (s *Portal) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	switch {
	case key.Matches(msg, s.keys.PrevCol):
		s.colIdx = (s.colIdx - 1 + len(campus.PortalColumns)) % len(campus.PortalColumns)
		s.page = 1
		return s, s.fetchList()
	case key.Matches(msg, s.keys.NextCol):
		s.colIdx = (s.colIdx + 1) % len(campus.PortalColumns)
		s.page = 1
		return s, s.fetchList()
	case key.Matches(msg, s.keys.PrevPage):
		if s.page > 1 {
			s.page--
			return s, s.fetchList()
		}
		return s, nil
	case key.Matches(msg, s.keys.NextPage):
		s.page++
		return s, s.fetchList()
	case key.Matches(msg, s.keys.Refresh):
		return s, s.fetchList()
	case key.Matches(msg, s.keys.Open):
		if s.cursor >= 0 && s.cursor < len(s.items) {
			return s, s.fetchArticle(s.items[s.cursor].ID)
		}
		return s, nil
	case key.Matches(msg, s.keys.Up):
		if s.focus.Is(0) {
			if s.cursor > 0 {
				s.cursor--
			}
		} else if s.articleOffset > 0 {
			s.articleOffset--
		}
		return s, nil
	case key.Matches(msg, s.keys.Down):
		if s.focus.Is(0) {
			if s.cursor < len(s.items)-1 {
				s.cursor++
			}
		} else {
			s.articleOffset++
		}
		return s, nil
	}
	return s, nil
}

func (s *Portal) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + 2) % 2
	return true
}

func (s *Portal) FocusCount() int { return 2 }

func (s *Portal) Keys() []key.Binding {
	return []key.Binding{s.keys.PrevCol, s.keys.NextCol, s.keys.PrevPage, s.keys.NextPage, s.keys.Refresh, s.keys.Open}
}

func (s *Portal) View() string {
	th := s.deps.Themes.Get()
	widths := components.ColumnWidths(s.Width-1, []int{5, 5})

	colTabs := make([]string, 0, len(campus.PortalColumns))
	for i, c := range campus.PortalColumns {
		if i == s.colIdx {
			colTabs = append(colTabs, th.SelectedRow().Render("["+c.Title+"]"))
		} else {
			colTabs = append(colTabs, th.SubtleStyle().Render(c.Title))
		}
	}

	listLines := []string{strings.Join(colTabs, "  "), ""}
	if s.loading {
		listLines = append(listLines, th.SubtleStyle().Render("正在加载教务处门户…"))
	} else if s.listErr != "" {
		listLines = append(listLines, th.LevelColorStyle("fail").Render(s.listErr))
	} else if len(s.items) == 0 {
		listLines = append(listLines, th.MutedStyle().Render("本页暂无文章"))
	} else {
		for i, item := range s.items {
			prefix := "  "
			style := th.Body()
			if i == s.cursor {
				prefix = "> "
				style = th.SelectedRow()
			}
			line := fmt.Sprintf("%s%s  %s", prefix, item.Date, item.Title)
			listLines = append(listLines, style.Render(components.Truncate(line, maxInt(12, widths[0]-4))))
		}
	}

	listCard := components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    "教务处门户 · " + campus.PortalColumns[s.colIdx].Title,
		Subtitle: fmt.Sprintf("第 %d 页", s.page),
		Body:     strings.Join(listLines, "\n"),
		Focused:  s.focus.Is(0),
		Width:    widths[0],
		Height:   s.Height,
	}.Render(th)

	var detailLines []string
	detailTitle := "文章正文"
	if s.articleLoading {
		detailLines = []string{th.SubtleStyle().Render("正在加载文章正文…")}
	} else if s.articleErr != "" {
		detailLines = []string{th.LevelColorStyle("fail").Render(s.articleErr)}
	} else if s.article == nil {
		detailLines = []string{th.MutedStyle().Render("选择左侧文章按 enter 阅读")}
	} else {
		detailTitle = s.article.Title
		wrapped := components.Wrap(s.article.Content, maxInt(16, widths[1]-6))
		start := s.articleOffset
		if start > len(wrapped) {
			start = len(wrapped)
		}
		for _, l := range wrapped[start:] {
			detailLines = append(detailLines, th.Body().Render(l))
		}
	}

	detailCard := components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    components.Truncate(detailTitle, maxInt(12, widths[1]-8)),
		Subtitle: "Tab 切换滚动",
		Body:     strings.Join(detailLines, "\n"),
		Focused:  s.focus.Is(1),
		Width:    widths[1],
		Height:   s.Height,
	}.Render(th)

	return lipgloss.JoinHorizontal(lipgloss.Top, listCard, " ", detailCard)
}
