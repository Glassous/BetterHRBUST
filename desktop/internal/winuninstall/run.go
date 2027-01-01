//go:build windows

// Package winuninstall 是 BetterHRBUST 的图形卸载程序：使用 mygo 与 mygo-md3e 绘制，
// 只保留确认、进度与结果三类必要信息，并内置两张卸载专属插画。
package winuninstall

import (
	"fmt"
	"log"
	"os"
	"path/filepath"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"

	apptheme "github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

// Run 仅由已验证的 Uninstall.exe 调用，安装器和卸载器共享提权入口。
func Run(version, exe string, quiet, clearData bool) {
	dir := filepath.Dir(exe)
	info := wininstall.FindInstallForDir(dir)
	scope := wininstall.ScopeUser
	var manifest wininstall.InstallManifest

	// An uninstaller copied out of its installation must never clean another directory.
	if info != nil {
		scope = info.Scope.Normalize()
		manifest = info.Manifest
	} else {
		if other := wininstall.ExistingInstall(); other != nil && !wininstall.SamePath(dir, other.Dir) {
			checkPath := other.Uninstaller
			if checkPath == "" {
				checkPath = filepath.Join(other.Dir, wininstall.AppName+".exe")
			}
			if _, err := os.Lstat(checkPath); err == nil {
				invalidLocation(quiet)
				return
			}
		}
		if st, err := os.Lstat(filepath.Join(dir, wininstall.AppName+".exe")); err != nil || !st.Mode().IsRegular() {
			invalidLocation(quiet)
			return
		}
		scope = wininstall.InferScopeForDir(dir)
	}
	state := &State{Dir: dir, Scope: scope, Manifest: manifest, ClearData: quiet && clearData}
	if quiet {
		if err := state.runUninstall(nil); err != nil {
			os.Exit(1)
		}
		wininstall.ScheduleRemoveDir(dir)
		return
	}
	state.Theme = apptheme.BuildTheme(false, false)
	mygo.App.SetName("BetterHRBUST 卸载程序")
	mygo.App.SetVersion(version)
	if !mygo.App.RequestSingleInstanceLock() {
		return
	}

	mygo.App.WhenReady(func() {
		bg := state.Theme.Colors.Surface
		state.Win = mygo.NewWindow(mygo.WindowOptions{
			Title:             "BetterHRBUST 卸载程序",
			Width:             740,
			Height:            600,
			MinWidth:          740,
			MinHeight:         600,
			MaxWidth:          740,
			MaxHeight:         600,
			DisableResize:     true,
			TitleBarStyle:     mygo.TitleBarHidden,
			HideWindowButtons: true,
			TitleBarHeight:    48,
			BackgroundColor:   fmt.Sprintf("#%02x%02x%02x", bg.R, bg.G, bg.B),
			Content:           ui.View(buildView(state)),
		})
		state.Win.Center()
		state.Win.OnClose(func(e *mygo.CloseEvent) {
			if state.Phase == phaseRunning {
				e.PreventDefault()
				return
			}
			state.scheduleRemoval()
		})
	})

	if err := mygo.App.Run(); err != nil {
		log.Fatal(err)
	}
}

func invalidLocation(quiet bool) {
	if !quiet {
		wininstall.MessageBoxError("请从 BetterHRBUST 安装目录启动卸载程序。", "BetterHRBUST 卸载程序")
	}
	os.Exit(1)
}
