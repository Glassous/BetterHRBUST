package ui

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

func buildInterfacePalettes(c *ui.Context, s *app.State) {
	a := &s.Dashboard.Layout.Appearance
	md3e.TextWith(c, "界面配色", md3e.TextOptions{Role: tokens.TitleSmall})
	md3e.RadioGroup(c.Key("interface-palettes"), func() {
		option := func(id, label string) {
			if md3e.Radio(c.Key("interface-palette-"+id), &a.InterfacePalette, id, label).Changed() {
				s.SaveAppearance()
			}
		}
		option("", "原有配色")
		for _, p := range theme.InterfacePalettes {
			option(p.ID, p.Label)
		}
	}, md3e.RadioGroupOptions{Label: "界面配色", Horizontal: true}).FillWidth().Wrap().Gap(8)
	hint := "同时调整浅色和深色的背景、卡片与控件，不更换概览封面。"
	if a.InterfacePalette != "" {
		hint = "切回「原有配色」可恢复之前的品牌、系统或莫奈设置；概览封面不变。"
	}
	md3e.TextWith(c, hint, md3e.TextOptions{Role: tokens.BodySmall, Color: md3e.CurrentTheme(c).Colors.OnSurfaceVariant})
}
