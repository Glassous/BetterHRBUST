package screens

import (
	"fmt"
	"strconv"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"
	"charm.land/lipgloss/v2"

	"github.com/Glassous/BetterHRBUST/core/about"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// settingKind 决定一行的交互方式。
type settingKind int

const (
	settingToggle settingKind = iota
	settingCycle
	settingText
	settingSecret
	settingInfo
	settingConfirm
	settingLang
)

// settingRow 是设置项。
type settingRow struct {
	id    string
	label string
	kind  settingKind
	// value 返回当前显示值。
	value func(config.Config) string
	// apply 应用一次变更。
	apply func(config.Config) config.Config
	// hint 是说明文本。
	hint string
}

// settingsViewerMode 表示设置页当前打开的只读文本浮层。
type settingsViewerMode int

const (
	viewerNone settingsViewerMode = iota
	viewerLicense
	viewerNotices
)

// Settings 是设置页。
type Settings struct {
	ui.Base
	deps         ui.Deps
	state        components.State
	win          components.Window
	edit         searchBox
	rows         []settingRow
	viewer       settingsViewerMode
	viewerOffset int
	viewerLines  []string

	// contributorsAPI 允许测试注入 GitHub API 地址；留空使用官方接口。
	contributorsAPI string
	// openExternal 允许测试注入外部打开函数；nil 时调用系统默认程序。
	openExternal func(string) error

	contributors     []about.Contributor
	contribFetchedAt time.Time
	contribFromCache bool
	contribStale     bool
	contribErr       error
	contribLoading   bool
	contribReqID     int
	contribCursor    int
	savedCustomBase  string
}

// NewSettings 构造设置页。
func NewSettings(deps ui.Deps) ui.Screen {
	screen := &Settings{deps: deps}
	screen.ScreenID = ui.ScreenSettings
	screen.ScreenTitle = i18n.Text(deps.Locale(), "设置", "Settings")
	screen.rows = screen.buildRows()
	return screen
}

// Init 设置页不需要异步加载。
func (s *Settings) Init() tea.Cmd { return nil }

// buildRows 定义全部设置项。
func (s *Settings) buildRows() []settingRow {
	loc := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(loc, zh, en) }
	onOffLoc := func(v bool) string { return i18n.OnOff(loc, v) }
	return []settingRow{
		{
			id: "theme", label: t("主题", "Theme"), kind: settingCycle,
			value: func(c config.Config) string {
				return i18n.ThemeLabel(loc, c.UI.Theme)
			},
			apply: func(c config.Config) config.Config {
				c.UI.Theme = nextInCycle([]string{
					config.ThemeAuto, config.ThemeDark, config.ThemeLight, config.ThemeANSI16,
				}, c.UI.Theme)
				return c
			},
			hint: t("也可以随时按 ctrl+t 切换", "Press ctrl+t anytime to cycle themes"),
		},
		{
			id: "language", label: t("语言", "Language"), kind: settingLang,
			value: func(c config.Config) string {
				return i18n.PrefLabel(c.UI.Language, loc)
			},
			apply: func(c config.Config) config.Config { return c },
			hint:  t("按 Enter 打开语言设置页（跟随系统 / 简体中文 / English），与桌面端共享 config.json", "Press Enter to open Language settings (System Default / 简体中文 / English), shared with Desktop config.json"),
		},
		{
			id: "ascii", label: t("ASCII 边框", "ASCII Borders"), kind: settingToggle,
			value: func(c config.Config) string { return onOffLoc(c.UI.ASCII) },
			apply: func(c config.Config) config.Config { c.UI.ASCII = !c.UI.ASCII; return c },
			hint:  t("终端字体缺字或出现乱码时打开", "Enable when terminal fonts lack box-drawing glyphs"),
		},
		{
			id: "sidebar", label: t("左侧导航", "Sidebar"), kind: settingToggle,
			value: func(c config.Config) string { return onOffLoc(c.UI.Sidebar) },
			apply: func(c config.Config) config.Config { c.UI.Sidebar = !c.UI.Sidebar; return c },
			hint:  t("宽度不足 88 列时自动隐藏", "Auto-hides when width < 88 columns"),
		},
		{
			id: "academic_base", label: t("教务地址", "Portal URL"), kind: settingText,
			value: func(c config.Config) string {
				if strings.TrimSpace(c.Academic.BaseURLOverride) != "" {
					return c.EffectiveAcademicBase() + t("（--base-url 临时覆盖）", " (--base-url override)")
				}
				if strings.TrimSpace(c.Academic.BaseURL) == "" {
					return t("官方默认 ", "Official default ") + campus.OfficialBaseURL
				}
				return c.EffectiveAcademicBase()
			},
			apply: func(c config.Config) config.Config { return c },
			hint: t("可填其他 URP 教务部署地址（如 https://jwzx.example.edu.cn），留空即官方默认；切换后如已登录请重新登录一次",
				"Custom URP Academic Portal URL (blank = official default). Re-login after changing."),
		},
		{
			id: "reset_academic_base", label: t("恢复默认教务地址", "Reset Portal URL"), kind: settingConfirm,
			value: func(c config.Config) string {
				if strings.TrimSpace(c.Academic.BaseURL) == "" && strings.TrimSpace(c.Academic.BaseURLOverride) == "" {
					return t("已是官方默认", "Default")
				}
				return t("恢复", "Reset")
			},
			apply: func(c config.Config) config.Config { return c },
			hint:  t("删除自定义地址，回到 ", "Remove custom URL and revert to ") + campus.OfficialBaseURL,
		},
		{
			id: "llm_enabled", label: t("AI 对话", "AI Chat"), kind: settingConfirm,
			value: func(c config.Config) string { return onOffLoc(c.LLM.Enabled) },
			apply: func(c config.Config) config.Config { c.LLM.Enabled = !c.LLM.Enabled; return c },
			hint:  t("打开后会询问是否允许数据出网", "Prompts for outbound data consent when enabled"),
		},
		{
			id: "llm_consent", label: t("允许数据出网", "Allow Outbound"), kind: settingToggle,
			value: func(c config.Config) string { return onOffLoc(c.LLM.Consent) },
			apply: func(c config.Config) config.Config { c.LLM.Consent = !c.LLM.Consent; return c },
			hint:  t("关闭后立即停止发送任何内容", "Stops sending any data immediately when off"),
		},
		{
			id: "llm_base_url", label: t("接口地址", "Base URL"), kind: settingText,
			value: func(c config.Config) string { return orDefault(c.LLM.BaseURL, t("未配置", "Not set")) },
			apply: func(c config.Config) config.Config { return c },
			hint:  t("OpenAI 兼容服务的 /v1 根，例如 https://api.deepseek.com/v1", "OpenAI-compatible /v1 root, e.g. https://api.deepseek.com/v1"),
		},
		{
			id: "llm_model", label: t("模型", "Model"), kind: settingText,
			value: func(c config.Config) string { return orDefault(c.LLM.Model, t("未配置", "Not set")) },
			apply: func(c config.Config) config.Config { return c },
			hint:  t("例如 deepseek-flash、gpt-4o-mini、qwen2.5:7b", "e.g. deepseek-flash, gpt-4o-mini, qwen2.5:7b"),
		},
		{
			id: "llm_api_key", label: "API Key", kind: settingSecret,
			value: func(c config.Config) string {
				if strings.TrimSpace(c.LLM.APIKey) != "" {
					return t("已设置（已隐藏）", "Set (hidden)")
				}
				return t("未设置（将读取环境变量 ", "Not set (reads env ") + orDefault(c.LLM.APIKeyEnv, "BETTERHRBUST_LLM_KEY") + t("）", ")")
			},
			apply: func(c config.Config) config.Config { return c },
			hint:  t("保存在本机配置文件（权限 0600），不会写入图形界面的缓存", "Stored locally in config.json (0600)"),
		},
		{
			id: "llm_temp", label: t("温度", "Temperature"), kind: settingCycle,
			value: func(c config.Config) string { return strconv.FormatFloat(c.LLM.Temperature, 'f', 1, 64) },
			apply: func(c config.Config) config.Config {
				next := nextInCycle([]string{"0.1", "0.3", "0.7", "1.0"},
					strconv.FormatFloat(c.LLM.Temperature, 'f', 1, 64))
				value, _ := strconv.ParseFloat(next, 64)
				c.LLM.Temperature = value
				return c
			},
			hint: t("越低越稳定，查数据建议 0.1–0.3", "Lower is more deterministic (0.1–0.3 recommended)"),
		},
		{
			id: "llm_rounds", label: t("工具轮次上限", "Max Tool Rounds"), kind: settingCycle,
			value: func(c config.Config) string { return strconv.Itoa(c.LLM.MaxToolRounds) },
			apply: func(c config.Config) config.Config {
				next := nextInCycle([]string{"4", "8", "12", "16"}, strconv.Itoa(c.LLM.MaxToolRounds))
				value, _ := strconv.Atoi(next)
				c.LLM.MaxToolRounds = value
				return c
			},
			hint: t("模型最多连续调用多少轮工具", "Maximum consecutive tool-calling rounds"),
		},
		{
			id: "llm_timeout", label: t("请求超时", "Timeout"), kind: settingCycle,
			value: func(c config.Config) string { return strconv.Itoa(c.LLM.TimeoutSecond) + t(" 秒", "s") },
			apply: func(c config.Config) config.Config {
				next := nextInCycle([]string{"60", "120", "300"},
					strconv.Itoa(c.LLM.TimeoutSecond))
				value, _ := strconv.Atoi(next)
				c.LLM.TimeoutSecond = value
				return c
			},
			hint: t("单次请求的整体上限", "Overall timeout per request"),
		},
		{
			id: "llm_profile", label: t("发送学籍", "Send Profile"), kind: settingToggle,
			value: func(c config.Config) string { return onOffLoc(c.LLM.SendProfile) },
			apply: func(c config.Config) config.Config { c.LLM.SendProfile = !c.LLM.SendProfile; return c },
			hint:  t("关闭时模型看不到学籍；即使打开，证件号与手机号也已打码", "When off, hides enrollment record; IDs and phones are always redacted"),
		},
		{
			id: "llm_autofill_captcha", label: t("自动填充验证码", "Auto-fill Captcha"), kind: settingToggle,
			value: func(c config.Config) string { return onOffLoc(c.Assist().AutoFillCaptcha) },
			apply: func(c config.Config) config.Config {
				a := c.Assist(); a.AutoFillCaptcha = !a.AutoFillCaptcha; c.LoginAssist = &a; return c
			},
			hint: t("验证码由内嵌模型在本机识别，不出网；进入登录与同步页时自动填充（最多 5 次）", "Recognized on-device by an embedded model; runs on Sign In / Sync screen (max 5 tries)"),
		},
		{
			id: "llm_silent_login", label: t("静默登录", "Silent Login"), kind: settingConfirm,
			value: func(c config.Config) string { return onOffLoc(c.Assist().SilentLogin) },
			apply: func(c config.Config) config.Config {
				a := c.Assist(); a.SilentLogin = !a.SilentLogin; c.LoginAssist = &a; return c
			},
			hint: t("每次进入终端且登录过期时，用已保存的密码在本机识别验证码并自动后台登录，不提示", "Silently re-signs in with a saved password when the session expires"),
		},
		{
			id: "connection_mode", label: t("接入方式", "Connection Mode"), kind: settingCycle,
			value: func(c config.Config) string {
				suffix := ""
				if strings.TrimSpace(c.Academic.BaseURLOverride) != "" {
					suffix = t("（--base-url 临时覆盖）", " (--base-url override)")
				}
				switch c.AcademicConnectionMode() {
				case config.ConnectionModeATrust:
					if s.deps.Sync != nil && s.deps.Sync.ATrustStatus().Connected {
						return t("校外 aTrust（已连接）", "Off-Campus aTrust (Connected)") + suffix
					}
					return t("校外 aTrust（未连接，按 9 登录）", "Off-Campus aTrust (Disconnected, press 9)") + suffix
				case config.ConnectionModeCustom:
					return t("自定义地址", "Custom URL") + suffix
				default:
					return t("校园网直连", "Campus Direct") + suffix
				}
			},
			apply: func(c config.Config) config.Config {
				if config.AcademicConnectionMode(c.Academic.BaseURL) == config.ConnectionModeCustom {
					s.savedCustomBase = strings.TrimSpace(c.Academic.BaseURL)
				}
				switch config.AcademicConnectionMode(c.Academic.BaseURL) {
				case config.ConnectionModeDirect:
					c.Academic.BaseURL = campus.ATrustBaseURL
				case config.ConnectionModeATrust:
					if s.savedCustomBase != "" {
						c.Academic.BaseURL = s.savedCustomBase
					} else {
						c.Academic.BaseURL = ""
					}
				case config.ConnectionModeCustom:
					c.Academic.BaseURL = ""
				default:
					c.Academic.BaseURL = campus.ATrustBaseURL
				}
				return c
			},
			hint: t("在「校园网直连 / 校外 aTrust / 自定义地址」之间切换（不破坏 --base-url 临时覆盖）；在登录页（按 9）按 f2 可连接或断开 aTrust",
				"Cycle Campus Direct / Off-Campus aTrust / Custom URL; press f2 on Sign In screen (9) to connect/disconnect aTrust"),
		},
		{
			id: "license", label: t("许可声明", "License"), kind: settingInfo,
			value: func(config.Config) string { return about.ProjectLicense + " · " + about.ProjectCopyright },
			apply: func(c config.Config) config.Config { return c },
			hint:  t("按 Enter 查看 BetterHRBUST 完整 MIT License 协议原文与项目声明（", "Press Enter to view the MIT License (") + about.RepoURL + t("）", ")"),
		},
		{
			id: "notices", label: t("开源清单", "Open Source"), kind: settingInfo,
			value: func(config.Config) string {
				return i18n.Textf(loc, "共 %d 项第三方开源依赖", "%d third-party dependencies", len(about.TUIDependencies()))
			},
			apply: func(c config.Config) config.Config { return c },
			hint:  t("按 Enter 浏览 TUI 客户端使用的第三方开源软件及其许可证信息", "Press Enter to browse third-party licenses and contributors"),
		},
	}
}

