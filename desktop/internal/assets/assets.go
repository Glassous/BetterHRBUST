package assets

import (
	_ "embed"
	"sync"

	"github.com/egoist/mygo/ui"
)

//go:embed BetterHRBUST.webp
var appLogoWebP []byte

//go:embed ai-copilot.webp
var aiCopilotWebP []byte

//go:embed nekohub.webp
var nekoHubWebP []byte

//go:embed holiday-winter.webp
var holidayWinterWebP []byte

//go:embed holiday-summer.webp
var holidaySummerWebP []byte

//go:embed holiday-christmas.webp
var holidayChristmasWebP []byte

//go:embed holiday-christmas-eve.webp
var holidayChristmasEveWebP []byte

//go:embed holiday-new-year.webp
var holidayNewYearWebP []byte

//go:embed holiday-easter.webp
var holidayEasterWebP []byte

//go:embed holiday-halloween.webp
var holidayHalloweenWebP []byte

//go:embed holiday-chuxi.webp
var holidayChuxiWebP []byte

//go:embed holiday-spring-festival.webp
var holidaySpringFestivalWebP []byte

//go:embed holiday-lantern-festival.webp
var holidayLanternFestivalWebP []byte

//go:embed holiday-dragon-boat.webp
var holidayDragonBoatWebP []byte

//go:embed holiday-mid-autumn.webp
var holidayMidAutumnWebP []byte

//go:embed holiday-thanksgiving.webp
var holidayThanksgivingWebP []byte

//go:embed holiday-setsubun.webp
var holidaySetsubunWebP []byte

//go:embed holiday-yi-peng.webp
var holidayYiPengWebP []byte

//go:embed SKILL.md
var cliSkillDoc []byte

// CLISkillDoc 返回嵌入的 BetterHRBUSTCLI SKILL.md 原文。
func CLISkillDoc() []byte {
	return cliSkillDoc
}

var (
	appLogoOnce sync.Once
	appLogoBmp  *ui.Bitmap

	aiAvatarOnce sync.Once
	aiAvatarBmp  *ui.Bitmap

	nekoHubOnce sync.Once
	nekoHubBmp  *ui.Bitmap

	holidayWinterOnce sync.Once
	holidayWinterBmp  *ui.Bitmap

	holidaySummerOnce sync.Once
	holidaySummerBmp  *ui.Bitmap

	holidayChristmasOnce sync.Once
	holidayChristmasBmp  *ui.Bitmap

	holidayChristmasEveOnce sync.Once
	holidayChristmasEveBmp  *ui.Bitmap

	holidayNewYearOnce sync.Once
	holidayNewYearBmp  *ui.Bitmap

	holidayEasterOnce sync.Once
	holidayEasterBmp  *ui.Bitmap

	holidayHalloweenOnce sync.Once
	holidayHalloweenBmp  *ui.Bitmap

	holidayChuxiOnce sync.Once
	holidayChuxiBmp  *ui.Bitmap

	holidaySpringFestivalOnce sync.Once
	holidaySpringFestivalBmp  *ui.Bitmap

	holidayLanternFestivalOnce sync.Once
	holidayLanternFestivalBmp  *ui.Bitmap

	holidayDragonBoatOnce sync.Once
	holidayDragonBoatBmp  *ui.Bitmap

	holidayMidAutumnOnce sync.Once
	holidayMidAutumnBmp  *ui.Bitmap

	holidayThanksgivingOnce sync.Once
	holidayThanksgivingBmp  *ui.Bitmap

	holidaySetsubunOnce sync.Once
	holidaySetsubunBmp  *ui.Bitmap

	holidayYiPengOnce sync.Once
	holidayYiPengBmp  *ui.Bitmap
)

// AppLogoBytes 返回嵌入的 BetterHRBUST 品牌标志原始 WebP 字节。
func AppLogoBytes() []byte {
	return appLogoWebP
}

// AppLogoBitmap 惰性解码 BetterHRBUST 品牌标志位图（零 init，按需解码）。
func AppLogoBitmap() *ui.Bitmap {
	appLogoOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(appLogoWebP); err == nil {
			appLogoBmp = bmp
		}
	})
	return appLogoBmp
}

