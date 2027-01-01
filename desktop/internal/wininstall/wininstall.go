//go:build windows

// Package wininstall 集中封装 Windows 安装器与卸载器共用的注册表、快捷方式、
// PATH 与进程处理逻辑，保证 BetterHRBUST 的安装与卸载行为一致。
package wininstall

import (
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"syscall"
	"time"
	"unicode/utf16"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const (
	// AppID 是卸载注册表项与自启动项使用的稳定标识。
	AppID = "edu.hrbust.betterhrbust"
	// Publisher 写入卸载信息。
	Publisher = "Glassous"

	uninstallKey         = `Software\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
	uninstallKeyWow      = `Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
	legacyKey            = `Software\Microsoft\Windows\CurrentVersion\Uninstall\` + AppName
	legacyKeyWow         = `Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\` + AppName
	runKey               = `Software\Microsoft\Windows\CurrentVersion\Run`
	startupApprovedKey   = `Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run`
	userEnvSubkey        = `Environment`
	machineEnvSubkey     = `SYSTEM\CurrentControlSet\Control\Session Manager\Environment`
	pathValueName        = `Path`
	maxPathChars         = 32767
	regInstalledFiles    = "InstalledFiles"
	regInstalledLinks    = "InstalledShortcuts"
	regInstalledPathMode = "InstalledPathScope"
)

func (s Scope) root() registry.Key {
	if s.Normalize() == ScopeAll {
		return registry.LOCAL_MACHINE
	}
	return registry.CURRENT_USER
}

// Install 描述一次已注册的安装及其卸载清单。
type Install struct {
	Scope       Scope
	Dir         string
	Version     string
	Uninstaller string
	Manifest    InstallManifest
}

// DefaultDir 返回某一安装范围的默认目录。
func DefaultDir(scope Scope) string {
	if scope.Normalize() == ScopeAll {
		if dir, err := windows.KnownFolderPath(windows.FOLDERID_ProgramFiles, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
			return filepath.Join(dir, AppName)
		}
		return filepath.Join(os.Getenv("ProgramFiles"), AppName)
	}
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_LocalAppData, windows.KF_FLAG_DEFAULT); err == nil && dir != "" {
		return filepath.Join(dir, "Programs", AppName)
	}
	return filepath.Join(os.Getenv("LOCALAPPDATA"), "Programs", AppName)
}

func readString(root registry.Key, keyPath, name string) string {
	k, err := registry.OpenKey(root, keyPath, registry.QUERY_VALUE)
	if err != nil {
		return ""
	}
	defer k.Close()
	v, _, err := k.GetStringValue(name)
	if err != nil {
		return ""
	}
	return strings.TrimSpace(v)
}

// exeFromCommand 从「"C:\path\uninstall.exe" /S」中取出可执行文件路径。
func exeFromCommand(cmd string) string {
	cmd = strings.TrimSpace(cmd)
	if cmd == "" {
		return ""
	}
	if cmd[0] == '"' {
		if end := strings.IndexByte(cmd[1:], '"'); end >= 0 {
			return cmd[1 : end+1]
		}
		return strings.Trim(cmd, `"`)
	}
	if i := strings.IndexAny(cmd, " "); i >= 0 {
		return cmd[:i]
	}
	return cmd
}

func readStrings(root registry.Key, keyPath, name string) ([]string, bool) {
	k, err := registry.OpenKey(root, keyPath, registry.QUERY_VALUE)
	if err != nil {
		return nil, false
	}
	defer k.Close()
	vals, _, err := k.GetStringsValue(name)
	if err != nil {
		return nil, false
	}
	out := make([]string, 0, len(vals))
	for _, v := range vals {
		if trimmed := strings.TrimSpace(v); trimmed != "" {
			out = append(out, trimmed)
		}
	}
	return out, true
}

func readManifest(root registry.Key, keyPath string) InstallManifest {
	files, hasFiles := readStrings(root, keyPath, regInstalledFiles)
	shortcuts, _ := readStrings(root, keyPath, regInstalledLinks)
	rawScope := strings.TrimSpace(readString(root, keyPath, regInstalledPathMode))
	var pathScope Scope
	switch strings.ToLower(rawScope) {
	case string(ScopeUser):
		pathScope = ScopeUser
	case string(ScopeAll), "machine":
		pathScope = ScopeAll
	}
	return InstallManifest{
		Files:       files,
		Shortcuts:   shortcuts,
		PathScope:   pathScope,
		HasManifest: hasFiles,
	}
}

