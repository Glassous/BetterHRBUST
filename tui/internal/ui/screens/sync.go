package screens

import (
	"context"
	"errors"
	"fmt"
	"image"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/llm"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// 同步过程的时间上限：教务系统在校园网外会一直挂着，按钮不能永远转圈。
const syncTimeout = 120 * time.Second

// syncField 是登录表单的一个输入项。
type syncField struct {
	label  string
	secret bool
	value  string
}

// Sync 是「登录与同步」页。
//
// 它的存在是为了让终端不再依赖图形界面：在这里输入学号 / 密码 / 验证码，
// 登录成功后立刻全量同步，结果写回图形界面读的那份 storage.json。
// 之后打开图形界面，数据与登录态都在，用户不需要知道数据是谁同步的。
type Sync struct {
	ui.Base
	deps ui.Deps

	fields []syncField
	focus  int

	remember bool
	busy     string
	status   campus.Status

	captcha       image.Image
	captchaRaw    []byte
	captchaFormat string
	captchaHint   string
	// zoom 是验证码放大倍数（1 / 2 / 3），ctrl+g 循环。
	zoom int

	autoFillActive   bool
	autoFillAttempts int

	// 校外 aTrust 免客户端认证面板状态（f2 切换）。
	atrustMode          bool
	atrustFields        []syncField
	atrustFocus         int
	atrustCh            *atrust.LoginChallenge
	atrustMFA           *atrust.MFAChallenge
	atrustNeedCap       bool
	atrustCapLoading    bool
	atrustCaptcha       image.Image
	atrustCaptchaRaw    []byte
	atrustCaptchaFormat string
	atrustCaptchaHint   string
	atrustCli           *atrust.Client

	notice      string
	noticeLevel string
	log         []string

	// Full selectable language picker (f3 / alt+l) preserving typed inputs.
	langPickerOpen   bool
	langPickerCursor int
}

// NewSync 构造登录与同步页。
func NewSync(deps ui.Deps) ui.Screen {
	loc := deps.Locale()
	screen := &Sync{deps: deps, remember: true, zoom: 1}
	screen.ScreenID = ui.ScreenSync
	screen.ScreenTitle = i18n.Text(loc, "登录与同步", "Sign In / Sync")
	screen.fields = []syncField{
		{label: i18n.Text(loc, "学号", "Student ID")},
		{label: i18n.Text(loc, "密码", "Password"), secret: true},
		{label: i18n.Text(loc, "验证码", "Captcha")},
	}
	screen.refreshStatus()
	return screen
}

func (s *Sync) refreshLabels() {
	loc := s.deps.Locale()
	s.ScreenTitle = i18n.Text(loc, "登录与同步", "Sign In / Sync")
	if len(s.fields) >= 3 {
		s.fields[0].label = i18n.Text(loc, "学号", "Student ID")
		s.fields[1].label = i18n.Text(loc, "密码", "Password")
		s.fields[2].label = i18n.Text(loc, "验证码", "Captcha")
	}
}

// Init 载入会话状态、已保存的账号密码与验证码。
func (s *Sync) Init() tea.Cmd {
	if s.deps.Sync == nil {
		s.notice = "同步功能不可用：请确认程序完整"
		s.noticeLevel = "fail"
		return nil
	}
	s.refreshStatus()
	s.prefill()
	if ready, _ := s.deps.Config.Ready(nil); ready && s.deps.Config.LLM.AutoFillCaptcha && s.deps.Config.SupportsVision() {
		s.autoFillActive = true
		s.autoFillAttempts = 0
	}
	return s.captchaCmd()
}

// prefill 用共享缓存里的「记住密码」预填表单。
//
// 图形界面勾选过「记住密码」时这里能直接拿到学号与密码，
// 终端就连"再输一遍账号"这一步也省了。
func (s *Sync) prefill() {
	if s.deps.Sync == nil || s.deps.Service == nil {
		return
	}
	if username, password, ok := s.deps.Sync.SavedCredential(s.deps.Service.Snapshot); ok {
		s.fields[0].value = username
		s.fields[1].value = password
		return
	}
	if number := s.deps.Sync.SavedNumber(s.deps.Service.Snapshot); number != "" {
		s.fields[0].value = number
		return
	}
	if s.status.StudentNumber != "" {
		s.fields[0].value = s.status.StudentNumber
	}
}

// refreshStatus 刷新会话状态快照。
func (s *Sync) refreshStatus() {
	if s.deps.Sync == nil {
		return
	}
	s.status = s.deps.Sync.Status()
}

// ---------- 异步命令 ----------

// syncEventMsg 是登录 / 同步 / 验证码任务的回执。
type syncEventMsg struct {
	kind        string
	err         error
	image       []byte
	captchaCode string
	login       campus.LoginResult
	result      campus.SyncResult
}

// Target 让外壳把回执投递回本页（用户可能已经切到别的页面）。
func (m syncEventMsg) Target() ui.ID { return ui.ScreenSync }

// captchaCmd 拉取一张新的验证码。
func (s *Sync) captchaCmd() tea.Cmd {
	service := s.deps.Sync
	if service == nil {
		return nil
	}
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		data, err := service.Captcha(ctx)
		return syncEventMsg{kind: "captcha", image: data, err: err}
	}
}

