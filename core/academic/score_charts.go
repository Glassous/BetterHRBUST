package academic

import (
	"sort"
	"strings"

	"github.com/Glassous/BetterHRBUST/core/model"
)

// SemesterGPAPoint 是 GPA 走势图的一个学期数据点。
type SemesterGPAPoint struct {
	Label     string
	FullLabel string
	GPA       float64
	Key       int
	Count     int
	Credits   float64
}

// SemesterGPATrend 按学期时间轴计算最近六个有可折算必修成绩的学期 GPA 走势（用于 charts.LineChart）。
func SemesterGPATrend(scores []model.ScoreRecord) []SemesterGPAPoint {
	deduped := Dedupe(scores)
	type bucket struct {
		label     string
		fullLabel string
		key       int
		items     []model.ScoreRecord
	}
	byTerm := make(map[string]*bucket)
	for _, rec := range deduped {
		if !IsRequired(rec.Property) || !HasGradedCredit(rec) {
			continue
		}
		termLabel := strings.TrimSpace(rec.Year + " " + rec.Term)
		if termLabel == "" {
			termLabel = "未分学期"
		}
		b, ok := byTerm[termLabel]
		if !ok {
			b = &bucket{
				label:     compactTermLabel(rec.Year, rec.Term),
				fullLabel: termLabel,
				key:       SemesterSortKey(rec.Year, rec.Term),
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
	if len(list) > 6 {
		list = list[len(list)-6:]
	}
	points := make([]SemesterGPAPoint, 0, len(list))
	for _, b := range list {
		var credits float64
		for _, item := range b.items {
			credits += item.Credit
		}
		points = append(points, SemesterGPAPoint{
			Label: b.label, FullLabel: b.fullLabel,
			GPA: GPAOf(b.items), Key: b.key, Count: len(b.items), Credits: Round1(credits),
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

// ScoreDistribution 返回 5 档已出分必修课分数段分布（用于 charts.BarChart）。
func ScoreDistribution(scores []model.ScoreRecord) ([]string, []float64) {
	labels := []string{"<60", "60-69", "70-79", "80-89", "90-100"}
	counts := make([]float64, 5)
	for _, rec := range Dedupe(scores) {
		if !IsRequired(rec.Property) || !HasGradedCredit(rec) {
			continue
		}
		val := ParseScoreValue(rec.Score)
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
