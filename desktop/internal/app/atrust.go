package app

import (
	"context"
	"errors"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/atrust"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/config"
	"github.com/egoist/mygo/ui"
)

// ATrustState 持有桌面端aTrust 2.0（WebProxy）连接状态与交互登录表单。
type ATrustState struct {
	Username        string
	Password        string
	ShowPassword    bool
	Captcha         string
	NeedCaptcha     bool
	CaptchaBytes    []byte
	CaptchaBitmap   *ui.Bitmap
	NeedMFA         bool
	MFA             *atrust.MFAChallenge
	SMSCode         string
	SMSSent         bool
	SMSMessage      string
	SMSCooldown     int
	SkipTmpReAuth   bool
	FallbackBrowser bool
	Busy            bool
	SendingSMS      bool
	Checking        bool
	Connected       bool
	HasPortal       bool
	HasWebProxy     bool
	StatusText      string
	Error           string
	Challenge       *atrust.LoginChallenge

	client         *atrust.Client
	captchaSeq     uint64
	smsCooldownSeq uint64
}

func (s *State) initATrust() {
	s.ATrust.SkipTmpReAuth = true
	s.RefreshATrustStatus()
	if s.ATrust.Username == "" {
		s.ATrust.Username = strings.TrimSpace(s.Login.Username)
	}
	if s.ConnectionMode() == config.ConnectionModeATrust && s.ATrust.HasWebProxy && !s.DisableIO {
		s.verifyATrustOnStartup()
	}
}

func (s *State) markATrustDisconnected(reason string) {
	if s == nil {
		return
	}
	if gw := s.Campus.ATrustSession(); gw != nil {
		gw.Clear()
	}
	if s.Browser != nil {
		s.Browser.ClearATrustSession()
	}
	s.ATrust.Connected = false
	s.ATrust.HasPortal = false
	s.ATrust.HasWebProxy = false
	s.clearATrustTransientForm(true)
	if s.ConnectionMode() == config.ConnectionModeATrust {
		s.invalidateLoginCaptcha()
	}
	if reason != "" {
		s.ATrust.Error = reason
		s.Toast(reason)
	}
}

func (s *State) verifyATrustOnStartup() {
	s.ATrust.Checking = true
	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		info, err := client.CheckOnline(ctx)
		online := err == nil && info != nil && info.IsOnline
		if err == nil && !online {
			_ = client.Logout(ctx)
		}
		s.Dispatch(func() {
			s.ATrust.Checking = false
			if err != nil {
				s.ATrust.Error = "暂时无法验证校园通道，请重试"
				return
			}
			if online {
				s.RefreshATrustStatus()
				s.ATrust.Connected = true
				s.ATrust.HasWebProxy = info.HasWebProxy
				if s.Browser != nil {
					s.Browser.SyncATrustSession()
				}
				// Startup must not lose the previously enabled silent-login path
				// just because the gateway check completed asynchronously.
				s.TrySilentLogin()
			} else if s.ConnectionMode() == config.ConnectionModeATrust {
				s.markATrustDisconnected("aTrust 会话已过期，请重新连接")
			}
		})
	})
}

func (s *State) atrustClient() *atrust.Client {
	if s.ATrust.client == nil {
		s.ATrust.client = s.Campus.ATrustClient("desktop")
	}
	return s.ATrust.client
}

func (s *State) shouldRefreshLoginCaptcha() bool {
	onLoginContext := s.NavID == "login" || s.QuickLoginOpen
	return onLoginContext && !s.DisableIO && !s.Login.Submitting && !s.Login.SyncRetry && s.LoginTransportReady()
}

// ConnectionMode 返回当前教务连接模式：direct / atrust / custom。
func (s *State) ConnectionMode() string {
	return s.Config.AcademicConnectionMode()
}

// RefreshATrustStatus 从共享 atrust-session.json 刷新内存中的网关连接状态。
func (s *State) RefreshATrustStatus() {
	if s == nil || s.Campus == nil {
		return
	}
	st := s.Campus.ATrustStatus()
	s.ATrust.Connected = st.Connected
	s.ATrust.HasPortal = st.HasPortal
	s.ATrust.HasWebProxy = st.HasWebProxy
	if st.Username != "" && strings.TrimSpace(s.ATrust.Username) == "" {
		s.ATrust.Username = st.Username
	}
}

