package academic

import (
	"reflect"
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestTeachingProcessSymbolNormalization(t *testing.T) {
	keys := func(raw string) []string {
		parts := ParseProcessCell(raw).Parts
		out := make([]string, len(parts))
		for i, p := range parts {
			out[i] = p.Key
		}
		return out
	}

	cases := []struct {
		raw  string
		want []string
	}{
		{"：", []string{"exam"}},
		{":", []string{"exam"}},
		{"╳", []string{"metalwork"}},
		{"Ⅹ", []string{"metalwork"}},
		{"Ä", []string{"eePractice"}},
		{"◆", []string{"eePractice"}},
		{"﹟", []string{"computer"}},
		{"²", []string{"research"}},
		{"§", []string{"research"}},
		{"::", []string{"research"}},
		{"＝", []string{"vacation"}},
		{"=", []string{"vacation"}},
		{"－", []string{"idle"}},
		{"-", []string{"idle"}},
		{"—", []string{"idle"}},
		{"⊕/：", []string{"comprehensive", "exam"}},
		{"/：", []string{"idle", "exam"}},
		{"/◎/：", []string{"idle", "skills", "exam"}},
		{"□⊕", []string{"theory", "comprehensive"}},
		{"◎：", []string{"skills", "exam"}},
		{"⊕创新", []string{"comprehensive"}},
		{"♥", []string{"unknown"}},
	}
	for _, tc := range cases {
		if got := keys(tc.raw); !reflect.DeepEqual(got, tc.want) {
			t.Fatalf("ParseProcessCell(%q) = %v, want %v", tc.raw, got, tc.want)
		}
	}

	notePart := ParseProcessCell("◆电子").Parts[0]
	if notePart.Key != "eePractice" || notePart.Note != "电子" {
		t.Fatalf("中文后缀未进 note：%+v", notePart)
	}

	unknown := ParseProcessCell("♥")
	if len(unknown.Unknown) != 1 || unknown.Unknown[0] != "♥" || unknown.Parts[0].Label != "♥" {
		t.Fatalf("未收录符号应原样保留：%+v", unknown)
	}

	if groups := ProcessLegendGroups(); len(groups) != 7 {
		t.Fatalf("图例应有 7 组，实际 %d", len(groups))
	}
}

func TestTeachingProcessSegmentsInsightsAndGrouping(t *testing.T) {
	segments := BuildProcessSegments([]string{"", "", "∨", "◎", "◎", "⊕", "⊕", "＝", "＝"})
	if len(segments) != 5 || segments[0].Key != "idle" || segments[4].Key != "vacation" || segments[4].StartWeek != 8 {
		t.Fatalf("阶段合并异常：%+v", segments)
	}

	slash := BuildProcessSegments([]string{"⊕", "⊕", "⊕/：", "＝", "＝"})
	if got := FormatProcessWeekRange(slash[0]); got != "第 1–3 周（末周前半）" {
		t.Fatalf("斜杠周末周前半文案异常：%q", got)
	}
	if got := FormatProcessWeekRange(slash[1]); got != "第 3 周后半" {
		t.Fatalf("斜杠周后半文案异常：%q", got)
	}

	cross := BuildProcessSegments([]string{"⊕/：", "：", "："})
	if cross[1].Key != "exam" || cross[1].StartWeek != 1 || cross[1].EndWeek != 3 || cross[1].Start.Idx != 1 {
		t.Fatalf("跨周斜杠合并异常：%+v", cross)
	}

	cells := []string{"", "", "", "", "∨", "", "", "", "", "◎", "◎",
		"⊕", "⊕", "⊕", "⊕", "⊕", "⊕", "⊕", "⊕/：",
		"＝", "＝", "＝", "＝", "＝", "＝", "＝"}
	info := AnalyzeProcessStageInsights(BuildProcessSegments(cells), 14, len(cells))
	if info.Current == nil || info.Current.Key != "comprehensive" || info.CurrentRemaining != 6 || info.CurrentElapsed != 3 {
		t.Fatalf("当前阶段概览异常：%+v", info)
	}
	if info.Next == nil || info.Next.Key != "exam" || info.NextIn != 5 {
		t.Fatalf("下一阶段异常：%+v", info)
	}
	if info.Vacation == nil || info.Vacation.Key != "vacation" || info.VacationIn != 6 || info.Remaining != 13 {
		t.Fatalf("放假指标异常：%+v", info)
	}

	summary := SummarizeProcessSegments(BuildProcessSegments([]string{"", "★", "★", "□", "□", "□", "□", "：", "＝", "＝"}), 4, false)
	if !strings.Contains(summary, "军训") || !strings.HasSuffix(summary, "假期 第 9–10 周") {
		t.Fatalf("摘要异常：%q", summary)
	}

	patterns := []string{"|⊕|⊕", "|＝|＝"}
	classes := []ProcessClass{
		{Name: "A班", Hours: 8, PatternIndex: 1},
		{Name: "B班", Hours: 8, PatternIndex: 0},
		{Name: "C班", Hours: 8, PatternIndex: 0},
	}
	grouped := GroupClassesByPattern(classes, patterns, "C班")
	if len(grouped) != 2 || !grouped[0].HasMine || len(grouped[0].Classes) != 2 {
		t.Fatalf("按图案分组排序异常：%+v", grouped)
	}

	snap := ProcessSnapshotAt(
		[]ProcessClass{{Name: "A", PatternIndex: 0}, {Name: "B", PatternIndex: 1}, {Name: "C", PatternIndex: 2}},
		[]string{"|⊕", "|＝", "|⊕/："},
		1,
	)
	if snap[0].Key != "comprehensive" || snap[0].Count != 2 {
		t.Fatalf("周次快照异常：%+v", snap)
	}

	weeks := []ProcessWeek{
		{W: 1, Mon: "2026-08-31", Sun: "2026-09-06"},
		{W: 2, Mon: "2026-09-07", Sun: "2026-09-13"},
	}
	if w, ok := ProcessWeekIndexOn(weeks, Date{2026, 8, 31}); !ok || w != 1 {
		t.Fatalf("ProcessWeekIndexOn 异常：%d %v", w, ok)
	}
	if _, ok := ProcessWeekIndexOn(weeks, Date{2026, 9, 14}); ok {
		t.Fatal("范围外日期应返回 false")
	}
}

func TestClassMatcherParity(t *testing.T) {
	if got := NormalizeClassName("  软  件26（1-8） "); got != "软件26(1-8)" {
		t.Fatalf("NormalizeClassName 异常：%q", got)
	}
	parsed := ParseClassName("材型23（1-4）")
	if parsed.Abbr != "材型" || parsed.Grade != "23" || !reflect.DeepEqual(parsed.Numbers, []int{1, 4}) {
		t.Fatalf("ParseClassName 异常：%+v", parsed)
	}
	parsedEn := ParseClassName("汉语L23-1")
	if parsedEn.Abbr != "汉语l" || parsedEn.Grade != "23" || !reflect.DeepEqual(parsedEn.Numbers, []int{1}) {
		t.Fatalf("ParseClassName 字母缩写异常：%+v", parsedEn)
	}

	profile := model.Profile{
		ClassName: "材料成型及控制工程23-1班",
		Major:     "材料成型及控制工程",
		Grade:     "2023",
	}
	if ScoreClassMatch(model.Profile{ClassName: "材型23（1-4）"}, "材型23（1-4）") != 100 {
		t.Fatal("完全匹配应得 100")
	}
	if ScoreClassMatch(profile, "材型23（1-4）") <= ScoreClassMatch(profile, "材化23（1-2）") {
		t.Fatal("缩写包含专业不存在汉字应扣分")
	}
	if ScoreClassMatch(profile, "材型23（1-4）") <= ScoreClassMatch(profile, "材型24（1-4）") {
		t.Fatal("同年级应高于异年级")
	}

	best, ok := PickBestClass(&profile, []ClassCandidate{
		{Name: "材型23（1-4）", Campus: "南区"},
		{Name: "材型23（5-8）", Campus: "南区"},
		{Name: "高分子23（1-4）", Campus: "南区"},
	})
	if !ok || best.Name != "材型23（1-4）" || !best.Confident || best.Campus != "南区" {
		t.Fatalf("PickBestClass 异常：%+v %v", best, ok)
	}

	ambiguousProfile := model.Profile{
		ClassName: "材料成型及控制工程23班",
		Major:     "材料成型及控制工程",
		Grade:     "2023",
	}
	ambiguous, ok := PickBestClass(&ambiguousProfile, []ClassCandidate{
		{Name: "材型23（1-4）", Campus: "南区"},
		{Name: "材型23（5-8）", Campus: "南区"},
	})
	if !ok || ambiguous.Confident || ambiguous.Margin >= 10 {
		t.Fatalf("并列候选不应标记为 confident：%+v", ambiguous)
	}

	if _, ok := PickBestClass(nil, []ClassCandidate{{Name: "材型23"}}); ok {
		t.Fatal("nil profile 应返回 false")
	}
}
