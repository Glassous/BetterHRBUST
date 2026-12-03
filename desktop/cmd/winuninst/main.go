//go:build windows

// winuninst 是 BetterHRBUST 的图形卸载程序：使用 mygo 与 mygo-md3e 绘制，
// 只保留确认、进度与结果三类必要信息，并内置两张卸载专属插画。
package main

import (
	"fmt"
	"log"
	"os"
	"strings"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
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

func main() {
	quiet := hasSwitch("/S", "--silent")

	if !wininstall.IsElevated() {
		if err := wininstall.RelaunchElevated(); err != nil {
			if quiet {
				os.Exit(1)
			}
			wininstall.MessageBoxError("需要管理员权限才能卸载 BetterHRBUST。", "BetterHRBUST 卸载程序")
		}
		return
	}

	if quiet {
		os.Exit(runSilent())
	}

	mygo.App.SetName("BetterHRBUST 卸载程序")
	mygo.App.SetVersion(version)
	if !mygo.App.RequestSingleInstanceLock() {
		return
	}

	state := newState()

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
