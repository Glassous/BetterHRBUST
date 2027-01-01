import Foundation

struct Credentials: Codable, Equatable {
    var username: String = ""
    var password: String = ""
}

struct StudentContext: Codable, Equatable {
    var studentId: String
    var year: String
    var term: String
    var courses: [CurrentCourseItem] = []
    var verifiedTerm: Bool? = nil
}

struct CurrentCourseItem: Codable, Equatable, Identifiable {
    var id: String { "\(courseId)-\(courseSeq)-\(courseName)" }
    var courseId: String
    var courseSeq: String
    var courseName: String
    var teacher: String
    var credit: Double
    var property: String
    var examWay: String
    var examType: String
    var timeAndPlace: String
}

struct PersonalInfo: Codable, Equatable {
    var studentNumber: String = ""
    var realName: String = ""
    var college: String = ""
    var major: String = ""
    var direction: String = ""
    var studentType: String = ""
    var grade: String = ""
    var className: String = ""
    var idCard: String = ""
    var email: String = ""
    var phone: String = ""
    var address: String = ""
    var postalCode: String = ""
    var status: String = ""
    var photoUrl: String = ""
    var changes: [StatusChange] = []
    // Older snapshots can contain the hard-coded status, without this marker.
    var statusKnown: Bool? = nil

    var verifiedStatus: String? {
        let value = status.trimmingCharacters(in: .whitespacesAndNewlines)
        return statusKnown == true && !value.isEmpty ? value : nil
    }
}

struct StatusChange: Codable, Equatable, Identifiable {
    var id: String { "\(type)-\(date)-\(reason)" }
    var type: String
    var date: String
    var reason: String
    var remark: String
}

struct TimetableResult: Codable, Equatable {
    var cells: [TimetableCell] = []
    var unarranged: [UnarrangedCourse] = []
    var completeGrid: Bool? = nil
    var verifiedScope: TimetableAcademicScope? = nil
    var syncPairID: String? = nil
}

struct TimetableCell: Codable, Equatable, Identifiable {
    var id: String
    var courseId: String
    var day: Int
    var sectionIndex: Int
    var sectionLabel: String
    var courseName: String
    var courseSeq: String
    var location: String
    var teacher: String
    var weeks: String
    var hoursType: String
    var credit: Double? = nil
    var rawLines: [String] = []
    var isCustomCourse: Bool = false
    var customCategory: String = ""
    var customTimeText: String = ""
    var customStartTime: String = ""
    var customEndTime: String = ""
    var note: String = ""
    var isRescheduled: Bool = false
    var rescheduleId: String = ""
    var originSummary: String = ""
    var isMovedOut: Bool = false
    var movedToLabel: String = ""
    var isCancelled: Bool = false
    var cancelledId: String = ""
    var isExam: Bool = false
    var examProperty: String = ""
    var examTimeText: String = ""
}

struct UnarrangedCourse: Codable, Equatable, Identifiable {
    var id: String { "\(courseId)-\(courseSeq)" }
    var courseId: String
    var courseName: String
    var courseSeq: String
    var teacher: String
    var mergeClass: String
    var weeks: String
    var day: String
    var location: String
}

struct CustomCourseEntry: Codable, Equatable, Identifiable {
    var id: String
    var courseName: String
    var location: String
    var teacher: String
    var day: Int
    var sectionIndex: Int
    var weeks: String
    var category: String
    var note: String
    var startTime: String
    var endTime: String
    var slotType: String? = nil
    var span: Int? = nil
}

struct TimetableRescheduleEntry: Codable, Equatable, Identifiable {
    var id: String
    var cellId: String
    var courseName: String
    var fromDay: Int
    var fromSection: Int
    var toDay: Int
    var toSection: Int
    var week: Int
    var targetWeek: Int? = nil
    var newLocation: String? = nil
    var newTeacher: String? = nil
    var note: String? = nil

    var effectiveTargetWeek: Int { targetWeek ?? week }
}

struct CancelledCourseEntry: Codable, Equatable, Identifiable {
    var id: String
    var cellId: String
    var courseName: String
    var week: Int
    var originDay: Int? = nil
    var originSection: Int? = nil
    var reason: String? = nil
}

struct TimetableOverridesPayload: Codable, Equatable {
    var reschedules: [TimetableRescheduleEntry] = []
    var customCourses: [CustomCourseEntry] = []
    var cancelledCourses: [CancelledCourseEntry] = []
}

struct ScoreResult: Codable, Equatable {
    var scores: [ScoreItem] = []
    var yearOptions: [YearOption] = []
}

struct YearOption: Codable, Equatable, Identifiable {
    var id: String { value }
    var value: String
    var label: String
}

