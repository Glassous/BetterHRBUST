package theme

import (
	"math"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/egoist/mygo/ui"
)

// Season 描述概览风景区域的四季状态。
type Season uint8

const (
	SeasonSpring Season = iota
	SeasonSummer
	SeasonAutumn
	SeasonWinter
)

// DashboardSceneSpec 描述概览风景区域所需的完整环境规格（对齐 Android DashboardSceneSpec）。
type DashboardSceneSpec struct {
	Season        Season
	Sky           CelestialState
	FestivalID    string
	VacationTheme string // "" | "winter" | "summer"
	DailySeed     int64
	IsDark        bool
	SnowEnabled   bool
	MotionEnabled bool
}

// WithVacation 在无节日覆盖时应用寒暑假专属季节与滑雪/冲浪主题。
func (s DashboardSceneSpec) WithVacation(vacation string) DashboardSceneSpec {
	if s.FestivalID != "" || vacation == "" {
		return s
	}
	s.VacationTheme = vacation
	switch vacation {
	case "winter":
		s.Season = SeasonWinter
		s.SnowEnabled = true
	case "summer":
		s.Season = SeasonSummer
		s.SnowEnabled = false
	}
	return s
}

// SceneColors 描述风景画天空、远山、地平线、基色、植被与星空的完整调色板。
type SceneColors struct {
	Sky     ui.Color
	Middle  ui.Color
	Horizon ui.Color
	Base    ui.Color
	Leaves  ui.Color
	Stars   float32
	Accent  ui.Color
}

// Fade 计算 v 从 start 到 end 的平滑淡出系数（<=start 返回 1，>=end 返回 0）。
func Fade(v, start, end float32) float32 {
	if end == start {
		if v < start {
			return 1
		}
		return 0
	}
	t := clamp32((v-start)/(end-start), 0, 1)
	return 1 - t*t*(3-2*t)
}

// LerpColor 在 sRGB 空间对两种颜色执行线性插值。
func LerpColor(a, b ui.Color, t float32) ui.Color {
	t = clamp32(t, 0, 1)
	lerpU8 := func(x, y uint8) uint8 {
		v := math.Round(float64(x) + (float64(y)-float64(x))*float64(t))
		if v < 0 {
			return 0
		}
		if v > 255 {
			return 255
		}
		return uint8(v)
	}
	return ui.Color{
		R: lerpU8(a.R, b.R),
		G: lerpU8(a.G, b.G),
		B: lerpU8(a.B, b.B),
		A: lerpU8(a.A, b.A),
	}
}

// IsWinterSnowMonth 判断公历日期是否处于哈尔滨常规冬季降雪月份（11 月至次年 3 月）。
func IsWinterSnowMonth(d academic.Date) bool {
	return d.Month >= 11 || d.Month <= 3
}

// IsWinterSnowFestival 判断节日是否属于冬季降雪主题节日。
func IsWinterSnowFestival(festivalID string) bool {
	switch festivalID {
	case "new_year", "chuxi", "spring_festival", "setsubun", "lantern_festival", "christmas_eve", "christmas":
		return true
	default:
		return false
	}
}

// SceneSeason 根据日期与当前节日确定风景画季节（对齐 Android sceneSeason）。
func SceneSeason(date academic.Date, festivalID string) Season {
	if festivalID != "" {
		switch {
		case IsWinterSnowFestival(festivalID):
			return SeasonWinter
		case festivalID == "easter":
			return SeasonSpring
		case festivalID == "dragon_boat":
			return SeasonSummer
		default:
			return SeasonAutumn
		}
	}
	switch {
	case IsWinterSnowMonth(date):
		return SeasonWinter
	case date.Month <= 5:
		return SeasonSpring
	case date.Month <= 8:
		return SeasonSummer
	default:
		return SeasonAutumn
	}
}

// SeasonLandColor 返回四季对应的地貌植被基准色（对齐 Android ScenicAccent.kt）。
func SeasonLandColor(season Season) ui.Color {
	switch season {
	case SeasonSpring:
		return ui.Hex("#6EA89C")
	case SeasonSummer:
		return ui.Hex("#216D67")
	case SeasonAutumn:
		return ui.Hex("#D9743F")
	default:
		return ui.Hex("#354568")
	}
}

