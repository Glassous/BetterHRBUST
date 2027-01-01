import Foundation

enum SectionMode: String, CaseIterable, Identifiable {
    case combine, base
    var id: String { rawValue }
    var label: String { self == .combine ? L10n.t("大节", "Block") : L10n.t("小节", "Period") }
}

enum TimetableViewMode: String, CaseIterable, Identifiable {
    case week, day, lesson
    var id: String { rawValue }
    var label: String {
        switch self {
        case .week: return L10n.t("周", "Wk")
        case .day: return L10n.t("日", "Day")
        case .lesson: return L10n.t("课", "List")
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
    static var dayNames: [String] { (1...7).map { L10n.weekdayShort($0) } }
    static var dayShortNames: [String] {
        L10n.isEnglish ? ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"] : ["一", "二", "三", "四", "五", "六", "日"]
    }

    static func rescheduleSlotLabel(week: Int?, day: Int, section: Int) -> String {
        let dayName = dayNames[max(0, min(6, day - 1))]
        let weekPrefix: String
        if let week {
            weekPrefix = L10n.isEnglish ? "Week \(week) " : "第\(week)周 "
        } else {
            weekPrefix = ""
        }
        return "\(weekPrefix)\(dayName) \(L10n.blockLabel(section))"
    }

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
        combineSlots.first { $0.period == section } ?? TimeSlot(period: section, start: "", end: "")
    }

    static func minutes(from hhmm: String) -> Int? {
        let parts = hhmm.trimmingCharacters(in: .whitespaces).split(separator: ":")
        guard parts.count == 2, let h = Int(parts[0]), let m = Int(parts[1]),
              (0...23).contains(h), (0...59).contains(m) else { return nil }
        return h * 60 + m
    }

    static func todayDayOfWeek(date: Date = Date()) -> Int {
        let wd = Calendar.current.component(.weekday, from: date)
        return wd == 1 ? 7 : wd - 1
    }

    static func slotTimeRange(for cell: TimetableCell) -> (start: String, end: String) {
        if cell.isExam && cell.customStartTime.isEmpty { return ("—", "—") }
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
            if nowMin >= s && nowMin < e {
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
        if week < currentWeek { return (L10n.t("已结束", "Done"), false, true) }
        if week > currentWeek { return (L10n.t("后续课程", "Upcoming"), false, false) }
        if cell.day < todayDay { return (L10n.t("已结束", "Done"), false, true) }
        if cell.day > todayDay { return (L10n.t("后续课程", "Upcoming"), false, false) }
        let range = slotTimeRange(for: cell)
        guard let s = minutes(from: range.start), let e = minutes(from: range.end) else {
            return (L10n.t("今日课程", "Today's Class"), false, false)
        }
        let comps = Calendar.current.dateComponents([.hour, .minute], from: now)
        let nowMin = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
        if nowMin >= e { return (L10n.t("已结束", "Done"), false, true) }
        if nowMin >= s { return (L10n.t("上课中", "Ongoing"), true, false) }
        if s - nowMin <= 30 { return (L10n.t("即将开始", "Starting Soon"), false, false) }
        return (L10n.t("待上课", "Upcoming"), false, false)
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
                result[idx].movedToLabel = rescheduleSlotLabel(week: targetW != move.week ? targetW : nil, day: move.toDay, section: move.toSection)
            }
            if targetW == week, let origin = cells.first(where: { $0.id == move.cellId }) {
                var moved = origin
                moved.id = "\(move.cellId)-moved-\(move.id)"
                moved.day = move.toDay
                moved.sectionIndex = move.toSection
                moved.sectionLabel = L10n.blockLabel(move.toSection)
                if let loc = move.newLocation, !loc.isEmpty { moved.location = loc }
                if let t = move.newTeacher, !t.isEmpty { moved.teacher = t }
                if let n = move.note, !n.isEmpty { moved.note = n }
                moved.isRescheduled = true
                moved.rescheduleId = move.id
                moved.isMovedOut = false
                moved.isCancelled = false
                moved.originSummary = rescheduleSlotLabel(week: targetW != move.week ? move.week : nil, day: move.fromDay, section: move.fromSection)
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
                    sectionLabel: L10n.blockLabel(custom.sectionIndex),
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

        // The search visits days in order. Reuse the adjusted week until
        // crossing a week boundary, including weeks with no active courses.
        var indexedWeek: Int?
        var byDay: [Int: [TimetableCell]] = [:]
        func activeDayCells(week: Int, day: Int) -> [TimetableCell] {
            if indexedWeek != week {
                let active = applyOverrides(cells: cells, overrides: overrides, week: week).filter { cell in
                    !cell.isCancelled && !cell.isMovedOut &&
                        (cell.isCustomCourse || cell.isRescheduled || isCourseActiveInWeek(cell.weeks, targetWeek: week))
                }
                byDay = Dictionary(grouping: active, by: \.day)
                indexedWeek = week
            }
            return (byDay[day] ?? []).sorted { $0.sectionIndex < $1.sectionIndex }
        }

        // 1. Today's remaining courses
        let todayRemaining = activeDayCells(week: currentWeek, day: todayDay).filter { cell in
            let endStr = slotTimeRange(for: cell).end
            guard let endMin = minutes(from: endStr) else { return true }
            return endMin > nowMin
        }
        if !todayRemaining.isEmpty {
            return UpcomingPlan(
                targetWeek: currentWeek,
                targetDay: todayDay,
                isToday: true,
                isTomorrow: false,
                isSameWeek: true,
                entries: todayRemaining,
                headerPrefix: L10n.t("下一节", "Next Class"),
                pillLabel: L10n.isEnglish ? "\(todayRemaining.count) left today" : "\(todayRemaining.count) 节待上"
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
                        headerPrefix: isTomorrow ? L10n.t("明日第一节", "Tomorrow's First Class") : (L10n.isEnglish ? "First Class on \(weekday)" : "\(weekday)第一节"),
                        pillLabel: isTomorrow ? (L10n.isEnglish ? "Tomorrow · \(dayList.count) \(dayList.count == 1 ? "class" : "classes")" : "明日 \(dayList.count) 节") : (L10n.isEnglish ? "\(weekday) · \(dayList.count) \(dayList.count == 1 ? "class" : "classes")" : "\(weekday) \(dayList.count) 节")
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
                            prefix = L10n.t("下周 · 明日第一节", "Next Week · Tomorrow")
                        } else if isNextWeek {
                            prefix = L10n.isEnglish ? "First Class Next \(weekday)" : "下\(weekday)第一节"
                        } else if isTomorrow {
                            prefix = L10n.isEnglish ? "Week \(week) · Tomorrow" : "第 \(week) 周 · 明日第一节"
                        } else {
                            prefix = L10n.isEnglish ? "Week \(week) \(weekday)" : "第 \(week) 周\(weekday)第一节"
                        }
                        return UpcomingPlan(
                            targetWeek: week,
                            targetDay: day,
                            isToday: false,
                            isTomorrow: isTomorrow,
                            isSameWeek: false,
                            entries: dayList,
                            headerPrefix: prefix,
                            pillLabel: L10n.isEnglish ? "Week \(week) · \(dayList.count) \(dayList.count == 1 ? "class" : "classes")" : "第 \(week) 周 · \(dayList.count) 节"
                        )
                    }
                }
            }
        }
        return nil
    }

    static func monthDayText(_ date: Date) -> String {
        L10n.shortDate(date)
    }

    static func greeting(for date: Date = Date()) -> String {
        let hour = Calendar.current.component(.hour, from: date)
        switch hour {
        case 5..<9: return L10n.t("早上好", "Good morning")
        case 9..<12: return L10n.t("上午好", "Good morning")
        case 12..<14: return L10n.t("中午好", "Good afternoon")
        case 14..<18: return L10n.t("下午好", "Good afternoon")
        default: return L10n.t("晚上好", "Good evening")
        }
    }
}

