import Foundation

@main
struct ExamCalendarParity {
    struct Vector: Decodable { let text: String; let start: String; let end: String }
    struct UIDVector: Decodable { let courseName: String; let time: String; let uid: String }
    static func main() throws {
        let url = URL(fileURLWithPath: CommandLine.arguments[1])
        let vectors = try JSONDecoder().decode([Vector].self,from:Data(contentsOf:url))
        for vector in vectors {
            let result = ExamCalendarExport.build([.init(courseName:"示例",time:vector.text)],now:Date(timeIntervalSince1970:0))
            let lines = result.calendar.components(separatedBy:"\r\n")
            precondition(result.exported == (vector.start.isEmpty ? 0 : 1),vector.text)
            if !vector.start.isEmpty {
                precondition(lines.contains(vector.start),vector.text)
                precondition(lines.first(where:{$0.hasPrefix("DTEND:")}) == (vector.end.isEmpty ? nil : vector.end),vector.text)
                precondition(lines.contains("BEGIN:VALARM") == vector.start.hasPrefix("DTSTART:"),vector.text)
                precondition(lines.contains("TRANSP:TRANSPARENT") == vector.start.hasPrefix("DTSTART;VALUE=DATE:"),vector.text)
            }
        }
        let title = String(repeating:"课程🙂",count:50)+",;\\\r\nBEGIN:VEVENT"
        let result = ExamCalendarExport.build([.init(courseName:title,time:"2027-01-05")],now:Date(timeIntervalSince1970:0))
        let lines = result.calendar.components(separatedBy:"\r\n")
        let again = ExamCalendarExport.build([.init(courseName:title,time:"2027-01-05")],now:Date(timeIntervalSince1970:1))
        precondition(lines.first(where:{$0.hasPrefix("UID:")}) == again.calendar.components(separatedBy:"\r\n").first(where:{$0.hasPrefix("UID:")}))
        precondition(lines.allSatisfy{$0.utf8.count<=75})
        precondition(lines.filter{$0=="BEGIN:VEVENT"}.count==1)
        precondition(result.calendar.replacingOccurrences(of:"\r\n ",with:"").contains(ExamCalendarExport.escape(title)))
        precondition(ExamCalendarExport.escape("a\r\nb,;\\")=="a\\nb\\,\\;\\\\")
        let uidURL=url.deletingLastPathComponent().appendingPathComponent("exam-ics-uid.json")
        for v in try JSONDecoder().decode([UIDVector].self,from:Data(contentsOf:uidURL)){
            let ics=ExamCalendarExport.build([.init(courseName:v.courseName,time:v.time)],now:Date(timeIntervalSince1970:0)).calendar
            precondition(ics.components(separatedBy:"\r\n").contains("UID:"+v.uid),v.courseName)
        }
        print("\(vectors.count) shared ICS cases + folding/escapes + 4 interoperable UIDs passed (\(TimeZone.current.identifier))")
    }
}
