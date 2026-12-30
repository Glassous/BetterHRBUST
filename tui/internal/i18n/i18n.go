// Package i18n wraps core/i18n with TUI-specific helpers for zh-CN / en UI copy.
//
// Raw academic data (course names, teacher names, buildings, rooms, class names,
// notice titles/bodies, download filenames, etc.) MUST NOT be translated through
// this package. Only UI chrome, labels, hints, and display-layer enum mappings
// belong here.
package i18n

import (
	"fmt"
	"strings"

	corei18n "github.com/Glassous/BetterHRBUST/core/i18n"
)

// Canonical locale codes and preference constants re-exported from core/i18n.
const (
	PrefSystem = corei18n.PrefSystem
	ZhCN       = corei18n.ZhCN
	En         = corei18n.En
)

// Option describes a selectable language entry for full picker/list UIs.
type Option = corei18n.Option

// Options returns the ordered list of language choices rendered in the
// active system locale (single language, no bilingual slash).
func Options() []Option {
	return OptionsForLocale(EffectiveLocale(PrefSystem))
}

// OptionsForLocale returns language choices with "System Default" rendered in
// the active UI locale only (no bilingual slash concatenation).
func OptionsForLocale(locale string) []Option {
	return corei18n.OptionsForLocale(locale)
}

// NormalizePreference maps arbitrary config input to "system", "zh-CN", or "en".
func NormalizePreference(pref string) string {
	return corei18n.NormalizePreference(pref)
}

// EffectiveLocale resolves the active locale ("zh-CN" or "en") from saved preference.
// Empty, missing, or "system" auto-detects from system locale (en* -> en, others -> zh-CN).
func EffectiveLocale(pref string) string {
	return corei18n.EffectiveLocale(pref)
}

// ResolveTag resolves a locale tag to "zh-CN" or "en".
func ResolveTag(tag string) string {
	return corei18n.ResolveTag(tag)
}

// T looks up a shared glossary message key from core/i18n.
func T(locale, key string, args ...string) string {
	return corei18n.T(locale, key, args...)
}

// IsEn reports whether the resolved locale is English.
func IsEn(locale string) bool {
	return ResolveTag(locale) == En
}

// Text returns en when locale resolves to English, otherwise zh.
func Text(locale, zh, en string) string {
	if IsEn(locale) {
		return en
	}
	return zh
}

// Textf formats a localized string using fmt.Sprintf.
func Textf(locale, zh, en string, args ...any) string {
	if IsEn(locale) {
		return fmt.Sprintf(en, args...)
	}
	return fmt.Sprintf(zh, args...)
}

// PrefLabel returns the display label for a saved language preference value.
func PrefLabel(pref, locale string) string {
	switch NormalizePreference(pref) {
	case ZhCN:
		return "简体中文"
	case En:
		return "English"
	default:
		if IsEn(locale) {
			return "System Default"
		}
		return "跟随系统"
	}
}

// OptionIndex returns the index of pref in Options().
func OptionIndex(pref string) int {
	norm := NormalizePreference(pref)
	for i, opt := range Options() {
		if opt.Code == norm {
			return i
		}
	}
	return 0
}

// OnOff returns localized on/off text.
func OnOff(locale string, enabled bool) string {
	if enabled {
		return Text(locale, "开", "On")
	}
	return Text(locale, "关", "Off")
}

// Qualify returns localized pass/fail qualification text.
func Qualify(locale string, value bool) string {
	if value {
		return Text(locale, "达标", "Met")
	}
	return Text(locale, "未达标", "Not Met")
}

// WeekLabel formats a teaching week label ("第 N 周" / "Week N").
func WeekLabel(locale string, week int) string {
	return Textf(locale, "第 %d 周", "Week %d", week)
}

// WeekProgress formats a teaching week progress label ("第 N 周 / 共 M 周" / "Week N / M").
func WeekProgress(locale string, current, total int) string {
	return Textf(locale, "第 %d 周 / 共 %d 周", "Week %d / %d", current, total)
}

