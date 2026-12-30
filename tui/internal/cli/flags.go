package cli

import (
	"fmt"
	"runtime"
	"strconv"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/version"
)

// EntryMode 标识当前进程是以 CLI 入口还是 TUI 入口启动。
// 两个入口共用同一套子命令与参数系统，仅无参数默认行为和帮助标题不同。
type EntryMode string

const (
	ModeCLI EntryMode = "cli"
	ModeTUI EntryMode = "tui"
)

// BinaryName 返回对应入口的可执行程序显示名称。
func BinaryName(mode EntryMode) string {
	if mode == ModeTUI {
		return "BetterHRBUSTTUI"
	}
	return "BetterHRBUSTCLI"
}

// Options 是统一的 CLI + TUI 参数结构。
type Options struct {
	Mode EntryMode

	// 全局输出与终端外观
	JSON        bool
	Help        bool
	ShowVersion bool
	DataDir     string
	BaseURL     string
	ATrust      bool
	Theme       string
	NoColor     bool
	ASCII       bool
	NerdFont    bool
	Screen      string

	// 命令与查询选项
	Command  string
	Query    query.Options
	Revision RevisionFlags

	// skill / path 专用选项
	Save       string
	PathAction PathAction
	PathScope  PathScope
	Dir        string
}

var commandAliases = map[string]string{
	"status": "status", "状态": "status",
	"summary": "summary", "dashboard": "summary", "overview": "summary", "概览": "summary",
	"timetable": "timetable", "schedule": "timetable", "课表": "timetable", "课程表": "timetable",
	"scores": "scores", "score": "scores", "成绩": "scores",
	"exams": "exams", "exam": "exams", "考试": "exams",
	"revision": "revision", "复习": "revision",
	"plan": "plan", "program": "plan", "培养方案": "plan",
	"notices": "notices", "notice": "notices", "公告": "notices",
	"profile": "profile", "学籍": "profile", "档案": "profile",
	"courses": "courses", "course": "courses", "课程": "courses",
	"sync": "sync", "同步": "sync",
	"login": "login", "登录": "login",
	"tui": "tui", "ui": "tui", "界面": "tui",
	"doctor": "doctor", "诊断": "doctor",
	"check": "check", "selfcheck": "check", "自检": "check", "检查": "check",
	"skill": "skill", "技能": "skill",
	"path": "path", "环境变量": "path",
	"help": "help", "帮助": "help",
	"version": "version", "版本": "version",
}

var dataCommands = map[string]bool{
	"summary": true, "timetable": true, "scores": true, "exams": true,
	"plan": true, "notices": true, "profile": true, "courses": true, "revision": true,
}

