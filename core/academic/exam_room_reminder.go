package academic

import (
	"github.com/Glassous/BetterHRBUST/core/model"
	"strings"
	"time"
)

// HasExamWithoutRoom only describes recent local records with a future exam today or tomorrow.
// A second row with a room for the same exam suppresses the reminder.
func HasExamWithoutRoom(rows []model.ExamRecord, meta model.SyncMeta, now time.Time) bool {
	age := now.UnixMilli() - int64(meta.LastSyncAt)
	if meta.LastSyncAt == 0 || age < 0 || age > 72*time.Hour.Milliseconds() || strings.TrimSpace(meta.LastError) != "" {
		return false
	}
	loc := time.FixedZone("Asia/Shanghai", 8*3600)
	now = now.In(loc)
	today := time.Date(now.Year(), now.Month(), now.Day(), 0, 0, 0, 0, loc)
	type key struct {
		id     string
		day    int64
		minute int
	}
	seen := map[key]bool{}
	for _, e := range rows {
		id := strings.TrimSpace(e.CourseID)
		if id == "" {
			id = strings.TrimSpace(e.CourseName)
		}
		if id == "" {
			continue
		}
		ex, ok := ParseExamTime(e.Time)
		if !ok {
			continue
		}
		d := time.Date(ex.Date.Year, time.Month(ex.Date.Month), ex.Date.Day, 0, 0, 0, 0, loc)
		if d.Day() != ex.Date.Day || d.Before(today) || d.After(today.AddDate(0, 0, 1)) {
			continue
		}
		minute := -1
		if ex.HasStart && ex.HasEnd {
			minute = ex.StartHour*60 + ex.StartMinute
			end := ex.EndHour*60 + ex.EndMinute
			if minute >= end || !d.Add(time.Duration(minute)*time.Minute).After(now) {
				continue
			}
		} else if d.Equal(today) {
			continue
		}
		k := key{id, d.Unix(), minute}
		known, exists := seen[k]
		room := strings.TrimSpace(e.Location)
		switch room {
		case "", "-", "--", "—", "/", "待定", "未定", "待通知", "待公布", "暂无", "未安排", "待安排", "未公布":
			if !exists {
				seen[k] = true
			}
		default:
			seen[k] = false
		}
		if exists && !known {
			seen[k] = false
		}
	}
	for _, missing := range seen {
		if missing {
			return true
		}
	}
	return false
}