struct ScoreItem: Codable, Equatable, Identifiable {
    var id: String { "\(year)-\(term)-\(courseId)-\(courseSeq)-\(examType)-\(score)" }
    var year: String
    var term: String
    var courseId: String
    var courseName: String
    var courseSeq: String = ""
    var courseGroup: String = ""
    var score: String
    var credit: Double
    var hours: Int = 0
    var property: String
    var remark: String = ""
    var examType: String = "正常考试"
    var passMark: String = ""
    var passed: Bool
    var pending: Bool = false
}

struct DedupedScore: Equatable, Identifiable {
    var id: String { item.id }
    var item: ScoreItem
    var recordCount: Int
    var isRetake: Bool
    var gradePoint: Double
}

struct DegreeStats: Equatable {
    var gpa: Double
    var courseCount: Int
    var requiredCredits: Double
    var earnedCredits: Double
    var allPassed: Bool
    var threshold: Double
    var qualified: Bool
    var gpaAvailable: Bool = false
}

struct RecommendPolicy: Equatable {
    var id: String; var title: String; var date: String; var reference: String
}

struct RecommendStats: Equatable {
    var gpa: Double?
    var courseCount: Int
    var allPassed: Bool?
    var retakeCount: Int
    var retakeLimit: Int?
    var qualified: Bool?
    var policy: RecommendPolicy? = nil
    var status: String = "rule-unknown"
    var confirmedCount: Int = 0
    var failedCount: Int = 0
    var pendingCount: Int = 0
    var unknownCount: Int = 0
    var retakeWithinLimit: Bool? { retakeLimit.map { retakeCount <= $0 } }
    var statusLabel: String {
        switch status {
        case "met": return L10n.t("当前两项符合", "Both criteria met")
        case "unmet": return L10n.t("有条件未满足", "Criteria not met")
        case "pending": return L10n.t("待确认", "Pending")
        default: return L10n.t("规则待确认", "Rule unconfirmed")
        }
    }
    var scopeLabel: String { policy?.title ?? L10n.t("未匹配学院细则 · 显示必修记录", "No college policy matched · Required courses shown") }
    var retakeText: String {
        courseCount == 0 && retakeCount == 0 ? "—" : retakeLimit.map {
            L10n.isEnglish ? "\(retakeCount)/\($0) courses" : "\(retakeCount)/\($0) 门"
        } ?? (L10n.isEnglish ? "\(retakeCount) courses" : "\(retakeCount) 门")
    }
    var passText: String {
        if failedCount > 0 { return L10n.isEnglish ? "\(failedCount) failed" : "\(failedCount) 门未通过" }
        if confirmedCount > 0 { return L10n.t("已确认的成绩均合格", "All confirmed grades passed") }
        return L10n.t("暂无已确认成绩", "No confirmed grades yet")
    }
}

struct RiskStats: Equatable {
    var failedCredits: Double
    var downgradeLine: Double
    var expelLine: Double
    var level: String
    var label: String
    var description: String
}

struct EarlyGradStats: Equatable {
    var gpa: Double
    var threshold: Double
    var qualified: Bool
}

struct ScoreStats: Equatable {
    var gpa: Double
    var weightedAvg: Double
    var totalCredits: Double
    var earnedCredits: Double
    var failedCount: Int
    var excellentRate: Double
    var failedCredits: Double
    var courseCount: Int
    var rawCourseCount: Int
    var dedupedCount: Int
    var retakeCount: Int
    var degree: DegreeStats
    var recommend: RecommendStats
    var risk: RiskStats
    var earlyGraduation: EarlyGradStats
    var gpaAvailable: Bool = false
    var gradedCourseCount: Int = 0
    var gradedCredits: Double = 0
}

struct CreditCategory: Equatable, Identifiable {
    var id: String { name }
    var name: String
    var property: String
    var required: Double
    var earned: Double
}

struct CreditsProgress: Equatable {
    var categories: [CreditCategory]
    var earnedTotal: Double
    var requiredTotal: Double
    var completionPercent: Int
    var requiredOnly: Bool
}

struct ExamItem: Codable, Equatable, Identifiable {
    var id: String { "\(courseId)-\(courseName)-\(time)" }
    var courseId: String
    var courseName: String
    var time: String
    var location: String
    var property: String
    var countdownDays: Int = 0
    var isUpcoming: Bool = true
    var isFinished: Bool = false
}

/// Complete history and its verification state are saved together in one atomic file.
struct ExamHistoryCache: Codable {
    var owner: String
    var records: [ExamItem]
    var complete: Bool

    func belongs(to account: String) -> Bool {
        !account.isEmpty && owner == account
    }
}

struct PlanCourseDetail: Codable, Equatable, Identifiable {
    var id: String { "\(code)-\(name)" }
    var code: String
    var name: String
    var credit: Double
    var hours: Int
    var property: String
}

