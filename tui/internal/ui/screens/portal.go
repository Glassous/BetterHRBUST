package screens

import (
	"context"
	"fmt"
	"strconv"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"charm.land/lipgloss/v2"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
)

const (
	portalTabCount     = 7 // 5 信息流栏目 + 机构与制度(5) + 常用文档(6)
	portalTabPagesIdx  = 5
	portalTabUsefulIdx = 6
)

type portalListMsg struct {
	tabIdx int
	page   int
	items  []campus.PortalArticleItem
	err    error
}

type portalArticleMsg struct {
	detail campus.PortalArticleDetail
	err    error
}

type portalSearchMsg struct {
	keyword string
	items   []campus.PortalArticleItem
	err     error
}

// Portal 是教务处门户页（信息流 + 机构与制度 + 常用文档 + 站内检索）。
type Portal struct {
	ui.Base
	deps ui.Deps

	colIdx      int
	page        int
	items       []campus.PortalArticleItem
	cursor      int
	loading     bool
	listErr     string
	searchMode  bool
	searchQuery string
	search      searchBox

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
		Search   key.Binding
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
	s.keys.Search = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", "站内搜"))
	s.keys.Refresh = key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "刷新"))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", "阅读全文"))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"))
	return s
}

func (s *Portal) Init() tea.Cmd {
	return s.loadTab()
}

func (s *Portal) loadTab() tea.Cmd {
	s.searchMode = false
	s.listErr = ""
	s.cursor = 0
	s.article = nil
	s.articleErr = ""

	switch s.colIdx {
	case portalTabPagesIdx:
		s.loading = false
		s.items = make([]campus.PortalArticleItem, 0, len(campus.PortalPages))
		for _, p := range campus.PortalPages {
			s.items = append(s.items, campus.PortalArticleItem{
				ID:       strconv.Itoa(p.ColumnID),
				ColumnID: strconv.Itoa(p.ColumnID),
				Title:    p.Name,
				Date:     p.Summary,
			})
		}
		if len(s.items) > 0 {
			return s.fetchColumnArticle(s.items[0].ColumnID)
		}
		return nil
	case portalTabUsefulIdx:
		s.loading = false
		s.items = make([]campus.PortalArticleItem, 0, len(campus.PortalUsefulArticles))
		for _, a := range campus.PortalUsefulArticles {
			s.items = append(s.items, campus.PortalArticleItem{
				ID:    strconv.Itoa(a.ID),
				Title: a.Title,
				Date:  a.Tag,
			})
		}
		if len(s.items) > 0 {
			return s.fetchArticle(s.items[0].ID)
		}
		return nil
	default:
		return s.fetchList()
	}
}

func (s *Portal) portalCtx(ctx context.Context) context.Context {
	if s.deps.Sync != nil {
		return s.deps.Sync.PortalContext(ctx)
	}
	return ctx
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
		items, err := campus.FetchPortalColumn(s.portalCtx(ctx), base, colID, page)
		return portalListMsg{tabIdx: colIdx, page: page, items: items, err: err}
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
		detail, err := campus.FetchPortalArticle(s.portalCtx(ctx), base, articleID)
		return portalArticleMsg{detail: detail, err: err}
	}
}

func (s *Portal) fetchColumnArticle(columnID string) tea.Cmd {
	s.articleLoading = true
	s.articleErr = ""
	s.articleOffset = 0
	base := s.deps.Config.EffectiveAcademicBase()
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		page, err := campus.FetchPortalColumnPage(s.portalCtx(ctx), base, columnID)
		if err != nil {
			return portalArticleMsg{err: err}
		}
		if page.Article != nil {
			return portalArticleMsg{detail: *page.Article}
		}
		if len(page.Items) > 0 {
			return s.fetchArticleSync(ctx, base, page.Items[0].ID)
		}
		return portalArticleMsg{detail: campus.PortalArticleDetail{
			ID:      columnID,
			Title:   "栏目暂无正文",
			Content: "该单篇栏目未返回正文内容，可尝试原站浏览器查看。",
		}}
	}
}

func (s *Portal) fetchArticleSync(ctx context.Context, base, articleID string) portalArticleMsg {
	detail, err := campus.FetchPortalArticle(s.portalCtx(ctx), base, articleID)
	return portalArticleMsg{detail: detail, err: err}
}

func (s *Portal) runPortalSearch(kw string) tea.Cmd {
	text := strings.TrimSpace(kw)
	if text == "" {
		return s.loadTab()
	}
	s.searchMode = true
	s.searchQuery = text
	s.loading = true
	s.listErr = ""
	colID := "354"
	if s.colIdx < len(campus.PortalColumns) {
		colID = campus.PortalColumns[s.colIdx].ID
	}
	base := s.deps.Config.EffectiveAcademicBase()
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		items, err := campus.SearchPortal(s.portalCtx(ctx), base, text, colID)
		return portalSearchMsg{keyword: text, items: items, err: err}
	}
}

