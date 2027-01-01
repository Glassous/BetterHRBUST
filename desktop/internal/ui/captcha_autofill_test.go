package ui

import (
	"bytes"
	"encoding/json"
	"image"
	"image/color"
	"image/png"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

// loadGoldenForTest 读 shared/parity/captcha-recognize.json 的第一条黄金向量，
// 把灰度数据现场编码成 80×25 PNG，作为 mock 服务端的验证码图。
func loadGoldenForTest(t *testing.T) (pngBytes []byte, label string) {
	t.Helper()
	current, _ := os.Getwd()
	var path string
	for depth := 0; depth < 8; depth++ {
		candidate := filepath.Join(current, "shared", "parity", "captcha-recognize.json")
		if _, err := os.Stat(candidate); err == nil {
			path = candidate
			break
		}
		parent := filepath.Dir(current)
		if parent == current {
			break
		}
		current = parent
	}
	if path == "" {
		t.Fatal("找不到 shared/parity/captcha-recognize.json")
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	var g struct {
		Width   int `json:"width"`
		Height  int `json:"height"`
		Vectors []struct {
			Label string `json:"label"`
			Gray  []byte `json:"gray"`
		} `json:"vectors"`
	}
	if err := json.Unmarshal(raw, &g); err != nil {
		t.Fatal(err)
	}
	if len(g.Vectors) == 0 {
		t.Fatal("黄金向量为空")
	}
	v := g.Vectors[0]
	img := image.NewRGBA(image.Rect(0, 0, g.Width, g.Height))
	for i, l := range v.Gray {
		img.Set(i%g.Width, i/g.Width, color.RGBA{R: l, G: l, B: l, A: 255})
	}
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes(), v.Label
}

// TestLoginCaptchaAutoFillOnByDefault 自动填充验证码默认开启：
// 刷新验证码后，内嵌模型应在本机识别并把结果填进登录框，无需任何 AI 配置。
func TestLoginCaptchaAutoFillOnByDefault(t *testing.T) {
	pngBytes, label := loadGoldenForTest(t)

	mux := http.NewServeMux()
	mux.HandleFunc("/academic/getCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/png")
		_, _ = w.Write(pngBytes)
	})
	mux.HandleFunc("/academic/checkCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("true"))
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	dir := t.TempDir()
	var queue []func()
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), ReduceMotion: true, RunAsync: func(fn func()) { queue = append(queue, fn) }})
	if err := s.ApplyAcademicBase(srv.URL, true); err != nil {
		t.Fatal(err)
	}
	s.Navigate("login")

	// 默认没有任何 AI 配置，自动填充也应该是开的
	if s.Config.LLM.Enabled || s.Config.LLM.APIKey != "" {
		t.Fatal("precondition: AI must be unconfigured")
	}
	if !s.Config.Assist().AutoFillCaptcha {
		t.Fatal("auto-fill captcha should be on by default")
	}

	s.RefreshCaptcha()
	if len(queue) == 0 {
		t.Fatal("captcha fetch not queued")
	}
	queue[0]() // 取图 → 安装位图 → 因自动填充开启，排一个识别任务
	queue = queue[1:]
	if !s.LoginCaptchaReady() {
		t.Fatal("captcha should be ready after fetch")
	}
	if len(queue) == 0 {
		t.Fatal("recognition task not queued")
	}
	queue[0]() // 本机识别
	queue = queue[1:]

	if s.Login.Captcha != label {
		t.Fatalf("auto-filled captcha = %q, want %q (golden vector label)", s.Login.Captcha, label)
	}
	if s.Login.Error != "" {
		t.Fatalf("unexpected login error: %s", s.Login.Error)
	}
}

// TestLoginCaptchaAutoFillOffRespectsSwitch 用户关掉自动填充后，刷新验证码不应触发识别。
func TestLoginCaptchaAutoFillOffRespectsSwitch(t *testing.T) {
	pngBytes, _ := loadGoldenForTest(t)
	mux := http.NewServeMux()
	mux.HandleFunc("/academic/getCaptcha.do", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "image/png")
		_, _ = w.Write(pngBytes)
	})
	srv := httptest.NewServer(mux)
	defer srv.Close()

	dir := t.TempDir()
	var queue []func()
	s := app.New(app.Options{DataDir: dir, ConfigPath: filepath.Join(dir, "config.json"), ReduceMotion: true, RunAsync: func(fn func()) { queue = append(queue, fn) }})
	if err := s.ApplyAcademicBase(srv.URL, true); err != nil {
		t.Fatal(err)
	}
	s.Navigate("login")
	loginNoAutoFill(s)

	s.RefreshCaptcha()
	queue[0]()
	queue = queue[1:]
	if len(queue) != 0 {
		t.Fatalf("recognition must not be queued when auto-fill is off, got %d task(s)", len(queue))
	}
	if s.Login.Captcha != "" {
		t.Fatalf("captcha should stay empty, got %q", s.Login.Captcha)
	}
}