struct CurriculumGroup: Codable, Equatable, Identifiable {
    var id: String
    var name: String
    var property: String
    var requiredCredits: Double
    var requiredCourses: Int
    var courses: [PlanCourseDetail]
    var requirementsKnown: Bool? = nil
}

struct CurriculumPlanResult: Codable, Equatable {
    var groups: [CurriculumGroup] = []
    var totalRequiredCredits: Double? = nil
}

struct ClassroomOption: Codable, Equatable, Identifiable, Hashable {
    var id: String { value }
    var value: String
    var label: String
}

struct ClassroomQueryOptions: Codable, Equatable {
    var areas: [ClassroomOption] = []
    var buildings: [ClassroomOption] = []
    var weeks: [ClassroomOption] = []
    var days: [ClassroomOption] = []
}

struct ClassroomOccupancy: Codable, Equatable {
    var day: Int
    var start: Int
    var span: Int
    var type: String
}

struct ClassroomRoom: Codable, Equatable, Identifiable {
    var id: String { name }
    var name: String
    var occupancy: [ClassroomOccupancy]
    var roomType: String = ""
    var seats: Int = 0
}

struct FreeClassroomSlot: Equatable, Identifiable {
    var id: String { "\(room)-\(day)-\(start)-\(span)" }
    var room: String
    var day: Int
    var start: Int
    var span: Int
}

/// Starts with all *reported* free periods for the selected room/day.
struct ClassroomSlotList {
    let minimum: Int
    let all: [FreeClassroomSlot]

    var matches: [FreeClassroomSlot] { all.filter { $0.span >= minimum } }
    var emptyDescription: String {
        if let longest = all.map(\.span).max(), longest > 0 {
            return L10n.isEnglish ? "Open slots, max \(longest)p" : "有空档，最长 \(longest) 节"
        }
        return L10n.t("未查到空档", "No open slots")
    }

    func visible(expanded: Bool) -> [FreeClassroomSlot] {
        let slots = matches
        return expanded ? slots : Array(slots.prefix(2))
    }

    static func label(_ slot: FreeClassroomSlot) -> String {
        if L10n.isEnglish {
            return slot.span == 1 ? "Period \(slot.start)" : "Periods \(slot.start)–\(slot.start + slot.span - 1)"
        }
        return slot.span == 1 ? "第 \(slot.start) 节" : "第 \(slot.start)–\(slot.start + slot.span - 1) 节"
    }
}

struct CourseSearchItem: Codable, Equatable, Identifiable {
    var id: String { "\(courseId)-\(courseSeq)-\(courseName)" }
    var courseId: String
    var courseSeq: String
    var courseName: String
    var teacher: String
    var credit: String
    var college: String
    var hours: String = ""
    var examWay: String = ""
}

struct NoticeItem: Codable, Equatable, Identifiable {
    var id: String
    var title: String
    var content: String
    var date: String
    var isRead: Bool = false
}

struct CalendarInfo: Codable, Equatable {
    var teachingWeeks: Int? = nil
    var currentWeek: Int? = nil
    var semesterName: String = ""
    var notices: [NoticeItem] = []
}

struct PortalListItem: Codable, Equatable, Identifiable {
    var id: String { articleId.isEmpty ? href : articleId }
    var articleId: String
    var columnId: String
    var title: String
    var date: String
    var href: String
    var external: Bool
    var column: String
}

struct PortalArticle: Codable, Equatable {
    var title: String
    var date: String
    var body: String
    var attachments: [PortalAttachment]
    var sourceUrl: String
    var views: String = ""
    var note: String = ""
}

struct PortalAttachment: Codable, Equatable, Identifiable {
    var id: String { href }
    var name: String
    var href: String
}

enum PortalCatalog {
    struct Column: Identifiable {
        var id: Int
        var name: String
        var per: Int
    }

    struct DownloadGroup: Identifiable {
        var id: Int
        var name: String
    }

    struct StaticPage: Identifiable {
        var id: String { key }
        var key: String
        var columnId: Int
        var name: String
        var summary: String
    }

    struct UsefulArticle: Identifiable {
        var id: String
        var title: String
        var tag: String
    }

    struct NativeEntry: Identifiable {
        var id: Int { moduleId }
        var moduleId: Int
        var name: String
        var description: String
        var note: String
        var icon: String
    }

    static let notices = Column(id: 354, name: "教务公告", per: 8)
    static let news = Column(id: 355, name: "教学新闻", per: 6)
    static let hot = Column(id: 353, name: "关于教务处", per: 4)
    static let achievements = Column(id: 3981, name: "教学成果", per: 4)
    static let innovation = Column(id: 4055, name: "创新创业", per: 6)
    static let downloadsColumnId = 344
    static let mailbox = "jwccz@hrbust.edu.cn"

