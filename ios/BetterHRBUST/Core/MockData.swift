#if DEBUG
import Foundation

enum MockData {
    static let studentNumber = "2401234567"
    static let password = "demo-password"
    static let captcha = "8316"
    static let casCaptcha = "2468"
    static let smsCode = "123456"

    static let profile = PersonalInfo(
        studentNumber: studentNumber,
        realName: "张演示",
        college: "计算机科学与技术学院",
        major: "软件工程",
        direction: "软件工程",
        studentType: "本科",
        grade: "2024",
        className: "软件2401",
        idCard: "2301**********1234",
        email: "demo.student@example.com",
        phone: "138****0000",
        address: "哈尔滨市南岗区学府路52号",
        postalCode: "150080",
        status: "在籍（注册）",
        photoUrl: "",
        changes: [StatusChange(type: "入学", date: "2024-09-01", reason: "新生报到", remark: "演示数据")]
    )

    static let courses: [CurrentCourseItem] = [
        CurrentCourseItem(courseId: "A080101", courseSeq: "01", courseName: "高等数学A", teacher: "李明", credit: 5, property: "必修", examWay: "考试", examType: "正常考试", timeAndPlace: "1-16周 西5-301"),
        CurrentCourseItem(courseId: "A080215", courseSeq: "02", courseName: "大学英语", teacher: "王芳", credit: 3, property: "必修", examWay: "考试", examType: "正常考试", timeAndPlace: "1-16周 东1-208"),
        CurrentCourseItem(courseId: "B120330", courseSeq: "01", courseName: "程序设计基础", teacher: "赵强", credit: 4, property: "必修", examWay: "考试", examType: "正常考试", timeAndPlace: "1-16周 计算机楼 402"),
        CurrentCourseItem(courseId: "B120418", courseSeq: "03", courseName: "离散数学", teacher: "陈晨", credit: 3.5, property: "必修", examWay: "考试", examType: "正常考试", timeAndPlace: "1-16周 西6-112"),
        CurrentCourseItem(courseId: "C210101", courseSeq: "01", courseName: "形势与政策", teacher: "刘洋", credit: 0.5, property: "必修", examWay: "考查", examType: "正常考试", timeAndPlace: "1-8周 报告厅"),
        CurrentCourseItem(courseId: "E330210", courseSeq: "08", courseName: "音乐鉴赏", teacher: "周宁", credit: 2, property: "任选", examWay: "考查", examType: "正常考试", timeAndPlace: "1-12周 艺术楼 101"),
        CurrentCourseItem(courseId: "A080188", courseSeq: "01", courseName: "大学物理实验", teacher: "孙伟", credit: 1.5, property: "必修", examWay: "考查", examType: "正常考试", timeAndPlace: "3-14周 物理楼 305")
    ]

    static let timetable = TimetableResult(
        cells: [
            cell("1-101", 1, 1, "高等数学A", "西5-301", "李明", "1-19周", 5),
            cell("2-102", 2, 1, "大学英语", "东1-208", "王芳", "1-19周", 3),
            cell("3-103", 3, 2, "程序设计基础", "计算机楼 402", "赵强", "1-19周", 4),
            cell("4-104", 4, 2, "离散数学", "西6-112", "陈晨", "1-19周", 3.5),
            cell("5-105", 5, 3, "高等数学A", "西5-301", "李明", "1-19周", 5),
            cell("1-106", 1, 3, "程序设计基础", "计算机楼 402", "赵强", "1-19周", 4),
            cell("2-107", 2, 4, "大学物理实验", "物理楼 305", "孙伟", "3-19周", 1.5),
            cell("3-108", 3, 4, "形势与政策", "报告厅", "刘洋", "1-19周", 0.5),
            cell("4-109", 4, 5, "音乐鉴赏", "艺术楼 101", "周宁", "1-19周", 2),
            cell("5-110", 5, 1, "大学英语", "东1-208", "王芳", "1-19周", 3),
            cell("5-111", 5, 2, "程序设计基础", "计算机楼 402", "赵强", "1-19周", 4)
        ],
        unarranged: [
            UnarrangedCourse(courseId: "P10001", courseName: "军事训练", courseSeq: "01", teacher: "武装部", mergeClass: "软件2401", weeks: "1-2周", day: "", location: "体育场")
        ]
    )