func (s *Portal) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case portalListMsg:
		if typed.tabIdx != s.colIdx || typed.page != s.page || s.searchMode {
			return s, nil
		}
		s.loading = false
		if typed.err != nil {
			s.listErr = typed.err.Error()
			return s, nil
		}
		s.items = typed.items
		s.cursor = 0
		if len(s.items) > 0 && s.items[0].ID != "" {
			return s, s.fetchArticle(s.items[0].ID)
		}
		return s, nil
	case portalSearchMsg:
		if typed.keyword != s.searchQuery || !s.searchMode {
			return s, nil
		}
		s.loading = false
		if typed.err != nil {
			s.listErr = typed.err.Error()
			return s, nil
		}
		s.items = typed.items
		s.cursor = 0
		if len(s.items) > 0 && s.items[0].ID != "" {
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
	if s.search.Active() {
		switch msg.String() {
		case "esc":
			s.search.Clear()
			return s, s.loadTab()
		case "enter":
			s.search.Close()
			return s, s.runPortalSearch(s.search.text)
		case "backspace":
			s.search.Backspace()
			return s, nil
		}
		if text := msg.String(); len([]rune(text)) == 1 {
			s.search.Push([]rune(text)[0])
		}
		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.Search):
		s.search.Open("门户站内搜索")
		return s, nil
	case key.Matches(msg, s.keys.PrevCol):
		s.colIdx = (s.colIdx - 1 + portalTabCount) % portalTabCount
		s.page = 1
		return s, s.loadTab()
	case key.Matches(msg, s.keys.NextCol):
		s.colIdx = (s.colIdx + 1) % portalTabCount
		s.page = 1
		return s, s.loadTab()
	case key.Matches(msg, s.keys.PrevPage):
		if s.colIdx < len(campus.PortalColumns) && !s.searchMode && s.page > 1 {
			s.page--
			return s, s.fetchList()
		}
		return s, nil
	case key.Matches(msg, s.keys.NextPage):
		if s.colIdx < len(campus.PortalColumns) && !s.searchMode {
			s.page++
			return s, s.fetchList()
		}
		return s, nil
	case key.Matches(msg, s.keys.Refresh):
		if s.searchMode {
			return s, s.runPortalSearch(s.searchQuery)
		}
		return s, s.loadTab()
	case key.Matches(msg, s.keys.Open):
		if s.cursor >= 0 && s.cursor < len(s.items) {
			item := s.items[s.cursor]
			if s.colIdx == portalTabPagesIdx && !s.searchMode {
				return s, s.fetchColumnArticle(item.ColumnID)
			}
			if item.ID != "" {
				return s, s.fetchArticle(item.ID)
			}
			if item.URL != "" {
				d := campus.PortalArticleDetail{
					Title:   item.Title,
					Date:    item.Date,
					Content: "外链新闻条目，请在浏览器中打开：\n" + item.URL,
				}
				s.article = &d
			}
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

func (s *Portal) WantsInput() bool             { return s.search.Active() }
func (s *Portal) ConsumesKey(name string) bool { return s.search.Active() }
func (s *Portal) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + 2) % 2
	return true
}
func (s *Portal) FocusCount() int { return 2 }

func (s *Portal) Keys() []key.Binding {
	return []key.Binding{s.keys.PrevCol, s.keys.NextCol, s.keys.PrevPage, s.keys.NextPage, s.keys.Search, s.keys.Refresh, s.keys.Open}
}

func (s *Portal) currentTabTitle() string {
	if s.searchMode {
		return "搜索:" + s.searchQuery
	}
	switch s.colIdx {
	case portalTabPagesIdx:
		return "机构与制度"
	case portalTabUsefulIdx:
		return "常用文档"
	default:
		return campus.PortalColumns[s.colIdx].Title
	}
}

func (s *Portal) View() string {
	th := s.deps.Themes.Get()
	widths := components.ColumnWidths(s.Width-1, []int{5, 5})

	tabNames := make([]string, 0, portalTabCount)
	for _, c := range campus.PortalColumns {
		tabNames = append(tabNames, c.Title)
	}
	tabNames = append(tabNames, "机构与制度", "常用文档")

	colTabs := make([]string, 0, len(tabNames))
	for i, title := range tabNames {
		if i == s.colIdx && !s.searchMode {
			colTabs = append(colTabs, th.SelectedRow().Render("["+title+"]"))
		} else {
			colTabs = append(colTabs, th.SubtleStyle().Render(title))
		}
	}

	tabLine := components.Truncate(strings.Join(colTabs, " "), maxInt(12, widths[0]-4))
	listLines := []string{tabLine, ""}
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

	subtitle := fmt.Sprintf("第 %d 页", s.page)
	if s.colIdx >= portalTabPagesIdx || s.searchMode {
		subtitle = fmt.Sprintf("%d 项", len(s.items))
	}
	footer := s.search.Render(th, maxInt(12, widths[0]-4), "站内搜 · 处长信箱 "+campus.PortalMailbox)

	listCard := components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    "教务处门户 · " + s.currentTabTitle(),
		Subtitle: subtitle,
		Body:     strings.Join(listLines, "\n"),
		Footer:   footer,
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
		detailLines = []string{th.MutedStyle().Render("选择左侧条目按 enter 阅读")}
	} else {
		detailTitle = s.article.Title
		innerW := maxInt(16, widths[1]-6)
		var contentBuf strings.Builder
		if s.article.Meta != "" {
			contentBuf.WriteString(s.article.Meta)
			contentBuf.WriteString("\n\n")
		}
		contentBuf.WriteString(s.article.Content)
		if len(s.article.Attachments) > 0 {
			contentBuf.WriteString("\n\n附件：")
			for _, att := range s.article.Attachments {
				contentBuf.WriteString("\n- " + att.Name + " (" + att.Href + ")")
			}
		}
		wrapped := components.Wrap(contentBuf.String(), innerW)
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
