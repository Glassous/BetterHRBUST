//go:build !windows

package app

// UninstallAvailable 报告当前运行环境是否提供卸载入口。
func (s *State) UninstallAvailable() bool {
	return false
}

// LaunchUninstaller 在非 Windows 平台不提供应用内卸载入口。
func (s *State) LaunchUninstaller() error {
	return nil
}
