package screens

import "github.com/Glassous/BetterHRBUST/tui/internal/ui"

// Registry 返回全部页面的注册表。
//
// 顺序同时决定侧栏顺序与数字键的映射（顺序必须与 ui.KeyMap.NavBindings 一致）：
// 1 概览 · 2 课表 · 3 成绩 · 4 考试 · 5 培养方案
// 6 公告 · 7 学籍 · 8 课程 · 9 登录与同步 · 0 诊断 · , 设置
//
// 新增页面只需在这里加一行——外壳的导航、命令面板、侧栏、页脚都会自动带上它。
func Registry() []ui.Entry {
	return []ui.Entry{
		{
			ID: ui.ScreenDashboard, Title: "概览", Key: "1",
			Aliases: []string{"dashboard", "summary", "home", "gaiklan", "概览"},
			Hint:    "今日课程 · 学业指标 · 近期考试",
			New:     NewDashboard,
		},
		{
			ID: ui.ScreenTimetable, Title: "课程表", Key: "2",
			Aliases: []string{"timetable", "schedule", "kebiao", "课表"},
			Hint:    "按周查看 · 大节/小节 · 未安排课程",
			New:     NewTimetable,
		},
		{
			ID: ui.ScreenScores, Title: "成绩与 GPA", Key: "3",
			Aliases: []string{"scores", "score", "gpa", "chengji", "成绩"},
			Hint:    "筛选 · 合并重修 · 学位与推免自检",
			New:     NewScores,
		},
		{
			ID: ui.ScreenExams, Title: "考试日程", Key: "4",
			Aliases: []string{"exams", "exam", "kaoshi", "考试"},
			Hint:    "考场 · 倒计时 · 时间窗口",
			New:     NewExams,
		},
		{
			ID: ui.ScreenPlan, Title: "培养方案", Key: "5",
			Aliases: []string{"plan", "program", "peiyang", "学分"},
			Hint:    "课组学分进度 · 候选课程",
			New:     NewPlan,
		},
		{
			ID: ui.ScreenNotices, Title: "教学公告", Key: "6",
			Aliases: []string{"notices", "notice", "gonggao", "公告"},
			Hint:    "按周查看 · 关键字搜索 · 全文",
			New:     NewNotices,
		},
		{
			ID: ui.ScreenProfile, Title: "学籍档案", Key: "7",
			Aliases: []string{"profile", "xueji", "学籍"},
			Hint:    "学籍信息（证件号等固定打码）· 异动记录",
			New:     NewProfile,
		},
		{
			ID: ui.ScreenCourses, Title: "课程名录", Key: "8",
			Aliases: []string{"courses", "course", "kecheng", "课程"},
			Hint:    "本学期修读课程 · 搜索",
			New:     NewCourses,
		},
		{
			ID: ui.ScreenSync, Title: "登录与同步", Key: "9",
			Aliases: []string{"sync", "login", "denglu", "tongbu", "登录", "同步"},
			Hint:    "在终端登录教务并同步数据",
			New:     NewSync,
		},
		{
			ID: ui.ScreenDoctor, Title: "诊断", Key: "0",
			Aliases: []string{"doctor", "check", "zhenduan", "检查"},
			Hint:    "数据完整性 · 路径 · 缓存键",
			New:     NewDoctor,
		},
		{
			ID: ui.ScreenSettings, Title: "设置", Key: ",",
			Aliases: []string{"settings", "config", "shezhi", "配置"},
			Hint:    "主题 · 界面 · AI 对话配置",
			New:     NewSettings,
		},
		{
			ID: ui.ScreenPortal, Title: "教务门户", Key: "p",
			Aliases: []string{"portal", "menhu", "news", "门户", "新闻"},
			Hint:    "免登录浏览教务公告 · 教学新闻 · 机构与制度 · 常用文档",
			New:     NewPortal,
		},
		{
			ID: ui.ScreenClassroom, Title: "空教室", Key: "o",
			Aliases: []string{"classroom", "room", "kongjiaoshi", "空教室", "自习"},
			Hint:    "按周与教学楼查询教室占用与连堂自习空档",
			New:     NewClassroom,
		},
		{
			ID: ui.ScreenSkillTest, Title: "等级考试", Key: "e",
			Aliases: []string{"skill", "cet", "ncre", "dengji", "四六级", "等级考试"},
			Hint:    "英语四六级与计算机等等级考试成绩",
			New:     NewSkillTest,
		},
		{
			ID: ui.ScreenProcess, Title: "教学进程", Key: "v",
			Aliases: []string{"process", "jiaoxue", "jincheng", "教学进程", "校历进程"},
			Hint:    "离线本科教学进程表 · 阶段拆解 · 自动匹配班级",
			New:     NewProcess,
		},
		{
			ID: ui.ScreenResources, Title: "资料查找", Key: "z",
			Aliases: []string{"resources", "resource", "ziliao", "资料", "下载"},
			Hint:    "离线教务处公开资料索引 · 分类与关键字检索",
			New:     NewResources,
		},
		{
			ID: ui.ScreenElective, Title: "选课中心", Key: "x",
			Aliases: []string{"elective", "xuanke", "选课"},
			Hint:    "选课状态 · 冲突热力预览 · 暂存单提交 · 全校开课",
			New:     NewElective,
		},
	}
}
