import CoreGraphics
import Foundation

/// 概览页顶部视觉区下方可自定义排序/移除的全部 Bento 卡片标识（对齐 Android `DashboardCardId`）。
enum DashboardCardId: String, CaseIterable, Identifiable, Hashable {
    case gpa = "gpa_bento"
    case week = "week_bento"
    case exam = "exam_bento"
    case portal = "portal_bento"
    case classroom = "classroom_bento"
    case credits = "credits_bento"
    case teachingProcess = "teaching_process_bento"
    case moreTools = "more_tools_bento"
    case scores = "scores_bento"
    case nekoHub = "nekohub_bento"
    case notice = "notice_bento"
    case campusServices = "campus_services_bento"

    var id: String { rawValue }
    var key: String { rawValue }

    var title: String {
        switch self {
        case .gpa: return L10n.t("必修 GPA", "Required GPA")
        case .week: return L10n.t("学期进度", "Semester Progress")
        case .exam: return L10n.t("近期考试", "Upcoming Exam")
        case .portal: return L10n.t("教务动态", "Academic News")
        case .classroom: return L10n.t("空教室", "Available Classrooms")
        case .credits: return L10n.t("培养方案学分", "Plan Credits")
        case .teachingProcess: return L10n.t("教学进程", "Academic Calendar & Phases")
        case .moreTools: return L10n.t("教务工具", "Academic Tools")
        case .scores: return L10n.t("成绩单", "Transcript")
        case .nekoHub: return "NekoHub"
        case .notice: return L10n.t("教务通知", "Academic Notice")
        case .campusServices: return L10n.t("校园服务", "Campus Services")
        }
    }

    static let defaultOrder: [DashboardCardId] = allCases

    static func parseOrder(_ raw: String?) -> [DashboardCardId] {
        guard let raw, !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return defaultOrder
        }
        var parsed: [DashboardCardId] = []
        var seen = Set<DashboardCardId>()
        for token in raw.split(separator: ",") {
            if let item = DashboardCardId(rawValue: token.trimmingCharacters(in: .whitespacesAndNewlines)),
               seen.insert(item).inserted {
                parsed.append(item)
            }
        }
        for item in defaultOrder where seen.insert(item).inserted {
            parsed.append(item)
        }
        return parsed
    }

    static func serializeOrder(_ order: [DashboardCardId]) -> String {
        var seen = Set<DashboardCardId>()
        return order.filter { seen.insert($0).inserted }.map(\.key).joined(separator: ",")
    }

    static func move(_ order: [DashboardCardId], from fromCard: DashboardCardId, to toCard: DashboardCardId) -> [DashboardCardId] {
        guard fromCard != toCard,
              let fromIdx = order.firstIndex(of: fromCard),
              let toIdx = order.firstIndex(of: toCard) else {
            return order
        }
        var next = order
        let moved = next.remove(at: fromIdx)
        next.insert(moved, at: toIdx)
        return next
    }

    static func moveToEnd(_ order: [DashboardCardId], card: DashboardCardId) -> [DashboardCardId] {
        var next = order.filter { $0 != card }
        next.append(card)
        return next
    }

    static func visibleOrder(
        order: [DashboardCardId],
        hidden: Set<String>,
        hasLatestNotice: Bool
    ) -> [DashboardCardId] {
        order.filter { card in
            !hidden.contains(card.key) && (card != .notice || hasLatestNotice)
        }
    }
}

/// 概览页顶部视觉区内可移除/恢复的组件标识（对齐 Android `DashboardHeaderItemId`）。
enum DashboardHeaderItemId: String, CaseIterable, Identifiable, Hashable {
    case greeting = "header_greeting"
    case courses = "header_courses"

    var id: String { rawValue }
    var key: String { rawValue }

    var label: String {
        switch self {
        case .greeting: return L10n.t("顶部概览文字", "Overview Header")
        case .courses: return L10n.t("课程表预告", "Upcoming Schedule")
        }
    }
}

/// 组件库中展示的可移除组件统一抽象。
enum DashboardLibraryItem: Identifiable, Hashable {
    case header(DashboardHeaderItemId)
    case card(DashboardCardId)

    var id: String { key }
    var key: String {
        switch self {
        case .header(let id): return id.key
        case .card(let id): return id.key
        }
    }
}

