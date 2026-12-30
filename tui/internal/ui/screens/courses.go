package screens

import (
	"context"
	"fmt"
	"strings"
	"time"

	"charm.land/bubbles/v2/key"
	tea "charm.land/bubbletea/v2"

	"github.com/Glassous/BetterHRBUST/core/academic"
	"github.com/Glassous/BetterHRBUST/core/campus"
	"github.com/Glassous/BetterHRBUST/core/query"
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/components"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui/theme"
)

// coursesPane 是课程名录页的面板。
type coursesPane int

const (
	paneCourseList coursesPane = iota
	paneCourseDetail
	coursesPaneCount
)

type courseSearchMsg struct {
	keyword string
	kwType  string
	result  campus.CourseSearchResult
	err     error
}

type courseDetailData struct {
	query.CoursesData
	examBriefs map[string]academic.CourseExamBrief
}

// Courses 是课程名录页：本地本学期课程名录 + 全校课程库在线检索。
type Courses struct {
	ui.Base
	deps  ui.Deps
	state components.State
	data  courseDetailData
	win   components.Window
	focus components.Focus

	limit int

	libraryMode bool
	kwType      string
	libLoading  bool
	libErr      string
	libNotice   string
	libItems    []campus.CourseSearchItem
	libSearched string
	search      searchBox
	materials   *courseMaterialPanel

	keys struct {
		Search    key.Binding
		Mode      key.Binding
		KwType    key.Binding
		Up        key.Binding
		Down      key.Binding
		Open      key.Binding
		Materials key.Binding
	}
}

func (s *Courses) applyLocale() {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	s.ScreenTitle = t("课程名录", "Courses")
	s.keys.Search = key.NewBinding(key.WithKeys("/"), key.WithHelp("/", t("搜索", "Search")))
	s.keys.Mode = key.NewBinding(key.WithKeys("t"), key.WithHelp("t", t("本学期/课程库", "Term/Catalog")))
	s.keys.KwType = key.NewBinding(key.WithKeys("m"), key.WithHelp("m", t("名/号", "Name/Code")))
	s.keys.Up = key.NewBinding(key.WithKeys("up", "k"), key.WithHelp("↑/k", t("上移", "Up")))
	s.keys.Down = key.NewBinding(key.WithKeys("down", "j"), key.WithHelp("↓/j", t("下移", "Down")))
	s.keys.Materials = key.NewBinding(key.WithKeys("f"), key.WithHelp("f", t("课程资料", "Materials")))
	s.keys.Open = key.NewBinding(key.WithKeys("enter"), key.WithHelp("enter", t("聚焦详情", "Details")))
}

// NewCourses 构造课程名录页。
func NewCourses(deps ui.Deps) ui.Screen {
	screen := &Courses{
		deps:   deps,
		limit:  200,
		kwType: campus.CourseKeywordName,
	}
	screen.ScreenID = ui.ScreenCourses
	screen.state = components.State{Loading: true}
	screen.focus = components.NewFocus(int(coursesPaneCount))
	screen.applyLocale()
	return screen
}

// Init 加载本学期课程名录。
func (s *Courses) Init() tea.Cmd { return s.loadLocal() }

func (s *Courses) loadLocal() tea.Cmd {
	limit := s.limit
	options := query.Options{Limit: &limit, Query: strings.TrimSpace(s.search.text)}
	return loadCmd(s.deps, ui.ScreenCourses, func(service *query.Service) any {
		clock := service.Clock
		loc := clock.Location
		if loc == nil {
			loc = time.Local
		}
		now := time.Date(clock.Today.Year, time.Month(clock.Today.Month), clock.Today.Day, clock.MinuteOfDay/60, clock.MinuteOfDay%60, 0, 0, loc).In(time.FixedZone("Asia/Shanghai", 8*3600))
		return courseDetailData{service.Courses(options), academic.CourseExams(service.Snapshot.CurrentCourses(), service.Snapshot.Scores(), service.Snapshot.Exams(), academic.Date{Year: now.Year(), Month: int(now.Month()), Day: now.Day()}, now.Hour()*60+now.Minute())}
	})
}

