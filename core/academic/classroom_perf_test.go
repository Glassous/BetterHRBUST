package academic

import (
	"fmt"
	"math"
	"math/rand"
	"reflect"
	"testing"
)

func TestClassroomOccupancyClipsHugeSpan(t *testing.T) {
	got := NormalizeClassroomOccupancy([]ClassroomOccupancy{
		{Day: 1, Start: 2, Span: math.MaxInt, Label: "long"},
		{Day: 2, Start: math.MaxInt, Span: math.MaxInt},
		{Day: 3, Start: math.MinInt, Span: math.MaxInt},
	}, ClassroomScheduleOptions{})
	want := []ClassroomOccupancy{{Day: 1, Start: 2, Span: 11, Label: "long"}}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("clipping an excessively large span: got %+v, want %+v", got, want)
	}
}

// Independently check occupancy coverage and free ranges without expanding
// adversarially large spans or using the implementation's normalization.
func TestClassroomSummaryMatchesGrid(t *testing.T) {
	rng := rand.New(rand.NewSource(257))
	for trial := 0; trial < 100; trial++ {
		days, sections, minSpan := 1+rng.Intn(7), 1+rng.Intn(24), 1+rng.Intn(24)
		opts := ClassroomScheduleOptions{DayCount: days, SectionCount: sections, MinSpan: minSpan}
		occupied := make([][]bool, days)
		for d := range occupied {
			occupied[d] = make([]bool, sections)
		}
		records := make([]ClassroomOccupancy, 40)
		for i := range records {
			record := ClassroomOccupancy{Day: rng.Intn(10), Start: rng.Intn(31) - 5, Span: rng.Intn(29) - 3}
			records[i] = record
			if record.Day < 1 || record.Day > days {
				continue
			}
			for s := 1; s <= sections; s++ {
				if record.Start <= s && s < record.Start+max(record.Span, 1) {
					occupied[record.Day-1][s-1] = true
				}
			}
		}
		original := append([]ClassroomOccupancy(nil), records...)
		room := ClassroomRoom{Name: "test", Occupancy: records}
		result := SummarizeClassrooms([]ClassroomRoom{room}, opts)[0]
		var wantFree []ClassroomFreeRange
		wantFreeSpan, wantOccupied := 0, 0
		for d, grid := range occupied {
			for s := 0; s < sections; {
				start, state := s, grid[s]
				for s < sections && grid[s] == state {
					s++
				}
				span := s - start
				if state {
					wantOccupied += span
				} else if span >= minSpan {
					wantFree = append(wantFree, ClassroomFreeRange{Day: d + 1, Start: start + 1, End: s, Span: span})
					wantFreeSpan += span
				}
			}
			cursor := 0
			for _, segment := range result.Days[d] {
				if segment.Section != cursor+1 || segment.Span < 1 || cursor+segment.Span > sections {
					t.Fatalf("trial=%d invalid matrix segment %+v", trial, segment)
				}
				for i := cursor; i < cursor+segment.Span; i++ {
					if occupied[d][i] != (segment.State == ClassroomCellOccupied) {
						t.Fatalf("trial=%d matrix mismatch day=%d section=%d", trial, d+1, i+1)
					}
				}
				cursor += segment.Span
			}
			if cursor != sections {
				t.Fatalf("trial=%d incomplete matrix day=%d", trial, d+1)
			}
		}
		if !reflect.DeepEqual(result.FreeSlots, wantFree) || result.FreeSpan != wantFreeSpan || result.OccupiedCount != wantOccupied {
			t.Fatalf("trial=%d summary mismatch: got free=%+v span=%d count=%d, want free=%+v span=%d count=%d", trial, result.FreeSlots, result.FreeSpan, result.OccupiedCount, wantFree, wantFreeSpan, wantOccupied)
		}
		if !reflect.DeepEqual(records, original) {
			t.Fatal("summary mutated input occupancy")
		}
	}
}

func BenchmarkClassroomSummary(b *testing.B) {
	for _, daily := range []bool{false, true} {
		name := "week"
		days := 7
		if daily {
			name, days = "day", 1
		}
		rooms := make([]ClassroomRoom, 150)
		for i := range rooms {
			rooms[i].ID = fmt.Sprint(i)
			for day := 1; day <= days; day++ {
				for j := 0; j < 4; j++ {
					rooms[i].Occupancy = append(rooms[i].Occupancy, ClassroomOccupancy{
						Day: day, Start: 1 + (i+j*3)%12, Span: 2, Label: "sample",
					})
				}
			}
		}
		b.Run(name, func(b *testing.B) {
			for b.Loop() {
				if daily {
					SummarizeDayClassrooms(rooms, 1, ClassroomScheduleOptions{})
				} else {
					SummarizeClassrooms(rooms, ClassroomScheduleOptions{})
				}
			}
		})
	}
}
