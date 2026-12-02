package academic

import (
	"fmt"
	"math"
	"sort"
	"strings"
	"sync"
	"unicode"

	"github.com/Glassous/BetterHRBUST/core/model"
)

const (
	// GoldenAngle 是用于色相槽位展开的黄金角（度）。
	GoldenAngle = 137.508
	// FallbackCourseHue 是课程主键缺失时的兜底色相（中性蓝）。
	FallbackCourseHue = 220
)

// CourseColorStyle 描述明暗主题下单个课程卡片的四组 HSL 样式。
type CourseColorStyle struct {
	Container string `json:"container"`
	Content   string `json:"content"`
	Border    string `json:"border"`
	Accent    string `json:"accent"`
}

// CourseCardPalette 描述单门课程的颜色分配结果。
type CourseCardPalette struct {
	Key   string           `json:"key"`
	Hue   int              `json:"hue"`
	Muted bool             `json:"muted"`
	Light CourseColorStyle `json:"light"`
	Dark  CourseColorStyle `json:"dark"`
}

// CourseColorPalette 维护「课程主键 → 色相槽位」的线程安全注册表。
type CourseColorPalette struct {
	mu    sync.Mutex
	slots map[string]int
}

// NewCourseColorPalette 创建独立的课程配色注册表。
func NewCourseColorPalette() *CourseColorPalette {
	return &CourseColorPalette{
		slots: make(map[string]int),
	}
}

var defaultCoursePalette = NewCourseColorPalette()

// NormalizeCourseKey 去除字符串中的全部空白，生成稳定的课程主键。
func NormalizeCourseKey(raw string) string {
	var b strings.Builder
	b.Grow(len(raw))
	for _, r := range raw {
		if unicode.IsSpace(r) {
			continue
		}
		b.WriteRune(r)
	}
	return strings.TrimSpace(b.String())
}

// CourseKeyOf 按「课程名 → 课序号 → 课程 ID → 排课 ID」优先级提取课程主键。
func CourseKeyOf(courseName, courseSeq, courseID, id string) string {
	for _, candidate := range []string{courseName, courseSeq, courseID, id} {
		if strings.TrimSpace(candidate) != "" {
			return NormalizeCourseKey(candidate)
		}
	}
	return ""
}

// CourseKeyOfCell 提取课表单元格的课程主键。
func CourseKeyOfCell(cell model.TimetableCell) string {
	return CourseKeyOf(cell.CourseName, cell.CourseSeq, cell.CourseID, cell.ID)
}

// CourseKeyOfCustom 提取自定义/实验课程的课程主键。
func CourseKeyOfCustom(custom model.CustomCourseRecord) string {
	return CourseKeyOf(custom.CourseName, "", "", custom.ID)
}

// Register 按课程主键的 Unicode 码点升序批量注册色相槽位（可安全重复调用，已注册课程保持不变）。
func (p *CourseColorPalette) Register(keys []string) []string {
	unique := make(map[string]bool, len(keys))
	for _, raw := range keys {
		norm := NormalizeCourseKey(raw)
		if norm != "" {
			unique[norm] = true
		}
	}
	sorted := make([]string, 0, len(unique))
	for k := range unique {
		sorted = append(sorted, k)
	}
	sort.Strings(sorted)

	p.mu.Lock()
	defer p.mu.Unlock()
	for _, key := range sorted {
		if _, exists := p.slots[key]; !exists {
			p.slots[key] = len(p.slots)
		}
	}
	return sorted
}

// HueOf 返回课程色相（0..359）。主键为空返回兜底色相 220。
func (p *CourseColorPalette) HueOf(key string) int {
	norm := NormalizeCourseKey(key)
	if norm == "" {
		return FallbackCourseHue
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	slot, exists := p.slots[norm]
	if !exists {
		slot = len(p.slots)
		p.slots[norm] = slot
	}
	return int(math.Round(math.Mod(float64(slot)*GoldenAngle, 360.0))) % 360
}

// CardPalette 返回明暗双主题的卡片配色；muted=true 时返回非当前教学周中性灰样式。
func (p *CourseColorPalette) CardPalette(key string, muted bool) CourseCardPalette {
	norm := NormalizeCourseKey(key)
	if muted {
		return CourseCardPalette{
			Key:   norm,
			Hue:   FallbackCourseHue,
			Muted: true,
			Light: CourseColorStyle{
				Container: "hsl(240 5% 96%)",
				Content:   "hsl(240 4% 46%)",
				Border:    "hsl(240 6% 90%)",
				Accent:    "hsl(240 5% 65%)",
			},
			Dark: CourseColorStyle{
				Container: "hsl(240 4% 16%)",
				Content:   "hsl(240 5% 65%)",
				Border:    "hsl(240 4% 16%)",
				Accent:    "hsl(240 4% 46%)",
			},
		}
	}
	hue := p.HueOf(norm)
	return CourseCardPalette{
		Key:   norm,
		Hue:   hue,
		Muted: false,
		Light: CourseColorStyle{
			Container: fmt.Sprintf("hsl(%d 70%% 92%%)", hue),
			Content:   fmt.Sprintf("hsl(%d 45%% 26%%)", hue),
			Border:    fmt.Sprintf("hsl(%d 60%% 80%% / 0.9)", hue),
			Accent:    fmt.Sprintf("hsl(%d 65%% 55%%)", hue),
		},
		Dark: CourseColorStyle{
			Container: fmt.Sprintf("hsl(%d 35%% 20%%)", hue),
			Content:   fmt.Sprintf("hsl(%d 55%% 88%%)", hue),
			Border:    fmt.Sprintf("hsl(%d 45%% 60%% / 0.35)", hue),
			Accent:    fmt.Sprintf("hsl(%d 70%% 64%%)", hue),
		},
	}
}

// RegisterCourseColors 使用全局默认调色板为课表与自定义课程批量注册色相。
func RegisterCourseColors(cells []model.TimetableCell, custom []model.CustomCourseRecord) []string {
	keys := make([]string, 0, len(cells)+len(custom))
	for _, c := range cells {
		if key := CourseKeyOfCell(c); key != "" {
			keys = append(keys, key)
		}
	}
	for _, c := range custom {
		if key := CourseKeyOfCustom(c); key != "" {
			keys = append(keys, key)
		}
	}
	return defaultCoursePalette.Register(keys)
}

// CourseHueOf 使用全局默认调色板取指定课程键的色相（0..359）。
func CourseHueOf(key string) int {
	return defaultCoursePalette.HueOf(key)
}

// CourseCardColors 使用全局默认调色板生成明暗主题课程卡片颜色。
func CourseCardColors(key string, muted bool) CourseCardPalette {
	return defaultCoursePalette.CardPalette(key, muted)
}
