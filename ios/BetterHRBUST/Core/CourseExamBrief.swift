import Foundation

/// Campus dates are interpreted in Harbin, independent of the device time zone.
struct CourseExamBrief {
    enum Status { case next, ongoing, undated, ambiguous }
    var status: Status
    var text = ""
    var room = ""
    var dateOnly = false
    var conflictingRoom = false
    var order = Date.distantFuture

    var label: String {
        switch status {
        case .undated: return L10n.t("已列入考试日程，时间待定", "Listed in exam schedule; time TBD")
        case .ambiguous: return L10n.t("同名课程缺少课程号，请核对考试日程", "Duplicate course name without code; check exam schedule")
        case .next, .ongoing:
            let heading = status == .ongoing ? L10n.t("正在考试：", "In progress: ") : L10n.t("下一场考试：", "Next exam: ")
            let whereText = conflictingRoom
                ? L10n.t("同一时间的考场记录不一致", "Conflicting room records for this time")
                : (room.isEmpty ? L10n.t("考场待定", "Room TBD") : room)
            return heading + text + (dateOnly ? L10n.t(" · 时段待定", " · Time TBD") : "") + " · " + whereText
        }
    }

    private static let dayPattern = try! NSRegularExpression(pattern: #"(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})"#)
    private static let timePattern = try! NSRegularExpression(pattern: #"(\d{1,2})[:：](\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2})[:：](\d{2})"#)
    private static let calendar: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(secondsFromGMT: 8 * 3600)!
        return c
    }()

    private static func values(_ regex: NSRegularExpression, _ text: String) -> [Int]? {
        let ns = text as NSString
        guard let match = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)) else { return nil }
        return (1..<match.numberOfRanges).compactMap { Int(ns.substring(with: match.range(at: $0))) }
    }

    private static func candidate(_ exam: ExamItem, _ now: Date) -> Self? {
        var result = Self(status: .undated, text: exam.time, room: exam.location.trimmingCharacters(in: .whitespacesAndNewlines))
        guard let d = values(dayPattern, exam.time), d.count == 3,
              let day = calendar.date(from: DateComponents(year: d[0], month: d[1], day: d[2])),
              calendar.component(.month, from: day) == d[1], calendar.component(.day, from: day) == d[2] else { return result }
        if let t = values(timePattern, exam.time), t.count == 4, t[0] < 24, t[2] < 24, t[1] < 60, t[3] < 60 {
            result.order = day.addingTimeInterval(Double(t[0]*3600 + t[1]*60))
            let end = day.addingTimeInterval(Double(t[2]*3600 + t[3]*60))
            guard now < end else { return nil }
            result.status = now >= result.order ? .ongoing : .next
        } else {
            let end = day.addingTimeInterval(86400)
            guard now < end else { return nil }
            result.order = end.addingTimeInterval(-60)
            result.status = .next
            result.dateOnly = true
        }
        return result
    }

    static func index(_ courses: [(String, String)], _ exams: [ExamItem], now: Date) -> [String: Self] {
        func clean(_ s: String) -> String { s.trimmingCharacters(in: .whitespacesAndNewlines) }
        var ids = Set<String>(), byName = [String: Set<String>]()
        for (rawID, name) in courses {
            let id = clean(rawID)
            guard !id.isEmpty else { continue }
            ids.insert(id)
            if !clean(name).isEmpty { byName[clean(name), default: []].insert(id) }
        }
        var result = [String: Self](), ambiguous = Set<String>()
        for exam in exams {
            guard let item = candidate(exam, now) else { continue }
            var id = clean(exam.courseId)
            if id.isEmpty {
                let matches = byName[clean(exam.courseName)] ?? []
                guard matches.count == 1, let first = matches.first else { ambiguous.formUnion(matches); continue }
                id = first
            }
            guard ids.contains(id) else { continue }
            if let prior = result[id], prior.order <= item.order {
                if prior.order == item.order && item.status != .undated && prior.room != item.room {
                    result[id]?.conflictingRoom = true
                }
            } else { result[id] = item }
        }
        for id in ambiguous where result[id] == nil { result[id] = Self(status: .ambiguous) }
        return result
    }
}
