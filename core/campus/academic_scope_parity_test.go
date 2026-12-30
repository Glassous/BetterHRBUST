package campus

import (
	"encoding/json"
	"os"
	"testing"
	"time"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestAcademicScopeSharedParity(t *testing.T) {
	var fixture struct {
		Cases []struct {
			Name, Account, Profile, StudentID, Year, Term, Date, Start, Through string
			Expected                                                            bool
		}
	}
	b, err := os.ReadFile("../../shared/testdata/academic-term-scope.json")
	if err != nil {
		t.Fatal(err)
	}
	if err = json.Unmarshal(b, &fixture); err != nil {
		t.Fatal(err)
	}
	for _, v := range fixture.Cases {
		t.Run(v.Name, func(t *testing.T) {
			date, err := time.ParseInLocation("2006-01-02", v.Date, time.FixedZone("HRBUST", 8*3600))
			if err != nil {
				t.Fatal(err)
			}
			ctx := newAcademicTermContext(v.Account, v.StudentID, v.Year, v.Term, date.Add(12*time.Hour))
			encode := func(v any) string { b, _ := json.Marshal(v); return string(b) }
			s := model.NewFromPairs("fixture", map[string]string{model.KeyAcademicTerm: encode(ctx), model.KeyProfile: encode(model.Profile{StudentNumber: v.Profile, InternalID: v.StudentID})})
			got := s.AcademicScopeAt(v.Date)
			if (got != "") != v.Expected {
				t.Fatalf("scope = %q, wanted valid %v", got, v.Expected)
			}
			if v.Expected && (ctx.StartDate != v.Start || ctx.ThroughDate != v.Through) {
				t.Fatalf("bounds got %q-%q want %q-%q", ctx.StartDate, ctx.ThroughDate, v.Start, v.Through)
			}
		})
	}
}
