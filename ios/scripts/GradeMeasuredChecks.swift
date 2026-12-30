import Foundation

@main struct GradeMeasuredChecks {
    struct Expected: Decodable {
        let gpaAvailable:Bool; let gpa,weightedAvg,gradedCredits,excellentRate,degreeGpa:Double
        let gradedCourseCount,failedCount:Int;let degreeIds:[String];let bestScore:[String:String]?
    }
    struct Vector: Decodable { let name:String;let records:[ScoreItem];let expected:Expected }
    static func main() throws {
        let cases=try JSONDecoder().decode([Vector].self,from:Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1])))
        var checks=0
        for c in cases {
            let e=c.expected,s=GpaCalculator.buildStats(c.records)
            func check(_ condition:Bool,_ name:String) { checks+=1;precondition(condition,"\(c.name): \(name)") }
            func close(_ a:Double,_ b:Double,_ name:String){check(abs(a-b)<1e-8,"\(name): \(a) != \(b)")}
            check(s.gpaAvailable==e.gpaAvailable,"availability");close(s.gpa,e.gpa,"GPA");close(s.weightedAvg,e.weightedAvg,"mean")
            close(s.gradedCredits,e.gradedCredits,"graded credits");check(s.gradedCourseCount==e.gradedCourseCount,"graded count")
            close(s.excellentRate,e.excellentRate,"excellent rate");check(s.failedCount==e.failedCount,"failed count")
            close(s.degree.gpa,e.degreeGpa,"degree GPA")
            check(GpaCalculator.degreeCourses(c.records).map(\.courseId)==e.degreeIds,"degree selected")
            for d in GpaCalculator.dedupeScores(c.records) { if let best=e.bestScore?[d.item.courseId]{check(d.item.score==best,"dedupe best")}}
        }
        print("PASS \(cases.count) shared measured-grade scenarios, \(checks) assertions")
    }
}
