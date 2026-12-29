package ui

import "testing"

func TestAIMarkdownPalette(t *testing.T) {
	s := newFixtureState(t, true)
	base := *s.CurrentTheme()
	var cache aiMarkdownCache
	first := cache.themeFor(&base)
	copyTheme := base
	if first == nil || cache.themeFor(&copyTheme) != first {
		t.Fatal("equal theme must reuse markdown palette")
	}
	copyTheme.TextScale = 1.7
	larger := cache.themeFor(&copyTheme)
	if larger == first {
		t.Fatal("text scale must invalidate the palette")
	}
	copyTheme.Colors.OnSurface = copyTheme.Colors.Surface
	if cache.themeFor(&copyTheme) == larger {
		t.Fatal("surface ink must invalidate the palette")
	}
}
