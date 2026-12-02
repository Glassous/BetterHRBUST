package academic

import (
	"reflect"
	"testing"
)

func TestClassroomNormalizeAndExpand(t *testing.T) {
	normalized := NormalizeClassroomOccupancy([]ClassroomOccupancy{
		{Day: 1, Start: 1, Span: 2},
		{Day: 1, Start: 3, Span: 2},
		{Day: 1, Start: 2, Span: 3},
	}, ClassroomScheduleOptions{})
	want := []ClassroomOccupancy{{Day: 1, Start: 1, Span: 4}}
	if !reflect.DeepEqual(normalized, want) {
		t.Fatalf("合并异常：got=%+v want=%+v", normalized, want)
	}

	clipped := NormalizeClassroomOccupancy([]ClassroomOccupancy{
		{Day: 1, Start: 11, Span: 5},
		{Day: 1, Start: 0, Span: 2},
		{Day: 9, Start: 1, Span: 2},
	}, ClassroomScheduleOptions{DayCount: 7, SectionCount: 12})
	wantClipped := []ClassroomOccupancy{
		{Day: 1, Start: 1, Span: 1},
		{Day: 1, Start: 11, Span: 2},
	}
	if !reflect.DeepEqual(clipped, wantClipped) {
		t.Fatalf("越界裁剪异常：got=%+v want=%+v", clipped, wantClipped)
	}

	labeled := NormalizeClassroomOccupancy([]ClassroomOccupancy{
		{Day: 2, Start: 1, Span: 1, Label: ""},
		{Day: 2, Start: 2, Span: 1, Label: "线性代数"},
	}, ClassroomScheduleOptions{})
	if len(labeled) != 1 || labeled[0].Span != 2 || labeled[0].Label != "线性代数" {
		t.Fatalf("标签合并异常：%+v", labeled)
	}

	occupied := ExpandClassroomOccupancy([]ClassroomOccupancy{
		{Day: 3, Start: 1, Span: 2},
		{Day: 3, Start: 5, Span: 1},
	})
	if len(occupied) != 3 || !occupied[OccupancyKey(3, 1)] || !occupied[OccupancyKey(3, 2)] || !occupied[OccupancyKey(3, 5)] || occupied[OccupancyKey(3, 4)] {
		t.Fatalf("展开小节集合异常：%+v", occupied)
	}
}

func TestClassroomFreeSlotsAndDayRanges(t *testing.T) {
	allFree := FindClassroomFreeSlots(nil, ClassroomScheduleOptions{})
	if len(allFree) != 7 || allFree[0] != (ClassroomFreeRange{Day: 1, Start: 1, End: 12, Span: 12}) {
		t.Fatalf("整周空闲计算异常：%+v", allFree)
	}

	occupancy := []ClassroomOccupancy{
		{Day: 1, Start: 2, Span: 1},
		{Day: 1, Start: 4, Span: 1},
		{Day: 1, Start: 6, Span: 1},
	}
	defaultSlots := FindClassroomFreeSlots(occupancy, ClassroomScheduleOptions{})
	var mon []ClassroomFreeRange
	for _, s := range defaultSlots {
		if s.Day == 1 {
			mon = append(mon, s)
		}
	}
	if !reflect.DeepEqual(mon, []ClassroomFreeRange{{Day: 1, Start: 7, End: 12, Span: 6}}) {
		t.Fatalf("minSpan=2 过滤异常：%+v", mon)
	}

	dayOnly := ClassroomDayFreeRanges([]ClassroomOccupancy{{Day: 2, Start: 1, Span: 2}}, 2, ClassroomScheduleOptions{})
	if !reflect.DeepEqual(dayOnly, []ClassroomFreeRange{{Day: 2, Start: 3, End: 12, Span: 10}}) {
		t.Fatalf("单日空闲计算异常：%+v", dayOnly)
	}

	single := ClassroomDayFreeRanges([]ClassroomOccupancy{
		{Day: 1, Start: 1, Span: 1},
		{Day: 1, Start: 3, Span: 1},
	}, 1, ClassroomScheduleOptions{})
	if len(single) != 2 || single[0].Start != 2 || single[1].Start != 4 {
		t.Fatalf("单节空档保留异常：%+v", single)
	}
}

func TestClassroomSegmentsSummarySortAndParsing(t *testing.T) {
	segments := BuildClassroomDaySegments([]ClassroomOccupancy{
		{Day: 1, Start: 1, Span: 2, Label: "高等数学"},
	}, ClassroomScheduleOptions{DayCount: 2, SectionCount: 12})
	if len(segments) != 2 {
		t.Fatalf("天数长度错误：%d", len(segments))
	}
	wantDay1 := []ClassroomDaySegment{
		{Section: 1, Span: 2, State: ClassroomCellOccupied, Label: "高等数学"},
		{Section: 3, Span: 10, State: ClassroomCellFree},
	}
	if !reflect.DeepEqual(segments[0], wantDay1) {
		t.Fatalf("分段异常：got=%+v want=%+v", segments[0], wantDay1)
	}

	rooms := SummarizeClassrooms([]ClassroomRoom{
		{Name: "满课", Occupancy: []ClassroomOccupancy{{Day: 1, Start: 1, Span: 10}, {Day: 2, Start: 1, Span: 10}, {Day: 3, Start: 1, Span: 10}}},
		{Name: "轻松", Occupancy: []ClassroomOccupancy{{Day: 1, Start: 1, Span: 2}}},
		{Name: "中等", Occupancy: []ClassroomOccupancy{{Day: 1, Start: 1, Span: 6}, {Day: 2, Start: 1, Span: 4}}},
	}, ClassroomScheduleOptions{})
	sorted := SortClassroomsByFreeTime(rooms)
	if sorted[0].Name != "轻松" || sorted[1].Name != "中等" || sorted[2].Name != "满课" {
		t.Fatalf("排序错误：%v %v %v", sorted[0].Name, sorted[1].Name, sorted[2].Name)
	}

	if got := FormatFreeSlot(ClassroomFreeRange{Day: 1, Start: 3, End: 4}); got != "周一 3-4 节" {
		t.Fatalf("FormatFreeSlot 异常：%q", got)
	}
	if got := FormatFreeSlot(ClassroomFreeRange{Day: 7, Start: 9, End: 9}); got != "周日 9 节" {
		t.Fatalf("FormatFreeSlot 单节异常：%q", got)
	}

	if s, e, sp, ok := ParseSectionRange("第3-4节"); !ok || s != 3 || e != 4 || sp != 2 {
		t.Fatalf("ParseSectionRange 异常：%d %d %d %v", s, e, sp, ok)
	}
	if s, e, sp, ok := ParseSectionRange("第 9 节"); !ok || s != 9 || e != 9 || sp != 1 {
		t.Fatalf("ParseSectionRange 单节异常：%d %d %d %v", s, e, sp, ok)
	}
	if _, _, _, ok := ParseSectionRange("4-2"); ok {
		t.Fatal("倒置区间应返回 false")
	}

	if got := PickClassroomBuildingID([]string{"1168", "584"}, "584", "1168"); got != "584" {
		t.Fatalf("PickClassroomBuildingID 异常：%q", got)
	}
	if got := PickClassroomBuildingID([]string{"1168", "584"}, "999", "584"); got != "584" {
		t.Fatalf("PickClassroomBuildingID fallback 异常：%q", got)
	}
	if got := PickClassroomBuildingID([]string{"1168", "584"}, "999", "888"); got != "1168" {
		t.Fatalf("PickClassroomBuildingID 首项回退异常：%q", got)
	}
}
