//go:build windows

package main

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/egoist/mygo"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"

	"github.com/Glassous/BetterHRBUST/desktop/internal/setupzip"
	apptheme "github.com/Glassous/BetterHRBUST/desktop/internal/theme"
	"github.com/Glassous/BetterHRBUST/desktop/internal/wininstall"
)

type pageID int

const (
	pageScope pageID = iota
	pageComponents
	pageInstalling
	pageDone
)

type stepStatus int

const (
	stepPending stepStatus = iota
	stepActive
	stepDone
	stepFailed
)

type installStep struct {
	Title  string
	Status stepStatus
}

// State 是安装程序的全部界面状态。
type State struct {
	Win    *mygo.Window
	Theme  *md3e.Theme
	Page   pageID
	Scroll ui.ScrollState

	Scope     wininstall.Scope
	Dir       string
	DirEdited bool

	Existing *wininstall.Install
	Legacy   *wininstall.Install

	ComponentsCLI   bool
	ComponentsTUI   bool
	AddPath         bool
	DesktopShortcut bool
	LaunchAfter     bool

	Installing bool
	Progress   float64
	Status     string
	Steps      []installStep
	ErrText    string
	WarnText   string

	payload    *setupzip.Payload
	payloadErr error
}

func newState(scope wininstall.Scope, payload *setupzip.Payload, payloadErr error) *State {
	s := &State{
		Theme:         apptheme.BuildTheme(false, false),
		Scope:         scope.Normalize(),
		ComponentsCLI: true,
		ComponentsTUI: true,
		AddPath:       true,
		LaunchAfter:   true,
		payload:       payload,
		payloadErr:    payloadErr,
		Existing:      wininstall.ExistingInstall(),
		Legacy:        wininstall.DetectLegacy(),
	}
	if s.Existing != nil {
		s.Scope = s.Existing.Scope.Normalize()
		s.Dir = s.Existing.Dir
	}
	if strings.TrimSpace(s.Dir) == "" {
		s.Dir = wininstall.DefaultDir(s.Scope)
	}
	return s
}

// update 在主线程修改状态并触发重绘。
func (s *State) update(fn func()) {
	if s.Win != nil && !s.Win.IsDestroyed() {
		s.Win.Update(fn)
		return
	}
	fn()
}

func (s *State) dirForScope(scope wininstall.Scope) string {
	if s.Existing != nil && s.Existing.Scope.Normalize() == scope.Normalize() {
		return s.Existing.Dir
	}
	return wininstall.DefaultDir(scope)
}

func (s *State) setScope(scope wininstall.Scope) {
	scope = scope.Normalize()
	if s.Scope == scope {
		return
	}
	s.Scope = scope
	if !s.DirEdited {
		s.Dir = s.dirForScope(scope)
	}
	s.ErrText = ""
}

func (s *State) chooseDir() {
	dirs, err := mygo.Dialog.Open(mygo.OpenDialogOptions{
		Title:             "选择 BetterHRBUST 的安装位置",
		ButtonLabel:       "选择文件夹",
		Directory:         true,
		CreateDirectories: true,
		DefaultPath:       s.Dir,
	})
	if err != nil || len(dirs) == 0 {
		return
	}
	s.Dir = filepath.Clean(dirs[0])
	s.DirEdited = true
	s.ErrText = ""
}

func validInstallDir(dir string) error {
	if dir == "" {
		return errors.New("请选择安装位置")
	}
	if !filepath.IsAbs(dir) {
		return errors.New("安装位置必须是绝对路径")
	}
	volume := filepath.VolumeName(dir)
	if dir == volume+`\` || strings.EqualFold(dir, volume) {
		return errors.New("不能直接安装到磁盘根目录")
	}
	if strings.ContainsAny(dir, `<>"|?*`) {
		return errors.New(`安装位置不能包含 < > " | ? * 字符`)
	}
	return nil
}

// normalizeDir 校验安装位置；若选择的是已有内容的上级目录，则自动补一层应用目录，
// 避免卸载时误删同级文件。
func (s *State) normalizeDir() error {
	dir := filepath.Clean(strings.TrimSpace(s.Dir))
	if err := validInstallDir(dir); err != nil {
		return err
	}
	if entries, err := os.ReadDir(dir); err == nil && len(entries) > 0 && !strings.EqualFold(filepath.Base(dir), wininstall.AppName) {
		dir = filepath.Join(dir, wininstall.AppName)
	}
	s.Dir = dir
	return nil
}

func (s *State) next() {
	if s.Installing {
		return
	}
	switch s.Page {
	case pageScope:
		if err := s.normalizeDir(); err != nil {
			s.ErrText = err.Error()
			return
		}
		if s.payloadErr != nil {
			s.ErrText = s.payloadErr.Error()
			return
		}
		s.ErrText = ""
		s.Page = pageComponents
		s.Scroll.Y = 0
	case pageComponents:
		if !s.ComponentsCLI && !s.ComponentsTUI {
			s.AddPath = false
		}
		s.startInstall()
	case pageDone:
		s.finish()
	}
}

func (s *State) back() {
	if s.Installing {
		return
	}
	if s.Page == pageComponents {
		s.Page = pageScope
		s.Scroll.Y = 0
		s.ErrText = ""
	}
}

func (s *State) cancel() {
	if s.Installing {
		return
	}
	if s.Win != nil {
		s.Win.Close()
	}
}

func (s *State) finish() {
	if s.LaunchAfter && s.ErrText == "" {
		_ = wininstall.LaunchApp(s.Dir)
	}
	if s.Win != nil {
		s.Win.Close()
	}
}

func (s *State) primaryLabel() string {
	switch s.Page {
	case pageScope:
		return "下一步"
	case pageComponents:
		return "开始安装"
	case pageInstalling:
		if s.ErrText != "" {
			return "重试"
		}
		return "正在安装…"
	case pageDone:
		return "完成"
	}
	return "下一步"
}

func (s *State) diskText() string {
	size := s.payload.TotalSize(s.ComponentsCLI || s.ComponentsTUI)
	if size <= 0 {
		return ""
	}
	mb := float64(size) / (1 << 20)
	if mb < 100 {
		return fmt.Sprintf("预计占用约 %.0f MB 磁盘空间", mb)
	}
	return fmt.Sprintf("预计占用约 %.1f GB 磁盘空间", mb/1024)
}