func readInstall(root registry.Key, scope Scope, keyPath string) *Install {
	location := readString(root, keyPath, "InstallLocation")
	uninstaller := exeFromCommand(readString(root, keyPath, "UninstallString"))
	if location == "" {
		if uninstaller == "" {
			return nil
		}
		location = filepath.Dir(uninstaller)
	}
	if location == "" {
		return nil
	}
	return &Install{
		Scope:       scope,
		Dir:         filepath.Clean(location),
		Version:     readString(root, keyPath, "DisplayVersion"),
		Uninstaller: uninstaller,
		Manifest:    readManifest(root, keyPath),
	}
}

// ExistingInstall 返回当前已注册的 BetterHRBUST 安装，优先系统级安装。
func ExistingInstall() *Install {
	if i := readInstall(registry.LOCAL_MACHINE, ScopeAll, uninstallKey); i != nil {
		return i
	}
	return readInstall(registry.CURRENT_USER, ScopeUser, uninstallKey)
}

// FindInstallForDir 在 HKLM 与 HKCU 中查找 InstallLocation 与 dir 匹配的已注册安装，
// 避免机器上同时存在系统级残留与用户级安装时误判位置不匹配。
func FindInstallForDir(dir string) *Install {
	for _, entry := range []struct {
		root  registry.Key
		scope Scope
	}{
		{registry.LOCAL_MACHINE, ScopeAll},
		{registry.CURRENT_USER, ScopeUser},
	} {
		if i := readInstall(entry.root, entry.scope, uninstallKey); i != nil && SamePath(i.Dir, dir) {
			return i
		}
	}
	return nil
}

// InferScopeForDir 在注册表信息丢失时的兜底场景下，根据目录位置推断安装范围。
func InferScopeForDir(dir string) Scope {
	for _, envName := range []string{"ProgramFiles", "ProgramW6432", "ProgramFiles(x86)"} {
		base := strings.TrimSpace(os.Getenv(envName))
		if base != "" && (SamePath(dir, base) || isAncestorPath(base, dir)) {
			return ScopeAll
		}
	}
	return ScopeUser
}

// DetectLegacy 探测旧版 Tauri 安装（含 32 位注册表视图与默认目录兜底）。
func DetectLegacy() *Install {
	fromRegistry := func(root registry.Key, scope Scope, keyPath string) *Install {
		i := readInstall(root, scope, keyPath)
		if i == nil || i.Uninstaller == "" {
			return nil
		}
		// 注册表残留但卸载器已被删除时，不再视为可迁移的旧版安装。
		if _, err := os.Stat(i.Uninstaller); err != nil {
			return nil
		}
		return i
	}
	if i := fromRegistry(registry.CURRENT_USER, ScopeUser, legacyKey); i != nil {
		return i
	}
	if i := fromRegistry(registry.LOCAL_MACHINE, ScopeAll, legacyKey); i != nil {
		return i
	}
	if i := fromRegistry(registry.LOCAL_MACHINE, ScopeAll, legacyKeyWow); i != nil {
		return i
	}
	fallback := filepath.Join(os.Getenv("LOCALAPPDATA"), AppName)
	uninstaller := filepath.Join(fallback, "uninstall.exe")
	if _, err := os.Stat(uninstaller); err == nil {
		return &Install{Scope: ScopeUser, Dir: fallback, Uninstaller: uninstaller}
	}
	return nil
}

// SamePath 判断两个目录是否为同一位置（忽略大小写与尾部分隔符）。
func SamePath(a, b string) bool {
	if a == "" || b == "" {
		return false
	}
	return strings.EqualFold(filepath.Clean(a), filepath.Clean(b))
}