// ParseFlags 解析命令行参数。
func ParseFlags(mode EntryMode, argv []string) (Options, error) {
	opts := Options{
		Mode:      mode,
		PathScope: ScopeAuto,
	}

	positional := make([]string, 0, 2)
	index := 0
	for index < len(argv) {
		arg := argv[index]
		if arg == "" {
			index++
			continue
		}
		if !strings.HasPrefix(arg, "-") {
			positional = append(positional, arg)
			index++
			continue
		}

		name := arg
		inline := ""
		hasInline := false
		if position := strings.Index(arg, "="); position > 0 {
			name = arg[:position]
			inline = arg[position+1:]
			hasInline = true
		}

		switch name {
		case "--json":
			opts.JSON = true
		case "--help", "-h":
			opts.Help = true
		case "--version", "-V":
			opts.ShowVersion = true
		case "--no-color":
			opts.NoColor = true
		case "--ascii":
			opts.ASCII = true
		case "--nerd-font", "--nerdfont":
			opts.NerdFont = true
		case "--today":
			opts.Query.Today = true
			opts.Query.SingleDay = true
		case "--base":
			opts.Query.Base = true
		case "--failed":
			opts.Query.Failed = true
		case "--merged":
			opts.Query.Merged = true
		case "--all":
			opts.Query.All = true
		case "--strict":
			opts.Query.Strict = true
		case "--install":
			opts.PathAction = PathInstall
		case "--uninstall":
			opts.PathAction = PathUninstall
		case "--print":
			opts.PathAction = PathPrint
		case "--atrust":
			opts.ATrust = true
			opts.BaseURL = campus.ATrustBaseURL
		case "--base-url":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			if _, validErr := campus.NormalizeBase(value); validErr != nil {
				return opts, fmt.Errorf("--base-url %v", validErr)
			}
			opts.BaseURL = value
			opts.ATrust = campus.IsATrustBase(value)
			index = next
		case "--data-dir":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.DataDir = value
			index = next
		case "--theme":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Theme = value
			index = next
		case "--screen":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Screen = value
			index = next
		case "--week":
			value, next, err := intOption(argv, index, inline, hasInline, name, 1, 26)
			if err != nil {
				return opts, err
			}
			opts.Query.Week = &value
			index = next
		case "--day":
			value, next, err := intOption(argv, index, inline, hasInline, name, 1, 7)
			if err != nil {
				return opts, err
			}
			opts.Query.Day = &value
			index = next
		case "--days":
			value, next, err := intOption(argv, index, inline, hasInline, name, 1, 3650)
			if err != nil {
				return opts, err
			}
			opts.Query.Days = &value
			index = next
		case "--limit":
			value, next, err := intOption(argv, index, inline, hasInline, name, 1, 100000)
			if err != nil {
				return opts, err
			}
			opts.Query.Limit = &value
			index = next
		case "--date":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			date, ok := academic.ParseISODate(value)
			if !ok {
				return opts, fmt.Errorf("--date 需要 YYYY-MM-DD 格式的合法日期")
			}
			opts.Query.Date = &date
			opts.Query.SingleDay = true
			index = next
		case "--course":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Query.Course = value
			index = next
		case "--query":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Query.Query = value
			index = next
		case "--group":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Query.Group = value
			index = next
		case "--year":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Query.Year = value
			index = next
		case "--term":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Query.Term = value
			index = next
		case "--property":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			property, ok := academic.PropertyFilter(value)
			if !ok {
				return opts, fmt.Errorf("--property 只能是 必修 / 限选 / 任选 / 其他")
			}
			opts.Query.Property = &property
			index = next
		case "--save":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Save = value
			index = next
		case "--dir":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			opts.Dir = value
			index = next
		case "--budget":
			value, next, err := intOption(argv, index, inline, hasInline, name, 15, 480)
			if err != nil {
				return opts, err
			}
			opts.Revision.Budget = &value
			index = next
		case "--minutes", "--expected-done":
			low := 0
			if name == "--minutes" {
				low = 1
			}
			value, next, err := intOption(argv, index, inline, hasInline, name, low, 720)
			if err != nil {
				return opts, err
			}
			if name == "--minutes" {
				opts.Revision.Minutes = &value
			} else {
				opts.Revision.ExpectedDone = &value
			}
			index = next
		case "--task-action", "--task-id", "--task-title":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			switch name {
			case "--task-action":
				opts.Revision.Action = value
			case "--task-id":
				opts.Revision.TaskID = value
			case "--task-title":
				opts.Revision.Title = value
			}
			index = next
		case "--scope":
			value, next, err := optionValue(argv, index, inline, hasInline, name)
			if err != nil {
				return opts, err
			}
			switch strings.ToLower(strings.TrimSpace(value)) {
			case "auto":
				opts.PathScope = ScopeAuto
			case "user":
				opts.PathScope = ScopeUser
			case "machine", "all", "system":
				opts.PathScope = ScopeMachine
			default:
				return opts, fmt.Errorf("--scope 只能是 auto / user / machine，收到 %q", value)
			}
			index = next
		default:
			return opts, fmt.Errorf("未知选项 %s", name)
		}
		index++
	}

	if len(positional) > 1 {
		return opts, fmt.Errorf("多余的参数 %q", positional[1])
	}
	if len(positional) == 1 {
		canonical, ok := commandAliases[positional[0]]
		if !ok {
			return opts, fmt.Errorf("未知命令 %q", positional[0])
		}
		opts.Command = canonical
	}

	if opts.Help || opts.ShowVersion {
		return opts, nil
	}
	if err := opts.Revision.validate(opts.Command, opts.Query.Course); err != nil {
		return opts, err
	}
	if opts.Command == "" {
		if opts.JSON {
			return opts, fmt.Errorf("--json 需要指定命令")
		}
		return opts, nil
	}
	if opts.Command == "help" {
		opts.Help = true
		opts.Command = ""
		return opts, nil
	}
	if err := opts.Query.Validate(); err != nil {
		return opts, err
	}
	return opts, nil
}

