package app

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/egoist/mygo/ui"
)

// Keep connection choices stable for every multi-request academic operation.
func (s *State) ConnectionChangeLocked() bool {
	return s.silentLoginRunning.Load() || s.Login.Submitting || s.Login.LoggingOut || s.Syncing || s.ATrust.Busy || s.ATrust.Checking || s.ATrust.SendingSMS
}
func (s *State) LoginTransportReady() bool {
	return !s.Login.PendingCustomBase && (!s.Config.UsingATrust() || (s.ATrust.Connected && s.ATrust.HasWebProxy && !s.ATrust.Busy && !s.ATrust.Checking))
}
func (s *State) LoginCaptchaReady() bool {
	return s.LoginTransportReady() && !s.Login.CaptchaLoading && s.Login.CaptchaBitmap != nil &&
		len(s.Login.CaptchaBytes) > 0 && s.Login.CaptchaBase == s.Campus.BaseURL()
}
func (s *State) LoginCanSubmit() bool {
	return !s.ConnectionChangeLocked() && !s.Login.SyncRetry && s.LoginCaptchaReady() &&
		strings.TrimSpace(s.Login.Username) != "" && strings.TrimSpace(s.Login.Password) != "" && strings.TrimSpace(s.Login.Captcha) != ""
}

func (s *State) invalidateLoginCaptcha() {
	if s.Login.captchaCancel != nil {
		s.Login.captchaCancel()
	}
	if s.Login.solveCancel != nil {
		s.Login.solveCancel()
	}
	s.Login.captchaCancel = nil
	s.Login.solveCancel = nil
	s.Login.captchaSeq++
	s.Login.CaptchaBytes = nil
	s.Login.CaptchaBitmap = nil
	s.Login.CaptchaBase = ""
	s.Login.Captcha = ""
	s.Login.CaptchaError = ""
	s.Login.CaptchaLoading = false
	s.Login.CaptchaAttempted = false
	s.Login.SolvingCaptcha = false
}

func (s *State) CancelLoginCaptcha() {
	s.invalidateLoginCaptcha()
	s.Login.CaptchaAttempted = true // explicit cancellation waits for manual retry
}
func (s *State) EnsureLoginCaptcha() {
	if !s.DisableIO && s.LoginTransportReady() && !s.ConnectionChangeLocked() && !s.Login.SyncRetry &&
		!s.Login.CaptchaAttempted && !s.LoginCaptchaReady() {
		s.RefreshCaptcha()
	}
}

// Changing a custom destination requires an explicit apply before requesting any
// challenge. Refresh/send never silently apply a draft server address.
func (s *State) ApplyLoginCustomAddress() {
	if s.ConnectionChangeLocked() {
		return
	}
	if err := s.ApplyAcademicBase(s.Login.CustomBaseURL, true); err != nil {
		s.Login.CaptchaError = err.Error()
		return
	}
	s.Login.PendingCustomBase = false
	s.Login.ShowAdvanced = false
	s.Login.ShowConnectionDetails = false
	s.Login.Error = ""
	s.RefreshCaptcha()
}

// RefreshCaptcha obtains one generation-bound challenge from the actual active
// transport. An older failed/cancelled request cannot install a stale image.
func (s *State) RefreshCaptcha() {
	if s.ConnectionChangeLocked() || s.Login.CaptchaLoading || s.Login.SyncRetry {
		return
	}
	if !s.LoginTransportReady() {
		return
	}
	s.invalidateLoginCaptcha()
	s.Login.CaptchaAttempted = true
	s.Login.CaptchaLoading = true
	seq, base := s.Login.captchaSeq, s.Campus.BaseURL()
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	s.Login.captchaCancel = cancel
	s.runAsync(func() {
		defer cancel()
		raw, err := s.Campus.Captcha(ctx)
		var bmp *ui.Bitmap
		if err == nil {
			bmp, err = ui.DecodeBitmap(raw)
		}
		s.Dispatch(func() {
			if seq != s.Login.captchaSeq || base != s.Campus.BaseURL() {
				return
			}
			s.Login.captchaCancel = nil
			s.Login.CaptchaLoading = false
			if err != nil {
				if errors.Is(err, campus.ErrVPNExpired) {
					s.ATrust.Connected = false
					s.ATrust.HasWebProxy = false
					s.Login.CaptchaError = "aTrust 已失效，请重新连接"
					s.ATrust.Error = s.Login.CaptchaError
				} else {
					s.Login.CaptchaError = "获取教务验证码失败：" + err.Error()
				}
				return
			}
			if bmp == nil {
				return
			}
			s.Login.CaptchaBytes, s.Login.CaptchaBitmap, s.Login.CaptchaBase = raw, bmp, base
			s.Login.CaptchaError = ""
			// 自动填充默认开启；验证码由内嵌模型在本机识别，不依赖 AI 配置
			if s.Config.Assist().AutoFillCaptcha {
				s.SolveLoginCaptcha()
			}
		})
	})
}

