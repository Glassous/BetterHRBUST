import Foundation

struct PlanCourseHit {
  let group: CurriculumGroup
  let courses: [PlanCourseDetail]
}

func searchPlanCourses(_ groups: [CurriculumGroup], keyword: String) -> [PlanCourseHit] {
  let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
  return groups.compactMap { group in
    if q.isEmpty || group.name.lowercased().contains(q) || group.property.lowercased().contains(q) {
      return PlanCourseHit(group: group, courses: group.courses)
    }
    let shown = group.courses.filter {
      $0.name.lowercased().contains(q) || $0.code.lowercased().contains(q)
    }
    return shown.isEmpty ? nil : PlanCourseHit(group: group, courses: shown)
  }
}
