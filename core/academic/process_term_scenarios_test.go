package academic_test

import (
	"encoding/json"
	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/parity"
	"os"
	"path/filepath"
	"testing"
)

func TestProcessTermSourceWeeks(t *testing.T) {
	d, e := parity.Dir()
	if e != nil {
		t.Fatal(e)
	}
	raw, e := os.ReadFile(filepath.Join(d, "scenarios", "process-term.json"))
	if e != nil {
		t.Fatal(e)
	}
	var f struct {
		Weeks []academic.ProcessWeek
		Cases []struct {
			Day, Phase string
			Week       int
		}
	}
	if e = json.Unmarshal(raw, &f); e != nil {
		t.Fatal(e)
	}
	for _, tc := range f.Cases {
		t.Run(tc.Day, func(t *testing.T) {
			date, ok := academic.ParseISODate(tc.Day)
			if !ok {
				t.Fatal(tc.Day)
			}
			p := academic.ProcessTermOn(f.Weeks, date)
			if p.Phase != tc.Phase || p.Week != tc.Week {
				t.Fatalf("%+v != %+v", p, tc)
			}
		})
	}
	if p := academic.ProcessTermOn(nil, academic.Date{Year: 2031, Month: 9, Day: 1}); p.Phase != "unknown" {
		t.Fatal(p)
	}
	classes := []academic.ProcessClass{{Name: "示例甲", PatternIndex: 0}, {Name: "示例乙", PatternIndex: 1}}
	// A real empty cell means regular teaching; an absent cell is not a course arrangement.
	rows := academic.ProcessSnapshotAt(classes, []string{"|：|", "|："}, 2)
	if len(rows) != 1 || rows[0].Count != 1 || rows[0].Group != "idle" {
		t.Fatalf("%+v", rows)
	}
}
