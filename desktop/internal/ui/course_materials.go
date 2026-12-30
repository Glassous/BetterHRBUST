package ui

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

func materialSelectionKey(c courseDirectoryItem) string { return c.ID + "\x00" + c.Name }
func buildCourseMaterialsView(c *ui.Context, s *app.State, item courseDirectoryItem, directory []courseDirectoryItem) {
	cs := md3e.CurrentTheme(c).Colors
	pageContainer(c, &s.CourseMaterialScroll, func() {
		if md3e.Button(c.Key("course-material-back"), s.T("desktop.materials.back"), md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
			s.PlanCourses.MaterialKey = ""
		}
		theme.SectionHeader(c, item.Name, s.T("desktop.materials.subtitlePrefix", "id", nonEmptyText(item.ID, s.T("desktop.materials.noID"))))
		theme.TonalSurfaceCard(c.Key("course-material-community"), func() {
			ui.Column(c).FillWidth().Gap(8).Children(func() {
				md3e.TitleText(c, s.T("desktop.materials.communityTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
				note := s.T("desktop.materials.communityNote")
				for _, v := range directory {
					if v.Name == item.Name && v.ID != item.ID {
						note = s.T("desktop.materials.communityDup")
						break
					}
				}
				links := academic.CommunityCourseLinks(item.Name)
				if len(links) == 0 {
					note = s.T("desktop.materials.communityNoName")
				}
				md3e.BodyText(c, note, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				ui.Row(c).FillWidth().Wrap().Gap(8).Children(func() {
					for i, link := range links {
						variant := md3e.ButtonOutlined
						if i == 0 {
							variant = md3e.ButtonTonal
						}
						if md3e.Button(c.Key(fmt.Sprintf("community-%d", i)), link.Label, md3e.ButtonOptions{Variant: variant, Size: tokens.SizeS}).Clicked() {
							s.OpenInSystemBrowser(link.URL)
						}
					}
				})
			})
		}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusCard})
		theme.TonalSurfaceCard(c.Key("course-material-school"), func() {
			ui.Column(c).FillWidth().Gap(8).Children(func() {
				md3e.TitleText(c, s.T("desktop.materials.schoolTitle"), md3e.TextOptions{Role: tokens.TitleSmall, Emphasized: true})
				cat, err := academic.LoadResources()
				if err != nil {
					md3e.BodyText(c, s.T("desktop.materials.indexErr"), md3e.TextOptions{Role: tokens.BodySmall})
				} else {
					stamp := cat.UpdatedAt
					if len(stamp) > 10 {
						stamp = stamp[:10]
					}
					md3e.BodyText(c, s.T("desktop.materials.localIndex", "stamp", stamp), md3e.TextOptions{Role: tokens.LabelMedium, Color: cs.OnSurfaceVariant})
					matches := academic.MatchSchoolMaterials(cat, item.ID, item.Name)
					if len(matches) == 0 {
						md3e.BodyText(c, s.T("desktop.materials.noMatch"), md3e.TextOptions{Role: tokens.BodyMedium})
					}
					for i, article := range matches {
						if md3e.Button(c.Key(fmt.Sprintf("school-%d", i)), article.Title, md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
							s.OpenExternal(article.URL)
						}
					}
				}
				if md3e.Button(c.Key("all-school-material"), s.T("desktop.materials.browseAll"), md3e.ButtonOptions{Variant: md3e.ButtonText, Size: tokens.SizeS}).Clicked() {
					s.Navigate("resources")
				}
			})
		}, theme.TonalSurfaceCardOptions{Padding: 16, Radius: theme.RadiusCard})
	})
}