    static let downloadGroups: [DownloadGroup] = [
        DownloadGroup(id: 442, name: "教学大纲模板"),
        DownloadGroup(id: 445, name: "竞赛与期刊"),
        DownloadGroup(id: 3508, name: "多媒体教室"),
        DownloadGroup(id: 3519, name: "实验室"),
        DownloadGroup(id: 443, name: "出国与四六级"),
        DownloadGroup(id: 3271, name: "网络教学平台"),
        DownloadGroup(id: 444, name: "学生证与缓考"),
        DownloadGroup(id: 2730, name: "成果奖励"),
        DownloadGroup(id: 2334, name: "毕业证明"),
        DownloadGroup(id: 2106, name: "调课动画"),
        DownloadGroup(id: 354, name: "考风通知")
    ]

    static let staticPages: [StaticPage] = [
        StaticPage(key: "org", columnId: 339, name: "组织机构", summary: "教务处科室设置与人员分工"),
        StaticPage(key: "duties", columnId: 340, name: "工作职责", summary: "各科室职责范围"),
        StaticPage(key: "flows", columnId: 341, name: "工作流程", summary: "常用业务办理流程"),
        StaticPage(key: "majors", columnId: 342, name: "专业设置", summary: "本科专业与学院分布"),
        StaticPage(key: "docs", columnId: 343, name: "管理文件", summary: "教学管理规章制度")
    ]

    static let usefulArticles: [UsefulArticle] = [
        UsefulArticle(id: "416", title: "校历及节假日安排", tag: "校历"),
        UsefulArticle(id: "3354", title: "新作息时间表", tag: "作息"),
        UsefulArticle(id: "3451", title: "教学工作要点（一）", tag: "要点"),
        UsefulArticle(id: "3452", title: "教学工作要点（二）", tag: "要点"),
        UsefulArticle(id: "3453", title: "教学工作要点（三）", tag: "要点")
    ]

    static var nativeEntries: [NativeEntry] {
        [
            NativeEntry(moduleId: 2050, name: L10n.t("学生选课", "Course Registration"), description: L10n.t("选课、退课与课节分组", "Add, drop, and section grouping"), note: L10n.t("非选课期进入会提示「现在不能选课」", "Outside the registration window the portal shows “Course registration is not open right now”"), icon: "checkmark.rectangle.stack"),
            NativeEntry(moduleId: 2090, name: L10n.t("等级考试报名", "Proficiency Exam Registration"), description: L10n.t("四六级等等级考试报名与取消", "CET-4/6 and other proficiency exam sign-up and cancellation"), note: L10n.t("报名条件与时间由考试通知决定", "Eligibility and dates follow the official exam notice"), icon: "doc.badge.plus"),
            NativeEntry(moduleId: 2010, name: L10n.t("重修重考报名", "Retake & Makeup Registration"), description: L10n.t("重修、重考、补考与缓考申请", "Retake, makeup exam, and deferred exam requests"), note: L10n.t("管理员同意后不可自行取消", "Cannot cancel yourself after an administrator approves"), icon: "arrow.triangle.2.circlepath"),
            NativeEntry(moduleId: 155, name: L10n.t("修改密码", "Change Password"), description: L10n.t("教务在线登录密码修改", "Change the Academic Portal sign-in password"), note: L10n.t("会真实修改账号密码，请谨慎操作", "This changes the real account password; proceed carefully"), icon: "key.fill")
        ]
    }

    static func nativeEntryPath(moduleId: Int) -> String {
        "accessModule.do?moduleId=\(moduleId)"
    }
}

struct EvaluationTask: Codable, Equatable, Identifiable {
    var id: String
    var courseName: String
    var teacher: String
    var status: String
    var url: String
    var resultUrl: String
    var completed: Bool
}

struct EvaluationForm: Equatable {
    var action: String
    var hidden: [String: String]
    var radios: [EvaluationRadio]
    var comments: [EvaluationComment]
}

struct EvaluationRadio: Equatable, Identifiable {
    var id: String { name }
    var name: String
    var label: String
    var options: [String]
    var selected: String
}

struct EvaluationComment: Equatable, Identifiable {
    var id: String { name }
    var name: String
    var label: String
    var value: String
}

struct TeachingProcessFile: Codable {
    var schemaVersion: Int
    var source: String
    var sourceUpdatedAt: String
    var updatedAt: String
    var patterns: [String]
    var semesters: [ProcessSemester]
    var warnings: [String]
}

struct ProcessSemester: Codable, Identifiable {
    var id: String
    var label: String
    var academicYear: String
    var term: Int
    var weeks: [ProcessWeek]
    var legend: [String]
    var campuses: [ProcessCampus]
}

struct ProcessWeek: Codable {
    var w: Int
    var mon: String
    var sun: String
}

struct ProcessCampus: Codable, Identifiable {
    var id: String { name }
    var name: String
    var classes: [ProcessClass]
}

