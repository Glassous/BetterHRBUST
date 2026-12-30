package screens

import (
	"context"
	"fmt"
	"strings"
	"time"

	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// atrustEventMsg 是终端内 aTrust 网关认证流程的异步回执。
type atrustEventMsg struct {
	kind    string
	err     error
	outcome *atrust.LoginOutcome
	sms     *atrust.SMSResult
	online  *atrust.OnlineInfo
	image   []byte
}

func (m atrustEventMsg) Target() ui.ID { return ui.ScreenSync }

// HandleEsc 在处于语言选择器或 aTrust 子面板时优先消费 esc。
func (s *Sync) HandleEsc() (bool, tea.Cmd) {
	if s.langPickerOpen {
		s.langPickerOpen = false
		return true, nil
	}
	if !s.atrustMode {
		return false, nil
	}
	_, cmd := s.toggleATrustPanel()
	return true, cmd
}

func (s *Sync) clearATrustCaptcha() {
	s.atrustCaptcha = nil
	s.atrustCaptchaRaw = nil
	s.atrustCaptchaFormat = ""
	s.atrustCaptchaHint = ""
	s.atrustCapLoading = false
}

func (s *Sync) clearATrustPassword() {
	if s.atrustMFA != nil {
		return
	}
	if len(s.atrustFields) >= 2 {
		s.atrustFields[1].value = ""
	}
}

// toggleATrustPanel 在教务登录表单与校外 aTrust 网关认证面板间切换。
// 仅切换 UI 状态，不在切换瞬间覆盖用户的教务地址配置或 --base-url。
func (s *Sync) toggleATrustPanel() (ui.Screen, tea.Cmd) {
	if s.busy != "" {
		return s, nil
	}
	s.atrustMode = !s.atrustMode
	if s.atrustMode {
		s.initATrustForm()
		s.setNotice("已进入校外 aTrust 认证模式（f2 / esc 返回教务登录）", "info")
		return s, nil
	}
	s.clearATrustPassword()
	s.clearATrustCaptcha()
	s.setNotice("已返回教务登录表单", "info")
	return s, nil
}

func (s *Sync) initATrustForm() {
	if s.atrustFields == nil {
		user := strings.TrimSpace(s.fields[0].value)
		if user == "" && s.deps.Sync != nil {
			user = strings.TrimSpace(s.deps.Sync.ATrustStatus().Username)
		}
		s.atrustFields = []syncField{
			{label: "学工号", value: user},
			{label: "统一密码", secret: true},
		}
	} else if s.atrustFields[0].value == "" && s.fields[0].value != "" {
		s.atrustFields[0].value = s.fields[0].value
	}
	if s.atrustFocus >= len(s.atrustFields) {
		s.atrustFocus = 0
	}
}

func (s *Sync) atrustClient() *atrust.Client {
	if s.atrustCli == nil && s.deps.Sync != nil {
		s.atrustCli = s.deps.Sync.ATrustClient("tui")
	}
	return s.atrustCli
}

func (s *Sync) handleATrustKey(keyMsg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	switch keyMsg.String() {
	case "f2", "esc":
		return s.toggleATrustPanel()
	case "ctrl+k":
		if s.busy != "" || s.atrustClient() == nil {
			return s, nil
		}
		s.busy = "断开 aTrust"
		cli := s.atrustClient()
		return s, func() tea.Msg {
			ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
			defer cancel()
			return atrustEventMsg{kind: "logout", err: cli.Logout(ctx)}
		}
	case "ctrl+d":
		if s.atrustMFA != nil && s.busy == "" && s.atrustClient() != nil {
			s.busy = "发送短信"
			mfa := s.atrustMFA
			cli := s.atrustClient()
			return s, func() tea.Msg {
				ctx, cancel := context.WithTimeout(context.Background(), 25*time.Second)
				defer cancel()
				res, err := cli.SendSMSCode(ctx, mfa)
				return atrustEventMsg{kind: "sms_send", sms: res, err: err}
			}
		}
		return s, nil
	case "ctrl+n":
		if s.atrustNeedCap && !s.atrustCapLoading && s.busy == "" && s.atrustClient() != nil {
			s.atrustCapLoading = true
			s.atrustCaptchaHint = "正在刷新认证验证码…"
			cli := s.atrustClient()
			return s, func() tea.Msg {
				ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
				defer cancel()
				raw, _, err := cli.FetchCaptcha(ctx)
				return atrustEventMsg{kind: "cas_captcha", image: raw, err: err}
			}
		}
		return s, nil
	case "ctrl+o":
		if !s.atrustNeedCap {
			return s, nil
		}
		path, err := s.openATrustCaptcha()
		if err != nil {
			s.setNotice("打开认证验证码失败："+err.Error(), "fail")
			return s, nil
		}
		s.setNotice("认证验证码已用系统看图器打开："+path, "info")
		return s, nil
	case "ctrl+g":
		s.zoom = s.zoom%3 + 1
		s.setNotice(fmt.Sprintf("验证码缩放：%d×", s.zoom), "info")
		return s, nil
	case "up", "shift+tab", "backtab":
		if len(s.atrustFields) > 0 {
			s.atrustFocus = (s.atrustFocus - 1 + len(s.atrustFields)) % len(s.atrustFields)
		}
		return s, nil
	case "down", "tab":
		if len(s.atrustFields) > 0 {
			s.atrustFocus = (s.atrustFocus + 1) % len(s.atrustFields)
		}
		return s, nil
	case "enter":
		if s.atrustFocus < len(s.atrustFields)-1 {
			s.atrustFocus++
			return s, nil
		}
		return s.submitATrustStep()
	case "backspace", "ctrl+h":
		if len(s.atrustFields) > 0 {
			v := []rune(s.atrustFields[s.atrustFocus].value)
			if len(v) > 0 {
				s.atrustFields[s.atrustFocus].value = string(v[:len(v)-1])
			}
		}
		return s, nil
	}
	if text := keyMsg.String(); isTypedText(text) && len(s.atrustFields) > 0 {
		if text == "space" {
			text = " "
		}
		s.atrustFields[s.atrustFocus].value += text
	}
	return s, nil
}

func (s *Sync) submitATrustStep() (ui.Screen, tea.Cmd) {
	cli := s.atrustClient()
	if cli == nil || s.busy != "" {
		return s, nil
	}
	if s.atrustMFA != nil {
		code := strings.TrimSpace(s.atrustFields[0].value)
		if code == "" {
			s.setNotice("请输入短信验证码（按 ctrl+d 发送）", "warn")
			return s, nil
		}
		s.busy = "验证短信码"
		mfa := s.atrustMFA
		return s, func() tea.Msg {
			ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
			defer cancel()
			out, err := cli.SubmitSMSCode(ctx, mfa, code, true)
			return atrustEventMsg{kind: "step", outcome: out, err: err}
		}
	}

	user := strings.TrimSpace(s.atrustFields[0].value)
	pass := s.atrustFields[1].value
	captcha := ""
	if len(s.atrustFields) >= 3 {
		captcha = strings.TrimSpace(s.atrustFields[2].value)
	}
	if user == "" || pass == "" {
		s.setNotice("请完整填写统一身份认证学工号与密码", "warn")
		return s, nil
	}
	s.busy = "连接 aTrust"
	ch := s.atrustCh
	return s, func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 35*time.Second)
		defer cancel()
		out, err := cli.SubmitPassword(ctx, ch, user, pass, captcha)
		return atrustEventMsg{kind: "step", outcome: out, err: err}
	}
}

