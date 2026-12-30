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

    struct Overlap {
        let first:String, second:String
        let start:Date, end:Date
        var label:String {
            let s=ExamRoomReminder.calendar.dateComponents([.year,.month,.day,.hour,.minute],from:start)
            let e=ExamRoomReminder.calendar.dateComponents([.hour,.minute],from:end)
            if L10n.isEnglish {
                return "\(first) & \(second): " + String(format:"%04d-%02d-%02d %02d:%02d–%02d:%02d overlap",s.year!,s.month!,s.day!,s.hour!,s.minute!,e.hour!,e.minute!)
            }
            return "\(first)、\(second)：" + String(format:"%d月%d日 %02d:%02d–%02d:%02d 重叠",s.month!,s.day!,s.hour!,s.minute!,e.hour!,e.minute!)
        }
    }

    static func overlap(_ rows:[ExamItem], updated:Date?, failed:Bool, now:Date) -> Overlap? {
        guard !failed, let updated, updated <= now, now.timeIntervalSince(updated) <= 72*3600 else {return nil}
        let today=calendar.startOfDay(for:now), horizon=today.addingTimeInterval(7*86400)
        struct Span {let id:String, name:String, start:Date, end:Date}
        let spans=rows.compactMap { row -> Span? in
            let name=row.courseName.trimmingCharacters(in:.whitespacesAndNewlines)
            guard !name.isEmpty, let d=fields(civil,row.time),d.count==3,
                let day=calendar.date(from:DateComponents(year:d[0],month:d[1],day:d[2])),
                calendar.component(.month,from:day)==d[1],calendar.component(.day,from:day)==d[2],
                day>=today, day<horizon, let t=fields(clock,row.time),t.count==4,
                t[0]<24, t[1]<60, t[2]<24, t[3]<60 else {return nil}
            let a=day.addingTimeInterval(Double(t[0]*60+t[1])*60), b=day.addingTimeInterval(Double(t[2]*60+t[3])*60)
            guard a<b, b>now else {return nil}
            return Span(id:row.courseId.trimmingCharacters(in:.whitespacesAndNewlines),name:name,start:a,end:b)
        }.sorted { ($0.start,$0.id,$0.name)<($1.start,$1.id,$1.name) }
        for (j,b) in spans.enumerated() where b.start>now {
            for a in spans[..<j] where a.end>b.start && a.name != b.name && (a.id.isEmpty || a.id != b.id) {
                return Overlap(first:a.name,second:b.name,start:b.start,end:min(a.end,b.end))
            }
        }
        return nil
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
