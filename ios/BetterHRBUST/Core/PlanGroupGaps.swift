import Foundation

struct VerifiedGroupGap: Codable, Equatable {
  var state: String
  var creditGap: Double? = nil
  var countGap: Int? = nil
  var label: String {
    switch state {
    case "review": return L10n.t("课组要求或课程归属待核对", "Group requirements or mapping need review")
    case "countPolicy": return L10n.t("教务门数与软件工程旧版的 4 门口径不同，需核对本届方案", "Course count differs from the legacy 4-course rule; verify your plan")
    case "countUnknown": return L10n.t("教务只列了学分，软件工程旧版另有门数要求，需核对本届方案", "Only credits are listed; verify whether a course-count rule applies")
    case "met": return L10n.t("已达到本组列明的要求", "Requirements met")
    default:
      var parts = [String]()
      if let c = creditGap, c > 0 {
        let value = NSDecimalNumber(value: c).stringValue
        parts.append(L10n.isEnglish ? "\(value) credits" : "\(value) 学分")
      }
      if let n = countGap, n > 0 {
        parts.append(L10n.isEnglish ? "\(n) courses" : "\(n) 门")
      }
      return L10n.isEnglish ? "Short by " + parts.joined(separator: ", ") : "按已出成绩还差 " + parts.joined(separator: "、")
    }
  }
}
enum PlanGroupGaps {
  private static func trim(_ s: String) -> String {
    s.trimmingCharacters(in: .whitespacesAndNewlines)
  }
  private static let totals: Set<String> = ["总计", "合计", "全部课程", "毕业要求", "培养方案总计"]
  private static let pending: Set<String> = [
    "", "待出", "待出分", "未出", "未出分", "待公布", "未录入", "缓考", "-", "--", "—",
  ]
  static func isSummary(_ group: CurriculumGroup) -> Bool { totals.contains(trim(group.name)) }
  static func published(_ s: ScoreItem) -> Bool { !s.pending && !pending.contains(trim(s.score)) }
  static func key(_ g: CurriculumGroup) -> String {
    let id = trim(g.id)
    return id.isEmpty ? trim(g.name) : id
  }
  private static func cents(_ v: Double) -> Int? {
    guard v.isFinite, v >= 0, v <= 1e5 else { return nil }
    let n = v * 100
    return abs(n - n.rounded()) < 1e-5 ? Int(n.rounded()) : nil
  }
  private static func mayUseSoftwareRule(_ major: String) -> Bool {
    let name = trim(major).lowercased()
    return ["", "-", "--", "—", "未知", "未同步", "未登记", "080902"].contains(name)
      || name.contains("软件工程") || name.contains("software engineering")
  }
  static func compare(_ groups: [CurriculumGroup], _ scores: [ScoreItem], major: String = "") -> [String:
    VerifiedGroupGap]
  {
    guard scores.contains(where: published) else { return [:] }
    let passed = scores.filter { $0.passed && published($0) }
    let active = groups.filter { !key($0).isEmpty && !totals.contains(trim($0.name)) }
    var owners = [String: Set<String>]()
    var ids = [String: Int]()
    var result = [String: VerifiedGroupGap]()
    for g in active {
      ids[key(g), default: 0] += 1
      for c in g.courses where !trim(c.code).isEmpty {
        owners[trim(c.code), default: []].insert(key(g))
      }
    }
    groupLoop: for g in active {
      let id = key(g)
      result[id] = VerifiedGroupGap(state: "review")
      guard ids[id] == 1, g.requirementsKnown != false, let target = cents(g.requiredCredits),
        g.requiredCourses >= 0, target > 0 || g.requiredCourses > 0
      else { continue }
      if GpaCalculator.isProfessionalElectiveGroup(g), mayUseSoftwareRule(major), g.requiredCourses != 4 {
        result[id] = VerifiedGroupGap(state: g.requiredCourses > 0 ? "countPolicy" : "countUnknown")
        continue
      }
      var planned = [String: Int]()
      var earned = [String: Int]()
      let names = Set(g.courses.map { trim($0.name) })
      for course in g.courses {
        let code = trim(course.code)
        guard !code.isEmpty, let units = cents(course.credit), owners[code]?.count == 1,
          planned[code] == nil || planned[code] == units
        else { continue groupLoop }
        planned[code] = units
      }
      guard !planned.isEmpty, planned.count >= g.requiredCourses,
        planned.values.reduce(0, +) >= target
      else { continue }
      for s in passed {
        let code = trim(s.courseId)
        guard let value = planned[code] else {
          if (code.isEmpty && !trim(s.courseName).isEmpty && names.contains(trim(s.courseName)))
            || (!trim(s.courseGroup).isEmpty && trim(s.courseGroup) == trim(g.name))
          {
            continue groupLoop
          }
          continue
        }
        guard let units = cents(s.credit), units > 0 || value == 0,
          earned[code] == nil || earned[code] == units
        else { continue groupLoop }
        earned[code] = units
      }
      let cr = target > 0 ? Double(max(0, target - earned.values.reduce(0, +))) / 100 : nil
      let nr = g.requiredCourses > 0 ? max(0, g.requiredCourses - earned.count) : nil
      result[id] = VerifiedGroupGap(
        state: (cr ?? 0) > 0 || (nr ?? 0) > 0 ? "gap" : "met", creditGap: cr, countGap: nr)
    }
    return result
  }
}
