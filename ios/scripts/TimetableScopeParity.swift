import Foundation

private struct Fixture: Decodable {
    let cases: [Case]
    struct Case: Decodable {
        let name, account, profile, studentId, year, term, date: String
        let expected: Bool
        let start, through: String?
    }
}

@main struct TimetableScopeParity {
    static func main() throws {
        var checks = 0
        func check(_ condition: @autoclosure () -> Bool, _ message: String) {
            checks += 1
            guard condition() else {
                FileHandle.standardError.write(Data("failure: \(message)\n".utf8))
                exit(1)
            }
        }
        let args = CommandLine.arguments
        let fixture = try JSONDecoder().decode(Fixture.self, from: Data(contentsOf: URL(fileURLWithPath: args[1])))
        let calendar = try JSONDecoder().decode(SchoolCalendarFile.self, from: Data(contentsOf: URL(fileURLWithPath: args[2])))
        let dateFormatter = ISO8601DateFormatter()
        func date(_ value: String) -> Date { dateFormatter.date(from: value + "T04:00:00Z")! }
        for item in fixture.cases {
            let context = StudentContext(studentId: item.studentId, year: item.year, term: item.term, verifiedTerm: true)
            let scope = TimetableAcademicScope.verify(realm: "official", account: item.account, profileAccount: item.profile,
                context: context, calendar: calendar, now: date(item.date))
            check((scope != nil) == item.expected, item.name)
            if let scope {
                check(scope.startDate == item.start && scope.throughDate == item.through, "\(item.name) bounds")
            }
        }

        let fixtureHTML = try String(contentsOfFile: args[3], encoding: .utf8)
        let real = AcademicParsers.parseTimetable(fixtureHTML)
        check(real.completeGrid == true && !real.cells.isEmpty, "real classroom grid shape")
        check(AcademicParsers.parseTimetable(fixtureHTML, expectedRows: 12).completeGrid == false, "combine cannot stand in for base")
        func grid(_ rows: Int, broken: Bool = false, colspan: Bool = false) -> String {
            var text = "<table id='timetable'>"
            for row in 1...rows {
                text += "<tr class='infolist_hr_common'><th>节次</th>"
                for day in 1...7 {
                    let invalid = broken && row == rows && day == 7
                    text += "<td id='\(invalid ? 6 : day)-\(row)'\(colspan && row == 1 && day == 1 ? " colspan='2'" : "")>&nbsp;</td>"
                }
                text += "</tr>"
            }
            return text + "</table>"
        }
        var combine = AcademicParsers.parseTimetable(grid(6))
        var base = AcademicParsers.parseTimetable(grid(12), expectedRows: 12)
        check(TimetableAcademicScope.verifyTables(combine: combine, base: base), "valid empty pair")
        check(!TimetableAcademicScope.verifyTables(combine: real, base: base), "one empty one nonempty")
        check(AcademicParsers.parseTimetable(grid(11), expectedRows: 12).completeGrid == false, "missing base row")
        check(AcademicParsers.parseTimetable(grid(6, broken: true)).completeGrid == false, "duplicate weekday cell")
        check(AcademicParsers.parseTimetable(grid(6, colspan: true)).completeGrid == false, "merged cell")
        check(AcademicParsers.parseTimetable("<html><form>login</form></html>").completeGrid != true, "login not a grid")
        let contextHTML = "<eduaffair:CTRT studentid='101' year='46'><select name='year'><option value='46' selected>2026</option></select><select name='term'><option value='2' selected>秋</option></select>"
        let context = AcademicParsers.parseStudentContext(contextHTML)
        check(context.verifiedTerm == true && context.studentId == "101", "actual context parser")
        check(AcademicParsers.parseStudentContext(contextHTML.replacingOccurrences(of: " selected>秋", with: ">秋")).verifiedTerm != true,
              "first term option is not verified")
        check(AcademicParsers.parseStudentContext(contextHTML.replacingOccurrences(of: "value='46'", with: "value='45'")).verifiedTerm != true,
              "selected year disagrees with context")

        let now = date("2026-12-30")
        let a = TimetableAcademicScope.verify(realm: "official", account: "sample-a", profileAccount:"sample-a",
            context: context, calendar: calendar, now: now)!
        let next = TimetableAcademicScope.verify(realm: "official", account: "sample-a", profileAccount:"sample-a",
            context: StudentContext(studentId:"101",year:"47",term:"1",verifiedTerm:true),
            calendar: calendar, now: date("2027-03-01"))!
        let b = TimetableAcademicScope.verify(realm: "official", account: "sample-b", profileAccount:"sample-b",
            context: StudentContext(studentId:"102",year:"46",term:"2",verifiedTerm:true), calendar: calendar, now: now)!
        combine.verifiedScope = a; base.verifiedScope = a
        combine.syncPairID = "batch"; base.syncPairID = "batch"
        func active(_ account: String = "sample-a", _ sid: String = "101", _ realm: String = "official",
                    _ current: Date = now) -> TimetableAcademicScope? {
            TimetableAcademicScope.activeScope(combine: combine, base: base, realm: realm, account: account,
                studentId: sid, profileAccount: account, now: current)
        }
        check(active() == a, "complete current pair")
        check(active("sample-b", "102") == nil, "different account")
        check(active("sample-a", "101", "custom:https://fixture") == nil, "custom server isolation")
        check(active("sample-a", "101", "official", date("2027-03-01")) == nil, "new term invalidates old pair")
        base.syncPairID = "other"
        check(active() == nil, "two different sync batches")
        base.syncPairID = "batch"; base.completeGrid = false
        check(active() == nil, "incomplete base")
        base.completeGrid = true

        let legacy = CustomCourseEntry(id:"same", courseName:"旧实验", location:"实验楼",teacher:"教师",day:2,
            sectionIndex:1,weeks:"第3周",category:"lab",note:"",startTime:"",endTime:"")
        var archive = TimetableOverrideArchive(legacyOwner: a.ownerKey, legacy: TimetableOverridesPayload(customCourses:[legacy]))
        check(archive.current(a).customCourses.isEmpty, "legacy not automatically visible")
        check(archive.pending(b).isEmpty, "different account cannot inspect pending legacy")
        let item = archive.pending(a).first!
        check(!archive.adopt(item, expected:b, active:b), "B cannot claim A legacy")
        check(archive.adopt(item, expected:a, active:a), "explicit restore original owner")
        check(archive.pending(a).isEmpty && archive.current(a).customCourses == [legacy], "restore removes only pending copy")
        check(!archive.adopt(item, expected:a, active:a), "cannot restore twice")
        check(archive.current(next).customCourses.isEmpty, "next term starts clear")
        check(!archive.update(expected:a,active:next){ $0.customCourses.removeAll() }, "stale draft cannot delete next term")
        var another = legacy; another.courseName = "新学期"
        check(archive.update(expected:next,active:next){ $0.customCourses.append(another) }, "same ID independent")
        check(archive.current(a).customCourses == [legacy] && archive.current(next).customCourses == [another],
            "both terms retained")
        let data = try JSONEncoder().encode(archive)
        let decoded = try JSONDecoder().decode(TimetableOverrideArchive.self, from: data)
        check(decoded == archive, "atomic archive roundtrip format")
        check(decoded.current(b).customCourses.isEmpty, "reopened archive remains isolated")
        var unknown = TimetableOverrideArchive(legacy:TimetableOverridesPayload(customCourses:[legacy]))
        check(unknown.pending(a).isEmpty && !unknown.adopt(item,expected:a,active:a), "unknown owner never guessed")
        print("cases=\(fixture.cases.count) checks=\(checks) failures=0")
    }
}
