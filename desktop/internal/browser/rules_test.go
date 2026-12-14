package browser

import (
	"testing"

	"github.com/Glassous/BetterHRBUST/core/campus"
)

func TestResolveAcademicEntryURL(t *testing.T) {
	cases := []struct {
		name     string
		base     string
		loggedIn bool
		want     string
	}{
		{
			name:     "official logged in uses index_new.jsp",
			base:     campus.OfficialBaseURL,
			loggedIn: true,
			want:     "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
		},
		{
			name:     "official without trailing slash logged in",
			base:     "http://jwzx.hrbust.edu.cn/academic",
			loggedIn: true,
			want:     "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
		},
		{
			name:     "custom mirror logged in",
			base:     "https://jwzx.fiacloud.top/academic/",
			loggedIn: true,
			want:     "https://jwzx.fiacloud.top/academic/index_new.jsp",
		},
		{
			name:     "not logged in keeps base URL",
			base:     campus.OfficialBaseURL,
			loggedIn: false,
			want:     campus.OfficialBaseURL,
		},
		{
			name:     "empty base falls back to official",
			base:     "",
			loggedIn: true,
			want:     "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if got := ResolveAcademicEntryURL(tc.base, tc.loggedIn); got != tc.want {
				t.Fatalf("ResolveAcademicEntryURL(%q, %v) = %q, want %q", tc.base, tc.loggedIn, got, tc.want)
			}
		})
	}
}

func TestShouldRewriteAcademicNav(t *testing.T) {
	base := campus.OfficialBaseURL
	cases := []struct {
		name     string
		current  string
		target   string
		base     string
		loggedIn bool
		wantURL  string
		wantOK   bool
	}{
		{
			name:     "ehall link to academic root rewrites to index_new.jsp",
			current:  "https://ehall.hrbust.edu.cn/new/index.html",
			target:   "http://jwzx.hrbust.edu.cn/academic/",
			base:     base,
			loggedIn: true,
			wantURL:  "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
			wantOK:   true,
		},
		{
			name:     "ehall link to index.jsp rewrites to index_new.jsp",
			current:  "https://ehall.hrbust.edu.cn/new/index.html",
			target:   "http://jwzx.hrbust.edu.cn/academic/index.jsp",
			base:     base,
			loggedIn: true,
			wantURL:  "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
			wantOK:   true,
		},
		{
			name:     "redirect from index_new.jsp to index.jsp does NOT loop",
			current:  "http://jwzx.hrbust.edu.cn/academic/index_new.jsp",
			target:   "http://jwzx.hrbust.edu.cn/academic/index.jsp",
			base:     base,
			loggedIn: true,
			wantOK:   false,
		},
		{
			name:     "not logged in does not rewrite",
			current:  "https://ehall.hrbust.edu.cn/",
			target:   "http://jwzx.hrbust.edu.cn/academic/",
			base:     base,
			loggedIn: false,
			wantOK:   false,
		},
		{
			name:     "specific module URL is not rewritten",
			current:  "https://ehall.hrbust.edu.cn/",
			target:   "http://jwzx.hrbust.edu.cn/academic/accessModule.do?moduleId=155",
			base:     base,
			loggedIn: true,
			wantOK:   false,
		},
		{
			name:     "custom mirror root rewrites preserving https",
			current:  "https://ehall.hrbust.edu.cn/",
			target:   "https://jwzx.fiacloud.top/academic/",
			base:     "https://jwzx.fiacloud.top/academic/",
			loggedIn: true,
			wantURL:  "https://jwzx.fiacloud.top/academic/index_new.jsp",
			wantOK:   true,
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got, ok := ShouldRewriteAcademicNav(tc.current, tc.target, tc.base, tc.loggedIn)
			if ok != tc.wantOK || got != tc.wantURL {
				t.Fatalf("ShouldRewriteAcademicNav(%q, %q) = (%q, %v), want (%q, %v)",
					tc.current, tc.target, got, ok, tc.wantURL, tc.wantOK)
			}
		})
	}
}

func TestIsManagedCookieDomain(t *testing.T) {
	mirror := "https://jwzx.fiacloud.top/academic/"
	allowed := []string{
		"hrbust.edu.cn",
		".hrbust.edu.cn",
		"ehall.hrbust.edu.cn",
		"authserver.hrbust.edu.cn",
		"jwzx.hrbust.edu.cn",
		"lib.hrbust.edu.cn",
		"jwzx.fiacloud.top",
	}
	for _, d := range allowed {
		if !IsManagedCookieDomain(d, mirror) {
			t.Fatalf("expected domain %q to be managed", d)
		}
	}
	blocked := []string{
		"",
		"example.com",
		"evil-hrbust.edu.cn",
		"google.com",
	}
	for _, d := range blocked {
		if IsManagedCookieDomain(d, mirror) {
			t.Fatalf("expected domain %q NOT to be managed", d)
		}
	}
}
