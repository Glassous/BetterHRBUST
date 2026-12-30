import Foundation

/// Calendar event duration is known only when the academic system provides it.
enum ExamCalendarExport {
    struct Exam {
        let courseName: String
        let time: String
        var location: String = ""
        var property: String = ""
    }
    struct Event {
        let exam: Exam
        let allDay: Date?
        let start: Date?
        let end: Date?
    }
    struct Result { let calendar: String; let exported: Int; let skipped: Int }

    private static var school: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 8 * 3600)!
        return cal
    }
    private static let datePattern = #"^(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})(?:日|(?!\d))"#
    private static let weekday = #"^(?:[（(]\s*(?:星期|周)[一二三四五六日天]\s*[）)]|(?:星期|周)[一二三四五六日天])\s*"#
    private static let clock = #"^(\d{1,2}):(\d{2})$"#
    private static let separator = #"\s*(?:[-–—~～]+|至|to)\s*"#
    private static let unknown = #"^(?:时间)?(?:待定|待通知|未定)$"#

    private static func captures(_ pattern: String, _ raw: String) -> ([String], Range<String.Index>)? {
        guard let re = try? NSRegularExpression(pattern: pattern),
              let m = re.firstMatch(in: raw, range: NSRange(raw.startIndex..., in: raw)),
              let range = Range(m.range, in: raw) else { return nil }
        let values = (1..<m.numberOfRanges).compactMap { Range(m.range(at: $0), in: raw).map { String(raw[$0]) } }
        return (values, range)
    }
    private static func matches(_ pattern: String, _ raw: String) -> Bool {
        captures(pattern, raw) != nil
    }
    private static func readDate(_ raw: String) -> (Date, String)? {
        guard let (parts, range) = captures(datePattern, raw), parts.count == 3,
              let y = Int(parts[0]), y >= 100, let m = Int(parts[1]), let d = Int(parts[2]),
              let day = school.date(from: DateComponents(year: y, month: m, day: d)) else { return nil }
        let check = school.dateComponents([.year,.month,.day], from: day)
        guard check.year == y, check.month == m, check.day == d else { return nil }
        var tail = String(raw[range.upperBound...]).trimmingCharacters(in: .whitespacesAndNewlines)
        if let (_, weekdayRange) = captures(weekday, tail) {
            tail = String(tail[weekdayRange.upperBound...])
        }
        return (day, tail)
    }
    private static func atSchool(_ day: Date, _ raw: String) -> Date? {
        guard let (parts, _) = captures(clock, raw), parts.count == 2,
              let h = Int(parts[0]), let m = Int(parts[1]),
              (0...23).contains(h), (0...59).contains(m) else { return nil }
        return school.date(bySettingHour: h, minute: m, second: 0, of: day)
    }
    static func event(_ exam: Exam) -> Event? {
        let raw = exam.time.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "：", with: ":")
        guard let (day, tail) = readDate(raw) else { return nil }
        if tail.isEmpty || matches(unknown, tail) { return Event(exam: exam, allDay: day, start: nil, end: nil) }
        let sep = captures(separator, tail)?.1
        let first = sep.map { String(tail[..<$0.lowerBound]) } ?? tail
        guard let start = atSchool(day, first) else { return nil }
        guard let range = sep else { return Event(exam: exam, allDay: nil, start: start, end: nil) }
        var last = String(tail[range.upperBound...])
        if last.isEmpty || matches(unknown, last) { return Event(exam: exam, allDay: nil, start: start, end: nil) }
        var endDay = day
        if last.hasPrefix("次日") {
            guard let next = school.date(byAdding: .day, value: 1, to: endDay) else { return nil }
            endDay = next
            last = String(last.dropFirst(2)).trimmingCharacters(in: .whitespacesAndNewlines)
        } else if matches(#"^\d{4}[-/.年]"#, last) {
            guard let explicit = readDate(last) else { return nil }
            (endDay, last) = explicit
        }
        guard let end = atSchool(endDay, last), end > start else { return nil }
        return Event(exam: exam, allDay: nil, start: start, end: end)
    }

    static func escape(_ raw: String) -> String {
        raw.replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: ";", with: "\\;")
            .replacingOccurrences(of: ",", with: "\\,")
            .replacingOccurrences(of: "\r\n", with: "\\n")
            .replacingOccurrences(of: "\r", with: "\\n")
            .replacingOccurrences(of: "\n", with: "\\n")
    }
    private static func fold(_ line: String) -> String {
        var result = ""; var used = 0
        for scalar in line.unicodeScalars {
            let part = String(scalar)
            let count = part.utf8.count
            if used + count > 75 { result += "\r\n "; used = 1 }
            result += part; used += count
        }
        return result
    }
    private static func format(_ date: Date, day: Bool = false) -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(secondsFromGMT: day ? 8 * 3600 : 0)!
        formatter.dateFormat = day ? "yyyyMMdd" : "yyyyMMdd'T'HHmmss'Z'"
        return formatter.string(from: date)
    }
    private static func stableUid(_ title: String, _ event: Event) -> String {
        // Match the Web event identity: use the civil date at UTC midnight for a date-only exam.
        let date = event.allDay?.addingTimeInterval(8 * 3600) ?? event.start!
        let millis = Int64((date.timeIntervalSince1970 * 1000).rounded())
        var hash: UInt32 = 5381
        for unit in "\(title)|\(millis)".utf16 { hash = (hash &* 33) &+ UInt32(unit) }
        return String(hash, radix: 36) + "@betterhrbust"
    }
    static func build(_ exams: [Exam], now: Date = Date()) -> Result {
        let events = exams.compactMap(event)
        var lines = ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//BetterHRBUST//Exams//ZH", "CALSCALE:GREGORIAN"]
        for e in events {
            // The UID stays derived from the Chinese title so it matches other platforms in any language.
            let uidTitle = "考试: " + e.exam.courseName + (e.allDay != nil ? "（时间待定）" : "")
            let title = L10n.t("考试: ", "Exam: ") + e.exam.courseName + (e.allDay != nil ? L10n.t("（时间待定）", " (Time TBD)") : "")
            lines += ["BEGIN:VEVENT", "UID:\(stableUid(uidTitle,e))", "DTSTAMP:\(format(now))"]
            if let day = e.allDay {
                lines += ["DTSTART;VALUE=DATE:\(format(day,day:true))", "TRANSP:TRANSPARENT"]
            } else if let start = e.start {
                lines += ["DTSTART:\(format(start))"]
                if let end = e.end { lines += ["DTEND:\(format(end))"] }
            }
            lines += ["SUMMARY:\(escape(title))", "LOCATION:\(escape(e.exam.location))",
                      "DESCRIPTION:\(escape((e.exam.property + L10n.t(" 时间:", " Time: ") + e.exam.time).trimmingCharacters(in: .whitespacesAndNewlines)))"]
            if e.allDay == nil {
                lines += ["BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-PT30M", "DESCRIPTION:\(escape(title))", "END:VALARM"]
            }
            lines += ["END:VEVENT"]
        }
        lines += ["END:VCALENDAR"]
        return Result(calendar: lines.map(fold).joined(separator: "\r\n") + "\r\n", exported: events.count, skipped: exams.count-events.count)
    }
}
