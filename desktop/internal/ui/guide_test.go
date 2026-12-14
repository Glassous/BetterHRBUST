package ui

import (
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
	"math"
	"testing"
	"time"
)

func rectNear(a, b ui.Rect) bool {
	return math.Abs(float64(a.X-b.X)) < 0.5 &&
		math.Abs(float64(a.Y-b.Y)) < 0.5 &&
		math.Abs(float64(a.W-b.W)) < 0.5 &&
		math.Abs(float64(a.H-b.H)) < 0.5
}

func TestGuideWalkthrough(t *testing.T) {
	for _, width := range []int{1280, 540} {
		s := newFixtureState(t, true)
		s.Navigate("settings")
		tt := ui.NewTester(BuildView(s), width, 800)
		tt.SetPreferences(ui.Preferences{ReduceMotion: true})
		settle := func() { tt.Frame(); tt.Advance(600 * time.Millisecond); tt.Frame(); tt.Frame() }
		click := func(label string) {
			t.Helper()
			if err := tt.Click(label); err != nil {
				t.Fatalf("step %d at width %d, %s: %v", s.Guide.Index, width, label, err)
			}
			settle()
		}
		settle()
		click("开始导览")
		for i, step := range app.GuideSteps {
			if !s.Guide.Active || s.Guide.Index != i {
				t.Fatalf("step %d at width %d: %+v", i, width, s.Guide)
			}
			if step.Manual {
				if width > 900 {
					click(app.NavTitle(step.Nav))
				} else {
					click("打开" + app.NavTitle(step.Nav))
				}
			}
			if s.NavID != step.Nav || !tt.HasText(step.Title) {
				t.Fatalf("%s not opened (at %s)", step.ID, s.NavID)
			}
			if s.Guide.Target.W <= 0 || s.Guide.Target.Y > 790 {
				t.Fatalf("%s: unpositioned highlight %+v", step.ID, s.Guide.Target)
			}
			if step.ID == "sync" {
				if width > 900 {
					syncInfo, ok := tt.Access("同步教务数据")
					if !ok {
						t.Fatalf("missing top bar sync button at width %d", width)
					}
					if !rectNear(s.Guide.Target, syncInfo.Bounds) || s.Guide.Target.Y+s.Guide.Target.H > 42 {
						t.Fatalf("sync guide target %+v does not match top bar button %+v", s.Guide.Target, syncInfo.Bounds)
					}
				} else if s.Guide.Target.Y < 42 {
					t.Fatalf("compact sync guide target %+v unexpectedly in top bar", s.Guide.Target)
				}
			}
			if i == 1 {
				click("上一步")
				click("下一步")
			}
			if i == len(app.GuideSteps)-1 {
				click("完成导览")
			} else {
				click("下一步")
			}
		}
		if s.Guide.Active || s.Guide.CelebrationAtlas != nil || !s.Guide.Celebration.IsZero() || s.NavID != "settings" || s.ClearCacheConfirmOpen {
			t.Fatal("wrong replay finish")
		}
	}
}

func TestGuideAnimationEnds(t *testing.T) {
	s := newFixtureState(t, false)
	s.StartGuide(false)
	s.MoveGuide(len(app.GuideSteps) - 1)
	tt := ui.NewTester(BuildView(s), 1200, 820)
	tt.Frame()
	tt.Advance(time.Second)
	if err := tt.Click("完成导览"); err != nil {
		t.Fatal(err)
	}
	tt.Frame()
	tt.Advance(900 * time.Millisecond)
	if s.Guide.CelebrationAtlas == nil || !tt.HasText("准备好啦！") || s.NavID != "dashboard" {
		t.Fatal("missing celebration")
	}
	tt.Image()
	tt.Advance(4 * time.Second)
	tt.Frame()
	if !s.Guide.Celebration.IsZero() || s.Guide.CelebrationAtlas != nil {
		t.Fatal("celebration did not finish")
	}
}

func TestGuideShadeCoversTopBar(t *testing.T) {
	s := newFixtureState(t, true)
	s.Navigate("dashboard")
	tt := ui.NewTester(BuildView(s), 1280, 800)
	tt.SetPreferences(ui.Preferences{ReduceMotion: true})
	tt.Frame()
	basePixel := tt.Image().RGBAAt(400, 12)

	s.StartGuide(false)
	tt.Frame()
	tt.Advance(400 * time.Millisecond)
	tt.Frame()
	shadedPixel := tt.Image().RGBAAt(400, 12)

	if shadedPixel.R >= basePixel.R || shadedPixel.G >= basePixel.G || shadedPixel.B >= basePixel.B {
		t.Fatalf("expected top bar to be dimmed by guide shade: base=%+v shaded=%+v", basePixel, shadedPixel)
	}

	syncInfo, ok := tt.Access("同步教务数据")
	if !ok {
		t.Fatal("missing top bar sync button")
	}
	if !rectNear(s.Guide.Target, syncInfo.Bounds) {
		t.Fatalf("expected sync target %+v, got %+v", syncInfo.Bounds, s.Guide.Target)
	}
}
