package app

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"time"

	"github.com/egoist/mygo"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/oauth"
)

const NekoHubURL = "https://hrbustnekohub.vodyanitsa.top"

// NekoHubState 保存桌面端 NekoHub 独立页面及其页内学生身份验证状态。
type NekoHubState struct {
	View              *mygo.WebView
	InitialLoading    bool
	LoadError         string
	UnsupportedReason string
	CanGoBack         bool

	PendingReq       *oauth.AuthRequest
	Verifying        bool
	VerifyError      string
	UnauthCardOpen   bool
	ConsentCardOpen  bool
	ErrorCardMessage string
	LiveIdentity     *campus.StudentIdentity
	WaitingLogin     bool
}

// EnsureNekoHubWebView 按需在主窗口内初始化嵌入 NekoHub 的 WebView。
func (s *State) EnsureNekoHubWebView() {
	if s == nil || s.DisableIO {
		return
	}
	if s.NekoHub.View != nil || s.NekoHub.UnsupportedReason != "" {
		return
	}
	if runtime.GOOS != "windows" && runtime.GOOS != "darwin" {
		s.NekoHub.UnsupportedReason = "当前平台未启用内置 WebView"
		return
	}
	if s.Win == nil || s.Win.IsDestroyed() {
		return
	}

	bg := s.CurrentTheme().Colors.Surface
	bgHex := fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B)

	s.NekoHub.InitialLoading = true
	s.NekoHub.LoadError = ""

	view, err := s.Win.NewWebView(mygo.WebViewOptions{
		URL:             NekoHubURL,
		BackgroundColor: bgHex,
	})
	if err != nil {
		s.NekoHub.InitialLoading = false
		s.NekoHub.LoadError = "初始化页面失败：" + err.Error()
		return
	}
	s.NekoHub.View = view

	page := view.Page()
	page.OnWillNavigate(func(e *mygo.NavigateEvent) {
		if e == nil {
			return
		}
		target := strings.TrimSpace(e.URL)
		if strings.EqualFold(target, oauth.Scheme+"://bridge/refresh") {
			e.PreventDefault()
			s.Dispatch(func() {
				s.injectNekoHubBridge()
			})
			return
		}
		if strings.HasPrefix(strings.ToLower(target), oauth.Scheme+"://") {
			e.PreventDefault()
			s.Dispatch(func() {
				s.HandleNekoHubAuthURL(target)
			})
		}
	})
	page.SetWindowOpenHandler(func(req mygo.WindowOpenRequest) *mygo.WindowOptions {
		target := strings.TrimSpace(req.URL)
		if target == "" {
			return nil
		}
		if strings.HasPrefix(strings.ToLower(target), oauth.Scheme+"://") {
			s.Dispatch(func() {
				s.HandleNekoHubAuthURL(target)
			})
			return nil
		}
		if isNekoHubHostURL(target) || isNekoHubDownloadURL(target) {
			s.Dispatch(func() {
				if s.NekoHub.View != nil {
					_ = s.NekoHub.View.Page().LoadURL(target)
				}
			})
			return nil
		}
		s.Dispatch(func() {
			s.OpenInSystemBrowser(target)
		})
		return nil
	})
	page.OnWillDownload(func(e *mygo.DownloadEvent) {
		if e == nil {
			return
		}
		if strings.TrimSpace(e.Path) == "" {
			if fallback := defaultDesktopDownloadPath(e.SuggestedName); fallback != "" {
				e.Path = fallback
			}
		}
		name := strings.TrimSpace(filepath.Base(e.Path))
		if name == "" || name == "." {
			name = strings.TrimSpace(e.SuggestedName)
		}
		if name == "" {
			name = "文件"
		}
		s.Dispatch(func() {
			s.Toast("正在下载：" + name)
		})
	})
	page.OnDownloadDone(func(d *mygo.Download) {
		if d == nil {
			return
		}
		s.Dispatch(func() {
			if d.Err != nil {
				s.Toast("下载失败：" + d.Err.Error())
				return
			}
			name := strings.TrimSpace(filepath.Base(d.Path))
			if name == "" || name == "." {
				name = "文件"
			}
			s.Toast("已下载到下载目录：" + name)
		})
	})
	page.OnDOMReady(func() {
		s.Dispatch(func() {
			s.NekoHub.InitialLoading = false
			if s.NekoHub.View != nil {
				s.NekoHub.CanGoBack = s.NekoHub.View.Page().CanGoBack()
			}
			s.injectNekoHubBridge()
		})
	})
	page.OnDidFinishLoad(func() {
		s.Dispatch(func() {
			s.NekoHub.InitialLoading = false
			if s.NekoHub.View != nil {
				s.NekoHub.CanGoBack = s.NekoHub.View.Page().CanGoBack()
			}
			s.injectNekoHubBridge()
		})
	})
	page.OnDidFailLoad(func(loadErr *mygo.LoadError) {
		s.Dispatch(func() {
			s.NekoHub.InitialLoading = false
			if loadErr != nil {
				s.NekoHub.LoadError = loadErr.Error()
			} else {
				s.NekoHub.LoadError = "页面加载失败，请稍后重试"
			}
		})
	})
}

