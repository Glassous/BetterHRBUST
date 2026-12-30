package screens

import (
	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"strings"
)

type materialEntry struct{ source, label, url string }
type courseMaterialPanel struct {
	name, code, note string
	links            []materialEntry
	win              components.Window
	showURL          bool
	urlOffset        int
}

func (s *Courses) openMaterialPanel() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	p := &courseMaterialPanel{}
	i := s.win.Cursor
	if s.libraryMode {
		if i < 0 || i >= len(s.libItems) {
			return
		}
		v := s.libItems[i]
		p.code, p.name = v.Code, v.Name
		for _, v := range s.libItems {
			if v.Name == p.name && v.Code != p.code {
				p.note = t("有同名课程，请在猫咖核对班级。", "Duplicate course name found; verify class section in Maoka.")
				break
			}
		}
	} else {
		if i < 0 || i >= len(s.data.Courses) {
			return
		}
		v := s.data.Courses[i]
		p.code, p.name = v.CourseID, v.CourseName
		for _, v := range s.data.Courses {
			if v.CourseName == p.name && v.CourseID != p.code {
				p.note = t("有同名课程，请在猫咖核对班级。", "Duplicate course name found; verify class section in Maoka.")
				break
			}
		}
	}
	for _, l := range academic.CommunityCourseLinks(p.name) {
		p.links = append(p.links, materialEntry{t("同学分享", "Community"), l.Label, l.URL})
	}
	cat, err := academic.LoadResources()
	if err != nil {
		p.note += " " + t("教务处公开索引未能读取。", "Failed to load public Academic Portal index.")
	} else {
		official := academic.MatchSchoolMaterials(cat, p.code, p.name)
		for _, a := range official {
			p.links = append(p.links, materialEntry{t("教务处", "Academic Portal"), a.Title, a.URL})
		}
		if len(official) == 0 {
			p.note += " " + t("教务处索引没有匹配的文章。", "No matching articles in Academic Portal index.")
		}
	}
	p.note = strings.TrimSpace(p.note)
	p.links = append(p.links, materialEntry{t("教务处", "Academic Portal"), t("浏览全部资料", "Browse All Resources"), ""})
	s.materials = p
}
func (s *Courses) handleMaterialKey(msg tea.KeyPressMsg) tea.Cmd {
	p := s.materials
	if p.showURL {
		switch {
		case key.Matches(msg, s.keys.Up):
			p.urlOffset = maxInt(0, p.urlOffset-1)
		case key.Matches(msg, s.keys.Down):
			p.urlOffset++
		case key.Matches(msg, s.keys.Open):
			return tea.SetClipboard(p.links[p.win.Cursor].url)
		case msg.String() == "u":
			p.showURL = false
		}
		return nil
	}
	switch {
	case key.Matches(msg, s.keys.Up):
		p.win.Move(-1, len(p.links))
	case key.Matches(msg, s.keys.Down):
		p.win.Move(1, len(p.links))
	case key.Matches(msg, s.keys.Open):
		target := p.links[p.win.Cursor].url
		if target == "" {
			s.materials = nil
			return func() tea.Msg { return ui.NavigateMsg{To: ui.ScreenResources, Push: true} }
		}
		return tea.SetClipboard(target)
	case msg.String() == "u" && p.links[p.win.Cursor].url != "":
		p.showURL = true
		p.urlOffset = 0
	case key.Matches(msg, s.keys.Materials):
		s.materials = nil
	}
	return nil
}
func (s *Courses) HandleEsc() (bool, tea.Cmd) {
	if s.materials != nil {
		if s.materials.showURL {
			s.materials.showURL = false
			return true, nil
		}
		s.materials = nil
		return true, nil
	}
	if s.search.Active() {
		s.search.Clear()
		if !s.libraryMode {
			return true, s.loadLocal()
		}
		return true, nil
	}
	return false, nil
}
func (p *courseMaterialPanel) view(th theme.Theme, w, h int, locale string) string {
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(8, w-4)
	if p.showURL {
		choice := p.links[p.win.Cursor]
		parts := components.Wrap(choice.url, inner)
		page := maxInt(1, h-4)
		if limit := maxInt(0, len(parts)-page); p.urlOffset > limit {
			p.urlOffset = limit
		}
		end := min(len(parts), p.urlOffset+page)
		return components.Card{Title: choice.label + " · " + t("完整链接", "Full URL"), Body: strings.Join(parts[p.urlOffset:end], "\n"), Footer: t("↑↓ 滚动 · Enter 复制 · Esc 返回", "↑↓ Scroll · Enter Copy · Esc Back"), Width: w, Height: h, Focused: true}.Render(th)
	}
	p.win.Size = maxInt(1, h-8)
	p.win.Clamp(len(p.links))
	start, end := p.win.Range(len(p.links))
	lines := []string{th.Heading().Render(components.Truncate(p.name+" · "+p.code, inner))}
	if p.note != "" {
		lines = append(lines, components.Truncate(p.note, inner))
	}
	for i := start; i < end; i++ {
		l := p.links[i]
		prefix := "  "
		if i == p.win.Cursor {
			prefix = "› "
		}
		row := components.Truncate(fmt.Sprintf("%s%s · %s", prefix, l.source, l.label), inner)
		if i == p.win.Cursor {
			row = th.Title().Render(row)
		}
		lines = append(lines, row)
	}
	if target := p.links[p.win.Cursor].url; target != "" {
		lines = append(lines, th.SubtleStyle().Render(components.Truncate(target, inner)))
	}
	return components.Card{Title: t("课程资料", "Course Materials"), Body: strings.Join(lines, "\n"), Footer: t("↑↓ 选择 · Enter 复制/进目录 · u 看链接 · Esc 返回", "↑↓ Select · Enter Copy/Open · u URL · Esc Back"), Width: w, Height: h, Focused: true}.Render(th)
}
