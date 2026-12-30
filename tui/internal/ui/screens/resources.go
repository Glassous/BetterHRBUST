package screens

import (
	"fmt"
	"strings"
	"unicode"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type resourcesPane int

const (
	paneResourceList resourcesPane = iota
	paneResourceDetail
	resourcesPaneCount
)

type resourcesLoadedMsg struct {
	catalog academic.ResourceCatalog
	err     error
}

// Resources 是离线公开资料目录与检索页。
type Resources struct {
	ui.Base
	deps  ui.Deps
	focus components.Focus
	win   components.Window

	loading      bool
	errText      string
	catalog      academic.ResourceCatalog
	categories   []string
	catIdx       int
	items        []academic.ResourceItem
	search       searchBox
	detailOffset int

	keys struct {
		PrevCat key.Binding
		NextCat key.Binding
		Search  key.Binding
		Up      key.Binding
		Down    key.Binding
		Open    key.Binding
	}
}

func (s *Resources) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("资料查找", "Resources")
	s.keys.PrevCat = key.NewBinding(key.WithKeys("h", "left", "["), key.WithHelp("h/[", t("上一分类", "Prev category")))
	s.keys.NextCat = key.NewBinding(key.WithKeys("l", "right", "]"), key.WithHelp("l/]", t("下一分类", "Next category")))
	s.keys.Search = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", t("搜索资料", "Search")))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("详情", "Details")))
}

// NewResources 构造资料查找页。
func NewResources(deps ui.Deps) ui.Screen {
	s := &Resources{deps: deps, loading: true}
	s.ScreenID = ui.ScreenResources
	s.focus = components.NewFocus(int(resourcesPaneCount))
	s.applyLocale()
	return s
}

func (s *Resources) Init() tea.Cmd {
	return func() tea.Msg {
		catalog, err := academic.LoadResources()
		return resourcesLoadedMsg{catalog: catalog, err: err}
	}
}

func (s *Resources) rebuildFilter() {
	cat := ""
	if s.catIdx > 0 && s.catIdx < len(s.categories) {
		cat = s.categories[s.catIdx]
	}
	s.detailOffset = 0
	s.items = academic.FilterResources(s.catalog, cat, s.search.text)
	s.win.Clamp(len(s.items))
}

func (s *Resources) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case resourcesLoadedMsg:
		s.loading = false
		if typed.err != nil {
			s.errText = typed.err.Error()
			return s, nil
		}
		s.catalog = typed.catalog
		s.categories = []string{"全部"}
		for _, c := range typed.catalog.Categories {
			s.categories = append(s.categories, c.Name)
		}
		s.catIdx = 0
		s.rebuildFilter()
		return s, nil
	case tea.PasteMsg:
		if s.search.Active() {
			s.appendSearchText(typed.Content)
		}
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

func (s *Resources) appendSearchText(text string) {
	remaining := 256 - len([]rune(s.search.text))
	var b strings.Builder
	for _, r := range text {
		if remaining <= 0 {
			break
		}
		if unicode.IsPrint(r) {
			b.WriteRune(r)
			remaining--
		}
	}
	s.search.text += b.String()
	s.rebuildFilter()
}

func (s *Resources) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if s.search.Active() {
		switch msg.String() {
		case "esc":
			s.search.Clear()
			s.rebuildFilter()
			return s, nil
		case "enter":
			s.search.Close()
			s.rebuildFilter()
			return s, nil
		case "backspace":
			s.search.Backspace()
			s.rebuildFilter()
			return s, nil
		}
		if msg.Text != "" {
			s.appendSearchText(msg.Text)
		}

		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.Search):
		s.focus.Set(int(paneResourceList))
		s.search.Open(i18n.Text(s.deps.Locale(), "搜文章标题或附件名", "Search title or attachment"))
		return s, nil
	case key.Matches(msg, s.keys.PrevCat):
		if len(s.categories) > 0 {
			s.catIdx = (s.catIdx - 1 + len(s.categories)) % len(s.categories)
			s.rebuildFilter()
		}
		return s, nil
	case key.Matches(msg, s.keys.NextCat):
		if len(s.categories) > 0 {
			s.catIdx = (s.catIdx + 1) % len(s.categories)
			s.rebuildFilter()
		}
		return s, nil
	case key.Matches(msg, s.keys.Open):
		s.focus.Set(int(paneResourceDetail))
		return s, nil
	}

	if s.focus.Is(int(paneResourceList)) {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.win.Move(-1, len(s.items))
			s.detailOffset = 0
		case key.Matches(msg, s.keys.Down):
			s.win.Move(1, len(s.items))
			s.detailOffset = 0
		}
	} else {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.detailOffset = maxInt(0, s.detailOffset-1)
		case key.Matches(msg, s.keys.Down):
			s.detailOffset++
		}
	}
	return s, nil
}

