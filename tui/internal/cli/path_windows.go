//go:build windows

package cli

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"unicode/utf16"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const (
	userEnvSubkey    = `Environment`
	machineEnvSubkey = `SYSTEM\CurrentControlSet\Control\Session Manager\Environment`
	pathValueName    = `Path`
	maxPathChars     = 32767
)

type regLocation struct {
	scope  PathScope
	root   registry.Key
	subkey string
	label  string
}

func locationForScope(scope PathScope) regLocation {
	if scope == ScopeMachine {
		return regLocation{
			scope:  ScopeMachine,
			root:   registry.LOCAL_MACHINE,
			subkey: machineEnvSubkey,
			label:  `HKLM\` + machineEnvSubkey,
		}
	}
	return regLocation{
		scope:  ScopeUser,
		root:   registry.CURRENT_USER,
		subkey: userEnvSubkey,
		label:  `HKCU\` + userEnvSubkey,
	}
}

func currentPathForScope(requested PathScope) (string, PathScope, error) {
	resolved := requested
	if resolved == "" || resolved == ScopeAuto {
		resolved = ScopeUser
	}
	val, _, found, err := readRegPath(locationForScope(resolved))
	if err != nil {
		return "", resolved, err
	}
	if !found {
		return "", resolved, nil
	}
	return val, resolved, nil
}

func installPathForScope(dir string, requested PathScope) (PathOutcome, error) {
	resolved := resolveInstallScope(dir, requested)
	loc := locationForScope(resolved)

	existing, kind, found, err := readRegPath(loc)
	if err != nil {
		return PathOutcome{}, err
	}
	if !found {
		existing = ""
		kind = registry.EXPAND_SZ
	}

	updated, changed := MergePath(existing, dir)
	if !changed {
		return PathOutcome{Changed: false, Path: existing, Scope: resolved}, nil
	}
	if err := writeRegPath(loc, updated, kind); err != nil {
		return PathOutcome{}, err
	}
	broadcastEnvironmentChange()
	return PathOutcome{Changed: true, Path: updated, Scope: resolved}, nil
}

func uninstallPathForScope(dir string, requested PathScope) (PathOutcome, error) {
	scopes := resolveUninstallScopes(dir, requested)
	var lastOutcome PathOutcome
	anyChanged := false

	for _, s := range scopes {
		loc := locationForScope(s)
		existing, kind, found, err := readRegPath(loc)
		if err != nil {
			return PathOutcome{}, err
		}
		if !found {
			lastOutcome = PathOutcome{Changed: anyChanged, Path: "", Scope: s}
			continue
		}
		updated, changed := RemovePath(existing, dir)
		if !changed {
			lastOutcome = PathOutcome{Changed: anyChanged, Path: existing, Scope: s}
			continue
		}
		if err := writeRegPath(loc, updated, kind); err != nil {
			return PathOutcome{}, err
		}
		anyChanged = true
		lastOutcome = PathOutcome{Changed: true, Path: updated, Scope: s}
	}

	if anyChanged {
		broadcastEnvironmentChange()
	}
	return lastOutcome, nil
}

func resolveInstallScope(dir string, requested PathScope) PathScope {
	if requested == ScopeUser || requested == ScopeMachine {
		return requested
	}
	if isMachineProgramDir(dir) && canWriteRegScope(ScopeMachine) {
		return ScopeMachine
	}
	return ScopeUser
}

func resolveUninstallScopes(dir string, requested PathScope) []PathScope {
	if requested == ScopeUser || requested == ScopeMachine {
		return []PathScope{requested}
	}
	var scopes []PathScope
	if existing, _, found, err := readRegPath(locationForScope(ScopeMachine)); err == nil && found {
		if _, match := RemovePath(existing, dir); match {
			scopes = append(scopes, ScopeMachine)
		}
	}
	if existing, _, found, err := readRegPath(locationForScope(ScopeUser)); err == nil && found {
		if _, match := RemovePath(existing, dir); match {
			scopes = append(scopes, ScopeUser)
		}
	}
	if len(scopes) == 0 {
		if isMachineProgramDir(dir) && canWriteRegScope(ScopeMachine) {
			return []PathScope{ScopeMachine}
		}
		return []PathScope{ScopeUser}
	}
	return scopes
}

func isMachineProgramDir(dir string) bool {
	normDir := normalizePathSegment(filepath.Clean(dir))
	if normDir == "" {
		return false
	}
	for _, envName := range []string{"ProgramFiles", "ProgramW6432", "ProgramFiles(x86)"} {
		base := normalizePathSegment(os.Getenv(envName))
		if base == "" {
			continue
		}
		if normDir == base || strings.HasPrefix(normDir, base+`\`) || strings.HasPrefix(normDir, base+"/") {
			return true
		}
	}
	return false
}

func canWriteRegScope(scope PathScope) bool {
	loc := locationForScope(scope)
	k, err := registry.OpenKey(loc.root, loc.subkey, registry.QUERY_VALUE|registry.SET_VALUE)
	if err != nil {
		return false
	}
	_ = k.Close()
	return true
}

func readRegPath(loc regLocation) (string, uint32, bool, error) {
	k, err := registry.OpenKey(loc.root, loc.subkey, registry.QUERY_VALUE)
	if errors.Is(err, registry.ErrNotExist) {
		return "", registry.EXPAND_SZ, false, nil
	}
	if err != nil {
		return "", 0, false, fmt.Errorf("无法打开 %s：%w", loc.label, err)
	}
	defer k.Close()

	val, valType, err := k.GetStringValue(pathValueName)
	if errors.Is(err, registry.ErrNotExist) {
		return "", registry.EXPAND_SZ, false, nil
	}
	if err != nil {
		return "", 0, false, fmt.Errorf("无法读取 %s\\%s：%w", loc.label, pathValueName, err)
	}
	return val, valType, true, nil
}

func writeRegPath(loc regLocation, value string, kind uint32) error {
	if len(utf16.Encode([]rune(value))) > maxPathChars {
		return fmt.Errorf("PATH 超过 %d 个 UTF-16 字符，已放弃写入以免截断", maxPathChars)
	}
	k, _, err := registry.CreateKey(
		loc.root,
		loc.subkey,
		registry.QUERY_VALUE|registry.SET_VALUE|registry.CREATE_SUB_KEY,
	)
	if err != nil {
		return fmt.Errorf("无法写入 %s：%w", loc.label, err)
	}
	defer k.Close()

	if kind == registry.SZ {
		if err := k.SetStringValue(pathValueName, value); err != nil {
			return fmt.Errorf("无法保存 %s\\%s：%w", loc.label, pathValueName, err)
		}
		return nil
	}
	if err := k.SetExpandStringValue(pathValueName, value); err != nil {
		return fmt.Errorf("无法保存 %s\\%s：%w", loc.label, pathValueName, err)
	}
	return nil
}

var (
	user32DLL           = windows.NewLazySystemDLL("user32.dll")
	sendMessageTimeoutW = user32DLL.NewProc("SendMessageTimeoutW")
)

func broadcastEnvironmentChange() {
	const (
		hwndBroadcast   uintptr = 0xffff
		wmSettingChange uintptr = 0x001A
		smtoAbortIfHung uintptr = 0x0002
		timeoutMillis   uintptr = 3000
	)
	envPtr, err := windows.UTF16PtrFromString("Environment")
	if err != nil {
		return
	}
	var result uintptr
	_, _, _ = sendMessageTimeoutW.Call(
		hwndBroadcast,
		wmSettingChange,
		0,
		uintptr(unsafe.Pointer(envPtr)),
		smtoAbortIfHung,
		timeoutMillis,
		uintptr(unsafe.Pointer(&result)),
	)
}
