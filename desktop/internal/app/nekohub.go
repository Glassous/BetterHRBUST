package app

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime"
	"net/http"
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
	LastDownloadAt   time.Time
	DownloadCard     *NekoHubDownloadTask
	nextDownloadID   uint64
}

// NekoHubDownloadTask 表示桌面端 NekoHub 页内发起的内置下载任务及实时进度。
type NekoHubDownloadTask struct {
	ID         uint64
	URL        string
	FileName   string
	SavePath   string
	Received   int64
	Total      int64
	Status     string // downloading, done, error, canceled
	ErrMessage string
	cancel     context.CancelFunc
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
		if isNekoHubHostURL(target) {
			s.Dispatch(func() {
				if s.NekoHub.View != nil {
					_ = s.NekoHub.View.Page().LoadURL(target)
				}
			})
			return nil
		}
		if isNekoHubDownloadURL(target) {
			if strings.HasPrefix(strings.ToLower(target), "http://") || strings.HasPrefix(strings.ToLower(target), "https://") {
				s.Dispatch(func() {
					s.StartNekoHubDownload(target, "")
				})
				return nil
			}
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
		lowerURL := strings.ToLower(strings.TrimSpace(e.URL))
		if strings.HasPrefix(lowerURL, "http://") || strings.HasPrefix(lowerURL, "https://") {
			e.PreventDefault()
			suggested := e.Path
			if strings.TrimSpace(suggested) == "" {
				suggested = e.SuggestedName
			}
			s.Dispatch(func() {
				s.StartNekoHubDownload(e.URL, suggested)
			})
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
		savePath := e.Path
		s.Dispatch(func() {
			s.NekoHub.LastDownloadAt = time.Now()
			s.NekoHub.nextDownloadID++
			s.NekoHub.DownloadCard = &NekoHubDownloadTask{
				ID:       s.NekoHub.nextDownloadID,
				FileName: name,
				SavePath: savePath,
				Total:    -1,
				Status:   "downloading",
			}
		})
	})
	page.OnDownloadDone(func(d *mygo.Download) {
		if d == nil {
			return
		}
		s.Dispatch(func() {
			card := s.NekoHub.DownloadCard
			if card == nil || card.cancel != nil {
				return
			}
			if d.Err != nil {
				card.Status = "error"
				card.ErrMessage = d.Err.Error()
				return
			}
			if strings.TrimSpace(d.Path) != "" {
				card.SavePath = d.Path
				card.FileName = filepath.Base(d.Path)
			}
			card.Status = "done"
			id := card.ID
			time.AfterFunc(6*time.Second, func() {
				s.Dispatch(func() {
					if s.NekoHub.DownloadCard != nil && s.NekoHub.DownloadCard.ID == id && s.NekoHub.DownloadCard.Status == "done" {
						s.NekoHub.DownloadCard = nil
					}
				})
			})
		})
	})
	page.OnDidNavigate(func(_ string) {
		s.Dispatch(func() {
			if s.NekoHub.View != nil {
				s.NekoHub.CanGoBack = s.NekoHub.View.Page().CanGoBack()
			}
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
			wasInitial := s.NekoHub.InitialLoading
			s.NekoHub.InitialLoading = false
			if isAbortedNekoHubLoad(loadErr) && (!wasInitial || time.Since(s.NekoHub.LastDownloadAt) < 10*time.Second) {
				return
			}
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

func isAbortedNekoHubLoad(loadErr *mygo.LoadError) bool {
	if loadErr == nil {
		return false
	}
	// WebView2 COREWEBVIEW2_WEB_ERROR_STATUS_OPERATION_CANCELED (9) 与 Chromium ERR_ABORTED (-3)
	// 常在触发附件下载或取消跳转时产生，不应覆盖已加载的页面。
	if loadErr.Code == 9 || loadErr.Code == -3 {
		return true
	}
	msg := strings.ToUpper(loadErr.Error())
	return strings.Contains(msg, "COREWEBVIEW2_WEB_ERROR_STATUS 9") || strings.Contains(msg, "ERR_ABORTED")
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
	name := sanitizeDesktopFileName(filepath.Base(suggestedName))
	if name == "" {
		name = "download"
	}
	return uniqueDesktopDownloadPath(downloadsDir, name)
}

// StartNekoHubDownload 在应用内通过 HTTP 流式下载文件到系统下载目录，并在右下角卡片实时汇报进度。
func (s *State) StartNekoHubDownload(rawURL, suggestedPath string) {
	if s == nil {
		return
	}
	trimmedURL := strings.TrimSpace(rawURL)
	if trimmedURL == "" {
		return
	}
	if card := s.NekoHub.DownloadCard; card != nil && card.Status == "downloading" && card.URL == trimmedURL {
		return
	}

	home, err := os.UserHomeDir()
	if err != nil || strings.TrimSpace(home) == "" {
		s.Toast("无法定位系统下载目录")
		return
	}
	downloadsDir := filepath.Join(home, "Downloads")
	if err := os.MkdirAll(downloadsDir, 0o755); err != nil {
		s.Toast("创建下载目录失败：" + err.Error())
		return
	}

	fileName := resolveDesktopDownloadFileName(trimmedURL, "", suggestedPath)
	savePath := uniqueDesktopDownloadPath(downloadsDir, fileName)
	fileName = filepath.Base(savePath)

	ctx, cancel := context.WithCancel(context.Background())
	s.NekoHub.LastDownloadAt = time.Now()
	s.NekoHub.nextDownloadID++
	taskID := s.NekoHub.nextDownloadID
	s.NekoHub.DownloadCard = &NekoHubDownloadTask{
		ID:       taskID,
		URL:      trimmedURL,
		FileName: fileName,
		SavePath: savePath,
		Total:    -1,
		Status:   "downloading",
		cancel:   cancel,
	}

	if s.DisableIO {
		return
	}

	go func() {
		defer cancel()

		req, err := http.NewRequestWithContext(ctx, http.MethodGet, trimmedURL, nil)
		if err != nil {
			s.failNekoHubDownload(taskID, err.Error())
			return
		}
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			if errors.Is(err, context.Canceled) {
				s.cancelNekoHubDownloadDone(taskID)
				return
			}
			s.failNekoHubDownload(taskID, err.Error())
			return
		}
		defer resp.Body.Close()

		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			s.failNekoHubDownload(taskID, fmt.Sprintf("HTTP %d", resp.StatusCode))
			return
		}

		if cd := resp.Header.Get("Content-Disposition"); cd != "" {
			betterName := resolveDesktopDownloadFileName(trimmedURL, cd, suggestedPath)
			if betterName != "" && betterName != fileName {
				savePath = uniqueDesktopDownloadPath(downloadsDir, betterName)
				fileName = filepath.Base(savePath)
			}
		}
		total := resp.ContentLength
		if total <= 0 {
			total = -1
		}

		out, err := os.CreateTemp(downloadsDir, ".bth-*.part")
		if err != nil {
			s.failNekoHubDownload(taskID, err.Error())
			return
		}
		partPath := out.Name()

		s.Dispatch(func() {
			if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID {
				card.FileName = fileName
				card.SavePath = savePath
				card.Total = total
			}
		})

		buf := make([]byte, 32*1024)
		var received int64
		lastTick := time.Now()
		for {
			n, readErr := resp.Body.Read(buf)
			if n > 0 {
				if _, writeErr := out.Write(buf[:n]); writeErr != nil {
					_ = out.Close()
					_ = os.Remove(partPath)
					s.failNekoHubDownload(taskID, writeErr.Error())
					return
				}
				received += int64(n)
				if time.Since(lastTick) >= 90*time.Millisecond {
					lastTick = time.Now()
					snap := received
					s.Dispatch(func() {
						if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID {
							card.Received = snap
						}
					})
				}
			}
			if readErr == io.EOF {
				break
			}
			if readErr != nil {
				_ = out.Close()
				_ = os.Remove(partPath)
				if errors.Is(readErr, context.Canceled) {
					s.cancelNekoHubDownloadDone(taskID)
					return
				}
				s.failNekoHubDownload(taskID, readErr.Error())
				return
			}
		}

		if err := out.Close(); err != nil {
			_ = os.Remove(partPath)
			s.failNekoHubDownload(taskID, err.Error())
			return
		}
		savePath = uniqueDesktopDownloadPath(downloadsDir, fileName)
		fileName = filepath.Base(savePath)
		if err := renameFileWithRetry(partPath, savePath); err != nil {
			_ = os.Remove(partPath)
			s.failNekoHubDownload(taskID, err.Error())
			return
		}

		s.Dispatch(func() {
			if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID {
				card.FileName = fileName
				card.SavePath = savePath
				card.Received = received
				if card.Total <= 0 {
					card.Total = received
				}
				card.Status = "done"
				card.cancel = nil
			}
		})

		time.AfterFunc(6*time.Second, func() {
			s.Dispatch(func() {
				if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID && card.Status == "done" {
					s.NekoHub.DownloadCard = nil
				}
			})
		})
	}()
}

func (s *State) failNekoHubDownload(taskID uint64, msg string) {
	s.Dispatch(func() {
		if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID {
			card.Status = "error"
			card.ErrMessage = msg
			card.cancel = nil
		}
	})
}

func (s *State) cancelNekoHubDownloadDone(taskID uint64) {
	s.Dispatch(func() {
		if card := s.NekoHub.DownloadCard; card != nil && card.ID == taskID {
			card.Status = "canceled"
			card.cancel = nil
		}
	})
}

// CancelNekoHubDownload 取消当前正在进行的 NekoHub 下载任务。
func (s *State) CancelNekoHubDownload() {
	if s == nil || s.NekoHub.DownloadCard == nil {
		return
	}
	if s.NekoHub.DownloadCard.cancel != nil {
		s.NekoHub.DownloadCard.cancel()
	}
	s.NekoHub.DownloadCard = nil
}

// DismissNekoHubDownloadCard 关闭右下角下载进度卡片。
func (s *State) DismissNekoHubDownloadCard() {
	if s == nil {
		return
	}
	s.NekoHub.DownloadCard = nil
}

func resolveDesktopDownloadFileName(rawURL, contentDisposition, suggestedPath string) string {
	if name := parseFileNameFromDisposition(contentDisposition); name != "" {
		return name
	}
	if u, err := url.Parse(strings.TrimSpace(rawURL)); err == nil {
		for k, vals := range u.Query() {
			lk := strings.ToLower(strings.TrimSpace(k))
			if lk == "response-content-disposition" || lk == "content-disposition" {
				for _, v := range vals {
					if name := parseFileNameFromDisposition(v); name != "" {
						return name
					}
				}
			}
		}
		if base := filepath.Base(u.Path); base != "" && base != "." && base != "/" {
			if decoded, err := url.PathUnescape(base); err == nil {
				if clean := sanitizeDesktopFileName(decoded); clean != "" {
					return clean
				}
			}
		}
	}
	if strings.TrimSpace(suggestedPath) != "" {
		if clean := sanitizeDesktopFileName(filepath.Base(suggestedPath)); clean != "" {
			return clean
		}
	}
	return "nekohub-download"
}

func parseFileNameFromDisposition(disposition string) string {
	trimmed := strings.TrimSpace(disposition)
	if trimmed == "" {
		return ""
	}
	_, params, err := mime.ParseMediaType(trimmed)
	if err == nil {
		if name := sanitizeDesktopFileName(params["filename"]); name != "" {
			return name
		}
	}
	// 兜底解析形如 attachment; filename*=UTF-8''%E5%A4%8D%E5%8F%98.pdf
	lower := strings.ToLower(trimmed)
	if idx := strings.Index(lower, "filename*="); idx >= 0 {
		rest := trimmed[idx+len("filename*="):]
		if semi := strings.IndexByte(rest, ';'); semi >= 0 {
			rest = rest[:semi]
		}
		rest = strings.TrimSpace(strings.Trim(rest, `"'`))
		if qq := strings.Index(rest, "''"); qq >= 0 {
			rest = rest[qq+2:]
		}
		if decoded, err := url.PathUnescape(rest); err == nil {
			if clean := sanitizeDesktopFileName(decoded); clean != "" {
				return clean
			}
		}
	}
	if idx := strings.Index(lower, "filename="); idx >= 0 {
		rest := trimmed[idx+len("filename="):]
		if semi := strings.IndexByte(rest, ';'); semi >= 0 {
			rest = rest[:semi]
		}
		rest = strings.TrimSpace(strings.Trim(rest, `"'`))
		if clean := sanitizeDesktopFileName(rest); clean != "" {
			return clean
		}
	}
	return ""
}

func sanitizeDesktopFileName(name string) string {
	clean := strings.TrimSpace(name)
	clean = strings.ReplaceAll(clean, "/", "_")
	clean = strings.ReplaceAll(clean, `\`, "_")
	clean = strings.Map(func(r rune) rune {
		if r < 32 || r == ':' || r == '*' || r == '?' || r == '"' || r == '<' || r == '>' || r == '|' {
			return '_'
		}
		return r
	}, clean)
	clean = strings.TrimSpace(clean)
	if clean == "" || clean == "." || clean == ".." {
		return ""
	}
	return clean
}

func renameFileWithRetry(src, dst string) error {
	var lastErr error
	for i := 0; i < 5; i++ {
		if err := os.Rename(src, dst); err == nil {
			return nil
		} else {
			lastErr = err
		}
		time.Sleep(40 * time.Millisecond)
	}
	return lastErr
}

func uniqueDesktopDownloadPath(dir, fileName string) string {
	clean := sanitizeDesktopFileName(fileName)
	if clean == "" {
		clean = "nekohub-download"
	}
	candidate := filepath.Join(dir, clean)
	if _, err := os.Stat(candidate); errors.Is(err, os.ErrNotExist) {
		return candidate
	}
	ext := filepath.Ext(clean)
	stem := strings.TrimSuffix(clean, ext)
	for i := 1; i < 1000; i++ {
		next := filepath.Join(dir, fmt.Sprintf("%s (%d)%s", stem, i, ext))
		if _, err := os.Stat(next); errors.Is(err, os.ErrNotExist) {
			return next
		}
	}
	return filepath.Join(dir, fmt.Sprintf("%s-%d%s", stem, time.Now().Unix(), ext))
}
