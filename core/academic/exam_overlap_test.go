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

func TestUpcomingExamOverlap(t *testing.T) {
	d, err := parity.Dir()
	if err != nil {
		t.Fatal(err)
	}
	b, err := os.ReadFile(filepath.Join(d, "scenarios", "exam-overlap.json"))
	if err != nil {
		t.Fatal(err)
	}
	var f struct {
		Now   string
		Cases []struct {
			Title    string
			Rows     []model.ExamRecord
			AgeHours int
			Failed   bool
			Expected string
		}
	}
	if err = json.Unmarshal(b, &f); err != nil {
		t.Fatal(err)
	}
	now, err := time.Parse(time.RFC3339, f.Now)
	if err != nil {
		t.Fatal(err)
	}
	for _, c := range f.Cases {
		t.Run(c.Title, func(t *testing.T) {
			m := model.SyncMeta{LastSyncAt: uint64(now.Add(-time.Duration(c.AgeHours) * time.Hour).UnixMilli())}
			if c.Failed {
				m.LastError = "partial"
			}
			overlap := UpcomingExamOverlap(c.Rows, m, now)
			label := ""
			if overlap != nil {
				label = overlap.Label()
			}
			if label != c.Expected {
				t.Fatalf("got %q, want %q", label, c.Expected)
			}
		})
	}
}