// solveCaptchaCmd 调用 AI 识别当前验证码图片，并通过 CheckCaptcha 校验。
func (s *Sync) solveCaptchaCmd(imageBytes []byte) tea.Cmd {
	cfg := s.deps.Config
	service := s.deps.Sync
	apiKey := cfg.ResolvedAPIKey(nil)
	client := llm.NewClient(
		cfg.LLM.BaseURL,
		apiKey,
		cfg.LLM.Model,
		0,
		time.Duration(cfg.LLM.TimeoutSecond)*time.Second,
	)
	copied := append([]byte(nil), imageBytes...)
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
		defer cancel()
		code, err := llm.SolveCaptcha(ctx, client, copied)
		if err == nil && service != nil && !service.CheckCaptcha(ctx, code) {
			err = errors.New("验证码校验未通过")
		}
		return syncEventMsg{kind: "captcha_ocr", captchaCode: code, err: err}
	}
}

// loginCmd 登录并立即同步：一次操作把"能用"这件事做完。
func (s *Sync) loginCmd() tea.Cmd {
	service := s.deps.Sync
	if service == nil {
		return nil
	}
	request := campus.LoginRequest{
		Username: s.fields[0].value,
		Password: s.fields[1].value,
		Captcha:  s.fields[2].value,
		Remember: s.remember,
	}
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), syncTimeout)
		defer cancel()
		result, err := service.Login(ctx, request)
		if err != nil {
			return syncEventMsg{kind: "login", err: err}
		}
		syncResult, syncErr := service.Sync(ctx, campus.SyncOptions{Account: result.StudentNumber})
		return syncEventMsg{kind: "login", login: result, result: syncResult, err: syncErr}
	}
}

// syncCmd 只做同步（已有会话时）。
func (s *Sync) syncCmd() tea.Cmd {
	service := s.deps.Sync
	if service == nil {
		return nil
	}
	account := s.account()
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), syncTimeout)
		defer cancel()
		result, err := service.Sync(ctx, campus.SyncOptions{Account: account})
		return syncEventMsg{kind: "sync", result: result, err: err}
	}
}

// account 返回用于校验档案一致性的学号。
//
// 缓存里的档案学号比会话文件更可信：会话文件只有 Cookie 时可能是图形界面
// 登录写下的，学号未必同步更新。
func (s *Sync) account() string {
	if s.deps.Service != nil && s.deps.Service.Snapshot != nil {
		if account := s.deps.Service.Snapshot.Account(); account != "" {
			return account
		}
	}
	return s.status.StudentNumber
}

// logoutCmd 结束会话。
func (s *Sync) logoutCmd() tea.Cmd {
	service := s.deps.Sync
	if service == nil {
		return nil
	}
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 30*time.Second)
		defer cancel()
		return syncEventMsg{kind: "logout", err: service.Logout(ctx)}
	}
}

// ---------- 交互 ----------

