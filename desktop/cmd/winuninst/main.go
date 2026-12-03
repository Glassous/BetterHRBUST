//go:build windows

// winuninst 是 BetterHRBUST 的轻量卸载器：不依赖 UI 框架，负责确认、
// 移除 PATH、快捷方式与卸载注册信息，最后删除安装目录。
package main

import (
	"os"
	"path/filepath"
	"strings"
	"syscall"
	"unsafe"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

const (
	mbYesNo        = 0x00000004
	mbIconQuestion = 0x00000020
	idYes          = 6
)

var (
	user32         = syscall.NewLazyDLL("user32.dll")
	procMessageBox = user32.NewProc("MessageBoxW")
)

func messageBox(text, caption string, flags uint32) int {
	t, _ := syscall.UTF16PtrFromString(text)
	c, _ := syscall.UTF16PtrFromString(caption)
	r, _, _ := procMessageBox.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), uintptr(flags))
	return int(r)
}

func hasSwitch(name string) bool {
	for _, arg := range os.Args[1:] {
		if strings.EqualFold(arg, name) {
			return true
		}
	}
	return false
}

func main() {
	if !wininstall.IsElevated() {
		if err := wininstall.RelaunchElevated(); err != nil {
			messageBox("需要管理员权限才能卸载 BetterHRBUST。", wininstall.AppName, 0x00000010)
		}
		return
	}

	quiet := hasSwitch("/S") || hasSwitch("--silent")
	install := wininstall.ExistingInstall()
	dir := ""
	scope := wininstall.ScopeUser
	if install != nil {
		dir = install.Dir
		scope = install.Scope
	} else if exe, err := os.Executable(); err == nil {
		dir = filepath.Dir(exe)
	}
	if dir == "" {
		if !quiet {
			messageBox("未找到 BetterHRBUST 的安装信息。", wininstall.AppName, 0x00000010)
		}
		return
	}

	if !quiet {
		msg := "确定要卸载 BetterHRBUST 吗？\n\n" +
			"安装位置：" + dir + "\n" +
			"本地登录数据与缓存不会被删除。"
		if messageBox(msg, "卸载 BetterHRBUST", mbYesNo|mbIconQuestion) != idYes {
			return
		}
	}

	wininstall.RemovePath(scope, dir)
	wininstall.KillRunning()
	wininstall.RemoveShortcuts()
	wininstall.RemoveUninstallEntry()
	wininstall.RemoveStartupEntries()
	wininstall.RemoveAllExceptRunning(dir)

	if !quiet {
		messageBox("BetterHRBUST 已卸载。", wininstall.AppName, 0x00000040)
	}
	// 消息框关闭后再计划删除目录，确保卸载器自身退出后目录能被清理。
	wininstall.ScheduleRemoveDir(dir)
}