// WriteUninstallEntry 写入「应用和功能」中的卸载信息与本次安装的定向卸载清单。
func WriteUninstallEntry(scope Scope, dir, version string, manifest InstallManifest) error {
	prev := readManifest(scope.root(), uninstallKey)

	k, _, err := registry.CreateKey(scope.root(), uninstallKey, registry.SET_VALUE|registry.QUERY_VALUE)
	if err != nil {
		return fmt.Errorf("打开卸载注册表项失败：%w", err)
	}
	defer k.Close()

	exe := filepath.Join(dir, AppName+".exe")
	uninstaller := filepath.Join(dir, "Uninstall.exe")
	values := map[string]string{
		"DisplayName":          AppName,
		"DisplayVersion":       version,
		"DisplayIcon":          exe,
		"Publisher":            Publisher,
		"InstallLocation":      dir,
		"InstallScope":         string(scope.Normalize()),
		"UninstallString":      `"` + uninstaller + `"`,
		"QuietUninstallString": `"` + uninstaller + `" /S`,
	}
	for name, v := range values {
		if err := k.SetStringValue(name, v); err != nil {
			return fmt.Errorf("写入 %s 失败：%w", name, err)
		}
	}
	for _, name := range []string{"NoModify", "NoRepair"} {
		if err := k.SetDWordValue(name, 1); err != nil {
			return fmt.Errorf("写入 %s 失败：%w", name, err)
		}
	}

	files := manifest.Files
	if len(files) == 0 {
		files = ManifestFiles(true, true)
	}
	if err := k.SetStringsValue(regInstalledFiles, files); err != nil {
		return fmt.Errorf("写入 %s 失败：%w", regInstalledFiles, err)
	}

	// 升级安装时若之前创建过仍存在的快捷方式（例如旧版勾选过桌面图标），保留进清单以免卸载遗留。
	var stillExistingPrevLinks []string
	for _, oldLink := range prev.Shortcuts {
		if st, err := os.Lstat(oldLink); err == nil && st.Mode().IsRegular() {
			stillExistingPrevLinks = append(stillExistingPrevLinks, oldLink)
		}
	}
	shortcuts := mergeUniquePaths(manifest.Shortcuts, stillExistingPrevLinks)
	if err := k.SetStringsValue(regInstalledLinks, shortcuts); err != nil {
		return fmt.Errorf("写入 %s 失败：%w", regInstalledLinks, err)
	}

	pathScope := manifest.PathScope
	if pathScope == "" && prev.PathScope != "" && dirInScopePath(prev.PathScope, dir) {
		pathScope = prev.PathScope
	}
	if err := k.SetStringValue(regInstalledPathMode, string(pathScope)); err != nil {
		return fmt.Errorf("写入 %s 失败：%w", regInstalledPathMode, err)
	}
	return nil
}

func dirInScopePath(scope Scope, dir string) bool {
	root, subkey, label := pathRegLocation(scope)
	existing, _, found, err := readRegPath(root, subkey, label)
	if err != nil || !found {
		return false
	}
	_, matched := removePath(existing, dir)
	return matched
}

// RemoveUninstallEntry 清理所有安装范围下的卸载注册表项与自定义协议注册。
func RemoveUninstallEntry() {
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		for _, key := range []string{uninstallKey, uninstallKeyWow} {
			_ = registry.DeleteKey(root, key)
		}
	}
	UnregisterURLProtocol()
}

// RemoveUninstallEntryForDir 仅清理与 dir 匹配（或当前作用域对应）的卸载注册表项与协议注册，
// 避免卸载用户级安装时误删另一套独立存在的系统级安装记录。
func RemoveUninstallEntryForDir(scope Scope, dir string) {
	targetRoot := scope.root()
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		for _, key := range []string{uninstallKey, uninstallKeyWow} {
			loc := readString(root, key, "InstallLocation")
			if loc == "" || SamePath(loc, dir) {
				_ = registry.DeleteKey(root, key)
			}
		}
	}
	unregisterURLProtocolForRoot(targetRoot)
	if ExistingInstall() == nil {
		UnregisterURLProtocol()
	}
}

// RegisterURLProtocol 注册 betterhrbust:// 自定义 URL Scheme。
func RegisterURLProtocol(scope Scope, exePath string) error {
	exePath = strings.TrimSpace(exePath)
	if exePath == "" {
		return fmt.Errorf("可执行文件路径为空")
	}
	root := scope.root()
	baseKey, _, err := registry.CreateKey(root, `Software\Classes\betterhrbust`, registry.SET_VALUE|registry.QUERY_VALUE)
	if err != nil {
		return err
	}
	_ = baseKey.SetStringValue("", "URL:BetterHRBUST Protocol")
	_ = baseKey.SetStringValue("URL Protocol", "")
	baseKey.Close()

	iconKey, _, err := registry.CreateKey(root, `Software\Classes\betterhrbust\DefaultIcon`, registry.SET_VALUE)
	if err == nil {
		_ = iconKey.SetStringValue("", fmt.Sprintf(`"%s",0`, exePath))
		iconKey.Close()
	}

	cmdKey, _, err := registry.CreateKey(root, `Software\Classes\betterhrbust\shell\open\command`, registry.SET_VALUE)
	if err != nil {
		return err
	}
	defer cmdKey.Close()
	return cmdKey.SetStringValue("", fmt.Sprintf(`"%s" "%%1"`, exePath))
}

