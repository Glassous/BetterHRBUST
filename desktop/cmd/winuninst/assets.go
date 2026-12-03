//go:build windows

package main

import (
	_ "embed"
	"sync"

	"github.com/egoist/mygo/ui"
)

//go:embed assets/uninstall-waving.png
var wavingPNG []byte

//go:embed assets/uninstall-teary.png
var tearyPNG []byte

//go:embed assets/uninstall-icon.png
var iconPNG []byte

var (
	wavingOnce sync.Once
	wavingBmp  *ui.Bitmap
	tearyOnce  sync.Once
	tearyBmp   *ui.Bitmap
	iconOnce   sync.Once
	iconBmp    *ui.Bitmap
)

func iconBitmap() *ui.Bitmap {
	iconOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(iconPNG); err == nil {
			iconBmp = bmp
		}
	})
	return iconBmp
}

func wavingBitmap() *ui.Bitmap {
	wavingOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(wavingPNG); err == nil {
			wavingBmp = bmp
		}
	})
	return wavingBmp
}

func tearyBitmap() *ui.Bitmap {
	tearyOnce.Do(func() {
		if bmp, err := ui.DecodeBitmap(tearyPNG); err == nil {
			tearyBmp = bmp
		}
	})
	return tearyBmp
}
