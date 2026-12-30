import Foundation

@main struct PlanGroupGapChecks {
  struct Cases: Decodable { let cases: [Item] }
  struct Item: Decodable {
    let label: String
    let major: String?
    let groups: [CurriculumGroup]
    let scores: [ScoreItem]
    let rows: [String: VerifiedGroupGap]
  }
  static func main() throws {
    let url = URL(fileURLWithPath: "shared/parity/scenarios/plan-group-gaps.json")
    let scenarios = try JSONDecoder().decode(Cases.self, from: Data(contentsOf: url))
    for item in scenarios.cases {
      precondition(PlanGroupGaps.compare(item.groups, item.scores, major: item.major ?? "") == item.rows, item.label)
    }
    let html = try String(
      contentsOfFile: "shared/parity/scenarios/plan-group-membership.html", encoding: .utf8)
    let parsed = AcademicParsers.parseCurriculumPlan(html)
    let codes = Dictionary(
      uniqueKeysWithValues: parsed.groups.map {
        (PlanGroupGaps.key($0), $0.courses.map { $0.code })
      })
    precondition(
      codes == [
        "G": ["A", "B"], "H": ["X"], "P": ["LAB"], "专业选修": ["NO-DUP"], "Z": ["NO-MATCH"],
        "未归类课程": ["NO-GROUP"],
      ],
      "Rows without an unambiguous group must not count")
    print("\(scenarios.cases.count) group requirement checks passed")
  }
}
