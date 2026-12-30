package academic

import (
	"encoding/json"
	"os"
	"reflect"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestRevisionSharedVectors(t *testing.T) {
	var f struct {
		Cases []struct {
			Name, Now string
			Budget    int
			Exams     []model.ExamRecord
			Courses   []model.CurrentCourse
			Expected  struct {
				ExamNames   []string
				Dates       [][]any
				Unallocated [][]any
			}
		}
	}
	raw, err := os.ReadFile("../../shared/revision-planner-vectors.json")
	if err != nil {
		t.Fatal(err)
	}
	if err = json.Unmarshal(raw, &f); err != nil {
		t.Fatal(err)
	}
	for _, c := range f.Cases {
		t.Run(c.Name, func(t *testing.T) {
			now, err := time.Parse(time.RFC3339, c.Now)
			if err != nil {
				t.Fatal(err)
			}
			entries := RevisionExams(c.Exams, c.Courses, now)
			names := []string{}
			for _, entry := range entries {
				names = append(names, entry.Name)
			}
			if !reflect.DeepEqual(names, c.Expected.ExamNames) {
				t.Fatalf("names %v != %v", names, c.Expected.ExamNames)
			}
			plan := BlankRevisionPlan()
			plan.Budget = c.Budget
			allocation := AllocateRevision(entries, plan, now)
			dates := [][]any{}
			for _, row := range allocation.Days {
				dates = append(dates, []any{row.Day, float64(row.Total)})
			}
			missing := [][]any{}
			for _, row := range allocation.Unallocated {
				missing = append(missing, []any{row.Course, float64(row.Minutes)})
			}
			if !reflect.DeepEqual(dates, c.Expected.Dates) || !reflect.DeepEqual(missing, c.Expected.Unallocated) {
				t.Fatalf("dates/missing %v %v != %v %v", dates, missing, c.Expected.Dates, c.Expected.Unallocated)
			}
		})
	}
}
func TestRevisionTasksStableAcrossReschedule(t *testing.T) {
	now, _ := time.Parse(time.RFC3339, "2026-12-27T10:00:00+08:00")
	old := model.ExamRecord{CourseID: "A", CourseName: "算法", Time: "2026-12-30 10:00-12:00"}
	newer := old
	newer.Time = "2027-01-05 10:00-12:00"
	rows := RevisionExams([]model.ExamRecord{old, old}, nil, now)
	if len(rows) != 1 {
		t.Fatal(rows)
	}
	a := rows[0]
	b := RevisionExams([]model.ExamRecord{newer}, nil, now)[0]
	if a.Key != b.Key {
		t.Fatalf("same semester reschedule changed key %q -> %q", a.Key, b.Key)
	}
	x := RevisionExams([]model.ExamRecord{old, newer}, nil, now)
	y := RevisionExams([]model.ExamRecord{newer, old}, nil, now)
	if len(x) != 2 || x[0].Key == x[1].Key || x[0].Key != y[0].Key || x[1].Key != y[1].Key {
		t.Fatal("different events should remain stable")
	}
	p, err := UpdateRevisionPlan(BlankRevisionPlan(), RevisionAction{Kind: "add", Exam: a, Title: "刷实际题"})
	if err != nil || RevisionTasks(p, b)[3].Title != "刷实际题" {
		t.Fatalf("%v %v", p, err)
	}
	zero := 0
	p, err = UpdateRevisionPlan(p, RevisionAction{Kind: "progress", Exam: b, TaskID: "outline", Minutes: 10, ExpectedDone: &zero})
	if err != nil {
		t.Fatal(err)
	}
	_, err = UpdateRevisionPlan(p, RevisionAction{Kind: "progress", Exam: b, TaskID: "outline", Minutes: 10, ExpectedDone: &zero})
	if err == nil {
		t.Fatal("stale chunk must not increment again")
	}
	p, err = UpdateRevisionPlan(p, RevisionAction{Kind: "duration", Exam: b, TaskID: "outline", Value: 5})
	if err != nil || RevisionTasks(p, b)[0].Done != 5 {
		t.Fatal(p, err)
	}
}
func TestRevisionRealCourseMetadata(t *testing.T) {
	now, _ := time.Parse(time.RFC3339, "2026-12-30T13:00:00+08:00")
	records := []model.ExamRecord{{CourseID: "Q", CourseName: "软件质量", Time: "2026-12-30 15:30-17:10"},
		{CourseID: "X", CourseName: "已开考", Time: "2026-12-30 12:00-14:00"}}
	c := model.DecodeCurrentCourse(map[string]any{"courseId": "Q", "courseName": "软件质量", "credit": json.Number("2"), "examWay": "平时20%+期末60%+实验20%", "property": "必修"})
	e := RevisionExams(records, []model.CurrentCourse{c}, now)
	if len(e) != 1 || e[0].Credit == nil || *e[0].Credit != 2 || e[0].Assessment != "平时20%+期末60%+实验20%" {
		t.Fatal(e)
	}
	c.CourseID = "other"
	e = RevisionExams(records, []model.CurrentCourse{c}, now)
	if e[0].Credit != nil || e[0].Assessment != "" {
		t.Fatal("same name, different ID mismatch")
	}
	d, start := revisionExamTime("2026-02-30 08:10-09:50")
	if d != "" || start != nil {
		t.Fatal(d, start)
	}
	d, start = revisionExamTime("2026-12-30 10:00-09:00")
	if d != "2026-12-30" || start != nil {
		t.Fatal(d, start)
	}
}