    static let scores: [ScoreItem] = [
        score("2024", "秋", "A080101", "高等数学A", "92", 5, "必修", "学业课"),
        score("2024", "秋", "A080215", "大学英语", "86", 3, "必修", "学业课"),
        score("2024", "秋", "B120330", "程序设计基础", "95", 4, "必修", "学业课"),
        score("2024", "秋", "B120418", "离散数学", "78", 3.5, "必修", "学业课"),
        score("2024", "秋", "C210101", "形势与政策", "合格", 0.5, "必修", "学业课"),
        score("2024", "秋", "E330210", "音乐鉴赏", "优秀", 2, "任选", "E类"),
        score("2024", "秋", "A330101", "中国近现代史纲要", "88", 3, "必修", "学业课"),
        score("2025", "春", "B120501", "数据结构", "90", 4, "必修", "学业课"),
        score("2025", "春", "B120502", "计算机组成原理", "84", 3.5, "必修", "学业课"),
        score("2025", "春", "A080102", "高等数学B", "73", 4, "必修", "学业课"),
        score("2025", "春", "D120210", "Web前端开发", "91", 2, "限选", "专业方向选修"),
        score("2025", "春", "E330188", "书法鉴赏", "良好", 2, "任选", "E类"),
        score("2025", "春", "A120088", "线性代数", "58", 3, "必修", "学业课", examType: "正常考试", passed: false),
        score("2025", "秋", "A120088", "线性代数", "81", 3, "必修", "学业课", examType: "重修", passed: true)
    ]

    static var exams: [ExamItem] {
        var items = [
            ExamItem(courseId: "B120501", courseName: "数据结构", time: "2027-01-08 09:00-11:00", location: "西5-301 座位 12", property: "正常考试"),
            ExamItem(courseId: "B120502", courseName: "计算机组成原理", time: "2027-01-10 14:00-16:00", location: "东1-208 座位 07", property: "正常考试"),
            ExamItem(courseId: "A080102", courseName: "高等数学B", time: "2027-01-12 09:00-11:00", location: "西6-112 座位 21", property: "正常考试"),
            ExamItem(courseId: "A120088", courseName: "线性代数", time: "2026-11-20 09:00-11:00", location: "西5-220 座位 03", property: "重修")
        ]
        for i in items.indices { AcademicParsers.refreshCountdown(&items[i]) }
        return items
    }

    static let curriculum = CurriculumPlanResult(
        groups: [
            CurriculumGroup(id: "g1", name: "通识必修", property: "必修", requiredCredits: 38, requiredCourses: 12, courses: [
                PlanCourseDetail(code: "A080101", name: "高等数学A", credit: 5, hours: 80, property: "必修"),
                PlanCourseDetail(code: "A080215", name: "大学英语", credit: 3, hours: 48, property: "必修")
            ]),
            CurriculumGroup(id: "g2", name: "专业必修", property: "必修", requiredCredits: 52, requiredCourses: 16, courses: [
                PlanCourseDetail(code: "B120330", name: "程序设计基础", credit: 4, hours: 64, property: "必修"),
                PlanCourseDetail(code: "B120501", name: "数据结构", credit: 4, hours: 64, property: "必修")
            ]),
            CurriculumGroup(id: "g3", name: "专业方向选修", property: "限选", requiredCredits: 10, requiredCourses: 4, courses: [
                PlanCourseDetail(code: "D120210", name: "Web前端开发", credit: 2, hours: 32, property: "限选"),
                PlanCourseDetail(code: "D120211", name: "移动应用开发", credit: 2, hours: 32, property: "限选"),
                PlanCourseDetail(code: "D120212", name: "软件测试", credit: 2, hours: 32, property: "限选"),
                PlanCourseDetail(code: "D120213", name: "云计算基础", credit: 2, hours: 32, property: "限选")
            ]),
            CurriculumGroup(id: "g4", name: "通识选修", property: "任选", requiredCredits: 8, requiredCourses: 4, courses: [
                PlanCourseDetail(code: "E330210", name: "音乐鉴赏", credit: 2, hours: 32, property: "任选")
            ]),
            CurriculumGroup(id: "sum", name: "总计", property: "", requiredCredits: 160, requiredCourses: 0, courses: [])
        ],
        totalRequiredCredits: 160
    )

