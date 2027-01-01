//go:build windows

package wininstall

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	ole32                = windows.NewLazySystemDLL("ole32.dll")
	procCoInitializeEx   = ole32.NewProc("CoInitializeEx")
	procCoUninitialize   = ole32.NewProc("CoUninitialize")
	procCoCreateInstance = ole32.NewProc("CoCreateInstance")
)

type comGUID struct {
	Data1 uint32
	Data2 uint16
	Data3 uint16
	Data4 [8]byte
}

var (
	clsidShellLink  = comGUID{0x00021401, 0x0000, 0x0000, [8]byte{0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46}}
	iidIShellLinkW  = comGUID{0x000214F9, 0x0000, 0x0000, [8]byte{0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46}}
	iidIPersistFile = comGUID{0x0000010B, 0x0000, 0x0000, [8]byte{0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46}}
)

type comObject struct {
	vtbl *[24]uintptr
}

const (
	coinitApartmentThreaded = 0x2
	clsctxInprocServer      = 0x1
	rpcEChangedMode         = 0x80010106
)

func initCOMApartment() (cleanup func(), err error) {
	hr, _, _ := procCoInitializeEx.Call(0, coinitApartmentThreaded)
	switch uint32(hr) {
	case 0, 1: // S_OK, S_FALSE
		return func() { _, _, _ = procCoUninitialize.Call() }, nil
	case rpcEChangedMode:
		// COM 已在当前 OS 线程以其他模式初始化，IShellLinkW 仍可直接创建，无需反初始化。
		return func() {}, nil
	default:
		return nil, fmt.Errorf("初始化 COM 失败：0x%08x", uint32(hr))
	}
}

// ShortcutPaths 返回指定安装范围下将创建的快捷方式完整路径列表。
func ShortcutPaths(scope Scope, desktop bool) []string {
	paths := []string{filepath.Join(startMenuDir(scope), AppName+".lnk")}
	if desktop {
		paths = append(paths, filepath.Join(desktopDir(scope), AppName+".lnk"))
	}
	return paths
}

// CreateShortcuts 使用 Windows 原生 COM（IShellLinkW + IPersistFile）创建开始菜单和桌面快捷方式，
// 避免冷启动 PowerShell 与写入临时脚本文件。
func CreateShortcuts(scope Scope, dir string, desktop bool) error {
	target := filepath.Join(dir, AppName+".exe")
	paths := ShortcutPaths(scope, desktop)

	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	cleanup, err := initCOMApartment()
	if err != nil {
		return fmt.Errorf("创建快捷方式失败：%w", err)
	}
	defer cleanup()

	for _, lnkPath := range paths {
		if err := createShortcutLocked(lnkPath, target); err != nil {
			return fmt.Errorf("创建快捷方式失败：%w", err)
		}
	}
	return nil
}

// CreateShortcutFile 在指定路径创建指向 target 的 .lnk 快捷方式。
func CreateShortcutFile(lnkPath, target string) error {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	cleanup, err := initCOMApartment()
	if err != nil {
		return err
	}
	defer cleanup()

	return createShortcutLocked(lnkPath, target)
}

func createShortcutLocked(lnkPath, target string) error {
	if err := os.MkdirAll(filepath.Dir(lnkPath), 0o755); err != nil {
		return err
	}

	var sl *comObject
	hr, _, _ := procCoCreateInstance.Call(
		uintptr(unsafe.Pointer(&clsidShellLink)),
		0,
		clsctxInprocServer,
		uintptr(unsafe.Pointer(&iidIShellLinkW)),
		uintptr(unsafe.Pointer(&sl)),
	)
	if int32(hr) < 0 {
		return fmt.Errorf("CoCreateInstance(IShellLinkW) 失败：0x%08x", uint32(hr))
	}
	defer syscall.SyscallN(sl.vtbl[2], uintptr(unsafe.Pointer(sl))) // IUnknown::Release

	targetPtr, err := windows.UTF16PtrFromString(target)
	if err != nil {
		return err
	}
	workPtr, err := windows.UTF16PtrFromString(filepath.Dir(target))
	if err != nil {
		return err
	}
	lnkPtr, err := windows.UTF16PtrFromString(lnkPath)
	if err != nil {
		return err
	}

	// IShellLinkW::SetPath (vtable index 20)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[20], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(targetPtr))); int32(hr) < 0 {
		return fmt.Errorf("IShellLinkW::SetPath 失败：0x%08x", uint32(hr))
	}
	// IShellLinkW::SetWorkingDirectory (vtable index 9)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[9], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(workPtr))); int32(hr) < 0 {
		return fmt.Errorf("IShellLinkW::SetWorkingDirectory 失败：0x%08x", uint32(hr))
	}
	// IShellLinkW::SetIconLocation (vtable index 17)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[17], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(targetPtr)), 0); int32(hr) < 0 {
		return fmt.Errorf("IShellLinkW::SetIconLocation 失败：0x%08x", uint32(hr))
	}

	var pf *comObject
	// IUnknown::QueryInterface (vtable index 0)
	if hr, _, _ = syscall.SyscallN(
		sl.vtbl[0],
		uintptr(unsafe.Pointer(sl)),
		uintptr(unsafe.Pointer(&iidIPersistFile)),
		uintptr(unsafe.Pointer(&pf)),
	); int32(hr) < 0 {
		return fmt.Errorf("QueryInterface(IPersistFile) 失败：0x%08x", uint32(hr))
	}
	defer syscall.SyscallN(pf.vtbl[2], uintptr(unsafe.Pointer(pf))) // IUnknown::Release

	// IPersistFile::Save (vtable index 6)
	if hr, _, _ = syscall.SyscallN(pf.vtbl[6], uintptr(unsafe.Pointer(pf)), uintptr(unsafe.Pointer(lnkPtr)), 1); int32(hr) < 0 {
		return fmt.Errorf("IPersistFile::Save 失败：0x%08x", uint32(hr))
	}

	runtime.KeepAlive(targetPtr)
	runtime.KeepAlive(workPtr)
	runtime.KeepAlive(lnkPtr)
	return nil
}