struct ProcessClass: Codable, Identifiable {
    var id: String { name }
    var name: String
    var hours: Int
    var patternIndex: Int

    init(name: String, hours: Int, patternIndex: Int) {
        self.name = name
        self.hours = hours
        self.patternIndex = patternIndex
    }

    init(from decoder: Decoder) throws {
        var container = try decoder.unkeyedContainer()
        name = try container.decode(String.self)
        hours = try container.decode(Int.self)
        patternIndex = try container.decode(Int.self)
    }

    func encode(to encoder: Encoder) throws {
        var container = encoder.unkeyedContainer()
        try container.encode(name)
        try container.encode(hours)
        try container.encode(patternIndex)
    }
}

enum CourseMaterialLinks {
    struct Entry: Identifiable { let label:String; let url:URL; var id:String {label} }
    private static let safe=CharacterSet(charactersIn:"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
    private static func encode(_ s:String)->String { s.addingPercentEncoding(withAllowedCharacters:safe) ?? "" }
    static func community(_ name:String)->[Entry] {
        let n=name.trimmingCharacters(in:.whitespacesAndNewlines)
        guard !n.isEmpty else {return []}
        let base="https://hrbustnekohub.vodyanitsa.top/#/?course="+encode(n)
        return ["历年真题","学长笔记","实验报告",""].compactMap { tag in
            guard let url=URL(string:base+(tag.isEmpty ? "" : "&tag="+encode(tag))) else {return nil}
            return Entry(label:tag.isEmpty ? "全部资料" : tag,url:url)
        }
    }
    private static func key(_ s:String)->String {
        s.precomposedStringWithCompatibilityMapping.split(whereSeparator:{ $0.isWhitespace }).joined(separator:" ").lowercased()
    }
    private static let quoted=try! NSRegularExpression(pattern:"《([^《》]+)》")
    static func school(_ source:[ResourceItem], code:String,name:String)->[ResourceItem] {
        let id=key(code), n=key(name)
        let token=id.unicodeScalars.count>=3 ? try? NSRegularExpression(pattern:#"(^|[^\p{L}\p{N}_-])"# + NSRegularExpression.escapedPattern(for:id) + #"($|[^\p{L}\p{N}_-])"#) : nil
        func matches(_ raw:String)->Bool {
            let s=key(raw).replacingOccurrences(of:#"\.(?:docx?|xlsx?|pptx?|pdf|zip|rar|7z)$"#,with:"",options:.regularExpression)
            let range=NSRange(s.startIndex..<s.endIndex,in:s)
            if token?.firstMatch(in:s,range:range) != nil{return true}
            guard !n.isEmpty else{return false}
            if s==n{return true}
            return quoted.matches(in:s,range:range).contains { m in
                guard let r=Range(m.range(at:1),in:s) else{return false}
                return s[r].trimmingCharacters(in:.whitespacesAndNewlines)==n
            }
        }
        return source.filter{matches($0.title) || ($0.attachments ?? []).contains{ matches($0.name) }}
    }
}

struct ResourceCatalog: Codable {
    var source: String
    var updatedAt: String
    var categories: [ResourceCategory]
    var items: [ResourceItem]
}

struct ResourceCategory: Codable, Identifiable, Hashable {
    var id: String { name }
    var name: String
    var url: String
    var count: Int
}

struct ResourceItem: Codable, Identifiable, Hashable {
    var id: String { href }
    var title: String
    var category: String
    var href: String
    var date: String?
    var attachments: [ResourceAttachment]?

    enum CodingKeys: String, CodingKey {
        case title, category, date, attachments
        case href = "url"
    }
}

enum ResourceCatalogSearch {
    private static func key(_ text: String) -> String {
        text.precomposedStringWithCompatibilityMapping.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }

    static func results(_ items: [ResourceItem], query: String, category: String?) -> [ResourceItem] {
        let term = key(query)
        return items.compactMap { item in
            if let category, category != item.category { return nil }
            if term.isEmpty || key(item.title).contains(term) { return item }
            let matches = (item.attachments ?? []).filter { key($0.name).contains(term) }
            guard !matches.isEmpty else { return nil }
            var result = item
            result.attachments = matches
            return result
        }
    }
}

struct ResourceAttachment: Codable, Hashable {
    var name: String
    var href: String

    enum CodingKeys: String, CodingKey {
        case name = "title"
        case href = "url"
    }
}

struct SchoolCalendarFile: Codable {
    var academicYear: String
    var verifiedOn: String
    var sourceUrl: String
    var semesters: [SchoolCalendarSemester]
}

struct SchoolCalendarSemester: Codable {
    var label: String
    var startDate: String
    var teachingEndDate: String
    var periodEndDate: String
    var teachingWeeks: Int
}

struct ReleaseInfo: Equatable {
    var version: String
    var notes: String
    var htmlUrl: String
}

enum ConnectionMode: String, CaseIterable, Identifiable {
    case direct
    case atrust
    case custom
    var id: String { rawValue }
    var title: String {
        switch self {
        case .direct: return L10n.t("校园网直连", "Campus Direct")
        case .atrust: return L10n.t("校外 aTrust", "aTrust VPN")
        case .custom: return L10n.t("自定义", "Custom")
        }
    }
}

enum AppearanceMode: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    var title: String {
        switch self {
        case .system: return L10n.t("跟随系统", "System Default")
        case .light: return L10n.t("浅色", "Light")
        case .dark: return L10n.t("深色", "Dark")
        }
    }
}

enum LandscapeTheme: String, CaseIterable, Identifiable {
    case auto = "AUTO"
    case coast = "COAST"
    case mountain = "MOUNTAIN"
    case forest = "FOREST"
    case city = "CITY"
    case stars = "STARS"
    case aurora = "AURORA"
    case meadow = "MEADOW"
    case custom = "CUSTOM"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .auto: return L10n.t("自动", "Auto")
        case .coast: return L10n.t("海滨", "Coast")
        case .mountain: return L10n.t("群山", "Mountain")
        case .forest: return L10n.t("森林", "Forest")
        case .city: return L10n.t("城市", "City")
        case .stars: return L10n.t("星空", "Stars")
        case .aurora: return L10n.t("北境极光", "Aurora")
        case .meadow: return L10n.t("金色原野", "Meadow")
        case .custom: return L10n.t("自定义封面", "Custom Cover")
        }
    }

