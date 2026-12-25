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
    var status: String = "在籍"
    var photoUrl: String = ""
    var changes: [StatusChange] = []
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
}

struct CancelledCourseEntry: Codable, Equatable, Identifiable {
    var id: String
    var cellId: String
    var courseName: String
    var week: Int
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
}

struct RecommendStats: Equatable {
    var gpa: Double
    var courseCount: Int
    var allPassed: Bool
    var retakeCount: Int
    var retakeLimit: Int
    var qualified: Bool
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
}

struct FreeClassroomSlot: Equatable, Identifiable {
    var id: String { "\(room)-\(day)-\(start)-\(span)" }
    var room: String
    var day: Int
    var start: Int
    var span: Int
}

struct CourseSearchItem: Codable, Equatable, Identifiable {
    var id: String { "\(courseId)-\(courseSeq)-\(courseName)" }
    var courseId: String
    var courseSeq: String
    var courseName: String
    var teacher: String
    var credit: String
    var college: String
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
}

struct PortalAttachment: Codable, Equatable, Identifiable {
    var id: String { href }
    var name: String
    var href: String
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
        case .direct: return "校园网直连"
        case .atrust: return "校外 aTrust"
        case .custom: return "自定义"
        }
    }
}

enum AppearanceMode: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    var title: String {
        switch self {
        case .system: return "系统"
        case .light: return "浅色"
        case .dark: return "深色"
        }
    }
}

enum AppTab: Int, CaseIterable, Identifiable {
    case dashboard, timetable, academic, mine
    var id: Int { rawValue }
    var title: String {
        switch self {
        case .dashboard: return "概览"
        case .timetable: return "课表"
        case .academic: return "学业"
        case .mine: return "我的"
        }
    }
    var icon: String {
        switch self {
        case .dashboard: return "house.fill"
        case .timetable: return "calendar"
        case .academic: return "graduationcap.fill"
        case .mine: return "person.fill"
        }
    }
}

enum SecondaryPage: String, Identifiable, Hashable {
    case aiAssistant, teachingProcess, examHistory, program, classrooms
    case courses, profile, evaluation, resources, portalNews, portalFiles
    case portalAllNotices, portalAllNews, courseLibrary, nativeEntries
    case nekoHub, feedback, licenses, campusServices, webContainer
    var id: String { rawValue }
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
        case .sessionExpired: return "会话已过期，请重新登录"
        case .vpnExpired(let text): return text
        case .message(let text): return text
        }
    }
}
