//go:build windows

package main

import (
	"fmt"
	"os"
	"path/filepath"

	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

type installPlan struct {
	Scope           wininstall.Scope
	Dir             string
	CLI             bool
	TUI             bool
	AddPath         bool
	DesktopShortcut bool
	Legacy          *wininstall.Install
}

type installOp struct {
	Title string
	Run   func() error
}

func (p installPlan) ops(payload *payload, warn *string) []installOp {
	ops := []installOp{
		{Title: "准备安装目录", Run: func() error {
			if err := os.MkdirAll(p.Dir, 0o755); err != nil {
				return fmt.Errorf("无法创建安装目录：%w", err)
			}
			return nil
		}},
		{Title: "停止正在运行的程序", Run: func() error {
			wininstall.KillRunning()
			return nil
		}},
	}
	if p.Legacy != nil && p.Legacy.Uninstaller != "" && !wininstall.SamePath(p.Legacy.Dir, p.Dir) {
		legacy := p.Legacy
		ops = append(ops, installOp{Title: "移除旧版 Tauri 安装", Run: func() error {
			return wininstall.UninstallLegacy(legacy)
		}})
	}
	ops = append(ops, installOp{Title: "写入程序文件", Run: func() error {
		if err := payload.extract(wininstall.AppName+".exe", p.Dir); err != nil {
			return err
		}
		if p.CLI {
			if err := payload.extract(wininstall.AppName+"CLI.exe", p.Dir); err != nil {
				return err
			}
		} else {
			_ = os.Remove(filepath.Join(p.Dir, wininstall.AppName+"CLI.exe"))
		}
		if p.TUI {
			if err := payload.extract(wininstall.AppName+"TUI.exe", p.Dir); err != nil {
				return err
			}
		} else {
			_ = os.Remove(filepath.Join(p.Dir, wininstall.AppName+"TUI.exe"))
		}
		return nil
	}})
	ops = append(ops, installOp{Title: "写入卸载程序", Run: func() error {
		return payload.extract("Uninstall.exe", p.Dir)
	}})
	ops = append(ops, installOp{Title: "创建快捷方式", Run: func() error {
		return wininstall.CreateShortcuts(p.Scope, p.Dir, p.DesktopShortcut)
	}})
	ops = append(ops, installOp{Title: "注册应用信息", Run: func() error {
		if err := wininstall.WriteUninstallEntry(p.Scope, p.Dir, version); err != nil {
			return err
		}
		if err := wininstall.RegisterURLProtocol(p.Scope, filepath.Join(p.Dir, wininstall.AppName+".exe")); err != nil {
			*warn = "自定义协议注册失败：" + err.Error()
		}
		return nil
	}})
	if p.AddPath && (p.CLI || p.TUI) {
		scope := p.Scope
		dir := p.Dir
		ops = append(ops, installOp{Title: "配置命令行 PATH", Run: func() error {
			if err := wininstall.InstallPath(scope, dir); err != nil {
				// PATH 写入失败不影响程序本体，作为提示保留。
				*warn = err.Error()
			}
			return nil
		}})
	}
	return ops
}

func runOps(ops []installOp, report func(index int, status stepStatus, fraction float64, text string)) error {
	total := len(ops)
	for i, op := range ops {
		report(i, stepActive, float64(i)/float64(total), op.Title)
		if err := op.Run(); err != nil {
			report(i, stepFailed, float64(i)/float64(total), op.Title)
			return err
		}
		report(i, stepDone, float64(i+1)/float64(total), op.Title)
	}
	return nil
}

func (s *State) startInstall() {
	if s.Installing {
		return
	}
	if s.payload == nil {
		s.ErrText = "安装包不完整，无法继续。"
		if s.payloadErr != nil {
			s.ErrText = s.payloadErr.Error()
		}
		return
	}
	plan := installPlan{
		Scope:           s.Scope,
		Dir:             s.Dir,
		CLI:             s.ComponentsCLI,
		TUI:             s.ComponentsTUI,
		AddPath:         s.AddPath,
		DesktopShortcut: s.DesktopShortcut,
		Legacy:          s.Legacy,
	}
	warn := ""
	ops := plan.ops(s.payload, &warn)

	steps := make([]installStep, len(ops))
	for i, op := range ops {
		steps[i] = installStep{Title: op.Title}
	}

	s.Installing = true
	s.Page = pageInstalling
	s.Progress = 0
	s.Status = "准备安装…"
	s.Steps = steps
	s.ErrText = ""
	s.WarnText = ""
	s.Scroll.Y = 0

	go func() {
		err := runOps(ops, func(index int, status stepStatus, fraction float64, text string) {
			s.update(func() {
				if index >= 0 && index < len(s.Steps) {
					s.Steps[index].Status = status
				}
				s.Progress = fraction
				s.Status = text
			})
		})
		s.update(func() {
			s.Installing = false
			s.WarnText = warn
			if err != nil {
				s.ErrText = err.Error()
				if s.Page == pageInstalling {
					s.Status = "安装未完成"
				}
				return
			}
			s.Progress = 1
			s.Page = pageDone
			s.Scroll.Y = 0
		})
	}()
}

func (s *State) retryInstall() {
	if s.Installing {
		return
	}
	s.ErrText = ""
	s.startInstall()
}