func unregisterURLProtocolForRoot(root registry.Key) {
	_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell\open\command`)
	_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell\open`)
	_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell`)
	_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\DefaultIcon`)
	_ = registry.DeleteKey(root, `Software\Classes\betterhrbust`)
}

// UnregisterURLProtocol 清理 betterhrbust:// 自定义 URL Scheme 注册。
func UnregisterURLProtocol() {
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		unregisterURLProtocolForRoot(root)
	}
}

// RemoveStartupEntries 清理旧版本可能写入的开机自启动项。
func RemoveStartupEntries() {
	for _, keyPath := range []string{runKey, startupApprovedKey} {
		k, err := registry.OpenKey(registry.CURRENT_USER, keyPath, registry.SET_VALUE)
		if err != nil {
			continue
		}
		_ = k.DeleteValue(AppID)
		_ = k.DeleteValue(AppName)
		k.Close()
	}
}

func startMenuDir(scope Scope) string {
	if scope.Normalize() == ScopeAll {
		if dir, err := windows.KnownFolderPath(windows.FOLDERID_CommonPrograms, windows.KF_FLAG_DEFAULT); err == nil {
			return dir
		}
		return filepath.Join(os.Getenv("ProgramData"), `Microsoft\Windows\Start Menu\Programs`)
	}
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_Programs, windows.KF_FLAG_DEFAULT); err == nil {
		return dir
	}
	return filepath.Join(os.Getenv("APPDATA"), `Microsoft\Windows\Start Menu\Programs`)
}

func desktopDir(scope Scope) string {
	if scope.Normalize() == ScopeAll {
		if dir, err := windows.KnownFolderPath(windows.FOLDERID_PublicDesktop, windows.KF_FLAG_DEFAULT); err == nil {
			return dir
		}
		return filepath.Join(os.Getenv("PUBLIC"), "Desktop")
	}
	if dir, err := windows.KnownFolderPath(windows.FOLDERID_Desktop, windows.KF_FLAG_DEFAULT); err == nil {
		return dir
	}
	return filepath.Join(os.Getenv("USERPROFILE"), "Desktop")
}

func hideWindow(cmd *exec.Cmd) {
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true, CreationFlags: windows.CREATE_NO_WINDOW}
}

// RemoveShortcuts 删除用户与公共位置中的标准快捷方式（兼容无清单旧版安装）。
func RemoveShortcuts() {
	for _, path := range []string{
		filepath.Join(startMenuDir(ScopeUser), AppName+".lnk"),
		filepath.Join(startMenuDir(ScopeAll), AppName+".lnk"),
		filepath.Join(desktopDir(ScopeUser), AppName+".lnk"),
		filepath.Join(desktopDir(ScopeAll), AppName+".lnk"),
	} {
		removeShortcutFile(path)
	}
}

// RemoveRegisteredShortcuts 按注册清单定向删除 .lnk 快捷方式；旧版无清单安装时回退至默认位置。
func RemoveRegisteredShortcuts(manifest InstallManifest) {
	if !manifest.HasManifest {
		RemoveShortcuts()
		return
	}
	for _, path := range manifest.Shortcuts {
		removeShortcutFile(path)
	}
}