func (s *Resources) HandleEsc() (bool, tea.Cmd) {
	if s.search.Active() {
		s.search.Clear()
		s.rebuildFilter()
		return true, nil
	}
	if s.focus.Is(int(paneResourceDetail)) {
		s.focus.Set(int(paneResourceList))
		s.detailOffset = 0
		return true, nil
	}
	return false, nil
}

func (s *Resources) WantsInput() bool             { return s.search.Active() }
func (s *Resources) ConsumesKey(name string) bool { return s.search.Active() }
func (s *Resources) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(resourcesPaneCount)) % int(resourcesPaneCount)
	return true
}
func (s *Resources) FocusCount() int { return int(resourcesPaneCount) }

func (s *Resources) Keys() []key.Binding {
	return []key.Binding{s.keys.PrevCat, s.keys.NextCat, s.keys.Search, s.keys.Open}
}

func (s *Resources) View() string {
	th := s.deps.Themes.Get()
	if s.Width < 64 || s.Height < 14 {
		if s.focus.Is(int(paneResourceDetail)) {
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

func (s *Resources) renderList(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(16, width-4)
	catLabel := t("全部", "All")
	if s.catIdx > 0 && s.catIdx < len(s.categories) {
		catLabel = s.categories[s.catIdx]
	}
	footer := s.search.Render(th, inner, t("搜标题或附件 · Enter 详情 · h/l 分类", "Search · Enter Details · h/l Category"))

	var body string
	switch {
	case s.loading:
		body = th.SubtleStyle().Render(t("正在加载离线资料索引…", "Loading offline resource index…"))
	case s.errText != "":
		body = th.LevelColorStyle("fail").Render(s.errText)
	case len(s.items) == 0:
		body = th.MutedStyle().Render(t("当前分类/关键词下没有资料条目", "No resources match this category/keyword"))
	default:
		cols := []components.Column{
			{Title: t("标题", "Title"), Flex: true},
			{Title: t("分类", "Category"), Max: 12},
			{Title: t("日期", "Date"), Max: 10},
		}
		s.win.Size = maxInt(1, height-2-3)
		s.win.Clamp(len(s.items))
		start, end := s.win.Range(len(s.items))
		rows := make([][]string, 0, end-start)
		for _, item := range s.items[start:end] {
			rows = append(rows, []string{item.Title, item.Category, orDefault(item.Date, "—")})
		}
		cursor := -1
		if s.focus.Is(int(paneResourceList)) {
			cursor = s.win.Cursor - start
		}
		body = components.NewTable(cols, rows, cursor, th, inner).Render()
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    t("常用资料", "Resources") + " · " + catLabel,
		Subtitle: i18n.Textf(locale, "%d 条", "%d items", len(s.items)),
		Body:     body,
		Footer:   footer,
		Focused:  s.focus.Is(int(paneResourceList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Resources) renderDetail(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.win.Cursor < 0 || s.win.Cursor >= len(s.items) {
		return components.Card{
			Icon: th.Glyphs.Icons.Notices, Title: t("资料详情", "Resource Details"),
			Body:    th.SubtleStyle().Render(t("选择左侧一条资料查看链接与附件", "Select a resource on the left to view links and attachments")),
			Focused: s.focus.Is(int(paneResourceDetail)), Width: width, Height: height,
		}.Render(th)
	}
	item := s.items[s.win.Cursor]
	inner := maxInt(14, width-4)
	lines := []string{
		th.Heading().Render(components.Truncate(item.Title, inner)),
		th.SubtleStyle().Render(i18n.Textf(locale, "分类：%s · 日期：%s", "Category: %s · Date: %s", item.Category, orDefault(item.Date, "—"))),
		"",
		th.Title().Render(t("原文地址", "Source URL")),
	}
	lines = append(lines, components.Wrap(orDefault(item.URL, "—"), inner)...)
	if len(item.Attachments) > 0 {
		lines = append(lines, "", th.Title().Render(i18n.Textf(locale, "附件清单（%d）", "Attachments (%d)", len(item.Attachments))))
		for i, att := range item.Attachments {
			lines = append(lines, components.Wrap(fmt.Sprintf("%d. %s", i+1, att.Title), inner)...)
			if att.URL != "" {
				lines = append(lines, components.Wrap(att.URL, inner)...)
			}
		}
	}

	s.detailOffset = min(s.detailOffset, maxInt(0, len(lines)-maxInt(1, height-3)))
	return components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    t("资料与附件详情", "Resource & Attachments"),
		Subtitle: fmt.Sprintf("%d / %d", s.win.Cursor+1, len(s.items)),
		Body:     strings.Join(lines[s.detailOffset:], "\n"),
		Footer:   t("↑↓ 滚动 · Esc 返回列表", "↑↓ Scroll · Esc Back to list"),
		Focused:  s.focus.Is(int(paneResourceDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}