// Update 处理消息。
func (s *Settings) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	if changed, ok := msg.(ui.ConfigChangedMsg); ok {
		s.deps.Config = changed.Config
		s.ScreenTitle = i18n.Text(s.deps.Locale(), "设置", "Settings")
		s.rows = s.buildRows()
		return s, nil
	}
	if loaded, ok := msg.(contributorsLoadedMsg); ok {
		s.applyContributorsLoaded(loaded)
		return s, nil
	}

	keyMsg, ok := msg.(tea.KeyPressMsg)
	if !ok {
		return s, nil
	}

	if s.edit.Active() {
		return s.handleEdit(keyMsg)
	}
	if s.viewer != viewerNone {
		return s.handleViewer(keyMsg)
	}

	switch keyMsg.String() {
	case "up", "k":
		s.win.Move(-1, len(s.rows))
	case "down", "j":
		s.win.Move(1, len(s.rows))
	case "home", "g":
		s.win.Home(len(s.rows))
	case "end", "G":
		s.win.End(len(s.rows))
	case "enter", " ":
		return s.activate()
	}
	return s, nil
}

// handleEdit 处理文本编辑。
func (s *Settings) handleEdit(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	switch msg.String() {
	case "esc":
		s.edit.Clear()
		return s, nil
	case "enter":
		value := strings.TrimSpace(s.edit.text)
		label := s.edit.label
		s.edit.Clear()
		return s, s.commitText(label, value)
	case "backspace":
		s.edit.Backspace()
		return s, nil
	}
	if text := msg.String(); len([]rune(text)) == 1 {
		s.edit.Push([]rune(text)[0])
	}
	return s, nil
}

