//go:build windows

package app

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

var (
	user32DLL            = windows.NewLazySystemDLL("user32.dll")
	procGetForegroundWin = user32DLL.NewProc("GetForegroundWindow")
	procGetWinThreadPID  = user32DLL.NewProc("GetWindowThreadProcessId")
	procEnumWindows      = user32DLL.NewProc("EnumWindows")
	procIsWindowVisible  = user32DLL.NewProc("IsWindowVisible")
)

var knownBrowserExes = map[string]struct{}{
	"chrome.exe":        {},
	"msedge.exe":        {},
	"firefox.exe":       {},
	"brave.exe":         {},
	"opera.exe":         {},
	"vivaldi.exe":       {},
	"arc.exe":           {},
	"zen.exe":           {},
	"qqbrowser.exe":     {},
	"360chrome.exe":     {},
	"360se.exe":         {},
	"sogouexplorer.exe": {},
	"browser.exe":       {},
	"whale.exe":         {},
	"centbrowser.exe":   {},
	"floorp.exe":        {},
	"waterfox.exe":      {},
	"librewolf.exe":     {},
}

// EnsureURLProtocol 在 Windows 启动时确保当前用户注册表中存在 betterhrbust:// 协议映射，
// 使便携版或开发态二进制也能直接被浏览器唤起。
func EnsureURLProtocol() {
	exe, err := os.Executable()
	if err != nil || exe == "" {
		return
	}
	_ = wininstall.RegisterURLProtocol(wininstall.ScopeUser, exe)
}

// DetectSourceBrowserExe 在窗口抢占焦点前识别当前前景或最顶层可见的原浏览器可执行文件路径。
func DetectSourceBrowserExe() string {
	if hwnd, _, _ := procGetForegroundWin.Call(); hwnd != 0 {
		if exe := browserExeFromHWND(hwnd); exe != "" {
			return exe
		}
	}

	var found string
	cb := syscall.NewCallback(func(hwnd uintptr, _ uintptr) uintptr {
		vis, _, _ := procIsWindowVisible.Call(hwnd)
		if vis == 0 {
			return 1
		}
		if exe := browserExeFromHWND(hwnd); exe != "" {
			found = exe
			return 0 // 找到 Z 序最靠前的浏览器窗口即停止枚举
		}
		return 1
	})
	_, _, _ = procEnumWindows.Call(cb, 0)
	return found
}

// OpenURLInBrowser 优先使用识别到的原浏览器打开回调链接；失败时返回 false 以便回退系统默认浏览器。
func OpenURLInBrowser(preferredExe, targetURL string) bool {
	exe := strings.TrimSpace(preferredExe)
	target := strings.TrimSpace(targetURL)
	if exe == "" || target == "" {
		return false
	}
	if _, err := os.Stat(exe); err != nil {
		return false
	}
	return exec.Command(exe, target).Start() == nil
}

func browserExeFromHWND(hwnd uintptr) string {
	var pid uint32
	_, _, _ = procGetWinThreadPID.Call(hwnd, uintptr(unsafe.Pointer(&pid)))
	if pid == 0 {
		return ""
	}
	hProc, err := windows.OpenProcess(windows.PROCESS_QUERY_LIMITED_INFORMATION, false, pid)
	if err != nil {
		return ""
	}
	defer windows.CloseHandle(hProc)

	buf := make([]uint16, windows.MAX_PATH*2)
	size := uint32(len(buf))
	if err := windows.QueryFullProcessImageName(hProc, 0, &buf[0], &size); err != nil || size == 0 {
		return ""
	}
	fullPath := windows.UTF16ToString(buf[:size])
	base := strings.ToLower(filepath.Base(fullPath))
	if _, ok := knownBrowserExes[base]; !ok {
		return ""
	}
	return fullPath
}
