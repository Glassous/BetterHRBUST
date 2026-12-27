package config

import "testing"

func TestParseReplyTemplatesDefaults(t *testing.T) {
	if got := parseReplyTemplates("   "); len(got) != len(DefaultReplyTemplates) {
		t.Fatalf("留空时应回退内置文案，实际 %d 条", len(got))
	}
	if got := parseReplyTemplates("::"); len(got) != len(DefaultReplyTemplates) {
		t.Fatalf("全部非法时应回退内置文案，实际 %d 条", len(got))
	}
}

func TestParseReplyTemplatesCustom(t *testing.T) {
	got := parseReplyTemplates("已收到::感谢反馈|| 需要补充信息 :: 请补充页面与步骤 ")
	if len(got) != 2 {
		t.Fatalf("期望解析出 2 条文案，实际 %d 条", len(got))
	}
	if got[0].Label != "已收到" || got[0].Content != "感谢反馈" {
		t.Fatalf("第一条解析结果不正确: %+v", got[0])
	}
	if got[1].Label != "需要补充信息" || got[1].Content != "请补充页面与步骤" {
		t.Fatalf("第二条应去除首尾空白: %+v", got[1])
	}
}

// 提醒收件邮箱需要容忍常见的书写形式，非法值一律回退为空（关闭提醒）。
func TestNormalizeMailbox(t *testing.T) {
	cases := []struct {
		name string
		raw  string
		want string
	}{
		{"纯邮箱", "inbox@example.com", "inbox@example.com"},
		{"带空白", "  inbox@example.com  ", "inbox@example.com"},
		{"带显示名", "反馈收件 <inbox@example.com>", "inbox@example.com"},
		{"多个邮箱只接受单个", "a@b.com, c@d.cn", ""},
		{"空值", "   ", ""},
		{"非法邮箱", "not-an-email", ""},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := normalizeMailbox(tc.raw); got != tc.want {
				t.Fatalf("normalizeMailbox(%q) = %q，期望 %q", tc.raw, got, tc.want)
			}
		})
	}
}

// 省略 :: 时按钮文案自动取正文前 10 个字，避免出现空白按钮。
func TestParseReplyTemplatesDerivesLabel(t *testing.T) {
	got := parseReplyTemplates("这是一段很长很长很长的回复正文内容")
	if len(got) != 1 {
		t.Fatalf("期望解析出 1 条文案，实际 %d 条", len(got))
	}
	if got[0].Label != "这是一段很长很长很长…" {
		t.Fatalf("按钮文案应截取前 10 个字，实际: %q", got[0].Label)
	}
	if got[0].Content != "这是一段很长很长很长的回复正文内容" {
		t.Fatalf("正文不应被截断: %q", got[0].Content)
	}
}

func TestNormalizeHTTPSURL(t *testing.T) {
	cases := []struct {
		name string
		raw  string
		want string
		ok   bool
	}{
		{"合法加速域名", "https://astrasrc-1350226447.cos.accelerate.myqcloud.com/", "https://astrasrc-1350226447.cos.accelerate.myqcloud.com", true},
		{"拒绝明文 HTTP", "http://astrasrc-1350226447.cos.accelerate.myqcloud.com", "", false},
		{"拒绝带路径", "https://example.com/sub", "", false},
		{"拒绝带查询", "https://example.com?a=1", "", false},
		{"拒绝带凭据", "https://user:pass@example.com", "", false},
		{"拒绝空值", "   ", "", false},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got, ok := NormalizeHTTPSURL(tc.raw)
			if ok != tc.ok || got != tc.want {
				t.Fatalf("NormalizeHTTPSURL(%q) = (%q, %v)，期望 (%q, %v)", tc.raw, got, ok, tc.want, tc.ok)
			}
		})
	}
}

func TestEffectiveCOSDownloadAuthMode(t *testing.T) {
	cases := []struct {
		name string
		cfg  Config
		want string
	}{
		{"auto+无CDN域名走presign", Config{COSDownloadAuthMode: "auto"}, "presign"},
		{"auto+有CDN域名无密钥保持public", Config{COSDownloadAuthMode: "auto", COSPublicBaseURL: "https://cdn.example.com"}, "public"},
		{"auto+有CDN域名有密钥走cdn_typea", Config{COSDownloadAuthMode: "auto", COSPublicBaseURL: "https://cdn.example.com", COSCDNAuthKey: "secret123"}, "cdn_typea"},
		{"显式presign", Config{COSDownloadAuthMode: "presign", COSPublicBaseURL: "https://cdn.example.com"}, "presign"},
		{"显式public", Config{COSDownloadAuthMode: "public", COSPublicBaseURL: "https://cdn.example.com", COSCDNAuthKey: "secret123"}, "public"},
		{"cdn_typea缺密钥回退", Config{COSDownloadAuthMode: "cdn_typea", COSPublicBaseURL: "https://cdn.example.com"}, "public"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := tc.cfg.EffectiveCOSDownloadAuthMode(); got != tc.want {
				t.Fatalf("got %q want %q", got, tc.want)
			}
		})
	}
}