// Update 处理按键与任务回执。
//
// 本页是**常驻输入态**：任何时候敲字符都进当前字段，不需要先按 enter
// 进入"编辑模式"。这样用户打开页面直接敲学号就行，第一个数字不会被
// 外壳当成"跳到第 N 页"。页面级动作因此全部改用 ctrl 组合键。
func (s *Sync) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	if changed, ok := msg.(ui.ConfigChangedMsg); ok {
		s.deps.Config = changed.Config
		s.refreshLabels()
		return s, nil
	}
	if event, ok := msg.(atrustEventMsg); ok {
		return s.handleATrustEvent(event)
	}
	if event, ok := msg.(syncEventMsg); ok {
		return s.handleEvent(event)
	}
	if _, ok := msg.(syncTriggerLogoutMsg); ok {
		if s.busy != "" {
			return s, nil
		}
		s.busy = i18n.Text(s.deps.Locale(), "退出中", "Signing out")
		return s, s.logoutCmd()
	}
	keyMsg, ok := msg.(tea.KeyPressMsg)
	if !ok {
		return s, nil
	}
	// Handle full selectable language picker overlay first (preserves typed inputs).
	if s.langPickerOpen {
		return s.handleLangPicker(keyMsg)
	}
	// 图形界面可能刚刚登录（会话文件被它更新）：按键时顺手刷一次状态，
	// 用户不必退出重进就能看到"会话可用"。
	s.refreshStatus()

	if keyMsg.String() == "f3" || keyMsg.String() == "alt+l" {
		s.langPickerOpen = true
		s.langPickerCursor = i18n.OptionIndex(s.deps.Config.UI.Language)
		return s, nil
	}

	if s.atrustMode {
		return s.handleATrustKey(keyMsg)
	}

	loc := s.deps.Locale()
	switch name := keyMsg.String(); name {
	case "f2":
		return s.toggleATrustPanel()
	case "ctrl+l":
		return s.startLogin()
	case "ctrl+s":
		return s.startSync()
	case "ctrl+n":
		if s.deps.Sync == nil {
			return s, nil
		}
		s.autoFillActive = false
		s.captchaHint = ""
		return s, s.captchaCmd()
	case "ctrl+o":
		path, err := s.openCaptcha()
		if err != nil {
			s.setNotice(i18n.Text(loc, "打开验证码失败：", "Failed to open captcha: ")+err.Error(), "fail")
			return s, nil
		}
		s.setNotice(i18n.Text(loc, "验证码已用系统看图器打开：", "Opened captcha in viewer: ")+path, "info")
		return s, nil
	case "ctrl+g":
		s.zoom = s.zoom%3 + 1
		s.setNotice(i18n.Textf(loc, "验证码缩放：%d×", "Captcha zoom: %d×", s.zoom), "info")
		return s, nil
	case "ctrl+m":
		s.remember = !s.remember
		s.setNotice(i18n.Text(loc, "记住密码：", "Remember password: ")+i18n.OnOff(loc, s.remember), "info")
		return s, nil
	case "ctrl+x":
		if s.deps.Sync == nil {
			return s, nil
		}
		return s, s.confirmLogout()
	case "up", "shift+tab", "backtab":
		s.moveFocus(-1)
		return s, nil
	case "down", "tab":
		s.moveFocus(1)
		return s, nil
	case "enter":
		// 最后一个字段回车等于提交，整个流程可以只靠回车走完。
		if s.focus < len(s.fields)-1 {
			s.moveFocus(1)
			return s, nil
		}
		return s.startLogin()
	case "backspace", "ctrl+h":
		value := []rune(s.fields[s.focus].value)
		if len(value) > 0 {
			s.fields[s.focus].value = string(value[:len(value)-1])
		}
		return s, nil
	}

	if text := keyMsg.String(); isTypedText(text) {
		if text == "space" {
			text = " "
		}
		s.fields[s.focus].value += text
	}
	return s, nil
}

func (s *Sync) handleLangPicker(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	options := i18n.OptionsForLocale(s.deps.Locale())
	switch msg.String() {
	case "esc", "q", "f3", "alt+l":
		s.langPickerOpen = false
		return s, nil
	case "up", "k":
		s.langPickerCursor = (s.langPickerCursor - 1 + len(options)) % len(options)
		return s, nil
	case "down", "j":
		s.langPickerCursor = (s.langPickerCursor + 1) % len(options)
		return s, nil
	case "enter", " ":
		if s.langPickerCursor >= 0 && s.langPickerCursor < len(options) {
			chosen := options[s.langPickerCursor]
			updated := s.deps.Config
			updated.UI.Language = chosen.Code
			s.deps.Config = updated
			s.refreshLabels()
			s.langPickerOpen = false
			loc := i18n.EffectiveLocale(chosen.Code)
			toast := i18n.Text(loc, "语言已更新：", "Language updated: ") + i18n.PrefLabel(chosen.Code, loc)
			return s, func() tea.Msg {
				return ui.ApplyConfigMsg{Config: updated, Toast: toast}
			}
		}
		s.langPickerOpen = false
		return s, nil
	}
	return s, nil
}

// ConsumesKey 实现 ui.KeyGuard：本页的可打印字符一律归输入框。
func (s *Sync) ConsumesKey(name string) bool { return isTypedText(name) }

