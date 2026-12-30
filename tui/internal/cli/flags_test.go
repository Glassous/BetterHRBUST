package cli

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/campus"
)

func TestParseBaseURLFlag(t *testing.T) {
	opts, err := ParseFlags(ModeTUI, []string{"--base-url", "jwzx.fiacloud.top", "--json", "summary"})
	if err != nil {
		t.Fatalf("解析失败：%v", err)
	}
	if opts.BaseURL != "jwzx.fiacloud.top" {
		t.Fatalf("--base-url 取值不正确：%q", opts.BaseURL)
	}
	if opts.Query.Base {
		t.Fatal("--base-url 不应打开小节课表开关")
	}

	opts, err = ParseFlags(ModeTUI, []string{"--base-url=https://jwzx.example.edu.cn", "--json", "summary"})
	if err != nil {
		t.Fatalf("解析失败：%v", err)
	}
	if opts.BaseURL != "https://jwzx.example.edu.cn" {
		t.Fatalf("--base-url= 取值不正确：%q", opts.BaseURL)
	}

	// 支持显式置空以恢复官方默认地址
	opts, err = ParseFlags(ModeCLI, []string{"--base-url=", "status"})
	if err != nil || opts.BaseURL != "" {
		t.Fatalf("--base-url= 空值应合法，实际 err=%v val=%q", err, opts.BaseURL)
	}

	opts, err = ParseFlags(ModeTUI, []string{"--base", "--json", "timetable"})
	if err != nil || !opts.Query.Base || opts.BaseURL != "" {
		t.Fatalf("--base 的语义被破坏：%+v err=%v", opts, err)
	}
}

func TestParseBaseURLRejectsInvalid(t *testing.T) {
	for _, args := range [][]string{
		{"--base-url", "ftp://jwzx.example.edu.cn"},
		{"--base-url", "http://user:pass@jwzx.example.edu.cn"},
		{"--base-url"},
	} {
		if _, err := ParseFlags(ModeTUI, append(args, "--json", "summary")); err == nil {
			t.Fatalf("%v 应当被拒绝", args)
		}
	}
}

func TestParseFlagsRoundTrip(t *testing.T) {
	opts, err := ParseFlags(ModeCLI, []string{
		"--json", "scores", "--data-dir", "/tmp/x", "--week=12",
		"--property", "必修", "--failed", "--limit", "5", "--date", "2026-11-13",
		"--year", "2024-2025", "--term", "1", "--course", "高等数学",
	})
	if err != nil {
		t.Fatalf("解析失败：%v", err)
	}
	if !opts.JSON || opts.Command != "scores" || opts.DataDir != "/tmp/x" {
		t.Fatalf("基础字段不符：%+v", opts)
	}
	if opts.Query.Week == nil || *opts.Query.Week != 12 {
		t.Fatal("--week=12 应被解析")
	}
	if opts.Query.Property == nil || opts.Query.Property.Label() != "必修" {
		t.Fatal("--property 应被解析")
	}
	if !opts.Query.Failed {
		t.Fatal("--failed 应被解析")
	}
	if opts.Query.Limit == nil || *opts.Query.Limit != 5 {
		t.Fatal("--limit 应被解析")
	}
	if opts.Query.Date == nil || opts.Query.Date.String() != "2026-11-13" || !opts.Query.SingleDay {
		t.Fatal("--date 应被解析并开启 SingleDay")
	}
	if opts.Query.Year != "2024-2025" || opts.Query.Term != "1" || opts.Query.Course != "高等数学" {
		t.Fatalf("year/term/course 解析不符：%+v", opts.Query)
	}
}

func TestParseFlagsWithoutCommandStartsTUI(t *testing.T) {
	opts, err := ParseFlags(ModeTUI, nil)
	if err != nil {
		t.Fatalf("空参数不应报错：%v", err)
	}
	if opts.Help || opts.Command != "" {
		t.Fatalf("无参数应进入 TUI 默认路径：%+v", opts)
	}
}

func TestParsePathScopeFlags(t *testing.T) {
	for _, tc := range []struct {
		raw  string
		want PathScope
	}{
		{"auto", ScopeAuto},
		{"user", ScopeUser},
		{"machine", ScopeMachine},
		{"all", ScopeMachine},
	} {
		opts, err := ParseFlags(ModeCLI, []string{"path", "--install", "--scope", tc.raw, "--dir", `C:\BetterHRBUST`})
		if err != nil {
			t.Fatalf("--scope %s 解析失败：%v", tc.raw, err)
		}
		if opts.PathAction != PathInstall || opts.PathScope != tc.want || opts.Dir != `C:\BetterHRBUST` {
			t.Fatalf("解析结果不符：%+v", opts)
		}
	}

	if _, err := ParseFlags(ModeCLI, []string{"path", "--scope", "invalid"}); err == nil {
		t.Fatal("非法 --scope 应报错")
	}
}

func TestParseATrustFlag(t *testing.T) {
	opts, err := ParseFlags(ModeTUI, []string{"--atrust", "sync"})
	if err != nil {
		t.Fatalf("--atrust 解析失败：%v", err)
	}
	if !opts.ATrust || opts.BaseURL != campus.ATrustBaseURL {
		t.Fatalf("--atrust 应默认设置 BaseURL=%q，实际 %+v", campus.ATrustBaseURL, opts)
	}

	// --base-url 后跟 --atrust：后出现的 --atrust 生效，不能被静默忽略
	opts, err = ParseFlags(ModeTUI, []string{"--base-url", "https://proxy.example.edu.cn", "--atrust", "sync"})
	if err != nil {
		t.Fatalf("--base-url + --atrust 解析失败：%v", err)
	}
	if !opts.ATrust || opts.BaseURL != campus.ATrustBaseURL {
		t.Fatalf("后出现的 --atrust 应覆盖先前的 --base-url，实际 %+v", opts)
	}

	// --atrust 后跟 --base-url：后出现的自定义 --base-url 生效
	opts, err = ParseFlags(ModeTUI, []string{"--atrust", "--base-url", "https://proxy.example.edu.cn", "sync"})
	if err != nil {
		t.Fatalf("--atrust + --base-url 解析失败：%v", err)
	}
	if opts.ATrust || opts.BaseURL != "https://proxy.example.edu.cn" {
		t.Fatalf("后出现的 --base-url 应覆盖先前的 --atrust，实际 %+v", opts)
	}
}

func TestDateFlagRejectsImpossibleOrTrailingDate(t *testing.T) {
	for _, raw := range []string{"2026-11-31", "2027-02-29", "2026-12-30x", "2026-12-300"} {
		if _, err := ParseFlags(ModeCLI, []string{"timetable", "--date", raw}); err == nil {
			t.Errorf("--date %q was accepted", raw)
		}
	}
	for _, raw := range []string{"2028-2-29", "2026-12-30"} {
		if _, err := ParseFlags(ModeCLI, []string{"timetable", "--date", raw}); err != nil {
			t.Errorf("--date %q: %v", raw, err)
		}
	}
}