    /// 预设风景主题的 RGB 十六进制种子色；`auto` 与 `custom` 为 `nil`。
    var seedHex: UInt32? {
        switch self {
        case .coast: return 0x058DAA
        case .mountain: return 0x5474AE
        case .forest: return 0x27856A
        case .city: return 0x9C5973
        case .stars: return 0x6956C5
        case .aurora: return 0x218A82
        case .meadow: return 0xA97936
        case .auto, .custom: return nil
        }
    }

    static let presets: [LandscapeTheme] = [
        .auto, .coast, .mountain, .forest, .city, .stars, .aurora, .meadow
    ]

    static func resolve(saved: String?, hasCover: Bool) -> LandscapeTheme {
        let parsed = saved.flatMap { LandscapeTheme(rawValue: $0) } ?? (hasCover ? .custom : .auto)
        return (parsed == .custom && !hasCover) ? .auto : parsed
    }
}

enum AppTab: Int, CaseIterable, Identifiable {
    case ai = 0
    case dashboard = 1
    case timetable = 2
    case academic = 3
    case mine = 4
    var id: Int { rawValue }
    var title: String {
        switch self {
        case .ai: return "AI"
        case .dashboard: return L10n.t("概览", "Overview")
        case .timetable: return L10n.t("课表", "Schedule")
        case .academic: return L10n.t("学业", "Academics")
        case .mine: return L10n.t("我的", "Profile")
        }
    }
    var icon: String {
        switch self {
        case .ai: return "sparkles"
        case .dashboard: return "house.fill"
        case .timetable: return "calendar"
        case .academic: return "graduationcap.fill"
        case .mine: return "person.fill"
        }
    }
}

struct TimetableJumpTarget: Equatable {
    var week: Int
    var day: Int
    var message: String = ""
}

struct ConfirmedProcessClass: Codable, Hashable, Identifiable {
    let campus: String
    let name: String
    var id: Self { self }

    static func scope(signedIn: Bool, username: String, profileNumber: String, demo: Bool = false) -> String? {
        let prefix = "teaching_process_class:v2:"
        if demo { return prefix + "demo" }
        guard signedIn else { return prefix + "guest" }
        let account = username.trimmingCharacters(in: .whitespacesAndNewlines)
        let profile = profileNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !account.isEmpty, profile.isEmpty || profile == account else { return nil }
        return prefix + "user:" + account
    }

    static func load(scope: String?, defaults: UserDefaults = .standard) -> Self? {
        guard let scope, let data = defaults.data(forKey: scope),
              let record = try? JSONDecoder().decode(Self.self, from: data), !record.name.isEmpty else { return nil }
        return record
    }

    static func save(_ record: Self?, scope: String?, defaults: UserDefaults = .standard) {
        guard let scope else { return }
        if let record, let data = try? JSONEncoder().encode(record) {
            defaults.set(data, forKey: scope)
        } else {
            defaults.removeObject(forKey: scope)
        }
    }

    func resolve(in campuses: [ProcessCampus]) -> ProcessClass? {
        let found = campuses.filter { campus.isEmpty || $0.name == campus }
            .flatMap(\.classes).filter { $0.name == name }
        return found.count == 1 ? found[0] : nil
    }
}

