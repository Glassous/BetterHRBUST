//go:build windows

package main

import (
	"os"
	"path/filepath"
	"time"

	"github.com/egoist/mygo"
	md3e "github.com/imicola/mygo-md3e"

	apptheme "github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

type phase int

const (
	phaseConfirm phase = iota
	phaseRunning
	phaseDone
	phaseError
)

// State 是图形卸载窗口的全部状态。
type State struct {
	Win   *mygo.Window
	Theme *md3e.Theme
	Phase phase

	Dir       string
	Scope     wininstall.Scope
	ClearData bool

	Progress float64
	Status   string
	ErrText  string

	removalScheduled bool
}

func newState() *State {
	s := &State{
		Theme: apptheme.BuildTheme(false, false),
		Scope: wininstall.ScopeUser,
		Phase: phaseConfirm,
	}
	if info := wininstall.ExistingInstall(); info != nil {
		s.Dir = info.Dir
		s.Scope = info.Scope.Normalize()
	}
	if s.Dir == "" {
		if exe, err := os.Executable(); err == nil {
			s.Dir = filepath.Dir(exe)
		}
	}
	return s
}

func (s *State) update(fn func()) {
	if s.Win != nil && !s.Win.IsDestroyed() {
		s.Win.Update(fn)
		return
	}
	fn()
}

// requestClose 在卸载进行中阻止关闭；完成后在退出前安排删除安装目录。
func (s *State) requestClose() {
	if s.Phase == phaseRunning {
		return
	}
	if s.Win != nil && !s.Win.IsDestroyed() {
		s.Win.Close()
	}
}

func (s *State) scheduleRemoval() {
	if s.Phase != phaseDone || s.removalScheduled {
		return
	}
	s.removalScheduled = true
	wininstall.ScheduleRemoveDir(s.Dir)
}

func (s *State) startUninstall() {
	if s.Phase == phaseRunning || s.Phase == phaseDone {
		return
	}
	s.Phase = phaseRunning
	s.Progress = 0
	s.Status = "准备卸载…"
	s.ErrText = ""
	s.removalScheduled = false

	go func() {
		err := s.runUninstall()
		s.update(func() {
			if err != nil {
				s.Phase = phaseError
				s.ErrText = err.Error()
				return
			}
			s.Progress = 1
			s.Phase = phaseDone
		})
	}()
}

func (s *State) runUninstall() error {
	step := func(progress float64, status string) {
		s.update(func() {
			s.Progress = progress
			s.Status = status
		})
		time.Sleep(140 * time.Millisecond)
	}

	step(0.12, "正在关闭正在运行的程序…")
	wininstall.KillRunning()

	step(0.36, "正在移除 PATH 与环境配置…")
	wininstall.RemovePath(s.Scope, s.Dir)

	if s.ClearData {
		step(0.58, "正在清空本地数据与环境变量…")
		wininstall.PurgeUserData()
	}

	step(0.72, "正在移除快捷方式与注册信息…")
	wininstall.RemoveShortcuts()
	wininstall.RemoveUninstallEntry()
	wininstall.RemoveStartupEntries()

	step(0.88, "正在删除程序文件…")
	wininstall.RemoveAllExceptRunning(s.Dir)

	step(0.96, "正在清理安装目录…")
	return nil
}

// runSilent 执行无人值守卸载（/S），退出码 0 表示完成。
func runSilent() int {
	info := wininstall.ExistingInstall()
	dir := ""
	scope := wininstall.ScopeUser
	if info != nil {
		dir = info.Dir
		scope = info.Scope.Normalize()
	}
	if dir == "" {
		exe, err := os.Executable()
		if err != nil {
			return 1
		}
		dir = filepath.Dir(exe)
	}

	wininstall.KillRunning()
	wininstall.RemovePath(scope, dir)
	if hasSwitch("/CLEARDATA", "--clear-data") {
		wininstall.PurgeUserData()
	}
	wininstall.RemoveShortcuts()
	wininstall.RemoveUninstallEntry()
	wininstall.RemoveStartupEntries()
	wininstall.RemoveAllExceptRunning(dir)
	wininstall.ScheduleRemoveDir(dir)
	return 0
}
