package campus

// 哈尔滨理工大学本科专业设置表（历史沿革）2025 年。
// 数据来源：教务处门户「专业设置」栏目（columnId=342）2025-06-29 发布的整表图片。
// 门户只提供图片，没有结构化数据，这里按截图逐行转录。
// 与 web 端 web/src/data/majors2025.js、Android 端 feature/portal/Majors2025.kt 完全一致，勿单端修改。

// Majors2025Title 是专业设置表弹窗标题。
const Majors2025Title = "哈尔滨理工大学本科专业设置表（历史沿革）2025 年"

// MajorRow 表示专业设置表中的一行；Honors 为「专业建设成果」符号，含义见 HonorLegend。
type MajorRow struct {
	No         int    `json:"no"`
	College    string `json:"college"`
	Code       string `json:"code"`
	Name       string `json:"name"`
	Honors     string `json:"honors"`
	Category   string `json:"category"`
	Discipline string `json:"discipline"`
	Year       string `json:"year"`
}

// Majors2025Rows 按原表顺序列出全部本科专业。
var Majors2025Rows = []MajorRow{
	{No: 1, College: "机械动力工程学院", Code: "080202", Name: "机械设计制造及其自动化", Honors: "★☆◆◇■□▲", Category: "机械类", Discipline: "工学", Year: "1958"},
	{No: 2, College: "机械动力工程学院", Code: "080204", Name: "机械电子工程", Honors: "□▲", Category: "机械类", Discipline: "工学", Year: "1993"},
	{No: 3, College: "机械动力工程学院", Code: "080205", Name: "工业设计", Honors: "□", Category: "机械类", Discipline: "工学", Year: "1986"},
	{No: 4, College: "机械动力工程学院", Code: "080207", Name: "车辆工程", Honors: "▲■□", Category: "机械类", Discipline: "工学", Year: "2007"},
	{No: 5, College: "机械动力工程学院", Code: "080501", Name: "能源与动力工程", Honors: "☆□", Category: "能源动力类", Discipline: "工学", Year: "1984"},
	{No: 6, College: "机械动力工程学院", Code: "080218T", Name: "智能交互设计", Honors: "", Category: "机械类", Discipline: "工学", Year: "2024"},
	{No: 7, College: "机械动力工程学院", Code: "080213T", Name: "智能制造工程（荣成学院）", Honors: "", Category: "机械类", Discipline: "工学", Year: "2020"},
	{No: 8, College: "机械动力工程学院", Code: "080203", Name: "材料成型及控制工程", Honors: "☆▲□", Category: "机械类", Discipline: "工学", Year: "1990"},
	{No: 9, College: "材料科学与工程学院", Code: "080402", Name: "材料物理", Honors: "", Category: "材料类", Discipline: "理学", Year: "1998"},
	{No: 10, College: "材料科学与工程学院", Code: "080403", Name: "材料化学", Honors: "□▲", Category: "材料类", Discipline: "工学", Year: "1999"},
	{No: 11, College: "材料科学与工程学院", Code: "080405", Name: "金属材料工程", Honors: "★☆◇○■□▲", Category: "材料类", Discipline: "工学", Year: "1956"},
	{No: 12, College: "材料科学与工程学院", Code: "080406", Name: "无机非金属材料工程", Honors: "☆□▲■", Category: "材料类", Discipline: "工学", Year: "1993"},
	{No: 13, College: "材料科学与工程学院", Code: "080407", Name: "高分子材料与工程", Honors: "★☆□■▲", Category: "材料类", Discipline: "工学", Year: "1958"},
	{No: 14, College: "材料科学与工程学院", Code: "080414T", Name: "新能源材料与器件", Honors: "", Category: "材料类", Discipline: "工学", Year: "2017"},
	{No: 15, College: "材料科学与工程学院", Code: "081301", Name: "化学工程与工艺", Honors: "☆■□▲", Category: "化工与制药类", Discipline: "工学", Year: "1996"},
	{No: 16, College: "材料科学与工程学院", Code: "081302", Name: "制药工程", Honors: "□", Category: "化工与制药类", Discipline: "工学", Year: "2004"},
	{No: 17, College: "材料科学与工程学院", Code: "082502", Name: "环境工程", Honors: "☆□▲■", Category: "环境科学与工程类", Discipline: "工学", Year: "2002"},
	{No: 18, College: "材料科学与工程学院", Code: "080418T", Name: "光电信息材料与器件", Honors: "", Category: "材料类", Discipline: "工学", Year: "2024"},
	{No: 19, College: "材料科学与工程学院", Code: "082701", Name: "食品科学与工程（荣成学院）", Honors: "", Category: "食品科学与工程类", Discipline: "工学", Year: "2015"},
	{No: 20, College: "材料科学与工程学院", Code: "080504T", Name: "储能科学与工程", Honors: "", Category: "能源动力类", Discipline: "工学", Year: "2023"},
	{No: 21, College: "电气与电子工程学院", Code: "080601", Name: "电气工程及其自动化", Honors: "★☆●■□▲", Category: "电气类", Discipline: "工学", Year: "1958"},
	{No: 22, College: "电气与电子工程学院", Code: "080702", Name: "电子科学与技术", Honors: "☆◆□", Category: "电子信息类", Discipline: "工学", Year: "1994"},
	{No: 23, College: "电气与电子工程学院", Code: "080604T", Name: "电气工程与智能控制（荣成学院）", Honors: "", Category: "电气类", Discipline: "工学", Year: "2020"},
	{No: 24, College: "电气与电子工程学院", Code: "080717T", Name: "人工智能", Honors: "", Category: "电子信息类", Discipline: "工学", Year: "2022"},
	{No: 25, College: "自动化学院", Code: "080801", Name: "自动化", Honors: "☆◆■□▲", Category: "自动化类", Discipline: "工学", Year: "1974"},
	{No: 26, College: "自动化学院", Code: "080803T", Name: "机器人工程", Honors: "", Category: "自动化类", Discipline: "工学", Year: "2018"},
	{No: 27, College: "自动化学院", Code: "080710T", Name: "集成电路设计与集成系统", Honors: "■□", Category: "电子信息类", Discipline: "工学", Year: "2004"},
	{No: 28, College: "计算机科学与技术学院", Code: "080901", Name: "计算机科学与技术", Honors: "★☆■□▲", Category: "计算机类", Discipline: "工学", Year: "1977"},
	{No: 29, College: "计算机科学与技术学院", Code: "080902", Name: "软件工程", Honors: "☆○◇■□▲", Category: "计算机类", Discipline: "工学", Year: "2004"},
	{No: 30, College: "计算机科学与技术学院", Code: "080903", Name: "网络工程", Honors: "■□", Category: "计算机类", Discipline: "工学", Year: "2004"},
	{No: 31, College: "计算机科学与技术学院", Code: "080905", Name: "物联网工程", Honors: "", Category: "计算机类", Discipline: "工学", Year: "2010"},
	{No: 32, College: "计算机科学与技术学院", Code: "080910T", Name: "数据科学与大数据技术", Honors: "", Category: "计算机类", Discipline: "工学", Year: "2018"},
	{No: 33, College: "计算机科学与技术学院", Code: "080911TK", Name: "网络空间安全", Honors: "", Category: "计算机类", Discipline: "工学", Year: "2022"},
	{No: 34, College: "计算机科学与技术学院", Code: "080301", Name: "测控技术与仪器", Honors: "★☆◇■□▲", Category: "仪器类", Discipline: "工学", Year: "1950"},
	{No: 35, College: "测控技术与通信工程学院", Code: "080701", Name: "电子信息工程", Honors: "☆■□▲", Category: "电子信息类", Discipline: "工学", Year: "1993"},
	{No: 36, College: "测控技术与通信工程学院", Code: "080703", Name: "通信工程", Honors: "□", Category: "电子信息类", Discipline: "工学", Year: "2000"},
	{No: 37, College: "测控技术与通信工程学院", Code: "080705", Name: "光电信息科学与工程", Honors: "□", Category: "电子信息类", Discipline: "理学", Year: "2002"},
	{No: 38, College: "测控技术与通信工程学院", Code: "082901", Name: "安全工程", Honors: "□▲", Category: "安全科学与工程类", Discipline: "工学", Year: "1992"},
	{No: 39, College: "测控技术与通信工程学院", Code: "080714T", Name: "电子信息科学与技术（荣成学院）", Honors: "", Category: "电子信息类", Discipline: "工学", Year: "2003"},
	{No: 40, College: "建筑工程学院", Code: "080102", Name: "工程力学", Honors: "", Category: "力学类", Discipline: "工学", Year: "2004"},
	{No: 41, College: "建筑工程学院", Code: "081001", Name: "土木工程", Honors: "□", Category: "土木类", Discipline: "工学", Year: "2005"},
	{No: 42, College: "建筑工程学院", Code: "082801", Name: "建筑学", Honors: "", Category: "建筑类", Discipline: "工学", Year: "2005"},
	{No: 43, College: "建筑工程学院", Code: "130310", Name: "动画（荣成学院）", Honors: "", Category: "戏剧与影视学类", Discipline: "艺术学", Year: "2006"},
	{No: 44, College: "建筑工程学院", Code: "130502", Name: "视觉传达设计（荣成学院）", Honors: "□", Category: "设计学类", Discipline: "艺术学", Year: "2012"},
	{No: 45, College: "建筑工程学院", Code: "130503", Name: "环境设计（荣成学院）", Honors: "", Category: "设计学类", Discipline: "艺术学", Year: "2012"},
	{No: 46, College: "建筑工程学院", Code: "130402", Name: "绘画", Honors: "", Category: "美术学类", Discipline: "艺术学", Year: "2006"},
	{No: 47, College: "建筑工程学院", Code: "130506", Name: "公共艺术", Honors: "", Category: "设计学类", Discipline: "艺术学", Year: "2013"},
	{No: 48, College: "建筑工程学院", Code: "130508", Name: "数字媒体艺术", Honors: "", Category: "设计学类", Discipline: "艺术学", Year: "2013"},
	{No: 49, College: "理学院", Code: "070102", Name: "信息与计算科学", Honors: "★☆◇■□", Category: "数学类", Discipline: "理学", Year: "1997"},
	{No: 50, College: "理学院", Code: "070202", Name: "应用物理学", Honors: "□", Category: "物理学类", Discipline: "理学", Year: "1978"},
	{No: 51, College: "理学院", Code: "071202", Name: "应用统计学", Honors: "□", Category: "统计学类", Discipline: "理学", Year: "2005"},
	{No: 52, College: "经济与管理学院", Code: "120102", Name: "信息管理与信息系统", Honors: "★☆■□", Category: "管理科学与工程类", Discipline: "管理学", Year: "1998"},
	{No: 53, College: "经济与管理学院", Code: "120202", Name: "市场营销", Honors: "■□", Category: "工商管理类", Discipline: "管理学", Year: "1994"},
	{No: 54, College: "经济与管理学院", Code: "120206", Name: "人力资源管理", Honors: "■□", Category: "工商管理类", Discipline: "管理学", Year: "1997"},
	{No: 55, College: "经济与管理学院", Code: "020301K", Name: "金融学", Honors: "□", Category: "金融学类", Discipline: "经济学", Year: "2000"},
	{No: 56, College: "经济与管理学院", Code: "020401", Name: "国际经济与贸易", Honors: "□", Category: "经济与贸易类", Discipline: "经济学", Year: "1989"},
	{No: 57, College: "经济与管理学院", Code: "120201K", Name: "工商管理", Honors: "☆◇■□", Category: "工商管理类", Discipline: "管理学", Year: "1982"},
	{No: 58, College: "经济与管理学院", Code: "120203K", Name: "会计学", Honors: "", Category: "工商管理类", Discipline: "管理学", Year: "1989"},
	{No: 59, College: "经济与管理学院", Code: "120204", Name: "财务管理（荣成学院）", Honors: "", Category: "工商管理类", Discipline: "管理学", Year: "2012"},
	{No: 60, College: "经济与管理学院", Code: "120803T", Name: "跨境电子商务（荣成学院）", Honors: "", Category: "电子商务类", Discipline: "管理学", Year: "2022"},
	{No: 61, College: "经济与管理学院", Code: "120901K", Name: "旅游管理（荣成学院）", Honors: "", Category: "旅游管理类", Discipline: "管理学", Year: "2001"},
	{No: 62, College: "经济与管理学院", Code: "120604T", Name: "供应链管理（荣成学院）", Honors: "", Category: "物流管理与工程类", Discipline: "管理学", Year: "2024"},
	{No: 63, College: "外国语学院", Code: "050103", Name: "汉语国际教育", Honors: "", Category: "中国语言文学类", Discipline: "文学", Year: "2010"},
	{No: 64, College: "外国语学院", Code: "050201", Name: "英语", Honors: "☆□■", Category: "外国语言文学类", Discipline: "文学", Year: "1996"},
	{No: 65, College: "外国语学院", Code: "050202", Name: "俄语", Honors: "□■", Category: "外国语言文学类", Discipline: "文学", Year: "2004"},
	{No: 66, College: "外国语学院", Code: "050207", Name: "日语", Honors: "□■", Category: "外国语言文学类", Discipline: "文学", Year: "1985"},
	{No: 67, College: "外国语学院", Code: "050209", Name: "朝鲜语（荣成学院）", Honors: "", Category: "外国语言文学类", Discipline: "文学", Year: "2008"},
	{No: 68, College: "外国语学院", Code: "050262", Name: "商务英语（荣成学院）", Honors: "", Category: "外国语言文学类", Discipline: "文学", Year: "2014"},
	{No: 69, College: "马克思主义学院", Code: "010101", Name: "哲学", Honors: "", Category: "哲学类", Discipline: "哲学", Year: "2010"},
	{No: 70, College: "马克思主义学院", Code: "030101K", Name: "法学", Honors: "□", Category: "法学类", Discipline: "法学", Year: "1999"},
}

// HonorLegendEntry 解释一个专业建设成果符号（与教务处原表图例一致）。
type HonorLegendEntry struct {
	Symbol string `json:"symbol"`
	Label  string `json:"label"`
}

// HonorLegend 是专业建设成果符号图例。
var HonorLegend = []HonorLegendEntry{
	{Symbol: "★", Label: "十二五国家级特色专业"},
	{Symbol: "☆", Label: "十二五省级重点专业"},
	{Symbol: "●", Label: "国家级专业综合改革试点"},
	{Symbol: "▲", Label: "工程教育专业认证通过专业"},
	{Symbol: "◇", Label: "省级卓越工程师实施专业"},
	{Symbol: "■", Label: "国家级一流本科专业建设点"},
	{Symbol: "□", Label: "省级一流本科专业建设点"},
	{Symbol: "○", Label: "省级专业综合改革试点"},
	{Symbol: "◆", Label: "国家级卓越工程师实施专业"},
}

// Majors2025Summary 与原表底部「合计」一致。
var Majors2025Summary = struct {
	Total       int
	Honors      int
	Disciplines int
	UpdatedYear string
}{
	Total:       len(Majors2025Rows),
	Honors:      32,
	Disciplines: 8,
	UpdatedYear: "2025",
}