    static let notices = [
        NoticeItem(id: "n1", title: "关于2026-2027学年秋季学期期末考试安排的通知", content: "请同学们按时参加期末考试，携带学生证。本条为演示数据。", date: "2026-12-18"),
        NoticeItem(id: "n2", title: "教学运行周次说明", content: "本学期共 19 教学周。演示数据仅用于离线展示。", date: "2026-09-01")
    ]

    static let portalNotices = [
        PortalListItem(articleId: "1002", columnId: "354", title: "关于做好2026-2027学年寒假教学安排的通知", date: "2026-12-16", href: "info.do?articleId=1002", external: false, column: "教务公告"),
        PortalListItem(articleId: "1004", columnId: "354", title: "关于开展期末本科教学质量评价工作的通知", date: "2026-12-12", href: "info.do?articleId=1004", external: false, column: "教务公告"),
        PortalListItem(articleId: "1005", columnId: "354", title: "2026年下半年全国大学英语四、六级考试考生须知", date: "2026-12-08", href: "info.do?articleId=1005", external: false, column: "教务公告"),
        PortalListItem(articleId: "1006", columnId: "354", title: "关于2027年春季学期教材选用与征订的通知", date: "2026-12-02", href: "info.do?articleId=1006", external: false, column: "教务公告")
    ]

    static let portalNews = [
        PortalListItem(articleId: "1001", columnId: "355", title: "教务处召开期末教学运行与考风建设工作会议", date: "2026-12-20", href: "info.do?articleId=1001", external: false, column: "教学新闻"),
        PortalListItem(articleId: "1003", columnId: "355", title: "我校学子在国际大学生程序设计竞赛中斩获金奖", date: "2026-12-10", href: "info.do?articleId=1003", external: true, column: "教学新闻"),
        PortalListItem(articleId: "1007", columnId: "355", title: "本科教育教学审核评估整改推进会顺利召开", date: "2026-12-05", href: "info.do?articleId=1007", external: false, column: "教学新闻")
    ]

    static let portalAchievements = [
        PortalListItem(articleId: "1008", columnId: "3981", title: "我校新增 3 门国家级一流本科课程", date: "2026-11-28", href: "info.do?articleId=1008", external: false, column: "教学成果")
    ]

    static let portalInnovation = [
        PortalListItem(articleId: "1009", columnId: "4055", title: "2026年大学生创新创业训练计划结题验收通知", date: "2026-11-21", href: "info.do?articleId=1009", external: false, column: "创新创业")
    ]

    static let portalHot = [
        PortalListItem(articleId: "1010", columnId: "353", title: "教务处开展本科人才培养方案修订专题调研", date: "2026-11-18", href: "info.do?articleId=1010", external: false, column: "关于教务处")
    ]

    static let portalFiles = [
        PortalListItem(articleId: "2001", columnId: "444", title: "学生证补办流程", date: "2026-10-09", href: "info.do?articleId=2001", external: false, column: "学生证与缓考"),
        PortalListItem(articleId: "2002", columnId: "444", title: "缓考申请表", date: "2026-10-09", href: "info.do?articleId=2002", external: false, column: "学生证与缓考"),
        PortalListItem(articleId: "2003", columnId: "442", title: "本科课程教学大纲编写模板（2026版）", date: "2026-09-18", href: "info.do?articleId=2003", external: false, column: "教学大纲模板")
    ]

    static let classrooms = [
        ClassroomRoom(name: "西5-301", occupancy: [ClassroomOccupancy(day: 1, start: 1, span: 2, type: "course"), ClassroomOccupancy(day: 1, start: 5, span: 2, type: "course")], roomType: "多媒体教室", seats: 120),
        ClassroomRoom(name: "西5-302", occupancy: [], roomType: "普通教室", seats: 80),
        ClassroomRoom(name: "西5-303", occupancy: [ClassroomOccupancy(day: 1, start: 3, span: 2, type: "course")], roomType: "多媒体教室", seats: 96),
        ClassroomRoom(name: "东1-208", occupancy: [ClassroomOccupancy(day: 1, start: 1, span: 2, type: "exam")], roomType: "多媒体教室", seats: 150),
        ClassroomRoom(name: "计算机楼402", occupancy: [ClassroomOccupancy(day: 3, start: 3, span: 2, type: "course")], roomType: "机房", seats: 60)
    ]