// isTypedText 判断按键是否是"应当写进输入框的字符"。
func isTypedText(name string) bool {
	if name == "space" {
		return true
	}
	runes := []rune(name)
	if len(runes) != 1 {
		return false
	}
	return runes[0] >= 0x20 && runes[0] != 0x7f
}

// moveFocus 移动字段焦点。
func (s *Sync) moveFocus(delta int) {
	s.focus = (s.focus + delta + len(s.fields)) % len(s.fields)
}

// startLogin 校验后登录并同步。
func (s *Sync) startLogin() (ui.Screen, tea.Cmd) {
	if s.deps.Sync == nil {
		s.setNotice("同步功能不可用", "fail")
		return s, nil
	}
	if s.busy != "" {
		return s, nil
	}
	for index, field := range s.fields {
		if strings.TrimSpace(field.value) == "" {
			s.focus = index
			s.setNotice("请先填写"+field.label, "warn")
			return s, nil
		}
	}
	s.busy = "登录中"
	s.setNotice("正在登录并同步…", "info")
	return s, s.loginCmd()
}

// startSync 用已有会话同步。
func (s *Sync) startSync() (ui.Screen, tea.Cmd) {
	if s.deps.Sync == nil {
		s.setNotice("同步功能不可用", "fail")
		return s, nil
	}
	if s.busy != "" {
		return s, nil
	}
	s.busy = "同步中"
	s.setNotice("正在同步…", "info")
	return s, s.syncCmd()
}

// handleEvent 处理异步回执。
func (s *Sync) handleEvent(event syncEventMsg) (ui.Screen, tea.Cmd) {
	s.busy = ""
	s.refreshStatus()

	switch event.kind {
	case "captcha":
		if event.err != nil {
			s.captcha = nil
			s.captchaHint = event.err.Error()
			return s, nil
		}
		img, format, decodeErr := decodeImage(event.image)
		if decodeErr != nil {
			s.captcha = nil
			s.captchaRaw = nil
			s.captchaHint = "验证码图片无法识别，按 c 重试"
			return s, nil
		}
		s.captcha = img
		s.captchaRaw = event.image
		s.captchaFormat = format
		s.captchaHint = ""
		if s.autoFillActive && strings.TrimSpace(s.fields[2].value) == "" {
			s.autoFillAttempts++
			s.setNotice("正在调用 AI 自动识别验证码…", "info")
			return s, s.solveCaptchaCmd(event.image)
		}
		s.autoFillActive = false
		return s, nil
	case "captcha_ocr":
		if event.err == nil && event.captchaCode != "" {
			s.autoFillActive = false
			if strings.TrimSpace(s.fields[2].value) == "" {
				s.fields[2].value = event.captchaCode
				s.setNotice("已通过 AI 自动填充验证码", "ok")
			}
			return s, nil
		}
		if s.autoFillActive && strings.TrimSpace(s.fields[2].value) == "" {
			if s.autoFillAttempts < llm.MaxCaptchaAttempts {
				return s, s.captchaCmd()
			}
			s.autoFillActive = false
			s.setNotice("AI 自动识别验证码失败（已尝试 5 次），请手动输入", "warn")
		}
		return s, nil
	case "login":
		if event.err != nil && event.login.StudentNumber == "" {
			s.setNotice("登录失败："+event.err.Error(), "fail")
			s.fields[2].value = ""
			return s, tea.Batch(s.captchaCmd(), func() tea.Msg {
				return ui.ToastMsg{Text: "登录失败，请重试", Level: "fail"}
			})
		}
		s.appendLog("已登录：" + event.login.StudentNumber)
		s.fields[2].value = ""
		return s.finishSync(event, "登录成功并已同步")
	case "sync":
		return s.finishSync(event, "同步完成")
	case "logout":
		if event.err != nil {
			s.setNotice("退出登录失败："+event.err.Error(), "fail")
			return s, nil
		}
		s.appendLog("已退出登录")
		s.fields[1].value = ""
		s.fields[2].value = ""
		return s, tea.Batch(
			func() tea.Msg { return ui.ReloadMsg{} },
			func() tea.Msg {
				return ui.ToastMsg{Text: "已退出教务会话，本地缓存仍可离线查看", Level: "info"}
			},
		)
	}
	return s, nil
}

