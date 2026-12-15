package app

import (
	"slices"
	"testing"
)

func TestDashboardCustomizationHelpers(t *testing.T) {
	order := NormalizeDashboardOrder([]string{"notices", "unknown", "gpa", "notices", "exam"})
	wantPrefix := []string{DashboardCardNotices, DashboardCardGPA, DashboardCardExam}
	if !slices.Equal(order[:3], wantPrefix) || len(order) != len(DashboardCardOrder()) {
		t.Fatalf("unexpected normalized order: %v", order)
	}
	for _, key := range DashboardCardOrder() {
		if slices.Index(order, key) < 0 {
			t.Fatalf("normalized order missing %q: %v", key, order)
		}
	}

	moved := MoveDashboardCard(order, DashboardCardGPA, DashboardCardNotices)
	if moved[0] != DashboardCardGPA || slices.Index(moved, DashboardCardNotices) != 1 {
		t.Fatalf("moveByKey result wrong: %v", moved)
	}

	base := []string{DashboardCardGPA, DashboardCardSemester, DashboardCardExam, DashboardCardPlan}
	without := []string{DashboardCardExam, DashboardCardPlan}
	inserted := MoveDashboardCardToVisibleIndex(base, DashboardCardGPA, without, 1)
	if !slices.Equal(inserted, []string{DashboardCardSemester, DashboardCardExam, DashboardCardGPA, DashboardCardPlan}) {
		t.Fatalf("moveToVisibleIndex result wrong: %v", inserted)
	}
	appended := MoveDashboardCardToVisibleIndex(base, DashboardCardGPA, without, 2)
	if appended[len(appended)-1] != DashboardCardGPA {
		t.Fatalf("moveToVisibleIndex end should append after last visible: %v", appended)
	}
	empty := MoveDashboardCardToVisibleIndex(base, DashboardCardSemester, nil, 0)
	if empty[0] != DashboardCardSemester {
		t.Fatalf("moveToVisibleIndex with empty visible list should insert at head: %v", empty)
	}

	hidden := NormalizeDashboardHidden([]string{DashboardCardExam, "bad", DashboardHeaderCourses, DashboardCardGPA, DashboardCardExam})
	if !slices.Equal(hidden, []string{DashboardHeaderCourses, DashboardCardGPA, DashboardCardExam}) {
		t.Fatalf("normalized hidden wrong: %v", hidden)
	}

	if got := DashboardHeaderExtraClamp(-5); got != 0 {
		t.Fatalf("extra clamp low = %v", got)
	}
	if got := DashboardHeaderExtraClamp(999); got != DashboardHeaderMaxExtra {
		t.Fatalf("extra clamp high = %v", got)
	}

	// 自动滚动纯函数：远离底部为 0，越接近底部越快，拖到组件库区域仍保持加速。
	viewport := float32(800)
	if DashboardAutoScrollSpeed(600, viewport, 0) != 0 {
		t.Fatal("expected no auto scroll far from bottom")
	}
	slow := DashboardAutoScrollSpeed(730, viewport, 0)
	fast := DashboardAutoScrollSpeed(780, viewport, 0)
	faster := DashboardAutoScrollSpeed(800, viewport, 0)
	if !(slow > 0 && fast > slow && faster > fast) {
		t.Fatalf("expected auto scroll speed to increase near bottom: slow=%v fast=%v faster=%v", slow, fast, faster)
	}
	if inLibrary := DashboardAutoScrollSpeed(770, viewport, 0); inLibrary <= slow {
		t.Fatalf("expected library area to remain scrolling faster: %v <= %v", inLibrary, slow)
	}
	if maxed := DashboardAutoScrollSpeed(2000, viewport, 0); maxed != DashboardAutoScrollSpeed(viewport+400, viewport, 0) {
		t.Fatalf("expected auto scroll speed to cap: %v", maxed)
	}
}
