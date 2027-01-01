package app

import (
	"context"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/version"
)

func TestChatToolProposalRequiresConfirmation(t *testing.T) {
	dir := t.TempDir()
	state := New(Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json")})
	tools := query.NewToolset(state.Query)
	if got := len(chatToolDefinitions(tools)); got != 14 {
		t.Fatalf("expected eleven queries and three proposal tools, got %d", got)
	}
	for _, name := range []string{"query_summary", "propose_add_course", "propose_move_course", "propose_delete_or_restore_course"} {
		found := false
		for _, tool := range chatToolDefinitions(tools) {
			found = found || tool.Function.Name == name
		}
		if !found {
			t.Fatalf("missing tool %s", name)
		}
	}

	result, err := tools.Invoke(context.Background(), "propose_add_course",
		json.RawMessage(`{"course_name":"本地实验课","week":4,"day":2,"base_section":3}`))
	if err != nil {
		t.Fatal(err)
	}
	raw, err := json.Marshal(result.(query.ToolResult).Data.(map[string]any)["_proposal"])
	if err != nil {
		t.Fatal(err)
	}
	session := state.ActiveAISession()
	state.queueAIProposal(session, "", "a-1", raw)
	state.queueAIProposal(session, "", "a-1", raw)
	if len(session.Proposals) != 1 || session.Proposals[0].MessageID != "a-1" {
		t.Fatalf("expected one deduplicated proposal bound to its assistant message, got %+v", session.Proposals)
	}
	overrides, err := state.Writer.LoadTimetableOverrides()
	if err != nil || len(overrides.CustomCourses) != 0 {
		t.Fatalf("proposal wrote before confirmation: %+v, %v", overrides, err)
	}
	card := &session.Proposals[0]
	state.ConfirmAIProposal(card)
	state.ConfirmAIProposal(card)
	if card.Proposal.Status != "applied" || len(state.Snapshot.CustomCourses()) != 1 {
		t.Fatalf("confirmation should apply exactly once: %+v", card)
	}
}

func TestSaveSettingsWritesConfigAndSharedAIConfig(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")

	s := New(Options{
		DataDir:    dataDir,
		ConfigPath: cfgPath,
		Snapshot:   model.NewFromPairs(dataDir, map[string]string{}),
	})
	s.Settings.AIEnabled = true
	s.Settings.AIConsent = true
	s.Settings.AIBaseURL = "https://api.deepseek.com/v1"
	s.Settings.AIModel = "deepseek-flash"
	s.Settings.AIAPIKey = "sk-test-123"
	s.Settings.AIAPIKeyEnv = "TEST_BETTERHRBUST_KEY"
	s.Settings.AITemperature = 0.7
	s.Settings.AIMaxToolRounds = 6
	s.Settings.AITimeoutSecond = 77
	s.Settings.AISendProfile = true
	s.Settings.AISilentLogin = true
	s.SetThemeMode(ThemeModeDark)
	s.Settings.AcademicBaseURL = "http://jwzx.hrbust.edu.cn/academic/"

	if err := s.SaveSettings(); err != nil {
		t.Fatalf("SaveSettings failed: %v", err)
	}

	for _, p := range []string{cfgPath, filepath.Join(dataDir, "ai-config.json")} {
		if _, err := os.Stat(p); err != nil {
			t.Fatalf("expected persisted file %s: %v", p, err)
		}
	}
	if !s.CanUseAI() {
		t.Fatalf("expected AI to be ready after saving enabled+consent+key")
	}

	file, err := os.ReadFile(filepath.Join(dataDir, "ai-config.json"))
	if err != nil {
		t.Fatal(err)
	}
	var jsonFields map[string]json.RawMessage
	if err := json.Unmarshal(file, &jsonFields); err != nil {
		t.Fatal(err)
	}
	if _, present := jsonFields["api_key_env"]; present {
		t.Fatal("shared AI config contains a local environment setting")
	}
	shared, err := config.ReadDesktopAI(dataDir)
	if err != nil || shared.Temperature != 0.7 || shared.MaxToolRounds != 6 || shared.TimeoutSeconds != 77 || !shared.SendProfile || !shared.SilentLogin {
		t.Fatalf("shared fields lost: %+v %v", shared, err)
	}
	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.Config.LLM.APIKeyEnv != "TEST_BETTERHRBUST_KEY" || reopened.ThemeMode != ThemeModeDark {
		t.Fatal("local environment setting or shared theme was not restored")
	}
}

func TestGreetingText(t *testing.T) {
	if GreetingText(9*60) != "早安" || GreetingText(15*60) != "下午好" || GreetingText(20*60) != "晚上好" {
		t.Fatal("unexpected greeting texts")
	}
}

func TestVisibleWeekDaysAndHideEmptyWeekendPersistence(t *testing.T) {
	weekdayOnly := []model.TimetableCell{
		{Day: 1, SectionIndex: 1, CourseName: "高等数学"},
		{Day: 5, SectionIndex: 6, CourseName: "大学物理"},
	}
	if got := VisibleWeekDays(weekdayOnly, 6, true); got != 5 {
		t.Fatalf("expected 5 visible days when weekend empty, got %d", got)
	}
	if got := VisibleWeekDays(weekdayOnly, 6, false); got != 7 {
		t.Fatalf("expected 7 visible days when hide disabled, got %d", got)
	}
	withSaturday := append(weekdayOnly, model.TimetableCell{Day: 6, SectionIndex: 2, CourseName: "选修实验"})
	if got := VisibleWeekDays(withSaturday, 6, true); got != 7 {
		t.Fatalf("expected 7 visible days when Saturday has course, got %d", got)
	}
	withOutOfRangeSection := append(weekdayOnly, model.TimetableCell{Day: 7, SectionIndex: 7, CourseName: "越界节次"})
	if got := VisibleWeekDays(withOutOfRangeSection, 6, true); got != 5 {
		t.Fatalf("out-of-range weekend cell should not expand combine grid, got %d", got)
	}

	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")
	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if !s.Timetable.HideEmptyWeekend {
		t.Fatalf("expected HideEmptyWeekend to default to true")
	}
	s.SetHideEmptyWeekend(false)
	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.Timetable.HideEmptyWeekend {
		t.Fatalf("expected HideEmptyWeekend=false to persist across restarts")
	}
	reopened.SetHideEmptyWeekend(true)
	reopened2 := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if !reopened2.Timetable.HideEmptyWeekend {
		t.Fatalf("expected HideEmptyWeekend=true to persist across restarts")
	}
}

func TestResolveVersionPrecedence(t *testing.T) {
	origVer := version.Version
	origMygoVer := mygo.App.Version()
	defer func() {
		version.Version = origVer
		mygo.App.SetVersion(origMygoVer)
	}()

	version.Version = "dev"
	mygo.App.SetVersion("")
	if got := ResolveVersion(); got != "dev" {
		t.Fatalf("expected fallback dev, got %q", got)
	}

	mygo.App.SetVersion("0.2.0-bundle")
	if got := ResolveVersion(); got != "0.2.0-bundle" {
		t.Fatalf("expected mygo.App.Version fallback, got %q", got)
	}

	version.Version = "0.2.0-ldflags"
	if got := ResolveVersion(); got != "0.2.0-ldflags" {
		t.Fatalf("expected ldflags version precedence, got %q", got)
	}
}

func TestSilentLoginRequiresSavedCredentialsWithoutAI(t *testing.T) {
	tmp := t.TempDir()
	s := New(Options{
		DataDir:    filepath.Join(tmp, "data"),
		ConfigPath: filepath.Join(tmp, "config.json"),
		DisableIO:  true,
	})
	// 没有任何 AI 配置，开关关着 → 不可用
	s.Config.LLM.Enabled = false
	s.Config.LLM.Consent = false
	s.Config.LLM.BaseURL = ""
	s.Config.LLM.Model = ""
	s.Config.LLM.APIKey = ""
	if _, _, ok := s.silentLoginCredentials(); ok {
		t.Fatal("silent login must be off by default")
	}
	// 缺少凭据时应回退到手动登录
	assist := s.Config.Assist()
	assist.SilentLogin = true
	s.Config.LoginAssist = &assist
	if _, _, ok := s.silentLoginCredentials(); ok {
		t.Fatal("missing credentials must allow manual login")
	}
	s.Snapshot = model.NewFromPairs(tmp, map[string]string{
		model.KeySavedCredential: `{"username":"user","password":"YQ=="}`,
	})
	if _, _, ok := s.silentLoginCredentials(); !ok {
		t.Fatal("silent login should work with saved credentials and no AI config")
	}
	// 关回去
	assist.SilentLogin = false
	s.Config.LoginAssist = &assist
	if _, _, ok := s.silentLoginCredentials(); ok {
		t.Fatal("silent login should be off when the switch is off")
	}
}

func TestOpenExternalFallsBackToSystemBrowser(t *testing.T) {
	tmp := t.TempDir()
	s := New(Options{
		DataDir:    filepath.Join(tmp, "data"),
		ConfigPath: filepath.Join(tmp, "config.json"),
		DisableIO:  true,
	})
	var inAppCalled, browserCalled bool
	s.OpenInAppFn = func(url, title string) error {
		inAppCalled = true
		return errors.New("webview unavailable")
	}
	s.OpenExternalFn = func(url string) error {
		browserCalled = true
		return nil
	}
	s.OpenExternal("https://example.com/article")
	if !inAppCalled || !browserCalled {
		t.Fatalf("expected in-app attempt then system browser fallback, inApp=%v browser=%v", inAppCalled, browserCalled)
	}
}

func TestThemeAutoFollowsSystemDark(t *testing.T) {
	tmp := t.TempDir()
	s := New(Options{
		DataDir:    filepath.Join(tmp, "data"),
		ConfigPath: filepath.Join(tmp, "config.json"),
		DisableIO:  true,
		SystemDark: false,
	})
	s.SetThemeMode(ThemeModeAuto)
	if s.IsDark() || s.CurrentTheme().Dark {
		t.Fatalf("auto mode should start light while system is light")
	}
	s.SystemDark = true
	if !s.IsDark() || !s.CurrentTheme().Dark {
		t.Fatalf("auto mode should follow system dark immediately")
	}
	s.SetThemeMode(ThemeModeLight)
	if s.IsDark() {
		t.Fatalf("explicit light must ignore system dark")
	}
	s.SetThemeMode(ThemeModeDark)
	s.SystemDark = false
	if !s.IsDark() {
		t.Fatalf("explicit dark must ignore system light")
	}
}

func TestMonetThemePersistenceAndSystemAccentFallback(t *testing.T) {
	tmp := t.TempDir()
	cfgPath := filepath.Join(tmp, "config.json")
	dataDir := filepath.Join(tmp, "data")

	s := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	brandPrimary := s.CurrentTheme().Colors.Primary

	pine := ui.Hex("#3B7A57")
	s.SetSeedColor(pine)
	s.SetColorVariant(tokens.Expressive)
	monetTheme := s.CurrentTheme()
	if monetTheme.Colors.Primary == brandPrimary {
		t.Fatalf("expected Monet seed theme primary to differ from brand primary")
	}

	reopened := New(Options{DataDir: dataDir, ConfigPath: cfgPath})
	if reopened.ColorSource != theme.ColorSourceMonet || reopened.SeedColor != pine || reopened.ColorVariant != tokens.Expressive {
		t.Fatalf("Monet preferences did not persist across restart: source=%q seed=%v variant=%v", reopened.ColorSource, reopened.SeedColor, reopened.ColorVariant)
	}

	// 跟随系统强调色：系统未提供强调色时回退当前种子色；提供后即时采用系统强调色
	reopened.SetColorSource(theme.ColorSourceSystem)
	if reopened.EffectiveSeedColor() != pine {
		t.Fatalf("expected fallback to pine seed when SystemAccent is empty, got %v", reopened.EffectiveSeedColor())
	}
	sysCoral := ui.Hex("#C74B50")
	reopened.SystemAccent = sysCoral
	if reopened.EffectiveSeedColor() != sysCoral {
		t.Fatalf("expected SystemAccent to take effect, got %v", reopened.EffectiveSeedColor())
	}

	reopened.ResetBrandTheme()
	if reopened.ColorSource != theme.ColorSourceBrand || reopened.CurrentTheme().Colors.Primary != brandPrimary {
		t.Fatalf("expected ResetBrandTheme to restore exact brand primary")
	}
}
