package academic

import (
	"sort"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// SemesterGPAPoint 是 GPA 走势图的一个学期数据点。
type SemesterGPAPoint struct {
	Label string
	GPA   float64
	Key   int
}

// SemesterGPATrend 按学期时间轴计算各学期必修/全部课程 GPA 走势（用于 charts.LineChart）。
func SemesterGPATrend(scores []model.ScoreRecord) []SemesterGPAPoint {
	deduped := Dedupe(scores)
	type bucket struct {
		label string
		key   int
		items []model.ScoreRecord
	}
	byTerm := make(map[string]*bucket)
	for _, rec := range deduped {
		if rec.Credit <= 0 || ParseScoreValue(rec.Score).Estimated == nil {
			continue
		}
		termLabel := strings.TrimSpace(rec.Year + " " + rec.Term)
		if termLabel == "" {
			termLabel = "未分学期"
		}
		b, ok := byTerm[termLabel]
		if !ok {
			b = &bucket{
				label: compactTermLabel(rec.Year, rec.Term),
				key:   SemesterSortKey(rec.Year, rec.Term),
			}
			byTerm[termLabel] = b
		}
		b.items = append(b.items, rec)
	}
	list := make([]*bucket, 0, len(byTerm))
	for _, b := range byTerm {
		list = append(list, b)
	}
	sort.Slice(list, func(i, j int) bool {
		if list[i].key != list[j].key {
			return list[i].key < list[j].key
		}
		return list[i].label < list[j].label
	})
	points := make([]SemesterGPAPoint, 0, len(list))
	for _, b := range list {
		gpa := Round2(GPAOf(b.items))
		points = append(points, SemesterGPAPoint{
			Label: b.label,
			GPA:   gpa,
			Key:   b.key,
		})
	}
	return points
}

func compactTermLabel(year, term string) string {
	y := strings.TrimSpace(year)
	if len(y) >= 4 {
		y = y[2:4]
	}
	t := strings.TrimSpace(term)
	switch t {
	case "1", "春", "春季":
		t = "春"
	case "2", "秋", "秋季":
		t = "秋"
	}
	if y == "" {
		return t
	}
	return y + t
}

// ScoreDistribution 返回 5 档分数段课程分布（用于 charts.BarChart）。
func ScoreDistribution(scores []model.ScoreRecord) ([]string, []float64) {
	labels := []string{"<60", "60-69", "70-79", "80-89", "90-100"}
	counts := make([]float64, 5)
	for _, rec := range Dedupe(scores) {
		val := ParseScoreValue(rec.Score)
		if val.Estimated == nil {
			continue
		}
		sc := *val.Estimated
		switch {
		case sc < 60:
			counts[0]++
		case sc < 70:
			counts[1]++
		case sc < 80:
			counts[2]++
		case sc < 90:
			counts[3]++
		default:
			counts[4]++
		}
	}
	return labels, counts
}
