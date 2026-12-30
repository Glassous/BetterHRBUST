package campus

import (
	"os"
	"reflect"
	"testing"
)

func TestPlanRowsRequireUnambiguousGroupFromSource(t *testing.T) {
	b, e := os.ReadFile("../../shared/parity/scenarios/plan-group-membership.html")
	if e != nil {
		t.Fatal(e)
	}
	found := map[string][]string{}
	for _, g := range parseCurriculumPlan(string(b)).Groups {
		for _, c := range g.Courses {
			key := g.ID
			if key == "" {
				key = g.Name
			}
			found[key] = append(found[key], c.Code)
		}
	}
	want := map[string][]string{"G": {"A", "B"}, "H": {"X"}, "P": {"LAB"}, "专业选修": {"NO-DUP"}, "Z": {"NO-MATCH"}, "未归类课程": {"NO-GROUP"}}
	if !reflect.DeepEqual(found, want) {
		t.Fatalf("parsed course membership: %v", found)
	}
}
