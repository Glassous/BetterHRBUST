package screens

import (
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
)

// Language is the dedicated language settings sub-page.
type Language struct {
	ui.Base
	deps   ui.Deps
	cursor int
}

// NewLanguage constructs the dedicated language settings screen.
func NewLanguage(deps ui.Deps) ui.Screen {
	screen := &Language{
		deps:   deps,
		cursor: i18n.OptionIndex(deps.Config.UI.Language),
	}
	screen.ScreenID = ui.ScreenLanguage
	screen.ScreenTitle = i18n.Text(deps.Locale(), "语言", "Language")
	return screen
}

// Init requires no async loading.
func (l *Language) Init() tea.Cmd { return nil }

// HandleEsc implements ui.EscHandler so esc always returns to Settings.
func (l *Language) HandleEsc() (bool, tea.Cmd) {
	return true, func() tea.Msg {
		return ui.NavigateMsg{To: ui.ScreenSettings, Push: false}
	}
}

// Update handles navigation, selection persistence, and locale updates.
func (l *Language) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	if changed, ok := msg.(ui.ConfigChangedMsg); ok {
		l.deps.Config = changed.Config
		l.ScreenTitle = i18n.Text(l.deps.Locale(), "语言", "Language")
		l.cursor = i18n.OptionIndex(changed.Config.UI.Language)
		return l, nil
	}

	keyMsg, ok := msg.(tea.KeyPressMsg)
	if !ok {
		return l, nil
	}

	options := i18n.OptionsForLocale(l.deps.Locale())
	switch keyMsg.String() {
	case "esc", "q":
		return l, func() tea.Msg {
			return ui.NavigateMsg{To: ui.ScreenSettings, Push: false}
		}
	case "up", "k":
		l.cursor = (l.cursor - 1 + len(options)) % len(options)
		return l, nil
	case "down", "j":
		l.cursor = (l.cursor + 1) % len(options)
		return l, nil
	case "home", "g":
		l.cursor = 0
		return l, nil
	case "end", "G":
		l.cursor = len(options) - 1
		return l, nil
	case "enter", " ":
		if l.cursor < 0 || l.cursor >= len(options) {
			return l, nil
		}
		chosen := options[l.cursor]
		updated := l.deps.Config
		updated.UI.Language = chosen.Code
		loc := i18n.EffectiveLocale(chosen.Code)
		toast := i18n.Text(loc, "语言已更新：", "Language updated: ") + i18n.PrefLabel(chosen.Code, loc)
		return l, func() tea.Msg {
			return ui.ApplyConfigMsg{Config: updated, Toast: toast}
		}
	}
	return l, nil
}

// Keys returns the key bindings shown in footer and help overlay.
func (l *Language) Keys() []key.Binding {
	loc := l.deps.Locale()
	return []key.Binding{
		key.NewBinding(key.WithKeys("up", "down"), key.WithHelp("↑/↓", i18n.Text(loc, "选择", "Select"))),
		key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", i18n.Text(loc, "应用", "Apply"))),
		key.NewBinding(key.WithKeys("esc"), key.WithHelp("esc", i18n.Text(loc, "返回设置", "Back to Settings"))),
	}
}

// View renders the dedicated language selection page.
func (l *Language) View() string {
	th := l.deps.Themes.Get()
	loc := l.deps.Locale()
	currentPref := i18n.NormalizePreference(l.deps.Config.UI.Language)
	options := i18n.OptionsForLocale(loc)

	lines := []string{
		th.MutedStyle().Render(i18n.Text(loc,
			"选择界面语言（立即写入共享 config.json）：",
			"Choose display language (saved immediately to shared config.json):")),
		"",
	}
	for i, opt := range options {
		marker := "  "
		style := th.Body()
		if i == l.cursor {
			marker = th.Glyphs.Selected + " "
			style = th.SelectedRow()
		}
		active := ""
		if opt.Code == currentPref {
			active = i18n.Text(loc, "  "+th.Glyphs.Check+" 当前", "  "+th.Glyphs.Check+" Current")
		}
		lines = append(lines, marker+style.Render(opt.NativeLabel)+th.LevelColorStyle("ok").Render(active))
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Settings,
		Title:    i18n.Text(loc, "语言", "Language"),
		Subtitle: i18n.Text(loc, "跟随系统将根据当前系统语言自动切换", "System Default follows your OS language automatically"),
		Body:     strings.Join(lines, "\n"),
		Footer:   i18n.Text(loc, "↑/↓ 选择 · enter 应用 · esc 返回设置", "↑/↓ Select · enter Apply · esc Back to Settings"),
		Width:    l.Width,
		Height:   l.Height,
	}.Render(th)
}