// activate 执行当前行的主操作。
func (s *Settings) activate() (ui.Screen, tea.Cmd) {
	if s.win.Cursor < 0 || s.win.Cursor >= len(s.rows) {
		return s, nil
	}
	row := s.rows[s.win.Cursor]
	current := s.deps.Config

	switch row.kind {
	case settingLang:
		return s, func() tea.Msg {
			return ui.NavigateMsg{To: ui.ScreenLanguage, Push: true}
		}
	case settingInfo:
		switch row.id {
		case "license":
			s.openLicenseViewer()
		case "notices":
			s.openNoticesViewer()
			return s, s.startContributorsLoad(false)
		}
		return s, nil
	case settingText:
		s.edit.Open(row.label)
		switch row.id {
		case "llm_model":
			s.edit.text = current.LLM.Model
		case "academic_base":
			s.edit.text = strings.TrimSpace(current.Academic.BaseURL)
		default:
			s.edit.text = current.LLM.BaseURL
		}
		return s, nil
	case settingSecret:
		s.edit.Open(row.label)
		s.edit.text = ""
		return s, nil
	case settingConfirm:
		if row.id == "reset_academic_base" {
			return s, s.confirmResetAcademicBase(current)
		}
		if row.id == "llm_silent_login" {
			return s, s.confirmToggleSilentLogin(current)
		}
		loc := s.deps.Locale()
		if current.LLM.Enabled {
			updated := current
			updated.LLM.Enabled = false
			return s, s.save(updated, i18n.Text(loc, "已关闭 AI 对话", "AI Chat disabled"))
		}
		text := i18n.Text(loc,
			"打开 AI 对话后，你的提问与查询结果（学籍已打码）会发送到\n你配置的服务商："+current.ProviderHost()+"\n\n确定要打开吗？（之后可随时在设置里关闭）",
			"Enabling AI Chat sends your prompts and tool results (IDs redacted) to:\n"+current.ProviderHost()+"\n\nContinue? (You can disable anytime in Settings)")
		return s, func() tea.Msg {
			return ui.ConfirmMsg{
				Text: text,
				Action: func() tea.Msg {
					updated := current
					updated.LLM.Enabled = true
					updated.LLM.Consent = true
					return ui.ApplyConfigMsg{Config: updated, Toast: i18n.Text(loc, "AI 对话已开启", "AI Chat enabled")}
				},
			}
		}
	default:
		updated := row.apply(current)
		return s, s.save(updated, i18n.Text(s.deps.Locale(), "已更新：", "Updated: ")+row.label)
	}
}

