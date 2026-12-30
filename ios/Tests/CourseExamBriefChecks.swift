import Foundation

@main struct CourseExamBriefChecks {
    static func main() throws {
        let ids = [("A","课程甲"),("OLD","课程甲"),("B","课程乙")]
        func exam(_ id: String, _ name: String, _ time: String, _ room: String) -> ExamItem {
            ExamItem(courseId: id, courseName: name, time: time, location: room, property: "测试")
        }
        let rows = [
            exam("A","课程甲","2026-12-30 15:30--17:10","H407"),
            exam("","课程甲","2027-01-01","不确定"),
            exam("X","课程乙","2027-01-02","错课号"), exam("","课程乙","待定","")
        ]
        let fmt = ISO8601DateFormatter()
        let now = fmt.date(from:"2026-12-30T16:00:00+08:00")!
        let result = CourseExamBrief.index(ids, rows, now:now)
        precondition(result["A"]?.status == .ongoing && result["A"]?.room == "H407")
        precondition(result["B"]?.status == .undated && result["OLD"]?.status == .ambiguous)
        precondition(CourseExamBrief.index(ids, rows, now:fmt.date(from:"2026-12-30T17:10:00+08:00")!)["A"]?.status == .ambiguous)
        precondition(CourseExamBrief.index(ids, rows + [exam("A","课程甲",rows[0].time,"H408")], now:now)["A"]?.conflictingRoom == true)
        let data = try Data(contentsOf: URL(fileURLWithPath:"shared/parity/scenarios/course-study-brief.json"))
        let f = try JSONSerialization.jsonObject(with:data) as! [String:Any]
        let cases = (f["courses"] as! [[String]]).map { ($0[0],$0[1]) }
        let exams = (f["exams"] as! [[String:String]]).map { exam($0["courseId"]!,$0["courseName"]!,$0["time"]!,$0["location"]!) }
        let checked = CourseExamBrief.index(cases,exams,now:fmt.date(from:f["now"] as! String)!)
        for (id,want) in f["expected"] as! [String:[Any]] {
            let item=checked[id]
            let status=item.map {String(describing:$0.status)} ?? "none"
            precondition(status == want[0] as! String && (item?.dateOnly ?? false) == want[1] as! Bool && (item?.conflictingRoom ?? false) == want[2] as! Bool,id)
        }
        print("CourseExamBriefChecks passed (including shared fixture)")
    }
}
