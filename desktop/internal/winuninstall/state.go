//go:build windows

package winuninstall

import (
	"github.com/egoist/mygo"
	md3e "github.com/imicola/mygo-md3e"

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
	Manifest  wininstall.InstallManifest
	ClearData bool

	Progress float64
	Status   string
	ErrText  string

	removalScheduled bool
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
		err := s.runUninstall(func(progress float64, status string) {
			s.update(func() {
				s.Progress = progress
				s.Status = status
			})
		})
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

func (s *State) runUninstall(step func(float64, string)) error {
	if step == nil {
		step = func(float64, string) {}
	}
	step(0.12, "正在关闭正在运行的程序…")
	wininstall.KillRunning()

	step(0.36, "正在移除 PATH 与环境配置…")
	if !s.Manifest.HasManifest {
		wininstall.RemovePath(s.Scope, s.Dir)
	} else if s.Manifest.PathScope != "" {
		wininstall.RemovePath(s.Manifest.PathScope, s.Dir)
	}

	step(0.48, "正在删除程序文件…")
	if err := wininstall.RemoveRegisteredPrograms(s.Dir, s.Manifest); err != nil {
		return err
	}
	if s.ClearData {
		step(0.58, "正在清空本地数据与环境变量…")
		wininstall.PurgeUserData()
	}

	step(0.72, "正在移除快捷方式与注册信息…")
	wininstall.RemoveRegisteredShortcuts(s.Manifest)
	wininstall.RemoveUninstallEntryForDir(s.Scope, s.Dir)
	wininstall.RemoveStartupEntries()

	step(0.96, "正在清理安装目录…")
	return nil
}
