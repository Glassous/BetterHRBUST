// Run from repository root:
// swiftc ios/BetterHRBUST/Core/RevisionPlanner.swift ios/scripts/RevisionPlannerChecks.swift -o /tmp/revision-checks && /tmp/revision-checks
import Foundation

@main struct RevisionPlannerChecks {
    static var count=0
    static func expect(_ condition: @autoclosure () -> Bool, _ message: String) {
        guard condition() else { fatalError(message) }
        count += 1
    }
    static func main() throws {
        struct Fixtures: Decodable { let cases: [Example] }
        struct Example: Decodable {
            let name: String
            let now: String
            let budget: Int
            let exams: [RevisionExamInput]
            let courses: [RevisionCourseInput]
            let expected: Expected
        }
        struct Expected: Decodable {
            let examNames: [String]
            let dates: [Pair]
            let unallocated: [Pair]
        }
        struct Pair: Decodable, Equatable {
            let text: String
            let number: Int
            init(from decoder: Decoder) throws {
                var c = try decoder.unkeyedContainer()
                text = try c.decode(String.self)
                number = try c.decode(Int.self)
            }
            init(_ text: String,_ number: Int) { self.text=text; self.number=number }
        }
        struct CalendarFile: Decodable {
            struct Semester: Decodable { let label: String; let startDate: String; let periodEndDate: String }
            let semesters: [Semester]
        }
        let decoder=JSONDecoder()
        let vectorPath = CommandLine.arguments.dropFirst().first ?? "shared/revision-planner-vectors.json"
        let calendarPath = CommandLine.arguments.dropFirst(2).first ?? "ios/BetterHRBUST/Resources/school-calendar.json"
        let fixtures=try decoder.decode(Fixtures.self,from:Data(contentsOf:URL(fileURLWithPath:vectorPath)))
        let periods=try decoder.decode(CalendarFile.self,from:Data(contentsOf:URL(fileURLWithPath:calendarPath))).semesters.map { RevisionPeriod(label:$0.label,startDate:$0.startDate,endDate:$0.periodEndDate) }
        let iso=ISO8601DateFormatter()
        for example in fixtures.cases {
            let now=iso.date(from:example.now)!
            let entries=RevisionPlanner.exams(example.exams,courses:example.courses,now:now,periods:periods)
            let result=RevisionPlanner.allocate(entries,plan:RevisionPlan(budget:example.budget),now:now)
            expect(entries.map(\.name)==example.expected.examNames, example.name + ": course selection")
            expect(result.days.map { Pair(RevisionPlanner.isoDay($0.day),$0.total) }==example.expected.dates,example.name + ": daily allocation")
            expect(result.unallocated.map { Pair($0.course,$0.minutes) }==example.expected.unallocated,example.name + ": unallocated tasks")
            print("PASS \(example.name)")
        }
        let now=iso.date(from:"2026-12-30T13:08:00+08:00")!
        let course=RevisionCourseInput(courseId:"Q",courseName:"软件质量保证与测试技术",credit:2,examWay:"平时20%+期末60%+实验20%",property:"必修")
        let original=RevisionExamInput(courseId:"Q",courseName:course.courseName,time:"2026-12-30 15:30–17:10",location:"H407",property:"正常考试")
        let entry=RevisionPlanner.exams([original,original],courses:[course],now:now,periods:periods)
        expect(entry.count==1, "exact duplicate")
        let exam=entry[0]
        expect(exam.credit==2 && exam.assessment=="平时20%+期末60%+实验20%","course metadata")
        var moved=original
        moved.time="2027-01-02 08:10--09:50"
        let rescheduled=RevisionPlanner.exams([moved],courses:[course],now:now,periods:periods)[0]
        expect(rescheduled.id==exam.id,"semester-stable identity")
        moved.location="A310"
        expect(RevisionPlanner.exams([original,moved],courses:[course],now:now,periods:periods).count==2,"different real arrangements retained")
        expect(RevisionPlanner.parse("2026-02-30 11:00-13:00")==nil,"invalid day")
        expect(RevisionPlanner.parse("2026-12-30 17:10--15:30")?.1==nil,"reversed range")
        expect(RevisionPlanner.parse("2026年１２月３０日 １５：３０－１７：１０")?.1 != nil,"fullwidth normalization")
        var different=course; different.credit=3
        expect(RevisionPlanner.exams([original],courses:[course,different],now:now,periods:periods)[0].credit==nil,"ambiguous course credit unavailable")
        let suite="bth.revision.checks."+UUID().uuidString
        let defaults=UserDefaults(suiteName:suite)!
        defer { defaults.removePersistentDomain(forName:suite) }
        let store=RevisionPlanStore(defaults:defaults)
        var plan=try store.update("A",action:.progress(exam,"outline",20,expectedDone:0))
        expect(RevisionPlanner.tasks(plan,exam)[0].done==20,"record partial progress")
        do { _=try store.update("A",action:.progress(exam,"outline",20,expectedDone:0)); fatalError("stale accepted") } catch RevisionPlannerError.staleProgress { count+=1 }
        plan=try store.update("A",action:.add(exam,"自定义复习任务"))
        expect(RevisionPlanner.tasks(plan,exam).last?.title=="自定义复习任务","custom task")
        plan=try store.update("A",action:.edit(exam,"custom-1","图论专题",45))
        expect(RevisionPlanner.tasks(plan,exam).last?.minutes==45,"custom editing")
        plan=try store.update("A",action:.checked(exam,"custom-1",true))
        expect(RevisionPlanner.tasks(plan,exam).last?.done==45,"complete full task")
        plan=try store.update("A",action:.delete(exam,"custom-1"))
        expect(RevisionPlanner.tasks(plan,exam).count==3,"delete")
        let independent=try RevisionPlanStore(defaults:defaults).load("A")
        expect(independent==plan,"reopened account reads stored record")
        let b=try store.load("B")
        expect(b==RevisionPlan(),"account separation")
        do { _=try store.load(""); fatalError("empty owner accepted") } catch RevisionPlannerError.noOwner { count+=1 }
        expect(RevisionPlanner.tasks(independent,rescheduled)[0].done==20,"rescheduled progress restored")
        print("PASS metadata, validation, account storage and stable identity")
        print("PASS \(count) assertions")
    }
}