func optionValue(argv []string, index int, inline string, hasInline bool, name string) (string, int, error) {
	if hasInline {
		return inline, index, nil
	}
	next := index + 1
	if next >= len(argv) {
		return "", index, fmt.Errorf("选项 %s 缺少取值", name)
	}
	value := argv[next]
	if strings.HasPrefix(value, "--") {
		return "", index, fmt.Errorf("选项 %s 缺少取值", name)
	}
	return value, next, nil
}

func intOption(argv []string, index int, inline string, hasInline bool, name string, low, high int) (int, int, error) {
	raw, next, err := optionValue(argv, index, inline, hasInline, name)
	if err != nil {
		return 0, index, err
	}
	value, convErr := strconv.Atoi(strings.TrimSpace(raw))
	if convErr != nil {
		return 0, index, fmt.Errorf("选项 %s 需要整数", name)
	}
	if value < low || value > high {
		return 0, index, fmt.Errorf("选项 %s 取值范围为 %d..%d", name, low, high)
	}
	return value, next, nil
}

// PrintHelp 输出统一命令行的帮助信息。
func PrintHelp(out *Printer, mode EntryMode) {
	bin := BinaryName(mode)
	tagline := "桌面端与终端一体命令行"
	if mode == ModeTUI {
		tagline = "BetterHRBUST 终端界面与命令行"
	}

	defaultDir := "~/.local/share/edu.hrbust.betterhrbust"
	if runtime.GOOS == "windows" {
		defaultDir = `%APPDATA%\edu.hrbust.betterhrbust`
	}

	out.Line(fmt.Sprintf("%s %s · %s", bin, version.String(), tagline))
	out.Blank()
	out.Line("用法：")
	if mode == ModeTUI {
		out.Line(fmt.Sprintf("  %s                          启动全屏终端界面（需要 TTY）", bin))
		out.Line(fmt.Sprintf("  %s <命令> [选项]            执行文本或 --json 查询命令", bin))
	} else {
		out.Line(fmt.Sprintf("  %s <命令> [选项]            执行查询、同步或工具命令", bin))
		out.Line(fmt.Sprintf("  %s tui                      启动全屏终端界面（需要 TTY）", bin))
	}
	out.Blank()
	out.Line("命令：")
	out.Line("  status                    登录状态、本地数据与上次同步时间")
	out.Line("  summary                   概览：身份、当日课程、近期考试、学业指标")
	out.Line("  timetable                 课程表（默认当前教学周）")
	out.Line("  scores                    成绩与 GPA（必修课口径，与图形界面一致）")
	out.Line("  exams                     考试日程（默认近期安排）")
	out.Line("  revision                  期末复习计划、今日任务及进度（与桌面/TUI共享）")
	out.Line("  plan                      培养方案与学分进度")
	out.Line("  notices                   教学公告")
	out.Line("  profile                   学籍档案（证件号 / 手机号默认打码）")
	out.Line("  courses                   本学期课程名录")
	out.Line("  elective <子命令>         选课中心（status/list/show/selected/stats/catalog/check/add/drop）")
	out.Line("  sync                      用已保存的教务会话立即同步一次（写回共享缓存）")
	out.Line("  tui / login               启动终端界面 / 打开终端登录与同步页（需 TTY）")
	out.Line("  doctor                    数据文件、校历与路径诊断")
	out.Line("  check [--strict]          错误检查：数据完整性、会话与同步失败项")
	out.Line("  skill [--save <路径>]     输出 / 保存给 AI 工具使用的 SKILL")
	out.Line("  path [--install|--uninstall|--print]")
	out.Line("                            查看 / 维护 Windows PATH（支持 --scope auto|user|machine）")
	out.Line("  help                      显示本帮助")
	out.Line("  version                   显示版本")
	out.Blank()
	out.Line("选项：")
	out.Line("  --json                    机器可读输出（脚本 / AI 工具）")
	out.Line(fmt.Sprintf("  --data-dir <路径>         指定数据目录（默认 %s）", defaultDir))
	out.Line("  --base-url <地址>         临时指定教务在线地址（不落盘，留空恢复官方默认）")
	out.Line("  --atrust                  临时使用校外 aTrust 免客户端通道访问教务")
	out.Line("  --week <1..26>            课表 / 公告：指定教学周")
	out.Line("  --day <1..7>              课表：指定星期（1 = 周一）")
	out.Line("  --today                   课表：只看今天剩余的课程")
	out.Line("  --date <YYYY-MM-DD>       课表 / 概览：只看指定日期")
	out.Line("  --base                    课表：使用小节课表（默认大节）")
	out.Line("  --course <关键字>         课表 / 成绩 / 考试 / 课程名录：按课程名或课程号过滤")
	out.Line("  --year <学年> --term <学期> 成绩：筛选学年 / 学期")
	out.Line("  --property <属性>         成绩：只显示 必修 / 限选 / 任选 / 其他")
	out.Line("  --failed                  成绩：只看未通过记录")
	out.Line("  --merged                  成绩：输出去重合并后的课程清单")
	out.Line("  --days <N>                考试：近期窗口天数（默认 7，向前向后各 N 天）")
	out.Line("  --all                     考试：显示全部（含已结束）")
	out.Line("  --budget <15..480>         revision：保存每日分钟预算")
	out.Line("  --course <完整名称/课程号/考试键> --task-action add|edit|delete|check|uncheck|complete")
	out.Line("  --task-id <id> --task-title <标题> --minutes <N> --expected-done <N>  revision：任务编辑 / 进度")
	out.Line("  例：revision --course Q --task-action complete --task-id outline --minutes 15 --expected-done 0")
	out.Line("  --query <关键字>          公告 / 课程名录：按关键字过滤")
	out.Line("  --limit <N>               公告 / 课程名录：最多输出 N 条")
	out.Line("  --group <关键字>          培养方案：只看名称匹配的课组")
	out.Line("  --strict                  check：存在注意项时也返回非零退出码")
	out.Line("  --scope <auto|user|machine> path：指定维护当前用户或全部用户 PATH")
	out.Line("  --dir <路径>              path：指定目标目录（默认当前程序所在目录）")
	out.Line("  --theme <auto|dark|light|ansi16>")
	out.Line("  --no-color                不使用颜色")
	out.Line("  --ascii                   TUI：使用 ASCII 边框与符号")
	out.Line("  --nerd-font               TUI：使用 Nerd Font 图标")
	out.Line("  --screen <id>             TUI：启动时打开指定页面")
	out.Blank()
	out.Line("退出码：0 正常 · 1 参数或内部错误 · 2 未登录且无本地数据 · 3 存储不可用或缓存为空")
	out.Blank()
	out.Line("交互界面快捷键：1-9/0/, 切换页面 · tab 切换面板 · ctrl+p 命令面板")
	out.Line("                  9 登录与同步 · ctrl+j AI 对话 · ctrl+r 重读缓存 · ctrl+t 换主题 · ? 帮助 · q 退出")
}
