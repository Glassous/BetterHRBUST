//go:build windows

package app

import (
	"os"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

// EnsureURLProtocol 在 Windows 启动时确保当前用户注册表中存在 betterhrbust:// 协议映射，
// 使便携版或开发态二进制也能直接被浏览器唤起。
func EnsureURLProtocol() {
	exe, err := os.Executable()
	if err != nil || exe == "" {
		return
	}
	_ = wininstall.RegisterURLProtocol(wininstall.ScopeUser, exe)
}
