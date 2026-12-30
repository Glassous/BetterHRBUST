import SwiftUI

struct PlanCourseLookup: View {
  let hits: [PlanCourseHit]
  var body: some View {
    LazyVStack(alignment: .leading, spacing: 12) {
      Text(hits.isEmpty ? L10n.t("没有匹配的课组或课程", "No matching course groups or courses") : (L10n.isEnglish ? "Found \(hits.count) Course Groups" : "找到 \(hits.count) 个课组"))
        .font(.subheadline).foregroundStyle(.secondary).accessibilityAddTraits(.isHeader)
      ForEach(Array(hits.enumerated()), id: \.offset) { _, hit in
        GlassCard(padding: 14) {
          VStack(alignment: .leading, spacing: 8) {
            Text(hit.group.name.isEmpty ? L10n.t("未命名课组", "Untitled Group") : hit.group.name).font(.headline)
            if hit.courses.isEmpty { Text(L10n.t("课组未列课程", "No courses listed")).font(.subheadline).foregroundStyle(.secondary) }
            ForEach(Array(hit.courses.enumerated()), id: \.offset) { i, course in
              if i > 0 { Divider().accessibilityHidden(true) }
              VStack(alignment: .leading, spacing: 3) {
                Text(course.name.isEmpty ? L10n.t("未命名课程", "Untitled Course") : course.name).font(.body)
                Text(course.code.isEmpty ? L10n.t("未列课程号", "No course code") : course.code).font(.caption.monospaced())
                  .foregroundStyle(.secondary)
              }.accessibilityElement(children: .combine)
            }
          }.frame(maxWidth: .infinity, alignment: .leading)
        }
      }
    }
  }
}
