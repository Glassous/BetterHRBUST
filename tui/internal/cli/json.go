package cli

import (
	"bytes"
	"encoding/json"
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/Glassous/BetterHRBUST/tui/internal/version"
)

// printJSON 把结构化结果通过 Printer 输出，兼容 Windows WriteConsole 与管道。
func printJSON(out *Printer, payload any) {
	var buf bytes.Buffer
	encoder := json.NewEncoder(&buf)
	encoder.SetEscapeHTML(false)
	encoder.SetIndent("", "  ")
	if err := encoder.Encode(payload); err != nil {
		out.Line(fmt.Sprintf(`{"ok":false,"error":{"code":"SERIALIZE","message":%q}}`, err.Error()))
		return
	}
	out.Write(buf.String())
}

func runJSONCommand(out, errOut *Printer, opts Options, service *query.Service, dataDir string, settings config.Config) int {
	command := opts.Command
	switch command {
	case "sync":
		return runSyncCommand(out, errOut, service, dataDir, settings, true)
	case "login":
		printJSON(out, map[string]any{
			"command": "login",
			"ok":      false,
			"error": map[string]string{
				"code": "LOGIN_REQUIRES_TTY",
				"message": "登录需要输入学号、密码与图片验证码，只能在交互界面完成：" +
					"运行 `BetterHRBUSTCLI tui` 或 `BetterHRBUSTTUI` 后按 9 打开「登录与同步」。已登录时可用 sync 直接同步。",
			},
		})
		return store.ExitError
	case "tui":
		printJSON(out, map[string]any{
			"command": "tui",
			"ok":      false,
			"error": map[string]string{
				"code":    "TUI_REQUIRES_TTY",
				"message": "全屏终端界面需要交互式终端（TTY），不能在 --json 模式下启动",
			},
		})
		return store.ExitError
	case "skill":
		return runSkill(out, opts)
	case "path":
		return runPath(out, opts)
	case "version":
		printJSON(out, map[string]any{
			"command": "version",
			"ok":      true,
			"binary":  BinaryName(opts.Mode),
			"version": version.String(),
		})
		return store.ExitOK
	}

	readiness := service.Readiness()
	if dataCommands[command] && !readiness.OK() {
		printJSON(out, service.Failure(command, readiness.ErrorCode(), readiness.Message))
		return readiness.ExitCode()
	}

	var data any
	switch command {
	case "status":
		data = service.Status()
	case "summary":
		data = service.Summary(opts.Query)
	case "timetable":
		data = service.Timetable(opts.Query)
	case "scores":
		data = service.Scores(opts.Query)
	case "revision":
		return runRevision(out, errOut, opts, service, dataDir)
	case "exams":
		data = service.Exams(opts.Query)
	case "plan":
		data = service.Plan(opts.Query)
	case "notices":
		data = service.Notices(opts.Query)
	case "profile":
		data = service.Profile()
	case "courses":
		data = service.Courses(opts.Query)
	case "doctor":
		data = service.Doctor()
	case "check":
		result := service.Check(opts.Query)
		printJSON(out, service.Envelope(command, result))
		return exitCodeForCheck(result, opts.Query.Strict)
	default:
		printJSON(out, service.Failure(command, "UNKNOWN_COMMAND", "未知命令："+command))
		return store.ExitError
	}

	printJSON(out, service.Envelope(command, data))
	return store.ExitOK
}

func exitCodeForCheck(data query.CheckData, strict bool) int {
	if data.Summary.Fail > 0 {
		return store.ExitNoData
	}
	if strict && data.Summary.Warn > 0 {
		return store.ExitError
	}
	return store.ExitOK
}
