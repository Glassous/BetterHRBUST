//go:build windows

package winuninstall

import (
	_ "embed"
	"sync"

	"github.com/egoist/mygo/ui"
)

//go:embed assets/uninstall-waving.png
var wavingPNG []byte

//go:embed assets/uninstall-teary.png
var tearyPNG []byte

var (
	wavingOnce sync.Once
	wavingBmp  *ui.Bitmap
	tearyOnce  sync.Once
	tearyBmp   *ui.Bitmap
)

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
