package app

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/feedback"
	"github.com/Glassous/BetterHRBUST/core/oauth"
)

var defaultTrustedOrigins = []string{
	"https://hrbustnekohub.vodyanitsa.top",
}

// OAuthState 保存外部浏览器通过 betterhrbust:// 发起的学生身份授权会话。
// 不外显在侧边栏，仅在外部唤起时以全局弹窗形式出现。
type OAuthState struct {
	PendingReq        *oauth.AuthRequest
	Verifying         bool
	VerifyError       string
	UnauthDialogOpen  bool
	ConsentDialogOpen bool
	LiveIdentity      *campus.StudentIdentity
	GeneratedToken    string
	WaitingLogin      bool
	SourceBrowserExe  string
}

// HandleDeepLink 处理命令行或单实例唤醒传入的 betterhrbust:// 链接。
func (s *State) HandleDeepLink(raw string) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" || !strings.HasPrefix(strings.ToLower(trimmed), oauth.Scheme+"://") {
		return
	}
	// 在窗口置顶抢占焦点之前，先识别当前唤起方浏览器（或 Z 序最靠前的浏览器）。
	sourceBrowser := DetectSourceBrowserExe()
	req, err := oauth.ParseAuthURL(trimmed)
	if err != nil {
		s.Dispatch(func() {
			s.bringWindowToFront()
			s.Toast("无法处理外部身份认证请求：" + err.Error())
		})
		return
	}
	s.Dispatch(func() {
		s.bringWindowToFront()
		s.OAuth = OAuthState{
			PendingReq:       &req,
			SourceBrowserExe: sourceBrowser,
		}
		s.beginOAuthLiveCheck()
	})
}

func (s *State) bringWindowToFront() {
	if s.Win != nil && !s.Win.IsDestroyed() {
		s.Win.Restore()
		s.Win.Show()
		s.Win.Focus()
	}
}

// beginOAuthLiveCheck 强制绕过离线缓存，实时向教务在线验证登录状态并拉取非敏感学籍信息。
func (s *State) beginOAuthLiveCheck() {
	req := s.OAuth.PendingReq
	if req == nil || s.OAuth.Verifying {
		return
	}
	s.OAuth.Verifying = true
	s.OAuth.VerifyError = ""
	s.OAuth.UnauthDialogOpen = false
	s.OAuth.ConsentDialogOpen = false
	s.OAuth.LiveIdentity = nil
	s.OAuth.GeneratedToken = ""
	s.OAuth.WaitingLogin = false

	if s.DisableIO {
		s.OAuth.Verifying = false
		s.OAuth.UnauthDialogOpen = true
		return
	}

	reqCopy := *req
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()

		// 1. 绝不读取本地缓存，必须在线实时校验会话并拉取学籍信息
		id, err := s.Campus.LiveStudentIdentity(ctx)
		if err != nil {
			s.Dispatch(func() {
				s.OAuth.Verifying = false
				if errors.Is(err, campus.ErrSessionExpired) {
					s.OAuth.UnauthDialogOpen = true
					return
				}
				// 网络异常等情况也阻止离线放行，弹出未登录/无法核验提示
				s.OAuth.VerifyError = err.Error()
				s.OAuth.UnauthDialogOpen = true
			})
			return
		}

		// 2. 若带回调地址，从管理服务端拉取可信来源列表并校验（失败时回退内置默认可信域名）
		if reqCopy.RedirectURI != "" {
			origins := fetchTrustedOrigins(ctx)
			if err := oauth.IsTrustedRedirectURI(reqCopy.RedirectURI, origins); err != nil {
				s.Dispatch(func() {
					s.OAuth.Verifying = false
					s.OAuth.PendingReq = nil
					s.Toast("已拦截不受信任的回调来源：" + oauth.RedirectHost(reqCopy.RedirectURI))
				})
				return
			}
		}

		s.Dispatch(func() {
			s.OAuth.Verifying = false
			s.OAuth.LiveIdentity = &id
			s.OAuth.ConsentDialogOpen = true
		})
	}()
}

// ResumePendingOAuth 在用户完成教务登录后自动续接待处理的身份授权请求。
func (s *State) ResumePendingOAuth() {
	if s.NekoHub.View != nil {
		s.injectNekoHubBridge()
	}
	if s.OAuth.PendingReq != nil && s.OAuth.WaitingLogin {
		s.beginOAuthLiveCheck()
	}
	if s.NekoHub.PendingReq != nil && s.NekoHub.WaitingLogin {
		s.Navigate("nekohub")
		s.beginNekoHubLiveCheck()
	}
}

// GoToLoginForOAuth 关闭未登录拦截弹窗并跳转到登录页，保留待授权请求以便登录后自动续接。
func (s *State) GoToLoginForOAuth() {
	s.OAuth.UnauthDialogOpen = false
	s.OAuth.WaitingLogin = true
	s.Navigate("login")
}

// DismissOAuth 取消并清理当前的外部身份授权请求。
func (s *State) DismissOAuth() {
	s.OAuth = OAuthState{}
}

// ApproveOAuth 用户同意授权：签发短效 Ed25519 JWT 并回跳浏览器（若提供 redirect_uri）。
func (s *State) ApproveOAuth() {
	if s.OAuth.PendingReq == nil || s.OAuth.LiveIdentity == nil {
		return
	}
	priv, err := oauth.LoadSigningKey()
	if err != nil {
		s.OAuth.VerifyError = err.Error()
		s.Toast(err.Error())
		return
	}
	token, err := oauth.SignIdentityToken(*s.OAuth.PendingReq, *s.OAuth.LiveIdentity, priv, time.Now(), oauth.DefaultTokenTTL)
	if err != nil {
		s.OAuth.VerifyError = err.Error()
		s.Toast("签发认证凭证失败：" + err.Error())
		return
	}
	s.OAuth.GeneratedToken = token

	if s.OAuth.PendingReq.RedirectURI != "" {
		callbackURL, err := oauth.BuildCallbackURL(s.OAuth.PendingReq.RedirectURI, token, s.OAuth.PendingReq.State)
		if err != nil {
			s.OAuth.VerifyError = err.Error()
			s.Toast("构造回调链接失败：" + err.Error())
			return
		}
		if !OpenURLInBrowser(s.OAuth.SourceBrowserExe, callbackURL) {
			s.OpenInSystemBrowser(callbackURL)
		}
		s.OAuth = OAuthState{}
		s.Toast("已授权并返回浏览器完成认证")
		return
	}
	s.Toast("已生成授权凭证，可复制并粘贴至目标网页")
}

func fetchTrustedOrigins(ctx context.Context) []string {
	reqCtx, cancel := context.WithTimeout(ctx, 3*time.Second)
	defer cancel()

	endpoint := strings.TrimRight(feedback.DefaultOrigin, "/") + "/api/oauth/trusted-origins"
	req, err := http.NewRequestWithContext(reqCtx, http.MethodGet, endpoint, nil)
	if err != nil {
		return defaultTrustedOrigins
	}
	resp, err := (&http.Client{Timeout: 3 * time.Second}).Do(req)
	if err != nil {
		return defaultTrustedOrigins
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return defaultTrustedOrigins
	}
	var payload struct {
		Code int `json:"code"`
		Data struct {
			Origins []string `json:"origins"`
		} `json:"data"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&payload); err != nil || payload.Code != 0 {
		return defaultTrustedOrigins
	}
	if len(payload.Data.Origins) == 0 {
		return defaultTrustedOrigins
	}
	return payload.Data.Origins
}
