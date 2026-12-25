import Foundation

enum SectionMode: String, CaseIterable, Identifiable {
    case combine, base
    var id: String { rawValue }
    var label: String { self == .combine ? "大节" : "小节" }
}

struct TimeSlot: Identifiable {
    var id: Int { period }
    var period: Int
    var start: String
    var end: String
}

enum TimetableLogic {
    static let maxTeachingWeek = 20
    static let dayNames = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]
    static let dayShortNames = ["一", "二", "三", "四", "五", "六", "日"]

    static let combineSlots = [
        TimeSlot(period: 1, start: "08:10", end: "09:50"),
        TimeSlot(period: 2, start: "10:10", end: "11:50"),
        TimeSlot(period: 3, start: "13:30", end: "15:10"),
        TimeSlot(period: 4, start: "15:30", end: "17:10"),
        TimeSlot(period: 5, start: "18:00", end: "19:40"),
        TimeSlot(period: 6, start: "19:50", end: "21:30")
    ]

    static let baseSlots = [
        TimeSlot(period: 1, start: "08:10", end: "08:55"),
        TimeSlot(period: 2, start: "09:05", end: "09:50"),
        TimeSlot(period: 3, start: "10:10", end: "10:55"),
        TimeSlot(period: 4, start: "11:05", end: "11:50"),
        TimeSlot(period: 5, start: "13:30", end: "14:15"),
        TimeSlot(period: 6, start: "14:25", end: "15:10"),
        TimeSlot(period: 7, start: "15:30", end: "16:15"),
        TimeSlot(period: 8, start: "16:25", end: "17:10"),
        TimeSlot(period: 9, start: "18:00", end: "18:45"),
        TimeSlot(period: 10, start: "18:55", end: "19:40"),
        TimeSlot(period: 11, start: "19:50", end: "20:35"),
        TimeSlot(period: 12, start: "20:45", end: "21:30")
    ]

    static func slots(for mode: SectionMode) -> [TimeSlot] {
        mode == .combine ? combineSlots : baseSlots
    }

    static func isCourseActiveInWeek(_ weeksExpr: String?, targetWeek: Int) -> Bool {
        guard let weeksExpr, !weeksExpr.trimmingCharacters(in: .whitespaces).isEmpty else { return true }
        let isOdd = weeksExpr.contains("单")
        let isEven = weeksExpr.contains("双")
        if isOdd && targetWeek % 2 == 0 { return false }
        if isEven && targetWeek % 2 != 0 { return false }
        let regex = try! NSRegularExpression(pattern: #"\d+(?:-\d+)?"#)
        let range = NSRange(weeksExpr.startIndex..., in: weeksExpr)
        let matches = regex.matches(in: weeksExpr, range: range)
        if matches.isEmpty { return true }
        for match in matches {
            guard let r = Range(match.range, in: weeksExpr) else { continue }
            let raw = String(weeksExpr[r])
            if let dash = raw.firstIndex(of: "-") {
                let start = Int(raw[..<dash]) ?? 0
                let end = Int(raw[raw.index(after: dash)...]) ?? start
                if targetWeek >= start && targetWeek <= end { return true }
            } else if Int(raw) == targetWeek {
                return true
            }
        }
        return false
    }

    static func applyOverrides(cells: [TimetableCell], overrides: TimetableOverridesPayload, week: Int) -> [TimetableCell] {
        var result = cells
        for cancel in overrides.cancelledCourses where cancel.week == week {
            if let idx = result.firstIndex(where: { $0.id == cancel.cellId }) {
                result[idx].isCancelled = true
                result[idx].cancelledId = cancel.id
            }
        }
        for move in overrides.reschedules where move.week == week {
            if let idx = result.firstIndex(where: { $0.id == move.cellId }) {
                result[idx].isMovedOut = true
                result[idx].movedToLabel = "\(dayNames[max(0, move.toDay - 1)]) 第\(move.toSection)节"
                var moved = result[idx]
                moved.id = "\(move.cellId)-moved-\(move.id)"
                moved.day = move.toDay
                moved.sectionIndex = move.toSection
                moved.isRescheduled = true
                moved.rescheduleId = move.id
                moved.isMovedOut = false
                moved.originSummary = "原 \(dayNames[max(0, move.fromDay - 1)]) 第\(move.fromSection)节"
                result.append(moved)
            }
        }
        for custom in overrides.customCourses where isCourseActiveInWeek(custom.weeks, targetWeek: week) {
            result.append(
                TimetableCell(
                    id: custom.id,
                    courseId: custom.id,
                    day: custom.day,
                    sectionIndex: custom.sectionIndex,
                    sectionLabel: "第\(custom.sectionIndex)大节",
                    courseName: custom.courseName,
                    courseSeq: "",
                    location: custom.location,
                    teacher: custom.teacher,
                    weeks: custom.weeks,
                    hoursType: custom.category == "lab" ? "实验" : "自定",
                    rawLines: [],
                    isCustomCourse: true,
                    customCategory: custom.category,
                    customTimeText: [custom.startTime, custom.endTime].filter { !$0.isEmpty }.joined(separator: "-"),
                    customStartTime: custom.startTime,
                    customEndTime: custom.endTime,
                    note: custom.note
                )
            )
        }
        return result
    }

    static func greeting(for date: Date = Date()) -> String {
        let hour = Calendar.current.component(.hour, from: date)
        switch hour {
        case 5..<9: return "早上好"
        case 9..<12: return "上午好"
        case 12..<14: return "中午好"
        case 14..<18: return "下午好"
        default: return "晚上好"
        }
    }
}