func (s *Sync) handleATrustEvent(ev atrustEventMsg) (ui.Screen, tea.Cmd) {
	// cas_captcha 使用独立的 atrustCapLoading 标记，绝不误清 s.busy。
	if ev.kind == "cas_captcha" {
		s.atrustCapLoading = false
		if !s.atrustNeedCap || !s.atrustMode {
			return s, nil
		}
		if ev.err != nil {
			s.atrustCaptchaHint = "刷新认证验证码失败：" + ev.err.Error()
			s.setNotice(s.atrustCaptchaHint, "fail")
			return s, nil
		}
		if img, format, err := decodeImage(ev.image); err == nil {
			s.atrustCaptcha = img
			s.atrustCaptchaRaw = ev.image
			s.atrustCaptchaFormat = format
			s.atrustCaptchaHint = ""
		} else {
			s.atrustCaptcha = nil
			s.atrustCaptchaRaw = nil
			s.atrustCaptchaHint = "认证验证码图片无法识别，按 ctrl+n 重试"
		}
		return s, nil
	}

	s.busy = ""
	s.refreshStatus()

	switch ev.kind {
	case "logout":
		s.atrustMFA = nil
		s.atrustCh = nil
		s.atrustNeedCap = false
		s.clearATrustCaptcha()
		s.atrustFields = nil
		s.initATrustForm()
		if ev.err != nil {
			s.setNotice("断开 aTrust 失败："+ev.err.Error(), "fail")
		} else {
			s.appendLog("已断开 aTrust VPN")
			s.setNotice("已断开 aTrust 校园 VPN", "info")
		}
		return s, nil

	case "sms_send":
		if ev.err != nil {
			s.setNotice("发送短信失败："+ev.err.Error(), "fail")
			return s, nil
		}
		msg := ev.sms.Message
		if ev.sms.Mobile != "" {
			msg += "（" + ev.sms.Mobile + "）"
		}
		s.setNotice(msg+"，请输入 6 位短信码后回车", "ok")
		s.appendLog("已发送 aTrust 短信验证码")
		return s, nil

	case "step":
		if ev.err != nil {
			if ev.outcome != nil && ev.outcome.Challenge != nil {
				s.atrustCh = ev.outcome.Challenge
			}
			s.setNotice("aTrust 认证失败："+ev.err.Error(), "fail")
			return s, nil
		}
		if ev.outcome == nil {
			return s, nil
		}
		switch ev.outcome.Status {
		case atrust.StatusDone:
			s.atrustMode = false
			s.atrustMFA = nil
			s.atrustCh = nil
			s.atrustNeedCap = false
			s.clearATrustCaptcha()
			s.atrustFields = nil
			s.appendLog("aTrust 校园 VPN 已连接")
			s.setNotice("aTrust 已连接，正在获取教务验证码…", "ok")

			cmds := []tea.Cmd{
				s.captchaCmd(),
				func() tea.Msg { return ui.ToastMsg{Text: "aTrust 校园 VPN 已连接", Level: "ok"} },
			}
			// 仅在无 --base-url 覆盖且当前为直连模式时才切至 aTrust 地址，绝不覆盖自定义代理。
			if strings.TrimSpace(s.deps.Config.Academic.BaseURLOverride) == "" &&
				s.deps.Config.AcademicConnectionMode() == config.ConnectionModeDirect {
				updated := s.deps.Config
				updated.Academic.BaseURL = campus.ATrustBaseURL
				cmds = append([]tea.Cmd{func() tea.Msg {
					return ui.ApplyConfigMsg{Config: updated, Toast: "已切换为校外 aTrust 通道"}
				}}, cmds...)
			}
			return s, tea.Batch(cmds...)
		case atrust.StatusNeedCaptcha:
			s.atrustCh = ev.outcome.Challenge
			s.atrustNeedCap = true
			if len(s.atrustFields) < 3 {
				s.atrustFields = append(s.atrustFields, syncField{label: "认证码"})
			} else {
				s.atrustFields[2].value = ""
			}
			s.atrustFocus = 2
			if len(ev.outcome.CaptchaImage) > 0 {
				if img, format, err := decodeImage(ev.outcome.CaptchaImage); err == nil {
					s.atrustCaptcha = img
					s.atrustCaptchaRaw = ev.outcome.CaptchaImage
					s.atrustCaptchaFormat = format
					s.atrustCaptchaHint = ""
				} else {
					s.atrustCaptcha = nil
					s.atrustCaptchaRaw = nil
					s.atrustCaptchaHint = "认证验证码图片无法识别，按 ctrl+n 重试"
				}
			}
			s.setNotice(ev.outcome.Message, "warn")
			return s, nil
		case atrust.StatusNeedMFA:
			s.atrustMFA = ev.outcome.MFA
			s.atrustNeedCap = false
			s.clearATrustCaptcha()
			s.atrustFields = []syncField{{label: "短信码"}}
			s.atrustFocus = 0
			phone := ""
			if ev.outcome.MFA != nil && ev.outcome.MFA.MaskedPhone != "" {
				phone = "（" + ev.outcome.MFA.MaskedPhone + "）"
			}
			s.setNotice("需要短信二次验证"+phone+"：按 ctrl+d 发送短信码，输入后回车", "warn")
			return s, nil
		case atrust.StatusFallbackBrowser:
			s.setNotice(ev.outcome.Message+"（可在 BetterHRBUST 桌面端登录后自动共享给终端）", "fail")
			return s, nil
		}
	}
	return s, nil
}

