import Foundation

enum SectionMode: String, CaseIterable, Identifiable {
    case combine, base
    var id: String { rawValue }
    var label: String { self == .combine ? "大节" : "小节" }
}

enum TimetableViewMode: String, CaseIterable, Identifiable {
    case week, day, lesson
    var id: String { rawValue }
    var label: String {
        switch self {
        case .week: return "周"
        case .day: return "日"
        case .lesson: return "课"
        }
    }
}

struct UpcomingPlan: Equatable {
    var targetWeek: Int
    var targetDay: Int
    var isToday: Bool
    var isTomorrow: Bool
    var isSameWeek: Bool
    var entries: [TimetableCell]
    var headerPrefix: String
    var pillLabel: String
}

struct CurrentSlotHighlight: Equatable {
    var period: Int
    var ongoing: Bool
    var progress: Double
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

    static func combineSlot(for section: Int) -> TimeSlot {
        combineSlots.first { $0.period == section } ?? combineSlots[0]
    }

    static func minutes(from hhmm: String) -> Int? {
        let parts = hhmm.trimmingCharacters(in: .whitespaces).split(separator: ":")
        guard parts.count == 2, let h = Int(parts[0]), let m = Int(parts[1]) else { return nil }
        return h * 60 + m
    }

    static func todayDayOfWeek(date: Date = Date()) -> Int {
        let wd = Calendar.current.component(.weekday, from: date)
        return wd == 1 ? 7 : wd - 1
    }

    static func slotTimeRange(for cell: TimetableCell) -> (start: String, end: String) {
        if !cell.customStartTime.isEmpty && !cell.customEndTime.isEmpty {
            return (cell.customStartTime, cell.customEndTime)
        }
        if !cell.customTimeText.isEmpty {
            let parts = cell.customTimeText.split(separator: "-").map { $0.trimmingCharacters(in: .whitespaces) }
            if parts.count >= 2 { return (parts[0], parts[1]) }
        }
        let slot = combineSlot(for: cell.sectionIndex)
        return (slot.start, slot.end)
    }

    static func nearestCombineSection(for startTime: String) -> Int {
        guard let target = minutes(from: startTime) else { return 1 }
        var best = 1
        var bestDiff = Int.max
        for slot in combineSlots {
            if let s = minutes(from: slot.start) {
                let diff = abs(target - s)
                if diff < bestDiff {
                    bestDiff = diff
                    best = slot.period
                }
            }
        }
        return best
    }

    static func currentSlotHighlight(mode: SectionMode, now: Date = Date()) -> CurrentSlotHighlight? {
        let list = slots(for: mode)
        guard let firstStart = minutes(from: list.first?.start ?? "08:10"),
              let lastEnd = minutes(from: list.last?.end ?? "21:30") else { return nil }
        let comps = Calendar.current.dateComponents([.hour, .minute], from: now)
        let nowMin = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
        if nowMin < firstStart - 40 || nowMin > lastEnd + 10 { return nil }
        for slot in list {
            guard let s = minutes(from: slot.start), let e = minutes(from: slot.end) else { continue }
            if nowMin >= s && nowMin <= e {
                let progress = e > s ? Double(nowMin - s) / Double(e - s) : 0
                return CurrentSlotHighlight(period: slot.period, ongoing: true, progress: progress)
            }
            if nowMin < s {
                return CurrentSlotHighlight(period: slot.period, ongoing: false, progress: 0)
            }
        }
        return nil
    }

    static func courseStatusLabel(cell: TimetableCell, week: Int, currentWeek: Int, now: Date = Date()) -> (label: String, isOngoing: Bool, isFinished: Bool) {
        let todayDay = todayDayOfWeek(date: now)
        if week < currentWeek { return ("已结束", false, true) }
        if week > currentWeek { return ("后续课程", false, false) }
        if cell.day < todayDay { return ("已结束", false, true) }
        if cell.day > todayDay { return ("后续课程", false, false) }
        let range = slotTimeRange(for: cell)
        guard let s = minutes(from: range.start), let e = minutes(from: range.end) else {
            return ("今日课程", false, false)
        }
        let comps = Calendar.current.dateComponents([.hour, .minute], from: now)
        let nowMin = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
        if nowMin > e { return ("已结束", false, true) }
        if nowMin >= s { return ("上课中", true, false) }
        if s - nowMin <= 30 { return ("即将开始", false, false) }
        return ("待上课", false, false)
    }