// finishSync 汇总一次同步结果，并让外壳重读缓存。
func (s *Sync) finishSync(event syncEventMsg, okText string) (ui.Screen, tea.Cmd) {
	switch {
	case errors.Is(event.err, campus.ErrNoSession):
		s.setNotice("尚未登录：先在左侧输入学号、密码与验证码", "fail")
	case errors.Is(event.err, campus.ErrVPNExpired):
		s.setNotice("校园 VPN（aTrust）未连接或已过期：请按 f2 先完成 aTrust 认证", "fail")
		s.appendLog("aTrust 通道失效")
		return s, func() tea.Msg {
			return ui.ToastMsg{Text: "aTrust 未连接或已过期，按 f2 重连", Level: "fail"}
		}
	case event.result.Expired || errors.Is(event.err, campus.ErrSessionExpired):
		s.setNotice("教务会话已失效，请重新登录", "fail")
		s.appendLog("会话已失效")
		s.fields[2].value = ""
		return s, tea.Batch(
			func() tea.Msg { return ui.ReloadMsg{} },
			s.captchaCmd(),
			func() tea.Msg { return ui.ToastMsg{Text: "会话已失效，请重新登录", Level: "fail"} },
		)
	case event.err != nil:
		s.setNotice("同步失败："+event.err.Error(), "fail")
	case len(event.result.Failures) > 0:
		s.setNotice("部分数据同步失败："+strings.Join(event.result.Failures, "；"), "warn")
		for _, failure := range event.result.Failures {
			s.appendLog("跳过 " + failure)
		}
	default:
		s.setNotice(okText, "ok")
		s.appendLog(fmt.Sprintf("写入 %d 项缓存", event.result.Written))
	}

	level := "ok"
	if s.noticeLevel != "ok" {
		level = s.noticeLevel
	}
	return s, tea.Batch(
		func() tea.Msg { return ui.ReloadMsg{} },
		func() tea.Msg { return ui.ToastMsg{Text: s.notice, Level: level} },
	)
}

// confirmLogout 弹确认框后登出。
func (s *Sync) confirmLogout() tea.Cmd {
	return func() tea.Msg {
		return ui.ConfirmMsg{
			Text: "退出教务会话后，本地缓存仍可离线查看，但下次需要重新登录。\n确定要退出登录吗？",
			Action: func() tea.Msg {
				return syncTriggerLogoutMsg{}
			},
		}
	}
}

// syncTriggerLogoutMsg 是确认框回来的登出请求。
type syncTriggerLogoutMsg struct{}

// setNotice 记录一条提示。
func (s *Sync) setNotice(text, level string) {
	s.notice = text
	s.noticeLevel = level
}

// appendLog 追加一行操作日志（只保留最近 6 行）。
func (s *Sync) appendLog(line string) {
	s.log = append(s.log, line)
	if len(s.log) > 6 {
		s.log = s.log[len(s.log)-6:]
	}
}

// Keys 返回页面按键。
//
// 页面常驻输入态，所以动作键全部用 ctrl / fn 组合：`l`/`s`/`c` 这些字母
// 必须留给输入框（密码里完全可能出现）。
func (s *Sync) Keys() []key.Binding {
	loc := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(loc, zh, en) }
	if s.langPickerOpen {
		return []key.Binding{
			key.NewBinding(key.WithKeys("up", "down"), key.WithHelp("↑/↓", t("选择", "Select"))),
			key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("应用", "Apply"))),
			key.NewBinding(key.WithKeys("esc"), key.WithHelp("esc", t("取消", "Cancel"))),
		}
	}
	if s.atrustMode {
		return []key.Binding{
			key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("下一项/认证", "Next/Auth"))),
			key.NewBinding(key.WithKeys("ctrl+d"), key.WithHelp("ctrl+d", t("发短信码", "Send SMS"))),
			key.NewBinding(key.WithKeys("ctrl+o"), key.WithHelp("ctrl+o", t("原图", "Image"))),
			key.NewBinding(key.WithKeys("ctrl+k"), key.WithHelp("ctrl+k", t("断开VPN", "Disconnect"))),
			key.NewBinding(key.WithKeys("f2"), key.WithHelp("f2", t("回教务登录", "Portal Login"))),
			key.NewBinding(key.WithKeys("f3"), key.WithHelp("f3", t("语言", "Language"))),
		}
	}
	return []key.Binding{
		key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("下一项/登录", "Next/Sign In"))),
		key.NewBinding(key.WithKeys("ctrl+l"), key.WithHelp("ctrl+l", t("登录并同步", "Sign In & Sync"))),
		key.NewBinding(key.WithKeys("ctrl+s"), key.WithHelp("ctrl+s", t("同步", "Sync"))),
		key.NewBinding(key.WithKeys("f2"), key.WithHelp("f2", t("校外aTrust", "aTrust"))),
		key.NewBinding(key.WithKeys("f3"), key.WithHelp("f3", t("语言", "Language"))),
		key.NewBinding(key.WithKeys("ctrl+n"), key.WithHelp("ctrl+n", t("换验证码", "Refresh Captcha"))),
		key.NewBinding(key.WithKeys("ctrl+o"), key.WithHelp("ctrl+o", t("原图", "Image"))),
		key.NewBinding(key.WithKeys("ctrl+g"), key.WithHelp("ctrl+g", t("放大", "Zoom"))),
		key.NewBinding(key.WithKeys("ctrl+x"), key.WithHelp("ctrl+x", t("退出登录", "Sign Out"))),
	}
}

