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
					md3e.TextWith(c, "成绩试算", md3e.TextOptions{Role: tokens.TitleMedium, Emphasized: true, Color: cs.OnSurface})
					md3e.TextWith(c, "期末要考多少？", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				})
				label := "打开成绩试算"
				if r.Open {
					label = "收起成绩试算"
				}
				if md3e.Button(c.Key("forecast-open"), label, md3e.ButtonOptions{Variant: md3e.ButtonTonal, Size: tokens.SizeS}).Clicked() {
					r.Open = !r.Open
				}
			})
			if !r.Open {
				return
			}
			if !source.CoursesAvailable || len(source.Courses) == 0 {
				md3e.TextWith(c, "同步当前账号的本学期在修课程后即可试算。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				return
			}
			choices := make([]md3e.SelectChoice[int], 0, len(source.Courses))
			for i, course := range source.Courses {
				choices = append(choices, md3e.SelectChoice[int]{Value: i, Label: course.CourseName + " · " + course.CourseID})
			}
			md3e.Select(c.Key("forecast-course"), &r.Selected, choices, md3e.SelectOptions[int]{Label: "本学期课程", Variant: md3e.TextFieldOutlined, OnChanged: func(i int) { s.SelectForecastCourse(i, source.Courses) }}).MinWidth(240)
			course := source.Courses[r.Selected]
			metadata := course.Property
			if course.CreditKnown {
				metadata += fmt.Sprintf(" · %g 学分", course.Credit)
			}
			if metadata != "" {
				md3e.TextWith(c, metadata, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
			if course.ExamWay != "" {
				md3e.TextWith(c, course.ExamWay, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			}
			md3e.TextWith(c, "以下都是假设分数，成绩单不会变化。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
			parts := academic.AssessmentParts(course.ExamWay)
			if len(parts) == 0 {
				md3e.TextWith(c, "考核比例不完整或包含额外条件，可直接填入假设总评。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				theme.TextInput(c, "forecast-manual", &r.Manual, theme.TextInputOptions{Label: "假设总评", MaxLength: 6}).Width(160)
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
					md3e.Select(c.Key("forecast-unknown"), &r.Unknown, options, md3e.SelectOptions[string]{Label: "待反推项目", Variant: md3e.TextFieldOutlined}).MinWidth(150)
					theme.TextInput(c, "forecast-target", &r.Target, theme.TextInputOptions{Label: "目标总评", MaxLength: 6}).Width(140)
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
					md3e.TextWith(c, "填好目标和其余各项分数。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
				} else if *v.TargetNeed > 100 {
					md3e.TextWith(c, "即使这一项满分，也达不到目标总评。", md3e.TextOptions{Role: tokens.TitleSmall, Color: cs.OnSurface})
				} else {
					md3e.TextWith(c, fmt.Sprintf("%s 至少 %d 分", r.Unknown, *v.TargetNeed), md3e.TextOptions{Role: tokens.HeadlineSmall, Color: cs.Primary, Emphasized: true, TabularNums: true})
				}
			}
			if invalid {
				md3e.TextWith(c, "请输入 0–100 之间的分数，最多两位小数。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.Error})
			}
			if v.Total != nil && v.Point != nil {
				ui.Column(c).FillWidth().Gap(8).Padding(12).Radius(14).Background(cs.SurfaceContainerHigh).Children(func() {
					ui.Row(c).FillWidth().Wrap().Gap(12).Children(func() {
						forecastMetric(c, th, "试算总评", fmt.Sprintf("%.2f 分", *v.Total))
						forecastMetric(c, th, "单科绩点", fmt.Sprintf("%.2f", *v.Point))
						if source.ScoresAvailable && v.Projection.After != nil {
							forecastMetric(c, th, "试算必修 GPA", fmt.Sprintf("%.2f", *v.Projection.After))
						}
					})
					if !source.ScoresAvailable {
						md3e.TextWith(c, "成绩缓存尚未取得，可先试算单科；同步成绩后可试算整体 GPA。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
					} else if v.Projection.After != nil {
						before := "—"
						if v.Projection.Before != nil {
							before = fmt.Sprintf("%.2f", *v.Projection.Before)
						}
						md3e.TextWith(c, "已出分必修 GPA · "+before, md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						if v.Projection.Repeated {
							md3e.TextWith(c, "已有本课程成绩，按择优规则试算，不重复累计学分。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
						}
					} else {
						md3e.TextWith(c, "该课没有可计入的必修学分。", md3e.TextOptions{Role: tokens.BodySmall, Color: cs.OnSurfaceVariant})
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
