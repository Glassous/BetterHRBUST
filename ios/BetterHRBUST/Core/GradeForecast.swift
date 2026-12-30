import Foundation

struct ForecastPart: Equatable {
    var label: String
    var weight: Int
}
struct ForecastProjection {
    var before: Double?
    var after: Double?
    var repeated: Bool
}
struct GradeForecastResult {
    var total: Double?
    var point: Double?
    var targetNeed: Int?
    var projection: ForecastProjection
}

enum GradeForecast {
    private static func trim(_ value: String?) -> String { (value ?? "").trimmingCharacters(in: .whitespacesAndNewlines) }
    static func hundredths(_ raw: String?) -> Int? {
        let text=trim(raw)
        guard text.range(of: #"^[0-9]{1,3}(?:\.[0-9]{1,2})?$"#,options:.regularExpression) != nil else { return nil }
        let parts=text.split(separator:".").map(String.init)
        let fraction=parts.count>1 ? Int(parts[1].padding(toLength:2,withPad:"0",startingAt:0))! : 0
        let n=Int(parts[0])!*100+fraction
        return n<=10000 ? n : nil
    }
    static func manualTotal(_ raw: String?) -> Double? { hundredths(raw).map{Double($0)/100} }

    static func assessmentParts(_ raw: String?) -> [ForecastPart] {
        var text=trim(raw?.precomposedStringWithCompatibilityMapping).replacingOccurrences(of:#"^(?:分散考核|集中考核|考核方式|成绩构成)\s*:\s*"#,with:"",options:.regularExpression)
        let pattern=try! NSRegularExpression(pattern:#"^([\p{L}]{1,15})\s*:?\s*([0-9]{1,3}(?:\.[0-9]{1,2})?)\s*%"#)
        var parts:[ForecastPart]=[],seen:Set<String>=[]
        while !text.isEmpty {
            guard let match=pattern.firstMatch(in:text,range:NSRange(text.startIndex...,in:text)),
                  let labelRange=Range(match.range(at:1),in:text),let weightRange=Range(match.range(at:2),in:text),
                  let fullRange=Range(match.range(at:0),in:text),
                  let weight=hundredths(String(text[weightRange])),weight>0 else{return []}
            let label=String(text[labelRange])
            guard seen.insert(label).inserted else{return []}
            parts.append(ForecastPart(label:label,weight:weight))
            text=trim(String(text[fullRange.upperBound...]))
            if let first=text.first,"+,、;，；".contains(first){
                text=trim(String(text.dropFirst()))
                if text.isEmpty{return []}
            }
        }
        return parts.reduce(0){$0+$1.weight}==10000 ? parts : []
    }
    static func weightedTotal(_ parts:[ForecastPart],values:[String:String])->Double? {
        guard !parts.isEmpty else{return nil}
        var numerator=0
        for p in parts {guard let score=hundredths(values[p.label]) else{return nil};numerator+=score*p.weight}
        return Double(numerator)/1000000
    }
    static func targetScore(_ parts:[ForecastPart],values:[String:String],target:String,unknown:String)->Int? {
        guard let goal=hundredths(target),let weight=parts.first(where:{$0.label==unknown})?.weight,weight>0 else{return nil}
        var need=goal*10000
        for p in parts where p.label != unknown {guard let score=hundredths(values[p.label]) else{return nil};need-=score*p.weight}
        return max(0,(need+weight*100-1)/(weight*100))
    }

    private static func key(_ id:String,_ name:String)->String { let i=trim(id);return i.isEmpty ? name : i }
    private static func required(_ rows:[ScoreItem])->[ScoreItem]{
        GpaCalculator.dedupeScores(rows).map(\.item).filter{GpaCalculator.isRequired($0.property)&&$0.credit.isFinite&&$0.credit>0}
    }
    private static func gpa(_ rows:[ScoreItem])->Double? {
        let credits=rows.reduce(0){$0+$1.credit}
        guard credits>0 else{return nil}
        return rows.reduce(0){$0+GpaCalculator.gradePoint($1.score)*$1.credit}/credits
    }
    static func project(_ scores:[ScoreItem],course:CurrentCourseItem?,total:Double?)->ForecastProjection{
        let known=scores.filter{!$0.pending&&GpaCalculator.parseScoreValue($0.score).estimated != nil}
        let before=gpa(required(known))
        guard let course=course,let total=total,total.isFinite,(0...100).contains(total),!key(course.courseId,course.courseName).isEmpty,
              GpaCalculator.isRequired(course.property),course.credit.isFinite,course.credit>0 else{return ForecastProjection(before:before,after:nil,repeated:false)}
        let repeated=known.contains{key($0.courseId,$0.courseName)==key(course.courseId,course.courseName)}
        let scenario=ScoreItem(year:"",term:"",courseId:course.courseId,courseName:course.courseName,courseSeq:course.courseSeq,score:String(total),
                               credit:course.credit,property:course.property,passed:total>=60)
        return ForecastProjection(before:before,after:gpa(required(known+[scenario])),repeated:repeated)
    }
    static func calculate(_ scores:[ScoreItem],course:CurrentCourseItem,values:[String:String],manual:String,target:String,unknown:String)->GradeForecastResult{
        let parts=assessmentParts(course.examWay)
        let total=parts.isEmpty ? manualTotal(manual) : weightedTotal(parts,values:values)
        return GradeForecastResult(total:total,point:total.map{GpaCalculator.gradePoint(String($0))},
                                   targetNeed:parts.isEmpty ? nil : targetScore(parts,values:values,target:target,unknown:unknown),
                                   projection:project(scores,course:course,total:total))
    }
}

/// An atomic, verified-account snapshot used for local forecasts, never as the real transcript.
/// Course term and score availability are independent.
struct GradeForecastIdentity: Codable, Equatable {
    let owner: String
    let realm: String
    let studentID: String

    init?(owner: String, realm: String, studentID: String) {
        let owner = GradeForecastSource.account(owner), studentID = GradeForecastSource.account(studentID)
        guard !owner.isEmpty, !realm.isEmpty, !studentID.isEmpty else { return nil }
        self.owner = owner; self.realm = realm; self.studentID = studentID
    }
    func matches(owner: String, realm: String, studentID: String) -> Bool {
        self == GradeForecastIdentity(owner: owner, realm: realm, studentID: studentID)
    }
    static let activeFile = "grade-forecast-source-active.json"
    var fileName: String {
        let payload = try! JSONEncoder().encode([owner, realm, studentID])
        let key = payload.base64EncodedString().replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "+", with: "-")
        return "grade-forecast-source-" + key + ".json"
    }
}

struct GradeForecastSource: Codable, Equatable {
    var owner: String
    var realm: String
    var studentID: String
    var courseTerm: String? = nil
    var courseSyncedAt: Date? = nil
    var courses: [CurrentCourseItem]? = nil
    var scores: [ScoreItem]? = nil
    var scoreSyncedAt: Date? = nil

    static func account(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines)
    }
    static func termKey(year: String, term: String) -> String? {
        let year=account(year),term=account(term)
        return year.isEmpty || term.isEmpty ? nil : year + ":" + term
    }
    init(identity: GradeForecastIdentity) {
        owner = identity.owner; realm = identity.realm; studentID = identity.studentID
    }
    func belongs(to identity: GradeForecastIdentity) -> Bool {
        identity.matches(owner: owner, realm: realm, studentID: studentID)
    }
    func currentCourses(year:String,term:String)->[CurrentCourseItem]? {
        guard let expected=Self.termKey(year:year,term:term),courseTerm==expected else{return nil}
        return courses
    }
    mutating func updateCourses(_ rows:[CurrentCourseItem],year:String,term:String,now:Date=Date()) {
        guard let key=Self.termKey(year:year,term:term) else{return}
        courseTerm=key;courses=rows;courseSyncedAt=now
    }
    mutating func updateScores(_ rows:[ScoreItem],now:Date=Date()) {
        scores=rows;scoreSyncedAt=now
    }
}