/// Only a matching term or a dated portal observation may anchor a teaching week.
struct TeachingCalendar {
    let semester: SchoolCalendarSemester?
    let referenceWeek: Int?
    let referenceDate: Date?
    let allowsReference: Bool
    private let calendar = Calendar(identifier: .gregorian)

    init(year: String, term: String, referenceWeek: Int?, referenceDate: Date?,
         now: Date = Date(), file: SchoolCalendarFile? = SchoolCalendar.load()) {
        let id = SchoolCalendar.normalizeSemesterId(year: year, term: term)
        let day = Calendar(identifier: .gregorian).startOfDay(for: now)
        let current = file?.semesters.first {
            guard let start = SchoolCalendar.parseDate($0.startDate),
                  let end = SchoolCalendar.parseDate($0.periodEndDate) else { return false }
            return start <= day && day <= end
        }
        semester = year.isEmpty ? current : file?.semesters.first {
            let parts = $0.label.split(separator: " ")
            guard parts.count == 2, let id else { return false }
            return id == String(parts[0]) + (parts[1] == "春" ? "-1" : "-2")
        }
        allowsReference = current == nil && (year.isEmpty || id != nil)
        self.referenceWeek = referenceWeek
        self.referenceDate = referenceDate
    }

    var total: Int { semester?.teachingWeeks ?? 20 }

    func date(week: Int, day: Int) -> Date? {
        guard (1...total).contains(week), (1...7).contains(day) else { return nil }
        if let semester, let start = SchoolCalendar.parseDate(semester.startDate) {
            return calendar.date(byAdding: .day, value: (week - 1) * 7 + day - 1, to: start)
        }
        guard allowsReference, let referenceWeek, (1...total).contains(referenceWeek), let referenceDate else { return nil }
        let offset = (week - referenceWeek) * 7 + day - TimetableLogic.todayDayOfWeek(date: referenceDate)
        return calendar.date(byAdding: .day, value: offset, to: calendar.startOfDay(for: referenceDate))
    }

    func week(on instant: Date) -> Int? {
        let day = calendar.startOfDay(for: instant)
        guard let start = date(week: 1, day: 1), day >= start else { return nil }
        if let semester {
            guard let end = SchoolCalendar.parseDate(semester.teachingEndDate), day <= end else { return nil }
        } else if let referenceDate, day < calendar.startOfDay(for: referenceDate) { return nil }
        guard let days = calendar.dateComponents([.day], from: start, to: day).day else { return nil }
        let week = days / 7 + 1
        return week <= total ? week : nil
    }

    /// 校历范围内判断（包含考试周与本学期内补考/缓考）。
    func containsSemesterDate(_ instant: Date) -> Bool {
        guard let semester,
              let start = SchoolCalendar.parseDate(semester.startDate),
              let periodEnd = SchoolCalendar.parseDate(semester.periodEndDate) else {
            return true
        }
        let day = calendar.startOfDay(for: instant)
        return day >= start && day <= periodEnd
    }

    /// 估算任意日期所在周次（超出教学周的考试周也会返回 `total + 1` 等周次）。
    func estimatedWeek(on instant: Date) -> Int? {
        if let teaching = week(on: instant) { return teaching }
        let day = calendar.startOfDay(for: instant)
        guard let start = date(week: 1, day: 1), day >= start else { return nil }
        guard let days = calendar.dateComponents([.day], from: start, to: day).day else { return nil }
        return days / 7 + 1
    }

