import SwiftUI

struct PlanCourseLookup: View {
  let hits: [PlanCourseHit]
  var body: some View {
    LazyVStack(alignment: .leading, spacing: 12) {
      Text(hits.isEmpty ? "没有匹配的课组或课程" : "找到 \(hits.count) 个课组")
        .font(.subheadline).foregroundStyle(.secondary).accessibilityAddTraits(.isHeader)
      ForEach(Array(hits.enumerated()), id: \.offset) { _, hit in
        GlassCard(padding: 14) {
          VStack(alignment: .leading, spacing: 8) {
            Text(hit.group.name.isEmpty ? "未命名课组" : hit.group.name).font(.headline)
            if hit.courses.isEmpty { Text("课组未列课程").font(.subheadline).foregroundStyle(.secondary) }
            ForEach(Array(hit.courses.enumerated()), id: \.offset) { i, course in
              if i > 0 { Divider().accessibilityHidden(true) }
              VStack(alignment: .leading, spacing: 3) {
                Text(course.name.isEmpty ? "未命名课程" : course.name).font(.body)
                Text(course.code.isEmpty ? "未列课程号" : course.code).font(.caption.monospaced())
                  .foregroundStyle(.secondary)
              }.accessibilityElement(children: .combine)
            }
          }.frame(maxWidth: .infinity, alignment: .leading)
        }
      }
    }
  }
}