// WeekdayShort returns the localized short weekday name for 1=Mon..7=Sun.
func WeekdayShort(locale string, weekday int) string {
	zh := []string{"周一", "周二", "周三", "周四", "周五", "周六", "周日"}
	en := []string{"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"}
	if weekday < 1 || weekday > 7 {
		return ""
	}
	if IsEn(locale) {
		return en[weekday-1]
	}
	return zh[weekday-1]
}

// WeekdayShortFromZh maps a Chinese weekday string (e.g. "周一") to localized short form.
func WeekdayShortFromZh(locale, raw string) string {
	if !IsEn(locale) {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "周一", "星期一":
		return "Mon"
	case "周二", "星期二":
		return "Tue"
	case "周三", "星期三":
		return "Wed"
	case "周四", "星期四":
		return "Thu"
	case "周五", "星期五":
		return "Fri"
	case "周六", "星期六":
		return "Sat"
	case "周日", "周天", "星期日", "星期天":
		return "Sun"
	default:
		return raw
	}
}

// ReadinessLabel returns the localized label for a store readiness code.
func ReadinessLabel(locale, code, fallback string) string {
	if !IsEn(locale) {
		return fallback
	}
	switch code {
	case "ready":
		return "Ready"
	case "needLogin":
		return "Sign-in Required"
	case "noData":
		return "No Data"
	case "offline":
		return "Offline Cache"
	default:
		return fallback
	}
}

// CourseAttrLabel maps raw Chinese course attributes to English for display only.
func CourseAttrLabel(locale, raw string) string {
	if !IsEn(locale) {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "必修":
		return "Required"
	case "限选":
		return "Restricted Elective"
	case "任选":
		return "Free Elective"
	case "公选":
		return "Public Elective"
	case "选修":
		return "Elective"
	case "全部":
		return "All"
	case "专业必修":
		return "Major Required"
	case "公共必修":
		return "General Required"
	case "通识必修":
		return "General Required"
	case "专业限选":
		return "Major Restricted Elective"
	case "专业任选":
		return "Major Free Elective"
	case "通识选修":
		return "General Elective"
	case "实践必修":
		return "Required Practicum"
	case "实践":
		return "Practicum"
	default:
		return raw
	}
}

// GradeLabel maps raw Chinese five-level grades to English for display only.
func GradeLabel(locale, raw string) string {
	if !IsEn(locale) {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "优秀":
		return "Excellent"
	case "良好":
		return "Good"
	case "中等":
		return "Fair"
	case "及格":
		return "Pass"
	case "不及格":
		return "Fail"
	case "合格":
		return "Pass"
	case "不合格":
		return "Fail"
	case "旷考":
		return "Absent"
	case "缓考":
		return "Deferred"
	case "缺考":
		return "Absent"
	case "免修":
		return "Exempt"
	case "未出分", "待出分":
		return "Pending"
	default:
		return raw
	}
}

// ExamStatusLabel maps raw Chinese exam status to English for display only.
func ExamStatusLabel(locale, status string) string {
	if !IsEn(locale) {
		return status
	}
	switch strings.TrimSpace(status) {
	case "今日考试":
		return "Today"
	case "已结束":
		return "Ended"
	case "时间未知":
		return "Time TBA"
	case "未开始", "待考试":
		return "Upcoming"
	default:
		return status
	}
}

// ThemeLabel returns localized theme name.
func ThemeLabel(locale, name string) string {
	switch name {
	case "dark":
		return Text(locale, "深色", "Dark")
	case "light":
		return Text(locale, "浅色", "Light")
	case "ansi16":
		return Text(locale, "16 色兼容", "ANSI 16")
	default:
		return Text(locale, "跟随终端", "Auto")
	}
}

// SyncTextLabel normalizes common "未记录" / "尚未同步" placeholder text.
func SyncTextLabel(locale, raw string) string {
	if !IsEn(locale) {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "", "未记录":
		return "Not recorded"
	case "尚未同步":
		return "Not synced"
	default:
		return raw
	}
}
