package ui

import (
	"charm.land/bubbles/v2/key"

	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
)

// KeyMap 是外壳的全局按键。
//
// 全局按键刻意只有十来个：数字键跳页、几个 ctrl 组合、帮助与退出。
// 其余字母键全部留给当前页面，避免"在搜索框里打字被当成快捷键"。
type KeyMap struct {
	Dashboard key.Binding
	Timetable key.Binding
	Scores    key.Binding
	Exams     key.Binding
	Plan      key.Binding
	Notices   key.Binding
	Profile   key.Binding
	Courses   key.Binding
	Sync      key.Binding
	Doctor    key.Binding
	Settings  key.Binding
	Portal    key.Binding
	Classroom key.Binding
	SkillTest key.Binding
	Process   key.Binding
	Resources key.Binding
	Elective  key.Binding

	Palette key.Binding
	AI      key.Binding
	Help    key.Binding
	Reload  key.Binding
	Theme   key.Binding
	Back    key.Binding
	Quit    key.Binding
}

// DefaultKeyMap 返回默认键位。
func DefaultKeyMap() KeyMap {
	return DefaultKeyMapForLocale(i18n.ZhCN)
}

// DefaultKeyMapForLocale 返回按语言本地化的键位说明。
func DefaultKeyMapForLocale(locale string) KeyMap {
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	return KeyMap{
		Dashboard: key.NewBinding(key.WithKeys("1"), key.WithHelp("1", t("概览", "Overview"))),
		Timetable: key.NewBinding(key.WithKeys("2"), key.WithHelp("2", t("课表", "Timetable"))),
		Scores:    key.NewBinding(key.WithKeys("3"), key.WithHelp("3", t("成绩", "Grades"))),
		Exams:     key.NewBinding(key.WithKeys("4"), key.WithHelp("4", t("考试", "Exams"))),
		Plan:      key.NewBinding(key.WithKeys("5"), key.WithHelp("5", t("培养方案", "Plan"))),
		Notices:   key.NewBinding(key.WithKeys("6"), key.WithHelp("6", t("公告", "Notices"))),
		Profile:   key.NewBinding(key.WithKeys("7"), key.WithHelp("7", t("学籍", "Profile"))),
		Courses:   key.NewBinding(key.WithKeys("8"), key.WithHelp("8", t("课程", "Courses"))),
		Sync:      key.NewBinding(key.WithKeys("9"), key.WithHelp("9", t("登录/同步", "Sign In / Sync"))),
		Doctor:    key.NewBinding(key.WithKeys("0"), key.WithHelp("0", t("诊断", "Doctor"))),
		Settings:  key.NewBinding(key.WithKeys(","), key.WithHelp(",", t("设置", "Settings"))),
		Portal:    key.NewBinding(key.WithKeys("p"), key.WithHelp("p", t("门户", "Portal"))),
		Classroom: key.NewBinding(key.WithKeys("o"), key.WithHelp("o", t("空教室", "Classrooms"))),
		SkillTest: key.NewBinding(key.WithKeys("e"), key.WithHelp("e", t("等级考试", "Skill Tests"))),
		Process:   key.NewBinding(key.WithKeys("v"), key.WithHelp("v", t("教学进程", "Calendar"))),
		Resources: key.NewBinding(key.WithKeys("z"), key.WithHelp("z", t("资料查找", "Resources"))),
		Elective:  key.NewBinding(key.WithKeys("x"), key.WithHelp("x", t("选课", "Electives"))),

		Palette: key.NewBinding(key.WithKeys("ctrl+p"), key.WithHelp("ctrl+p", t("命令面板", "Commands"))),
		AI:      key.NewBinding(key.WithKeys("ctrl+j"), key.WithHelp("ctrl+j", t("AI 对话", "AI Chat"))),
		Help:    key.NewBinding(key.WithKeys("?"), key.WithHelp("?", t("帮助", "Help"))),
		Reload:  key.NewBinding(key.WithKeys("ctrl+r"), key.WithHelp("ctrl+r", t("重读缓存", "Reload"))),
		Theme:   key.NewBinding(key.WithKeys("ctrl+t"), key.WithHelp("ctrl+t", t("换主题", "Theme"))),
		Back:    key.NewBinding(key.WithKeys("esc"), key.WithHelp("esc", t("返回", "Back"))),
		Quit:    key.NewBinding(key.WithKeys("ctrl+c"), key.WithHelp("ctrl+c", t("退出", "Quit"))),
	}
}

// GlobalBindings 返回帮助浮层里要展示的全局按键。
func (k KeyMap) GlobalBindings() []key.Binding {
	return []key.Binding{
		k.Palette, k.AI, k.Help, k.Reload, k.Theme, k.Quit,
	}
}

// NavBindings 返回跳页按键（顺序与侧栏一致）。
func (k KeyMap) NavBindings() []key.Binding {
	return []key.Binding{
		k.Dashboard, k.Timetable, k.Scores, k.Exams, k.Plan,
		k.Notices, k.Profile, k.Courses, k.Sync, k.Doctor, k.Settings, k.Portal,
		k.Classroom, k.SkillTest, k.Process, k.Resources, k.Elective,
	}
}

// FooterBindings 返回底部始终显示的那几个键。
func (k KeyMap) FooterBindings() []key.Binding {
	return []key.Binding{k.Palette, k.AI, k.Help, k.Quit}
}

// HelpKeys 把绑定列表渲染成 `键 说明` 的短文本，供页脚使用。
func HelpKeys(bindings []key.Binding, limit int) []string {
	parts := make([]string, 0, len(bindings))
	for index, binding := range bindings {
		if limit > 0 && index >= limit {
			break
		}
		if !binding.Enabled() {
			continue
		}
		parts = append(parts, binding.Help().Key+" "+binding.Help().Desc)
	}
	return parts
}