enum SchoolCalendar {
    static func load() -> SchoolCalendarFile? {
        BundleJSON.load("school-calendar")
    }

    static func normalizeSemesterId(year: String, term: String) -> String? {
        guard let rawYear = Int(year.trimmingCharacters(in: .whitespaces)), rawYear > 0 else { return nil }
        let calendarYear = (1...199).contains(rawYear) ? 1980 + rawYear : rawYear
        let t = term.trimmingCharacters(in: .whitespaces)
        guard t == "1" || t == "2" else { return nil }
        return "\(calendarYear)-\(t)"
    }

    static func weekOn(_ date: Date = Date()) -> Int? {
        guard let file = load() else { return nil }
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        let today = Calendar.current.startOfDay(for: date)
        for semester in file.semesters {
            guard let start = formatter.date(from: semester.startDate),
                  let teachingEnd = formatter.date(from: semester.teachingEndDate) else { continue }
            if today < start || today > teachingEnd { continue }
            let days = Calendar.current.dateComponents([.day], from: start, to: today).day ?? 0
            return days / 7 + 1
        }
        return nil
    }
}

enum FestivalTheme {
    static func current(date: Date = Date()) -> (title: String, subtitle: String)? {
        let cal = Calendar.current
        let m = cal.component(.month, from: date)
        let d = cal.component(.day, from: date)
        if m == 1 && d == 1 { return ("元旦", "新年快乐") }
        if m == 12 && d == 24 { return ("平安夜", "平安喜乐") }
        if m == 12 && d == 25 { return ("圣诞节", "圣诞快乐") }
        if m == 10 && d == 31 { return ("万圣节", "万圣夜快乐") }
        return nil
    }
}

enum TeachingProcessDecoder {
    private static let glyphs: [(String, String)] = [
        ("::", "科研训练"), ("□", "理论教学"), ("口", "理论教学"), ("※", "课程设计"),
        ("﹡", "毕业设计"), ("＊", "毕业设计"), ("*", "毕业设计"), ("■", "学年设计"),
        ("²", "科研训练"), ("§", "科研训练"), ("©", "认识实习"), ("Ä", "电工电子实习"),
        ("◆", "电工电子实习"), ("#", "计算机实践"), ("﹟", "计算机实践"), ("＃", "计算机实践"),
        ("╳", "工程训练"), ("Ⅹ", "工程训练"), ("X", "工程训练"), ("△", "生产实习"),
        ("○", "入学教育"), ("：", "考试"), (":", "考试"), ("★", "军训"), ("☆", "军训"),
        ("＋", "毕业教育"), ("+", "毕业教育"), ("＝", "假期"), ("=", "假期"),
        ("—", "常规教学"), ("－", "常规教学"), ("-", "常规教学"), ("–", "常规教学"),
        ("∨", "运动会/节假日"), ("V", "运动会/节假日"), ("⊙", "外地教学"), ("◎", "技能训练"),
        ("▲", "课程实践"), ("◇", "专业实习"), ("∮", "专业实践"), ("¤", "语言实践"),
        ("⊕", "综合实践"), ("∞", "创新创业实践")
    ].sorted { $0.0.count > $1.0.count }

    static func decodePattern(_ encoded: String) -> [String] {
        guard encoded.hasPrefix("|") else { return [] }
        return encoded.dropFirst().split(separator: "|", omittingEmptySubsequences: false).map(String.init)
    }

    static func label(for cell: String) -> String {
        let text = cell.replacingOccurrences(of: " ", with: "").replacingOccurrences(of: "／", with: "/")
        if text.isEmpty { return "常规教学" }
        return text.split(separator: "/", omittingEmptySubsequences: false).map { segmentLabel(String($0)) }.joined(separator: " / ")
    }

    private static func segmentLabel(_ raw: String) -> String {
        var text = raw.trimmingCharacters(in: CharacterSet(charactersIn: "（）()"))
        if text.isEmpty { return "常规教学" }
        var labels: [String] = []
        var note = ""
        while !text.isEmpty {
            if let match = glyphs.first(where: { text.hasPrefix($0.0) }) {
                if !note.isEmpty, !labels.isEmpty {
                    labels[labels.count - 1] += note
                    note = ""
                }
                labels.append(match.1)
                text.removeFirst(match.0.count)
            } else {
                note.append(text.removeFirst())
            }
        }
        if !note.isEmpty {
            if labels.isEmpty { labels.append(note) }
            else { labels[labels.count - 1] += note }
        }
        return labels.joined(separator: "、")
    }
}

enum BundleJSON {
    static func load<T: Decodable>(_ name: String) -> T? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return nil }
        return try? JSONDecoder().decode(T.self, from: data)
    }

    static func string(_ name: String) -> String? {
        guard let url = Bundle.main.url(forResource: name, withExtension: "json") else { return nil }
        return try? String(contentsOf: url, encoding: .utf8)
    }
}
