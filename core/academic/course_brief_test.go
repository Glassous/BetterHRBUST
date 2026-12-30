package academic

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/parity"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestCourseBriefCampusDay(t *testing.T) {
	cs := []model.CurrentCourse{{CourseID: "A", CourseName: "数据库"}, {CourseID: "B", CourseName: "离散数学"}}
	scores := []model.ScoreRecord{{CourseID: "OLD", CourseName: "数据库"}}
	es := []model.ExamRecord{{CourseID: "A", CourseName: "数据库", Time: "2026-12-29 18:00--19:40"}, {CourseID: "A", Time: "2026-12-30 15:30--17:10", Location: "H407"}, {CourseID: "Q", CourseName: "离散数学", Time: "2026-12-30", Location: "不匹配"}, {CourseName: "数据库", Time: "2027-01-01"}, {CourseName: "离散数学", Time: "待定"}}
	d := Date{2026, 12, 30}
	m := CourseExams(cs, scores, es, d, 15*60)
	if m["A"].Location != "H407" || m["A"].Status != "next" || m["B"].Status != "undated" || m["OLD"].Status != "ambiguous" {
		t.Fatal(m)
	}
	if got := CourseExams(cs, scores, es, d, 16*60)["A"].Status; got != "ongoing" {
		t.Fatal(got)
	}
	if got := CourseExams(cs, scores, es, d, 17*60+10)["A"].Status; got != "ambiguous" {
		t.Fatal(got)
	}
	es = append(es, model.ExamRecord{CourseID: "A", Time: "2026-12-30 15:30--17:10", Location: "H408"})
	if got := CourseExams(cs, scores, es, d, 15*60)["A"]; !got.RoomConflict {
		t.Fatal(got)
	}
}

func TestCourseBriefCrossPlatformFixture(t *testing.T) {
	dir, err := parity.Dir()
	if err != nil {
		t.Fatal(err)
	}
	raw, err := os.ReadFile(filepath.Join(dir, "scenarios", "course-study-brief.json"))
	if err != nil {
		t.Fatal(err)
	}
	var f struct {
		Courses  [][2]string
		Exams    []model.ExamRecord
		Expected map[string][]json.RawMessage
		Now      string
	}
	if err = json.Unmarshal(raw, &f); err != nil {
		t.Fatal(err)
	}
	ts, err := time.Parse(time.RFC3339, f.Now)
	if err != nil {
		t.Fatal(err)
	}
	courses := []model.CurrentCourse{}
	for _, c := range f.Courses {
		courses = append(courses, model.CurrentCourse{CourseID: c[0], CourseName: c[1]})
	}
	result := CourseExams(courses, nil, f.Exams, Date{ts.Year(), int(ts.Month()), ts.Day()}, ts.Hour()*60+ts.Minute())
	for id, e := range f.Expected {
		var state string
		var day, room bool
		if err = json.Unmarshal(e[0], &state); err != nil {
			t.Fatal(err)
		}
		if err = json.Unmarshal(e[1], &day); err != nil {
			t.Fatal(err)
		}
		if err = json.Unmarshal(e[2], &room); err != nil {
			t.Fatal(err)
		}
		got, ok := result[id]
		if !ok {
			got.Status = "none"
		}
		if got.Status != state || got.DateOnly != day || got.RoomConflict != room {
			t.Errorf("%s: got %+v; want %s %v %v", id, got, state, day, room)
		}
	}
}
