//go:build windows

package wininstall

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"syscall"
	"testing"
	"unsafe"

	"golang.org/x/sys/windows"
)

func TestCreateShortcutFileCOM(t *testing.T) {
	dir := t.TempDir()
	target := filepath.Join(dir, "中文目录", AppName+".exe")
	if err := os.MkdirAll(filepath.Dir(target), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(target, []byte("MZ"), 0o600); err != nil {
		t.Fatal(err)
	}

	lnkPath := filepath.Join(dir, "快捷方式", AppName+".lnk")
	if err := CreateShortcutFile(lnkPath, target); err != nil {
		t.Fatalf("CreateShortcutFile failed: %v", err)
	}

	gotTarget, gotWork, gotIcon, gotIconIdx := readShortcutForTest(t, lnkPath)
	if !strings.EqualFold(filepath.Clean(gotTarget), filepath.Clean(target)) {
		t.Fatalf("TargetPath = %q, want %q", gotTarget, target)
	}
	if !strings.EqualFold(filepath.Clean(gotWork), filepath.Clean(filepath.Dir(target))) {
		t.Fatalf("WorkingDirectory = %q, want %q", gotWork, filepath.Dir(target))
	}
	if !strings.EqualFold(filepath.Clean(gotIcon), filepath.Clean(target)) || gotIconIdx != 0 {
		t.Fatalf("IconLocation = (%q, %d), want (%q, 0)", gotIcon, gotIconIdx, target)
	}
}

func readShortcutForTest(t *testing.T, lnkPath string) (target, workDir, icon string, iconIdx int32) {
	t.Helper()
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	cleanup, err := initCOMApartment()
	if err != nil {
		t.Fatal(err)
	}
	defer cleanup()

	var sl *comObject
	hr, _, _ := procCoCreateInstance.Call(
		uintptr(unsafe.Pointer(&clsidShellLink)),
		0,
		clsctxInprocServer,
		uintptr(unsafe.Pointer(&iidIShellLinkW)),
		uintptr(unsafe.Pointer(&sl)),
	)
	if int32(hr) < 0 {
		t.Fatalf("CoCreateInstance failed: 0x%08x", uint32(hr))
	}
	defer syscall.SyscallN(sl.vtbl[2], uintptr(unsafe.Pointer(sl)))

	var pf *comObject
	if hr, _, _ = syscall.SyscallN(
		sl.vtbl[0],
		uintptr(unsafe.Pointer(sl)),
		uintptr(unsafe.Pointer(&iidIPersistFile)),
		uintptr(unsafe.Pointer(&pf)),
	); int32(hr) < 0 {
		t.Fatalf("QueryInterface failed: 0x%08x", uint32(hr))
	}
	defer syscall.SyscallN(pf.vtbl[2], uintptr(unsafe.Pointer(pf)))

	lnkPtr, err := windows.UTF16PtrFromString(lnkPath)
	if err != nil {
		t.Fatal(err)
	}
	// IPersistFile::Load (vtable index 5), STGM_READ = 0
	if hr, _, _ = syscall.SyscallN(pf.vtbl[5], uintptr(unsafe.Pointer(pf)), uintptr(unsafe.Pointer(lnkPtr)), 0); int32(hr) < 0 {
		t.Fatalf("IPersistFile::Load failed: 0x%08x", uint32(hr))
	}

	pathBuf := make([]uint16, 1024)
	// IShellLinkW::GetPath (vtable index 3)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[3], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(&pathBuf[0])), uintptr(len(pathBuf)), 0, 0); int32(hr) < 0 {
		t.Fatalf("GetPath failed: 0x%08x", uint32(hr))
	}
	workBuf := make([]uint16, 1024)
	// IShellLinkW::GetWorkingDirectory (vtable index 8)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[8], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(&workBuf[0])), uintptr(len(workBuf))); int32(hr) < 0 {
		t.Fatalf("GetWorkingDirectory failed: 0x%08x", uint32(hr))
	}
	iconBuf := make([]uint16, 1024)
	// IShellLinkW::GetIconLocation (vtable index 16)
	if hr, _, _ = syscall.SyscallN(sl.vtbl[16], uintptr(unsafe.Pointer(sl)), uintptr(unsafe.Pointer(&iconBuf[0])), uintptr(len(iconBuf)), uintptr(unsafe.Pointer(&iconIdx))); int32(hr) < 0 {
		t.Fatalf("GetIconLocation failed: 0x%08x", uint32(hr))
	}

	runtime.KeepAlive(lnkPtr)
	return windows.UTF16ToString(pathBuf), windows.UTF16ToString(workBuf), windows.UTF16ToString(iconBuf), iconIdx
}

func TestProtectedPurgeRootsGuard(t *testing.T) {
	roots := protectedPurgeRoots()
	for _, envName := range []string{"USERPROFILE", "APPDATA", "LOCALAPPDATA", "SystemRoot"} {
		if v := os.Getenv(envName); v != "" && isSafePurgeDir(v, roots) {
			t.Fatalf("protected env dir %s (%q) was allowed for purge", envName, v)
		}
	}
	safeSub := filepath.Join(t.TempDir(), "custom-data")
	if !isSafePurgeDir(safeSub, roots) {
		t.Fatalf("expected dedicated temp subdir %q to be allowed", safeSub)
	}
}
