// Compile with the actual project Models.swift, GpaCalculator.swift and GradeForecast.swift.
import Foundation
@main struct GradeForecastChecks {
    struct Pair:Decodable{
        let label:String;let weight:Int
        init(from decoder:Decoder)throws{var row=try decoder.unkeyedContainer();label=try row.decode(String.self);weight=try row.decode(Int.self)}
    }
    struct RawCourse:Decodable{
        let courseId:String;let courseName:String;let property:String;let credit:Double?
        var real:CurrentCourseItem {CurrentCourseItem(courseId:courseId,courseSeq:"",courseName:courseName,teacher:"",credit:credit ?? 0,property:property,examWay:"",examType:"",timeAndPlace:"")}
    }
    struct RawScore:Decodable{
        let courseId:String;let courseName:String;let property:String;let score:String;let credit:Double;let passed:Bool?;let pending:Bool?
        var real:ScoreItem{ScoreItem(year:"2026",term:"秋",courseId:courseId,courseName:courseName,score:score,credit:credit,property:property,passed:passed ?? false,pending:pending ?? false)}
    }
    struct Fixtures:Decodable{
        struct Assessment:Decodable{
            let raw:String;let target:String;let unknown:String;let values:[String:String];let parts:[Pair];let total:Double?;let need:Int?
        }
        struct Manual:Decodable{let raw:String;let total:Double?}
        struct Projection:Decodable{let name:String;let scores:[RawScore];let course:RawCourse;let total:Double?;let before:Double?;let after:Double?;let repeated:Bool}
        let assessments:[Assessment];let manual:[Manual];let projection:[Projection]
    }
    static var count=0
    static func expect(_ ok:@autoclosure ()->Bool,_ message:String){guard ok() else{fatalError(message)};count+=1}
    static func near(_ a:Double?,_ b:Double?)->Bool{if a==nil||b==nil{return a==nil&&b==nil};return abs(a!-b!)<1e-8}
    static func main()throws{
        let file=CommandLine.arguments.dropFirst().first ?? "shared/grade-forecast-vectors.json"
        let cases=try JSONDecoder().decode(Fixtures.self,from:Data(contentsOf:URL(fileURLWithPath:file)))
        for row in cases.assessments{
            let parts=GradeForecast.assessmentParts(row.raw)
            expect(parts==row.parts.map{ForecastPart(label:$0.label,weight:$0.weight)},row.raw+" parts")
            expect(near(GradeForecast.weightedTotal(parts,values:row.values),row.total),row.raw+" total")
            expect(GradeForecast.targetScore(parts,values:row.values,target:row.target,unknown:row.unknown)==row.need,row.raw+" inverse")
        }
        for row in cases.manual{expect(near(GradeForecast.manualTotal(row.raw),row.total),"manual "+row.raw)}
        for row in cases.projection{
            let scores=row.scores.map(\.real),before=scores
            let output=GradeForecast.project(scores,course:row.course.real,total:row.total)
            expect(near(output.before,row.before),row.name+" before");expect(near(output.after,row.after),row.name+" after")
            expect(output.repeated==row.repeated,row.name+" repeated");expect(scores==before,"original scores unchanged")
        }
        let parts=GradeForecast.assessmentParts("报告33.33%+期末66.67%")
        for a in stride(from:0,through:100,by:4){for goal in 0...100{
            let output=GradeForecast.targetScore(parts,values:["报告":String(a)],target:String(goal),unknown:"期末")!
            let first=(0...100).first{a*3333+$0*6667>=goal*10000}
            expect(first.map{output==$0} ?? (output>100),"integer target enumeration")
        }}
        let identity=GradeForecastIdentity(owner:"A",realm:"official",studentID:"101")!
        var verified=GradeForecastSource(identity:identity)
        let example=cases.projection[0]
        expect(!verified.belongs(to:GradeForecastIdentity(owner:"B",realm:"official",studentID:"101")!),"account mismatch")
        expect(!verified.belongs(to:GradeForecastIdentity(owner:"A",realm:"custom:test",studentID:"101")!),"endpoint mismatch")
        expect(!verified.belongs(to:GradeForecastIdentity(owner:"A",realm:"official",studentID:"202")!),"internal ID mismatch")
        expect(verified.currentCourses(year:"46",term:"2")==nil&&verified.scores==nil,"old source no evidence")
        verified.updateCourses([example.course.real],year:"46",term:"2")
        expect(verified.currentCourses(year:"46",term:"2")?.count==1,"matched course term")
        expect(verified.currentCourses(year:"47",term:"1")==nil,"course rollover unavailable")
        expect(verified.scores==nil,"course-only does not claim scores")
        verified.updateScores(example.scores.map(\.real),now:Date(timeIntervalSince1970:1700000000))
        expect(verified.scores?.count==1,"verified score segment")
        let decoded=try JSONDecoder().decode(GradeForecastSource.self,from:JSONEncoder().encode(verified))
        expect(decoded==verified,"atomic document roundtrip")
        expect(identity.fileName != GradeForecastIdentity(owner:"B",realm:"official",studentID:"101")!.fileName,"account separated file")
        expect(identity.fileName != GradeForecastIdentity(owner:"A",realm:"custom:test",studentID:"101")!.fileName,"realm separated file")
        expect(GradeForecastIdentity(owner:"",realm:"official",studentID:"101")==nil,"unknown owner has no file")
        expect(identity.fileName != GradeForecastIdentity(owner:"A",realm:"official",studentID:"202")!.fileName,"internal ID separated file")
        expect(GradeForecastIdentity(owner:"A",realm:"official",studentID:"")==nil,"unverified internal ID has no file")
        print("PASS 10 assessment, 7 manual, 6 GPA examples, 2626 integer targets and 14 source checks")
        print("PASS \(count) assertions")
    }
}