// View 渲染整页。
//
// 验证码单独占页面底部一整行宽度：它原本挤在左栏卡片里，宽度只有页面
// 的 3/5，100px 宽的图会被缩小 2~3 倍——糊到认不出。挪到整宽后按
// 1 像素 1 字符渲染，清晰度直接上一个档；还不够时 ctrl+g 放大。
func (s *Sync) View() string {
	th := s.deps.Themes.Get()
	loc := s.deps.Locale()
	if s.langPickerOpen {
		return s.renderLangPicker(th)
	}
	if s.Width < 68 || s.Height < 18 {
		return components.Card{
			Icon: th.Glyphs.Icons.Info, Title: i18n.Text(loc, "登录与同步", "Sign In / Sync"),
			Body:  strings.Join(s.flatLines(th), "\n"),
			Width: s.Width, Height: s.Height,
		}.Render(th)
	}

	// 卡片按内容高度收敛，把剩下的垂直空间全部让给验证码：
	// 40 行终端里，表单只需十来行，多出来的空白不如换成更大的图。
	activeCap := s.captcha
	if s.atrustMode {
		activeCap = s.atrustCaptcha
	}
	cardHeight := s.Height
	var captcha []string
	if activeCap != nil && !th.Plain {
		if natural := minInt(s.Height, 14); natural >= 12 {
			cardHeight = natural
		}
		if room := s.Height - cardHeight - 1; room >= 6 {
			captcha = s.captchaLinesFor(activeCap, th, s.Width, room)
			if len(captcha) == 0 {
				cardHeight = s.Height
			}
		}
	}

	widths := components.ColumnWidths(s.Width-1, []int{3, 2})
	leftCard := s.renderForm(th, widths[0], cardHeight)
	if s.atrustMode {
		leftCard = s.renderATrustForm(th, widths[0], cardHeight)
	}
	body := components.SplitHGap(cardHeight, 1,
		components.Part{Width: widths[0], Content: leftCard},
		components.Part{Width: widths[1], Content: s.renderStatus(th, widths[1], cardHeight)},
	)
	if len(captcha) == 0 {
		return body
	}
	return body + "\n" + strings.Join(captcha, "\n")
}

// flatLines 是窄屏下的单列渲染。
func (s *Sync) flatLines(th theme.Theme) []string {
	lines := []string{}
	lines = append(lines, s.formLines(th, s.Width-4)...)
	if hint := s.captchaText(th); hint != "" {
		lines = append(lines, "", th.MutedStyle().Render(hint))
	}
	lines = append(lines, "", th.SubtleStyle().Render(s.statusLine()))
	if s.notice != "" {
		lines = append(lines, th.LevelColorStyle(s.noticeLevel).Render(s.notice))
	}
	return lines
}

// captchaLines 渲染验证码图像并居中；无色主题下返回 nil（真彩色转义会被当成噪声）。
//
// zoom 放大倍数超过可用空间时自动退回小倍率：宁可小一点，也不要让
// 验证码把整页挤爆。
func (s *Sync) captchaLines(th theme.Theme, width, maxHeight int) []string {
	return s.captchaLinesFor(s.captcha, th, width, maxHeight)
}

func (s *Sync) captchaLinesFor(img image.Image, th theme.Theme, width, maxHeight int) []string {
	if img == nil || th.Plain || width <= 0 {
		return nil
	}
	for zoom := s.zoom; zoom >= 1; zoom-- {
		source := img
		if zoom > 1 {
			source = upscale(img, zoom)
		}
		lines := renderImage(source, width)
		if len(lines) == 0 {
			continue
		}
		if maxHeight <= 0 || len(lines) <= maxHeight || zoom == 1 {
			return centerLines(lines, width)
		}
	}
	return nil
}

