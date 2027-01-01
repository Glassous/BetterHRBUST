// Package captcha 用内嵌的 tiny CNN 在本机识别教务登录验证码（4 位数字）。
//
// 模型是 shared/captcha-cnn-v1.json 里的声明式层列表，这里按 schema 解释执行；
// Web（JS）与 Android（Kotlin）端按同一套语义实现，黄金向量测试保证三端一致。
//
// 量化约定：权重 int8 对称量化，w = q * scale；bias 保持 float。
// 每层输出 = Σ(q_i · x_i) · scale + bias。
// 预处理：L = round(0.299R + 0.587G + 0.114B)，x = (255 - L) / 255（墨迹为高值）。
package captcha

import (
	"bytes"
	_ "embed"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"image/draw"
	_ "image/gif"  // 教务偶尔返回 GIF
	_ "image/jpeg" // 绝大多数情况
	_ "image/png"  // 镜像站偶有 PNG
	"math"
	"sync"
)

//go:embed captcha-cnn-v1.json
var modelJSON []byte

// MaxAttempts 是一次自动填充最多拉取并识别几张验证码。
const MaxAttempts = 5

// MinConfidence 任一字符头的 softmax 最大概率低于此值视为不可信。
const MinConfidence = 0.6

// Result 是一次识别的输出。
type Result struct {
	Code       string
	Confidence float64 // 四个头里最小的最大概率
}

type layer struct {
	Type   string          `json:"type"`
	In     int             `json:"in"`
	Out    int             `json:"out"`
	K      int             `json:"k"`
	Count  int             `json:"count"`
	Pad    string          `json:"pad"`
	WB64   string          `json:"w_b64"`
	B      json.RawMessage `json:"b"`
	Scale  float64         `json:"scale"`
	ReLU   bool            `json:"relu"`

	w []int8   // 解码后的权重
	b []float64
}

type model struct {
	Version int    `json:"version"`
	Input   struct {
		Width  int     `json:"width"`
		Height int     `json:"height"`
		Gray   []float64 `json:"gray"`
		Invert bool    `json:"invert"`
	} `json:"input"`
	Layers  []layer `json:"layers"`
	Classes string  `json:"classes"`
}

var (
	loadOnce sync.Once
	loaded   *model
	loadErr  error
)

// 预解码一次，之后并发复用（只读）。
func load() (*model, error) {
	loadOnce.Do(func() {
		var m model
		if err := json.Unmarshal(modelJSON, &m); err != nil {
			loadErr = fmt.Errorf("验证码模型 JSON 无效：%w", err)
			return
		}
		if m.Version != 1 {
			loadErr = fmt.Errorf("验证码模型版本不支持：%d", m.Version)
			return
		}
		for i := range m.Layers {
			l := &m.Layers[i]
			n := weightLen(l)
			if n == 0 {
				continue
			}
			raw, err := base64.StdEncoding.DecodeString(l.WB64)
			if err != nil {
				loadErr = fmt.Errorf("验证码模型第 %d 层权重 base64 无效：%w", i, err)
				return
			}
			if len(raw) != n {
				loadErr = fmt.Errorf("验证码模型第 %d 层权重长度不符：%d != %d", i, len(raw), n)
				return
			}
			l.w = make([]int8, n)
			for j, v := range raw {
				l.w[j] = int8(v)
			}
			l.b, err = flattenBias(l.B, biasLen(l))
			if err != nil {
				loadErr = fmt.Errorf("验证码模型第 %d 层 bias：%w", i, err)
				return
			}
		}
		loaded = &m
	})
	return loaded, loadErr
}

func weightLen(l *layer) int {
	switch l.Type {
	case "conv":
		return l.In * l.Out * l.K * l.K
	case "fc":
		return l.In * l.Out
	case "heads":
		return l.In * l.Count * l.Out
	}
	return 0
}

func biasLen(l *layer) int {
	switch l.Type {
	case "conv", "fc":
		return l.Out
	case "heads":
		return l.Count * l.Out
	}
	return 0
}

