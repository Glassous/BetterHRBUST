package app

import (
	"github.com/Glassous/BetterHRBUST/core/store"
	"github.com/egoist/mygo/ui"
	"time"
)

// IDs are persisted independently of route order. Optional network pages wait for a click.
type GuideStep struct {
	ID, Nav, Title, Hint string
	Manual               bool
}

var GuideSteps = [...]GuideStep{
	{"sync", "dashboard", "先看最近一次同步", "概览右上角的三点菜单可调整封面、开启莫奈取色或自定义主页；顶栏的「同步」按钮可刷新本地课表、成绩和考试。", false},
	{"week", "timetable", "找到这周的课", "点周次跳到任意教学周，切换周视图与日视图。假期也能展开本学期课程表。", false},
	{"grades", "academic", "查成绩与绩点", "成绩单里可以筛选学期、合并重修。「等级考试」在同一页的另一个标签里。", false},
	{"calendar", "exams", "把考试加入日历", "切换近期和全部考试，按需导出 .ics 文件，再用电脑上的日历打开。", false},
	{"room", "classrooms", "找一间空教室", "选择校区、教学楼和时段，再点查询。星标可以记住常用教学楼。", true},
	{"evaluation", "evaluation", "查看待评课程", "先刷新评教任务，再选择课程加载问卷。请核对内容后自行提交。", true},
	{"community", "nekohub", "走进 NekoHub", "在校园社区浏览资料。是否进行学生身份认证，由你决定。", true},
	{"assistant", "settings", "按需开启 AI 助手", "点「配置 AI 助手」设置兼容接口。使用助手时，问题会发送至所选服务。", false},
	{"data", "settings", "管理本地数据", "清理离线缓存会保留登录状态、手动调课与设置。以后可在设置中的「功能导览」重看导览。", false},
}

const guideKey = "desktop.guide.v1"
const guideAwaitSync = "await-sync"

type GuideState struct {
	Active, Replay, Reveal bool
	Index                  int
	Target                 ui.Rect
	Started, Celebration   time.Time
	// Hold the decoded atlas only for the duration of the celebration.
	CelebrationAtlas *ui.Bitmap
}

func (s *State) RestoreGuide(afterLogin bool) {
	if s.DisableIO || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() || s.OAuth.PendingReq != nil || s.NekoHub.PendingReq != nil {
		return
	}
	id, ok, err := s.Writer.ReadKey(guideKey)
	if err != nil || id == "done" {
		return
	}
	// A verified first login may have been followed by a failed/interrupted
	// sync. Do not cover the app until the login or a retry has usable data.
	if id == guideAwaitSync {
		if afterLogin {
			s.StartGuide(false)
		}
		return
	}
	if !ok {
		if afterLogin {
			s.StartGuide(false)
		}
		return
	}
	for i, step := range GuideSteps {
		if step.ID == id {
			s.Guide = GuideState{Active: true, Index: i, Reveal: true}
			if !step.Manual {
				s.Navigate(step.Nav)
			}
			return
		}
	}
}

func (s *State) saveGuide(id string) {
	if s.DisableIO || s.Guide.Replay {
		return
	}
	if _, err := s.Writer.Apply(store.Patch{Set: map[string]string{guideKey: id}}); err != nil {
		s.Toast("导览进度未能保存")
	}
}

func (s *State) StartGuide(replay bool) {
	s.Guide = GuideState{Active: true, Replay: replay}
	s.MoveGuide(0)
}

func (s *State) MoveGuide(delta int) {
	g := &s.Guide
	if !g.Active {
		return
	}
	next := max(0, g.Index+delta)
	if next >= len(GuideSteps) {
		s.EndGuide()
		return
	}
	g.Index = next
	g.Started = time.Time{}
	g.Reveal = true
	g.Target = ui.Rect{}
	step := GuideSteps[next]
	s.saveGuide(step.ID)
	if !step.Manual {
		s.Navigate(step.Nav)
	}
}

func (s *State) EndGuide() {
	if !s.Guide.Active {
		return
	}
	s.saveGuide("done")
	replay := s.Guide.Replay
	s.Guide = GuideState{}
	if replay {
		s.Navigate("settings")
	} else {
		s.Navigate("dashboard")
	}
}

// prepareGuideAfterVerifiedLogin preserves first-run intent before the
// initial network sync. Ordinary refreshes never create this marker.
func (s *State) prepareGuideAfterVerifiedLogin() {
	if s.DisableIO || !s.Snapshot.LoggedIn() || s.Snapshot.SessionExpired() || s.OAuth.PendingReq != nil || s.NekoHub.PendingReq != nil {
		return
	}
	if _, ok, err := s.Writer.ReadKey(guideKey); err != nil || ok {
		return
	}
	if _, err := s.Writer.Apply(store.Patch{Set: map[string]string{guideKey: guideAwaitSync}}); err != nil {
		s.Toast("导览进度未能保存")
	}
}

// resumeGuideAfterSuccessfulSync is called only after a usable sync result.
// It must not restart an active walkthrough, a completed one or a legacy
// installation which has no pending first-login marker.
func (s *State) resumeGuideAfterSuccessfulSync(account string) {
	if s.DisableIO || s.Guide.Active || account == "" || account != s.Snapshot.Account() {
		return
	}
	id, ok, err := s.Writer.ReadKey(guideKey)
	if err == nil && ok && id == guideAwaitSync {
		s.RestoreGuide(true)
	}
}
