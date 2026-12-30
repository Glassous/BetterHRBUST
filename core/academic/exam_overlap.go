package academic

import (
	"fmt"
	"github.com/Glassous/BetterHRBUST/core/model"
	"sort"
	"strings"
	"time"
)

// ExamOverlap is the earliest overlap in the next seven campus calendar days.
type ExamOverlap struct {
	First, Second string
	Start, End    time.Time
}

func (e ExamOverlap) Label() string {
	return fmt.Sprintf("%s、%s：%d月%d日 %s–%s 重叠", e.First, e.Second, e.Start.Month(), e.Start.Day(), e.Start.Format("15:04"), e.End.Format("15:04"))
}

func UpcomingExamOverlap(rows []model.ExamRecord, meta model.SyncMeta, now time.Time) *ExamOverlap {
	age := now.UnixMilli() - int64(meta.LastSyncAt)
	if meta.LastSyncAt == 0 || age < 0 || age > 72*time.Hour.Milliseconds() || strings.TrimSpace(meta.LastError) != "" {
		return nil
	}
	loc := time.FixedZone("Asia/Shanghai", 8*3600)
	now = now.In(loc)
	today := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	horizon := today.AddDate(0, 0, 7)
	type interval struct {
		id, name   string
		start, end time.Time
	}
	var spans []interval
	for _, row := range rows {
		name := strings.TrimSpace(row.CourseName)
		ex, ok := ParseExamTime(row.Time)
		if name == "" || !ok || !ex.HasStart || !ex.HasEnd {
			continue
		}
		d := time.Date(ex.Date.Year, time.Month(ex.Date.Month), ex.Date.Day, 0, 0, 0, 0, loc)
		if d.Day() != ex.Date.Day || d.Before(today) || !d.Before(horizon) {
			continue
		}
		a := d.Add(time.Duration(ex.StartHour*60+ex.StartMinute) * time.Minute)
		b := d.Add(time.Duration(ex.EndHour*60+ex.EndMinute) * time.Minute)
		if !a.Before(b) || !b.After(now) {
			continue
		}
		spans = append(spans, interval{strings.TrimSpace(row.CourseID), name, a, b})
	}
	sort.SliceStable(spans, func(i, j int) bool {
		if spans[i].start.Equal(spans[j].start) {
			if spans[i].id == spans[j].id {
				return spans[i].name < spans[j].name
			}
			return spans[i].id < spans[j].id
		}
		return spans[i].start.Before(spans[j].start)
	})
	// The current start is the start of the intersection, so the first match is the earliest.
	for i, b := range spans {
		if !b.start.After(now) {
			continue
		}
		for _, a := range spans[:i] {
			if !a.end.After(b.start) || a.name == b.name || (a.id != "" && a.id == b.id) {
				continue
			}
			end := a.end
			if b.end.Before(end) {
				end = b.end
			}
			return &ExamOverlap{a.name, b.name, b.start, end}
		}
	}
	return nil
}
