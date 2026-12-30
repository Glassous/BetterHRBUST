package store

import (
	"fmt"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestRevisionPlanAccountIsolation(t *testing.T) {
	w := NewWriter(t.TempDir())
	w.ports = []int{}
	owner := func(name string) {
		t.Helper()
		_, err := w.Apply(Patch{Set: map[string]string{model.KeyProfile: fmt.Sprintf("{\"studentNumber\":%q}", name), "unrelated": "preserve"}})
		if err != nil {
			t.Fatal(err)
		}
	}
	owner("A")
	e := academic.RevisionExam{Key: "exam:A", Name: "算法"}
	if _, err := w.MutateRevisionPlan("A", academic.RevisionAction{Kind: "add", Exam: e, Title: "A的任务"}); err != nil {
		t.Fatal(err)
	}
	if _, err := w.MutateRevisionPlan("A", academic.RevisionAction{Kind: "budget", Value: 120}); err != nil {
		t.Fatal(err)
	}
	owner("B")
	if _, err := w.MutateRevisionPlan("A", academic.RevisionAction{Kind: "budget", Value: 90}); err == nil {
		t.Fatal("old owner mutation allowed")
	}
	b, err := w.LoadRevisionPlan("B")
	if err != nil || b.Budget != 180 || len(b.Exams) != 0 {
		t.Fatal(b, err)
	}
	if _, err = w.MutateRevisionPlan("B", academic.RevisionAction{Kind: "budget", Value: 60}); err != nil {
		t.Fatal(err)
	}
	owner("A")
	saved, err := w.LoadRevisionPlan("A")
	if err != nil || saved.Budget != 120 || academic.RevisionTasks(saved, e)[3].Title != "A的任务" {
		t.Fatal(saved, err)
	}
	raw, _, err := w.ReadKey("unrelated")
	if err != nil || raw != "preserve" {
		t.Fatal(raw, err)
	}
	if _, err = w.Apply(Patch{Set: map[string]string{RevisionPlanKey("A"): "broken-json"}}); err != nil {
		t.Fatal(err)
	}
	if _, err = w.MutateRevisionPlan("A", academic.RevisionAction{Kind: "budget", Value: 90}); err == nil {
		t.Fatal("corrupt plan overwritten")
	}
	raw, _, err = w.ReadKey(RevisionPlanKey("A"))
	if raw != "broken-json" || err != nil {
		t.Fatal(raw, err)
	}
}
