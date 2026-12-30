package ui

import (
	"fmt"

	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"

	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
)

// buildMajorsTable 渲染专业设置静态表格（对齐 web MajorsTable.vue：汇总行 + 表格 + 图例）。
func buildMajorsTable(c *ui.Context, s *app.State) {
	cs := md3e.CurrentTheme(c).Colors
	rows := campus.Majors2025Rows
	summary := campus.Majors2025Summary

	ui.Column(c).FillWidth().Gap(12).Children(func() {
		md3e.LabelText(c, s.T("desktop.majors.summary",
			"total", fmt.Sprintf("%d", summary.Total),
			"honors", fmt.Sprintf("%d", summary.Honors),
			"disciplines", fmt.Sprintf("%d", summary.Disciplines),
		), md3e.TextOptions{
			Role:        tokens.LabelMedium,
			Color:       cs.OnSurfaceVariant,
			TabularNums: true,
		})

		columns := []md3e.DataTableColumn{
			{Title: s.T("desktop.majors.colNo"), Width: 44, Numeric: true, Fixed: true},
			{Title: s.T("desktop.majors.colCollege"), Width: 160, Fixed: true},
			{Title: s.T("desktop.majors.colCode"), Width: 84, Mono: true, Fixed: true},
			{Title: s.T("desktop.majors.colName"), Width: 190, MinWidth: 170},
			{Title: s.T("desktop.majors.colHonors"), Width: 112, Fixed: true},
			{Title: s.T("desktop.majors.colCat"), Width: 118, Fixed: true},
			{Title: s.T("desktop.majors.colDisc"), Width: 52, Fixed: true},
			{Title: s.T("desktop.majors.colYear"), Width: 64, Numeric: true, Fixed: true},
		}
		md3e.DataTable(c.Key("majors-table"), columns, len(rows), func(row, col int) {
			r := rows[row]
			switch col {
			case 0:
				md3e.DataTableCellText(c, fmt.Sprintf("%d", r.No), md3e.DataTableCellOptions{Numeric: true, Muted: true})
			case 1:
				// 学院列组首行显示，续行留空模拟合并（web 同款）。
				text := ""
				if row == 0 || rows[row-1].College != r.College {
					text = r.College
				}
				md3e.DataTableCellText(c, text, md3e.DataTableCellOptions{Emphasized: true, MaxLines: 1})
			case 2:
				md3e.DataTableCellText(c, r.Code, md3e.DataTableCellOptions{Mono: true})
			case 3:
				md3e.DataTableCellText(c, r.Name, md3e.DataTableCellOptions{MaxLines: 1})
			case 4:
				md3e.DataTableCellText(c, r.Honors, md3e.DataTableCellOptions{Color: cs.Primary})
			case 5:
				md3e.DataTableCellText(c, r.Category, md3e.DataTableCellOptions{Muted: true, MaxLines: 1})
			case 6:
				md3e.DataTableCellText(c, r.Discipline, md3e.DataTableCellOptions{Muted: true})
			case 7:
				md3e.DataTableCellText(c, r.Year, md3e.DataTableCellOptions{Numeric: true, Muted: true})
			}
		}, md3e.DataTableOptions{
			Label:     s.T("desktop.majors.tableLabel"),
			RowHeight: 32,
			Hairline:  true,
			RowLabel:  func(row int) string { return rows[row].Name },
		}).FillWidth().Height(15 * 32)

		ui.Column(c).
			FillWidth().
			Background(cs.SurfaceContainerLow).
			Radius(theme.ScaledRadius(c, theme.RadiusLarge)).
			Padding(10, 12, 10, 12).
			Gap(6).
			Children(func() {
				md3e.LabelText(c, s.T("desktop.majors.legend"), md3e.TextOptions{
					Role:  tokens.LabelSmall,
					Color: cs.OnSurfaceVariant,
				})
				for i := 0; i < len(campus.HonorLegend); i += 3 {
					start := i
					ui.Row(c).FillWidth().Gap(12).Children(func() {
						for j := start; j < start+3 && j < len(campus.HonorLegend); j++ {
							e := campus.HonorLegend[j]
							ui.Row(c).Grow(1).Gap(6).AlignItems(ui.Center).Children(func() {
								md3e.LabelText(c, e.Symbol, md3e.TextOptions{
									Role:       tokens.LabelMedium,
									Emphasized: true,
									Color:      cs.Primary,
								})
								md3e.BodyText(c, e.Label, md3e.TextOptions{
									Role:     tokens.BodySmall,
									Color:    cs.OnSurfaceVariant,
									MaxLines: 1,
								})
							})
						}
					})
				}
			})
	})
}
