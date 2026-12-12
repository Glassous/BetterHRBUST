package app

import (
	"fmt"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/model"
)

// GreetingText 根据当前小时返回中文问候语（对齐 Android DashboardScreen）。
func GreetingText(minuteOfDay int) string {
	hour := minuteOfDay / 60
	switch {
	case hour < 6:
		return "夜深了"
	case hour < 11:
		return "早安"
	case hour < 14:
		return "中午好"
	case hour < 18:
		return "下午好"
	default:
		return "晚上好"
	}
}

// VisibleWeekDays 返回周网格应展示的天数（5 表示仅周一至周五，7 表示周一至周日）。
// 当 hideEmptyWeekend 为 true 且周末（周六、周日）在当前有效单元格中均无排课时，返回 5。
func VisibleWeekDays(cells []model.TimetableCell, totalRows int, hideEmptyWeekend bool) int {
	if !hideEmptyWeekend {
		return 7
	}
	for _, cell := range cells {
		if cell.Day >= 6 && cell.Day <= 7 && cell.SectionIndex >= 1 && cell.SectionIndex <= totalRows {
			return 7
		}
	}
	return 5
}

// SlotTimeText 返回大节或小节对应时间区间。
func SlotTimeText(sectionIndex int, base bool) string {
	if base {
		if sectionIndex >= 1 && sectionIndex <= len(academic.BaseSlots) {
			return academic.BaseSlots[sectionIndex-1]
		}
		return ""
	}
	return academic.CombineSlotTime(sectionIndex)
}

// FormatCredits 简洁格式化浮点数（如 3.0 -> "3", 3.5 -> "3.5"）。
func FormatCredits(v float64) string {
	rounded := academic.Round1(v)
	if rounded == float64(int(rounded)) {
		return fmt.Sprintf("%.0f", rounded)
	}
	return fmt.Sprintf("%.1f", rounded)
}
