package ui

import (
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
		Headline:       s.T("desktop.oauth.unauthTitle"),
		DismissOnScrim: false,
		Width:          460,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(10).Children(func() {
				md3e.TextWith(c, s.T("desktop.oauth.unauthBody"), md3e.TextOptions{
					Role:  tokens.BodyMedium,
					Color: cs.OnSurface,
				})
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainerLow).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(12).
					Gap(4).
					Children(func() {
						md3e.TextWith(c, s.T("desktop.oauth.securityTitle"), md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      cs.Primary,
						})
						md3e.TextWith(c, s.T("desktop.oauth.securityBody"), md3e.TextOptions{
							Role:  tokens.BodySmall,
							Color: cs.OnSurfaceVariant,
						})
					})
				if s.OAuth.VerifyError != "" {
					md3e.TextWith(c, s.T("desktop.oauth.detailPrefix", "err", s.OAuth.VerifyError), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.Error,
					})
				}
			})
		},
		Dismiss: &md3e.DialogAction{
			Label: s.T("desktop.common.cancel"),
			OnClick: func() {
				s.DismissOAuth()
			},
		},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.common.goLogin"),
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
		targetHost = s.T("desktop.oauth.manualCopy")
	}

	theme.AlertDialog(c.Key("oauth-consent-dialog"), &s.OAuth.ConsentDialogOpen, md3e.AlertDialogOptions{
		Icon:           symbols.Verified.Draw,
		Headline:       s.T("desktop.oauth.consentTitle"),
		DismissOnScrim: false,
		Width:          520,
		Content: func() ui.Element {
			return ui.Column(c).FillWidth().Gap(12).Children(func() {
				ui.Column(c).
					FillWidth().
					Background(cs.SurfaceContainerLow).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(14).
					Gap(6).
					Children(func() {
						buildOAuthMetaRow(c, s.T("desktop.oauth.clientApp"), req.ClientID, cs)
						buildOAuthMetaRow(c, s.T("desktop.oauth.callbackOrigin"), targetHost, cs)
					})

				ui.Column(c).
					FillWidth().
					Background(cs.PrimaryContainer.Alpha(0.35)).
					Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
					Padding(14).
					Gap(6).
					Children(func() {
						md3e.TextWith(c, s.T("desktop.oauth.scopeHeader"), md3e.TextOptions{
							Role:       tokens.LabelLarge,
							Emphasized: true,
							Color:      cs.OnSurface,
						})
						for _, scope := range req.Scopes {
							label, val := oauthScopePreview(s, scope, id)
							if val == "" {
								val = s.T("desktop.oauth.notObtained")
							}
							buildOAuthMetaRow(c, label, val, cs)
						}
					})

				md3e.TextWith(c, s.T("desktop.oauth.privacyNote"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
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
			Label: s.T("desktop.common.deny"),
			OnClick: func() {
				s.DismissOAuth()
			},
		},
		Confirm: &md3e.DialogAction{
			Label: s.T("desktop.oauth.approveRedirect"),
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

func oauthScopePreview(s *app.State, scope string, id *campus.StudentIdentity) (string, string) {
	if id == nil {
		return scope, ""
	}
	switch scope {
	case oauth.ScopeStudentID:
		return s.T("desktop.oauth.scope.studentId"), id.StudentNumber
	case oauth.ScopeCollege:
		return s.T("desktop.oauth.scope.college"), id.College
	case oauth.ScopeMajor:
		return s.T("desktop.oauth.scope.major"), id.Major
	case oauth.ScopeGrade:
		return s.T("desktop.oauth.scope.grade"), id.Grade
	case oauth.ScopeClassName:
		return s.T("desktop.oauth.scope.className"), id.ClassName
	case oauth.ScopeStudentType:
		return s.T("desktop.oauth.scope.studentType"), id.StudentType
	case oauth.ScopeStatus:
		if !id.StatusKnown {
			return s.T("desktop.oauth.scope.status"), ""
		}
		return s.T("desktop.oauth.scope.status"), id.Status
	default:
		return scope, ""
	}
}