// SetConnectionMode 切换教务连接模式（校园网直连 / aTrust / 自定义地址）。
func (s *State) SetConnectionMode(mode string) {
	if s.ConnectionChangeLocked() {
		s.Toast("请等待当前认证或同步结束")
		return
	}
	if mode != s.ConnectionMode() {
		s.Login.ShowPassword = false
		s.invalidateLoginCaptcha()
		s.clearATrustTransientForm(true)
		s.Login.Error = ""
	}
	s.Login.PendingCustomBase = false
	s.Login.ShowConnectionDetails = false
	switch mode {
	case config.ConnectionModeDirect:
		s.Login.ShowAdvanced = false
		s.Settings.ShowCustomBase = false
		if err := s.ApplyAcademicBase(campus.OfficialBaseURL, true); err != nil {
			s.Login.Error = err.Error()
			return
		}
		if s.NavID != "login" {
			s.Toast("已切换为校园网直连")
		}
		if s.shouldRefreshLoginCaptcha() {
			s.RefreshCaptcha()
		}
	case config.ConnectionModeATrust:
		s.Login.ShowAdvanced = false
		s.Settings.ShowCustomBase = false
		if err := s.ApplyAcademicBase(campus.ATrustBaseURL, true); err != nil {
			s.Login.Error = err.Error()
			return
		}
		s.RefreshATrustStatus()
		if s.ATrust.Username == "" && s.Login.Username != "" {
			s.ATrust.Username = s.Login.Username
		}
		if s.ATrust.Connected {
			if s.NavID != "login" {
				s.Toast("已切换为 aTrust（网关已连接）")
			}
			if s.shouldRefreshLoginCaptcha() {
				s.RefreshCaptcha()
			}
		} else {
			if s.NavID != "login" {
				s.Toast("已切换为 aTrust，请先完成校园 VPN 认证")
			}
		}
	case config.ConnectionModeCustom:
		if s.NavID == "login" || s.QuickLoginOpen {
			s.Login.PendingCustomBase = true
			s.Login.ShowPassword = false
			s.invalidateLoginCaptcha()
		}
		s.Login.ShowAdvanced = true
		s.Settings.ShowCustomBase = true
	}
}

// SubmitATrustPassword 使用统一身份认证学工号与密码发起 aTrust 无客户端登录。
func (s *State) SubmitATrustPassword() {
	if s.ConnectionChangeLocked() {
		return
	}
	user := strings.TrimSpace(s.ATrust.Username)
	if user == "" {
		user = strings.TrimSpace(s.Login.Username)
		s.ATrust.Username = user
	}
	pass := s.ATrust.Password
	if user == "" || pass == "" {
		s.ATrust.Error = "请填写统一身份认证学工号和密码"
		return
	}
	captcha := strings.TrimSpace(s.ATrust.Captcha)
	ch := s.ATrust.Challenge

	s.ATrust.Busy = true
	s.ATrust.captchaSeq++
	s.ATrust.Error = ""
	s.ATrust.FallbackBrowser = false
	s.ATrust.StatusText = "正在连接统一身份认证并校验 aTrust…"

	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 35*time.Second)
		defer cancel()
		out, err := client.SubmitPassword(ctx, ch, user, pass, captcha)
		var capBmp *ui.Bitmap
		if out != nil && len(out.CaptchaImage) > 0 {
			capBmp, _ = ui.DecodeBitmap(out.CaptchaImage)
		}
		s.Dispatch(func() {
			s.ATrust.Busy = false
			s.ATrust.StatusText = ""
			if err != nil {
				if out != nil {
					if out.Challenge != nil {
						s.ATrust.Challenge = out.Challenge
					}
					if out.Status == atrust.StatusNeedCaptcha || len(out.CaptchaImage) > 0 {
						s.ATrust.NeedCaptcha = true
						s.ATrust.CaptchaBytes = out.CaptchaImage
						s.ATrust.CaptchaBitmap = capBmp
						s.ATrust.Captcha = ""
						s.ATrust.captchaSeq++
					}
					if out.Status == atrust.StatusFallbackBrowser {
						s.ATrust.FallbackBrowser = true
					}
				}
				s.ATrust.Error = err.Error()
				return
			}
			s.applyATrustOutcome(out, capBmp)
		})
	})
}

// RefreshATrustCaptcha 刷新统一身份认证图片验证码。
func (s *State) RefreshATrustCaptcha() {
	if s.ATrust.Busy || !s.ATrust.NeedCaptcha || s.ATrust.Connected || s.ATrust.NeedMFA {
		return
	}
	s.ATrust.captchaSeq++
	seq := s.ATrust.captchaSeq
	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		raw, _, err := client.FetchCaptcha(ctx)
		var bmp *ui.Bitmap
		if err == nil && len(raw) > 0 {
			bmp, _ = ui.DecodeBitmap(raw)
		}
		s.Dispatch(func() {
			// 若请求期间状态已切换（例如登录完成、进入 MFA、已断开或发起了更新请求），丢弃过期结果。
			if s.ATrust.captchaSeq != seq || !s.ATrust.NeedCaptcha || s.ATrust.Connected || s.ATrust.NeedMFA || s.ATrust.Busy {
				return
			}
			if err != nil {
				s.ATrust.Error = err.Error()
				return
			}
			s.ATrust.CaptchaBytes = raw
			s.ATrust.CaptchaBitmap = bmp
			s.ATrust.Captcha = ""
		})
	})
}

