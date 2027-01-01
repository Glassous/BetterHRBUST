//go:build windows

// winsetup 是 BetterHRBUST 的图形化安装程序：使用 mygo 与 mygo-md3e 构建，
// 同一可执行文件按尾部标记启动安装或卸载流程，缺损的安装包不能进入卸载流程。
package main

import (
	"fmt"
	"log"
	"os"
	"strings"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
	"github.com/Glassous/BetterHRBUST/desktop/internal/winuninstall"
)

// version 由构建脚本通过 -ldflags -X main.version 注入。
var version = "dev"

func hasSwitch(names ...string) bool {
	for _, arg := range os.Args[1:] {
		for _, name := range names {
			if strings.EqualFold(arg, name) {
				return true
			}
		}
	}
	return false
}

func scopeFromArgs() wininstall.Scope {
	if hasSwitch("/ALLUSERS", "--all-users") {
		return wininstall.ScopeAll
	}
	return wininstall.ScopeUser
}

func dirFromArgs() string {
	for _, arg := range os.Args[1:] {
		for _, prefix := range []string{"/D=", "--dir="} {
			if len(arg) > len(prefix) && strings.EqualFold(arg[:len(prefix)], prefix) {
				return strings.Trim(arg[len(prefix):], `"`)
			}
		}
	}
	return ""
}

func main() {
	silent := hasSwitch("/S", "--silent")

	exe, payloadErr := os.Executable()
	var payload *setupzip.Payload
	if payloadErr == nil {
		payload, payloadErr = setupzip.Open(exe)
	}
	if payloadErr != nil {
		if !silent {
			wininstall.MessageBoxError(payloadErr.Error(), "BetterHRBUST 安装与卸载程序")
		}
		os.Exit(1)
	}
	uninstall := payload.IsUninstaller()
	if !wininstall.IsElevated() {
		payload.Close()
		if err := wininstall.RelaunchElevated(); err != nil {
			if silent {
				os.Exit(1)
			}
			if uninstall {
				wininstall.MessageBoxError("需要管理员权限才能卸载 BetterHRBUST。", "BetterHRBUST 卸载程序")
			} else {
				wininstall.MessageBoxError("需要管理员权限才能安装 BetterHRBUST。", "BetterHRBUST 安装程序")
			}
		}
		return
	}

	if uninstall {
		payload.Close()
		winuninstall.Run(version, exe, silent, hasSwitch("/CLEARDATA", "--clear-data"))
		return
	}

	if silent {
		code := runSilent(payload)
		payload.Close()
		os.Exit(code)
	}
	defer payload.Close()

	mygo.App.SetName("BetterHRBUST 安装程序")
	mygo.App.SetVersion(version)
	if !mygo.App.RequestSingleInstanceLock() {
		return
	}

	state := newState(scopeFromArgs(), payload)

	mygo.App.WhenReady(func() {
		bg := state.Theme.Colors.Surface
		state.Win = mygo.NewWindow(mygo.WindowOptions{
			Title:             "BetterHRBUST 安装程序",
			Width:             1080,
			Height:            720,
			MinWidth:          1080,
			MinHeight:         720,
			MaxWidth:          1080,
			MaxHeight:         720,
			DisableResize:     true,
			TitleBarStyle:     mygo.TitleBarHidden,
			HideWindowButtons: true,
			TitleBarHeight:    48,
			BackgroundColor:   fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B),
			Content:           ui.View(buildView(state)),
		})
		state.Win.Center()
		// 安装过程中拦截 Alt+F4 / 任务栏关闭，避免写入到一半被中断。
		state.Win.OnClose(func(e *mygo.CloseEvent) {
			if state.Installing {
				e.PreventDefault()
			}
		})
	})

	if err := mygo.App.Run(); err != nil {
		log.Fatal(err)
	}
}

// runSilent 以默认选项完成无人值守安装（/S），返回进程退出码。
func runSilent(p *setupzip.Payload) int {
	scope := scopeFromArgs()
	existing := wininstall.ExistingInstall()
	if existing != nil {
		scope = existing.Scope.Normalize()
	}
	dir := dirFromArgs()
	existingDir := ""
	if existing != nil {
		existingDir = existing.Dir
	}
	if dir == "" {
		dir = wininstall.DefaultDir(scope)
		if existing != nil {
			dir = existing.Dir
		}
	}
	normalizedDir, err := wininstall.NormalizeInstallDir(dir, existingDir)
	if err != nil {
		return 1
	}
	dir = normalizedDir
	plan := installPlan{
		Scope:           scope,
		Dir:             dir,
		CLI:             true,
		TUI:             true,
		AddPath:         true,
		DesktopShortcut: false,
		Legacy:          wininstall.DetectLegacy(),
	}
	if _, err := plan.run(p, nil); err != nil {
		return 1
	}
	return 0
}
