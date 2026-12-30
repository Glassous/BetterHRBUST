package ui

import (
	"fmt"
	"strconv"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

func buildGradeForecastPanel(c *ui.Context, s *app.State, th *md3e.Theme) {
	cs := th.Colors
	source := s.ForecastSource()
	r := &s.GradeForecast
	theme.TonalSurfaceCard(c.Key("grade-forecast"), func() {
		ui.Column(c).FillWidth().MinWidth(0).Gap(12).Children(func() {
			ui.Row(c).FillWidth().Wrap().AlignItems(ui.Center).Gap(10).Justify(ui.SpaceBetween).Children(func() {
				ui.Column(c).Grow(1).MinWidth(0).Gap(3).Children(func() {
					md3e.TextWith(c, s.T("desktop.forecast.title"), md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: cs.OnSurface})
					md3e.TextWith(c, s.T("desktop.forecast.subtitle"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				})
				label := s.T("desktop.forecast.open")
				if r.Open {
					label = s.T("desktop.forecast.collapse")
				}
				if md3e.Button(c.Key("forecast-open"), label, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS}).Clicked() {
					r.Open = !r.Open
				}
			})
			if !r.Open {
				return
			}
			if !source.CoursesAvailable || len(source.Courses) == 0 {
				md3e.TextWith(c, s.T("desktop.forecast.syncHint"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				return
			}
			choices := make([]md3e.SelectChoice[int], 0, len(source.Courses))
			for i, course := range source.Courses {
				choices = append(choices, md3e.SelectChoice[int]{Value: i, Label: course.CourseName + " · " + course.CourseID})
			}
			md3e.Select(c.Key("forecast-course"), &r.Selected, choices, md3e.SelectOptions[int]{Label: s.T("desktop.forecast.currentCourse"), Variant: md3e.TextFieldOutlined, OnChanged: func(i int) { s.SelectForecastCourse(i, source.Courses) }}).MinWidth(240)
			course := source.Courses[r.Selected]
			metadata := course.Property
			if course.CreditKnown {
				metadata += s.T("desktop.forecast.creditFmt", "n", fmt.Sprintf("%g", course.Credit))
			}
			if metadata != "" {
				md3e.TextWith(c, metadata, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
			if course.ExamWay != "" {
				md3e.TextWith(c, course.ExamWay, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
			md3e.TextWith(c, s.T("desktop.forecast.disclaimer"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			parts := academic.AssessmentParts(course.ExamWay)
			if len(parts) == 0 {
				md3e.TextWith(c, s.T("desktop.forecast.manualHint"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				theme.TextInput(c, "forecast-manual", &r.Manual, theme.TextInputOptions{Label: s.T("desktop.forecast.manualLabel"), MaxLength: 6}).Width(160)
			} else {
				ui.Row(c).FillWidth().Wrap().Gap(10).Children(func() {
					for i, p := range parts {
						value := r.Values[p.Label]
						theme.TextInput(c, "forecast-part-"+strconv.Itoa(i), value, theme.TextInputOptions{Label: fmt.Sprintf("%s · %g%%", p.Label, float64(p.Weight)/100), MaxLength: 6}).Width(170)
					}
				})
				ui.Row(c).FillWidth().Wrap().Gap(8).AlignItems(ui.Center).Children(func() {
					options := []md3e.SelectChoice[string]{}
					for _, p := range parts {
						options = append(options, md3e.SelectChoice[string]{Value: p.Label, Label: p.Label})
					}
					md3e.Select(c.Key("forecast-unknown"), &r.Unknown, options, md3e.SelectOptions[string]{Label: s.T("desktop.forecast.unknownItem"), Variant: md3e.TextFieldOutlined}).MinWidth(150)
					theme.TextInput(c, "forecast-target", &r.Target, theme.TextInputOptions{Label: s.T("desktop.forecast.targetLabel"), MaxLength: 6}).Width(140)
				})
			}
			v := academic.GradeForecast(source.Scores, course, r.ComponentScores(), r.Manual, r.Target, r.Unknown)
			invalid := false
			if len(parts) == 0 {
				if _, ok := academic.ForecastHundredths(r.Manual); r.Manual != "" && !ok {
					invalid = true
				}
			} else {
				if _, ok := academic.ForecastHundredths(r.Target); r.Target != "" && !ok {
					invalid = true
				}
				for _, raw := range r.ComponentScores() {
					if _, ok := academic.ForecastHundredths(raw); raw != "" && !ok {
						invalid = true
					}
				}
				if v.TargetNeed == nil {
					md3e.TextWith(c, s.T("desktop.forecast.fillHint"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				} else if *v.TargetNeed > 100 {
					md3e.TextWith(c, s.T("desktop.forecast.unreachable"), md3e.TextOptions{Role: tokens.TitleSmall, Color: cs.OnSurface})
				} else {
					md3e.TextWith(c, s.T("desktop.forecast.needAtLeast", "item", r.Unknown, "score", fmt.Sprintf("%d", *v.TargetNeed)), md3e.TextOptions{Role: tokens.HeadlineSmall, Color: cs.Primary, Emphasized: true, TabularNums: true})
				}
			}
			if invalid {
				md3e.TextWith(c, s.T("desktop.forecast.invalidScore"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
			}
			if v.Total != nil && v.Point != nil {
				ui.Column(c).FillWidth().Gap(8).Padding(12).Radius(14).Background(cs.SurfaceContainerHigh).Children(func() {
					ui.Row(c).FillWidth().Wrap().Gap(12).Children(func() {
						forecastMetric(c, th, s.T("desktop.forecast.estTotal"), s.T("desktop.forecast.scoreUnit", "score", fmt.Sprintf("%.2f", *v.Total)))
						forecastMetric(c, th, s.T("desktop.forecast.estPoint"), fmt.Sprintf("%.2f", *v.Point))
						if source.ScoresAvailable && v.Projection.After != nil {
							forecastMetric(c, th, s.T("desktop.forecast.estReqGPA"), fmt.Sprintf("%.2f", *v.Projection.After))
						}
					})
					if !source.ScoresAvailable {
						md3e.TextWith(c, s.T("desktop.forecast.noScoreCache"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					} else if v.Projection.After != nil {
						before := "—"
						if v.Projection.Before != nil {
							before = fmt.Sprintf("%.2f", *v.Projection.Before)
						}
						md3e.TextWith(c, s.T("desktop.forecast.currentReqGPA", "before", before), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						if v.Projection.Repeated {
							md3e.TextWith(c, s.T("desktop.forecast.repeatedHint"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						}
					} else {
						md3e.TextWith(c, s.T("desktop.forecast.noReqCredit"), md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					}
				})
			}
		})
	})
}

func forecastMetric(c *ui.Context, th *md3e.Theme, label, value string) {
	ui.Column(c).Grow(1).MinWidth(110).Gap(3).Children(func() {
		md3e.TextWith(c, label, md3e.TextOptions{Role: tokens.LabelMedium, Color: th.Colors.OnSurfaceVariant})
		md3e.TextWith(c, value, md3e.TextOptions{Role: tokens.HeadlineSmall, Emphasized: true, Color: th.Colors.Primary, TabularNums: true})
	})
}