    func status(for cell: TimetableCell, week: Int, now: Date = Date()) -> (label: String, isOngoing: Bool, isFinished: Bool) {
        guard let date = date(week: week, day: cell.day) else {
            return (L10n.t("日期待确认", "Date unconfirmed"), false, false)
        }
        let today = calendar.startOfDay(for: now)
        if date < today { return (L10n.t("已结束", "Done"), false, true) }
        if date > today { return (L10n.t("后续课程", "Upcoming"), false, false) }
        return TimetableLogic.courseStatusLabel(cell: cell, week: week, currentWeek: week, now: now)
    }

    func dayLabel(week: Int, day: Int) -> String {
        guard let date = date(week: week, day: day) else { return "" }
        let d = calendar.component(.day, from: date)
        return d == 1 ? "\(calendar.component(.month, from: date))/1" : String(d)
    }

    func monthTitle(week: Int) -> String {
        guard let start = date(week: week, day: 1) else { return "" }
        let month = calendar.component(.month, from: start)
        return L10n.isEnglish ? ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"][month - 1] : "\(month)月"
    }
}

enum SchoolCalendar {
    private static let bundled: SchoolCalendarFile? = BundleJSON.load("school-calendar")
    static func load() -> SchoolCalendarFile? { bundled }

    static func normalizeSemesterId(year: String, term: String) -> String? {
        guard let rawYear = Int(year.trimmingCharacters(in: .whitespaces)), rawYear > 0 else { return nil }
        let calendarYear = (1...199).contains(rawYear) ? 1980 + rawYear : rawYear
        let t = term.trimmingCharacters(in: .whitespaces)
        guard t == "1" || t == "2" else { return nil }
        return "\(calendarYear)-\(t)"
    }

    static func parseDate(_ value: String) -> Date? {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        formatter.isLenient = false
        return formatter.date(from: value)
    }

    static func currentSemester(_ date: Date = Date()) -> SchoolCalendarSemester? {
        guard let file = load() else { return nil }
        let today = Calendar.current.startOfDay(for: date)
        return file.semesters.first { semester in
            guard let start = parseDate(semester.startDate),
                  let periodEnd = parseDate(semester.periodEndDate) else { return false }
            return today >= start && today <= periodEnd
        }
    }

    static func weekOn(_ date: Date = Date()) -> Int? {
        guard let semester = currentSemester(date),
              let start = parseDate(semester.startDate),
              let teachingEnd = parseDate(semester.teachingEndDate) else { return nil }
        let today = Calendar.current.startOfDay(for: date)
        guard today >= start && today <= teachingEnd else { return nil }
        let days = Calendar.current.dateComponents([.day], from: start, to: today).day ?? 0
        return days / 7 + 1
    }

    // 本地校历优先于曾同步的周次；假期锚定原学期最后一周供离线回顾。
    static func resolvedCurrentWeek(cached: Int, date: Date = Date()) -> Int {
        weekOn(date) ?? currentSemester(date)?.teachingWeeks ?? min(26, max(1, cached))
    }

}

enum VacationKind: Equatable {
    case winter, summer

    var title: String { self == .winter ? L10n.t("寒假快乐", "Happy Winter Break") : L10n.t("暑假快乐", "Happy Summer Break") }
    var subtitle: String { self == .winter ? L10n.t("去享受寒假吧", "Enjoy your winter break") : L10n.t("去享受暑假吧", "Enjoy your summer break") }
    var mascotAsset: String { self == .winter ? "holiday_winter" : "holiday_summer" }
}

struct FestivalInfo: Equatable {
    var id: String
    var label: String
    var title: String
    var subtitle: String
    var mascotAsset: String
    var isWinterSnowSeason: Bool
}

enum FestivalTheme {
    private static let lunarInfo: [Int] = [
        0x04bd8, 0x04ae0, 0x0a570, 0x054d5, 0x0d260, 0x0d950, 0x16554, 0x056a0, 0x09ad0, 0x055d2,
        0x04ae0, 0x0a5b6, 0x0a4d0, 0x0d250, 0x1d255, 0x0b540, 0x0d6a0, 0x0ada2, 0x095b0, 0x14977,
        0x04970, 0x0a4b0, 0x0b4b5, 0x06a50, 0x06d40, 0x1ab54, 0x02b60, 0x09570, 0x052f2, 0x04970,
        0x06566, 0x0d4a0, 0x0ea50, 0x16a95, 0x05ad0, 0x02b60, 0x186e3, 0x092e0, 0x1c8d7, 0x0c950,
        0x0d4a0, 0x1d8a6, 0x0b550, 0x056a0, 0x1a5b4, 0x025d0, 0x092d0, 0x0d2b2, 0x0a950, 0x0b557,
        0x06ca0, 0x0b550, 0x15355, 0x04da0, 0x0a5b0, 0x14573, 0x052b0, 0x0a9a8, 0x0e950, 0x06aa0,
        0x0aea6, 0x0ab50, 0x04b60, 0x0aae4, 0x0a570, 0x05260, 0x0f263, 0x0d950, 0x05b57, 0x056a0,
        0x096d0, 0x04dd5, 0x04ad0, 0x0a4d0, 0x0d4d4, 0x0d250, 0x0d558, 0x0b540, 0x0b6a0, 0x195a6,
        0x095b0, 0x049b0, 0x0a974, 0x0a4b0, 0x0b27a, 0x06a50, 0x06d40, 0x0af46, 0x0ab60, 0x09570,
        0x04af5, 0x04970, 0x064b0, 0x074a3, 0x0ea50, 0x06b58, 0x05ac0, 0x0ab60, 0x096d5, 0x092e0,
        0x0c960, 0x0d954, 0x0d4a0, 0x0da50, 0x07552, 0x056a0, 0x0abb7, 0x025d0, 0x092d0, 0x0cab5,
        0x0a950, 0x0b4a0, 0x0baa4, 0x0ad50, 0x055d9, 0x04ba0, 0x0a5b0, 0x15176, 0x052b0, 0x0a930,
        0x07954, 0x06aa0, 0x0ad50, 0x05b52, 0x04b60, 0x0a6e6, 0x0a4e0, 0x0d260, 0x0ea65, 0x0d530,
        0x05aa0, 0x076a3, 0x096d0, 0x04afb, 0x04ad0, 0x0a4d0, 0x1d0b6, 0x0d250, 0x0d520, 0x0dd45,
        0x0b5a0, 0x056d0, 0x055b2, 0x049b0, 0x0a577, 0x0a4b0, 0x0aa50, 0x1b255, 0x06d20, 0x0ada0,
        0x14b63, 0x09370, 0x049f8, 0x04970, 0x064b0, 0x168a6, 0x0ea50, 0x06b20, 0x1a6c4, 0x0aae0,
        0x092e0, 0x0d2e3, 0x0c960, 0x0d557, 0x0d4a0, 0x0da50, 0x05d55, 0x056a0, 0x0a6d0, 0x055d4,
        0x052d0, 0x0a9b8, 0x0a950, 0x0b4a0, 0x0b6a6, 0x0ad50, 0x055a0, 0x0aba4, 0x0a5b0, 0x052b0,
        0x0b273, 0x06930, 0x07337, 0x06aa0, 0x0ad50, 0x14b55, 0x04b60, 0x0a570, 0x054e4, 0x0d260,
        0x0e968, 0x0d520, 0x0daa0, 0x16aa6, 0x056d0, 0x04ae0, 0x0a9d4, 0x0a4d0, 0x0d150, 0x0f252,
        0x0d520
    ]

