package captcha

import (
	"encoding/json"
	"math"
	"os"
	"path/filepath"
	"testing"
)

// TestEmbeddedModelMatchesShared 守住内嵌模型副本与 shared/captcha-cnn-v1.json 一致。
// go:embed 不能引用父目录，core/captcha/captcha-cnn-v1.json 是副本；
// 副本漂移会让 Go 端识别结果与 Web / Android 不同，必须靠测试挡住。
func TestEmbeddedModelMatchesShared(t *testing.T) {
	shared, err := findShared("captcha-cnn-v1.json")
	if err != nil {
		t.Fatalf("%v", err)
	}
	want, err := os.ReadFile(shared)
	if err != nil {
		t.Fatalf("读取 %s 失败：%v", shared, err)
	}
	if string(want) != string(modelJSON) {
		t.Fatalf("内嵌模型与 %s 不一致：请把 shared/captcha-cnn-v1.json 复制到 core/captcha/", shared)
	}
}

// TestGoldenVectors 用 shared/parity/captcha-recognize.json 验证 Go 前向与训练侧参考实现一致。
// 黄金向量存的是灰度 Uint8（绕开各端 JPEG 解码器差异），这里自己算 (255-L)/255。
func TestGoldenVectors(t *testing.T) {
	path, err := findShared(filepath.Join("parity", "captcha-recognize.json"))
	if err != nil {
		t.Fatalf("%v", err)
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatalf("%v", err)
	}
	var g struct {
		Width   int `json:"width"`
		Height  int `json:"height"`
		Vectors []struct {
			File     string `json:"file"`
			Label    string `json:"label"`
			Gray     []byte `json:"gray"`
			Expected string `json:"expected"`
		} `json:"vectors"`
	}
	if err := json.Unmarshal(raw, &g); err != nil {
		t.Fatalf("%v", err)
	}
	if len(g.Vectors) == 0 {
		t.Fatal("黄金向量为空")
	}
	m := mustLoad()
	for _, v := range g.Vectors {
		if len(v.Gray) != g.Width*g.Height {
			t.Fatalf("%s: gray 长度 %d != %d", v.File, len(v.Gray), g.Width*g.Height)
		}
		// 预处理规则：(255 - L) / 255，与 GrayToInput 一致
		x := make([]float32, len(v.Gray))
		for i, l := range v.Gray {
			x[i] = float32((255.0 - float64(l)) / 255.0)
		}
		probs := forward(m, x)
		for h, p := range probs {
			var sum float64
			for _, q := range p {
				sum += float64(q)
			}
			if math.Abs(sum-1) > 1e-4 {
				t.Fatalf("%s head%d: softmax 和为 %v", v.File, h, sum)
			}
		}
		got := decode(m, probs)
		// decode 用 MinConfidence 过滤；比较 argmax 要绕过阈值
		if got.Code == "" {
			// 低置信度：手动取 argmax 比对
			code := make([]byte, 0, 4)
			for _, p := range probs {
				best := 0
				for i := 1; i < len(p); i++ {
					if p[i] > p[best] {
						best = i
					}
				}
				code = append(code, m.Classes[best])
			}
			if string(code) != v.Expected {
				t.Fatalf("%s: Go argmax %q != 参考 %q（低置信度分支）", v.File, string(code), v.Expected)
			}
			continue
		}
		if got.Code != v.Expected {
			t.Fatalf("%s: Go %q != 参考 %q", v.File, got.Code, v.Expected)
		}
	}
}

// TestGrayToInputMatchesRule 验证预处理公式位精确。
func TestGrayToInputMatchesRule(t *testing.T) {
	// 纯灰：R=G=B=100 → L=100 → x=(155)/255
	rgba := []byte{100, 100, 100, 255, 0, 0, 0, 255, 255, 255, 255, 255}
	got := GrayToInput(rgba, 3, 1)
	want := []float32{155.0 / 255.0, 1.0, 0.0}
	for i := range want {
		if math.Abs(float64(got[i]-want[i])) > 1e-6 {
			t.Fatalf("GrayToInput[%d] = %v, want %v", i, got[i], want[i])
		}
	}
}

// findShared 从测试工作目录向上定位 shared/ 下的文件。
func findShared(rel string) (string, error) {
	current, err := os.Getwd()
	if err != nil {
		return "", err
	}
	for depth := 0; depth < 8; depth++ {
		candidate := filepath.Join(current, "shared", rel)
		if _, statErr := os.Stat(candidate); statErr == nil {
			return candidate, nil
		}
		parent := filepath.Dir(current)
		if parent == current {
			break
		}
		current = parent
	}
	return "", os.ErrNotExist
}
