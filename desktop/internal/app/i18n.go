package app

import (
	"strings"
	"time"

	"github.com/Glassous/BetterHRBUST/core/i18n"
)

// LanguagePreference returns the normalized saved language preference
// ("system", "zh-CN", or "en"). Empty/unknown values map to "system".
func (s *State) LanguagePreference() string {
	if s == nil {
		return i18n.PrefSystem
	}
	return i18n.NormalizePreference(s.Config.UI.Language)
}

// Locale returns the resolved active locale ("zh-CN" or "en") for this State.
func (s *State) Locale() string {
	return i18n.EffectiveLocale(s.LanguagePreference())
}

// T translates a key using the active locale, substituting {name} placeholders.
// It checks desktop-specific overrides first, then delegates to core/i18n.
func (s *State) T(key string, args ...string) string {
	return Translate(s.Locale(), key, args...)
}

// Translate looks up a localized string for the given locale.
// Desktop-specific keys live in desktopMessages; shared keys come from core/i18n.
func Translate(locale, key string, args ...string) string {
	resolved := i18n.ResolveTag(locale)
	var msg string
	var ok bool
	if m := desktopMessages[resolved]; m != nil {
		msg, ok = m[key]
	}
	if !ok {
		if m := desktopMessages[i18n.ZhCN]; m != nil {
			msg, ok = m[key]
		}
	}
	if !ok {
		return i18n.T(resolved, key, args...)
	}
	for i := 0; i+1 < len(args); i += 2 {
		msg = strings.ReplaceAll(msg, "{"+args[i]+"}", args[i+1])
	}
	return msg
}

// SetLanguage updates the language preference and persists it to config.json.
func (s *State) SetLanguage(pref string) {
	if s == nil {
		return
	}
	norm := i18n.NormalizePreference(pref)
	if s.Config.UI.Language == norm {
		return
	}
	s.Config.UI.Language = norm
	if s.DisableIO || s.Config.Path == "" {
		return
	}
	if err := s.Config.Save(); err != nil {
		s.Toast(s.T("desktop.settings.saveLanguageFailed", "error", err.Error()))
	}
}

// NavTitleForLocale returns the localized navigation title for the given locale.
func NavTitleForLocale(locale, navID string) string {
	key := "desktop.nav." + navID
	if navID == "" {
		key = "desktop.nav.dashboard"
	}
	if _, ok := desktopMessages[i18n.ZhCN][key]; !ok {
		key = "desktop.nav.dashboard"
	}
	return Translate(locale, key)
}

// NavTitle returns the localized navigation title for this State's locale.
func (s *State) NavTitle(navID string) string {
	return NavTitleForLocale(s.Locale(), navID)
}

// WeekdayShort returns Mon-Sun in en or 周一-周日 in zh-CN (day 1=Mon..7=Sun).
func WeekdayShort(locale string, day int) string {
	if day < 1 || day > 7 {
		return ""
	}
	return i18n.T(locale, "weekday."+string(rune('0'+day)))
}

// WeekLabel formats a teaching week label ("Week N" / "第 N 周").
func WeekLabel(locale string, week int) string {
	return i18n.T(locale, "week.number", "n", itoaInt(week))
}

// FormatDate formats a time.Time in unambiguous ISO YYYY-MM-DD format.
func FormatDate(t time.Time) string {
	if t.IsZero() {
		return ""
	}
	return t.Format("2006-01-02")
}

// CourseTypeLabel maps raw Chinese course property keywords to localized labels
// for display only (matching/parsing always uses raw strings).
func CourseTypeLabel(locale, raw string) string {
	if i18n.ResolveTag(locale) != i18n.En {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "必修":
		return i18n.T(locale, "courseType.required")
	case "限选":
		return i18n.T(locale, "courseType.restrictedElective")
	case "任选":
		return i18n.T(locale, "courseType.freeElective")
	default:
		return raw
	}
}

// GradeLevelLabel maps raw five-level grade labels to localized labels for display only.
func GradeLevelLabel(locale, raw string) string {
	if i18n.ResolveTag(locale) != i18n.En {
		return raw
	}
	switch strings.TrimSpace(raw) {
	case "优秀":
		return i18n.T(locale, "gradeLevel.excellent")
	case "良好":
		return i18n.T(locale, "gradeLevel.good")
	case "中等":
		return i18n.T(locale, "gradeLevel.fair")
	case "及格":
		return i18n.T(locale, "gradeLevel.pass")
	case "不及格":
		return i18n.T(locale, "gradeLevel.fail")
	default:
		return raw
	}
}

