import Foundation

@main struct PlanCourseSearchChecks {
  struct Sample: Decodable {
    let groups: [CurriculumGroup]
    let cases: [Input]
  }
  struct Input: Decodable {
    let keyword: String
    let rows: [String: [String]]
  }
  static func main() throws {
    let url = URL(fileURLWithPath: "shared/parity/scenarios/plan-search.json")
    let s = try JSONDecoder().decode(Sample.self, from: Data(contentsOf: url))
    for c in s.cases {
      let got = Dictionary(
        uniqueKeysWithValues: searchPlanCourses(s.groups, keyword: c.keyword).map {
          ($0.group.id, $0.courses.map(\.code))
        })
      precondition(got == c.rows, c.keyword)
    }
    print("\(s.cases.count) plan lookup scenarios passed")
  }
}