    private static var gregorian: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Asia/Shanghai") ?? .current
        return cal
    }

    private static func makeDate(_ y: Int, _ m: Int, _ d: Int) -> Date? {
        gregorian.date(from: DateComponents(year: y, month: m, day: d))
    }

    private static func sameDay(_ a: Date?, _ b: Date) -> Bool {
        guard let a else { return false }
        return gregorian.isDate(a, inSameDayAs: b)
    }

    private static func lunarYearDays(_ year: Int) -> Int {
        let info = lunarInfo[year - 1900]
        var sum = 348
        for m in 1...12 where (info & (1 << (16 - m))) != 0 { sum += 1 }
        if (info & 0xf) != 0 { sum += (info & 0x10000) != 0 ? 30 : 29 }
        return sum
    }

    static func lunarToSolar(year: Int, month: Int, day: Int) -> Date? {
        guard (1900...2100).contains(year), (1...12).contains(month),
              let base = makeDate(1900, 1, 31) else { return nil }
        var offset = 0
        for y in 1900..<year { offset += lunarYearDays(y) }
        let info = lunarInfo[year - 1900]
        let leap = info & 0xf
        for m in 1..<month {
            offset += (info & (1 << (16 - m))) != 0 ? 30 : 29
            if leap > 0 && m == leap { offset += (info & 0x10000) != 0 ? 30 : 29 }
        }
        offset += day - 1
        return gregorian.date(byAdding: .day, value: offset, to: base)
    }

    static func easterSunday(year: Int) -> Date? {
        let a = year % 19, b = year / 100, c = year % 100
        let d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3
        let h = (19 * a + b - d - g + 15) % 30
        let i = c / 4, k = c % 4
        let l = (32 + 2 * e + 2 * i - h - k) % 7
        let m = (a + 11 * h + 22 * l) / 451
        let n = h + l - 7 * m + 114
        return makeDate(year, n / 31, (n % 31) + 1)
    }

    static func thanksgivingDay(year: Int) -> Date? {
        guard let nov1 = makeDate(year, 11, 1) else { return nil }
        let wd = gregorian.component(.weekday, from: nov1) // 1=Sun .. 5=Thu
        let isoWd = wd == 1 ? 7 : wd - 1
        let day = 22 + ((4 - isoWd + 7) % 7)
        return makeDate(year, 11, day)
    }

    static func setsubunDate(year: Int) -> Date? {
        guard let feb1 = makeDate(year, 2, 1), let epoch = makeDate(1970, 1, 1) else { return nil }
        let epochDays = gregorian.dateComponents([.day], from: epoch, to: feb1).day ?? 0
        var jd = 2440587.5 + Double(epochDays)
        for _ in 0..<12 {
            let t = (jd - 2451545.0) / 36525.0
            let l0 = (280.46646 + 36000.76983 * t + 0.0003032 * t * t).truncatingRemainder(dividingBy: 360.0)
            let m = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * .pi / 180.0
            let c = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(m)
                + (0.019993 - 0.000101 * t) * sin(2.0 * m)
                + 0.000289 * sin(3.0 * m)
            let omega = (125.04 - 1934.136 * t) * .pi / 180.0
            let lon = l0 + c - 0.00569 - 0.00478 * sin(omega)
            var diff = (315.0 - lon).truncatingRemainder(dividingBy: 360.0)
            if diff > 180.0 { diff -= 360.0 } else if diff < -180.0 { diff += 360.0 }
            jd += diff / 0.9856
        }
        let jstDayNum = Int(floor(jd + 9.0 / 24.0 - 2440587.5)) - 1
        return gregorian.date(byAdding: .day, value: jstDayNum, to: epoch)
    }

    static func yiPengDate(year: Int) -> Date? {
        guard let epoch = makeDate(1970, 1, 1) else { return nil }
        let k0 = round((Double(year) + 10.6 / 12.0 - 2000.0) * 12.3685)
        for dk in -1...1 {
            let k = k0 + Double(dk) + 0.5
            let t = k / 1236.85
            var jde = 2451550.09766 + 29.530588861 * k + 0.00015437 * t * t - 0.000000150 * t * t * t
            let m = (2.5534 + 29.10535670 * k - 0.0000014 * t * t) * .pi / 180.0
            let mp = (201.5643 + 385.81693528 * k + 0.0107582 * t * t) * .pi / 180.0
            let f = (160.7108 + 390.67050284 * k - 0.0016118 * t * t) * .pi / 180.0
            jde += -0.40614 * sin(mp) + 0.17302 * sin(m) + 0.01614 * sin(2.0 * mp)
                + 0.01043 * sin(2.0 * f) + 0.00734 * sin(mp - m) - 0.00515 * sin(mp + m)
            let dayNum = Int(floor(jde + 1.0 / 24.0 - 2440587.5))
            if let d = gregorian.date(byAdding: .day, value: dayNum, to: epoch),
               gregorian.component(.year, from: d) == year,
               gregorian.component(.month, from: d) == 11 {
                return d
            }
        }
        return nil
    }

    static func current(date: Date = Date()) -> FestivalInfo? {
        let comps = gregorian.dateComponents([.year, .month, .day], from: date)
        guard let y = comps.year, let m = comps.month, let d = comps.day else { return nil }

        if m == 1 && d == 1 {
            return FestivalInfo(id: "new_year", label: L10n.t("元旦", "New Year's Day"), title: L10n.t("元旦快乐", "Happy New Year"), subtitle: L10n.t("新年伊始，万事胜意，祝你元旦快乐！", "A fresh start and every good wish — Happy New Year!"), mascotAsset: "holiday_new_year", isWinterSnowSeason: true)
        }
        if let spring = lunarToSolar(year: y, month: 1, day: 1) {
            if let chuxi = gregorian.date(byAdding: .day, value: -1, to: spring), sameDay(chuxi, date) {
                return FestivalInfo(id: "chuxi", label: L10n.t("除夕", "Chinese New Year's Eve"), title: L10n.t("除夕快乐", "Happy Chinese New Year's Eve"), subtitle: L10n.t("辞旧迎新，阖家团圆，祝你除夕夜平安顺遂！", "Farewell to the old year, reunion with family — a peaceful New Year's Eve!"), mascotAsset: "holiday_chuxi", isWinterSnowSeason: true)
            }
            if sameDay(spring, date) {
                return FestivalInfo(id: "spring_festival", label: L10n.t("春节", "Spring Festival"), title: L10n.t("春节快乐", "Happy Spring Festival"), subtitle: L10n.t("岁岁常欢愉，年年皆胜意，祝你新春快乐！", "Joy in every year and success in every season — Happy Spring Festival!"), mascotAsset: "holiday_spring_festival", isWinterSnowSeason: true)
            }
        }
        if sameDay(setsubunDate(year: y), date) {
            return FestivalInfo(id: "setsubun", label: L10n.t("节分", "Setsubun"), title: L10n.t("节分快乐", "Happy Setsubun"), subtitle: L10n.t("福气临门，驱邪纳吉，祝你节分迎春顺遂！", "Good fortune at the door — a smooth Setsubun and a welcome spring!"), mascotAsset: "holiday_setsubun", isWinterSnowSeason: true)
        }
        if sameDay(lunarToSolar(year: y, month: 1, day: 15), date) {
            return FestivalInfo(id: "lantern_festival", label: L10n.t("元宵节", "Lantern Festival"), title: L10n.t("元宵节快乐", "Happy Lantern Festival"), subtitle: L10n.t("花好月圆，灯火可亲，祝你元宵节快乐！", "Full moon, warm lanterns — Happy Lantern Festival!"), mascotAsset: "holiday_lantern_festival", isWinterSnowSeason: true)
        }
        if sameDay(easterSunday(year: y), date) {
            return FestivalInfo(id: "easter", label: L10n.t("复活节", "Easter"), title: L10n.t("复活节快乐", "Happy Easter"), subtitle: L10n.t("春意盎然，愿惊喜与好运常伴！", "Spring is here — may surprises and good luck stay with you!"), mascotAsset: "holiday_easter", isWinterSnowSeason: false)
        }
        if sameDay(lunarToSolar(year: y, month: 5, day: 5), date) {
            return FestivalInfo(id: "dragon_boat", label: L10n.t("端午节", "Dragon Boat Festival"), title: L10n.t("端午安康", "Happy Dragon Boat Festival"), subtitle: L10n.t("粽香飘溢，龙舟竞渡，祝你端午安康顺遂！", "Zongzi and racing boats — health and ease this Dragon Boat Festival!"), mascotAsset: "holiday_dragon_boat", isWinterSnowSeason: false)
        }
        if sameDay(lunarToSolar(year: y, month: 8, day: 15), date) {
            return FestivalInfo(id: "mid_autumn", label: L10n.t("中秋节", "Mid-Autumn Festival"), title: L10n.t("中秋快乐", "Happy Mid-Autumn Festival"), subtitle: L10n.t("但愿人长久，千里共婵娟，祝你中秋快乐！", "May we live long and share this moon — Happy Mid-Autumn Festival!"), mascotAsset: "holiday_mid_autumn", isWinterSnowSeason: false)
        }
        if m == 10 && d == 31 {
            return FestivalInfo(id: "halloween", label: L10n.t("万圣节", "Halloween"), title: L10n.t("万圣节快乐", "Happy Halloween"), subtitle: L10n.t("不给糖就捣蛋，祝你今晚开心！", "Trick or treat — have a fun night!"), mascotAsset: "holiday_halloween", isWinterSnowSeason: false)
        }
        if sameDay(yiPengDate(year: y), date) {
            return FestivalInfo(id: "yi_peng", label: L10n.t("天灯节", "Yi Peng"), title: L10n.t("天灯节快乐", "Happy Yi Peng"), subtitle: L10n.t("万盏天灯祈愿，水灯随波照夜，祝你岁岁平安！", "Sky lanterns and floating lights — peace in every year!"), mascotAsset: "holiday_yi_peng", isWinterSnowSeason: false)
        }
        if sameDay(thanksgivingDay(year: y), date) {
            return FestivalInfo(id: "thanksgiving", label: L10n.t("感恩节", "Thanksgiving"), title: L10n.t("感恩节快乐", "Happy Thanksgiving"), subtitle: L10n.t("心怀感恩，岁岁温暖，祝你感恩节快乐！", "Gratitude and warmth — Happy Thanksgiving!"), mascotAsset: "holiday_thanksgiving", isWinterSnowSeason: false)
        }
        if m == 12 && d == 24 {
            return FestivalInfo(id: "christmas_eve", label: L10n.t("平安夜", "Christmas Eve"), title: L10n.t("平安夜快乐", "Merry Christmas Eve"), subtitle: L10n.t("岁岁平安，夜夜好梦，祝你平安夜快乐！", "Peace each year and sweet dreams — Merry Christmas Eve!"), mascotAsset: "holiday_christmas_eve", isWinterSnowSeason: true)
        }
        if m == 12 && d == 25 {
            return FestivalInfo(id: "christmas", label: L10n.t("圣诞节", "Christmas"), title: L10n.t("圣诞快乐", "Merry Christmas"), subtitle: L10n.t("愿冬日暖意与好运常伴，祝你圣诞快乐！", "Winter warmth and good luck — Merry Christmas!"), mascotAsset: "holiday_christmas", isWinterSnowSeason: true)
        }
        return nil
    }

    static func vacation(date: Date = Date(), currentWeek: Int, totalWeeks: Int) -> VacationKind? {
        let month = gregorian.component(.month, from: date)
        if SchoolCalendar.weekOn(date) == nil || currentWeek > totalWeeks {
            return (month >= 6 && month <= 9) ? .summer : .winter
        }
        return nil
    }
}

