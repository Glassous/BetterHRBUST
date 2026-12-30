package query_test

import (
	"context"
	"encoding/json"
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"os"
	"reflect"
	"testing"
)

func TestPlanSearchMatchesChildCourseAndKeepsDegreeTotals(t *testing.T) {
	raw, err := os.ReadFile("../../shared/parity/scenarios/plan-search.json")
	if err != nil {
		t.Fatal(err)
	}
	var input struct {
		Groups []model.PlanGroup
		Cases  []struct {
			Keyword string
			Rows    map[string][]string
		}
	}
	if err := json.Unmarshal(raw, &input); err != nil {
		t.Fatal(err)
	}
	plan, _ := json.Marshal(map[string]any{"groups": input.Groups, "totalRequiredCredits": 155})
	svc := query.New(model.NewFromPairs(t.TempDir(), map[string]string{model.KeyPlan: string(plan), model.KeyScores: `[{"courseId":"CS207","courseName":"数据库原理","property":"必修","credit":3,"score":"85","passed":true}]`}), query.Clock{}, "test")
	all := svc.Plan(query.Options{})
	for _, c := range input.Cases {
		t.Run(c.Keyword, func(t *testing.T) {
			out := svc.Plan(query.Options{Group: c.Keyword})
			got := map[string][]string{}
			for _, g := range out.Groups {
				codes := []string{}
				for _, x := range g.Courses {
					codes = append(codes, x.Code)
				}
				got[g.ID] = codes
			}
			if !reflect.DeepEqual(got, c.Rows) {
				t.Errorf("课程不符：got %v want %v", got, c.Rows)
			}
			if !reflect.DeepEqual(out.Progress, all.Progress) || out.TotalRequiredCredits == nil || *out.TotalRequiredCredits != 155 {
				t.Errorf("检索改变了原始培养方案总进度：%+v", out)
			}
		})
	}
}

func TestPlanToolCapsMatchedDetailsAndReportsGroupCount(t *testing.T) {
	groups := make([]model.PlanGroup, 0, 43)
	for i := 0; i < 43; i++ {
		g := model.PlanGroup{ID: fmt.Sprint(i), Name: "基础课组"}
		for j := 0; j < 4; j++ {
			g.Courses = append(g.Courses, model.PlanCourse{Name: "课程", Code: fmt.Sprintf("C-%d-%d", i, j)})
		}
		groups = append(groups, g)
	}
	plan, _ := json.Marshal(map[string]any{"groups": groups, "totalRequiredCredits": 155})
	svc := query.New(model.NewFromPairs(t.TempDir(), map[string]string{model.KeyPlan: string(plan)}), query.Clock{}, "fixture")
	raw, err := query.NewToolset(svc).Invoke(context.Background(), "query_plan", json.RawMessage(`{"group":"t"}`))
	if err != nil {
		t.Fatal(err)
	}
	empty := raw.(query.ToolResult)
	if empty.Meta.Total != 0 {
		t.Fatal(empty.Meta)
	}
	raw, err = query.NewToolset(svc).Invoke(context.Background(), "query_plan", json.RawMessage(`{"group":"课程"}`))
	if err != nil {
		t.Fatal(err)
	}
	out := raw.(query.ToolResult)
	if out.Meta.Total != 43 || !out.Meta.Truncated {
		t.Fatal(out.Meta)
	}
	data := out.Data.(map[string]any)
	entries := data["groups"].([]map[string]any)
	total := 0
	for _, g := range entries {
		total += len(g["courses"].([]model.PlanCourse))
	}
	if len(entries) != query.MaxToolRecords || total != query.MaxToolRecords || !entries[len(entries)-1]["truncated"].(bool) {
		t.Fatal(len(entries), total)
	}
}