func (s *Courses) searchLibrary() tea.Cmd {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	kw := strings.TrimSpace(s.search.text)
	if kw == "" {
		s.libErr = t("请按 / 输入课程名或课程号关键词后回车检索", "Press / to enter a course name or code keyword")
		return nil
	}
	if s.deps.Sync == nil || !s.deps.Sync.Status().HasSession {
		s.libErr = t("全校课程库需登录后检索，请先按 9 前往登录与同步", "Catalog search requires sign-in. Press 9 to go to Sign In / Sync")
		return nil
	}
	s.libLoading = true
	s.libErr = ""
	s.libNotice = ""
	s.libSearched = kw
	kwType := s.kwType
	syncSvc := s.deps.Sync
	return func() tea.Msg {
		ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
		defer cancel()
		res, err := syncSvc.SearchCourses(ctx, kw, kwType)
		return courseSearchMsg{keyword: kw, kwType: kwType, result: res, err: err}
	}
}

// Update 处理消息。
func (s *Courses) Update(msg tea.Msg) (ui.Screen, tea.Cmd) {
	switch typed := msg.(type) {
	case ui.ConfigChangedMsg:
		s.deps.Config = typed.Config
		s.applyLocale()
		return s, nil
	case ui.DataMsg:
		if typed.Screen != ui.ScreenCourses {
			return s, nil
		}
		s.state.Loading = false
		if typed.Err != nil {
			s.state.Err = typed.Err
			return s, nil
		}
		s.state.Err = nil
		s.data, _ = typed.Data.(courseDetailData)
		s.state.Empty = len(s.data.Courses) == 0
		s.state.EmptyText = i18n.Text(s.deps.Locale(), "本地缓存中没有本学期课程名录（上下文接口未返回课程表）", "No current term courses in local cache")
		if !s.libraryMode {
			s.win.Clamp(len(s.data.Courses))
		}
		return s, nil
	case courseSearchMsg:
		if typed.keyword != s.libSearched || typed.kwType != s.kwType {
			return s, nil
		}
		s.libLoading = false
		if typed.err != nil {
			s.libErr = typed.err.Error()
			return s, nil
		}
		s.libItems = typed.result.Items
		s.libNotice = typed.result.Notice
		if s.libraryMode {
			s.win.Cursor = 0
			s.win.Offset = 0
			s.win.Clamp(len(s.libItems))
		}
		return s, nil
	case tea.KeyPressMsg:
		return s.handleKey(typed)
	}
	return s, nil
}