    static let classroomOptions = ClassroomQueryOptions(
        areas: [ClassroomOption(value: "1", label: "南岗校区"), ClassroomOption(value: "2", label: "江北校区")],
        buildings: [ClassroomOption(value: "x5", label: "西5教学楼"), ClassroomOption(value: "d1", label: "东1教学楼")],
        weeks: (1...19).map { ClassroomOption(value: "\($0)", label: "第\($0)周") },
        days: (1...7).map { ClassroomOption(value: "\($0)", label: TimetableLogic.dayNames[$0 - 1]) }
    )

    static let courseLibrary = [
        CourseSearchItem(courseId: "B120501", courseSeq: "01", courseName: "数据结构", teacher: "赵强", credit: "4", college: "计算机科学与技术学院", hours: "64", examWay: "考试"),
        CourseSearchItem(courseId: "B120880", courseSeq: "02", courseName: "操作系统", teacher: "吴迪", credit: "3.5", college: "计算机科学与技术学院", hours: "56", examWay: "考试"),
        CourseSearchItem(courseId: "A080101", courseSeq: "11", courseName: "高等数学A", teacher: "李明", credit: "5", college: "理学院", hours: "80", examWay: "考试"),
        CourseSearchItem(courseId: "E330210", courseSeq: "08", courseName: "音乐鉴赏", teacher: "周宁", credit: "2", college: "艺术学院", hours: "32", examWay: "考查")
    ]

    static let evaluations = [
        EvaluationTask(id: "e1", courseName: "数据结构", teacher: "赵强", status: "未评估", url: "", resultUrl: "", completed: false),
        EvaluationTask(id: "e2", courseName: "计算机组成原理", teacher: "吴迪", status: "未评估", url: "", resultUrl: "", completed: false),
        EvaluationTask(id: "e3", courseName: "高等数学B", teacher: "李明", status: "已评估", url: "", resultUrl: "", completed: true)
    ]

    static func article(for item: PortalListItem) -> PortalArticle {
        PortalArticle(
            title: item.title,
            date: item.date,
            body: "这是演示正文，用于离线展示教务动态与资料页面。\n\n原文标题：\(item.title)\n发布栏目：\(item.column)\n\n正式环境会从哈尔滨理工大学教务处门户实时读取完整正文与附件信息。",
            attachments: item.column.contains("缓考") || item.column.contains("模板") ? [PortalAttachment(name: "\(item.title)-附件.pdf", href: "https://jwzx.hrbust.edu.cn/homepage/")] : [],
            sourceUrl: "http://jwzx.hrbust.edu.cn/homepage/\(item.href)",
            views: "128",
            note: "当前展示为本地演示数据"
        )
    }

    private static func cell(_ id: String, _ day: Int, _ section: Int, _ name: String, _ location: String, _ teacher: String, _ weeks: String, _ credit: Double) -> TimetableCell {
        TimetableCell(id: id, courseId: id, day: day, sectionIndex: section, sectionLabel: "第\(section)大节", courseName: name, courseSeq: "01", location: location, teacher: teacher, weeks: weeks, hoursType: "讲课学时", credit: credit, rawLines: [name, location, teacher, weeks, "讲课学时"])
    }

    private static func score(_ year: String, _ term: String, _ id: String, _ name: String, _ score: String, _ credit: Double, _ property: String, _ group: String, examType: String = "正常考试", passed: Bool? = nil) -> ScoreItem {
        let value = GpaCalculator.parseScoreValue(score)
        let isPassed = passed ?? ((value.numeric ?? 60) >= 60 || ["合格", "优秀", "良好", "中等", "及格"].contains(score))
        return ScoreItem(year: year, term: term, courseId: id, courseName: name, courseSeq: "01", courseGroup: group, score: score, credit: credit, hours: Int(credit * 16), property: property, remark: examType == "重修" ? "重修" : "", examType: examType, passMark: isPassed ? "及格" : "不及格", passed: isPassed, pending: false)
    }
}
#endif