// SendATrustSMSCode 触发统一身份认证短信验证码下发。
func (s *State) SendATrustSMSCode() {
	if s.ATrust.Busy || s.ATrust.SendingSMS || s.ATrust.SMSCooldown > 0 || s.ATrust.MFA == nil {
		return
	}
	mfa := s.ATrust.MFA
	s.ATrust.SendingSMS = true
	s.ATrust.Error = ""
	s.ATrust.SMSMessage = "正在发送短信验证码…"

	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 25*time.Second)
		defer cancel()
		res, err := client.SendSMSCode(ctx, mfa)
		s.Dispatch(func() {
			s.ATrust.SendingSMS = false
			if err != nil {
				s.ATrust.SMSMessage = ""
				s.ATrust.Error = err.Error()
				return
			}
			s.ATrust.SMSSent = true
			if res.Mobile != "" {
				s.ATrust.SMSMessage = res.Message + "（" + res.Mobile + "）"
			} else {
				s.ATrust.SMSMessage = res.Message
			}
			cooldown := res.CooldownSeconds
			if cooldown <= 0 {
				cooldown = 120
			}
			s.startATrustSMSCooldown(cooldown)
			s.Toast(s.ATrust.SMSMessage)
		})
	})
}

func (s *State) startATrustSMSCooldown(seconds int) {
	if seconds <= 0 {
		s.ATrust.SMSCooldown = 0
		return
	}
	s.ATrust.smsCooldownSeq++
	seq := s.ATrust.smsCooldownSeq
	s.ATrust.SMSCooldown = seconds
	s.runAsync(func() {
		ticker := time.NewTicker(time.Second)
		defer ticker.Stop()
		for range ticker.C {
			stop := false
			done := make(chan struct{})
			s.Dispatch(func() {
				if s.ATrust.smsCooldownSeq != seq || s.ATrust.SMSCooldown <= 1 || !s.ATrust.NeedMFA || s.ATrust.Connected {
					if s.ATrust.smsCooldownSeq == seq {
						s.ATrust.SMSCooldown = 0
					}
					stop = true
				} else {
					s.ATrust.SMSCooldown--
				}
				close(done)
			})
			<-done
			if stop {
				return
			}
		}
	})
}

// CancelATrustMFA 退出短信二次验证步骤，返回账号密码表单。
func (s *State) CancelATrustMFA() {
	if s.ATrust.Busy || s.ATrust.SendingSMS {
		return
	}
	s.ATrust.NeedMFA = false
	s.ATrust.MFA = nil
	s.ATrust.SMSCode = ""
	s.ATrust.SMSSent = false
	s.ATrust.SendingSMS = false
	s.ATrust.SMSMessage = ""
	s.ATrust.SMSCooldown = 0
	s.ATrust.smsCooldownSeq++
	s.ATrust.Challenge = nil
	s.ATrust.Error = ""
}

// SubmitATrustSMSCode 提交短信验证码并完成 aTrust 网关接入。
func (s *State) SubmitATrustSMSCode() {
	if s.ATrust.Busy || s.ATrust.SendingSMS || s.ATrust.MFA == nil {
		return
	}
	code := strings.TrimSpace(s.ATrust.SMSCode)
	if code == "" {
		s.ATrust.Error = "请输入短信验证码"
		return
	}
	mfa := s.ATrust.MFA
	skip := s.ATrust.SkipTmpReAuth
	s.ATrust.Busy = true
	s.ATrust.Error = ""
	s.ATrust.StatusText = "正在校验短信验证码并换取 WebProxy 通票…"

	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 40*time.Second)
		defer cancel()
		out, err := client.SubmitSMSCode(ctx, mfa, code, skip)
		s.Dispatch(func() {
			s.ATrust.Busy = false
			s.ATrust.StatusText = ""
			if err != nil {
				s.ATrust.Error = err.Error()
				return
			}
			s.applyATrustOutcome(out, nil)
		})
	})
}

