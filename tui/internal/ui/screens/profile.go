package screens

import (
	"strings"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/model"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// Profile 是学籍档案页：三张卡片组成的双栏栅格。
//
// 只读且强制打码：即使屏幕上有空间，也不提供"显示明文"的开关。
// 终端里出现的任何内容都可能被截图、录屏、日志或 AI 上下文带走。
type Profile struct {
	ui.Base
	deps  ui.Deps
	state components.State
	data  query.ProfileData
}

// NewProfile 构造学籍页。
func NewProfile(deps ui.Deps) ui.Screen {
	screen := &Profile{deps: deps}
	screen.ScreenID = ui.ScreenProfile
	screen.ScreenTitle = i18n.Text(deps.Locale(), "学籍档案", "Enrollment")
	screen.state = components.State{Loading: true}
	return screen
}

// Init 加载学籍。
func (s *Profile) Init() tea.Cmd { return s.load() }

// load 查询学籍。
func (s *Profile) load() tea.Cmd {
	return loadCmd(s.deps, ui.ScreenProfile, func(service *query.Service) any {
		return service.Profile()
	})
}

// Update 处理消息。
func (s *Profile) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	if changed, ok := msg.(ui.ConfigChangedMsg); ok {
		s.deps.Config = changed.Config
		s.ScreenTitle = i18n.Text(s.deps.Locale(), "学籍档案", "Enrollment")
		return s, nil
	}
	typed, ok := msg.(ui.DataMsg)
	if !ok || typed.Screen != ui.ScreenProfile {
		return s, nil
	}
	s.state.Loading = false
	if typed.Err != nil {
		s.state.Err = typed.Err
		return s, nil
	}
	s.state.Err = nil
	s.data, _ = typed.Data.(query.ProfileData)
	profile := s.data.Profile
	s.state.Empty = profile.StudentNumber == "" && profile.RealName == ""
	s.state.EmptyText = i18n.Text(s.deps.Locale(), "学籍档案为空：请在图形界面刷新一次", "Enrollment record is empty. Sync once to load.")
	return s, nil
}

// Keys 返回页面按键（只读页没有页面级按键）。
func (s *Profile) Keys() []key.Binding {
	return []key.Binding{
		key.NewBinding(key.WithKeys("ctrl+r"), key.WithHelp("ctrl+r", i18n.Text(s.deps.Locale(), "重新读取", "Reload"))),
	}
}

// View 渲染学籍。
func (s *Profile) View() string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	th := s.deps.Themes.Get()
	if content, handled := s.state.Render(th, s.Width, s.Height, t("正在读取学籍档案…", "Loading enrollment record…")); handled {
		return content
	}
	profile := s.data.Profile

	headerHeight := 6
	if s.Height < 28 {
		headerHeight = 5
	}
	header := s.renderHeader(th, s.Width, headerHeight)

	bodyHeight := s.Height - headerHeight - 1
	if bodyHeight < 6 {
		bodyHeight = 6
	}
	if s.Width < 64 {
		return strings.Join([]string{
			header,
			s.renderCard(th, t("学籍信息", "Enrollment Info"), s.identityRows(profile), s.Width, bodyHeight/2),
			s.renderCard(th, t("联系与证件", "Contact & ID"), s.contactRows(profile), s.Width, bodyHeight-bodyHeight/2),
		}, "\n")
	}

	widths := components.ColumnWidths(s.Width-1, []int{1, 1})
	leftHeight := bodyHeight
	left := s.renderCard(th, t("学籍信息", "Enrollment Info"), s.identityRows(profile), widths[0], leftHeight)
	right := s.renderRight(th, widths[1], bodyHeight)
	return strings.Join([]string{header, components.SplitHGap(bodyHeight, 1,
		components.Part{Width: widths[0], Content: left},
		components.Part{Width: widths[1], Content: right},
	)}, "\n")
}