func (s *Sync) renderATrustForm(th theme.Theme, width, height int) string {
	lines := make([]string, 0, len(s.atrustFields)+4)
	for index, field := range s.atrustFields {
		marker := "  "
		style := th.Body()
		if index == s.atrustFocus {
			marker = th.Glyphs.Selected + " "
			style = th.SelectedRow()
		}
		value := field.value
		if field.secret && value != "" && index != s.atrustFocus {
			value = strings.Repeat("*", minInt(len([]rune(value)), 24))
		}
		if index == s.atrustFocus {
			value += th.Glyphs.Cursor
		}
		if value == "" {
			value = " "
		}
		lines = append(lines, marker+th.SubtleStyle().Render(components.PadRight(field.label, 8))+
			style.Render(components.Truncate(value, maxInt(6, width-12))))
	}
	if s.atrustMFA != nil {
		hint := "按 ctrl+d 发送短信验证码，收到后输入 6 位码回车提交"
		if s.atrustMFA.MaskedPhone != "" {
			hint = "绑定手机 " + s.atrustMFA.MaskedPhone + " · 按 ctrl+d 发送短信码"
		}
		lines = append(lines, "", th.MutedStyle().Render(components.Truncate(hint, maxInt(10, width-4))))
	} else {
		lines = append(lines, "", th.MutedStyle().Render("直连 HTTPS 统一身份认证 · 仅保存网关通票"))
	}
	if s.atrustNeedCap && s.atrustCaptchaHint != "" {
		lines = append(lines, th.MutedStyle().Render(components.Truncate(s.atrustCaptchaHint, maxInt(10, width-4))))
	}
	footer := "enter 下一项/认证 · ctrl+k 断开 VPN · f2 返回教务"
	if s.atrustNeedCap {
		footer = "ctrl+n 换图 · ctrl+o 原图 · f2 返回教务"
	} else if s.atrustMFA != nil {
		footer = "ctrl+d 发短信 · enter 验证 · f2 返回"
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Profile,
		Title:    "校外 aTrust 校园 VPN 认证",
		Subtitle: "无客户端 WebProxy · 与桌面端共享 atrust-session.json",
		Level:    s.atrustCardLevel(),
		Body:     strings.Join(lines, "\n"),
		Footer:   footer,
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Sync) atrustStatusText() string {
	if s.deps.Sync == nil {
		return "校园网直连"
	}
	st := s.deps.Sync.ATrustStatus()
	if s.deps.Config.UsingATrust() {
		if st.Connected {
			if st.Username != "" {
				return "校外 aTrust（已连接 · " + st.Username + "）"
			}
			return "校外 aTrust（已连接）"
		}
		return "校外 aTrust（未连接，按 f2 登录）"
	}
	if st.Connected {
		return "校园网直连（aTrust 已就绪）"
	}
	return "校园网直连（f2 切校外 aTrust）"
}

func (s *Sync) atrustCardLevel() string {
	if s.deps.Sync != nil && s.deps.Sync.ATrustStatus().Connected {
		return "ok"
	}
	return "warn"
}
