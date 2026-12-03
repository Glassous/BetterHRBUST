// Command png2ico 把正方形 PNG 图标转换成多尺寸 Windows .ico 文件（无外部依赖）。
package main

import (
	"bytes"
	"encoding/binary"
	"flag"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"os"
	"path/filepath"
)

var icoSizes = []int{16, 24, 32, 48, 64, 128, 256}

func main() {
	inPath := flag.String("in", "", "输入正方形 PNG 路径")
	outPath := flag.String("out", "", "输出 .ico 路径")
	flag.Parse()

	if *inPath == "" || *outPath == "" {
		fmt.Fprintln(os.Stderr, "用法：png2ico -in <icon.png> -out <icon.ico>")
		os.Exit(2)
	}

	src, err := os.ReadFile(*inPath)
	if err != nil {
		fmt.Fprintf(os.Stderr, "读取输入图标失败：%v\n", err)
		os.Exit(1)
	}
	ico, err := ConvertPNGToICO(src)
	if err != nil {
		fmt.Fprintf(os.Stderr, "转换 ICO 失败：%v\n", err)
		os.Exit(1)
	}
	if err := os.MkdirAll(filepath.Dir(*outPath), 0o755); err != nil {
		fmt.Fprintf(os.Stderr, "创建输出目录失败：%v\n", err)
		os.Exit(1)
	}
	if err := os.WriteFile(*outPath, ico, 0o644); err != nil {
		fmt.Fprintf(os.Stderr, "写出 ICO 失败：%v\n", err)
		os.Exit(1)
	}
}

// ConvertPNGToICO 将正方形 PNG 图像缩放为常见 Windows 图标尺寸并封装为 ICO。
func ConvertPNGToICO(src []byte) ([]byte, error) {
	cfg, err := png.DecodeConfig(bytes.NewReader(src))
	if err != nil {
		return nil, fmt.Errorf("图标必须是有效 PNG：%w", err)
	}
	if cfg.Width != cfg.Height || cfg.Width == 0 {
		return nil, fmt.Errorf("图标必须是正方形，当前为 %dx%d", cfg.Width, cfg.Height)
	}
	img, err := png.Decode(bytes.NewReader(src))
	if err != nil {
		return nil, err
	}

	payloads := make([][]byte, len(icoSizes))
	for i, size := range icoSizes {
		var buf bytes.Buffer
		if err := png.Encode(&buf, resizeSquare(img, size)); err != nil {
			return nil, err
		}
		payloads[i] = buf.Bytes()
	}

	var out bytes.Buffer
	_ = binary.Write(&out, binary.LittleEndian, [3]uint16{0, 1, uint16(len(icoSizes))})
	offset := 6 + 16*len(icoSizes)
	for i, size := range icoSizes {
		dim := byte(size)
		if size >= 256 {
			dim = 0
		}
		out.Write([]byte{dim, dim, 0, 0})
		_ = binary.Write(&out, binary.LittleEndian, [2]uint16{1, 32})
		_ = binary.Write(&out, binary.LittleEndian, [2]uint32{uint32(len(payloads[i])), uint32(offset)})
		offset += len(payloads[i])
	}
	for _, p := range payloads {
		out.Write(p)
	}
	return out.Bytes(), nil
}

func resizeSquare(img image.Image, size int) *image.NRGBA {
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	dst := image.NewNRGBA(image.Rect(0, 0, size, size))
	if w == 0 || h == 0 {
		return dst
	}
	sx, sy := float64(w)/float64(size), float64(h)/float64(size)
	sample := func(x, y int) (float64, float64, float64, float64) {
		cx := min(max(x, 0), w-1)
		cy := min(max(y, 0), h-1)
		c := color.NRGBAModel.Convert(img.At(b.Min.X+cx, b.Min.Y+cy)).(color.NRGBA)
		a := float64(c.A)
		return float64(c.R) * a, float64(c.G) * a, float64(c.B) * a, a
	}

	for y := 0; y < size; y++ {
		for x := 0; x < size; x++ {
			var r, g, bl, a, weightSum float64
			if sx >= 1 {
				x0, x1 := int(float64(x)*sx), max(int(float64(x+1)*sx), int(float64(x)*sx)+1)
				y0, y1 := int(float64(y)*sy), max(int(float64(y+1)*sy), int(float64(y)*sy)+1)
				for yy := y0; yy < y1; yy++ {
					for xx := x0; xx < x1; xx++ {
						cr, cg, cb, ca := sample(xx, yy)
						r, g, bl, a, weightSum = r+cr, g+cg, bl+cb, a+ca, weightSum+1
					}
				}
			} else {
				fx, fy := (float64(x)+0.5)*sx-0.5, (float64(y)+0.5)*sy-0.5
				x0, y0 := int(fx), int(fy)
				dx, dy := fx-float64(x0), fy-float64(y0)
				for _, pt := range [4]struct {
					x, y int
					wt   float64
				}{
					{x0, y0, (1 - dx) * (1 - dy)},
					{x0 + 1, y0, dx * (1 - dy)},
					{x0, y0 + 1, (1 - dx) * dy},
					{x0 + 1, y0 + 1, dx * dy},
				} {
					cr, cg, cb, ca := sample(pt.x, pt.y)
					r, g, bl, a, weightSum = r+cr*pt.wt, g+cg*pt.wt, bl+cb*pt.wt, a+ca*pt.wt, weightSum+pt.wt
				}
			}
			if a == 0 || weightSum == 0 {
				continue
			}
			dst.SetNRGBA(x, y, color.NRGBA{
				R: uint8(r/a + 0.5),
				G: uint8(g/a + 0.5),
				B: uint8(bl/a + 0.5),
				A: uint8(a/weightSum + 0.5),
			})
		}
	}
	return dst
}
