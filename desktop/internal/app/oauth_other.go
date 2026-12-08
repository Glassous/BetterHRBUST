//go:build !windows

package app

// EnsureURLProtocol 在非 Windows 平台由系统打包清单处理，此处为空操作。
func EnsureURLProtocol() {}
