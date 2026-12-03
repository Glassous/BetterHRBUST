package cli

import (
	"os"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/screens"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
	"github.com/Glassous/BetterHRBUST/tui/internal/version"
)

func runTUI(opts Options, settings config.Config, dataDir string, errOut *Printer) int {
	if !isInteractive() {
		errOut.Line("当前不是交互式终端，无法启动全屏界面。")
		errOut.Line("请改用文本查询或 --json 输出，例如：")
		errOut.Line("  " + BinaryName(opts.Mode) + " summary")
		errOut.Line("  " + BinaryName(opts.Mode) + " --json summary")
		return store.ExitError
	}

	themes := ui.NewThemeState(resolveTheme(settings, opts))
	var program *tea.Program
	emit := func(msg tea.Msg) {
		if program != nil {
			program.Send(msg)
		}
	}

	deps := buildDeps(settings, dataDir, themes, opts, errOut, emit)
	initial := ui.ScreenDashboard
	if opts.Command == "login" && opts.Screen == "" {
		initial = ui.ScreenSync
	} else if opts.Screen != "" {
		initial = ui.ID(opts.Screen)
	}

	program = tea.NewProgram(ui.NewApp(deps, screens.Registry(), initial))
	if _, err := program.Run(); err != nil {
		errOut.Line("界面异常退出：" + err.Error())
		return store.ExitError
	}
	return store.ExitOK
}

func resolveTheme(settings config.Config, opts Options) theme.Theme {
	if opts.NoColor || os.Getenv("NO_COLOR") != "" || os.Getenv("TERM") == "dumb" {
		return theme.Plain()
	}
	name := settings.UI.Theme
	if opts.Theme != "" {
		name = opts.Theme
	}
	tier := theme.TierFrom(settings.UI.ASCII || opts.ASCII, settings.UI.NerdFont || opts.NerdFont)
	switch name {
	case config.ThemeDark:
		return theme.New(theme.Dark, tier)
	case config.ThemeLight:
		return theme.New(theme.Light, tier)
	case config.ThemeANSI16:
		return theme.New(theme.ANSI16, tier)
	default:
		return theme.New(theme.Dark, tier)
	}
}

func buildDeps(
	settings config.Config,
	dataDir string,
	themes *ui.ThemeState,
	opts Options,
	errOut *Printer,
	emit func(tea.Msg),
) ui.Deps {
	clock := query.SystemClock()
	snapshot := store.ReadSnapshot(dataDir)
	service := query.New(snapshot, clock, version.String())
	toolset := query.NewToolset(service)
	readiness := service.Readiness()

	week, _ := academic.TeachingWeekOn(clock.Today)
	semesterLabel := ""
	if semester, ok := academic.SemesterOn(clock.Today); ok {
		semesterLabel = semester.Label
	}

	deps := ui.Deps{
		Service:       service,
		Toolset:       toolset,
		Config:        settings,
		Version:       version.String(),
		Clock:         clock,
		Themes:        themes,
		Readiness:     readiness,
		SyncText:      service.LastSyncText(),
		Week:          week,
		SemesterLabel: semesterLabel,
		StaleDays:     staleDays(snapshot),
		Emit:          emit,
		NewChat:       screens.ChatFactory(),
		Sync:          buildSync(dataDir, settings, errOut),
	}
	deps.SaveConfig = func(updated config.Config) error {
		return updated.Normalized().Save()
	}
	deps.Reload = func(previous ui.Deps) ui.Deps {
		return buildDeps(previous.Config, dataDir, previous.Themes, opts, errOut, previous.Emit)
	}
	return deps
}

func buildSync(dataDir string, settings config.Config, errOut *Printer) *campus.Service {
	syncService := campus.NewService(dataDir, time.Now)
	if err := syncService.SetBaseURL(settings.EffectiveAcademicBase()); err != nil && errOut != nil {
		errOut.Line("教务地址不可用，已回退官方默认：" + err.Error())
	}
	writer := store.NewWriter(dataDir)
	syncService.SetWriter(func(patch campus.Patch) (campus.WriteReport, error) {
		report, err := writer.Apply(store.Patch{Set: patch.Set, Delete: patch.Delete})
		return campus.WriteReport{
			Written:     report.Written,
			StoragePath: report.Path,
			BridgePort:  report.BridgePort,
			BridgeError: report.BridgeError,
		}, err
	})
	return syncService
}

func staleDays(snapshot *model.Snapshot) int {
	meta := snapshot.SyncMeta()
	if meta.LastSyncAt == 0 {
		return 0
	}
	elapsed := time.Since(time.UnixMilli(int64(meta.LastSyncAt)))
	if elapsed < 0 {
		return 0
	}
	return int(elapsed.Hours() / 24)
}

func isInteractive() bool {
	info, err := os.Stdout.Stat()
	if err != nil {
		return false
	}
	return info.Mode()&os.ModeCharDevice != 0
}