// ReloadNekoHub 重新加载 NekoHub 页面。
func (s *State) ReloadNekoHub() {
	if s.NekoHub.View == nil {
		s.NekoHub.LoadError = ""
		s.EnsureNekoHubWebView()
		return
	}
	s.NekoHub.LoadError = ""
	if s.NekoHub.View.Page().URL() == "" {
		s.NekoHub.InitialLoading = true
		_ = s.NekoHub.View.Page().LoadURL(NekoHubURL)
	} else {
		s.NekoHub.View.Page().Reload()
	}
}

// HandleNekoHubAuthURL 拦截 NekoHub 页内发起的 betterhrbust:// 学生身份验证请求，直接显示页内卡片。
func (s *State) HandleNekoHubAuthURL(raw string) {
	req, err := oauth.ParseAuthURL(raw)
	if err != nil {
		s.NekoHub.ErrorCardMessage = "无法解析身份认证请求：" + err.Error()
		return
	}
	s.NekoHub.PendingReq = &req
	s.NekoHub.ErrorCardMessage = ""
	s.beginNekoHubLiveCheck()
}

func (s *State) beginNekoHubLiveCheck() {
	req := s.NekoHub.PendingReq
	if req == nil || s.NekoHub.Verifying {
		return
	}
	s.NekoHub.Verifying = true
	s.NekoHub.VerifyError = ""
	s.NekoHub.UnauthCardOpen = false
	s.NekoHub.ConsentCardOpen = false
	s.NekoHub.ErrorCardMessage = ""
	s.NekoHub.LiveIdentity = nil
	s.NekoHub.WaitingLogin = false

	if s.DisableIO {
		s.NekoHub.Verifying = false
		s.NekoHub.UnauthCardOpen = true
		return
	}

	reqCopy := *req
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()

		id, err := s.Campus.LiveStudentIdentity(ctx)
		if err != nil {
			s.Dispatch(func() {
				s.NekoHub.Verifying = false
				if !errors.Is(err, campus.ErrSessionExpired) {
					s.NekoHub.VerifyError = err.Error()
				}
				s.NekoHub.UnauthCardOpen = true
			})
			return
		}

		if reqCopy.RedirectURI != "" {
			origins := fetchTrustedOrigins(ctx)
			if err := oauth.IsTrustedRedirectURI(reqCopy.RedirectURI, origins); err != nil {
				s.Dispatch(func() {
					s.NekoHub.Verifying = false
					s.NekoHub.PendingReq = nil
					s.NekoHub.ErrorCardMessage = "已拦截不受信任的回调来源：" + oauth.RedirectHost(reqCopy.RedirectURI)
				})
				return
			}
		}

		s.Dispatch(func() {
			s.NekoHub.Verifying = false
			s.NekoHub.LiveIdentity = &id
			s.NekoHub.ConsentCardOpen = true
		})
	}()
}

// GoToLoginForNekoHub 跳转到登录页完成教务登录，登录成功后自动回到 NekoHub 续接授权卡片。
func (s *State) GoToLoginForNekoHub() {
	s.NekoHub.UnauthCardOpen = false
	s.NekoHub.WaitingLogin = true
	s.Navigate("login")
}

// DismissNekoHubOAuth 关闭 NekoHub 页内身份验证卡片。
func (s *State) DismissNekoHubOAuth() {
	s.NekoHub.PendingReq = nil
	s.NekoHub.Verifying = false
	s.NekoHub.VerifyError = ""
	s.NekoHub.UnauthCardOpen = false
	s.NekoHub.ConsentCardOpen = false
	s.NekoHub.ErrorCardMessage = ""
	s.NekoHub.LiveIdentity = nil
	s.NekoHub.WaitingLogin = false
}