// centerLines 把等宽的图像行水平居中。
func centerLines(lines []string, width int) []string {
	centered := make([]string, 0, len(lines))
	for _, line := range lines {
		padding := (width - components.Width(line)) / 2
		if padding > 0 {
			line = strings.Repeat(" ", padding) + line
		}
		centered = append(centered, line)
	}
	return centered
}

// captchaText 返回验证码区域不可用时的说明。
func (s *Sync) captchaText(th theme.Theme) string {
	switch {
	case s.captcha != nil && th.Plain:
		return "当前主题已去掉颜色，验证码无法在终端里显示：按 ctrl+o 用系统看图器打开，或换一个彩色主题"
	case s.captchaHint != "":
		return s.captchaHint
	default:
		return ""
	}
}

func (s *Sync) renderLangPicker(th theme.Theme) string {
	loc := s.deps.Locale()
	currentPref := i18n.NormalizePreference(s.deps.Config.UI.Language)
	options := i18n.OptionsForLocale(loc)
	lines := []string{
		th.MutedStyle().Render(i18n.Text(loc,
			"选择界面语言（已输入的账号密码会保留）：",
			"Choose display language (typed credentials are preserved):")),
		"",
	}
	for i, opt := range options {
		marker := "  "
		style := th.Body()
		if i == s.langPickerCursor {
			marker = th.Glyphs.Selected + " "
			style = th.SelectedRow()
		}
		suffix := ""
		if opt.Code == currentPref {
			suffix = i18n.Text(loc, "  [当前]", "  [current]")
		}
		lines = append(lines, marker+style.Render(opt.NativeLabel)+th.SubtleStyle().Render(suffix))
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Settings,
		Title:    i18n.Text(loc, "语言", "Language"),
		Subtitle: i18n.Text(loc, "即时生效，写入共享 config.json", "Takes effect immediately, saved to config.json"),
		Body:     strings.Join(lines, "\n"),
		Footer:   i18n.Text(loc, "↑/↓ 选择 · enter 应用 · esc 取消", "↑/↓ Select · enter Apply · esc Cancel"),
		Width:    s.Width,
		Height:   s.Height,
	}.Render(th)
}

// renderForm 渲染左侧登录表单。
func (s *Sync) renderForm(th theme.Theme, width, height int) string {
	loc := s.deps.Locale()
	body := strings.Join(s.formLines(th, width-4), "\n")

	// 图像在页面底部整宽渲染；卡片里只放"为什么没图"的说明
	if hint := s.captchaText(th); hint != "" {
		body += "\n"
		for _, line := range components.Wrap(hint, maxInt(10, width-8)) {
			body += "\n" + th.MutedStyle().Render(line)
		}
	}

	footer := i18n.Text(loc,
		"enter 下一项 · f2 校外 aTrust · f3 语言 · ctrl+n 换图",
		"enter Next · f2 aTrust · f3 Language · ctrl+n Refresh")
	if s.status.HasSession {
		footer = i18n.Text(loc,
			"enter 登录 · ctrl+s 同步 · f2 aTrust · f3 语言",
			"enter Sign In · ctrl+s Sync · f2 aTrust · f3 Language")
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Profile,
		Title:    i18n.Text(loc, "登录教务系统", "Sign In to Academic Portal"),
		Subtitle: i18n.Text(loc, "登录后立即同步，无需图形界面", "Syncs immediately after sign-in"),
		Level:    s.cardLevel(),
		Body:     body,
		Footer:   footer,
		Width:    width,
		Height:   height,
	}.Render(th)
}

// formLines 渲染三行输入。
func (s *Sync) formLines(th theme.Theme, width int) []string {
	loc := s.deps.Locale()
	lines := make([]string, 0, len(s.fields)+2)
	labelW := 8
	if i18n.IsEn(loc) {
		labelW = 12
	}
	for index, field := range s.fields {
		marker := "  "
		style := th.Body()
		if index == s.focus {
			marker = th.Glyphs.Selected + " "
			style = th.SelectedRow()
		}
		value := field.value
		// 焦点所在字段显示明文（改错时才看得见），其余密码字段打码
		if field.secret && value != "" && index != s.focus {
			value = strings.Repeat("*", minInt(len([]rune(value)), 24))
		}
		if index == s.focus {
			value += th.Glyphs.Cursor
		}
		if value == "" {
			value = " "
		}
		lines = append(lines, marker+th.SubtleStyle().Render(components.PadRight(field.label, labelW))+
			style.Render(components.Truncate(value, maxInt(6, width-labelW-4))))
	}
	lines = append(lines, "  "+th.SubtleStyle().Render(components.PadRight(i18n.Text(loc, "记住密码", "Remember"), labelW))+
		th.Title().Render(i18n.OnOff(loc, s.remember))+"  "+th.MutedStyle().Render(i18n.Text(loc, "ctrl+m 切换", "ctrl+m Toggle")))
	return lines
}