struct AISettings: Codable, Equatable {
    static let defaultBaseUrl = "https://api.deepseek.com/chat/completions"
    static let defaultModel = "deepseek-flash"

    var baseUrl: String = defaultBaseUrl
    var model: String = defaultModel
    var allowProfileAccess: Bool = true
    var autoFillCaptcha: Bool = false

    var isDeepSeekOfficial: Bool {
        baseUrl.lowercased().contains("api.deepseek.com")
    }
}

struct AIToolTrace: Codable, Equatable, Identifiable {
    var id: String = UUID().uuidString
    var label: String
    var summary: String = ""
    var isRunning: Bool = false
    var isError: Bool = false
}

struct AIMessage: Codable, Equatable, Identifiable {
    var id: UUID = UUID()
    var role: String
    var text: String
    var timestamp: Date = Date()
    var toolTraces: [AIToolTrace] = []
    var hadImage: Bool = false
    var isError: Bool = false
}

struct AIChatSession: Codable, Equatable, Identifiable {
    var id: String = UUID().uuidString
    var title: String
    var updatedAt: Date = Date()
    var messages: [AIMessage] = []

    var preview: String {
        messages.last(where: { !$0.text.isEmpty })?.text
            .replacingOccurrences(of: "\n", with: " ") ?? ""
    }

    var turnCount: Int {
        max(1, messages.filter { $0.role == "user" }.count)
    }
}

enum SecondaryPage: String, Identifiable, Hashable {
    case aiAssistant, teachingProcess, examHistory, program, classrooms
    case courses, profile, evaluation, elective, resources, portalNews, portalFiles
    case portalAllNotices, portalAllNews, courseLibrary, nativeEntries
    case nekoHub, feedback, licenses, campusServices, language, webContainer
    var id: String { rawValue }

    var sidebarTitle: String {
        switch self {
        case .aiAssistant: return L10n.t("AI 助手", "AI Assistant")
        case .teachingProcess: return L10n.t("教学进程", "Academic Calendar & Phases")
        case .examHistory: return L10n.t("全部考试", "All Exams")
        case .program: return L10n.t("培养方案", "Academic Plan")
        case .classrooms: return L10n.t("自习空教室", "Available Classrooms")
        case .courses: return L10n.t("课程名录", "Course Directory")
        case .profile: return L10n.t("学籍档案", "Enrollment Record")
        case .evaluation: return L10n.t("教学评价", "Course Evaluation")
        case .elective: return L10n.t("选课中心", "Course Registration")
        case .resources: return L10n.t("资料查找", "Resource Finder")
        case .portalNews: return L10n.t("教务动态", "Academic News")
        case .portalFiles: return L10n.t("教务资料", "Academic Downloads")
        case .portalAllNotices: return L10n.t("全部公告", "All Notices")
        case .portalAllNews: return L10n.t("全部新闻", "All News")
        case .courseLibrary: return L10n.t("课程库检索", "Course Catalog")
        case .nativeEntries: return L10n.t("教务原生功能", "Portal Direct Links")
        case .nekoHub: return "NekoHub"
        case .feedback: return L10n.t("意见反馈", "Feedback")
        case .licenses: return L10n.t("开源清单", "Open Source Licenses")
        case .campusServices: return L10n.t("校园服务", "Campus Services")
        case .language: return L10n.t("语言", "Language")
        case .webContainer: return L10n.t("教务原站", "Academic Portal")
        }
    }

    var sidebarIcon: String {
        switch self {
        case .aiAssistant: return "sparkles"
        case .teachingProcess: return "list.bullet.clipboard.fill"
        case .examHistory: return "clock.arrow.circlepath"
        case .program: return "bookmark.fill"
        case .classrooms: return "door.left.hand.open"
        case .courses: return "book.closed.fill"
        case .profile: return "person.text.rectangle"
        case .evaluation: return "star.bubble.fill"
        case .elective: return "checklist.checked"
        case .resources: return "folder.fill"
        case .portalNews: return "megaphone.fill"
        case .portalFiles: return "books.vertical.fill"
        case .portalAllNotices: return "megaphone"
        case .portalAllNews: return "newspaper"
        case .courseLibrary: return "magnifyingglass"
        case .nativeEntries: return "arrow.up.right.square.fill"
        case .nekoHub: return "pawprint.fill"
        case .feedback: return "bubble.left.and.exclamationmark.bubble.right.fill"
        case .licenses: return "doc.text.fill"
        case .campusServices: return "globe"
        case .language: return "globe"
        case .webContainer: return "safari"
        }
    }

    var isSidebarPage: Bool {
        switch self {
        case .program, .classrooms, .courses, .courseLibrary, .teachingProcess,
             .portalNews, .portalFiles, .resources, .evaluation, .campusServices, .nekoHub:
            return true
        default:
            return false
        }
    }

