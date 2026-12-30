package screens

import (
	"github.com/Glassous/BetterHRBUST/tui/internal/i18n"
	"github.com/Glassous/BetterHRBUST/tui/internal/ui"
)

// Registry 返回全部页面的注册表。
func Registry() []ui.Entry {
	return RegistryForLocale(i18n.ZhCN)
}

// RegistryForLocale 返回按语言本地化的页面注册表。
//
// 顺序同时决定侧栏顺序与数字键的映射（顺序必须与 ui.KeyMap.NavBindings 一致）：
// 1 概览 · 2 课表 · 3 成绩 · 4 考试 · 5 培养方案
// 6 公告 · 7 学籍 · 8 课程 · 9 登录与同步 · 0 诊断 · , 设置
func RegistryForLocale(locale string) []ui.Entry {
	t := func(zh, en string) string { return i18n.Text(locale, zh, en) }
	return []ui.Entry{
		{
			ID: ui.ScreenDashboard, Title: t("概览", "Overview"), Key: "1",
			Aliases: []string{"dashboard", "summary", "home", "gaiklan", "概览"},
			Hint:    t("今日课程 · 学业指标 · 近期考试", "Today's classes · Academic metrics · Upcoming exams"),
			New:     NewDashboard,
		},
		{
			ID: ui.ScreenTimetable, Title: t("课程表", "Timetable"), Key: "2",
			Aliases: []string{"timetable", "schedule", "kebiao", "课表"},
			Hint:    t("按周查看 · 大节/小节 · 未安排课程", "Weekly grid · Blocks/periods · Unscheduled courses"),
			New:     NewTimetable,
		},
		{
			ID: ui.ScreenScores, Title: t("成绩与 GPA", "Grades & GPA"), Key: "3",
			Aliases: []string{"scores", "score", "gpa", "chengji", "成绩"},
			Hint:    t("筛选 · 合并重修 · 学位与推免自检", "Filter · Merge retakes · Degree & recommendation check"),
			New:     NewScores,
		},
		{
			ID: ui.ScreenExams, Title: t("考试日程", "Exams"), Key: "4",
			Aliases: []string{"exams", "exam", "kaoshi", "考试"},
			Hint:    t("考场 · 倒计时 · 时间窗口", "Rooms · Countdowns · Time window"),
			New:     NewExams,
		},
		{
			ID: ui.ScreenPlan, Title: t("培养方案", "Curriculum"), Key: "5",
			Aliases: []string{"plan", "program", "peiyang", "学分"},
			Hint:    t("课组学分进度 · 候选课程", "Course group credit progress · Candidates"),
			New:     NewPlan,
		},
		{
			ID: ui.ScreenNotices, Title: t("教学公告", "Notices"), Key: "6",
			Aliases: []string{"notices", "notice", "gonggao", "公告"},
			Hint:    t("按周查看 · 关键字搜索 · 全文", "Weekly view · Keyword search · Full text"),
			New:     NewNotices,
		},
		{
			ID: ui.ScreenProfile, Title: t("学籍档案", "Enrollment"), Key: "7",
			Aliases: []string{"profile", "xueji", "学籍"},
			Hint:    t("学籍信息（证件号等固定打码）· 异动记录", "Enrollment record (IDs redacted) · Status changes"),
			New:     NewProfile,
		},
		{
			ID: ui.ScreenCourses, Title: t("课程名录", "Courses"), Key: "8",
			Aliases: []string{"courses", "course", "kecheng", "课程"},
			Hint:    t("本学期修读课程 · 搜索", "Current term courses · Search"),
			New:     NewCourses,
		},
		{
			ID: ui.ScreenSync, Title: t("登录与同步", "Sign In / Sync"), Key: "9",
			Aliases: []string{"sync", "login", "denglu", "tongbu", "登录", "同步"},
			Hint:    t("在终端登录教务并同步数据", "Sign in to Academic Portal and sync data"),
			New:     NewSync,
		},
		{
			ID: ui.ScreenDoctor, Title: t("诊断", "Doctor"), Key: "0",
			Aliases: []string{"doctor", "check", "zhenduan", "检查"},
			Hint:    t("数据完整性 · 路径 · 缓存键", "Data integrity · Paths · Cache keys"),
			New:     NewDoctor,
		},
		{
			ID: ui.ScreenSettings, Title: t("设置", "Settings"), Key: ",",
			Aliases: []string{"settings", "config", "shezhi", "配置"},
			Hint:    t("主题 · 语言 · 界面 · AI 对话配置", "Theme · Language · Interface · AI Chat"),
			New:     NewSettings,
		},
		{
			ID: ui.ScreenLanguage, Title: t("语言", "Language"), Key: "",
			Aliases: []string{"language", "lang", "locale", "yuyan", "语言"},
			Hint:    t("切换界面显示语言（与桌面端共享 config.json）", "Change display language (shared config.json)"),
			New:     NewLanguage,
		},
		{
			ID: ui.ScreenPortal, Title: t("教务门户", "Portal"), Key: "p",
			Aliases: []string{"portal", "menhu", "news", "门户", "新闻"},
			Hint:    t("免登录浏览教务公告 · 教学新闻 · 机构与制度 · 常用文档", "Public portal notices · News · Policies · Docs"),
			New:     NewPortal,
		},
		{
			ID: ui.ScreenClassroom, Title: t("空教室", "Classrooms"), Key: "o",
			Aliases: []string{"classroom", "room", "kongjiaoshi", "空教室", "自习"},
			Hint:    t("按周与教学楼查询教室占用与连堂自习空档", "Available classrooms & free study slots"),
			New:     NewClassroom,
		},
		{
			ID: ui.ScreenSkillTest, Title: t("等级考试", "Skill Tests"), Key: "e",
			Aliases: []string{"skill", "cet", "ncre", "dengji", "四六级", "等级考试"},
			Hint:    t("英语四六级与计算机等等级考试成绩", "CET-4/6, NCRE and other skill test scores"),
			New:     NewSkillTest,
		},
		{
			ID: ui.ScreenProcess, Title: t("教学进程", "Calendar"), Key: "v",
			Aliases: []string{"process", "jiaoxue", "jincheng", "教学进程", "校历进程"},
			Hint:    t("离线本科教学进程表 · 阶段拆解 · 自动匹配班级", "Offline academic calendar & phase timeline"),
			New:     NewProcess,
		},
		{
			ID: ui.ScreenResources, Title: t("资料查找", "Resources"), Key: "z",
			Aliases: []string{"resources", "resource", "ziliao", "资料", "下载"},
			Hint:    t("离线教务处公开资料索引 · 分类与关键字检索", "Offline public resource index · Search"),
			New:     NewResources,
		},
		{
			ID: ui.ScreenElective, Title: t("选课中心", "Electives"), Key: "x",
			Aliases: []string{"elective", "xuanke", "选课"},
			Hint:    t("选课状态 · 冲突热力预览 · 暂存单提交 · 全校开课", "Elective status · Conflict preview · Cart"),
			New:     NewElective,
		},
	}
}