// AICopilotBitmap 惰性解码 AI 助手头像 WebP 位图（零 init，按需解码）。
func AICopilotBitmap() *ui.Bitmap {
	aiAvatarOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(aiCopilotWebP); err == nil {
			aiAvatarBmp = bmp
		}
	})
	return aiAvatarBmp
}

// NekoHubBitmap 惰性解码压缩后的 NekoHub 图标 WebP 位图（零 init，按需解码）。
func NekoHubBitmap() *ui.Bitmap {
	nekoHubOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(nekoHubWebP); err == nil {
			nekoHubBmp = bmp
		}
	})
	return nekoHubBmp
}

// HolidayWinterBitmap 惰性解码寒假彩蛋插画 WebP 位图。
func HolidayWinterBitmap() *ui.Bitmap {
	holidayWinterOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(holidayWinterWebP); err == nil {
			holidayWinterBmp = bmp
		}
	})
	return holidayWinterBmp
}

// HolidaySummerBitmap 惰性解码暑假彩蛋插画 WebP 位图。
func HolidaySummerBitmap() *ui.Bitmap {
	holidaySummerOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(holidaySummerWebP); err == nil {
			holidaySummerBmp = bmp
		}
	})
	return holidaySummerBmp
}

// HolidayChristmasBitmap 惰性解码圣诞节彩蛋插画 WebP 位图。
func HolidayChristmasBitmap() *ui.Bitmap {
	holidayChristmasOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(holidayChristmasWebP); err == nil {
			holidayChristmasBmp = bmp
		}
	})
	return holidayChristmasBmp
}

// FestivalBitmap 根据节日 ID 返回对应的彩蛋插画位图。
func FestivalBitmap(id string) *ui.Bitmap {
	switch id {
	case "christmas":
		return HolidayChristmasBitmap()
	case "christmas_eve":
		return decodeOnce(&holidayChristmasEveOnce, &holidayChristmasEveBmp, holidayChristmasEveWebP)
	case "new_year":
		return decodeOnce(&holidayNewYearOnce, &holidayNewYearBmp, holidayNewYearWebP)
	case "easter":
		return decodeOnce(&holidayEasterOnce, &holidayEasterBmp, holidayEasterWebP)
	case "halloween":
		return decodeOnce(&holidayHalloweenOnce, &holidayHalloweenBmp, holidayHalloweenWebP)
	case "chuxi":
		return decodeOnce(&holidayChuxiOnce, &holidayChuxiBmp, holidayChuxiWebP)
	case "spring_festival":
		return decodeOnce(&holidaySpringFestivalOnce, &holidaySpringFestivalBmp, holidaySpringFestivalWebP)
	case "lantern_festival":
		return decodeOnce(&holidayLanternFestivalOnce, &holidayLanternFestivalBmp, holidayLanternFestivalWebP)
	case "dragon_boat":
		return decodeOnce(&holidayDragonBoatOnce, &holidayDragonBoatBmp, holidayDragonBoatWebP)
	case "mid_autumn":
		return decodeOnce(&holidayMidAutumnOnce, &holidayMidAutumnBmp, holidayMidAutumnWebP)
	case "thanksgiving":
		return decodeOnce(&holidayThanksgivingOnce, &holidayThanksgivingBmp, holidayThanksgivingWebP)
	case "setsubun":
		return decodeOnce(&holidaySetsubunOnce, &holidaySetsubunBmp, holidaySetsubunWebP)
	case "yi_peng":
		return decodeOnce(&holidayYiPengOnce, &holidayYiPengBmp, holidayYiPengWebP)
	default:
		return nil
	}
}

func decodeOnce(once *sync.Once, dst **ui.Bitmap, raw []byte) *ui.Bitmap {
	once.Do(func() {
		if bmp, err := ui.DecodeBitmap(raw); err == nil {
			*dst = bmp
		}
	})
	return *dst
}

//go:embed guide.webp
var guideAtlas []byte

// DecodeGuideAtlas leaves ownership with the current guide session.
func DecodeGuideAtlas() *ui.Bitmap {
	bmp, _ := ui.DecodeBitmap(guideAtlas)
	return bmp
}