// renderHeader 渲染身份带。
func (s *Profile) renderHeader(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	profile := s.data.Profile
	inner := maxInt(20, width-4)

	columns := components.ColumnWidths(inner, []int{1, 1, 1})
	cellHeight := 2
	if height >= 5 {
		cellHeight = 3
	}
	cell := func(label, value, detail, level string) string {
		return components.RenderMiniStat(th, components.MiniStat{
			Label: label, Value: value, Detail: detail, Level: level,
		}, columns[0], cellHeight)
	}
	notRec := t("未记录", "Not recorded")

	body := components.SplitH(cellHeight,
		components.Part{Width: columns[0], Content: cell(t("姓名", "Name"), orDefault(profile.RealName, notRec),
			orDefault(profile.StudentNumber, notRec), "")},
		components.Part{Width: columns[1], Content: cell(t("年级班级", "Grade / Class"), orDefault(profile.Grade, notRec),
			orDefault(profile.ClassName, notRec), "")},
		components.Part{Width: columns[2], Content: cell(t("学籍状态", "Status"), orDefault(profile.Status, notRec),
			orDefault(profile.StudentType, notRec), "")},
	)

	return components.Card{
		Icon:     th.Glyphs.Icons.Profile,
		Title:    t("学籍概览", "Enrollment Overview"),
		Subtitle: orDefault(profile.College, ""),
		Body:     body,
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderRight 渲染右栏：联系方式 + 异动记录。
func (s *Profile) renderRight(th theme.Theme, width, height int) string {
	contactTitle := i18n.Text(s.deps.Locale(), "联系与证件", "Contact & ID")
	contactHeight := minInt(height, 10)
	changeHeight := height - contactHeight - 1
	if changeHeight < 5 {
		return s.renderCard(th, contactTitle, s.contactRows(s.data.Profile), width, height)
	}
	return components.StackV(width, []components.Part{
		{Width: contactHeight, Content: s.renderCard(th, contactTitle, s.contactRows(s.data.Profile), width, contactHeight)},
		{Width: changeHeight, Content: s.renderChanges(th, width, changeHeight)},
	})
}

// renderCard 把一个 KV 表渲染成卡片。
func (s *Profile) renderCard(th theme.Theme, title string, rows [][2]string, width, height int) string {
	inner := maxInt(10, width-4)
	labelWidth := minInt(10, maxInt(4, inner/3))
	lines := make([]string, 0, len(rows))
	for _, row := range rows {
		lines = append(lines, th.Label().Render(components.PadRight(row[0], labelWidth))+
			"  "+th.Value().Render(components.Truncate(row[1], maxInt(4, inner-labelWidth-2))))
	}
	return components.Card{
		Icon:  th.Glyphs.Icons.Profile,
		Title: title,
		Body:  strings.Join(lines, "\n"),
		Width: width, Height: height,
	}.Render(th)
}

// renderChanges 渲染学籍异动记录。
func (s *Profile) renderChanges(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	changes := s.data.Profile.Changes
	if len(changes) == 0 {
		return components.Card{
			Icon: th.Glyphs.Icons.Notices, Title: t("学籍异动", "Status Changes"), Subtitle: i18n.Textf(locale, "%d 条", "%d items", 0),
			Body: th.SubtleStyle().Render(t("没有学籍异动记录", "No status change records")), Width: width, Height: height,
		}.Render(th)
	}

	inner := maxInt(10, width-4)
	budget := maxInt(1, height-2)
	lines := make([]string, 0, budget)
	for index, change := range changes {
		if index >= budget {
			lines = append(lines, th.SubtleStyle().Render(i18n.Textf(locale, "…… 另有 %d 条", "… %d more", len(changes)-budget)))
			break
		}
		lines = append(lines, th.Title().Render(components.Truncate(change.Kind, inner))+
			th.SubtleStyle().Render("  "+change.Date))
		if change.Reason != "" {
			lines = append(lines, "  "+th.MutedStyle().Render(
				components.Truncate(change.Reason, maxInt(4, inner-2))))
		}
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Notices,
		Title:    t("学籍异动", "Status Changes"),
		Subtitle: i18n.Textf(locale, "%d 条", "%d items", len(changes)),
		Body:     strings.Join(lines, "\n"),
		Footer:   t("证件号、手机号、邮箱与地址固定打码", "ID, phone, email, and address are always redacted"),
		Width:    width,
		Height:   height,
	}.Render(th)
}

// identityRows 返回学籍信息行。
func (s *Profile) identityRows(profile queryProfile) [][2]string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	notRec := t("未记录", "Not recorded")
	return [][2]string{
		{t("姓名", "Name"), orDefault(profile.RealName, notRec)},
		{t("学号", "Student ID"), orDefault(profile.StudentNumber, notRec)},
		{t("学院", "College"), orDefault(profile.College, notRec)},
		{t("专业", "Major"), orDefault(profile.Major, notRec)},
		{t("方向", "Track"), orDefault(profile.Direction, notRec)},
		{t("年级", "Grade"), orDefault(profile.Grade, notRec)},
		{t("班级", "Class"), orDefault(profile.ClassName, notRec)},
		{t("类别", "Type"), orDefault(profile.StudentType, notRec)},
		{t("状态", "Status"), orDefault(profile.Status, notRec)},
		{t("邮编", "Postal Code"), orDefault(profile.PostalCode, notRec)},
	}
}

// contactRows 返回联系方式行（全部已打码）。
func (s *Profile) contactRows(profile queryProfile) [][2]string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	return [][2]string{
		{t("证件号码", "ID Number"), s.maskedOrDash(profile.IDCard)},
		{t("联系电话", "Phone"), s.maskedOrDash(profile.Phone)},
		{t("电子邮箱", "Email"), s.maskedOrDash(profile.Email)},
		{t("通讯地址", "Address"), s.maskedOrDash(profile.Address)},
	}
}

// queryProfile 是学籍结构的别名，避免在多处重复写包名。
type queryProfile = model.Profile

// maskedOrDash 空值显示为「未记录」/「Not recorded」。
func (s *Profile) maskedOrDash(value string) string {
	if strings.TrimSpace(value) == "" {
		return i18n.Text(s.deps.Locale(), "未记录", "Not recorded")
	}
	return value
}
