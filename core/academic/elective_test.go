package academic

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/model"
)

func TestElectiveConflictsAndParityWeeks(t *testing.T) {
	cells := []model.TimetableCell{
		{Day: 6, SectionIndex: 2, CourseName: "编译原理", Weeks: "2-16双周"},
	}
	odd := ElectiveCourseInput{
		EPID: "1", CourseName: "创新实践", Prop: 2, Credit: 1.5,
		HasCapacity: true, RemainCapability: 5,
		Slots: []ElectiveSlotInput{{Day: 6, SectionIndex: 2, Weeks: "3-17单周"}},
	}
	if conflicts := DetectElectiveConflicts(odd, cells, nil); len(conflicts) != 0 {
		t.Fatalf("odd vs even weeks should not conflict, got %+v", conflicts)
	}

	even := ElectiveCourseInput{
		EPID: "2", CourseName: "机器学习", Prop: 2, Credit: 1.5,
		HasCapacity: true, RemainCapability: 5,
		Slots: []ElectiveSlotInput{{Day: 6, SectionIndex: 2, Weeks: "4-8周"}},
	}
	conflicts := DetectElectiveConflicts(even, cells, nil)
	if len(conflicts) != 1 || FormatWeekRanges(conflicts[0].OverlapWeeks) != "4,6,8周" {
		t.Fatalf("unexpected conflicts: %+v", conflicts)
	}
}

func TestCheckElectiveSelectionBlockers(t *testing.T) {
	c1 := ElectiveCourseInput{EPID: "1", CourseName: "课1", Prop: 2, Credit: 2, HasCapacity: true, RemainCapability: 1}
	c2 := ElectiveCourseInput{EPID: "2", CourseName: "课2", Prop: 2, Credit: 2, HasCapacity: true, RemainCapability: 0}
	c3 := ElectiveCourseInput{EPID: "3", CourseName: "课3", Prop: 2, Credit: 1, HasCapacity: false}
	res := CheckElectiveSelection([]ElectiveCourseInput{c1, c2, c3}, 2, true, false, "353", 3.0, 2, 0, 0, nil)
	if res.OK {
		t.Fatalf("expected blockers, got ok")
	}
	if len(res.Blockers) < 3 {
		t.Fatalf("expected >=3 blockers (batchMax, full, credit/amount), got %+v", res.Blockers)
	}
}