enum TeachingProcessDecoder {
    struct Progress: Equatable {
        let phase: String
        let week: Int?
        var label: String {
            switch phase {
            case "active": return L10n.weekLabel(week ?? 0)
            case "upcoming": return L10n.t("该学期尚未开始", "Term not started")
            case "ended": return L10n.t("该学期已结束", "Term ended")
            default: return L10n.t("原表未覆盖今天", "No entry for today")
            }
        }
    }

    static func localDay(_ date: Date = Date()) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .current
        let p = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", p.year ?? 0, p.month ?? 0, p.day ?? 0)
    }

    static func termOn(_ weeks: [ProcessWeek], day: String = localDay()) -> Progress {
        let covered = weeks.filter { $0.w > 0 && !$0.mon.isEmpty && $0.sun >= $0.mon }
        if let week = covered.first(where: { $0.mon <= day && day <= $0.sun }) {
            return Progress(phase: "active", week: week.w)
        }
        if let first = covered.map(\.mon).min(), day < first { return Progress(phase: "upcoming", week: nil) }
        if let last = covered.map(\.sun).max(), day > last { return Progress(phase: "ended", week: nil) }
        return Progress(phase: "unknown", week: nil)
    }

    static func selectedSemester(_ semesters: [ProcessSemester], id: String?, day: String = localDay()) -> ProcessSemester? {
        if let id, let selected = semesters.first(where: { $0.id == id }) { return selected }
        return semesters.first(where: { termOn($0.weeks, day: day).week != nil }) ?? semesters.first
    }

    static func classStage(_ cells: [String], week: Int) -> String? {
        guard week > 0, cells.indices.contains(week - 1) else { return nil }
        return label(for: cells[week - 1])
    }

    /// Display-only mapping. `label(for:)` / `classStage` stay Chinese for tests and comparisons.
    static func displayStageLabel(_ raw: String) -> String {
        guard L10n.isEnglish else { return raw }
        return raw.split(separator: " / ", omittingEmptySubsequences: false).map { segment in
            String(segment).split(separator: "、", omittingEmptySubsequences: false).map { mapStageName(String($0)) }.joined(separator: ", ")
        }.joined(separator: " / ")
    }

    private static func mapStageName(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let mapped = stageNameMap[trimmed] { return mapped }
        if let (zh, en) = stageNameMap.filter({ trimmed.hasPrefix($0.key) }).max(by: { $0.key.count < $1.key.count }) {
            return en + String(trimmed.dropFirst(zh.count))
        }
        return raw
    }

    private static let stageNameMap: [String: String] = [
        "科研训练": "Research Training",
        "理论教学": "Theory Classes",
        "课程设计": "Course Design",
        "毕业设计": "Graduation Project",
        "学年设计": "Year Design",
        "认识实习": "Introductory Internship",
        "电工电子实习": "Electrical & Electronic Practice",
        "计算机实践": "Computer Practice",
        "工程训练": "Engineering Training",
        "生产实习": "Production Internship",
        "入学教育": "Orientation",
        "考试": "Exam",
        "军训": "Military Training",
        "毕业教育": "Graduation Education",
        "假期": "Break",
        "常规教学": "Regular Classes",
        "运动会/节假日": "Sports Meet / Holidays",
        "外地教学": "Off-campus Teaching",
        "技能训练": "Skills Training",
        "课程实践": "Course Practice",
        "专业实习": "Major Internship",
        "专业实践": "Major Practice",
        "语言实践": "Language Practice",
        "综合实践": "Comprehensive Practice",
        "创新创业实践": "Innovation & Entrepreneurship Practice"
    ]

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

