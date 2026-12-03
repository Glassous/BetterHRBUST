package ui

import (
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

// buildExamsView 渲染独立的考试日程页面。
func buildExamsView(c *ui.Context, s *app.State) {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	pageContainer(c, &s.ExamsScroll, func() {
		ui.Row(c).FillWidth().Justify(ui.SpaceBetween).AlignItems(ui.Center).Wrap().Gap(12).Children(func() {
			ui.Column(c).Gap(2).Children(func() {
				md3e.TextWith(c, "考试日程", md3e.TextOptions{
					Role:       tokens.HeadlineMedium,
					Emphasized: true,
					Color:      cs.OnBackground,
				})
				md3e.TextWith(c, "近期倒计时与历年全部考试安排，均可导出为日历。", md3e.TextOptions{
					Role:  tokens.BodySmall,
					Color: cs.OnSurfaceVariant,
				})
			})
		})

		buildExamsTab(c, s, th)
	})
}