// ApproveNekoHubOAuth 同意授权：签发短效 Ed25519 JWT 并直接在当前 NekoHub 内置页面完成回调，不跳转外部浏览器。
func (s *State) ApproveNekoHubOAuth() {
	if s.NekoHub.PendingReq == nil || s.NekoHub.LiveIdentity == nil {
		return
	}
	priv, err := oauth.LoadSigningKey()
	if err != nil {
		s.NekoHub.VerifyError = err.Error()
		s.Toast(err.Error())
		return
	}
	token, err := oauth.SignIdentityToken(*s.NekoHub.PendingReq, *s.NekoHub.LiveIdentity, priv, time.Now(), oauth.DefaultTokenTTL)
	if err != nil {
		s.NekoHub.VerifyError = "签发认证凭证失败：" + err.Error()
		s.Toast(s.NekoHub.VerifyError)
		return
	}

	if s.NekoHub.PendingReq.RedirectURI != "" {
		callbackURL, err := oauth.BuildCallbackURL(s.NekoHub.PendingReq.RedirectURI, token, s.NekoHub.PendingReq.State)
		if err != nil {
			s.NekoHub.VerifyError = "构造回调链接失败：" + err.Error()
			s.Toast(s.NekoHub.VerifyError)
			return
		}
		s.DismissNekoHubOAuth()
		if s.NekoHub.View != nil {
			_ = s.NekoHub.View.Page().LoadURL(callbackURL)
		}
		s.Toast("已完成学生身份验证")
		return
	}

	mygo.Clipboard.WriteText(token)
	s.DismissNekoHubOAuth()
	s.Toast("已生成授权凭证并复制到剪贴板")
}

// injectNekoHubBridge 向桌面端嵌入的 NekoHub 页面注入已登录学号的短效签名凭证，用于服务端比对哈希并展示快捷登录弹窗。
// 仅注入桌面端桥接标识，绝不注入 Android 顶栏特调标识。
func (s *State) injectNekoHubBridge() {
	if s == nil || s.DisableIO || s.NekoHub.View == nil {
		return
	}
	var detectTok, quickTok string
	studentID := strings.TrimSpace(s.Snapshot.Account())
	if s.Snapshot.LoggedIn() && studentID != "" {
		if priv, err := oauth.LoadSigningKey(); err == nil {
			now := time.Now()
			if tok, err := oauth.SignClientAssertion(studentID, "hrbust-nekohub", oauth.PurposeClientDetect, priv, now, oauth.DefaultClientAssertionTTL); err == nil {
				detectTok = tok
			}
			if tok, err := oauth.SignClientAssertion(studentID, "hrbust-nekohub", oauth.PurposeQuickLogin, priv, now, oauth.DefaultClientAssertionTTL); err == nil {
				quickTok = tok
			}
		}
	}
	payload := struct {
		Platform        string `json:"platform"`
		ClientDetectTok string `json:"detectToken"`
		QuickLoginTok   string `json:"quickLoginToken"`
	}{
		Platform:        "desktop",
		ClientDetectTok: detectTok,
		QuickLoginTok:   quickTok,
	}
	rawJSON, err := json.Marshal(payload)
	if err != nil {
		return
	}
	js := fmt.Sprintf(`
		(function() {
			var data = %s;
			window.BetterHRBUSTDesktopBridge = {
				getPlatform: function() { return data.platform; },
				getClientDetectToken: function() { return data.detectToken || ''; },
				getQuickLoginToken: function() { return data.quickLoginToken || ''; }
			};
			window.dispatchEvent(new CustomEvent('betterhrbust:bridge-ready'));
		})();
	`, string(rawJSON))

	page := s.NekoHub.View.Page()
	go func() {
		_, _ = page.Eval(js)
	}()
}

func isNekoHubHostURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil {
		return false
	}
	host := strings.ToLower(u.Hostname())
	return host == "hrbustnekohub.vodyanitsa.top" || strings.HasSuffix(host, ".hrbustnekohub.vodyanitsa.top")
}

func isNekoHubDownloadURL(raw string) bool {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return false
	}
	lower := strings.ToLower(trimmed)
	if strings.HasPrefix(lower, "blob:") {
		return true
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return false
	}
	for k, vals := range u.Query() {
		lk := strings.ToLower(strings.TrimSpace(k))
		if lk == "response-content-disposition" || lk == "content-disposition" {
			for _, v := range vals {
				if strings.Contains(strings.ToLower(v), "attachment") {
					return true
				}
			}
		}
	}
	return false
}

func defaultDesktopDownloadPath(suggestedName string) string {
	home, err := os.UserHomeDir()
	if err != nil || strings.TrimSpace(home) == "" {
		return ""
	}
	downloadsDir := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(downloadsDir, 0o755); err != nil {
		return ""
	}
	name := strings.TrimSpace(filepath.Base(suggestedName))
	if name == "" || name == "." || name == string(filepath.Separator) {
		name = "download"
	}
	return filepath.Join(downloadsDir, name)
}