// MARK: - Exam Projection into Timetable (Aligned with Android TimetableOverrides.buildExamTimetableCells)

extension TimetableLogic {
    static func filterExamsForSemester(_ exams: [ExamItem], calendar: TeachingCalendar) -> [ExamItem] {
        guard !exams.isEmpty else { return [] }
        return exams.filter { exam in
            guard let date = AcademicParsers.parseExamDate(exam.time) else { return false }
            return calendar.containsSemesterDate(date)
        }
    }

    static func buildExamCells(exams: [ExamItem], week: Int, calendar: TeachingCalendar) -> [TimetableCell] {
        let scoped = filterExamsForSemester(exams, calendar: calendar)
        guard !scoped.isEmpty else { return [] }
        var result: [TimetableCell] = []
        for (index, exam) in scoped.enumerated() {
            guard let date = AcademicParsers.parseExamDate(exam.time),
                  let examWeek = calendar.week(on: date),
                  examWeek == week else { continue }
            let times = AcademicParsers.examHours(exam.time)
            let startStr = times?.start ?? ""
            let endStr = times?.end ?? ""
            let section = startStr.isEmpty ? 1 : nearestCombineSection(for: startStr)
            let timeText = (times != nil) ? "\(startStr) - \(endStr)" : L10n.t("时间待定", "Time TBD")
            let day = todayDayOfWeek(date: date)
            let keyBase = exam.courseId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? exam.courseName
                : exam.courseId
            result.append(
                TimetableCell(
                    id: "exam_\(keyBase)_\(Int(date.timeIntervalSince1970))_\(index)",
                    courseId: exam.courseId,
                    day: day,
                    sectionIndex: section,
                    sectionLabel: times != nil ? L10n.blockLabel(section) : L10n.t("时间待定", "Time TBD"),
                    courseName: exam.courseName,
                    courseSeq: "",
                    location: exam.location.ifEmpty(L10n.t("考场待定", "Room TBD")),
                    teacher: exam.property.ifEmpty(L10n.t("考试", "Exam")),
                    weeks: L10n.weekLabel(week),
                    hoursType: "考试",
                    rawLines: [],
                    customTimeText: timeText,
                    customStartTime: startStr,
                    customEndTime: endStr,
                    note: exam.property.ifEmpty(L10n.t("正常考试", "Regular Exam")),
                    isExam: true,
                    examProperty: exam.property,
                    examTimeText: exam.time
                )
            )
        }
        return result
    }
}

