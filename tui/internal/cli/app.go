package cli

import (
	"fmt"
	"os"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/version"
)

// Main 是 BetterHRBUSTCLI 与 BetterHRBUSTTUI 共用的进程级入口。
func Main(mode EntryMode) {
	os.Exit(Run(mode, os.Args[1:]))
}

// Run 执行统一命令分发与终端界面启动，返回进程退出码。
func Run(mode EntryMode, argv []string) int {
	out := StdoutPrinter()
	errOut := StderrPrinter()

	if len(argv) > 0 && (argv[0] == "forecast" || argv[0] == "成绩试算") {
		return runGradeForecastCommand(mode, argv[1:], out, errOut)
	}

	// 选课子命令树单独解析，支持多个位置参数（如 elective check 101 102）。
	if len(argv) > 0 && (argv[0] == "elective" || argv[0] == "选课") {
		return runElectiveCommand(mode, argv[1:], out, errOut)
	}

	opts, err := ParseFlags(mode, argv)
	if err != nil {
		errOut.Line("参数错误：" + err.Error())
		errOut.Line(fmt.Sprintf("执行 %s --help 查看用法。", BinaryName(mode)))
		return store.ExitError
	}

	if opts.Help {
		PrintHelp(out, mode)
		return store.ExitOK
	}

	if opts.ShowVersion || opts.Command == "version" {
		if opts.JSON {
			printJSON(out, map[string]any{
				"command": "version",
				"ok":      true,
				"binary":  BinaryName(mode),
				"version": version.String(),
			})
			return store.ExitOK
		}
		out.Line(fmt.Sprintf("%s %s", BinaryName(mode), version.String()))
		return store.ExitOK
	}

	switch opts.Command {
	case "skill":
		return runSkill(out, opts)
	case "path":
		return runPath(out, opts)
	}

	env := store.SystemEnv()
	dataDir, _ := store.ResolveDataDir(opts.DataDir, env)
	configPath, _ := store.ResolveConfigPath(env)
	settings := config.Load(configPath).Normalized()
	if opts.BaseURL != "" {
		settings.Academic.BaseURLOverride = opts.BaseURL
	} else if opts.ATrust {
		settings.Academic.BaseURLOverride = campus.ATrustBaseURL
	} else {
		settings.Academic.BaseURLOverride = ""
	}
	settings, _ = config.OverlayDesktopAI(settings, dataDir)
	settings, _ = config.OverlayDesktopAcademicBase(settings, dataDir)

	if opts.Command == "" {
		if mode == ModeTUI {
			return runTUI(opts, settings, dataDir, errOut)
		}
		PrintHelp(out, mode)
		return store.ExitOK
	}

	if (opts.Command == "tui" || opts.Command == "login") && !opts.JSON {
		return runTUI(opts, settings, dataDir, errOut)
	}

	snapshot := store.ReadSnapshot(dataDir)
	service := query.New(snapshot, query.SystemClock(), version.String())

	if opts.JSON {
		return runJSONCommand(out, errOut, opts, service, dataDir, settings)
	}
	return runTextCommand(out, errOut, opts, service, dataDir, settings)
}
