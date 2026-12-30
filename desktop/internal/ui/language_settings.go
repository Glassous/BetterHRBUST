package ui

import (
	"github.com/Glassous/BetterHRBUST/core/i18n"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"
)

func languageOptionLabel(locale, pref string) string {
	norm := i18n.NormalizePreference(pref)
	for _, opt := range i18n.OptionsForLocale(locale) {
		if opt.Code == norm {
			return opt.NativeLabel
		}
	}
	return norm
}

func settingsNavCardRow(c *ui.Context, cs tokens.ColorScheme, key string, icon md3e.IconDraw, title, subtitle string, onClick func()) {
	row := ui.ButtonBase(c.Key(key)).
		FillWidth().
		Padding(12, 14, 12, 14).
		Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
		AlignItems(ui.Center).
		Gap(12).
		Label(title)

	bg := cs.SurfaceContainerLow
	if row.Hovered() {
		bg = cs.SurfaceContainerHigh
	}
	row.Background(bg)

	row.Children(func() {
		ui.Box(c).Size(36, 36).Shrink(0).Radius(theme.ScaledRadius(c, theme.RadiusMedium)).
			Background(cs.SecondaryContainer).
			Justify(ui.Center).
			AlignItems(ui.Center).
			Children(func() {
				ui.Box(c).Size(18, 18).Draw(func(p *ui.Painter, r ui.Rect) {
					icon(p, r, cs.OnSecondaryContainer)
				})
			})
		ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
			md3e.TextWith(c, title, md3e.TextOptions{
				Role:       tokens.BodyMedium,
				Emphasized: true,
				Color:      cs.OnSurface,
			})
			if subtitle != "" {
				md3e.TextWith(c, subtitle, md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			}
		})
		ui.Box(c).Size(18, 18).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
			symbols.ChevronRight.Draw(p, r, cs.OnSurfaceVariant)
		})
	})

	if row.Clicked() && onClick != nil {
		onClick()
	}
}

func buildLanguageSettingsView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors
	locale := s.Locale()
	selected := s.LanguagePreference()
	options := i18n.OptionsForLocale(locale)

	pageContainer(c, &s.LanguageScroll, func() {
		ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(12).Children(func() {
			if md3e.Button(c.Key("language-back"), s.T("desktop.appearance.backSettings"), md3e.ButtonOptions{
				Variant:     md3e.ButtonText,
				LeadingIcon: symbols.ArrowBack.Draw,
			}).Clicked() || c.Shortcut(0, ui.KeyEscape) {
				s.Navigate("settings")
			}
			md3e.TextWith(c, s.NavTitle("language"), md3e.TextOptions{
				Role:       tokens.HeadlineMedium,
				Emphasized: true,
			})
		})

		theme.TonalSurfaceCard(c.Key("language-options-card"), func() {
			ui.Column(c).FillWidth().Gap(10).Children(func() {
				md3e.TextWith(c, s.T("desktop.settings.languageHint"), md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
				ui.Column(c).FillWidth().Gap(8).Children(func() {
					for _, opt := range options {
						opt := opt
						active := selected == opt.Code
						row := ui.ButtonBase(c.Key("language-opt-"+opt.Code)).
							FillWidth().
							Padding(14, 16, 14, 16).
							Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
							AlignItems(ui.Center).
							Justify(ui.SpaceBetween).
							Gap(12).
							Label(opt.NativeLabel)

						bg := cs.SurfaceContainerLow
						if active {
							bg = cs.PrimaryContainer
						} else if row.Hovered() {
							bg = cs.SurfaceContainerHigh
						}
						row.Background(bg)

						row.Children(func() {
							labelColor := cs.OnSurface
							if active {
								labelColor = cs.OnPrimaryContainer
							}
							md3e.TextWith(c, opt.NativeLabel, md3e.TextOptions{
								Role:       tokens.BodyLarge,
								Emphasized: active,
								Color:      labelColor,
							})
							if active {
								ui.Box(c).Size(20, 20).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
									symbols.Check.Draw(p, r, cs.OnPrimaryContainer)
								})
							}
						})

						if row.Clicked() {
							s.SetLanguage(opt.Code)
						}
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{Padding: 20, Radius: theme.RadiusCard})
	})
}
