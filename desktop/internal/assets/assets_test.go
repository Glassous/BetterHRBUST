package assets

import "testing"

func TestEmbeddedAssetsDecode(t *testing.T) {
	if got := len(AppLogoBytes()); got == 0 || got >= 30*1024 {
		t.Fatalf("AppLogoBytes size = %d bytes, want (0, 30720)", got)
	}
	logo := AppLogoBitmap()
	if logo == nil {
		t.Fatal("AppLogoBitmap returned nil")
	}
	if w, h := logo.Size(); w != 256 || h != 256 {
		t.Fatalf("AppLogoBitmap size = %dx%d, want 256x256", w, h)
	}
	ai := AICopilotBitmap()
	if ai == nil {
		t.Fatal("AICopilotBitmap returned nil")
	}
	if w, h := ai.Size(); w != 160 || h != 160 {
		t.Fatalf("AICopilotBitmap size = %dx%d, want 160x160", w, h)
	}
}
