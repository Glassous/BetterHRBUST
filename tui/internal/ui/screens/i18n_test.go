package screens

import (
	"strings"
	"testing"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

func testI18nDeps(lang string) ui.Deps {
	cfg := config.Default()
	cfg.UI.Language = lang
	return ui.Deps{
		Config: cfg,
		Themes: ui.NewThemeState(theme.New(theme.Dark, theme.TierFrom(true, false))),
	}
}

func TestI18nOptionsFullList(t *testing.T) {
	zhOpts := i18n.OptionsForLocale(i18n.ZhCN)
	enOpts := i18n.OptionsForLocale(i18n.En)
	if len(zhOpts) != 3 || len(enOpts) != 3 {
		t.Fatalf("expected 3 language options, got zh=%d en=%d", len(zhOpts), len(enOpts))
	}
	want := []string{i18n.PrefSystem, i18n.ZhCN, i18n.En}
	for i, code := range want {
		if zhOpts[i].Code != code || enOpts[i].Code != code {
			t.Fatalf("option %d: want %q, got zh=%q en=%q", i, code, zhOpts[i].Code, enOpts[i].Code)
		}
	}
	if zhOpts[0].NativeLabel != "跟随系统" {
		t.Fatalf("expected zh-CN system option %q, got %q", "跟随系统", zhOpts[0].NativeLabel)
	}
	if enOpts[0].NativeLabel != "System Default" {
		t.Fatalf("expected en system option %q, got %q", "System Default", enOpts[0].NativeLabel)
	}
	for _, opt := range append(zhOpts, enOpts...) {
		if strings.Contains(opt.NativeLabel, "/") {
			t.Fatalf("option label should not contain bilingual slash: %q", opt.NativeLabel)
		}
	}
}

func TestSettingsLanguageNavigatesToSubpage(t *testing.T) {
	s := NewSettings(testI18nDeps(i18n.ZhCN)).(*Settings)
	s.SetSize(100, 30)

	if s.rows[0].id != "theme" {
		t.Fatalf("expected first settings row to be theme, got %q", s.rows[0].id)
	}
	if s.rows[1].id != "language" {
		t.Fatalf("expected language row right below theme, got %q", s.rows[1].id)
	}
	if s.rows[1].label != "语言" {
		t.Fatalf("expected single-language row label, got %q", s.rows[1].label)
	}
	if s.Title() != "设置" {
		t.Fatalf("expected zh-CN title, got %q", s.Title())
	}

	// Select Language row and press Enter -> navigates to dedicated "language" screen.
	s.win.Cursor = 1
	_, cmd := s.activate()
	if cmd == nil {
		t.Fatalf("expected NavigateMsg cmd when activating language row")
	}
	nav, ok := cmd().(ui.NavigateMsg)
	if !ok {
		t.Fatalf("expected NavigateMsg, got %T", cmd())
	}
	if nav.To != ui.ScreenLanguage || !nav.Push {
		t.Fatalf("expected NavigateMsg{To: %q, Push: true}, got %+v", ui.ScreenLanguage, nav)
	}

	// Dedicated Language screen shows single active language options and persists on Enter.
	lang := NewLanguage(testI18nDeps(i18n.ZhCN)).(*Language)
	lang.SetSize(100, 30)
	view := lang.View()
	if strings.Contains(view, "System Default / 跟随系统") {
		t.Fatalf("language screen must not show bilingual slash label")
	}
	for _, label := range []string{"跟随系统", "简体中文", "English"} {
		if !strings.Contains(view, label) {
			t.Fatalf("language screen missing option %q", label)
		}
	}

	// Move to English (index 2) and press Enter.
	lang.cursor = 2
	_, cmd = lang.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil {
		t.Fatalf("expected ApplyConfigMsg cmd")
	}
	msg := cmd()
	applied, ok := msg.(ui.ApplyConfigMsg)
	if !ok {
		t.Fatalf("expected ApplyConfigMsg, got %T", msg)
	}
	if applied.Config.UI.Language != i18n.En {
		t.Fatalf("expected language %q, got %q", i18n.En, applied.Config.UI.Language)
	}

	// Broadcast ConfigChangedMsg -> Settings & Language switch to English.
	_, _ = s.Update(ui.ConfigChangedMsg{Config: applied.Config})
	_, _ = lang.Update(ui.ConfigChangedMsg{Config: applied.Config})
	if s.Title() != "Settings" {
		t.Fatalf("expected English settings title after change, got %q", s.Title())
	}
	if lang.Title() != "Language" {
		t.Fatalf("expected English language title after change, got %q", lang.Title())
	}
	if !strings.Contains(lang.View(), "System Default") {
		t.Fatalf("expected English system default label after change")
	}

	// Esc returns to Settings.
	handled, escCmd := lang.HandleEsc()
	if !handled || escCmd == nil {
		t.Fatalf("expected HandleEsc to return navigation command")
	}
	backNav, ok := escCmd().(ui.NavigateMsg)
	if !ok || backNav.To != ui.ScreenSettings {
		t.Fatalf("expected Esc to return to settings, got %+v", escCmd())
	}
}

func TestSyncLanguagePickerPreservesTypedInputs(t *testing.T) {
	s := NewSync(testI18nDeps(i18n.ZhCN)).(*Sync)
	s.SetSize(100, 30)

	// Type student ID and password containing letter 'l'.
	s.fields[0].value = "2023010001"
	s.fields[1].value = "hello_l_pass"
	s.fields[2].value = "ab12"

	// Open picker via F3.
	_, _ = s.Update(tea.KeyPressMsg{Code: tea.KeyF3})
	if !s.langPickerOpen {
		t.Fatalf("expected sync language picker to open on F3")
	}
	view := s.View()
	if strings.Contains(view, "System Default / 跟随系统") {
		t.Fatalf("sync language picker must not show bilingual slash label")
	}
	for _, label := range []string{"跟随系统", "简体中文", "English"} {
		if !strings.Contains(view, label) {
			t.Fatalf("sync language picker missing option %q", label)
		}
	}

	// Select English and apply.
	s.langPickerCursor = 2
	_, cmd := s.Update(tea.KeyPressMsg{Code: tea.KeyEnter})
	if cmd == nil {
		t.Fatalf("expected ApplyConfigMsg cmd from sync picker")
	}
	applied, ok := cmd().(ui.ApplyConfigMsg)
	if !ok {
		t.Fatalf("expected ApplyConfigMsg")
	}
	if applied.Config.UI.Language != i18n.En {
		t.Fatalf("expected language %q, got %q", i18n.En, applied.Config.UI.Language)
	}

	// All typed inputs MUST be preserved!
	if s.fields[0].value != "2023010001" || s.fields[1].value != "hello_l_pass" || s.fields[2].value != "ab12" {
		t.Fatalf("typed inputs were lost: %+v", s.fields)
	}
	if s.Title() != "Sign In / Sync" {
		t.Fatalf("expected English sync title, got %q", s.Title())
	}
}

func TestChatNoInternalLanguageToggle(t *testing.T) {
	chatEn := NewChat(testI18nDeps(i18n.En)).(*Chat)
	chatEn.SetSize(60, 24)
	viewEn := chatEn.View()
	if !strings.Contains(viewEn, "AI Chat is not ready") {
		t.Fatalf("expected English chat setup view, got:\n%s", viewEn)
	}
	for _, b := range chatEn.Keys() {
		if strings.Contains(strings.ToLower(b.Help().Desc), "lang") || strings.Contains(b.Help().Desc, "语言") {
			t.Fatalf("chat should not have internal language toggle binding: %+v", b.Help())
		}
	}

	chatZh := NewChat(testI18nDeps(i18n.ZhCN)).(*Chat)
	chatZh.SetSize(60, 24)
	viewZh := chatZh.View()
	if !strings.Contains(viewZh, "AI 对话尚未就绪") {
		t.Fatalf("expected zh-CN chat setup view, got:\n%s", viewZh)
	}
}

func TestRegistryForLocale(t *testing.T) {
	enEntries := RegistryForLocale(i18n.En)
	zhEntries := RegistryForLocale(i18n.ZhCN)
	if len(enEntries) != len(zhEntries) {
		t.Fatalf("registry length mismatch: %d vs %d", len(enEntries), len(zhEntries))
	}
	if enEntries[0].Title != "Overview" || zhEntries[0].Title != "概览" {
		t.Fatalf("unexpected dashboard titles: %q / %q", enEntries[0].Title, zhEntries[0].Title)
	}
}
