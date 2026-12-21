//go:build !windows

package app

// EnsureURLProtocol 在非 Windows 平台由打包清单处理：
// macOS 依赖 mygo.json 的 urlSchemes 写入 Info.plist CFBundleURLTypes；
// Linux 依赖桌面条目 / xdg-mime（mygo 打包时写入）。此处为空操作。
func EnsureURLProtocol() {}

// DetectSourceBrowserExe 在非 Windows 平台暂不做进程识别，回退系统默认浏览器。
func DetectSourceBrowserExe() string { return "" }

// OpenURLInBrowser 在非 Windows 平台直接交给系统默认浏览器打开。
func OpenURLInBrowser(_, _ string) bool { return false }
