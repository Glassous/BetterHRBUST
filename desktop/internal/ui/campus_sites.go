package ui

import (
	"fmt"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/symbols"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

func buildCampusSitesView(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors

	pageContainer(c, &s.ResourcesScroll, func() {
		theme.SectionHeader(c, s.T("desktop.campusSites.title"), s.T("desktop.campusSites.subtitle"))

		theme.TonalSurfaceCard(c.Key("campus-sites-tip"), func() {
			ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Center).Children(func() {
				theme.OrganicIconBadge(c, symbols.Public.Draw, theme.OrganicIconBadgeOptions{
					Shape:          theme.OrganicClover4Leaf,
					Size:           40,
					ContainerColor: cs.PrimaryContainer,
					IconColor:      cs.OnPrimaryContainer,
				})
				ui.Column(c).Grow(1).MinWidth(0).Gap(2).Children(func() {
					md3e.TitleText(c, s.T("desktop.campusSites.tipTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
					md3e.BodyText(c, s.T("desktop.campusSites.tipBody"), md3e.TextOptions{
						Role:  tokens.BodySmall,
						Color: cs.OnSurfaceVariant,
					})
				})
			})
		}, theme.TonalSurfaceCardOptions{
			Padding: 16,
			Radius:  theme.RadiusBentoCard,
		})

		shapes := []theme.OrganicKind{
			theme.OrganicCookie9Sided,
			theme.OrganicArch,
			theme.OrganicSoftBurst,
			theme.OrganicClover4Leaf,
		}
		icons := []md3e.IconDraw{
			symbols.Public.Draw,
			symbols.Dashboard.Draw,
			symbols.Person.Draw,
			symbols.Bookmark.Draw,
		}

		md3e.BentoGrid(c.Key("campus-sites-grid"), func() {
			for idx, site := range app.CampusWebSites {
				siteCopy := site
				badgeBg, badgeFg := cs.PrimaryContainer, cs.OnPrimaryContainer
				switch idx % 4 {
				case 1:
					badgeBg, badgeFg = cs.TertiaryContainer, cs.OnTertiaryContainer
				case 2:
					badgeBg, badgeFg = cs.SecondaryContainer, cs.OnSecondaryContainer
				case 3:
					badgeBg, badgeFg = cs.SurfaceContainerHigh, cs.Primary
				}
				theme.TonalSurfaceCard(c.Key(fmt.Sprintf("campus-site-card-%s", siteCopy.ID)), func() {
					ui.Row(c).FillWidth().Gap(12).AlignItems(ui.Start).Children(func() {
						theme.OrganicIconBadge(c, icons[idx%len(icons)], theme.OrganicIconBadgeOptions{
							Shape:          shapes[idx%len(shapes)],
							Size:           42,
							ContainerColor: badgeBg,
							IconColor:      badgeFg,
						})
						ui.Column(c).Grow(1).MinWidth(0).Gap(4).Children(func() {
							ui.Row(c).Gap(6).AlignItems(ui.Center).Wrap().Children(func() {
								md3e.TitleText(c, siteCopy.Name, md3e.TextOptions{
									Role:       tokens.TitleSmall,
									Emphasized: true,
									Color:      cs.OnSurface,
								})
								theme.MetricPill(c, siteCopy.Tag, theme.MetricPillOptions{
									ContainerColor: cs.SurfaceContainerHigh,
									ContentColor:   cs.OnSurfaceVariant,
									Radius:         theme.RadiusBentoTag,
								})
							})
							md3e.BodyText(c, siteCopy.Description, md3e.TextOptions{
								Role:  tokens.BodySmall,
								Color: cs.OnSurfaceVariant,
							})
							md3e.LabelText(c, siteCopy.URL, md3e.TextOptions{
								Role:  tokens.LabelSmall,
								Color: cs.Primary,
							})
						})
						ui.Box(c).Size(16, 16).Shrink(0).Draw(func(p *ui.Painter, r ui.Rect) {
							symbols.OpenInNew.Draw(p, r, cs.OnSurfaceVariant)
						})
					})
				}, theme.TonalSurfaceCardOptions{
					Padding: 16,
					Radius:  theme.RadiusBentoCard,
					Label:   siteCopy.Name,
					OnClick: func() { s.OpenCampusSite(siteCopy) },
				})
			}
		}, md3e.BentoGridOptions{
			CompactColumns:  1,
			MediumColumns:   2,
			ExpandedColumns: 2,
			Gap:             12,
			Label:           s.T("desktop.campusSites.gridLabel"),
		})
	})
}
