import SwiftUI

/// A native exam-page card, independent of score prediction and academic data edits.
struct RevisionPlannerCard: View {
    @EnvironmentObject private var app: AppState
    let owner: String
    let exams: [ExamItem]
    let courses: [CurrentCourseItem]
    @State private var plan: RevisionPlan?
    @State private var expanded = false
    @State private var showDays = false
    @State private var openCourses: Set<String> = []
    @State private var editing: TaskEdit?
    @State private var error: String?
    private let store = RevisionPlanStore()

    /// Use the atomic exam-history cache shared with the iOS complete-history fix.
    /// A legacy exam array has no completeness/owner proof and cannot generate new plans.
    private struct ExamSourceProof: Decodable {
        let owner: String
        let records: [ExamItem]
        let complete: Bool
    }

    @MainActor static func hasVerifiedExamSource(_ app: AppState, owner: String) -> Bool {
        guard app.isLoggedIn, !owner.isEmpty,
              app.username.trimmingCharacters(in: .whitespacesAndNewlines) == owner,
              app.profile.studentNumber.trimmingCharacters(in: .whitespacesAndNewlines) == owner,
              !app.isSyncing else { return false }
        #if DEBUG
        if app.isDemoMode { return true }
        #endif
        guard let source = CacheStore.load(ExamSourceProof.self, name: "exam-history.json") else { return false }
        return source.complete && source.owner == owner && source.records == app.exams
    }

    private struct TaskEdit: Identifiable {
        var id: String { exam.id + ":" + (task?.id ?? "new") }
        var exam: RevisionExam
        var task: RevisionTask?
    }