// LocalizedGuideStep returns the localized title and hint for a guide step.
func LocalizedGuideStep(locale string, step GuideStep) (title, hint string) {
	tKey := "desktop.guide." + step.ID + ".title"
	hKey := "desktop.guide." + step.ID + ".hint"
	if _, ok := desktopMessages[i18n.ZhCN][tKey]; ok {
		return Translate(locale, tKey), Translate(locale, hKey)
	}
	return step.Title, step.Hint
}

func itoaInt(n int) string {
	if n == 0 {
		return "0"
	}
	neg := n < 0
	if neg {
		n = -n
	}
	var buf [20]byte
	i := len(buf)
	for n > 0 {
		i--
		buf[i] = byte('0' + n%10)
		n /= 10
	}
	if neg {
		i--
		buf[i] = '-'
	}
	return string(buf[i:])
}

var desktopMessages = map[string]map[string]string{
	i18n.ZhCN: {
		// Nav titles
		"desktop.nav.dashboard":    "概览",
		"desktop.nav.timetable":    "课程表",
		"desktop.nav.academic":     "学业中心",
		"desktop.nav.exams":        "考试日程",
		"desktop.nav.elective":     "选课中心",
		"desktop.nav.plan":         "培养方案",
		"desktop.nav.courses":      "我的课程",
		"desktop.nav.portal":       "教务门户",
		"desktop.nav.notices":      "教学公告与校历",
		"desktop.nav.classrooms":   "空教室查询",
		"desktop.nav.evaluation":   "教学评教",
		"desktop.nav.process":      "本科教学进程",
		"desktop.nav.resources":    "资料查找",
		"desktop.nav.campus_sites": "校园服务",
		"desktop.nav.source_site":  "教务源站",
		"desktop.nav.nekohub":      "NekoHub",
		"desktop.nav.profile":      "学籍档案",
		"desktop.nav.settings":     "设置",
		"desktop.nav.language":     "语言",
		"desktop.nav.login":        "登录教务系统",

		// Sidebar groups & labels
		"desktop.sidebar.mainNav":       "主导航",
		"desktop.sidebar.group.common":  "常用",
		"desktop.sidebar.group.edu":     "教务",
		"desktop.sidebar.group.tools":   "教务工具",
		"desktop.sidebar.group.me":      "个人",
		"desktop.sidebar.online":        "在线",
		"desktop.sidebar.offline":       "离线",
		"desktop.sidebar.notLoggedIn":   "未登录",
		"desktop.sidebar.clickToLogin":  "点击登录教务",
		"desktop.sidebar.accountStatus": "用户账号状态",
		"desktop.sidebar.noticesShort":  "公告校历",
		"desktop.sidebar.processShort":  "教学进程",

		// Login
		"desktop.login.title":              "登录教务在线",
		"desktop.login.syncTitle":          "同步教务数据",
		"desktop.login.verifyTitle":        "验证教务账号",
		"desktop.login.accountTitle":       "教务账号",
		"desktop.login.offlineBrowse":      "离线浏览缓存",
		"desktop.login.openOfficial":       "浏览器访问教务网",
		"desktop.login.direct":             "校园网直连",
		"desktop.login.customBase":         "自定义教务地址",
		"desktop.login.checkingConn":       "正在检查连接…",
		"desktop.login.connected":          "已连接",
		"desktop.login.awaitingConn":       "等待完成连接",
		"desktop.login.checkingPortal":     "正在访问教务…",
		"desktop.login.portalReachable":    "教务可访问",
		"desktop.login.connOptions":        "连接选项",
		"desktop.login.collapseOptions":    "收起选项",

		// Guide
		"desktop.guide.openTitle":          "打开「{page}」",
		"desktop.guide.openHint":           "点亮起的导航项，或用下方按钮直接打开。",
		"desktop.guide.openHintCompact":    "用下方按钮打开这个页面，也可以稍后再看。",
		"desktop.guide.openBtn":            "打开{page}",
		"desktop.guide.assistantShortcut":  "  用 {shortcut} 开关助手。",
		"desktop.guide.syncHintOffline":    "登录教务后可手动刷新课表、成绩和考试；概览右上角的三点菜单可调整封面、开启莫奈取色或自定义主页。",
		"desktop.guide.syncHintOnline":     "点顶栏的「同步」按钮，随时刷新本地课表、成绩和考试；概览右上角的三点菜单可调整封面、开启莫奈取色或自定义主页。",
		"desktop.guide.syncHintCompact":    "概览右上角的三点菜单可调整封面、开启莫奈取色或自定义主页；登录后顶栏的「同步」按钮可刷新本地数据。",
		"desktop.guide.exit":               "退出导览",
		"desktop.guide.skipLater":          "稍后再看",
		"desktop.guide.prev":               "上一步",
		"desktop.guide.next":               "下一步",
		"desktop.guide.skip":               "跳过",
		"desktop.guide.finish":             "完成导览",
		"desktop.guide.sync.title":         "先看最近一次同步",
		"desktop.guide.sync.hint":          "概览右上角的三点菜单可调整封面、开启莫奈取色或自定义主页；顶栏的「同步」按钮可刷新本地课表、成绩和考试。",
		"desktop.guide.week.title":         "找到这周的课",
		"desktop.guide.week.hint":          "点周次跳到任意教学周，切换周视图与日视图。假期也能展开本学期课程表。",
		"desktop.guide.grades.title":       "查成绩与绩点",
		"desktop.guide.grades.hint":        "成绩单里可以筛选学期、合并重修。「等级考试」在同一页的另一个标签里。",
		"desktop.guide.calendar.title":     "把考试加入日历",
		"desktop.guide.calendar.hint":      "切换近期和全部考试，按需导出 .ics 文件，再用电脑上的日历打开。",
		"desktop.guide.room.title":         "找一间空教室",
		"desktop.guide.room.hint":          "选择校区、教学楼和时段，再点查询。星标可以记住常用教学楼。",
		"desktop.guide.evaluation.title":   "查看待评课程",
		"desktop.guide.evaluation.hint":    "先刷新评教任务，再选择课程加载问卷。请核对内容后自行提交。",
		"desktop.guide.community.title":    "走进 NekoHub",
		"desktop.guide.community.hint":     "在校园社区浏览资料。是否进行学生身份认证，由你决定。",
		"desktop.guide.assistant.title":    "按需开启 AI 助手",
		"desktop.guide.assistant.hint":     "点「配置 AI 助手」设置兼容接口。使用助手时，问题会发送至所选服务。",
		"desktop.guide.data.title":         "管理本地数据",
		"desktop.guide.data.hint":          "清理离线缓存会保留登录状态、手动调课与设置。以后可在设置中的「功能导览」重看导览。",

		// Settings
		"desktop.settings.title":              "设置",
		"desktop.settings.language":           "语言",
		"desktop.settings.languageHint":       "默认跟随系统语言；未支持的语言将回退至简体中文。",
		"desktop.settings.saveLanguageFailed": "保存语言设置失败：{error}",
		"desktop.settings.guideTitle":         "功能导览",
		"desktop.settings.guideDesc1":         "分步了解顶栏同步、课表、成绩、考试、校园工具与 AI 助手",
		"desktop.settings.guideDesc2":         "可随时重看，选配功能不必全部开启",
		"desktop.settings.startGuide":         "开始导览",
		"desktop.settings.aiTitle":            "AI 学业助手设置",
		"desktop.settings.aiReady":            "已就绪",
		"desktop.settings.aiNotReady":         "未就绪",
		"desktop.settings.aiModelSummary":     "OpenAI 兼容接口 · 当前模型：{model}",
		"desktop.settings.aiModelUnset":       "未指定模型",
		"desktop.settings.aiDesc":             "接口地址、模型、密钥、连接测试与出网说明",
		"desktop.settings.configAI":           "配置 AI 助手",
		"desktop.settings.appearanceTitle":    "外观与主题",
		"desktop.settings.themeMode":          "深浅外观模式",
		"desktop.settings.themeAuto":          "跟随系统",
		"desktop.settings.themeLight":         "浅色",
		"desktop.settings.themeDark":          "深色",
		"desktop.settings.colorStyle":         "颜色风格与莫奈取色",
		"desktop.settings.colorCurrent":       "当前：{source} · {variant}",
		"desktop.settings.colorSettings":      "具体风格设置",
		"desktop.settings.interfaceSettings":  "界面设置",
		"desktop.settings.campusTitle":        "教务系统连接与账号",
		"desktop.settings.baseLabel":          "教务在线地址",
		"desktop.settings.baseSupport":        "留空自动使用官方默认地址；校外访问推荐切换到「校外 aTrust」或填写反向代理地址",
		"desktop.settings.applyCustomBase":    "应用自定义地址",
		"desktop.settings.resetBase":          "恢复官方默认",
		"desktop.settings.logout":             "退出当前教务登录",
		"desktop.settings.gotoLogin":          "前往登录页",
		"desktop.settings.dataDir":            "共享数据目录（{source}）：{dir}",

		// Profile
		"desktop.profile.title":          "学籍档案",
		"desktop.profile.showFull":       "显示完整信息",
		"desktop.profile.maskPrivate":    "脱敏隐私信息",
		"desktop.profile.studentPhoto":   "学生照片",
		"desktop.profile.studentDefault": "学生",
		"desktop.profile.unsyncedName":   "未同步姓名",
		"desktop.profile.studentNo":      "学号：{id} · {type}",
		"desktop.profile.undergrad":      "本科生",
		"desktop.profile.academicInfo":   "院系与培养信息",
		"desktop.profile.college":        "学院",
		"desktop.profile.major":          "专业",
		"desktop.profile.direction":      "专业方向",
		"desktop.profile.grade":          "年级",
		"desktop.profile.class":          "行政班级",
		"desktop.profile.studentType":    "学生类别",
		"desktop.profile.status":         "学籍状态",
		"desktop.profile.unrecorded":     "未记录",
		"desktop.profile.privateMasked":  "证件与联系信息（打码保护）",
		"desktop.profile.privateFull":    "证件与联系信息（完整）",
		"desktop.profile.tagMasked":      "只读脱敏",
		"desktop.profile.tagFull":        "已显示完整信息",
		"desktop.profile.idCard":         "证件号码",
		"desktop.profile.phone":          "手机号码",
		"desktop.profile.email":          "电子邮箱",
		"desktop.profile.address":        "通讯地址",
		"desktop.profile.postalCode":     "邮政编码",
		"desktop.profile.changes":        "学籍异动记录",
		"desktop.profile.changeDefault":  "异动",
		"desktop.profile.unknownDate":    "未知日期",

		// About dialog
		"desktop.about.title":        "关于与开源许可",
		"desktop.about.subtitle":     "{copyright} · 开源第三方客户端，数据仅存本地",
		"desktop.about.repo":         "GitHub 仓库",
		"desktop.about.openLicenses": "许可声明与开源清单",
		"desktop.about.tabLicense":   "许可声明",
		"desktop.about.tabNotices":   "开源清单（{count} 项）",
		"desktop.about.tabContrib":   "Contributors",

		// AI
		"desktop.ai.proposalHint": "\n课表提案须由用户在客户端确认应用后才生效，生成提案后告知用户在卡片上核对。",

		// Academic / Timetable / Exams / Grade forecast
		"desktop.academic.allSemesters":   "全部学期",
		"desktop.forecast.currentCourse":  "本学期课程",
		"desktop.forecast.unknownItem":    "待反推项目",
	},
	i18n.En: {
		// Nav titles
		"desktop.nav.dashboard":    "Overview",
		"desktop.nav.timetable":    "Timetable",
		"desktop.nav.academic":     "Academics",
		"desktop.nav.exams":        "Exams",
		"desktop.nav.elective":     "Course Enrollment",
		"desktop.nav.plan":         "Academic Plan",
		"desktop.nav.courses":      "My Courses",
		"desktop.nav.portal":       "Portal",
		"desktop.nav.notices":      "Notices & Calendar",
		"desktop.nav.classrooms":   "Available Classrooms",
		"desktop.nav.evaluation":   "Course Evaluations",
		"desktop.nav.process":      "Academic Calendar",
		"desktop.nav.resources":    "Resources",
		"desktop.nav.campus_sites": "Campus Services",
		"desktop.nav.source_site":  "Official Portal",
		"desktop.nav.nekohub":      "NekoHub",
		"desktop.nav.profile":      "Enrollment Record",
		"desktop.nav.settings":     "Settings",
		"desktop.nav.language":     "Language",
		"desktop.nav.login":        "Academic Portal Sign In",

		// Sidebar groups & labels
		"desktop.sidebar.mainNav":       "Main navigation",
		"desktop.sidebar.group.common":  "General",
		"desktop.sidebar.group.edu":     "Academics",
		"desktop.sidebar.group.tools":   "Tools",
		"desktop.sidebar.group.me":      "Personal",
		"desktop.sidebar.online":        "Online",
		"desktop.sidebar.offline":       "Offline",
		"desktop.sidebar.notLoggedIn":   "Not signed in",
		"desktop.sidebar.clickToLogin":  "Sign in to Academic Portal",
		"desktop.sidebar.accountStatus": "Account status",
		"desktop.sidebar.noticesShort":  "Notices",
		"desktop.sidebar.processShort":  "Calendar",

		// Login
		"desktop.login.title":              "Academic Portal Sign In",
		"desktop.login.syncTitle":          "Syncing academic data",
		"desktop.login.verifyTitle":        "Verifying account",
		"desktop.login.accountTitle":       "Portal Account",
		"desktop.login.offlineBrowse":      "Browse Offline Cache",
		"desktop.login.openOfficial":       "Open Official Portal",
		"desktop.login.direct":             "Campus Direct",
		"desktop.login.customBase":         "Custom Portal URL",
		"desktop.login.checkingConn":       "Checking connection…",
		"desktop.login.connected":          "Connected",
		"desktop.login.awaitingConn":       "Waiting for connection",
		"desktop.login.checkingPortal":     "Connecting to portal…",
		"desktop.login.portalReachable":    "Portal reachable",
		"desktop.login.connOptions":        "Connection",
		"desktop.login.collapseOptions":    "Hide options",

		// Guide
		"desktop.guide.openTitle":          "Open \"{page}\"",
		"desktop.guide.openHint":           "Select the highlighted item, or use the button below.",
		"desktop.guide.openHintCompact":    "Use the button below to open this page, or revisit it later.",
		"desktop.guide.openBtn":            "Open {page}",
		"desktop.guide.assistantShortcut":  "  Toggle with {shortcut}.",
		"desktop.guide.syncHintOffline":    "Sign in to refresh timetable, grades, and exams manually. Use the menu on Overview to customize cover, Dynamic Color, or layout.",
		"desktop.guide.syncHintOnline":     "Click \"Sync\" in the top bar anytime to refresh local data. Use the menu on Overview to customize cover, Dynamic Color, or layout.",
		"desktop.guide.syncHintCompact":    "Use the menu on Overview to customize cover, Dynamic Color, or layout. Sign in to sync local data from the top bar.",
		"desktop.guide.exit":               "Exit Tour",
		"desktop.guide.skipLater":          "Later",
		"desktop.guide.prev":               "Previous",
		"desktop.guide.next":               "Next",
		"desktop.guide.skip":               "Skip",
		"desktop.guide.finish":             "Finish Tour",
		"desktop.guide.sync.title":         "Start with your latest sync",
		"desktop.guide.sync.hint":          "Use the menu on Overview to customize cover, Dynamic Color, or layout; click Sync in the top bar to refresh local data.",
		"desktop.guide.week.title":         "Check this week's classes",
		"desktop.guide.week.hint":          "Jump to any teaching week and switch between week and day views. Full semester timetable is available during breaks.",
		"desktop.guide.grades.title":       "Review grades & GPA",
		"desktop.guide.grades.hint":        "Filter grades by term and merge retakes. Proficiency exams are in the adjacent tab.",
		"desktop.guide.calendar.title":     "Add exams to your calendar",
		"desktop.guide.calendar.hint":      "Switch between upcoming and all exams, then export an .ics file for your calendar app.",
		"desktop.guide.room.title":         "Find an available classroom",
		"desktop.guide.room.hint":          "Choose campus, building, and period, then search. Star buildings you use often.",
		"desktop.guide.evaluation.title":   "Course evaluations",
		"desktop.guide.evaluation.hint":    "Refresh evaluation tasks, select a course to load the survey, review, and submit.",
		"desktop.guide.community.title":    "Explore NekoHub",
		"desktop.guide.community.hint":     "Browse community resources. Student verification is completely optional.",
		"desktop.guide.assistant.title":    "Set up AI Assistant",
		"desktop.guide.assistant.hint":     "Click \"Configure AI Assistant\" to set an OpenAI-compatible API. Queries are sent only to your chosen provider.",
		"desktop.guide.data.title":         "Manage local data",
		"desktop.guide.data.hint":          "Clearing offline cache keeps your session, manual edits, and settings. Replay this tour anytime from Settings.",

		// Settings
		"desktop.settings.title":              "Settings",
		"desktop.settings.language":           "Language",
		"desktop.settings.languageHint":       "Follows your system language by default; unsupported languages fall back to Simplified Chinese.",
		"desktop.settings.saveLanguageFailed": "Failed to save language setting: {error}",
		"desktop.settings.guideTitle":         "Feature Tour",
		"desktop.settings.guideDesc1":         "Step-by-step walkthrough of sync, timetable, grades, exams, tools, and AI assistant",
		"desktop.settings.guideDesc2":         "Replay anytime; optional features stay off unless you enable them",
		"desktop.settings.startGuide":         "Start Tour",
		"desktop.settings.aiTitle":            "AI Academic Assistant",
		"desktop.settings.aiReady":            "Ready",
		"desktop.settings.aiNotReady":         "Not Ready",
		"desktop.settings.aiModelSummary":     "OpenAI-compatible API · Model: {model}",
		"desktop.settings.aiModelUnset":       "No model selected",
		"desktop.settings.aiDesc":             "Endpoint, model, API key, connection test, and outbound policy",
		"desktop.settings.configAI":           "Configure AI Assistant",
		"desktop.settings.appearanceTitle":    "Appearance & Theme",
		"desktop.settings.themeMode":          "Appearance mode",
		"desktop.settings.themeAuto":          "System Default",
		"desktop.settings.themeLight":         "Light",
		"desktop.settings.themeDark":          "Dark",
		"desktop.settings.colorStyle":         "Color style & Dynamic Color",
		"desktop.settings.colorCurrent":       "Current: {source} · {variant}",
		"desktop.settings.colorSettings":      "Customize colors",
		"desktop.settings.interfaceSettings":  "Interface settings",
		"desktop.settings.campusTitle":        "Portal Connection & Account",
		"desktop.settings.baseLabel":          "Academic Portal URL",
		"desktop.settings.baseSupport":        "Leave blank for the official URL; switch to Off-Campus aTrust VPN or a reverse proxy when off campus",
		"desktop.settings.applyCustomBase":    "Apply Custom URL",
		"desktop.settings.resetBase":          "Reset to Default",
		"desktop.settings.logout":             "Sign Out",
		"desktop.settings.gotoLogin":          "Go to Sign In",
		"desktop.settings.dataDir":            "Shared data directory ({source}): {dir}",

		// Profile
		"desktop.profile.title":          "Enrollment Record",
		"desktop.profile.showFull":       "Show full details",
		"desktop.profile.maskPrivate":    "Mask private info",
		"desktop.profile.studentPhoto":   "Student photo",
		"desktop.profile.studentDefault": "Student",
		"desktop.profile.unsyncedName":   "Name not synced",
		"desktop.profile.studentNo":      "Student ID: {id} · {type}",
		"desktop.profile.undergrad":      "Undergraduate",
		"desktop.profile.academicInfo":   "Academic Details",
		"desktop.profile.college":        "School / College",
		"desktop.profile.major":          "Major",
		"desktop.profile.direction":      "Track",
		"desktop.profile.grade":          "Cohort",
		"desktop.profile.class":          "Class",
		"desktop.profile.studentType":    "Program",
		"desktop.profile.status":         "Enrollment Status",
		"desktop.profile.unrecorded":     "Unrecorded",
		"desktop.profile.privateMasked":  "ID & Contact Info (Masked)",
		"desktop.profile.privateFull":    "ID & Contact Info (Full)",
		"desktop.profile.tagMasked":      "Read-only masked",
		"desktop.profile.tagFull":        "Full info visible",
		"desktop.profile.idCard":         "ID Number",
		"desktop.profile.phone":          "Phone",
		"desktop.profile.email":          "Email",
		"desktop.profile.address":        "Address",
		"desktop.profile.postalCode":     "Postal Code",
		"desktop.profile.changes":        "Status Changes",
		"desktop.profile.changeDefault":  "Change",
		"desktop.profile.unknownDate":    "Unknown date",

		// About dialog
		"desktop.about.title":        "About & Open Source",
		"desktop.about.subtitle":     "{copyright} · Open-source third-party client, local-only data",
		"desktop.about.repo":         "GitHub Repository",
		"desktop.about.openLicenses": "Licenses & Notices",
		"desktop.about.tabLicense":   "License",
		"desktop.about.tabNotices":   "Open Source ({count})",
		"desktop.about.tabContrib":   "Contributors",

		// AI
		"desktop.ai.proposalHint": "\nTimetable proposals take effect only after the user confirms them on the card in the client. Remind the user to review the card after generating a proposal.",

		// Academic / Timetable / Exams / Grade forecast
		"desktop.academic.allSemesters":   "All Terms",
		"desktop.forecast.currentCourse":  "Current Term Course",
		"desktop.forecast.unknownItem":    "Item to Solve",
	},
}