// bias 在 schema 里统一是一维；若遇到嵌套数组（旧导出 (K,cout) 形状）按行展平。
func flattenBias(raw json.RawMessage, expected int) ([]float64, error) {
	var flat []float64
	if err := json.Unmarshal(raw, &flat); err == nil {
		if len(flat) != expected {
			return nil, fmt.Errorf("长度 %d != %d", len(flat), expected)
		}
		return flat, nil
	}
	var nested [][]float64
	if err := json.Unmarshal(raw, &nested); err != nil {
		return nil, err
	}
	flat = nil
	for _, row := range nested {
		flat = append(flat, row...)
	}
	if len(flat) != expected {
		return nil, fmt.Errorf("长度 %d != %d", len(flat), expected)
	}
	return flat, nil
}

// GrayToInput 从 RGBA 像素算归一化输入（与 JS rgbaToInput / Kotlin 位精确一致）。
func GrayToInput(rgba []byte, width, height int) []float32 {
	out := make([]float32, width*height)
	for i := range out {
		p := i * 4
		l := math.Round(0.299*float64(rgba[p]) + 0.587*float64(rgba[p+1]) + 0.114*float64(rgba[p+2]))
		out[i] = float32((255.0 - l) / 255.0)
	}
	return out
}

// RecognizeBytes 解码图片字节并识别。
func RecognizeBytes(data []byte) (Result, error) {
	img, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return Result{}, fmt.Errorf("验证码图片解码失败：%w", err)
	}
	return RecognizeImage(img)
}

// RecognizeImage 识别一张已解码的图片。
func RecognizeImage(img image.Image) (Result, error) {
	m, err := load()
	if err != nil {
		return Result{}, err
	}
	b := img.Bounds()
	if b.Dx() != m.Input.Width || b.Dy() != m.Input.Height {
		return Result{}, fmt.Errorf("验证码尺寸不符：%d×%d，期望 %d×%d", b.Dx(), b.Dy(), m.Input.Width, m.Input.Height)
	}
	rgba := image.NewRGBA(image.Rect(0, 0, b.Dx(), b.Dy()))
	draw.Draw(rgba, rgba.Bounds(), img, b.Min, draw.Src)
	return RecognizeInput(GrayToInput(rgba.Pix, b.Dx(), b.Dy())), nil
}

// RecognizeInput 对已归一化的输入跑前向。x 长度必须等于 width*height。
func RecognizeInput(x []float32) Result {
	m := mustLoad()
	if len(x) != m.Input.Width*m.Input.Height {
		return Result{}
	}
	probs := forward(m, x)
	return decode(m, probs)
}

func mustLoad() *model {
	m, err := load()
	if err != nil {
		panic(err) // 嵌入的 JSON 是编译期固定的，加载失败只可能是构建问题
	}
	return m
}

// forward 按 schema 解释执行，返回每个头的 softmax 概率。
func forward(m *model, x []float32) [][]float32 {
	t := tensor{data: x, c: 1, h: m.Input.Height, w: m.Input.Width}
	var flat []float32
	for i := range m.Layers {
		l := &m.Layers[i]
		switch l.Type {
		case "conv":
			t = convReLU(t, l)
		case "pool":
			t = maxPool(t, l.K)
		case "fc":
			if flat == nil {
				flat = t.data
			}
			flat = dense(flat, l)
		case "heads":
			probs := make([][]float32, l.Count)
			for h := 0; h < l.Count; h++ {
				logits := make([]float32, l.Out)
				for o := 0; o < l.Out; o++ {
					var acc float64
					for i := 0; i < l.In; i++ {
						acc += float64(l.w[i*l.Count*l.Out+h*l.Out+o]) * float64(flat[i])
					}
					logits[o] = float32(acc*l.Scale + l.b[h*l.Out+o])
				}
				probs[h] = softmax(logits)
			}
			return probs
		}
	}
	return nil
}