// handleKey 处理页面按键。
func (s *Courses) handleKey(msg tea.KeyPressMsg) (ui.Screen, tea.Cmd) {
	if s.materials != nil {
		return s, s.handleMaterialKey(msg)
	}
	if s.search.Active() {
		switch msg.String() {
		case "esc":
			s.search.Clear()
			if s.libraryMode {
				return s, nil
			}
			return s, s.loadLocal()
		case "enter":
			s.search.Close()
			if s.libraryMode {
				return s, s.searchLibrary()
			}
			return s, s.loadLocal()
		case "backspace":
			s.search.Backspace()
			return s, nil
		}
		if text := msg.String(); len([]rune(text)) == 1 {
			s.search.Push([]rune(text)[0])
		}
		return s, nil
	}

	switch {
	case key.Matches(msg, s.keys.Materials):
		s.openMaterialPanel()
		return s, nil
	case key.Matches(msg, s.keys.Search):
		locale := s.deps.Locale()
		t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
		label := t("搜索课程", "Search courses")
		if s.libraryMode {
			if s.kwType == campus.CourseKeywordID {
				label = t("检索课程号", "Search by code")
			} else {
				label = t("检索课程名", "Search by name")
			}
		}
		s.search.Open(label)
		return s, nil
	case key.Matches(msg, s.keys.Mode):
		s.libraryMode = !s.libraryMode
		s.win.Cursor = 0
		s.win.Offset = 0
		if s.libraryMode {
			if strings.TrimSpace(s.search.text) != "" {
				return s, s.searchLibrary()
			}
			s.win.Clamp(len(s.libItems))
			return s, nil
		}
		s.win.Clamp(len(s.data.Courses))
		return s, s.loadLocal()
	case key.Matches(msg, s.keys.KwType):
		if s.libraryMode {
			if s.kwType == campus.CourseKeywordID {
				s.kwType = campus.CourseKeywordName
			} else {
				s.kwType = campus.CourseKeywordID
			}
			if strings.TrimSpace(s.search.text) != "" {
				return s, s.searchLibrary()
			}
		}
		return s, nil
	case key.Matches(msg, s.keys.Open):
		s.focus.Set(int(paneCourseDetail))
		return s, nil
	}

	total := len(s.data.Courses)
	if s.libraryMode {
		total = len(s.libItems)
	}
	if s.focus.Is(int(paneCourseList)) {
		switch {
		case key.Matches(msg, s.keys.Up):
			s.win.Move(-1, total)
		case key.Matches(msg, s.keys.Down):
			s.win.Move(1, total)
		}
	}
	return s, nil
}

// WantsInput 在搜索时接管键盘。
func (s *Courses) WantsInput() bool { return s.search.Active() }

// ConsumesKey 实现 ui.KeyGuard。
func (s *Courses) ConsumesKey(name string) bool { return s.search.Active() }

// CycleFocus 实现 ui.Focusable。
func (s *Courses) CycleFocus(delta int) bool {
	s.focus.Index = (s.focus.Index + delta + int(coursesPaneCount)) % int(coursesPaneCount)
	return true
}

// FocusCount 实现 ui.Focusable。
func (s *Courses) FocusCount() int { return int(coursesPaneCount) }

// Keys 返回页面按键。
func (s *Courses) Keys() []key.Binding {
	return []key.Binding{s.keys.Search, s.keys.Mode, s.keys.KwType, s.keys.Open, s.keys.Materials}
}

// View 渲染课程名录或在线课程库。
func (s *Courses) View() string {
	locale := s.deps.Locale()
	th := s.deps.Themes.Get()
	if s.materials != nil {
		return s.materials.view(th, s.Width, s.Height, locale)
	}
	if !s.libraryMode {
		if content, handled := s.state.Render(th, s.Width, s.Height, i18n.Text(locale, "正在读取课程名录…", "Loading courses…")); handled {
			return content
		}
	}
	if s.Width < 64 || s.Height < 14 {
		if s.focus.Is(int(paneCourseDetail)) {
			return s.renderDetail(th, s.Width, s.Height)
		}
		return s.renderList(th, s.Width, s.Height)
	}
	widths := components.ColumnWidths(s.Width-1, []int{5, 3})
	return components.SplitHGap(s.Height, 1,
		components.Part{Width: widths[0], Content: s.renderList(th, widths[0], s.Height)},
		components.Part{Width: widths[1], Content: s.renderDetail(th, widths[1], s.Height)},
	)
}

