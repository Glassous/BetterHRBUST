package ui

import (
	"time"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/oauth"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildOAuthDialogs(c *ui.Context, s *app.State) {
	buildOAuthUnauthDialog(c, s)
	buildOAuthConsentDialog(c, s)
}

func buildOAuthUnauthDialog(c *ui.Context, s *app.State) {
	if !s.OAuth.UnauthDialogOpen {
		return
	}
	cs := md3e.CurrentTheme(c).Colors

	theme.AlertDialog(c.Key("oauth-unauth-dialog"), &s.OAuth.UnauthDialogOpen, md3e.AlertDialogOptions{
		Icon:           symbols.Lock.Draw,
		Headline:       "请先登录教务系统",
		DismissOnScrim: false,
		Width:          460,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				md3e.TextWith(c, "收到外部应用的学生身份认证请求，但当前未登录教务系统或会话已过期。", md3e.TextOptions{
					Role:  tokens.BodyMedium,
					Color: cs.OnSurface,
				})
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainerLow).
					Radius(theme.RadiusLarge).
					Padding(12).
					Gap(4).
					Children(func() {
						md3e.TextWith(c, "安全说明", md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      cs.Primary,
						})
						md3e.TextWith(c, "为确保学生身份真实性，身份认证工具仅支持在线实时核验，绝不读取本地离线缓存。请先完成一次有效登录后再继续授权。", md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					})
				if s.OAuth.VerifyError != "" {
					md3e.TextWith(c, "检测详情："+s.OAuth.VerifyError, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Error,
					})
				}
			})
		},
		Dismiss: &md3e.DialogAction{
			Label: "取消",
			OnClick: func() {
				s.DismissOAuth()
			},
		},
		Confirm: &md3e.DialogAction{
			Label: "前往登录",
			OnClick: func() {
				s.GoToLoginForOAuth()
			},
		},
	})
}

func buildOAuthConsentDialog(c *ui.Context, s *app.State) {
	if !s.OAuth.ConsentDialogOpen || s.OAuth.PendingReq == nil || s.OAuth.LiveIdentity == nil {
		return
	}
	req := s.OAuth.PendingReq
	id := s.OAuth.LiveIdentity
	cs := md3e.CurrentTheme(c).Colors

	targetHost := oauth.RedirectHost(req.RedirectURI)
	if targetHost == "" {
		targetHost = "手动复制凭证"
	}

	theme.AlertDialog(c.Key("oauth-consent-dialog"), &s.OAuth.ConsentDialogOpen, md3e.AlertDialogOptions{
		Icon:           symbols.Verified.Draw,
		Headline:       "授权提供哈理工学生身份",
		DismissOnScrim: false,
		Width:          520,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainerLow).
					Radius(theme.RadiusLarge).
					Padding(14).
					Gap(6).
					Children(func() {
						buildOAuthMetaRow(c, "请求应用", req.ClientID, cs)
						buildOAuthMetaRow(c, "回调来源", targetHost, cs)
					})

				ui.Column(c).
					FillWidth().
					Background(cs.PrimaryContainer.Alpha(0.35)).
					Radius(theme.RadiusLarge).
					Padding(14).
					Gap(6).
					Children(func() {
						md3e.TextWith(c, "将实时提供以下非敏感学籍信息：", md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      cs.OnSurface,
						})
						for _, scope := range req.Scopes {
							label, val := oauthScopePreview(scope, id)
							if val == "" {
								val = "（未获取到）"
							}
							buildOAuthMetaRow(c, label, val, cs)
						}
					})

				md3e.TextWith(c, "隐私保护：不会提供真实姓名、身份证号、手机号、邮箱、教务密码或会话 Cookie。", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})

				ui.Row(c).FillWidth().Justify(ui.Start).Gap(8).Children(func() {
					if md3e.Button(c.Key("oauth-copy-token-btn"), "仅复制凭证", md3e.ButtonOptions{
						Variant:     md3e.ButtonOutlined,
						Size:        tokens.SizeXS,
						LeadingIcon: symbols.ContentCopy.Draw,
					}).Clicked() {
						priv, err := oauth.LoadSigningKey()
						if err != nil {
							s.Toast(err.Error())
							return
						}
						tok, err := oauth.SignIdentityToken(*req, *id, priv, time.Now(), oauth.DefaultTokenTTL)
						if err != nil {
							s.Toast("签发凭证失败：" + err.Error())
							return
						}
						mygo.Clipboard.WriteText(tok)
						s.Toast("已复制授权凭证到剪贴板（3 分钟内有效）")
					}
				})

				if s.OAuth.VerifyError != "" {
					md3e.TextWith(c, s.OAuth.VerifyError, md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Error,
					})
				}
			})
		},
		Dismiss: &md3e.DialogAction{
			Label: "拒绝",
			OnClick: func() {
				s.DismissOAuth()
			},
		},
		Confirm: &md3e.DialogAction{
			Label: "同意授权并跳转",
			OnClick: func() {
				s.ApproveOAuth()
			},
		},
	})
}

func buildOAuthMetaRow(c *ui.Context, label, value string, cs tokens.ColorScheme) {
	ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Gap(12).Children(func() {
		md3e.TextWith(c, label, md3e.TextOptions{
			Role:  tokens.BodySmall,
			Color: cs.OnSurfaceVariant,
		})
		md3e.TextWith(c, value, md3e.TextOptions{
			Role:       tokens.BodyMedium,
			Emphasized: true,
			Color:      cs.OnSurface,
		})
	})
}

func oauthScopePreview(scope string, id *campus.StudentIdentity) (string, string) {
	if id == nil {
		return scope, ""
	}
	switch scope {
	case oauth.ScopeStudentID:
		return "学号", id.StudentNumber
	case oauth.ScopeCollege:
		return "学院", id.College
	case oauth.ScopeMajor:
		return "专业", id.Major
	case oauth.ScopeGrade:
		return "年级", id.Grade
	case oauth.ScopeClassName:
		return "班级", id.ClassName
	case oauth.ScopeStudentType:
		return "学生类别", id.StudentType
	case oauth.ScopeStatus:
		return "学籍状态", id.Status
	default:
		return scope, ""
	}
}