/// 概览页已移除组件的解析、序列化与查询辅助（对齐 Android `DashboardHiddenItems`）。
enum DashboardHiddenItems {
    private static let validKeys: Set<String> = {
        var set = Set<String>()
        DashboardHeaderItemId.allCases.forEach { set.insert($0.key) }
        DashboardCardId.allCases.forEach { set.insert($0.key) }
        return set
    }()

    static func parse(_ raw: String?) -> Set<String> {
        guard let raw, !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return []
        }
        var result = Set<String>()
        for token in raw.split(separator: ",") {
            let key = token.trimmingCharacters(in: .whitespacesAndNewlines)
            if validKeys.contains(key) {
                result.insert(key)
            }
        }
        return result
    }

    static func serialize(_ hidden: Set<String>) -> String {
        let orderedKeys = DashboardHeaderItemId.allCases.map(\.key) + DashboardCardId.defaultOrder.map(\.key)
        return orderedKeys.filter { hidden.contains($0) }.joined(separator: ",")
    }

    static func isHeaderGreetingVisible(_ hidden: Set<String>) -> Bool {
        !hidden.contains(DashboardHeaderItemId.greeting.key)
    }

    static func isHeaderCoursesVisible(_ hidden: Set<String>) -> Bool {
        !hidden.contains(DashboardHeaderItemId.courses.key)
    }

    static func removedLibraryItems(_ hidden: Set<String>, hasLatestNotice: Bool) -> [DashboardLibraryItem] {
        guard !hidden.isEmpty else { return [] }
        var result: [DashboardLibraryItem] = []
        for headerId in DashboardHeaderItemId.allCases where hidden.contains(headerId.key) {
            result.append(.header(headerId))
        }
        for cardId in DashboardCardId.defaultOrder where hidden.contains(cardId.key) {
            if cardId == .notice && !hasLatestNotice { continue }
            result.append(.card(cardId))
        }
        return result
    }
}

/// 概览页顶部图片/风景区域高度的规范与边界计算（对齐 Android `DashboardHeaderHeightDefaults`）。
enum DashboardHeaderHeightDefaults {
    static let defaultExtra: CGFloat = 0
    static let minTargetHeight: CGFloat = 288
    static let minExtra: CGFloat = -240
    static let maxExtra: CGFloat = 112

    static func baseHeight(screenHeight: CGFloat, wide: Bool, landscapeCompact: Bool = false) -> CGFloat {
        if landscapeCompact {
            return max(240, min(320, screenHeight * 0.68))
        }
        if wide {
            return min(480, max(340, screenHeight * 0.44))
        }
        return max(320, screenHeight * 0.60)
    }

    static func minExtraForScreen(screenHeight: CGFloat, wide: Bool = false, landscapeCompact: Bool = false) -> CGFloat {
        guard screenHeight > 0 else { return minExtra }
        let base = baseHeight(screenHeight: screenHeight, wide: wide, landscapeCompact: landscapeCompact)
        return min(defaultExtra, max(minExtra, minTargetHeight - base))
    }

    static func maxExtraForScreen(screenHeight: CGFloat) -> CGFloat {
        guard screenHeight > 0 else { return maxExtra }
        let screenCap = max(48, screenHeight * 0.14)
        return min(maxExtra, screenCap)
    }

    static func clamp(_ extra: CGFloat, minExtra: CGFloat = minExtra, maxExtra: CGFloat = maxExtra) -> CGFloat {
        let lower = min(minExtra, defaultExtra)
        let upper = max(maxExtra, defaultExtra)
        return min(upper, max(lower, extra))
    }

    static func withRubberBand(
        _ rawExtra: CGFloat,
        minExtra: CGFloat = minExtra,
        maxExtra: CGFloat = maxExtra,
        maxOvershoot: CGFloat = 18
    ) -> CGFloat {
        let lower = min(minExtra, defaultExtra)
        let upper = max(maxExtra, defaultExtra)
        if rawExtra < lower {
            let over = lower - rawExtra
            return lower - maxOvershoot * (1 - 1 / (1 + over / (maxOvershoot * 2.2)))
        }
        if rawExtra > upper {
            let over = rawExtra - upper
            return upper + maxOvershoot * (1 - 1 / (1 + over / (maxOvershoot * 2.2)))
        }
        return rawExtra
    }
}