type tensor struct {
	data []float32
	c, h, w int
}

// convReLU valid 填充的 k×k 卷积 + ReLU。权重按 (co, ci, ky, kx) 行主序。
func convReLU(t tensor, l *layer) tensor {
	oh, ow := t.h-l.K+1, t.w-l.K+1
	y := make([]float32, l.Out*oh*ow)
	for co := 0; co < l.Out; co++ {
		bias := l.b[co]
		wBase := co * t.c * l.K * l.K
		for oy := 0; oy < oh; oy++ {
			for ox := 0; ox < ow; ox++ {
				var acc float64
				wi := wBase
				for ci := 0; ci < t.c; ci++ {
					xBase := ci*t.h*t.w + oy*t.w + ox
					for ky := 0; ky < l.K; ky++ {
						xr := xBase + ky*t.w
						for kx := 0; kx < l.K; kx++ {
							acc += float64(l.w[wi]) * float64(t.data[xr+kx])
							wi++
						}
					}
				}
				v := float32(acc*l.Scale + bias)
				if v < 0 {
					v = 0
				}
				y[co*oh*ow+oy*ow+ox] = v
			}
		}
	}
	return tensor{data: y, c: l.Out, h: oh, w: ow}
}

// maxPool k×k 最大池化，奇数维度向下取整。
func maxPool(t tensor, k int) tensor {
	oh, ow := t.h/k, t.w/k
	y := make([]float32, t.c*oh*ow)
	for c := 0; c < t.c; c++ {
		for oy := 0; oy < oh; oy++ {
			for ox := 0; ox < ow; ox++ {
				m := float32(math.Inf(-1))
				for ky := 0; ky < k; ky++ {
					xr := c*t.h*t.w + (oy*k+ky)*t.w + ox*k
					for kx := 0; kx < k; kx++ {
						if v := t.data[xr+kx]; v > m {
							m = v
						}
					}
				}
				y[c*oh*ow+oy*ow+ox] = m
			}
		}
	}
	return tensor{data: y, c: t.c, h: oh, w: ow}
}

// dense 全连接 + 可选 ReLU。权重按 (in, out) 行主序。
func dense(x []float32, l *layer) []float32 {
	y := make([]float32, l.Out)
	for o := 0; o < l.Out; o++ {
		var acc float64
		for i := 0; i < l.In; i++ {
			acc += float64(l.w[i*l.Out+o]) * float64(x[i])
		}
		v := float32(acc*l.Scale + l.b[o])
		if l.ReLU && v < 0 {
			v = 0
		}
		y[o] = v
	}
	return y
}

func softmax(l []float32) []float32 {
	mx := float32(math.Inf(-1))
	for _, v := range l {
		if v > mx {
			mx = v
		}
	}
	p := make([]float32, len(l))
	var sum float64
	for i, v := range l {
		p[i] = float32(math.Exp(float64(v - mx)))
		sum += float64(p[i])
	}
	for i := range p {
		p[i] = float32(float64(p[i]) / sum)
	}
	return p
}

func decode(m *model, probs [][]float32) Result {
	code := make([]byte, 0, len(probs))
	conf := 1.0
	for _, p := range probs {
		best := 0
		for i := 1; i < len(p); i++ {
			if p[i] > p[best] {
				best = i
			}
		}
		c := float64(p[best])
		if c < MinConfidence {
			return Result{Confidence: c}
		}
		if best < len(m.Classes) {
			code = append(code, m.Classes[best])
		}
		if c < conf {
			conf = c
		}
	}
	return Result{Code: string(code), Confidence: conf}
}

// Recognize 识别并返回 4 位数字；置信度不足或出错时返回空串和 error。
func Recognize(data []byte) (string, error) {
	r, err := RecognizeBytes(data)
	if err != nil {
		return "", err
	}
	if r.Code == "" {
		return "", errors.New("验证码识别置信度不足")
	}
	return r.Code, nil
}
