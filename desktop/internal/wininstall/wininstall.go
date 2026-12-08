//go:build windows

// Package wininstall 集中封装 Windows 安装器与卸载器共用的注册表、快捷方式、
// PATH 与进程处理逻辑，保证 BetterHRBUST 的安装与卸载行为一致。
package wininstall

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const (
	// AppName 是显示名称、快捷方式与安装目录名。
	AppName = "BetterHRBUST"
	// AppID 是卸载注册表项与自启动项使用的稳定标识。
	AppID = "edu.hrbust.betterhrbust"
	// Publisher 写入卸载信息。
	Publisher = "Glassous"

	uninstallKey       = `Software\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
	uninstallKeyWow    = `Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\` + AppID
	legacyKey          = `Software\Microsoft\Windows\CurrentVersion\Uninstall\` + AppName
	legacyKeyWow       = `Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\` + AppName
	runKey             = `Software\Microsoft\Windows\CurrentVersion\Run`
	startupApprovedKey = `Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run`
)

// Scope 是安装范围：当前用户或全部用户。
type Scope string

const (
	// ScopeUser 安装到 %LOCALAPPDATA%\Programs，并写入 HKCU。
	ScopeUser Scope = "user"
	// ScopeAll 安装到 %ProgramFiles%，并写入 HKLM。
	ScopeAll Scope = "all"
)

// Normalize 将任意输入归一到合法的安装范围。
func (s Scope) Normalize() Scope {
	if s == ScopeAll {
		return ScopeAll
	}
	return ScopeUser
}

// PathScope 返回 CLI/TUI 的 path 子命令使用的 --scope 值。
func (s Scope) PathScope() string {
	if s.Normalize() == ScopeAll {
		return "machine"
	}
	return "user"
}

func (s Scope) root() registry.Key {
	if s.Normalize() == ScopeAll {
		return registry.LOCAL_MACHINE
	}
	return registry.CURRENT_USER
}

// Install 描述一次已注册的安装。
type Install struct {
	Scope       Scope
	Dir         string
	Version     string
	Uninstaller string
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
	}
}

// ExistingInstall 返回当前已注册的 BetterHRBUST 安装，优先系统级安装。
func ExistingInstall() *Install {
	if i := readInstall(registry.LOCAL_MACHINE, ScopeAll, uninstallKey); i != nil {
		return i
	}
	return readInstall(registry.CURRENT_USER, ScopeUser, uninstallKey)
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

// WriteUninstallEntry 写入「应用和功能」中的卸载信息。
func WriteUninstallEntry(scope Scope, dir, version string) error {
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
	return nil
}

// RemoveUninstallEntry 删除两种范围的卸载注册表项。
// RemoveUninstallEntry 清理所有安装范围下的卸载注册表项与自定义协议注册。
func RemoveUninstallEntry() {
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		for _, key := range []string{uninstallKey, uninstallKeyWow} {
			_ = registry.DeleteKey(root, key)
		}
	}
	UnregisterURLProtocol()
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

// UnregisterURLProtocol 清理 betterhrbust:// 自定义 URL Scheme 注册。
func UnregisterURLProtocol() {
	for _, root := range []registry.Key{registry.LOCAL_MACHINE, registry.CURRENT_USER} {
		_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell\open\command`)
		_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell\open`)
		_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\shell`)
		_ = registry.DeleteKey(root, `Software\Classes\betterhrbust\DefaultIcon`)
		_ = registry.DeleteKey(root, `Software\Classes\betterhrbust`)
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

func psQuote(s string) string {
	return "'" + strings.ReplaceAll(s, "'", "''") + "'"
}

// CreateShortcuts 创建开始菜单快捷方式，并按需创建桌面快捷方式。
func CreateShortcuts(scope Scope, dir string, desktop bool) error {
	target := filepath.Join(dir, AppName+".exe")
	var lines []string
	lines = append(lines, "$ErrorActionPreference = 'Stop'")
	lines = append(lines, "$ws = New-Object -ComObject WScript.Shell")
	lines = append(lines, "function New-Shortcut([string]$path, [string]$target) {")
	lines = append(lines, "  $link = $ws.CreateShortcut($path)")
	lines = append(lines, "  $link.TargetPath = $target")
	lines = append(lines, "  $link.WorkingDirectory = Split-Path -Parent $target")
	lines = append(lines, "  $link.IconLocation = $target + ',0'")
	lines = append(lines, "  $link.Save()")
	lines = append(lines, "}")

	startPath := filepath.Join(startMenuDir(scope), AppName+".lnk")
	lines = append(lines, "New-Item -ItemType Directory -Force -Path "+psQuote(filepath.Dir(startPath))+" | Out-Null")
	lines = append(lines, "New-Shortcut "+psQuote(startPath)+" "+psQuote(target))
	if desktop {
		desktopPath := filepath.Join(desktopDir(scope), AppName+".lnk")
		lines = append(lines, "New-Shortcut "+psQuote(desktopPath)+" "+psQuote(target))
	}
	return runPowerShell(lines)
}

