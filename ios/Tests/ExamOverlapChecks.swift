import Foundation

@main struct ExamOverlapChecks {
    struct Samples: Decodable { let now:String;let cases:[Scenario] }
    struct Scenario: Decodable { let title:String;let rows:[Row];let ageHours:Int;let failed:Bool;let expected:String }
    struct Row: Decodable { let courseId:String;let courseName:String;let time:String;let location:String }
    static func main() throws {
        let f=try JSONDecoder().decode(Samples.self,from:Data(contentsOf:URL(fileURLWithPath:"shared/parity/scenarios/exam-overlap.json")))
        let now=ISO8601DateFormatter().date(from:f.now)!
        for c in f.cases {
            let rows=c.rows.map { ExamItem(courseId:$0.courseId,courseName:$0.courseName,time:$0.time,location:$0.location,property:"考试") }
            let actual=ExamRoomReminder.overlap(rows,updated:now.addingTimeInterval(-Double(c.ageHours)*3600),failed:c.failed,now:now)
            precondition((actual?.label ?? "") == c.expected,c.title)
        }
        print("Passed \(f.cases.count) shared exam-overlap scenarios")
    }
}
