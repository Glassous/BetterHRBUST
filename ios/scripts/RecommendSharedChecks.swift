import Foundation
@main struct RecommendSharedChecks {
    struct ProfileInput: Decodable {let college,grade,studentType:String}
    struct Expected: Decodable {let policyId:String?;let status:String;let qualified,allPassed:Bool?;let courseCount,confirmedCount,failedCount,pendingCount,unknownCount,retakeCount:Int;let retakeLimit:Int?;let retakeWithinLimit:Bool?;let gpa:Double?}
    struct Vector: Decodable {let name:String;let profile:ProfileInput;let records:[ScoreItem];let expected:Expected}
    static func main() throws {
        let cases=try JSONDecoder().decode([Vector].self,from:Data(contentsOf:URL(fileURLWithPath:CommandLine.arguments[1])))
        var checks=0
        for c in cases {
            let p=PersonalInfo(college:c.profile.college,studentType:c.profile.studentType,grade:c.profile.grade)
            let s=GpaCalculator.buildStats(c.records,profile:p),r=s.recommend,e=c.expected
            func check(_ condition:Bool,_ field:String){checks+=1;precondition(condition,"\(c.name): \(field)")}
            check(r.policy?.id==e.policyId,"policy");check(r.status==e.status,"status");check(r.qualified==e.qualified,"qualified");check(r.allPassed==e.allPassed,"allPassed")
            check(r.courseCount==e.courseCount,"course count");check(r.confirmedCount==e.confirmedCount,"confirmed count");check(r.failedCount==e.failedCount,"failed count")
            check(r.pendingCount==e.pendingCount,"pending count");check(r.unknownCount==e.unknownCount,"unknown count");check(r.retakeCount==e.retakeCount,"retake count");check(r.retakeLimit==e.retakeLimit,"retake limit");check(r.retakeWithinLimit==e.retakeWithinLimit,"within limit");check(r.gpa==e.gpa,"recommendation GPA not calculated")
            let generic=GpaCalculator.buildStats(c.records);check(s.gpa==generic.gpa&&s.weightedAvg==generic.weightedAvg&&s.failedCount==generic.failedCount,"GPA facts changed")
        }
        print("PASS \(cases.count) shared recommendation cases, \(checks) assertions")
    }
}