// KillRunning 使用 Win32 进程快照直接结束可能占用安装目录的程序与终端工具，
// 避免串行启动多个 taskkill.exe 与无条件休眠。
//
// 这里只终止目标 PID 本身而不结束子进程树：卸载程序可能由桌面应用从设置页启动，
// 因而成为 BetterHRBUST.exe 的子进程，绝不能连带终止自身。
func KillRunning() {
	snap, err := windows.CreateToolhelp32Snapshot(windows.TH32CS_SNAPPROCESS, 0)
	if err != nil {
		return
	}
	defer windows.CloseHandle(snap)

	var pe windows.ProcessEntry32
	pe.Size = uint32(unsafe.Sizeof(pe))
	selfPID := uint32(os.Getpid())

	var handles []windows.Handle
	for err = windows.Process32First(snap, &pe); err == nil; err = windows.Process32Next(snap, &pe) {
		if pe.ProcessID == selfPID {
			continue
		}
		if !isManagedProcessName(windows.UTF16ToString(pe.ExeFile[:])) {
			continue
		}
		h, err := windows.OpenProcess(windows.PROCESS_TERMINATE|windows.SYNCHRONIZE, false, pe.ProcessID)
		if err != nil {
			continue
		}
		_ = windows.TerminateProcess(h, 1)
		handles = append(handles, h)
	}
	for _, h := range handles {
		_, _ = windows.WaitForSingleObject(h, 3000)
		_ = windows.CloseHandle(h)
	}
}

