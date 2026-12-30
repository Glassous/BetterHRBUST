import Foundation

@main enum ProcessTermChecks {
    struct Scenario: Decodable { let day, phase: String; let week: Int? }
    struct Fixture: Decodable { let weeks: [ProcessWeek]; let cases: [Scenario] }
    static func main() throws {
        let f = try JSONDecoder().decode(Fixture.self, from: Data(contentsOf: URL(fileURLWithPath: "shared/parity/scenarios/process-term.json")))
        for c in f.cases {
            let p = TeachingProcessDecoder.termOn(f.weeks, day: c.day)
            precondition(p.phase == c.phase && p.week == c.week, c.day)
        }
        precondition(TeachingProcessDecoder.termOn([], day: "2031-09-01").phase == "unknown")
        precondition(TeachingProcessDecoder.classStage(["：",""], week: 2) == "常规教学")
        precondition(TeachingProcessDecoder.classStage(["："], week: 2) == nil)
        let a = ProcessSemester(id: "2020", label: "往期示例", academicYear: "2020", term: 1,
                                weeks: [ProcessWeek(w: 1, mon: "2020-09-01", sun: "2020-09-07")], legend: [], campuses: [])
        let b = ProcessSemester(id: "2031", label: "当前示例", academicYear: "2031", term: 1,
                                weeks: f.weeks, legend: [], campuses: [])
        precondition(TeachingProcessDecoder.selectedSemester([a,b], id: nil, day: "2031-09-16")?.id == b.id)
        precondition(TeachingProcessDecoder.selectedSemester([a,b], id: a.id, day: "2031-09-16")?.id == a.id)
        print("9 shared dates; empty sheet, missing cell, active semester and historical selection passed")
    }
}
