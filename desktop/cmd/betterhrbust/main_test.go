package main

import (
	"testing"
	"time"

	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
)

func TestDisplayRateRepaintsWithoutRebuilding(t *testing.T) {
	s := &app.State{}
	builds := 0
	tt := ui.NewTester(atDisplayRate(s, func(c *ui.Context) {
		builds++
		ui.Box(c).Fill()
	}), 100, 80)
	tt.Frame()
	before := builds
	tt.Advance(100 * time.Millisecond)
	if !tt.FramePending() || builds != before {
		t.Fatalf("expected continuous repaint without a rebuild, pending=%t builds=%d→%d", tt.FramePending(), before, builds)
	}
	s.Dashboard.Layout.Appearance.PowerSaving = true
	tt.Frame()
	if tt.FramePending() {
		t.Fatal("power saving should allow static content to settle")
	}
	s.Dashboard.Layout.Appearance.PowerSaving = false
	tt.Frame()
	if !tt.FramePending() {
		t.Fatal("turning off power saving should resume continuous repaint")
	}
}
