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

func TestExamRoomReminderSharedSchedule(t *testing.T) {
	d, err := parity.Dir()
	if err != nil {
		t.Fatal(err)
	}
	b, err := os.ReadFile(filepath.Join(d, "scenarios", "exam-room-reminder.json"))
	if err != nil {
		t.Fatal(err)
	}
	var f struct {
		Now   string
		Cases []struct {
			Title            string
			Rows             []model.ExamRecord
			AgeHours         int
			Failed, Expected bool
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
			if got := HasExamWithoutRoom(c.Rows, m, now); got != c.Expected {
				t.Errorf("got %t, want %t", got, c.Expected)
			}
		})
	}
}