    var body: some View {
        TimelineView(.periodic(from: .now, by: 30)) { timeline in
            let now = timeline.date
            let periods = (SchoolCalendar.load()?.semesters ?? []).map {
                RevisionPeriod(label: $0.label, startDate: $0.startDate, endDate: $0.periodEndDate)
            }
            let entries = RevisionPlanner.exams(exams.map {
                RevisionExamInput(courseId: $0.courseId, courseName: $0.courseName, time: $0.time, location: $0.location, property: $0.property)
            }, courses: courses.map {
                RevisionCourseInput(courseId: $0.courseId, courseName: $0.courseName, credit: $0.credit, examWay: $0.examWay, property: $0.property)
            }, now: now, periods: periods)
            GlassCard(padding: 16) {
                VStack(alignment: .leading, spacing: 14) {
                    Button {
                        withAnimation(.easeInOut(duration: 0.18)) { expanded.toggle() }
                    } label: {
                        HStack(spacing: 10) {
                            IconTile(systemImage: "checklist", tint: AppTheme.brand, size: 36)
                            VStack(alignment: .leading, spacing: 3) {
                                Text("期末复习计划").font(.headline).foregroundStyle(.primary)
                                Text("按考试时间安排任务与每日进度").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: expanded ? "chevron.up" : "chevron.down")
                                .font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityValue(expanded ? "已展开" : "已折叠")

                    if let plan {
                        let allocation = RevisionPlanner.allocate(entries, plan: plan, now: now)
                        let today = allocation.days.first { $0.day == allocation.today }
                        let total = entries.flatMap { RevisionPlanner.tasks(plan, $0) }.reduce(0) { $0 + $1.minutes }
                        let done = entries.flatMap { RevisionPlanner.tasks(plan, $0) }.reduce(0) { $0 + $1.done }

                        HStack(alignment: .top, spacing: 8) {
                            metric("今日待复习", "\(today?.total ?? 0) 分钟")
                            metric("剩余考试", "\(entries.count) 门")
                        }
                        if total > 0 {
                            VStack(alignment: .leading, spacing: 6) {
                                ProgressView(value: Double(done), total: Double(total))
                                    .tint(AppTheme.brand)
                                Text("已完成 \(done) / \(total) 分钟")
                                    .font(.caption).foregroundStyle(.secondary).monospacedDigit()
                            }
                            .accessibilityElement(children: .combine)
                        }
                        if entries.isEmpty {
                            Text("暂无待考课程，历史任务记录已保留。教务同步后会重新排列复习计划。")
                                .font(.subheadline).foregroundStyle(.secondary)
                        } else if !expanded {
                            if let first = today?.chunks.first {
                                Text("下一项：\(first.course) · \(first.title)")
                                    .font(.subheadline).foregroundStyle(.secondary)
                            } else if let first = allocation.days.first {
                                Text("下次安排：\(RevisionPlanner.isoDay(first.day))")
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                            if !allocation.unallocated.isEmpty {
                                Label("有 \(allocation.unallocated.count) 门课程的任务尚未安排", systemImage: "clock.badge.exclamationmark")
                                    .font(.caption).foregroundStyle(.orange)
                            }
                        } else {
                            Divider()
                            Stepper(value: Binding(get: { plan.budget }, set: { mutate(.budget($0)) }), in: 15...480, step: 15) {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text("每日复习时间").font(.subheadline.weight(.semibold))
                                    Text("\(plan.budget) 分钟").font(.subheadline.monospacedDigit()).foregroundStyle(.secondary)
                                }
                            }
                            Text("按考试先后分配未完成任务，考试当天至少预留30分钟。建议时长可自行调整。")
                                .font(.caption).foregroundStyle(.secondary)
                            if let today {
                                Text("今日任务").font(.headline)
                                ForEach(today.chunks) { chunk in
                                    HStack(alignment: .center, spacing: 10) {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(chunk.title).font(.subheadline.weight(.medium))
                                            Text("\(chunk.course) · \(chunk.minutes) 分钟")
                                                .font(.caption).foregroundStyle(.secondary)
                                        }
                                        Spacer(minLength: 0)
                                        Button("完成") {
                                            guard let exam = entries.first(where: { $0.id == chunk.examKey }) else { return }
                                            mutate(.progress(exam, chunk.taskId, chunk.minutes, expectedDone: chunk.expectedDone))
                                        }
                                        .font(.subheadline.weight(.semibold))
                                        .buttonStyle(.bordered)
                                        .tint(AppTheme.brand)
                                        .accessibilityLabel("完成\(chunk.title)\(chunk.minutes)分钟")
                                    }
                                    .padding(.vertical, 3)
                                }
                            } else {
                                Text("今天没有已分配的任务。").font(.subheadline).foregroundStyle(.secondary)
                            }
                            let future = allocation.days.filter { $0.day != allocation.today }
                            if !future.isEmpty {
                                DisclosureGroup("后续安排（\(future.count) 天）", isExpanded: $showDays) {
                                    VStack(alignment: .leading, spacing: 12) {
                                        ForEach(future) { day in
                                            VStack(alignment: .leading, spacing: 5) {
                                                Text("\(RevisionPlanner.isoDay(day.day)) · \(day.total) 分钟")
                                                    .font(.subheadline.weight(.semibold)).monospacedDigit()
                                                ForEach(day.chunks) { chunk in
                                                    Text("\(chunk.course) · \(chunk.title) · \(chunk.minutes) 分钟")
                                                        .font(.caption).foregroundStyle(.secondary)
                                                }
                                            }
                                        }
                                    }
                                    .padding(.top, 8)
                                }
                                .font(.subheadline.weight(.semibold))
                            }

                            if !allocation.unallocated.isEmpty {
                                VStack(alignment: .leading, spacing: 5) {
                                    Label("尚未安排的任务", systemImage: "clock.badge.exclamationmark")
                                        .font(.subheadline.weight(.semibold))
                                    ForEach(allocation.unallocated) { item in
                                        Text("\(item.course) · \(item.minutes) 分钟 · \(item.reason == "unknown-time" ? "考试日期待定" : "当前预算或截止时间不足")")
                                            .font(.caption)
                                    }
                                }
                                .foregroundStyle(.orange)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(Color.orange.opacity(0.09), in: RoundedRectangle(cornerRadius: 12))
                            }

                            Divider()
                            Text("各科复习任务").font(.headline)
                            ForEach(entries) { exam in
                                course(exam, plan: plan)
                            }
                            let archived = plan.exams.keys.filter { key in !entries.contains(where: { $0.id == key }) }.count
                            if archived > 0 {
                                Text("已保留 \(archived) 门历史或暂未公布考试的任务记录。")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    if let error {
                        HStack {
                            Text(error).font(.caption).foregroundStyle(.red)
                            Spacer()
                            Button("重新读取") { reload() }.font(.caption.weight(.semibold))
                        }
                    }
                }
            }
        }
        .onAppear { reload() }
        .sheet(item: $editing) { edit in
            RevisionTaskEditor(title: edit.task?.title ?? "", minutes: edit.task?.minutes ?? 30, isNew: edit.task == nil) { title, minutes in
                if let task = edit.task {
                    return mutate(.edit(edit.exam, task.id, title, minutes))
                }
                return mutate(.add(edit.exam, title))
            }
        }
    }

    private func metric(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.caption).foregroundStyle(.secondary)
            Text(value).font(.title3.monospacedDigit().weight(.semibold)).foregroundStyle(.primary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12))
        .accessibilityElement(children: .combine)
    }

    private func course(_ exam: RevisionExam, plan: RevisionPlan) -> some View {
        let tasks = RevisionPlanner.tasks(plan, exam)
        let current = tasks.reduce(0) { $0 + $1.done }, total = tasks.reduce(0) { $0 + $1.minutes }
        return DisclosureGroup(isExpanded: Binding(get: { openCourses.contains(exam.id) }, set: { value in
            if value { openCourses.insert(exam.id) } else { openCourses.remove(exam.id) }
        })) {
            VStack(alignment: .leading, spacing: 12) {
                Text(exam.timeLabel).font(.caption).foregroundStyle(.secondary)
                if let credit = exam.credit {
                    Text("学分 \(credit.formatted())").font(.caption).foregroundStyle(.secondary)
                }
                if !exam.assessment.isEmpty {
                    Text(exam.assessment).font(.caption).foregroundStyle(.secondary)
                }
                if total > 0 { ProgressView(value: Double(current), total: Double(total)).tint(AppTheme.brand) }
                ForEach(tasks) { task in
                    HStack(spacing: 10) {
                        Button {
                            mutate(.checked(exam, task.id, task.done != task.minutes))
                        } label: {
                            Image(systemName: task.done == task.minutes ? "checkmark.circle.fill" : "circle")
                                .font(.title3)
                                .foregroundStyle(task.done == task.minutes ? AppTheme.brand : Color.secondary)
                                .frame(minWidth: 30, minHeight: 32)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel((task.done == task.minutes ? "取消完成" : "标记完成") + task.title)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(task.title).font(.subheadline).strikethrough(task.done == task.minutes)
                            Text("\(task.done) / \(task.minutes) 分钟").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
                        }
                        Spacer(minLength: 0)
                        Menu {
                            Button("编辑任务", systemImage: "pencil") { editing = TaskEdit(exam: exam, task: task) }
                            Button(role: .destructive) { mutate(.delete(exam, task.id)) } label: {
                                Label("删除任务", systemImage: "trash")
                            }
                        } label: {
                            Image(systemName: "ellipsis.circle").font(.title3).padding(.vertical, 5)
                        }
                        .accessibilityLabel(task.title + "任务操作")
                    }
                }
                if tasks.count < 30 {
                    Button {
                        editing = TaskEdit(exam: exam, task: nil)
                    } label: {
                        Label("新增任务", systemImage: "plus.circle").font(.subheadline.weight(.semibold))
                    }
                }
            }
            .padding(.top, 8)
        } label: {
            VStack(alignment: .leading, spacing: 4) {
                Text(exam.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                Text("\(current) / \(total) 分钟").font(.caption.monospacedDigit()).foregroundStyle(.secondary)
            }
        }
        .padding(.vertical, 4)
    }

    private func reload() {
        guard Self.hasVerifiedExamSource(app, owner: owner) else { plan = nil; return }
        do { plan = try store.load(owner); error = nil }
        catch { plan = nil; self.error = error.localizedDescription }
    }

    @discardableResult private func mutate(_ change: RevisionChange) -> Bool {
        guard Self.hasVerifiedExamSource(app, owner: owner), plan != nil else { return false }
        do { plan = try store.update(owner, action: change); error = nil; return true }
        catch { self.error = error.localizedDescription; return false }
    }
}

private struct RevisionTaskEditor: View {
    @Environment(\.dismiss) private var dismiss
    @State var title: String
    @State var minutes: Int
    let isNew: Bool
    let save: (String, Int) -> Bool

    var body: some View {
        NavigationStack {
            Form {
                Section("复习内容") {
                    TextField("任务名称", text: $title)
                    if !isNew {
                        Stepper("\(minutes) 分钟", value: $minutes, in: 5...720, step: 5)
                    } else {
                        Text("初始30分钟，添加后可调整。").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .navigationTitle(isNew ? "新增任务" : "编辑任务")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") { if save(title, minutes) { dismiss() } }
                        .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}