// MARK: - Unified All-Weeks + Exams Lesson Timeline (Aligned with Android LessonTimelineBuilder)

enum LessonTemporalState: Equatable {
    case past
    case ongoing
    case upcoming
}

enum LessonTimelineEntry: Identifiable, Equatable {
    case lesson(LessonEntry)
    case holiday(HolidayEntry)

    struct LessonEntry: Equatable {
        let stableKey: String
        let cell: TimetableCell
        let week: Int
        let date: Date?
        let startMinutes: Int?
        let endMinutes: Int?

        var displayTimeRange: String {
            if cell.isExam && cell.customStartTime.isEmpty {
                return L10n.t("时间待定", "Time TBD")
            }
            let range = TimetableLogic.slotTimeRange(for: cell)
            return "\(range.start) - \(range.end)"
        }
    }

    struct HolidayEntry: Equatable {
        let stableKey: String
        let isWinterHoliday: Bool
        let totalLessons: Int
        let totalExams: Int
    }

    var id: String {
        switch self {
        case .lesson(let l): return l.stableKey
        case .holiday(let h): return h.stableKey
        }
    }
}

enum LessonTimelineBuilder {
    static func build(
        rawCells: [TimetableCell],
        overrides: TimetableOverridesPayload,
        exams: [ExamItem],
        calendar: TeachingCalendar,
        now: Date = Date()
    ) -> [LessonTimelineEntry] {
        let maxWeeks = max(1, calendar.total)
        var lessons: [LessonTimelineEntry.LessonEntry] = []
        var includedExamKeys = Set<String>()
        let scopedExams = TimetableLogic.filterExamsForSemester(exams, calendar: calendar)

        for week in 1...maxWeeks {
            let courseCells = TimetableLogic.applyOverrides(cells: rawCells, overrides: overrides, week: week)
            let examCells = TimetableLogic.buildExamCells(exams: scopedExams, week: week, calendar: calendar)
            let combined = courseCells + examCells

            for cell in combined {
                if cell.isMovedOut || cell.isCancelled { continue }
                let active = cell.isExam || cell.isCustomCourse || cell.isRescheduled ||
                    TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week)
                if !active { continue }

                let range = resolveMinutesRange(cell)
                let date = calendar.date(week: week, day: cell.day)
                if cell.isExam {
                    includedExamKeys.insert(examDedupKey(courseId: cell.courseId, courseName: cell.courseName, examTime: cell.examTimeText))
                }
                lessons.append(
                    LessonTimelineEntry.LessonEntry(
                        stableKey: "w\(week)_d\(cell.day)_s\(cell.sectionIndex)_\(cell.id)_\(cell.courseName)",
                        cell: cell,
                        week: week,
                        date: date,
                        startMinutes: range?.start,
                        endMinutes: range?.end
                    )
                )
            }
        }

