package app

import (
	"encoding/json"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

type GradeForecastUIState struct {
	Owner                   string
	Signature               string
	Open                    bool
	Selected                int
	Values                  map[string]*string
	Target, Unknown, Manual string
}

// Reset only when account, course metadata, or selected course changes.
func (s *State) ForecastSource() academic.ForecastSnapshotSources {
	source := academic.ForecastSources(s.Snapshot)
	owner := ""
	if s.Snapshot != nil {
		owner = strings.TrimSpace(s.Snapshot.Profile().StudentNumber)
	}
	signature, _ := json.Marshal(source.Courses)
	r := &s.GradeForecast
	if r.Owner != owner {
		*r = GradeForecastUIState{Owner: owner, Signature: string(signature)}
		s.SelectForecastCourse(0, source.Courses)
	} else if r.Signature != string(signature) {
		r.Signature = string(signature)
		s.SelectForecastCourse(0, source.Courses)
	}
	if r.Values == nil {
		s.SelectForecastCourse(r.Selected, source.Courses)
	}
	return source
}
func (s *State) SelectForecastCourse(index int, courses []model.CurrentCourse) {
	r := &s.GradeForecast
	if index < 0 || index >= len(courses) {
		index = 0
	}
	r.Selected = index
	r.Values = map[string]*string{}
	r.Target = "80"
	r.Unknown = ""
	r.Manual = ""
	if len(courses) > 0 {
		parts := academic.AssessmentParts(courses[index].ExamWay)
		for _, p := range parts {
			empty := ""
			r.Values[p.Label] = &empty
		}
		if len(parts) > 0 {
			r.Unknown = parts[len(parts)-1].Label
		}
		for _, p := range parts {
			if strings.Contains(p.Label, "期末") || strings.Contains(p.Label, "卷面") {
				r.Unknown = p.Label
				break
			}
		}
	}
}

func (r *GradeForecastUIState) ComponentScores() map[string]string {
	result := map[string]string{}
	for label, value := range r.Values {
		if value != nil {
			result[label] = *value
		}
	}
	return result
}