func (s *State) clearATrustTransientForm(clearPassword bool) {
	if clearPassword {
		s.ATrust.Password = ""
		s.ATrust.ShowPassword = false
	}
	s.ATrust.Captcha = ""
	s.ATrust.CaptchaBytes = nil
	s.ATrust.CaptchaBitmap = nil
	s.ATrust.NeedCaptcha = false
	s.ATrust.NeedMFA = false
	s.ATrust.MFA = nil
	s.ATrust.SMSCode = ""
	s.ATrust.SMSSent = false
	s.ATrust.SendingSMS = false
	s.ATrust.SMSMessage = ""
	s.ATrust.SMSCooldown = 0
	s.ATrust.smsCooldownSeq++
	s.ATrust.Challenge = nil
	s.ATrust.FallbackBrowser = false
	s.ATrust.captchaSeq++
}

func (s *State) applyATrustOutcome(out *atrust.LoginOutcome, capBmp *ui.Bitmap) {
	if out == nil {
		return
	}
	switch out.Status {
	case atrust.StatusDone:
		s.clearATrustTransientForm(true)
		s.ATrust.Error = ""
		s.RefreshATrustStatus()
		if s.Login.Username == "" && s.ATrust.Username != "" {
			s.Login.Username = s.ATrust.Username
		}
		if !s.Config.UsingATrust() {
			_ = s.ApplyAcademicBase(campus.ATrustBaseURL, true)
		}
		if s.Browser != nil {
			s.Browser.SyncATrustSession()
		}
		if s.Login.SyncRetry && s.LoginTransportReady() {
			s.RetryLoginSync()
		} else if s.shouldRefreshLoginCaptcha() {
			s.Toast("aTrust 校园通道已连接，正在获取教务验证码…")
			s.RefreshCaptcha()
		} else {
			s.Toast("aTrust 校园通道已连接")
		}

	case atrust.StatusNeedCaptcha:
		s.ATrust.Challenge = out.Challenge
		s.ATrust.NeedCaptcha = true
		s.ATrust.CaptchaBytes = out.CaptchaImage
		s.ATrust.CaptchaBitmap = capBmp
		s.ATrust.Captcha = ""
		s.ATrust.captchaSeq++
		s.ATrust.Error = out.Message

	case atrust.StatusNeedMFA:
		s.ATrust.NeedCaptcha = false
		s.ATrust.Captcha = ""
		s.ATrust.CaptchaBytes = nil
		s.ATrust.CaptchaBitmap = nil
		s.ATrust.captchaSeq++
		s.ATrust.NeedMFA = true
		s.ATrust.MFA = out.MFA
		s.ATrust.SMSCode = ""
		s.ATrust.SMSSent = false
		s.ATrust.SMSMessage = ""
		s.ATrust.Error = ""
		if out.MFA != nil && out.MFA.MaskedPhone != "" {
			s.ATrust.StatusText = "需短信验证：" + out.MFA.MaskedPhone
		}
		s.Toast("统一身份认证需要短信验证码，请点击「发送短信验证码」")

	case atrust.StatusFallbackBrowser:
		s.ATrust.FallbackBrowser = true
		s.ATrust.Error = out.Message
	}
}

// CheckATrustOnline 联网检查当前保存的 aTrust 网关会话是否仍在线。
func (s *State) CheckATrustOnline() {
	if s.ConnectionChangeLocked() {
		return
	}
	s.ATrust.Checking = true
	s.ATrust.Error = ""
	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		info, err := client.CheckOnline(ctx)
		if err == nil && (info == nil || !info.IsOnline) {
			_ = client.Logout(ctx)
		}
		s.Dispatch(func() {
			s.ATrust.Checking = false
			if err != nil {
				s.ATrust.Error = err.Error()
				s.Toast("检查 aTrust 状态失败：" + err.Error())
				return
			}
			if info != nil && info.IsOnline {
				s.RefreshATrustStatus()
				s.ATrust.Connected = true
				s.ATrust.HasWebProxy = info.HasWebProxy
				if s.Browser != nil {
					s.Browser.SyncATrustSession()
				}
				s.Toast("aTrust 校园 VPN 当前在线")
			} else {
				s.markATrustDisconnected("aTrust 会话已过期，请重新连接")
			}
		})
	})
}

