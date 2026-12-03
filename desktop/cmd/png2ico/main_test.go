package main

import (
	"os"
	"path/filepath"
	"testing"
)

func TestConvertPNGToICOOnDesktopIcon(t *testing.T) {
	iconPath := filepath.Join("..", "..", "resources", "icon.png")
	raw, err := os.ReadFile(iconPath)
	if err != nil {
		t.Fatalf("读取图标失败：%v", err)
	}
	ico, err := ConvertPNGToICO(raw)
	if err != nil {
		t.Fatalf("转换 ICO 失败：%v", err)
	}
	if len(ico) < 22 || ico[0] != 0 || ico[1] != 0 || ico[2] != 1 || ico[3] != 0 || ico[4] != byte(len(icoSizes)) {
		t.Fatalf("ICO 头部无效：%v", ico[:min(len(ico), 16)])
	}
}
