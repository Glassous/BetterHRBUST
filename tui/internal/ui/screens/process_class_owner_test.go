package screens

import (
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"testing"
)

func TestProcessGuestCannotBorrowCachedProfileForMatching(t *testing.T) {
	// Entire public list is the same for every identity. Only the optional recommendation changes.
	data := academic.TeachingProcessData{Semesters: []academic.ProcessSemester{{Campuses: []academic.ProcessCampus{{Name: "示例校区", Classes: []academic.ProcessClass{{Name: "示例测试班甲"}}}}}}}
	for _, tt := range []struct {
		name, user, logged string
		match              bool
	}{
		{"confirmed", "sample-A", "true", true}, {"guest", "sample-A", "false", false}, {"different account", "sample-B", "true", false},
	} {
		t.Run(tt.name, func(t *testing.T) {
			raw := map[string]string{model.KeySessionFlag: tt.logged, model.KeySavedNumber: tt.user, model.KeyProfile: `{"studentNumber":"sample-A","className":"示例测试班甲"}`}
			svc := query.New(model.New("", "", true, "", 0, raw), query.Clock{}, "test")
			s := NewProcess(ui.Deps{Service: svc}).(*Process)
			s.data = data
			s.applyFilter(true)
			if len(s.filtered) != 1 {
				t.Fatal("public class disappeared")
			}
			if (s.matched != "") != tt.match {
				t.Fatalf("matched=%q", s.matched)
			}
		})
	}
}
