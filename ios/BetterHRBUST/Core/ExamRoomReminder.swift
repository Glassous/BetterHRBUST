import Foundation

/// A local glance at a recent exam schedule, not a notice from the academic office.
enum ExamRoomReminder {
    private static let civil = try! NSRegularExpression(pattern: #"(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})"#)
    private static let clock = try! NSRegularExpression(pattern: #"(\d{1,2})[:：](\d{2})\s*(?:[-–—~～]+|至|to)\s*(\d{1,2})[:：](\d{2})"#)
    private static let missing: Set<String> = ["","-","--","—","/","待定","未定","待通知","待公布","暂无","未安排","待安排","未公布"]
    private static let calendar: Calendar = { var c = Calendar(identifier:.gregorian); c.timeZone = TimeZone(secondsFromGMT:28800)!; return c }()
    private struct Key: Hashable { let id:String; let day:Date; let minute:Int? }
    private static func fields(_ re:NSRegularExpression,_ text:String) -> [Int]? {
        let s=text as NSString
        guard let m=re.firstMatch(in:text,range:NSRange(location:0,length:s.length)) else {return nil}
        return (1..<m.numberOfRanges).compactMap{ Int(s.substring(with:m.range(at:$0))) }
    }

    static func needed(_ rows:[ExamItem], updated:Date?, failed:Bool, now:Date) -> Bool {
        guard !failed, let updated, updated <= now, now.timeIntervalSince(updated) <= 72*3600 else {return false}
        let today=calendar.startOfDay(for:now), tomorrow=today.addingTimeInterval(86400)
        var pending=[Key:Bool]()
        for row in rows {
            let code=row.courseId.trimmingCharacters(in:.whitespacesAndNewlines)
            let id=code.isEmpty ? row.courseName.trimmingCharacters(in:.whitespacesAndNewlines) : code
            guard !id.isEmpty, let d=fields(civil,row.time), d.count==3,
                  let day=calendar.date(from:DateComponents(year:d[0],month:d[1],day:d[2])),
                  calendar.component(.month,from:day)==d[1],calendar.component(.day,from:day)==d[2],
                  day>=today,day<=tomorrow else {continue}
            var minute:Int?
            if let t=fields(clock,row.time),t.count==4 {
                let m=t[0]*60+t[1]
                guard t[0]<24,t[2]<24,t[1]<60,t[3]<60,m<t[2]*60+t[3],day.addingTimeInterval(Double(m)*60)>now else {continue}
                minute=m
            } else if day==today {continue}
            let key=Key(id:id,day:day,minute:minute)
            pending[key]=(pending[key] ?? true) && missing.contains(row.location.trimmingCharacters(in:.whitespacesAndNewlines))
        }
        return pending.values.contains(true)
    }
}