// confirmToggleSilentLogin 在开启静默登录前弹窗说明并要求用户确认。
func (s *Settings) confirmToggleSilentLogin(current config.Config) tea.Cmd {
	if current.Assist().SilentLogin {
		updated := current
		a := updated.Assist()
		a.SilentLogin = false
		updated.LoginAssist = &a
		return s.save(updated, "已关闭静默登录")
	}
	text := "开启静默登录后，每次进入终端若检测到上次登录已过期（且本机已记住学号和密码），\n" +
		"将自动在后台获取验证码并在本机识别完成登录，全程不弹窗提示；\n" +
		"若连续失败 5 次将自动放弃。\n\n" +
		"验证码识别在本机完成，图片不会出网。确定开启吗？"
	return func() tea.Msg {
		return ui.ConfirmMsg{
			Text: text,
			Action: func() tea.Msg {
				updated := current
				a := updated.Assist()
				a.SilentLogin = true
				updated.LoginAssist = &a
				return ui.ApplyConfigMsg{Config: updated, Toast: "静默登录已开启"}
			},
		}
	}
}

// confirmResetAcademicBase 让"恢复默认教务地址"走一次确认，避免误触。
func (s *Settings) confirmResetAcademicBase(current config.Config) tea.Cmd {
	text := "将删除自定义教务地址，回到官方默认：\n" + campus.OfficialBaseURL + "\n\n" +
		"已保存的登录会话不会被删除，但切换站点后可能需要重新登录。确定恢复吗？"
	return func() tea.Msg {
		return ui.ConfirmMsg{
			Text: text,
			Action: func() tea.Msg {
				updated := current
				updated.Academic.BaseURL = ""
				// --base-url 的临时覆盖也一并清除，否则"恢复默认"看起来没生效
				updated.Academic.BaseURLOverride = ""
				return ui.ApplyConfigMsg{Config: updated, Toast: "已恢复官方教务地址"}
			},
		}
	}
}

