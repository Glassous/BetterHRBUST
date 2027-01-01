import Foundation

let fixtureRoot = URL(fileURLWithPath: CommandLine.arguments[1])
let formatter = DateFormatter()
formatter.calendar = Calendar(identifier: .gregorian)
formatter.locale = Locale(identifier:"en_US_POSIX")
formatter.timeZone = TimeZone.current
formatter.dateFormat = "yyyy-MM-dd"
let label = DateFormatter(); label.locale = formatter.locale; label.calendar = formatter.calendar; label.timeZone = formatter.timeZone; label.dateFormat = "MM/dd"
var failures = 0, checks = 0, cases = 0
func check(_ actual: Any?, _ expected: Any?, _ name: String) {
    checks += 1
    let a = actual ?? NSNull(), e = expected ?? NSNull()
    if let an = a as? NSNumber, let en = e as? NSNumber, abs(an.doubleValue - en.doubleValue) < 0.000001 { return }
    if let ao = a as? NSObject, let eo = e as? NSObject, ao.isEqual(eo) { return }
    failures += 1
    print("FAIL \(name): \(a) expected \(e)")
}
func data(_ name: String) -> [[String: Any]] {
    let raw = try! Data(contentsOf: fixtureRoot.appendingPathComponent(name + ".json"))
    let obj = try! JSONSerialization.jsonObject(with: raw) as! [String: Any]
    return obj["cases"] as! [[String: Any]]
}
func string(_ obj: [String: Any], _ key: String, _ fallback: String = "") -> String {
    guard let x = obj[key] else { return fallback }
    if let x = x as? String { return x }
    if let x = x as? NSNumber { return x.stringValue }
    return fallback
}
func numeric(_ obj: [String: Any], _ key: String) -> Double { Double(string(obj,key)) ?? 0 }
func boolean(_ obj: [String: Any], _ key: String) -> Bool {
    let value = string(obj,key).lowercased()
    return ["true","1","yes"].contains(value)
}
func score(_ o: [String:Any]) -> ScoreItem {
    ScoreItem(year:string(o,"year"),term:string(o,"term"),courseId:string(o,"courseId"),courseName:string(o,"courseName"),
      courseSeq:string(o,"courseSeq"),courseGroup:string(o,"courseGroup"),score:string(o,"score"),credit:numeric(o,"credit"),
      hours:Int(numeric(o,"hours")),property:string(o,"property"),remark:string(o,"remark"),examType:string(o,"examType","正常考试"),
      passMark:string(o,"passMark"),passed:boolean(o,"passed"),pending:boolean(o,"pending"))
}
func reflected(_ value: Any) -> Any {
    let mirror=Mirror(reflecting:value)
    if mirror.displayStyle == .optional { return mirror.children.first.map { reflected($0.value) } ?? NSNull() }
    if mirror.displayStyle == .collection { return mirror.children.map { reflected($0.value) } }
    if mirror.displayStyle == .struct && !(value is String) {
        return Dictionary(uniqueKeysWithValues:mirror.children.compactMap { c in c.label.map { ($0,reflected(c.value)) } })
    }
    return value
}
func lookup(_ object: Any, _ path: String) -> Any? {
    var value: Any? = object
    let keys = path.replacingOccurrences(of:"[",with:".").replacingOccurrences(of:"]",with:"").split(separator:".")
    for key in keys {
        if let dict=value as? [String:Any] { value=dict[String(key)] }
        else if let arr=value as? [Any], let i=Int(key),arr.indices.contains(i) {value=arr[i]}
        else {return nil}
    }
    return value
}
func verify(_ group: String, _ build: ([String:Any])->[String:Any]){
    for c in data(group){
        cases += 1
        let input=c["input"] as! [String:Any]
        let result=build(input)
        for exp in c["expect"] as! [[String:Any]] {
            let path = exp["path"] as! String
            let actual=lookup(result,path)
            let name="\(group)/\(c["name"]!)/\(path)"
            if let expected=exp["equals"] {check(actual,expected,name)}
            else if let len=exp["len"] {check((actual as? [Any])?.count,len,name)}
            else if exp["null"] as? Bool == true {check(actual,NSNull(),name)}
        }
    }
}
verify("calendar-teaching-week"){ i in
    let date=formatter.date(from:string(i,"today"))!
    return ["week":SchoolCalendar.weekOn(date) as Any? ?? NSNull(),
      "semesterLabel":SchoolCalendar.currentSemester(date)?.label as Any? ?? NSNull(),
      "teachingWeeks":SchoolCalendar.currentSemester(date)?.teachingWeeks ?? 20]
}
verify("calendar-day-date"){ i in
    let date=formatter.date(from:string(i,"today"))!
    let w=Int(numeric(i,"selectedWeek")), day=Int(numeric(i,"day")), current=Int(numeric(i,"currentWeek"))
    guard (1...26).contains(current) else { return ["label":""] }
    let calendar = TeachingCalendar(year:"", term:"", referenceWeek:current, referenceDate:date, now:date)
    return ["label":calendar.date(week:w, day:day).map { label.string(from:$0) } ?? ""]
}
verify("calendar-course-weeks"){ i in
    let expr=string(i,"expression")
    if i["maxWeek"] != nil {
        return ["expanded":(1...Int(numeric(i,"maxWeek"))).filter{TimetableLogic.isCourseActiveInWeek(expr,targetWeek:$0)}]
    }
    return ["active":TimetableLogic.isCourseActiveInWeek(expr,targetWeek:Int(numeric(i,"week")))]
}
verify("calendar-slot-times"){i in
    let period=Int(numeric(i,"period")), slot=TimetableLogic.combineSlot(for:period)
    var result:[String:Any]=["time":slot.start.isEmpty ? "" : "\(slot.start) - \(slot.end)","start":slot.start,"endMinutes":TimetableLogic.minutes(from:slot.end) as Any? ?? NSNull()]
    if i["minutesOfDay"] != nil{
        let date=formatter.date(from:"2026-10-12")!.addingTimeInterval(numeric(i,"minutesOfDay")*60)
        let cell=TimetableCell(id:"probe",courseId:"x",day:TimetableLogic.todayDayOfWeek(date:date),sectionIndex:period,sectionLabel:"",courseName:"fixture",courseSeq:"",location:"",teacher:"",weeks:"1-20周",hoursType:"")
        result["ended"]=TimetableLogic.courseStatusLabel(cell:cell,week:7,currentWeek:7,now:date).isFinished
    }
    return result
}
verify("academic-dedupe"){i in
    let scores=(i["scores"] as! [[String:Any]]).map(score)
    return ["courses":GpaCalculator.dedupeScores(scores).map{["record":reflected($0.item),"recordCount":$0.recordCount,"isRetake":$0.isRetake]}]
}
verify("academic-degree-courses"){i in
    let scores=(i["scores"] as! [[String:Any]]).map(score)
    let selected=GpaCalculator.degreeCourses(scores)
    return ["ids":selected.map(\.courseId),"scores":selected.map(reflected)]
}
verify("academic-stats"){i in
    let scores=(i["scores"] as! [[String:Any]]).map(score)
    let stats=GpaCalculator.buildStats(scores)
    var result=reflected(stats) as! [String:Any]
    // The iOS data model exposes the operands, not these two derived JSON fields.
    result["earnedRatio"]=stats.totalCredits > 0 ? stats.earnedCredits / stats.totalCredits : 0
    var recommend=result["recommend"] as! [String:Any]
    recommend["retakeWithinLimit"]=stats.recommend.retakeLimit.map { stats.recommend.retakeCount <= $0 } as Any? ?? NSNull()
    result["recommend"]=recommend
    return result
}
let holiday=formatter.date(from:"2027-01-11")!
check(SchoolCalendar.currentSemester(holiday)?.label,"2026 秋","winter holiday belongs to autumn semester")
let bell=formatter.date(from:"2026-10-12")!.addingTimeInterval(590*60)
check(TimetableLogic.currentSlotHighlight(mode:.combine,now:bell)?.ongoing,false,"class finishes exactly at bell")
let staleWeekDate=formatter.date(from:"2026-12-30")!
check(SchoolCalendar.resolvedCurrentWeek(cached:17,date:staleWeekDate),18,"cold start uses current school calendar week not stale cache")
check(SchoolCalendar.resolvedCurrentWeek(cached:2,date:holiday),19,"holiday keeps last teaching week for offline review")
let autumn = TeachingCalendar(year:"46", term:"2", referenceWeek:17, referenceDate:staleWeekDate, now:staleWeekDate)
check(autumn.date(week:18,day:3).map { label.string(from:$0) }, "12/30","stale reference cannot shift the calendar")
check(autumn.week(on:holiday), NSNull(), "no active week after teaching ends")
check(autumn.week(on:formatter.date(from:"2027-03-01")!), NSNull(), "old term cannot borrow the new week")
let sunday = formatter.date(from:"2028-01-02")!
let fallback = TeachingCalendar(year:"47", term:"2", referenceWeek:17, referenceDate:sunday, now:sunday)
check(fallback.week(on:formatter.date(from:"2028-01-03")!),18,"dated reference advances on Monday")
check(TeachingCalendar(year:"47",term:"2",referenceWeek:17,referenceDate:nil,now:sunday).date(week:17,day:3),NSNull(),"no guessed dates")
check(ReleaseVersion.newer("2.3.0",than:"v2.3.0"),false,"same release")
check(ReleaseVersion.newer("v2.3.0+5",than:"2.3"),false,"trailing zeros and build")
check(ReleaseVersion.newer("v2.10.0",than:"2.9.0"),true,"numeric comparison")
check(ReleaseVersion.newer("v2.3.0-beta",than:"2.3.0"),false,"prerelease")
check(TimetableLogic.minutes(from:"25:00"),NSNull(),"invalid hours not valid timetable time")
print("cases=\(cases) checks=\(checks) failures=\(failures)")
exit(failures == 0 ? 0 : 1)
