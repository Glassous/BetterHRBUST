package screens

import (
	"encoding/json"
	"fmt"
	"strings"

	tea "charm.land/bubbletea/v2"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

type gradeForecastScreen struct {
	open, editing                             bool
	owner, signature                          string
	courseIndex, fieldIndex                   int
	values                                    map[string]string
	manual, target, unknown, draft, errorText string
}
type forecastField struct{ label, value, part string }

func (s *Scores) forecastSource() academic.ForecastSnapshotSources {
	if s.deps.Service == nil || s.deps.Service.Snapshot == nil {
		return academic.ForecastSnapshotSources{}
	}
	snap := s.deps.Service.Snapshot
	source := academic.ForecastSources(snap)
	owner := strings.TrimSpace(snap.Profile().StudentNumber)
	signature, _ := json.Marshal(source.Courses)
	f := &s.forecast
	if f.owner != owner || f.signature != string(signature) {
		*f = gradeForecastScreen{open: f.open, owner: owner, signature: string(signature)}
		s.selectForecast(0, source.Courses)
	}
	return source
}
func (s *Scores) selectForecast(index int, courses []model.CurrentCourse) {
	f := &s.forecast
	if index < 0 || index >= len(courses) {
		index = 0
	}
	f.courseIndex = index
	f.fieldIndex = 0
	f.editing = false
	f.values = map[string]string{}
	f.manual = ""
	f.target = "80"
	f.unknown = ""
	f.draft = ""
	f.errorText = ""
	if len(courses) > 0 {
		parts := academic.AssessmentParts(courses[index].ExamWay)
		if len(parts) > 0 {
			f.unknown = parts[len(parts)-1].Label
		}
		for _, p := range parts {
			if strings.Contains(p.Label, "期末") || strings.Contains(p.Label, "卷面") {
				f.unknown = p.Label
				break
			}
		}
	}
}
func (s *Scores) openForecast() {
	s.forecast = gradeForecastScreen{open: true}
	source := s.forecastSource()
	s.selectForecast(0, source.Courses)
}
func (s *Scores) forecastFields(course model.CurrentCourse) []forecastField {
	f := &s.forecast
	parts := academic.AssessmentParts(course.ExamWay)
	if len(parts) == 0 {
		return []forecastField{{label: "假设总评", value: f.manual, part: "manual"}}
	}
	fields := []forecastField{}
	for _, p := range parts {
		fields = append(fields, forecastField{fmt.Sprintf("%s · %g%%", p.Label, float64(p.Weight)/100), f.values[p.Label], p.Label})
	}
	fields = append(fields, forecastField{"目标总评", f.target, "target"})
	return fields
}
func (s *Scores) moveForecastField(delta int) {
	source := s.forecastSource()
	f := &s.forecast
	if len(source.Courses) == 0 {
		return
	}
	fields := s.forecastFields(source.Courses[f.courseIndex])
	if !f.editing && len(fields) > 0 {
		f.fieldIndex = (f.fieldIndex + delta + len(fields)) % len(fields)
	}
}
func (s *Scores) HandleEsc() (bool, tea.Cmd) {
	if !s.forecast.open {
		return false, nil
	}
	if s.forecast.editing {
		s.forecast.editing = false
		s.forecast.draft = ""
		s.forecast.errorText = ""
	} else {
		s.forecast = gradeForecastScreen{}
	}
	return true, nil
}
func (s *Scores) handleForecastKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	source := s.forecastSource()
	f := &s.forecast
	k := msg.String()
	if k == "esc" {
		s.HandleEsc()
		return s, nil
	}
	if len(source.Courses) == 0 || !source.CoursesAvailable {
		if k == "g" {
			s.forecast = gradeForecastScreen{}
		}
		return s, nil
	}
	course := source.Courses[f.courseIndex]
	fields := s.forecastFields(course)
	if f.editing {
		switch k {
		case "enter":
			if f.draft != "" {
				if _, ok := academic.ForecastHundredths(f.draft); !ok {
					f.errorText = "请输入 0–100、最多两位小数"
					return s, nil
				}
			}
			switch field := fields[f.fieldIndex]; field.part {
			case "manual":
				f.manual = f.draft
			case "target":
				f.target = f.draft
			default:
				f.values[field.part] = f.draft
			}
			f.editing = false
			f.errorText = ""
		case "backspace":
			if len(f.draft) > 0 {
				f.draft = f.draft[:len(f.draft)-1]
			}
		default:
			if len(k) == 1 && strings.Contains("0123456789.", k) && len(f.draft) < 6 {
				f.draft += k
			}
		}
		return s, nil
	}
	switch k {
	case "g":
		s.forecast = gradeForecastScreen{}
	case "left", "h":
		s.selectForecast((f.courseIndex+len(source.Courses)-1)%len(source.Courses), source.Courses)
	case "right", "l":
		s.selectForecast((f.courseIndex+1)%len(source.Courses), source.Courses)
	case "up", "k":
		s.moveForecastField(-1)
	case "down", "j":
		s.moveForecastField(1)
	case "enter":
		f.editing = true
		f.draft = fields[f.fieldIndex].value
		f.errorText = ""
	case "u":
		parts := academic.AssessmentParts(course.ExamWay)
		for i, p := range parts {
			if p.Label == f.unknown {
				f.unknown = parts[(i+1)%len(parts)].Label
				break
			}
		}
	}
	return s, nil
}
func (s *Scores) forecastView(th theme.Theme) string {
	source := s.forecastSource()
	f := &s.forecast
	lines := []string{"假设成绩 · 不修改真实成绩单"}
	footer := "g / Esc 返回"
	if !source.CoursesAvailable || len(source.Courses) == 0 {
		lines = append(lines, "同步当前账号的本学期在修课程后即可试算。")
	} else {
		course := source.Courses[f.courseIndex]
		result := academic.GradeForecast(source.Scores, course, f.values, f.manual, f.target, f.unknown)
		lines = append(lines, fmt.Sprintf("课程 %d/%d · %s · %s", f.courseIndex+1, len(source.Courses), course.CourseName, course.CourseID))
		if course.CreditKnown {
			lines = append(lines, fmt.Sprintf("%s · %g 学分", course.Property, course.Credit))
		}
		if course.ExamWay != "" {
			lines = append(lines, course.ExamWay)
		}
		if result.TargetNeed != nil {
			if *result.TargetNeed > 100 {
				lines = append(lines, "反推：即使满分也无法达到目标总评")
			} else {
				lines = append(lines, fmt.Sprintf("%s 至少 %d 分", f.unknown, *result.TargetNeed))
			}
		} else if f.unknown != "" {
			lines = append(lines, "待反推："+f.unknown+" · 填写其他项目及目标")
		}
		if result.Total != nil && result.Point != nil {
			lines = append(lines, fmt.Sprintf("试算总评 %.2f 分 · 单科绩点 %.2f", *result.Total, *result.Point))
			if source.ScoresAvailable && result.Projection.After != nil {
				before := "—"
				if result.Projection.Before != nil {
					before = fmt.Sprintf("%.2f", *result.Projection.Before)
				}
				lines = append(lines, fmt.Sprintf("试算必修 GPA %.2f · 已出分 %s", *result.Projection.After, before))
				if result.Projection.Repeated {
					lines = append(lines, "已有课程按择优规则合并，学分不重复累加。")
				}
			} else if !source.ScoresAvailable {
				lines = append(lines, "成绩缓存尚未取得；当前仅试算单科。")
			} else {
				lines = append(lines, "该课程不计入必修 GPA。")
			}
		}
		fields := s.forecastFields(course)
		rows := []string{}
		for i, p := range fields {
			value := p.value
			if i == f.fieldIndex && f.editing {
				value = f.draft + "▏"
			}
			if value == "" {
				value = "—"
			}
			mark := "  "
			if i == f.fieldIndex {
				mark = "▶ "
			}
			rows = append(rows, mark+p.label+" · "+value)
		}
		available := max(1, s.Height-len(lines)-5)
		start := max(0, min(f.fieldIndex-available+1, len(rows)-available))
		lines = append(lines, rows[start:min(start+available, len(rows))]...)
		if f.errorText != "" {
			lines = append(lines, f.errorText)
		}
		if f.editing {
			footer = "输入分数 · Enter 确认 · Esc 取消"
		} else {
			footer = "←→课程 · ↑↓项目 · Enter 输入 · u 切换反推项 · g 返回"
		}
	}
	return components.Card{Icon: th.Glyphs.Icons.Scores, Title: "成绩试算", Body: strings.Join(lines, "\n"), Footer: footer, Width: s.Width, Height: s.Height}.Render(th)
}