func (s *State) CancelLoginOperation() {
	if s.Login.Submitting && s.Login.loginCancel != nil {
		s.Login.StatusText = "正在取消，请稍候…"
		s.Login.loginCancel()
	}
}

func (s *State) SubmitLogin() {
	if s.ConnectionChangeLocked() || s.Login.SyncRetry {
		return
	}
	if !s.LoginTransportReady() {
		s.Login.Error = "请先完成当前接入方式的设置"
		return
	}
	if !s.LoginCaptchaReady() {
		s.Login.Error = "请先获取当前教务地址的验证码"
		s.EnsureLoginCaptcha()
		return
	}
	req := campus.LoginRequest{
		Username: strings.TrimSpace(s.Login.Username), Password: strings.TrimSpace(s.Login.Password),
		Captcha: strings.TrimSpace(s.Login.Captcha), Remember: s.Login.Remember,
	}
	if req.Username == "" || req.Password == "" || req.Captcha == "" {
		s.Login.Error = "请完整填写学号、密码和验证码"
		return
	}
	s.resetCampusPages()
	s.invalidateLoginCaptcha()
	s.Login.CaptchaAttempted = true
	s.Login.ShowPassword = false
	s.Login.Submitting = true
	s.Login.SyncingAfter = false
	s.Login.Error = ""
	s.Login.StatusText = "正在验证教务登录…"
	parent, cancel := context.WithCancel(context.Background())
	s.Login.loginCancel = cancel
	s.runAsync(func() {
		defer cancel()
		ctx, stop := context.WithTimeout(parent, 60*time.Second)
		res, err := s.Campus.Login(ctx, req)
		stop()
		if err != nil {
			s.Dispatch(func() {
				s.Login.loginCancel = nil
				s.Login.Submitting = false
				s.Login.StatusText = ""
				switch {
				case errors.Is(err, campus.ErrVPNExpired):
					s.ATrust.Connected = false
					s.ATrust.HasWebProxy = false
					s.Login.Error = "aTrust 已失效，请先重新连接"
					s.ATrust.Error = s.Login.Error
				case errors.Is(err, context.Canceled):
					s.Login.Error = "已取消本次登录"
				default:
					s.Login.Error = err.Error()
					s.RefreshCaptcha()
				}
			})
			return
		}
		s.Dispatch(func() {
			s.Login.SyncingAfter = true
			s.Login.SyncProgressDone, s.Login.SyncProgressTotal = 0, 0
			s.Login.AuthenticatedAccount = res.StudentNumber
			s.Login.StatusText = "教务已登录，正在同步课表、成绩和考试…"
			if !req.Remember {
				s.Login.Password = ""
			}
			s.ReloadSnapshot()
			if s.Browser != nil {
				s.Browser.SyncAcademicSession()
			}
		})
		s.runLoginSync(parent, res.StudentNumber)
	})
}

