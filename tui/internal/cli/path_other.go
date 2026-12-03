//go:build !windows

package cli

import (
	"fmt"
	"os"
)

func currentPathForScope(requested PathScope) (string, PathScope, error) {
	if requested == "" {
		requested = ScopeAuto
	}
	return os.Getenv("PATH"), requested, nil
}

func installPathForScope(_ string, _ PathScope) (PathOutcome, error) {
	return PathOutcome{}, fmt.Errorf("当前平台不通过注册表维护 PATH；请使用安装包脚本、系统包管理器或将可执行文件软链至 /usr/local/bin 或 ~/.local/bin")
}

func uninstallPathForScope(_ string, _ PathScope) (PathOutcome, error) {
	return PathOutcome{}, fmt.Errorf("当前平台不通过注册表维护 PATH；请通过对应卸载脚本或包管理器移除软链")
}