// DisconnectATrust 断开 aTrust 网关连接并清空本地 atrust-session.json（不清除教务本地缓存）。
func (s *State) DisconnectATrust() {
	if s.ConnectionChangeLocked() {
		return
	}
	s.ATrust.Busy = true
	s.ATrust.Error = ""
	client := s.atrustClient()
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		err := client.Logout(ctx)
		s.Dispatch(func() {
			s.ATrust.Busy = false
			if err != nil {
				s.RefreshATrustStatus()
				s.ATrust.Error = "断开 aTrust 失败：" + err.Error()
				s.Toast(s.ATrust.Error)
				return
			}
			s.ATrust.Connected = false
			s.ATrust.HasPortal = false
			s.ATrust.HasWebProxy = false
			s.clearATrustTransientForm(true)
			if s.Config.UsingATrust() {
				s.invalidateLoginCaptcha()
			}
			if s.Browser != nil {
				s.Browser.ClearATrustSession()
			}
			s.Toast("已断开 aTrust 校园 VPN")
		})
	})
}

// OpenATrustBrowserLogin 打开内置浏览器登录 aTrust 门户（非短信验证或网关变更时的兜底入口）。
func (s *State) OpenATrustBrowserLogin() {
	if s.ConnectionChangeLocked() {
		return
	}
	s.ATrust.FallbackBrowser = true
	if s.Browser == nil {
		s.OpenInSystemBrowser(atrust.DefaultPortalOrigin)
		return
	}
	if err := s.Browser.OpenATrustPortal(); err != nil {
		s.OpenInSystemBrowser(atrust.DefaultPortalOrigin)
		s.Toast("当前平台未启用内置 WebView，已在系统浏览器打开 aTrust 门户")
		return
	}
	s.Toast("请在内置浏览器完成 aTrust 登录，登录后返回点击「同步浏览器登录态」或自动检测")
}

// SyncATrustFromBrowser 从内置浏览器捕获 aTrust 网关 Cookie，并在必要时补换 sdp_user_token。
func (s *State) SyncATrustFromBrowser() {
	if s.ConnectionChangeLocked() {
		return
	}
	if s.Browser != nil {
		s.Browser.CaptureCookies()
	}
	s.RefreshATrustStatus()
	if !s.ATrust.Connected {
		s.Toast("尚未在内置浏览器中检测到有效的 aTrust 登录态")
		return
	}
	if s.ATrust.HasWebProxy {
		if !s.Config.UsingATrust() {
			_ = s.ApplyAcademicBase(campus.ATrustBaseURL, true)
		}
		if s.Login.SyncRetry && s.LoginTransportReady() {
			s.RetryLoginSync()
		} else if s.shouldRefreshLoginCaptcha() {
			s.Toast("已从内置浏览器导入 aTrust 登录态")
			s.RefreshCaptcha()
		} else {
			s.Toast("已从内置浏览器导入 aTrust 登录态")
		}
		return
	}
	// 已捕获到门户 sid，但还没访问教务泛域名换取 sdp_user_token：自动换票
	client := s.atrustClient()
	s.ATrust.Busy = true
	s.runAsync(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		err := client.EnsureWebProxyToken(ctx)
		s.Dispatch(func() {
			s.ATrust.Busy = false
			s.RefreshATrustStatus()
			if err != nil {
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Error = "尚未完成 aTrust 登录，请确认已在内置浏览器进入门户首页"
				} else {
					s.ATrust.Error = err.Error()
				}
				return
			}
			if !s.Config.UsingATrust() {
				_ = s.ApplyAcademicBase(campus.ATrustBaseURL, true)
			}
			s.Toast("已从内置浏览器接管 aTrust 通道")
			if s.Login.SyncRetry && s.LoginTransportReady() {
				s.RetryLoginSync()
			} else if s.shouldRefreshLoginCaptcha() {
				s.RefreshCaptcha()
			}
		})
	})
}

func (s *State) onBrowserATrustCookiesCaptured(cookies []atrust.StoredCookie) {
	if s == nil || s.Campus == nil || len(cookies) == 0 {
		return
	}
	gw := s.Campus.ATrustSession()
	if gw == nil {
		return
	}
	s.Dispatch(func() {
		if s.Login.Submitting || s.Syncing || !s.Config.UsingATrust() {
			return
		}
		wasConnected := s.ATrust.Connected && s.ATrust.HasWebProxy
		_ = gw.ImportCookies(cookies, s.ATrust.Username, "desktop-webview")
		s.RefreshATrustStatus()
		if !wasConnected && s.ATrust.Connected && s.ATrust.HasWebProxy {
			s.ATrust.FallbackBrowser = false
			s.ATrust.Error = ""
			if !s.Config.UsingATrust() {
				_ = s.ApplyAcademicBase(campus.ATrustBaseURL, true)
			}
			s.Toast("已自动从内置浏览器同步 aTrust 登录态")
			if s.Login.SyncRetry && s.LoginTransportReady() {
				s.RetryLoginSync()
			} else if s.shouldRefreshLoginCaptcha() {
				s.RefreshCaptcha()
			}
		}
	})
}
