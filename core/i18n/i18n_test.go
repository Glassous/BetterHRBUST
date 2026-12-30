package i18n

import "testing"

func TestResolveLocale(t *testing.T) {
	cases := []struct {
		name string
		pref string
		tags []string
		want string
	}{
		{"explicit en overrides zh", "en", []string{"zh-CN"}, En},
		{"explicit zh overrides en", "zh-CN", []string{"en-US"}, ZhCN},
		{"system en-US", "system", []string{"en-US"}, En},
		{"system en_GB.UTF-8", "", []string{"en_GB.UTF-8"}, En},
		{"system zh-CN", "system", []string{"zh-CN"}, ZhCN},
		{"system zh-TW fallback", "system", []string{"zh-TW"}, ZhCN},
		{"unsupported ja fallback", "system", []string{"ja-JP"}, ZhCN},
		{"unsupported empty fallback", "", nil, ZhCN},
		{"skip C then en", "system", []string{"C", "en_US.UTF-8"}, En},
		{"unknown pref falls back to system", "xx-YY", []string{"en-US"}, En},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := ResolveLocale(tc.pref, tc.tags...); got != tc.want {
				t.Fatalf("ResolveLocale(%q, %v) = %q, want %q", tc.pref, tc.tags, got, tc.want)
			}
		})
	}
}

func TestTranslateAndPlaceholders(t *testing.T) {
	if got := T(En, "week.number", "n", "5"); got != "Week 5" {
		t.Fatalf("got %q, want %q", got, "Week 5")
	}
	if got := T(ZhCN, "week.number", "n", "5"); got != "第 5 周" {
		t.Fatalf("got %q, want %q", got, "第 5 周")
	}
	if got := T(En, "nonexistent.key"); got != "nonexistent.key" {
		t.Fatalf("expected key fallback, got %q", got)
	}
}

func TestOptionsIncludesSystemAndBothLocales(t *testing.T) {
	opts := Options()
	if len(opts) < 3 {
		t.Fatalf("expected at least 3 options, got %d", len(opts))
	}
	if opts[0].Code != PrefSystem || opts[1].Code != ZhCN || opts[2].Code != En {
		t.Fatalf("unexpected options order: %+v", opts)
	}
}