// renderStatus 渲染右侧状态与日志。
func (s *Sync) renderStatus(th theme.Theme, width, height int) string {
	loc := s.deps.Locale()
	inner := maxInt(10, width-4)
	lines := []string{
		th.SubtleStyle().Render(i18n.Text(loc, "会话", "Session")) + "  " +
			th.LevelColorStyle(s.sessionLevel()).Render(s.sessionLabel()),
		th.SubtleStyle().Render(i18n.Text(loc, "通道", "Channel")) + "  " +
			th.MutedStyle().Render(components.Truncate(s.atrustStatusText(), inner-10)),
	}
	if s.status.StudentNumber != "" {
		lines = append(lines, th.SubtleStyle().Render(i18n.Text(loc, "学号", "ID"))+"  "+th.Body().Render(s.status.StudentNumber))
	}
	if !s.status.UpdatedAt.IsZero() {
		lines = append(lines, th.SubtleStyle().Render(i18n.Text(loc, "更新", "Updated"))+"  "+
			th.MutedStyle().Render(s.status.UpdatedAt.Format("2006-01-02 15:04")))
	}
	lines = append(lines, th.SubtleStyle().Render(i18n.Text(loc, "缓存", "Cache"))+"  "+
		th.MutedStyle().Render(components.Truncate(i18n.SyncTextLabel(loc, orDefault(s.deps.SyncText, "尚未同步")), inner-10)))
	lines = append(lines, th.SubtleStyle().Render(i18n.Text(loc, "语言", "Lang"))+"  "+
		th.MutedStyle().Render(i18n.PrefLabel(s.deps.Config.UI.Language, loc)+"  "+i18n.Text(loc, "(f3 切换)", "(f3 change)")))

	if s.notice != "" {
		lines = append(lines, "", th.LevelColorStyle(s.noticeLevel).Render(
			components.Truncate(s.notice, inner)))
	}
	if s.busy != "" {
		lines = append(lines, th.Title().Render(s.busy+"…"))
	}
	if len(s.log) > 0 {
		lines = append(lines, "", th.SubtleStyle().Render(i18n.Text(loc, "最近操作", "Recent")))
		for _, entry := range s.log {
			lines = append(lines, "  "+th.MutedStyle().Render(components.Truncate(entry, inner-2)))
		}
	}

	footer := i18n.Text(loc, "ctrl+l 登录并同步", "ctrl+l Sign In & Sync")
	if s.status.HasSession {
		footer = i18n.Text(loc, "ctrl+s 同步 · ctrl+x 退出", "ctrl+s Sync · ctrl+x Sign Out")
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Info,
		Title:    i18n.Text(loc, "同步状态", "Sync Status"),
		Subtitle: i18n.Text(loc, "与图形界面共用同一份缓存", "Shared cache with Desktop"),
		Level:    s.cardLevel(),
		Body:     strings.Join(lines, "\n"),
		Footer:   footer,
		Width:    width,
		Height:   height,
	}.Render(th)
}

// sessionLabel 返回会话状态短标签。
func (s *Sync) sessionLabel() string {
	loc := s.deps.Locale()
	switch {
	case s.deps.Sync == nil:
		return i18n.Text(loc, "不可用", "Unavailable")
	case s.status.HasSession && s.status.Source == "gui":
		return i18n.Text(loc, "可用（来自图形界面）", "Active (from Desktop)")
	case s.status.HasSession:
		return i18n.Text(loc, "可用", "Active")
	default:
		return i18n.Text(loc, "未登录", "Not signed in")
	}
}

// sessionLevel 把会话状态映射成颜色级别。
func (s *Sync) sessionLevel() string {
	if s.status.HasSession {
		return "ok"
	}
	return "warn"
}

// cardLevel 把会话状态映射成卡片级别。
func (s *Sync) cardLevel() string {
	if s.status.HasSession {
		return "ok"
	}
	return "warn"
}

// statusLine 是窄屏下的状态摘要。
func (s *Sync) statusLine() string {
	return "会话：" + s.sessionLabel()
}