// SceneAccent 返回季节或节日对应的氛围强调色（覆盖全部 13 个节日）。
func SceneAccent(season Season, festivalID string) ui.Color {
	switch festivalID {
	case "new_year":
		return ui.Hex("#254991")
	case "chuxi":
		return ui.Hex("#A43C47")
	case "spring_festival":
		return ui.Hex("#C24C36")
	case "setsubun":
		return ui.Hex("#716891")
	case "lantern_festival":
		return ui.Hex("#90365D")
	case "easter":
		return ui.Hex("#A89ADE")
	case "dragon_boat":
		return ui.Hex("#168C8C")
	case "mid_autumn":
		return ui.Hex("#424899")
	case "halloween":
		return ui.Hex("#67297C")
	case "yi_peng":
		return ui.Hex("#46398A")
	case "thanksgiving":
		return ui.Hex("#BF6634")
	case "christmas_eve":
		return ui.Hex("#244475")
	case "christmas":
		return ui.Hex("#156663")
	default:
		return SeasonLandColor(season)
	}
}

// BuildDashboardSceneSpec 根据日期、天文观测、节日与运行设置构造风景画规格。
func BuildDashboardSceneSpec(date academic.Date, sky CelestialState, festivalID string, isDark, motionEnabled bool) DashboardSceneSpec {
	season := SceneSeason(date, festivalID)
	return DashboardSceneSpec{
		Season:        season,
		Sky:           sky,
		FestivalID:    festivalID,
		DailySeed:     date.DayNumber(),
		IsDark:        isDark,
		SnowEnabled:   season == SeasonWinter,
		MotionEnabled: motionEnabled,
	}
}

// ComputeSceneColors 根据风景规格计算天空、远山、地平线与底部基色（对齐 Android sceneColors）。
func ComputeSceneColors(s DashboardSceneSpec) SceneColors {
	leaf := SeasonLandColor(s.Season)
	var skyDay ui.Color
	switch s.Season {
	case SeasonSpring:
		skyDay = ui.Hex("#67B8C9")
	case SeasonSummer:
		skyDay = ui.Hex("#3586C9")
	case SeasonAutumn:
		skyDay = ui.Hex("#8494BA")
	default:
		skyDay = ui.Hex("#739BCA")
	}

	tint := SceneAccent(s.Season, s.FestivalID)
	stars := s.Sky.Stars()
	day := s.Sky.Day()
	darkness := s.Sky.Darkness()

	shade := func(dawn, dayCol, dusk, night ui.Color) ui.Color {
		twilight := dusk
		if s.Sky.Morning {
			twilight = dawn
		}
		blueHour := LerpColor(night, twilight, 1-stars)
		natural := LerpColor(blueHour, dayCol, day)
		themed := natural
		if s.FestivalID != "" {
			themed = LerpColor(natural, tint, 0.21+0.11*darkness)
		}
		if s.IsDark {
			return LerpColor(themed, ui.Hex("#101933"), 0.20)
		}
		return themed
	}

	middle := shade(ui.Hex("#DBA29E"), skyDay, ui.Hex("#BB718A"), ui.Hex("#35436C"))
	top := shade(ui.Hex("#556C92"), LerpColor(skyDay, ui.Hex("#132D52"), 0.50), ui.Hex("#483E71"), ui.Hex("#17243C"))
	horizon := shade(ui.Hex("#FFE4BC"), ui.Hex("#DAF4FF"), ui.Hex("#FFBC7C"), ui.Hex("#8886B0"))

	baseMix := leaf
	if s.FestivalID != "" {
		baseMix = tint
	}
	base := LerpColor(ui.Hex("#101C33"), baseMix, 0.13)
	leaves := LerpColor(leaf, middle, darkness*0.48)

	return SceneColors{
		Sky:     top,
		Middle:  middle,
		Horizon: horizon,
		Base:    base,
		Leaves:  leaves,
		Stars:   stars,
		Accent:  tint,
	}
}