// commitText 把文本编辑结果写入配置。
func (s *Settings) commitText(label, value string) tea.Cmd {
	updated := s.deps.Config
	loc := s.deps.Locale()
	switch label {
	case "接口地址", "Base URL":
		updated.LLM.BaseURL = value
	case "模型", "Model":
		updated.LLM.Model = value
	case "API Key":
		updated.LLM.APIKey = value
	case "教务地址", "Portal URL":
		normalized, err := campus.NormalizeBase(value)
		if err != nil {
			// 非法地址不落盘：留一条提示，用户可以直接重试试
			return func() tea.Msg { return ui.ToastMsg{Text: err.Error(), Level: "fail"} }
		}
		if normalized == campus.OfficialBaseURL {
			updated.Academic.BaseURL = ""
		} else {
			updated.Academic.BaseURL = normalized
		}
	default:
		return nil
	}
	return s.save(updated, i18n.Text(loc, "已更新：", "Updated: ")+label)
}

// save 把配置变更交给外壳持久化。
func (s *Settings) save(updated config.Config, toast string) tea.Cmd {
	return func() tea.Msg {
		return ui.ApplyConfigMsg{Config: updated, Toast: toast}
	}
}

// WantsInput 在编辑或浏览协议浮层时接管键盘。
func (s *Settings) WantsInput() bool { return s.edit.Active() || s.viewer != viewerNone }

