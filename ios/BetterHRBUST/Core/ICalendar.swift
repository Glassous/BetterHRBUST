import Foundation

/// Timetable entries follow the desktop client's floating local clock.
/// Exams use absolute times or a date without a time.
struct ICalendar {
    struct Result {
        let calendar: String
        let exported: Int
        let skipped: Int
    }

    enum Timing {
        case allDay(Date)
        case instant(Date, Date?)
        case floating(Date, Date)
    }

    static let schoolTimeZone = TimeZone(secondsFromGMT: 8 * 3600)!
    private static let utc = formatter("yyyyMMdd'T'HHmmss'Z'", zone: .gmt)
    private static let day = formatter("yyyyMMdd", zone: schoolTimeZone)
    private static let floating = formatter("yyyyMMdd'T'HHmmss", zone: schoolTimeZone)

    private static func formatter(_ pattern: String, zone: TimeZone) -> DateFormatter {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.timeZone = zone
        formatter.dateFormat = pattern
        return formatter
    }

    private let stamp: String
    private var lines: [String]
    private var count = 0

    init(product: String, now: Date) {
        stamp = Self.utc.string(from: now)
        lines = ["BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//BetterHRBUST//\(product)//ZH", "CALSCALE:GREGORIAN"]
    }

    mutating func append(uid: String, timing: Timing, title: String, location: String,
                         description: String, alarmMinutes: Int? = nil) {
        lines += ["BEGIN:VEVENT", "UID:\(uid)", "DTSTAMP:\(stamp)"]
        switch timing {
        case let .allDay(date):
            lines += ["DTSTART;VALUE=DATE:\(Self.day.string(from: date))", "TRANSP:TRANSPARENT"]
        case let .instant(start, end):
            lines.append("DTSTART:\(Self.utc.string(from: start))")
            if let end { lines.append("DTEND:\(Self.utc.string(from: end))") }
        case let .floating(start, end):
            lines += ["DTSTART:\(Self.floating.string(from: start))", "DTEND:\(Self.floating.string(from: end))"]
        }
        lines += ["SUMMARY:\(Self.escape(title))", "LOCATION:\(Self.escape(location))",
                  "DESCRIPTION:\(Self.escape(description))"]
        if let alarmMinutes {
            lines += ["BEGIN:VALARM", "ACTION:DISPLAY", "TRIGGER:-PT\(alarmMinutes)M",
                      "DESCRIPTION:\(Self.escape(title))", "END:VALARM"]
        }
        lines.append("END:VEVENT")
        count += 1
    }

    func result(skipped: Int) -> Result {
        let text = (lines + ["END:VCALENDAR"]).map(Self.fold).joined(separator: "\r\n") + "\r\n"
        return Result(calendar: text, exported: count, skipped: skipped)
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
}