func runPowerShell(lines []string) error {
	script := strings.Join(lines, "\r\n") + "\r\n"
	f, err := os.CreateTemp("", "betterhrbust-*.ps1")
	if err != nil {
		return err
	}
	path := f.Name()
	defer os.Remove(path)
	// Windows PowerShell 5.1 需要 BOM 才能正确读取含中文的 UTF-8 脚本。
	if _, err := f.WriteString("\ufeff" + script); err != nil {
		f.Close()
		return err
	}
	if err := f.Close(); err != nil {
		return err
	}

	cmd := exec.Command("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", path)
	hideWindow(cmd)
	out, err := cmd.CombinedOutput()
	if err != nil {
		msg := strings.TrimSpace(string(out))
		if msg == "" {
			msg = err.Error()
		}
		return fmt.Errorf("创建快捷方式失败：%s", msg)
	}
	return nil
}

// RemoveShortcuts 删除用户与公共位置中的快捷方式（尽力而为）。
func RemoveShortcuts() {
	for _, path := range []string{
		filepath.Join(startMenuDir(ScopeUser), AppName+".lnk"),
		filepath.Join(startMenuDir(ScopeAll), AppName+".lnk"),
		filepath.Join(desktopDir(ScopeUser), AppName+".lnk"),
		filepath.Join(desktopDir(ScopeAll), AppName+".lnk"),
	} {
		_ = os.Remove(path)
	}
}

// KillRunning 结束可能占用安装目录的程序与终端工具。
//
// 这里刻意不使用 taskkill 的 /T：卸载程序可能由桌面应用从设置页启动，
// 因而成为 BetterHRBUST.exe 的子进程；/T 会连同整棵进程树一起结束，
// 导致卸载程序在「关闭正在运行的程序」步骤后被杀掉。
func KillRunning() {
	for _, name := range []string{AppName + ".exe", AppName + "CLI.exe", AppName + "TUI.exe"} {
		cmd := exec.Command("taskkill.exe", "/IM", name, "/F")
		hideWindow(cmd)
		_ = cmd.Run()
	}
	time.Sleep(300 * time.Millisecond)
}

// InstallPath 调用 CLI/TUI 的 path 子命令登记 PATH（优先 CLI）。
func InstallPath(scope Scope, dir string) error {
	tool := filepath.Join(dir, AppName+"CLI.exe")
	if _, err := os.Stat(tool); err != nil {
		tool = filepath.Join(dir, AppName+"TUI.exe")
	}
	if _, err := os.Stat(tool); err != nil {
		return nil
	}
	cmd := exec.Command(tool, "path", "--install", "--scope", scope.PathScope(), "--dir", dir)
	hideWindow(cmd)
	out, err := cmd.CombinedOutput()
	if err != nil {
		return fmt.Errorf("写入 PATH 失败：%s", strings.TrimSpace(string(out)))
	}
	return nil
}

// RemovePath 调用 CLI/TUI 的 path 子命令移除 PATH 登记。
func RemovePath(scope Scope, dir string) {
	tool := filepath.Join(dir, AppName+"CLI.exe")
	if _, err := os.Stat(tool); err != nil {
		tool = filepath.Join(dir, AppName+"TUI.exe")
	}
	if _, err := os.Stat(tool); err != nil {
		return
	}
	cmd := exec.Command(tool, "path", "--uninstall", "--scope", scope.PathScope(), "--dir", dir)
	hideWindow(cmd)
	_ = cmd.Run()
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

// RemoveAllExceptRunning 删除安装目录内容，保留正在运行的卸载器本身；
// 调用方在退出前再调用 ScheduleRemoveDir 删除目录。
func RemoveAllExceptRunning(dir string) {
	entries, err := os.ReadDir(dir)
	if err != nil {
		return
	}
	for _, entry := range entries {
		if strings.EqualFold(entry.Name(), "Uninstall.exe") {
			continue
		}
		_ = os.RemoveAll(filepath.Join(dir, entry.Name()))
	}
}

// ScheduleRemoveDir 在卸载器退出后删除整个安装目录。
func ScheduleRemoveDir(dir string) {
	cmd := exec.Command("cmd.exe", "/C", fmt.Sprintf(`ping -n 3 127.0.0.1 >nul & rmdir /s /q "%s"`, dir))
	hideWindow(cmd)
	_ = cmd.Start()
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
		dirs = append(dirs, custom)
	}
	if config := strings.TrimSpace(os.Getenv("BETTERHRBUST_TUI_CONFIG")); config != "" {
		_ = os.Remove(config)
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
		5000,
		uintptr(unsafe.Pointer(&result)),
	)
}