func (s *State) runLoginSync(parent context.Context, account string) {
	ctx, cancel := context.WithTimeout(parent, 90*time.Second)
	defer cancel()
	res, err := s.Campus.Sync(ctx, campus.SyncOptions{Account: account, OnProgress: func(done, total int) {
		s.Dispatch(func() {
			if !s.Login.Submitting || !s.Login.SyncingAfter || parent.Err() != nil {
				return
			}
			s.Login.SyncProgressDone, s.Login.SyncProgressTotal = done, total
			if done == total {
				s.Login.StatusText = "正在核对并保存同步结果…"
			} else {
				s.Login.StatusText = fmt.Sprintf("已处理 %d/%d 项 · 剩余 %d 项", done, total, total-done)
			}
		})
	}})
	s.Dispatch(func() {
		s.Login.loginCancel = nil
		s.Login.Submitting = false
		s.Login.SyncingAfter = false
		s.Login.StatusText = ""
		s.ReloadSnapshot()
		if err != nil || len(res.Failures) > 0 {
			s.Login.SyncRetry = true
			if errors.Is(err, context.Canceled) {
				s.Login.SyncIssue = "已取消同步，可以重试。"
			} else if err != nil {
				s.Login.SyncIssue = err.Error()
			} else {
				s.Login.SyncIssue = strings.Join(res.Failures, "；")
			}
			if errors.Is(err, campus.ErrVPNExpired) {
				s.ATrust.Connected = false
				s.ATrust.HasWebProxy = false
				s.ATrust.Error = "aTrust 已失效，重新连接后继续同步。"
			}
			// An invalid academic session requires authentication, rather than retrying
			// a permanently expired request with a stale account.
			if res.Expired || errors.Is(err, campus.ErrNoSession) || errors.Is(err, campus.ErrSessionExpired) {
				s.Login.SyncRetry = false
				s.Login.AuthenticatedAccount = ""
				s.Login.Error = "教务会话已失效，请重新登录"
				s.invalidateLoginAfterSync()
			}
			if s.NavID != "login" && !s.QuickLoginOpen {
				s.Navigate("login")
			}
			return
		}
		s.finishLoginFlow(true)
	})
}
func (s *State) invalidateLoginAfterSync() {
	s.invalidateLoginCaptcha()
	s.EnsureLoginCaptcha()
}
func (s *State) RetryLoginSync() {
	if s.ConnectionChangeLocked() || !s.Login.SyncRetry || !s.LoginTransportReady() {
		return
	}
	account := s.Login.AuthenticatedAccount
	if account == "" || s.Snapshot.Account() != account || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() {
		s.Login.SyncRetry = false
		s.Login.AuthenticatedAccount = ""
		s.Login.Error = "请重新登录当前教务账号"
		s.invalidateLoginAfterSync()
		return
	}
	s.Login.Submitting = true
	s.Login.SyncingAfter = true
	s.Login.SyncProgressDone, s.Login.SyncProgressTotal = 0, 0
	s.Login.StatusText = "正在重新同步教务数据…"
	parent, cancel := context.WithCancel(context.Background())
	s.Login.loginCancel = cancel
	s.runAsync(func() { defer cancel(); s.runLoginSync(parent, account) })
}
func (s *State) ContinueLoginWithCache() {
	if s.Login.Submitting || !s.Snapshot.HasData() || s.Snapshot.Account() != s.Login.AuthenticatedAccount {
		return
	}
	s.finishLoginFlow(false)
}
func (s *State) finishLoginFlow(synced bool) {
	account := s.Login.AuthenticatedAccount
	s.Login.SyncRetry = false
	s.Login.SyncIssue = ""
	s.Login.AuthenticatedAccount = ""
	if synced {
		s.Toast("登录并同步完成")
	} else {
		s.Toast("使用本机已有数据")
	}
	s.QuickLoginOpen = false
	s.QuickLoginPrompted = false
	s.Classroom.QuickLoginOpen = false
	s.Classroom.QuickLoginPrompted = false
	if s.NavID == "login" {
		s.Navigate("dashboard")
		if s.Snapshot.Account() == account && (synced || s.Snapshot.HasData()) {
			s.RestoreGuide(true)
		}
	} else {
		s.refreshCurrentPageAfterLogin()
	}
	s.ResumePendingOAuth()
}

func (s *State) RestartLoginAfterSync() {
	if s.ConnectionChangeLocked() {
		return
	}
	s.Login.SyncRetry = false
	s.Login.SyncIssue = ""
	s.Login.AuthenticatedAccount = ""
	s.Login.Error = ""
	s.invalidateLoginCaptcha()
	s.EnsureLoginCaptcha()
}
