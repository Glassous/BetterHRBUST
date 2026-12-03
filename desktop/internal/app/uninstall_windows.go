//go:build windows

package app

import (
	"errors"
	"os"
	"path/filepath"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

// UninstallerPath 返回安装目录中的图形卸载程序；便携版或开发运行时为空。
func (s *State) UninstallerPath() string {
	exe, err := os.Executable()
	if err != nil {
		return ""
	}
	path := filepath.Join(filepath.Dir(exe), "Uninstall.exe")
	if info, err := os.Stat(path); err != nil || info.IsDir() {
		return ""
	}
	return path
}

// UninstallAvailable 报告当前运行环境是否提供卸载入口。
func (s *State) UninstallAvailable() bool {
	return s.UninstallerPath() != ""
}

// LaunchUninstaller 启动图形卸载程序（由卸载程序自行请求管理员权限）。
func (s *State) LaunchUninstaller() error {
	path := s.UninstallerPath()
	if path == "" {
		return errors.New("未找到卸载程序，请重新安装 BetterHRBUST")
	}
	return wininstall.LaunchProgram(path)
}