        // 兜底纳入超出 1...maxWeeks 或未能映射到教学周的本学期考试（如考试周考试）
        for (index, exam) in scopedExams.enumerated() {
            let dedup = examDedupKey(courseId: exam.courseId, courseName: exam.courseName, examTime: exam.time)
            if includedExamKeys.contains(dedup) { continue }
            guard let date = AcademicParsers.parseExamDate(exam.time) else { continue }

            let times = AcademicParsers.examHours(exam.time)
            let startStr = times?.start ?? ""
            let endStr = times?.end ?? ""
            let startMin = TimetableLogic.minutes(from: startStr)
            let endMin = TimetableLogic.minutes(from: endStr)
            let section = startStr.isEmpty ? 1 : TimetableLogic.nearestCombineSection(for: startStr)
            let estimatedWeek = max(1, calendar.estimatedWeek(on: date) ?? (maxWeeks + 1))
            let day = TimetableLogic.todayDayOfWeek(date: date)

            let examCell = TimetableCell(
                id: "exam_extra_\(exam.courseId.ifEmpty(exam.courseName))_\(Int(date.timeIntervalSince1970))_\(index)",
                courseId: exam.courseId,
                day: day,
                sectionIndex: section,
                sectionLabel: times != nil ? L10n.blockLabel(section) : L10n.t("时间待定", "Time TBD"),
                courseName: exam.courseName,
                courseSeq: "",
                location: exam.location.ifEmpty(L10n.t("考场待定", "Room TBD")),
                teacher: exam.property.ifEmpty(L10n.t("考试", "Exam")),
                weeks: estimatedWeek <= maxWeeks ? L10n.weekLabel(estimatedWeek) : L10n.t("考试周", "Exam Week"),
                hoursType: "考试",
                rawLines: [],
                customTimeText: times != nil ? "\(startStr) - \(endStr)" : L10n.t("时间待定", "Time TBD"),
                customStartTime: startStr,
                customEndTime: endStr,
                note: exam.property.ifEmpty(L10n.t("正常考试", "Regular Exam")),
                isExam: true,
                examProperty: exam.property,
                examTimeText: exam.time
            )
            includedExamKeys.insert(dedup)
            lessons.append(
                LessonTimelineEntry.LessonEntry(
                    stableKey: "exam_extra_\(Int(date.timeIntervalSince1970))_\(startStr)_\(exam.courseName)_\(index)",
                    cell: examCell,
                    week: estimatedWeek,
                    date: date,
                    startMinutes: startMin,
                    endMinutes: endMin
                )
            )
        }

        lessons.sort { a, b in
            let aDay = a.date.map { Int($0.timeIntervalSince1970 / 86400) } ?? (a.week * 10 + a.cell.day)
            let bDay = b.date.map { Int($0.timeIntervalSince1970 / 86400) } ?? (b.week * 10 + b.cell.day)
            if aDay != bDay { return aDay < bDay }
            let aStart = a.startMinutes ?? Int.max
            let bStart = b.startMinutes ?? Int.max
            if aStart != bStart { return aStart < bStart }
            if a.cell.sectionIndex != b.cell.sectionIndex { return a.cell.sectionIndex < b.cell.sectionIndex }
            if a.cell.isExam != b.cell.isExam { return a.cell.isExam }
            return a.cell.courseName < b.cell.courseName
        }

        let month = Calendar.current.component(.month, from: now)
        let isWinter = !(month >= 5 && month <= 9)
        let examCount = lessons.filter(\.cell.isExam).count
        let courseCount = lessons.count - examCount

        var entries = lessons.map { LessonTimelineEntry.lesson($0) }
        entries.append(
            .holiday(
                LessonTimelineEntry.HolidayEntry(
                    stableKey: "semester_holiday_card",
                    isWinterHoliday: isWinter,
                    totalLessons: courseCount,
                    totalExams: examCount
                )
            )
        )
        return entries
    }

    static func temporalState(
        of lesson: LessonTimelineEntry.LessonEntry,
        now: Date = Date(),
        currentWeekFallback: Int = 1
    ) -> LessonTemporalState {
        let cal = Calendar.current
        let todayStart = cal.startOfDay(for: now)
        let comps = cal.dateComponents([.hour, .minute], from: now)
        let nowMin = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)

        if let date = lesson.date {
            let lessonDay = cal.startOfDay(for: date)
            if lessonDay < todayStart { return .past }
            if lessonDay > todayStart { return .upcoming }
            guard let start = lesson.startMinutes, let end = lesson.endMinutes else { return .upcoming }
            if nowMin >= end { return .past }
            if nowMin >= start { return .ongoing }
            return .upcoming
        }

        let todayDay = TimetableLogic.todayDayOfWeek(date: now)
        if lesson.week < currentWeekFallback { return .past }
        if lesson.week > currentWeekFallback { return .upcoming }
        if lesson.cell.day < todayDay { return .past }
        if lesson.cell.day > todayDay { return .upcoming }
        guard let start = lesson.startMinutes, let end = lesson.endMinutes else { return .upcoming }
        if nowMin >= end { return .past }
        if nowMin >= start { return .ongoing }
        return .upcoming
    }

    static func resolveInitialIndex(
        entries: [LessonTimelineEntry],
        now: Date = Date(),
        currentWeekFallback: Int = 1,
        forceHoliday: Bool = false
    ) -> Int {
        guard !entries.isEmpty else { return 0 }
        if forceHoliday { return entries.count - 1 }
        if let idx = entries.firstIndex(where: { entry in
            guard case .lesson(let lesson) = entry else { return false }
            let state = temporalState(of: lesson, now: now, currentWeekFallback: currentWeekFallback)
            return state == .ongoing || state == .upcoming
        }) {
            return idx
        }
        return entries.count - 1
    }

    private static func resolveMinutesRange(_ cell: TimetableCell) -> (start: Int, end: Int)? {
        if cell.isExam {
            guard !cell.customStartTime.isEmpty, !cell.customEndTime.isEmpty,
                  let s = TimetableLogic.minutes(from: cell.customStartTime),
                  let e = TimetableLogic.minutes(from: cell.customEndTime) else { return nil }
            return (s, e)
        }
        let range = TimetableLogic.slotTimeRange(for: cell)
        guard let s = TimetableLogic.minutes(from: range.start),
              let e = TimetableLogic.minutes(from: range.end) else { return nil }
        return (s, e)
    }

    private static func examDedupKey(courseId: String, courseName: String, examTime: String) -> String {
        "\(courseId.trimmingCharacters(in: .whitespacesAndNewlines))|\(courseName.trimmingCharacters(in: .whitespacesAndNewlines))|\(examTime.trimmingCharacters(in: .whitespacesAndNewlines))"
    }
}
