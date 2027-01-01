//go:build windows

package main

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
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

type stepReporter func(index int, status stepStatus, fraction float64, text string)

func (p installPlan) stepTitles() []string {
	titles := []string{
		"准备安装目录",
		"停止正在运行的程序",
	}
	if p.hasLegacy() {
		titles = append(titles, "移除旧版 Tauri 安装")
	}
	titles = append(titles,
		"写入程序与卸载文件",
		"创建快捷方式",
		"注册应用信息",
	)
	if p.AddPath && (p.CLI || p.TUI) {
		titles = append(titles, "配置命令行 PATH")
	}
	return titles
}

func (p installPlan) hasLegacy() bool {
	return p.Legacy != nil && p.Legacy.Uninstaller != "" && !wininstall.SamePath(p.Legacy.Dir, p.Dir)
}

func (p installPlan) run(payload *setupzip.Payload, report stepReporter) (string, error) {
	const (
		preEnd     = 0.10
		extractEnd = 0.78
	)

	var (
		reportMu sync.Mutex
		warnMu   sync.Mutex
		warnings []string
	)
	emit := func(index int, status stepStatus, fraction float64, text string) {
		if report == nil {
			return
		}
		reportMu.Lock()
		report(index, status, fraction, text)
		reportMu.Unlock()
	}
	addWarn := func(msg string) {
		msg = strings.TrimSpace(msg)
		if msg == "" {
			return
		}
		warnMu.Lock()
		warnings = append(warnings, msg)
		warnMu.Unlock()
	}

	preOps := []installOp{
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
	if p.hasLegacy() {
		legacy := p.Legacy
		preOps = append(preOps, installOp{Title: "移除旧版 Tauri 安装", Run: func() error {
			return wininstall.UninstallLegacy(legacy)
		}})
	}

	for i, op := range preOps {
		startFrac := preEnd * float64(i) / float64(len(preOps))
		endFrac := preEnd * float64(i+1) / float64(len(preOps))
		emit(i, stepActive, startFrac, op.Title)
		if err := op.Run(); err != nil {
			emit(i, stepFailed, startFrac, op.Title)
			return strings.Join(warnings, "；"), err
		}
		emit(i, stepDone, endFrac, op.Title)
	}

	extractIdx := len(preOps)
	const extractTitle = "写入程序与卸载文件"
	emit(extractIdx, stepActive, preEnd, extractTitle)

	var lastTick time.Time
	onExtractProgress := func(written, total int64) {
		if report == nil || total <= 0 {
			return
		}
		now := time.Now()
		if written < total && !lastTick.IsZero() && now.Sub(lastTick) < 40*time.Millisecond {
			return
		}
		lastTick = now
		frac := preEnd + (extractEnd-preEnd)*float64(written)/float64(total)
		emit(extractIdx, stepActive, frac, extractTitle)
	}
	if err := payload.InstallFiles(p.Dir, p.CLI, p.TUI, onExtractProgress); err != nil {
		emit(extractIdx, stepFailed, preEnd, extractTitle)
		return strings.Join(warnings, "；"), err
	}
	emit(extractIdx, stepDone, extractEnd, extractTitle)

	manifest := wininstall.InstallManifest{
		Files:       wininstall.ManifestFiles(p.CLI, p.TUI),
		Shortcuts:   wininstall.ShortcutPaths(p.Scope, p.DesktopShortcut),
		HasManifest: true,
	}
	if p.AddPath && (p.CLI || p.TUI) {
		manifest.PathScope = p.Scope.Normalize()
	}

	postOps := []installOp{
		{Title: "创建快捷方式", Run: func() error {
			return wininstall.CreateShortcuts(p.Scope, p.Dir, p.DesktopShortcut)
		}},
		{Title: "注册应用信息", Run: func() error {
			if err := wininstall.WriteUninstallEntry(p.Scope, p.Dir, version, manifest); err != nil {
				return err
			}
			if err := wininstall.RegisterURLProtocol(p.Scope, filepath.Join(p.Dir, wininstall.AppName+".exe")); err != nil {
				addWarn("自定义协议注册失败：" + err.Error())
			}
			return nil
		}},
	}
	if p.AddPath && (p.CLI || p.TUI) {
		scope := p.Scope
		dir := p.Dir
		postOps = append(postOps, installOp{Title: "配置命令行 PATH", Run: func() error {
			if err := wininstall.InstallPath(scope, dir); err != nil {
				// PATH 写入失败不影响程序本体，作为提示保留。
				addWarn(err.Error())
			}
			return nil
		}})
	}

	const postStatus = "配置快捷方式与系统信息"
	postBase := extractIdx + 1
	for i := range postOps {
		emit(postBase+i, stepActive, extractEnd, postStatus)
	}

	var (
		wg        sync.WaitGroup
		stateMu   sync.Mutex
		doneCount int
		firstErr  error
	)
	wg.Add(len(postOps))
	for i, op := range postOps {
		go func(idx int, task installOp) {
			defer wg.Done()
			err := task.Run()

			stateMu.Lock()
			if err != nil {
				if firstErr == nil {
					firstErr = err
				}
				frac := extractEnd + (1-extractEnd)*float64(doneCount)/float64(len(postOps))
				stateMu.Unlock()
				emit(idx, stepFailed, frac, task.Title)
				return
			}
			doneCount++
			frac := extractEnd + (1-extractEnd)*float64(doneCount)/float64(len(postOps))
			stateMu.Unlock()
			emit(idx, stepDone, frac, postStatus)
		}(postBase+i, op)
	}
	wg.Wait()

	return strings.Join(warnings, "；"), firstErr
}

func (s *State) startInstall() {
	if s.Installing {
		return
	}
	if s.payload == nil {
		s.ErrText = "安装包不完整，无法继续。"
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
	titles := plan.stepTitles()
	steps := make([]installStep, len(titles))
	for i, title := range titles {
		steps[i] = installStep{Title: title}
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
		warn, err := plan.run(s.payload, func(index int, status stepStatus, fraction float64, text string) {
			s.update(func() {
				if index >= 0 && index < len(s.Steps) {
					s.Steps[index].Status = status
				}
				if fraction > s.Progress {
					s.Progress = fraction
				}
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
