package academic

import (
	"math"
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// CourseExamBrief describes the next identifiable examination from the local snapshot.
type CourseExamBrief struct {
	Status       string
	Time         string
	Location     string
	DateOnly     bool
	RoomConflict bool
	order        int64
}

func (b CourseExamBrief) Label() string {
	switch b.Status {
	case "ongoing", "next":
		label := "下一场考试"
		if b.Status == "ongoing" {
			label = "正在考试"
		}
		line := label + "：" + b.Time
		if b.DateOnly {
			line += " · 时段待定"
		}
		if b.RoomConflict {
			return line + " · 同一时间的考场记录不一致"
		}
		if b.Location != "" {
			return line + " · " + b.Location
		}
		return line + " · 考场待定"
	case "undated":
		return "已列入考试日程，时间待定"
	case "ambiguous":
		return "同名课程缺少课程号，请核对考试日程"
	default:
		return "当前记录里没有后续场次"
	}
}

// CourseExams joins by course ID. A supplied ID must not relabel another course;
// only a missing ID may fall back to an unambiguous full name, including history.
func CourseExams(courses []model.CurrentCourse, scores []model.ScoreRecord, exams []model.ExamRecord, today Date, minute int) map[string]CourseExamBrief {
	names := map[string]map[string]bool{}
	ids := map[string]bool{}
	add := func(id, name string) {
		id = strings.TrimSpace(id)
		name = strings.TrimSpace(name)
		if id == "" {
			return
		}
		ids[id] = true
		if name != "" {
			if names[name] == nil {
				names[name] = map[string]bool{}
			}
			names[name][id] = true
		}
	}
	for _, c := range courses {
		add(c.CourseID, c.CourseName)
	}
	for _, c := range scores {
		add(c.CourseID, c.CourseName)
	}
	result := map[string]CourseExamBrief{}
	ambiguous := map[string]bool{}
	now := today.DayNumber()*1440 + int64(minute)
	for _, e := range exams {
		brief := CourseExamBrief{Status: "undated", order: math.MaxInt64, Time: strings.TrimSpace(e.Time), Location: strings.TrimSpace(e.Location)}
		if p, ok := ParseExamTime(e.Time); ok && time.Date(p.Date.Year, time.Month(p.Date.Month), p.Date.Day, 0, 0, 0, 0, time.UTC).Day() == p.Date.Day {
			start := p.Date.DayNumber() * 1440
			end := start + 1440
			brief.order = end - 1
			brief.Status = "next"
			brief.DateOnly = !p.HasStart
			if p.HasStart && p.HasEnd {
				brief.order = start + int64(p.StartHour*60+p.StartMinute)
				end = start + int64(p.EndHour*60+p.EndMinute)
				if brief.order <= now {
					brief.Status = "ongoing"
				}
			}
			if end <= now {
				continue
			}
		}
		id := strings.TrimSpace(e.CourseID)
		if id == "" {
			matches := names[strings.TrimSpace(e.CourseName)]
			if len(matches) != 1 {
				for k := range matches {
					ambiguous[k] = true
				}
				continue
			}
			for k := range matches {
				id = k
			}
		}
		if !ids[id] {
			continue
		}
		prior, ok := result[id]
		if !ok || brief.order < prior.order {
			result[id] = brief
		} else if brief.order == prior.order && brief.Status != "undated" && brief.Location != prior.Location {
			prior.RoomConflict = true
			result[id] = prior
		}
	}
	for id := range ambiguous {
		if _, ok := result[id]; !ok {
			result[id] = CourseExamBrief{Status: "ambiguous"}
		}
	}
	return result
}
