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

//go:embed holiday-winter.webp
var holidayWinterWebP []byte

//go:embed holiday-summer.webp
var holidaySummerWebP []byte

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

	holidayWinterOnce sync.Once
	holidayWinterBmp  *ui.Bitmap

	holidaySummerOnce sync.Once
	holidaySummerBmp  *ui.Bitmap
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
