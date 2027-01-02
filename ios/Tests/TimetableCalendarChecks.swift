import Foundation

@main
struct TimetableCalendarChecks {
    static func main() {
        let semester = SchoolCalendarSemester(label: "2026 秋", startDate: "2026-08-31",
            teachingEndDate: "2027-01-10", periodEndDate: "2027-02-24", teachingWeeks: 19)
        let school = SchoolCalendarFile(academicYear: "2026-2027", verifiedOn: "", sourceUrl: "", semesters: [semester])
        let now = Date(timeIntervalSince1970: 0)
        let calendar = TeachingCalendar(year: "2026", term: "2", referenceWeek: nil, referenceDate: nil, now: now, file: school)
        func course(_ name: String, weeks: String = "11") -> TimetableCell {
            TimetableCell(id: name, courseId: name, day: 5, sectionIndex: 2, sectionLabel: "",
                courseName: name, courseSeq: "", location: "A,B;C\\D", teacher: "甲", weeks: weeks, hoursType: "")
        }

        let moved = course("调课", weeks: "10")
        let overrides = TimetableOverridesPayload(
            reschedules: [.init(id: "move", cellId: moved.id, courseName: moved.courseName,
                fromDay: 5, fromSection: 2, toDay: 1, toSection: 3, week: 10, targetWeek: 11,
                newLocation: "新教室", newTeacher: "乙")],
            customCourses: [.init(id: "lab", courseName: "实验,一", location: "实验室", teacher: "丙",
                day: 7, sectionIndex: 1, weeks: "11", category: "lab",
                note: String(repeating: "实验🙂", count: 12) + "\r\n第二行", startTime: "09:05", endTime: "09:45")],
            cancelledCourses: [.init(id: "cancel", cellId: "停课", courseName: "停课", week: 11)])
        let old = TimetableLogic.applyOverrides(cells: [moved], overrides: overrides, week: 10)
        let removed = TimetableCalendarExport.build(cells: old, week: 10, calendar: calendar, now: now)
        precondition(removed.exported == 0 && removed.skipped == 0)

        var exam = course("考试")
        exam.isExam = true
        exam.customStartTime = "08:00"
        exam.customEndTime = "10:00"
        let cells = TimetableLogic.applyOverrides(cells: [course("高数", weeks: "1-18周"), moved, course("停课"),
            course("双周", weeks: "2-18双"), exam], overrides: overrides, week: 11)
        func export(_ language: ResolvedLanguage, stamp: Date) -> [String: [String]] {
            L10n.current = language
            let result = TimetableCalendarExport.build(cells: cells, week: 11, calendar: calendar, now: stamp)
            precondition(result.exported == 3 && result.skipped == 0)
            let text = result.calendar
            precondition(text.hasPrefix("BEGIN:VCALENDAR\r\n") && text.hasSuffix("END:VCALENDAR\r\n"))
            precondition(text.components(separatedBy: "\r\n").allSatisfy { $0.utf8.count <= 75 })
            let unfolded = text.replacingOccurrences(of: "\r\n ", with: "")
            let events = unfolded.components(separatedBy: "BEGIN:VEVENT\r\n").dropFirst()
            precondition(events.count == 3)
            return Dictionary(uniqueKeysWithValues: events.map { event in
                let lines = event.components(separatedBy: "\r\n")
                precondition(lines.contains("END:VEVENT"))
                return (lines.first { $0.hasPrefix("SUMMARY:") }!, lines)
            })
        }

        let zh = export(.zhCN, stamp: now)
        let regular = zh["SUMMARY:高数"]!, movedIn = zh["SUMMARY:调课"]!, custom = zh["SUMMARY:实验\\,一"]!
        // Same class and school-local start as core/academic/ics_colors_overrides_test.go.
        precondition(regular.contains("UID:dx259f@betterhrbust"))
        precondition(regular.contains("DTSTAMP:19700101T000000Z") && regular.contains("LOCATION:A\\,B\\;C\\\\D"))
        precondition(regular.contains("DTSTART:20261113T101000") && regular.contains("DTEND:20261113T115000"))
        precondition(movedIn.contains("DTSTART:20261109T133000") && movedIn.contains("DTEND:20261109T151000"))
        precondition(movedIn.contains("LOCATION:新教室") && movedIn.contains("DESCRIPTION:教师: 乙 周次: 第 11 周"))
        precondition(custom.contains("DTSTART:20261115T090500") && custom.contains("DTEND:20261115T094500"))
        precondition(custom.contains { $0.contains(String(repeating: "实验🙂", count: 12) + "\\n第二行") })
        let en = export(.en, stamp: now.addingTimeInterval(3600))
        precondition(en["SUMMARY:调课"]!.contains("DESCRIPTION:Instructor: 乙 Weeks: Week 11"))
        let ids = zh.mapValues { $0.first { $0.hasPrefix("UID:") }! }
        precondition(Set(ids.values).count == 3 && ids == en.mapValues { $0.first { $0.hasPrefix("UID:") }! })

        let unknown = TeachingCalendar(year: "", term: "", referenceWeek: nil, referenceDate: nil, now: now, file: nil)
        let undated = TimetableCalendarExport.build(cells: cells, week: 11, calendar: unknown, now: now)
        precondition(undated.exported == 0 && undated.skipped == 3 && !undated.calendar.contains("BEGIN:VEVENT"))
        var invalid = course("无效时间")
        invalid.customStartTime = "13:00"
        invalid.customEndTime = "12:00"
        var incomplete = course("缺少下课时间")
        incomplete.customStartTime = "13:00"
        var truncated = course("不完整的时段")
        truncated.customTimeText = "09:05-"
        let partial = TimetableCalendarExport.build(cells: cells + [invalid, incomplete, truncated],
                                                   week: 11, calendar: calendar, now: now)
        precondition(partial.exported == 3 && partial.skipped == 3, "Never guess a missing end time")

        var simultaneous = course("高数")
        simultaneous.id = "another-section"
        simultaneous.location = "B202"
        let parallel = TimetableCalendarExport.build(cells: [course("高数"), simultaneous],
                                                    week: 11, calendar: calendar, now: now)
        let uids = parallel.calendar.components(separatedBy: "\r\n").filter { $0.hasPrefix("UID:") }
        precondition(parallel.exported == 2 && Set(uids).count == 2)
        print("Timetable calendar checks passed (\(TimeZone.current.identifier))")
    }
}