// Keys 返回页面按键。
func (s *Settings) Keys() []key.Binding {
	if s.viewer != viewerNone {
		bindings := []key.Binding{
			key.NewBinding(key.WithKeys("up", "down"), key.WithHelp("↑/↓", "滚动")),
		}
		if s.viewer == viewerNotices {
			bindings = append(bindings,
				key.NewBinding(key.WithKeys("left", "right"), key.WithHelp("←/→", "选择贡献者")),
				key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", "打开主页")),
				key.NewBinding(key.WithKeys("r"), key.WithHelp("r", "重试加载")),
			)
		}
		bindings = append(bindings,
			key.NewBinding(key.WithKeys("esc", "q"), key.WithHelp("esc", "返回")),
		)
		return bindings
	}
	return []key.Binding{
		key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", "修改")),
		key.NewBinding(key.WithKeys("up", "down"), key.WithHelp("↑/↓", "选择")),
	}
}

// View 渲染设置页：左侧设置项 + 右侧说明。
func (s *Settings) View() string {
	th := s.deps.Themes.Get()
	if s.viewer != viewerNone {
		return s.renderViewer(th)
	}

	if s.Width < 64 || s.Height < 16 {
		return s.renderRows(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{3, 2})
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderRows(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: s.renderHelp(th, widths[1], s.Height)},
	)
}

