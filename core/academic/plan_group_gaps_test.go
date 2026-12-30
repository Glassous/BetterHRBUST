package academic

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/model"
	"os"
	"reflect"
	"testing"
)

func TestPlanGroupGapFixtures(t *testing.T) {
	b, e := os.ReadFile("../../shared/parity/scenarios/plan-group-gaps.json")
	if e != nil {
		t.Fatal(e)
	}
	var f struct {
		Cases []struct {
			Label  string
			Major  string
			Groups []model.PlanGroup
			Scores []model.ScoreRecord
			Rows   map[string]PlanGroupGap
		}
	}
	if e = json.Unmarshal(b, &f); e != nil {
		t.Fatal(e)
	}
	for _, c := range f.Cases {
		t.Run(c.Label, func(t *testing.T) {
			out := ComparePlanGroups(c.Groups, c.Scores, c.Major)
			if !reflect.DeepEqual(out, c.Rows) {
				t.Errorf("result %v expected %v", out, c.Rows)
			}
		})
	}
}