func (s *Courses) renderList(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.libraryMode {
		return s.renderLibraryList(th, width, height)
	}
	inner := maxInt(16, width-4)
	if len(s.data.Courses) == 0 {
		return components.Card{
			Icon: th.Glyphs.Icons.Courses, Title: t("本学期课程", "Current Term Courses"),
			Body: th.SubtleStyle().Render(s.state.EmptyText), Width: width, Height: height,
		}.Render(th)
	}

	columns := []components.Column{
		{Title: t("课程号", "Code"), Min: 8, Max: 12},
		{Title: t("课程名称", "Course"), Flex: true},
		{Title: t("教师", "Teacher"), Max: 12},
		{Title: t("学分", "Credits"), Align: components.Right, Min: 4},
	}
	s.win.Size = maxInt(1, height-2-3)
	s.win.Clamp(len(s.data.Courses))
	start, end := s.win.Range(len(s.data.Courses))

	rows := make([][]string, 0, end-start)
	for _, course := range s.data.Courses[start:end] {
		rows = append(rows, []string{
			course.CourseID, course.CourseName, course.Teacher, formatFloat(course.Credit),
		})
	}
	cursor := -1
	if s.focus.Is(int(paneCourseList)) {
		cursor = s.win.Cursor - start
	}
	table := components.NewTable(columns, rows, cursor, th, inner)
	body := table.Render()
	if end-start < len(s.data.Courses) {
		body += "\n" + th.SubtleStyle().Render(fmt.Sprintf("  %d-%d / %d",
			start+1, end, len(s.data.Courses)))
	}

	footer := t("f 课程资料 · / 搜课名或课程号", "f Materials · / Search name or code")
	if s.search.text != "" {
		footer = t("f 课程资料 · 关键字：", "f Materials · Filter: ") + s.search.text
	}
	if s.search.Active() {
		footer = s.search.Render(th, inner, "")
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("本学期课程", "Current Term Courses"),
		Subtitle: i18n.Textf(locale, "%d 门", "%d courses", s.data.Total),
		Body:     body,
		Footer:   footer,
		Focused:  s.focus.Is(int(paneCourseList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func (s *Courses) renderLibraryList(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	inner := maxInt(16, width-4)
	kwModeLabel := t("课程名", "Name")
	if s.kwType == campus.CourseKeywordID {
		kwModeLabel = t("课程号", "Code")
	}
	footer := s.search.Render(th, inner, t("f 课程资料 · 回车检索 · m 名/号 · t 切换", "f Materials · Enter Search · m Name/Code · t Mode"))

	var body string
	switch {
	case s.libLoading:
		body = th.SubtleStyle().Render(t("正在向教务课程库检索…", "Searching course catalog…"))
	case s.libErr != "":
		body = th.LevelColorStyle("fail").Render(s.libErr)
	case len(s.libItems) == 0:
		msg := t("按 / 输入课程名或课程号并回车，在线查询全校课程库", "Press / and Enter to search the full course catalog")
		if s.libNotice != "" {
			msg = s.libNotice
		} else if s.libSearched != "" {
			msg = i18n.Textf(locale, "未找到匹配「%s」的课程", "No courses match \"%s\"", s.libSearched)
		}
		body = th.MutedStyle().Render(msg)
	default:
		columns := []components.Column{
			{Title: t("课程号", "Code"), Min: 8, Max: 12},
			{Title: t("课程名称", "Course"), Flex: true},
			{Title: t("开课院系", "Dept"), Max: 14},
			{Title: t("学分", "Credits"), Align: components.Right, Min: 4},
		}
		s.win.Size = maxInt(1, height-2-3)
		s.win.Clamp(len(s.libItems))
		start, end := s.win.Range(len(s.libItems))
		rows := make([][]string, 0, end-start)
		for _, item := range s.libItems[start:end] {
			rows = append(rows, []string{item.Code, item.Name, item.Department, item.Credit})
		}
		cursor := -1
		if s.focus.Is(int(paneCourseList)) {
			cursor = s.win.Cursor - start
		}
		body = components.NewTable(columns, rows, cursor, th, inner).Render()
	}

	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("全校课程库 · 按", "Course Catalog · By ") + kwModeLabel,
		Subtitle: i18n.Textf(locale, "%d 条", "%d items", len(s.libItems)),
		Body:     body,
		Footer:   footer,
		Focused:  s.focus.Is(int(paneCourseList)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

// renderDetail 渲染课程详情。
func (s *Courses) renderDetail(th theme.Theme, width, height int) string {
	locale := s.deps.Locale()
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	if s.libraryMode {
		if s.win.Cursor < 0 || s.win.Cursor >= len(s.libItems) {
			return components.Card{
				Icon: th.Glyphs.Icons.Courses, Title: t("课程库详情", "Catalog Details"),
				Body:    th.SubtleStyle().Render(t("在左侧检索并选择一门课程", "Search and select a course on the left")),
				Focused: s.focus.Is(int(paneCourseDetail)), Width: width, Height: height,
			}.Render(th)
		}
		item := s.libItems[s.win.Cursor]
		inner := maxInt(10, width-4)
		line := func(label, value string) string {
			return th.SubtleStyle().Render(components.PadRight(label, 8)) +
				th.Body().Render(components.Truncate(orDefault(value, "—"), maxInt(4, inner-9)))
		}
		lines := []string{
			th.Heading().Render(components.Truncate(item.Name, inner)),
			"",
			line(t("课程号", "Code"), item.Code),
			line(t("课程ID", "ID"), item.CID),
			line(t("学分", "Credits"), item.Credit),
			line(t("学时", "Hours"), item.Hours),
			line(t("院系", "Dept"), item.Department),
			line(t("考核", "Exam"), item.Exam),
			line(t("教师", "Teacher"), item.Teacher),
		}
		return components.Card{
			Icon:     th.Glyphs.Icons.Courses,
			Title:    t("课程库详情", "Catalog Details"),
			Subtitle: fmt.Sprintf("%d / %d", s.win.Cursor+1, len(s.libItems)),
			Body:     strings.Join(lines, "\n"),
			Focused:  s.focus.Is(int(paneCourseDetail)),
			Width:    width,
			Height:   height,
		}.Render(th)
	}

	if s.win.Cursor < 0 || s.win.Cursor >= len(s.data.Courses) {
		return components.Card{
			Icon: th.Glyphs.Icons.Courses, Title: t("课程详情", "Course Details"),
			Body:    th.SubtleStyle().Render(t("在左侧选择一门课程", "Select a course on the left")),
			Focused: s.focus.Is(int(paneCourseDetail)), Width: width, Height: height,
		}.Render(th)
	}
	course := s.data.Courses[s.win.Cursor]
	inner := maxInt(10, width-4)
	line := func(label, value string) string {
		return th.SubtleStyle().Render(components.PadRight(label, 6)) +
			th.Body().Render(components.Truncate(value, maxInt(4, inner-7)))
	}
	notRec := t("未记录", "Not recorded")

	lines := []string{
		th.Heading().Render(components.Truncate(course.CourseName, inner)),
		"",
		line(t("课程号", "Code"), orDefault(course.CourseID, notRec)),
		line(t("课序号", "Seq"), orDefault(course.CourseSeq, notRec)),
		line(t("教师", "Teacher"), orDefault(course.Teacher, notRec)),
		line(t("学分", "Credits"), formatFloat(course.Credit)),
		line(t("学时", "Hours"), formatFloat(course.Hours)),
	}
	for _, part := range components.Wrap(t("考核方式：", "Assessment: ")+orDefault(course.ExamWay, t("教务未提供", "Not provided")), inner) {
		lines = append(lines, th.Body().Render(part))
	}
	for _, part := range components.Wrap(s.data.examBriefs[course.CourseID].Label(), inner) {
		lines = append(lines, th.Body().Render(part))
	}
	return components.Card{
		Icon:     th.Glyphs.Icons.Courses,
		Title:    t("课程详情", "Course Details"),
		Subtitle: fmt.Sprintf("%d / %d", s.win.Cursor+1, len(s.data.Courses)),
		Body:     strings.Join(lines, "\n"),
		Focused:  s.focus.Is(int(paneCourseDetail)),
		Width:    width,
		Height:   height,
	}.Render(th)
}

func formatFloat(value float64) string {
	if value == float64(int64(value)) {
		return fmt.Sprintf("%d", int64(value))
	}
	return fmt.Sprintf("%.1f", value)
}