    static func isCourseActiveInWeek(_ weeksExpr: String?, targetWeek: Int) -> Bool {
        guard let weeksExpr, !weeksExpr.trimmingCharacters(in: .whitespaces).isEmpty else { return true }
        let isOdd = weeksExpr.contains("单")
        let isEven = weeksExpr.contains("双")
        if isOdd && targetWeek % 2 == 0 { return false }
        if isEven && targetWeek % 2 != 0 { return false }
        guard let regex = try? NSRegularExpression(pattern: #"\d+(?:-\d+)?"#) else { return true }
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
        for move in overrides.reschedules {
            let targetW = move.effectiveTargetWeek
            if move.week == week, let idx = result.firstIndex(where: { $0.id == move.cellId }) {
                result[idx].isMovedOut = true
                let destDay = dayNames[max(0, min(6, move.toDay - 1))]
                let weekPrefix = targetW != move.week ? "第\(targetW)周 " : ""
                result[idx].movedToLabel = "\(weekPrefix)\(destDay) 第\(move.toSection)大节"
            }
            if targetW == week, let origin = cells.first(where: { $0.id == move.cellId }) {
                var moved = origin
                moved.id = "\(move.cellId)-moved-\(move.id)"
                moved.day = move.toDay
                moved.sectionIndex = move.toSection
                moved.sectionLabel = "第\(move.toSection)大节"
                if let loc = move.newLocation, !loc.isEmpty { moved.location = loc }
                if let t = move.newTeacher, !t.isEmpty { moved.teacher = t }
                if let n = move.note, !n.isEmpty { moved.note = n }
                moved.isRescheduled = true
                moved.rescheduleId = move.id
                moved.isMovedOut = false
                moved.isCancelled = false
                let fromDayName = dayNames[max(0, min(6, move.fromDay - 1))]
                let fromWeekPrefix = targetW != move.week ? "第\(move.week)周 " : ""
                moved.originSummary = "\(fromWeekPrefix)\(fromDayName) 第\(move.fromSection)大节"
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

    static func resolveVisibleDays(cells: [TimetableCell], week: Int, currentWeek: Int, hideWeekend: Bool, rescheduleMode: Bool, todayDay: Int = todayDayOfWeek()) -> [Int] {
        guard hideWeekend && !rescheduleMode else { return Array(1...7) }
        let hasWeekendClass = cells.contains { $0.day >= 6 && !$0.isMovedOut }
        let isTodayWeekend = week == currentWeek && todayDay >= 6
        return (hasWeekendClass || isTodayWeekend) ? Array(1...7) : Array(1...5)
    }

    static func resolveUpcoming(cells: [TimetableCell], overrides: TimetableOverridesPayload, currentWeek: Int, totalWeeks: Int = maxTeachingWeek, now: Date = Date()) -> UpcomingPlan? {
        let todayDay = todayDayOfWeek(date: now)
        let comps = Calendar.current.dateComponents([.hour, .minute], from: now)
        let nowMin = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
        let maxW = max(currentWeek, totalWeeks)

        func activeDayCells(week: Int, day: Int) -> [TimetableCell] {
            applyOverrides(cells: cells, overrides: overrides, week: week)
                .filter { cell in
                    let weekActive = cell.isCustomCourse || isCourseActiveInWeek(cell.weeks, targetWeek: week) || cell.isRescheduled
                    return weekActive && cell.day == day && !cell.isCancelled && !cell.isMovedOut
                }
                .sorted { $0.sectionIndex < $1.sectionIndex }
        }

        // 1. Today's remaining courses
        let todayRemaining = activeDayCells(week: currentWeek, day: todayDay).filter { cell in
            let endStr = slotTimeRange(for: cell).end
            guard let endMin = minutes(from: endStr) else { return true }
            return endMin >= nowMin
        }
        if !todayRemaining.isEmpty {
            return UpcomingPlan(
                targetWeek: currentWeek,
                targetDay: todayDay,
                isToday: true,
                isTomorrow: false,
                isSameWeek: true,
                entries: todayRemaining,
                headerPrefix: "下一节",
                pillLabel: "\(todayRemaining.count) 节待上"
            )
        }

        // 2. Remaining days of current week
        if todayDay < 7 {
            for day in (todayDay + 1)...7 {
                let dayList = activeDayCells(week: currentWeek, day: day)
                if !dayList.isEmpty {
                    let isTomorrow = day == todayDay + 1
                    let weekday = dayNames[day - 1]
                    return UpcomingPlan(
                        targetWeek: currentWeek,
                        targetDay: day,
                        isToday: false,
                        isTomorrow: isTomorrow,
                        isSameWeek: true,
                        entries: dayList,
                        headerPrefix: isTomorrow ? "明日第一节" : "\(weekday)第一节",
                        pillLabel: isTomorrow ? "明日 \(dayList.count) 节" : "\(weekday) \(dayList.count) 节"
                    )
                }
            }
        }

        // 3. Nearest day in future weeks
        if currentWeek < maxW {
            for week in (currentWeek + 1)...maxW {
                for day in 1...7 {
                    let dayList = activeDayCells(week: week, day: day)
                    if !dayList.isEmpty {
                        let isNextWeek = week == currentWeek + 1
                        let isTomorrow = isNextWeek && todayDay == 7 && day == 1
                        let weekday = dayNames[day - 1]
                        let prefix: String
                        if isNextWeek && isTomorrow {
                            prefix = "下周 · 明日第一节"
                        } else if isNextWeek {
                            prefix = "下\(weekday)第一节"
                        } else if isTomorrow {
                            prefix = "第 \(week) 周 · 明日第一节"
                        } else {
                            prefix = "第 \(week) 周\(weekday)第一节"
                        }
                        return UpcomingPlan(
                            targetWeek: week,
                            targetDay: day,
                            isToday: false,
                            isTomorrow: isTomorrow,
                            isSameWeek: false,
                            entries: dayList,
                            headerPrefix: prefix,
                            pillLabel: "第 \(week) 周 · \(dayList.count) 节"
                        )
                    }
                }
            }
        }
        return nil
    }

    static func dateFor(week: Int, day: Int, currentWeek: Int, now: Date = Date()) -> Date {
        let cal = Calendar.current
        let todayStart = cal.startOfDay(for: now)
        let todayDay = todayDayOfWeek(date: now)
        let offsetDays = (week - currentWeek) * 7 + (day - todayDay)
        return cal.date(byAdding: .day, value: offsetDays, to: todayStart) ?? todayStart
    }

    static func dayDateLabel(week: Int, day: Int, currentWeek: Int, now: Date = Date()) -> String {
        let date = dateFor(week: week, day: day, currentWeek: currentWeek, now: now)
        let cal = Calendar.current
        let m = cal.component(.month, from: date)
        let d = cal.component(.day, from: date)
        return d == 1 ? "\(m)/\(d)" : "\(d)"
    }

    static func monthTitle(week: Int, currentWeek: Int, now: Date = Date()) -> String {
        let start = dateFor(week: week, day: 1, currentWeek: currentWeek, now: now)
        return "\(Calendar.current.component(.month, from: start))月"
    }

    static func monthDayText(_ date: Date) -> String {
        let cal = Calendar.current
        return "\(cal.component(.month, from: date))月\(cal.component(.day, from: date))日"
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

    static func currentSemester(_ date: Date = Date()) -> SchoolCalendarSemester? {
        guard let file = load() else { return nil }
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        let today = Calendar.current.startOfDay(for: date)
        return file.semesters.first { semester in
            guard let start = formatter.date(from: semester.startDate),
                  let teachingEnd = formatter.date(from: semester.teachingEndDate) else { return false }
            return today >= start && today <= teachingEnd
        } ?? file.semesters.last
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
