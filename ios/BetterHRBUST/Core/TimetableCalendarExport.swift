import Foundation

enum TimetableCalendarExport {
    /// Pass AppState.effectiveCells(week:) so overrides come from the same account and term as the grid.
    static func build(cells: [TimetableCell], week: Int, calendar: TeachingCalendar,
                      now: Date = Date()) -> ICalendar.Result {
        var output = ICalendar(product: "Timetable", now: now)
        var skipped = 0
        var occurrences: [String: Int] = [:]
        for cell in cells {
            guard !cell.isExam, !cell.isCancelled, !cell.isMovedOut else { continue }
            // A cross-week move retains the original course's weeks expression.
            guard cell.isRescheduled || TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week) else { continue }
            guard let day = calendar.date(week: week, day: cell.day),
                  let (start, end) = times(for: cell, on: day) else {
                skipped += 1
                continue
            }

            // Keep the desktop UID for the first occurrence, but don't collapse simultaneous classes.
            let key = eventKey(title: cell.courseName, start: start)
            let index = occurrences[key, default: 0] + 1
            occurrences[key] = index
            let uid = (index == 1 ? key : "\(key)-\(index)") + "@betterhrbust"
            let weeks = cell.isRescheduled ? L10n.weekLabel(week) : cell.weeks
            let weekText = weeks.isEmpty ? L10n.t("全学期", "Full term") : weeks
            var detail = L10n.t("教师: \(cell.teacher) 周次: \(weekText)", "Instructor: \(cell.teacher) Weeks: \(weekText)")
            let note = cell.note.trimmingCharacters(in: .whitespacesAndNewlines)
            if !note.isEmpty { detail += L10n.t(" 备注: ", " Note: ") + note }
            output.append(uid: uid, timing: .floating(start, end), title: cell.courseName,
                          location: cell.location, description: detail)
        }
        return output.result(skipped: skipped)
    }

    private static func times(for cell: TimetableCell, on day: Date) -> (Date, Date)? {
        // Never turn an incomplete custom time into the nearest standard block.
        let range: (start: String, end: String)
        if !cell.customStartTime.isEmpty || !cell.customEndTime.isEmpty {
            range = (cell.customStartTime, cell.customEndTime)
        } else if !cell.customTimeText.isEmpty {
            let parts = cell.customTimeText.split(separator: "-", omittingEmptySubsequences: false)
            guard parts.count == 2 else { return nil }
            range = (String(parts[0]), String(parts[1]))
        } else {
            range = TimetableLogic.slotTimeRange(for: cell)
        }
        guard let start = TimetableLogic.minutes(from: range.start),
              let end = TimetableLogic.minutes(from: range.end), end > start else { return nil }

        // TeachingCalendar dates are local midnights. Preserve their civil day even outside China.
        let date = Calendar(identifier: .gregorian).dateComponents([.year, .month, .day], from: day)
        var school = Calendar(identifier: .gregorian)
        school.timeZone = ICalendar.schoolTimeZone
        guard let midnight = school.date(from: date) else { return nil }
        return (midnight.addingTimeInterval(Double(start * 60)), midnight.addingTimeInterval(Double(end * 60)))
    }

    /// Match core/academic/ics.go using school time for a stable identity across device time zones.
    private static func eventKey(title: String, start: Date) -> String {
        let millis = Int64((start.timeIntervalSince1970 * 1000).rounded())
        var hash: UInt32 = 5381
        for scalar in "\(title)|\(millis)".unicodeScalars { hash = (hash &* 33) &+ scalar.value }
        return String(hash, radix: 36)
    }
}