    static let sidebarAcademicPages: [SecondaryPage] = [
        .program, .classrooms, .courses, .courseLibrary, .teachingProcess
    ]

    static let sidebarCampusPages: [SecondaryPage] = [
        .portalNews, .portalFiles, .resources, .evaluation, .campusServices, .nekoHub
    ]
}

struct WebContainerTarget: Hashable, Identifiable {
    var id: String { url + title }
    var url: String
    var title: String
}

enum AcademicError: LocalizedError {
    case sessionExpired
    case vpnExpired(String)
    case message(String)
    var errorDescription: String? {
        switch self {
        case .sessionExpired: return L10n.t("会话已过期，请重新登录", "Session expired. Please sign in again.")
        case .vpnExpired(let text): return text
        case .message(let text): return text
        }
    }
}

/// The account realm separates custom servers and debug data from official school accounts.
struct TimetableAcademicScope: Codable, Equatable, Hashable {
    var realm: String
    var account: String
    var studentId: String
    var year: String
    var term: String
    var startDate: String
    var throughDate: String

    var ownerKey: String { Self.key([realm, account, studentId]) }
    var archiveKey: String { Self.key([realm, account, studentId, year, term]) }

    static func key(_ parts: [String]) -> String {
        String(decoding: (try? JSONEncoder().encode(parts)) ?? Data(), as: UTF8.self)
    }

    static func campusDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: 8 * 3600)
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: date)
    }

    static func verify(realm: String, account: String, profileAccount: String, context: StudentContext,
                       calendar: SchoolCalendarFile?, now: Date) -> Self? {
        let parts = [realm, account, profileAccount, context.studentId, context.year, context.term]
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        guard parts.allSatisfy({ !$0.isEmpty }), parts[1] == parts[2],
              context.verifiedTerm == true, let rawYear = Int(parts[4]), rawYear > 0,
              ["1", "2"].contains(parts[5]) else { return nil }
        let today = campusDate(now)
        let semester = calendar?.semesters.first { $0.startDate <= today && today <= $0.periodEndDate }
        if let semester {
            let year = rawYear < 200 ? rawYear + 1980 : rawYear
            let season = parts[5] == "1" ? "春" : "秋"
            let expectedLabel = "\(year) \(season)"
            guard semester.label.trimmingCharacters(in: .whitespacesAndNewlines) == expectedLabel else { return nil }
        }
        return Self(realm: parts[0], account: parts[1], studentId: parts[3], year: parts[4], term: parts[5],
                    startDate: semester?.startDate ?? today, throughDate: semester?.periodEndDate ?? today)
    }

    func matches(realm: String, account: String, studentId: String, profileAccount: String, now: Date) -> Bool {
        let today = Self.campusDate(now)
        return self.realm == realm && self.account == account && self.studentId == studentId &&
            self.account == profileAccount && startDate <= today && today <= throughDate
    }

    static func verifyTables(combine: TimetableResult, base: TimetableResult) -> Bool {
        combine.completeGrid == true && base.completeGrid == true &&
            combine.cells.isEmpty == base.cells.isEmpty
    }

    static func activeScope(combine: TimetableResult, base: TimetableResult, realm: String, account: String,
                            studentId: String, profileAccount: String, now: Date) -> Self? {
        guard verifyTables(combine: combine, base: base), let scope = combine.verifiedScope,
              base.verifiedScope == scope, let pairID = combine.syncPairID, !pairID.isEmpty,
              base.syncPairID == pairID, scope.matches(realm: realm, account: account, studentId: studentId,
                                                        profileAccount: profileAccount, now: now) else { return nil }
        return scope
    }
}

enum ReleaseVersion {
    static func newer(_ remote: String, than installed: String) -> Bool? {
        func parse(_ raw: String) -> ([Int], String)? {
            var value = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if value.hasPrefix("v") { value.removeFirst() }
            let tag = value.prefix { $0 != "+" }.split(separator: "-", maxSplits: 1, omittingEmptySubsequences: false)
            guard let core = tag.first, !core.isEmpty else { return nil }
            let parts = core.split(separator: ".", omittingEmptySubsequences: false)
            let numbers = parts.compactMap { Int($0) }
            guard numbers.count == parts.count else { return nil }
            return (numbers, tag.count == 2 ? String(tag[1]) : "")
        }
        guard let (a, pre) = parse(remote), let (b, old) = parse(installed) else { return nil }
        for i in 0..<max(a.count, b.count) {
            let x = i < a.count ? a[i] : 0
            let y = i < b.count ? b[i] : 0
            if x != y { return x > y }
        }
        if pre.isEmpty || old.isEmpty { return pre.isEmpty && !old.isEmpty }
        return pre.compare(old, options: .numeric) == .orderedDescending
    }
}