// renderRows 渲染设置项列表。
func (s *Settings) renderRows(th theme.Theme, width, height int) string {
	loc := s.deps.Locale()
	cfg := s.deps.Config
	inner := maxInt(16, width-4)

	s.win.Size = maxInt(1, height-4)
	s.win.Clamp(len(s.rows))
	start, end := s.win.Range(len(s.rows))

	lines := make([]string, 0, end-start)
	for index := start; index < end; index++ {
		row := s.rows[index]
		selected := index == s.win.Cursor
		labelWidth := minInt(16, maxInt(10, inner/3))
		marker := "  "
		style := th.Body()
		if selected {
			marker = th.Glyphs.Selected + " "
			style = th.SelectedRow()
		}
		value := row.value(cfg)
		lines = append(lines, marker+style.Render(components.PadRight(row.label, labelWidth))+
			th.Title().Render(components.Truncate(value, maxInt(4, inner-labelWidth-2))))
	}

	body := strings.Join(lines, "\n")
	if s.edit.Active() {
		body += "\n\n" + th.MutedStyle().Render(s.edit.label+" › ") +
			th.Body().Render(maskSecret(s.edit.label, s.edit.text)) +
			th.Title().Render(th.Glyphs.Cursor)
	}

	footer := i18n.Text(loc, "enter 修改 · ↑/↓ 选择", "enter Edit · ↑/↓ Select")
	if s.edit.Active() {
		footer = i18n.Text(loc, "enter 保存 · esc 取消", "enter Save · esc Cancel")
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Settings,
		Title:    i18n.Text(loc, "设置", "Settings"),
		Subtitle: i18n.Text(loc, "修改后立即写盘", "Changes save immediately"),
		Body:     body,
		Footer:   footer,
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderHelp 渲染右侧说明与状态。
func (s *Settings) renderHelp(th theme.Theme, width, height int) string {
	loc := s.deps.Locale()
	cfg := s.deps.Config
	inner := maxInt(10, width-4)

	hint := ""
	if s.win.Cursor >= 0 && s.win.Cursor < len(s.rows) {
		hint = s.rows[s.win.Cursor].hint
	}

	helpBody := th.SubtleStyle().Render(i18n.Text(loc,
		"把光标移到左侧某项后，这里显示它的说明。",
		"Move the cursor to an item on the left to see its description."))
	if hint != "" {
		helpBody = th.Body().Render(hint)
	}

	helpHeight := minInt(height, 8)
	statusHeight := height - helpHeight - 1
	if statusHeight < 6 {
		return components.Card{
			Icon: th.Glyphs.Icons.Info, Title: i18n.Text(loc, "说明", "Info"),
			Body: helpBody, Width: width, Height: height,
		}.Render(th)
	}

	ready, reason := cfg.Ready(nil)
	statusLines := []string{}
	if ready {
		statusLines = append(statusLines, th.LevelColorStyle("ok").Render(
			th.Glyphs.Check+i18n.Text(loc, " AI 对话可用", " AI Chat ready")))
	} else {
		statusLines = append(statusLines, th.LevelColorStyle("warn").Render(
			"! "+reason))
	}
	statusLines = append(statusLines,
		"",
		th.SubtleStyle().Render(components.PadRight(i18n.Text(loc, "配置", "Config"), 8))+
			th.MutedStyle().Render(components.Truncate(orDefault(cfg.Path, i18n.Text(loc, "未确定", "Unknown")), inner-9)),
		th.SubtleStyle().Render(components.PadRight(i18n.Text(loc, "服务商", "Host"), 8))+
			th.MutedStyle().Render(components.Truncate(cfg.ProviderHost(), inner-9)),
		th.SubtleStyle().Render(components.PadRight(i18n.Text(loc, "教务", "Portal"), 8))+
			th.MutedStyle().Render(components.Truncate(cfg.EffectiveAcademicBase(), inner-9)),
		th.SubtleStyle().Render(components.PadRight(i18n.Text(loc, "版本", "Version"), 8))+
			th.MutedStyle().Render(s.deps.Version),
	)

	return components.StackV(width, []components.Part{
		{Width: helpHeight, Content: components.Card{
			Icon: th.Glyphs.Icons.Info, Title: i18n.Text(loc, "说明", "Info"),
			Body: helpBody, Width: width, Height: helpHeight,
		}.Render(th)},
		{Width: statusHeight, Content: components.Card{
			Icon: th.Glyphs.Icons.AI, Title: i18n.Text(loc, "AI 状态", "AI Status"),
			Level: levelOfReadiness(boolCode(ready)),
			Body:  strings.Join(statusLines, "\n"),
			Width: width, Height: statusHeight,
		}.Render(th)},
	})
}

// boolCode 把布尔转成就绪码，复用同一套级别映射。
func boolCode(ready bool) string {
	if ready {
		return "ready"
	}
	return "noData"
}

// renderFooterInfo 渲染配置状态摘要。
func (s *Settings) renderFooterInfo(th theme.Theme, cfg config.Config) string {
	ready, reason := cfg.Ready(nil)
	status := th.LevelColorStyle("ok").Render(th.Glyphs.Check + " AI 可用")
	if !ready {
		status = th.SubtleStyle().Render("AI 不可用：" + reason)
	}
	pairs := [][2]string{
		{"配置文件", orDefault(cfg.Path, "未确定")},
		{"服务商", cfg.ProviderHost()},
		{"状态", status},
		{"版本", s.deps.Version},
	}
	return lipgloss.NewStyle().PaddingLeft(2).Render(components.KV(th, pairs, 10))
}

// maskSecret 对密钥类输入做打码显示。
func maskSecret(label, text string) string {
	if label != "API Key" {
		return text
	}
	if text == "" {
		return ""
	}
	return strings.Repeat("*", minInt(len(text), 24))
}

// onOff 把布尔渲染成中文开关。
func onOff(value bool) string {
	if value {
		return "开"
	}
	return "关"
}

func (s *Settings) openLicenseViewer() {
	s.viewer = viewerLicense
	s.viewerOffset = 0
	lines := []string{
		about.ProjectName + " · " + about.ProjectLicense,
		about.ProjectCopyright,
		"项目仓库：" + about.RepoURL,
		"协议链接：" + about.LicenseURL,
		"",
		about.DisclaimerSummary,
		"",
		strings.Repeat("─", 48),
		"",
	}
	lines = append(lines, strings.Split(about.MITLicenseText, "\n")...)
	s.viewerLines = lines
}

func (s *Settings) openNoticesViewer() {
	s.viewer = viewerNotices
	s.viewerOffset = 0
	s.resetContributors()
	deps := about.TUIDependencies()
	lines := []string{
		fmt.Sprintf("BetterHRBUST TUI 端使用了以下 %d 项第三方开源软件：", len(deps)),
		"",
	}
	for _, dep := range deps {
		lines = append(lines,
			fmt.Sprintf("• %s (%s)  [%s]", dep.Name, dep.Version, dep.License),
			"  模块："+dep.Module,
			"  用途："+dep.Description+" · "+about.LicenseSummary(dep.License),
			"  主页："+dep.URL,
			"",
		)
	}
	s.viewerLines = lines
}

// viewerPageHeight 返回查看器正文可显示的行数（渲染与滚动共用）。
func (s *Settings) viewerPageHeight() int {
	return maxInt(1, s.Height-4)
}

// closeViewer 关闭只读浮层并清理临时状态。
func (s *Settings) closeViewer() {
	s.viewer = viewerNone
	s.viewerOffset = 0
	s.viewerLines = nil
	s.resetContributors()
}

func (s *Settings) handleViewer(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	keyName := msg.String()
	if keyName == "esc" || keyName == "q" {
		s.closeViewer()
		return s, nil
	}
	if s.viewer == viewerLicense && keyName == "enter" {
		s.closeViewer()
		return s, nil
	}
	if s.viewer == viewerNotices {
		switch keyName {
		case "enter":
			return s, s.openSelectedContributor()
		case "r", "ctrl+r":
			return s, s.retryContributors()
		case "left", "h", "shift+tab":
			s.moveContributorCursor(-1)
			return s, nil
		case "right", "l", "tab":
			s.moveContributorCursor(1)
			return s, nil
		}
	}

	lines := s.viewerContentLines()
	page := s.viewerPageHeight()
	maxOffset := maxInt(0, len(lines)-page)
	offset := minInt(s.viewerOffset, maxOffset)

	switch keyName {
	case "up", "k":
		offset = maxInt(0, offset-1)
	case "down", "j":
		offset = minInt(maxOffset, offset+1)
	case "pgup", "ctrl+u":
		offset = maxInt(0, offset-page)
	case "pgdown", "ctrl+d", " ":
		offset = minInt(maxOffset, offset+page)
	case "home", "g":
		offset = 0
	case "end", "G":
		offset = maxOffset
	}
	s.viewerOffset = offset
	return s, nil
}

func (s *Settings) renderViewer(th theme.Theme) string {
	title := "开源许可声明"
	subtitle := about.ProjectLicense + " · " + about.ProjectCopyright
	notices := s.viewer == viewerNotices
	if notices {
		title = "第三方开源清单"
		subtitle = fmt.Sprintf("TUI 客户端依赖（共 %d 项）+ Contributors", len(about.TUIDependencies()))
	}

	lines := s.viewerContentLines()
	page := s.viewerPageHeight()
	maxOffset := maxInt(0, len(lines)-page)
	offset := minInt(s.viewerOffset, maxOffset)
	end := minInt(len(lines), offset+page)

	inner := maxInt(20, s.Width-4)
	visible := make([]string, 0, end-offset)
	for _, line := range lines[offset:end] {
		text := line.text
		style := th.Body()
		if line.heading {
			style = th.Title()
		} else if line.subtle {
			style = th.SubtleStyle()
		}
		if line.contributor >= 0 {
			if line.contributor == s.contribCursor {
				text = th.Glyphs.Selected + " " + text
				style = th.SelectedRow()
			} else {
				text = "  " + text
			}
		}
		visible = append(visible, style.Render(components.Truncate(text, inner)))
	}

	footer := fmt.Sprintf("↑/↓ 滚动 · esc/q 返回 · %d/%d", end, len(lines))
	if notices {
		footer = fmt.Sprintf("↑/↓ 滚动 · ←/→ 选择 · Enter 打开主页 · r 重试 · esc/q 返回 · %d/%d", end, len(lines))
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Info,
		Title:    title,
		Subtitle: subtitle,
		Body:     strings.Join(visible, "\n"),
		Footer:   footer,
		Width:    s.Width,
		Height:   s.Height,
	}.Render(th)
}