func pathRegLocation(scope Scope) (registry.Key, string, string) {
	if scope.Normalize() == ScopeAll {
		return registry.LOCAL_MACHINE, machineEnvSubkey, `HKLM\` + machineEnvSubkey
	}
	return registry.CURRENT_USER, userEnvSubkey, `HKCU\` + userEnvSubkey
}

func readRegPath(root registry.Key, subkey, label string) (string, uint32, bool, error) {
	k, err := registry.OpenKey(root, subkey, registry.QUERY_VALUE)
	if errors.Is(err, registry.ErrNotExist) {
		return "", registry.EXPAND_SZ, false, nil
	}
	if err != nil {
		return "", 0, false, fmt.Errorf("无法打开 %s：%w", label, err)
	}
	defer k.Close()

	val, kind, err := k.GetStringValue(pathValueName)
	if errors.Is(err, registry.ErrNotExist) {
		return "", registry.EXPAND_SZ, false, nil
	}
	if err != nil {
		return "", 0, false, fmt.Errorf("无法读取 %s\\%s：%w", label, pathValueName, err)
	}
	return val, kind, true, nil
}

func writeRegPath(root registry.Key, subkey, label, value string, kind uint32) error {
	if len(utf16.Encode([]rune(value))) > maxPathChars {
		return fmt.Errorf("PATH 超过 %d 个 UTF-16 字符，已放弃写入以免截断", maxPathChars)
	}
	k, _, err := registry.CreateKey(
		root,
		subkey,
		registry.QUERY_VALUE|registry.SET_VALUE|registry.CREATE_SUB_KEY,
	)
	if err != nil {
		return fmt.Errorf("无法写入 %s：%w", label, err)
	}
	defer k.Close()

	if kind == registry.SZ {
		if err := k.SetStringValue(pathValueName, value); err != nil {
			return fmt.Errorf("无法保存 %s\\%s：%w", label, pathValueName, err)
		}
		return nil
	}
	if err := k.SetExpandStringValue(pathValueName, value); err != nil {
		return fmt.Errorf("无法保存 %s\\%s：%w", label, pathValueName, err)
	}
	return nil
}

// InstallPath 直接在当前进程内更新注册表 PATH 并广播变更，
// 避免安装刚结束就拉起未签名的 BetterHRBUSTCLI.exe 触发杀软首次扫描阻塞。
func InstallPath(scope Scope, dir string) error {
	hasCLI := false
	for _, name := range []string{AppName + "CLI.exe", AppName + "TUI.exe"} {
		if _, err := os.Stat(filepath.Join(dir, name)); err == nil {
			hasCLI = true
			break
		}
	}
	if !hasCLI {
		return nil
	}

	root, subkey, label := pathRegLocation(scope)
	existing, kind, found, err := readRegPath(root, subkey, label)
	if err != nil {
		return fmt.Errorf("写入 PATH 失败：%w", err)
	}
	if !found {
		existing = ""
		kind = registry.EXPAND_SZ
	}
	updated, changed := mergePath(existing, dir)
	if !changed {
		return nil
	}
	if err := writeRegPath(root, subkey, label, updated, kind); err != nil {
		return fmt.Errorf("写入 PATH 失败：%w", err)
	}
	broadcastEnvironmentChange()
	return nil
}

// RemovePath 直接在当前进程内从对应作用域的注册表 PATH 移除安装目录。
func RemovePath(scope Scope, dir string) {
	root, subkey, label := pathRegLocation(scope)
	existing, kind, found, err := readRegPath(root, subkey, label)
	if err != nil || !found {
		return
	}
	updated, changed := removePath(existing, dir)
	if !changed {
		return
	}
	if err := writeRegPath(root, subkey, label, updated, kind); err == nil {
		broadcastEnvironmentChange()
	}
}

// LaunchProgram 使用系统默认方式启动一个可执行程序。
func LaunchProgram(path string) error {
	file, err := windows.UTF16PtrFromString(path)
	if err != nil {
		return err
	}
	verb, _ := windows.UTF16PtrFromString("open")
	work, _ := windows.UTF16PtrFromString(filepath.Dir(path))
	return windows.ShellExecute(0, verb, file, nil, work, windows.SW_SHOWNORMAL)
}

// LaunchApp 启动已安装的桌面应用。
func LaunchApp(dir string) error {
	return LaunchProgram(filepath.Join(dir, AppName+".exe"))
}

// UninstallLegacy 静默卸载旧版 Tauri 安装，并清理残留目录。
func UninstallLegacy(legacy *Install) error {
	if legacy == nil || legacy.Uninstaller == "" {
		return nil
	}
	if _, err := os.Stat(legacy.Uninstaller); err != nil {
		return nil
	}
	cmd := exec.Command(legacy.Uninstaller, "/S", "_?="+legacy.Dir)
	hideWindow(cmd)
	_ = cmd.Run()
	time.Sleep(500 * time.Millisecond)
	_ = os.Remove(legacy.Uninstaller)
	if legacy.Dir != "" {
		_ = os.Remove(legacy.Dir)
	}
	return nil
}

var (
	user32              = syscall.NewLazyDLL("user32.dll")
	procMessageBoxW     = user32.NewProc("MessageBoxW")
	procSendMessageTime = user32.NewProc("SendMessageTimeoutW")
)

// MessageBoxError 显示一个系统级错误对话框。
func MessageBoxError(text, caption string) {
	t, _ := syscall.UTF16PtrFromString(text)
	c, _ := syscall.UTF16PtrFromString(caption)
	// MB_OK | MB_ICONERROR
	_, _, _ = procMessageBoxW.Call(0, uintptr(unsafe.Pointer(t)), uintptr(unsafe.Pointer(c)), 0x00000010)
}

// IsElevated 报告当前进程是否已获得管理员权限。
func IsElevated() bool {
	return windows.GetCurrentProcessToken().IsElevated()
}

// RelaunchElevated 以管理员权限重新启动自身（UAC）。
func RelaunchElevated() error {
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	file, err := windows.UTF16PtrFromString(exe)
	if err != nil {
		return err
	}
	var params *uint16
	if len(os.Args) > 1 {
		escaped := make([]string, 0, len(os.Args)-1)
		for _, arg := range os.Args[1:] {
			escaped = append(escaped, syscall.EscapeArg(arg))
		}
		if params, err = windows.UTF16PtrFromString(strings.Join(escaped, " ")); err != nil {
			return err
		}
	}
	verb, _ := windows.UTF16PtrFromString("runas")
	work, _ := windows.UTF16PtrFromString(filepath.Dir(exe))
	return windows.ShellExecute(0, verb, file, params, work, windows.SW_SHOWNORMAL)
}

// ScheduleRemoveDir 等待当前进程退出，仅定向删除 Uninstall.exe 并在目录为空时移除空目录。
// 路径经环境变量传递，避免将用户指定的目录拼进脚本；带短重试以应对杀软释放句柄延迟。
func ScheduleRemoveDir(dir string) {
	script := fmt.Sprintf(`Wait-Process -Id %d -ErrorAction SilentlyContinue
$d = $env:BETTERHRBUST_REMOVE_DIR
$u = [IO.Path]::Combine($d, 'Uninstall.exe')
for ($i = 0; $i -lt 10 -and [IO.File]::Exists($u); $i++) {
  try { [IO.File]::Delete($u); break } catch { Start-Sleep -Milliseconds 150 }
}
try { [IO.Directory]::Delete($d, $false) } catch {}`, os.Getpid())
	cmd := exec.Command("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)
	cmd.Dir = filepath.Dir(dir)
	cmd.Env = append(os.Environ(), "BETTERHRBUST_REMOVE_DIR="+dir)
	hideWindow(cmd)
	_ = cmd.Start()
}

func protectedPurgeRoots() []string {
	var roots []string
	for _, envName := range []string{
		"USERPROFILE", "HOME", "APPDATA", "LOCALAPPDATA",
		"ProgramFiles", "ProgramW6432", "ProgramFiles(x86)", "ProgramData",
		"SystemRoot", "WINDIR", "PUBLIC", "TEMP", "TMP",
	} {
		if v := strings.TrimSpace(os.Getenv(envName)); v != "" {
			roots = append(roots, v)
		}
	}
	for _, folderID := range []*windows.KNOWNFOLDERID{
		windows.FOLDERID_Desktop,
		windows.FOLDERID_PublicDesktop,
		windows.FOLDERID_Documents,
		windows.FOLDERID_Downloads,
		windows.FOLDERID_Profile,
		windows.FOLDERID_RoamingAppData,
		windows.FOLDERID_LocalAppData,
		windows.FOLDERID_ProgramFiles,
	} {
		if p, err := windows.KnownFolderPath(folderID, windows.KF_FLAG_DEFAULT); err == nil && strings.TrimSpace(p) != "" {
			roots = append(roots, p)
		}
	}
	return roots
}

// PurgeUserData 删除桌面端与终端界面的本地数据、配置，并移除应用相关环境变量。
// 该操作不可撤销，仅由用户在卸载器里显式选择「清空数据」时调用。
func PurgeUserData() {
	appData := strings.TrimSpace(os.Getenv("APPDATA"))
	localAppData := strings.TrimSpace(os.Getenv("LOCALAPPDATA"))

	var dirs []string
	if appData != "" {
		dirs = append(dirs,
			filepath.Join(appData, "edu.hrbust.betterhrbust"),
			filepath.Join(appData, "betterhrbust-tui"),
			// 旧版 Tauri 客户端可能遗留的数据目录。
			filepath.Join(appData, "com.glassous.betterhrbust"),
		)
	}
	if localAppData != "" {
		dirs = append(dirs, filepath.Join(localAppData, "edu.hrbust.betterhrbust"))
	}
	if custom := strings.TrimSpace(os.Getenv("BETTERHRBUST_DATA_DIR")); custom != "" {
		if isSafePurgeDir(custom, protectedPurgeRoots()) {
			if st, err := os.Lstat(custom); err == nil && st.IsDir() {
				dirs = append(dirs, custom)
			}
		}
	}
	if config := strings.TrimSpace(os.Getenv("BETTERHRBUST_TUI_CONFIG")); config != "" {
		if st, err := os.Lstat(config); err == nil && st.Mode().IsRegular() {
			_ = os.Remove(config)
		}
	}
	for _, dir := range dirs {
		_ = os.RemoveAll(dir)
	}

	for _, entry := range []struct {
		root registry.Key
		path string
	}{
		{registry.CURRENT_USER, `Environment`},
		{registry.LOCAL_MACHINE, `SYSTEM\CurrentControlSet\Control\Session Manager\Environment`},
	} {
		key, err := registry.OpenKey(entry.root, entry.path, registry.SET_VALUE)
		if err != nil {
			continue
		}
		for _, name := range []string{
			"BETTERHRBUST_DATA_DIR",
			"BETTERHRBUST_TUI_CONFIG",
			"BETTERHRBUST_LLM_KEY",
		} {
			_ = key.DeleteValue(name)
		}
		key.Close()
	}
	broadcastEnvironmentChange()
}

// broadcastEnvironmentChange 通知资源管理器环境变量已更新，新开的终端会读取新值。
func broadcastEnvironmentChange() {
	value, err := syscall.UTF16PtrFromString("Environment")
	if err != nil {
		return
	}
	const (
		hwndBroadcast   = 0xffff
		wmSettingChange = 0x001A
		smtoAbortIfHung = 0x0002
	)
	var result uintptr
	_, _, _ = procSendMessageTime.Call(
		hwndBroadcast,
		wmSettingChange,
		0,
		uintptr(unsafe.Pointer(value)),
		smtoAbortIfHung,
		1500,
		uintptr(unsafe.Pointer(&result)),
	)
	runtime.KeepAlive(value)
}
