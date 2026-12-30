import SwiftUI

struct CourseDetailContent: View {
    @EnvironmentObject var app: AppState

    let cell: TimetableCell
    let week: Int
    var onClose: (() -> Void)? = nil
    var onEditCustom: ((CustomCourseEntry) -> Void)? = nil
    var onReschedule: ((TimetableCell) -> Void)? = nil
    @State private var openedScope: TimetableAcademicScope?
    @State private var didCaptureScope = false
    @State private var updateError = ""

    private var canUpdate: Bool {
        openedScope != nil && openedScope == app.timetableEditingScope
    }

    private func update(_ mutate: (inout TimetableOverridesPayload) -> Void) {
        if app.updateTimetableOverrides(expected: openedScope, mutate) { onClose?() }
        else { updateError = app.lastError }
    }

    private var weekActive: Bool {
        cell.isCustomCourse || cell.isRescheduled || TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week)
    }

    var body: some View {
        let range = TimetableLogic.slotTimeRange(for: cell)
        let color = AppTheme.courseColor(cell.courseName)
        List {
            Section {
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 6) {
                        StatusPill(
                            text: cell.isMovedOut ? "已调出" : (cell.isCancelled ? "已停课" : (weekActive ? "第 \(week) 周开设" : "非本周课程")),
                            color: cell.isCancelled ? .red : (weekActive ? color : .secondary)
                        )
                        if cell.isExam {
                            StatusPill(text: cell.examProperty.ifEmpty("考试"), color: .orange)
                        } else if cell.isCustomCourse {
                            StatusPill(text: cell.customCategory == "lab" ? "实验课" : "自定义", color: .teal)
                        } else if cell.isRescheduled {
                            StatusPill(text: "已调课", color: .purple)
                        }
                    }

                    Text(cell.courseName)
                        .font(.title2.bold())
                        .strikethrough(cell.isMovedOut)

                    HStack(spacing: 14) {
                        Label(cell.location.ifEmpty("地点待定"), systemImage: "mappin.and.ellipse")
                        Label(cell.teacher.ifEmpty("—"), systemImage: "person")
                    }
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)
            }

            Section("课程安排") {
                LabeledContent("上课周次", value: cell.weeks.ifEmpty("全周"))
                LabeledContent("节次时间", value: "\(TimetableLogic.dayNames[max(0, min(6, cell.day - 1))]) 第\(cell.sectionIndex)大节 · \(range.start)-\(range.end)")
                if let credit = cell.credit, !cell.isCustomCourse {
                    LabeledContent("学分", value: formatCleanNumber(credit))
                }
                if cell.isMovedOut && !cell.movedToLabel.isEmpty {
                    LabeledContent("已调至", value: cell.movedToLabel)
                }
                if cell.isRescheduled && !cell.originSummary.isEmpty {
                    LabeledContent("原排课", value: cell.originSummary)
                }
                if !cell.hoursType.isEmpty {
                    LabeledContent("课程类型", value: cell.hoursType)
                }
                if !cell.note.isEmpty {
                    LabeledContent("备注", value: cell.note)
                }
            }

            if !cell.isExam {
                Section("快捷操作") {
                    if cell.isCustomCourse,
                       let entry = app.overrides.customCourses.first(where: { $0.id == cell.id }) {
                        Button {
                            onClose?()
                            onEditCustom?(entry)
                        } label: {
                            Label("编辑课程", systemImage: "pencil")
                        }
                        Button(role: .destructive) {
                            update { $0.customCourses.removeAll { $0.id == cell.id } }
                        } label: {
                            Label("删除课程", systemImage: "trash")
                        }
                    } else if cell.isRescheduled {
                        Button {
                            onClose?()
                            onReschedule?(cell)
                        } label: {
                            Label("修改调课", systemImage: "arrow.left.arrow.right")
                        }
                        Button(role: .destructive) {
                            update { $0.reschedules.removeAll { $0.id == cell.rescheduleId } }
                        } label: {
                            Label("还原原排课", systemImage: "arrow.counterclockwise")
                        }
                    } else if cell.isMovedOut {
                        Button(role: .destructive) {
                            update { $0.reschedules.removeAll { $0.cellId == cell.id && $0.week == week } }
                        } label: {
                            Label("取消本次调课并还原", systemImage: "arrow.counterclockwise")
                        }
                    } else if cell.isCancelled {
                        Button {
                            update { $0.cancelledCourses.removeAll { $0.id == cell.cancelledId } }
                        } label: {
                            Label("恢复本周上课", systemImage: "arrow.counterclockwise")
                        }
                    } else if weekActive {
                        Button {
                            onClose?()
                            onReschedule?(cell)
                        } label: {
                            Label("本周调课", systemImage: "arrow.left.arrow.right")
                        }
                        Button(role: .destructive) {
                            update { value in value.cancelledCourses.append(
                                CancelledCourseEntry(
                                    id: UUID().uuidString,
                                    cellId: cell.id,
                                    courseName: cell.courseName,
                                    week: week,
                                    originDay: cell.day,
                                    originSection: cell.sectionIndex,
                                    reason: "本周停课"
                                )
                            ) }
                        } label: {
                            Label("本周停课", systemImage: "eye.slash")
                        }
                    }
                }
                .disabled(!canUpdate)
                if !canUpdate || !updateError.isEmpty {
                    Section {
                        Text(updateError.isEmpty ? "同步当前学期课表后，即可调课、停课或编辑课程。" : updateError)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .onAppear {
            if !didCaptureScope {
                openedScope = app.timetableEditingScope
                didCaptureScope = true
            }
        }
    }
}

struct CourseDetailSheet: View {
    @Environment(\.dismiss) private var dismiss

    let cell: TimetableCell
    let week: Int
    var onEditCustom: ((CustomCourseEntry) -> Void)? = nil
    var onReschedule: ((TimetableCell) -> Void)? = nil

    var body: some View {
        NavigationStack {
            CourseDetailContent(
                cell: cell,
                week: week,
                onClose: { dismiss() },
                onEditCustom: onEditCustom,
                onReschedule: onReschedule
            )
            .navigationTitle("课程详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}

struct UnarrangedDetailSheet: View {
    @Environment(\.dismiss) private var dismiss
    let item: UnarrangedCourse
    var onSchedule: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        StatusPill(text: "未排课课程", color: .orange)
                        Text(item.courseName)
                            .font(.title3.bold())
                        HStack(spacing: 12) {
                            if !item.location.isEmpty {
                                Label(item.location, systemImage: "mappin.and.ellipse")
                            }
                            if !item.teacher.isEmpty {
                                Label(item.teacher, systemImage: "person")
                            }
                        }
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 4)
                }

                Section("排课信息") {
                    LabeledContent("教学周次", value: item.weeks.ifEmpty("待定"))
                    LabeledContent("教学班级", value: item.mergeClass.ifEmpty("—"))
                    LabeledContent("排课提示", value: item.day.ifEmpty("需手动排入课表"))
                    LabeledContent("课程编号", value: item.courseId.ifEmpty("—"))
                }

                Section {
                    Button {
                        dismiss()
                        onSchedule()
                    } label: {
                        Label("排入课表", systemImage: "calendar.badge.plus")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .listRowBackground(Color.clear)
                }
            }
            .navigationTitle("未排课详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
        .adaptiveSheetSizing(.form)
    }
}

struct CustomCourseEditorSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss

    var editingEntry: CustomCourseEntry? = nil
    var prefillName: String = ""
    var prefillTeacher: String = ""
    var prefillLocation: String = ""
    var initialWeek: Int = 1
    var initialDay: Int = 1
    var initialSection: Int = 1
    var expectedScope: TimetableAcademicScope? = nil

    @State private var category = "lab"
    @State private var name = ""
    @State private var location = ""
    @State private var teacher = ""
    @State private var note = ""
    @State private var week = 1
    @State private var day = 1
    @State private var timeMode = 0 // 0 = slot, 1 = custom
    @State private var section = 1
    @State private var startDate = Date()
    @State private var endDate = Date()
    @State private var validationError = ""

    private static let timeFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "HH:mm"
        return f
    }()

    private var suggestions: [(name: String, teacher: String)] {
        var seen = Set<String>()
        var list: [(String, String)] = []
        for item in app.timetable.unarranged {
            if seen.insert(item.courseName).inserted {
                list.append((item.courseName, item.teacher))
            }
        }
        for c in app.courses {
            if seen.insert(c.courseName).inserted {
                list.append((c.courseName, c.teacher))
            }
        }
        return Array(list.prefix(8))
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("类型") {
                    Picker("课程类型", selection: $category) {
                        Label("实验课", systemImage: "flask").tag("lab")
                        Label("自定义课程", systemImage: "calendar.badge.plus").tag("custom")
                    }
                    .pickerStyle(.segmented)
                }

                if editingEntry == nil && !suggestions.isEmpty {
                    Section("快速填入") {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(suggestions, id: \.name) { item in
                                    Button(item.name) {
                                        name = item.name
                                        if teacher.isEmpty { teacher = item.teacher }
                                    }
                                    .buttonStyle(.bordered)
                                    .controlSize(.small)
                                }
                            }
                        }
                    }
                }

                Section("基本信息") {
                    TextField(category == "lab" ? "实验名称 *" : "课程名称 *", text: $name)
                    TextField(category == "lab" ? "实验室 / 教室" : "上课地点", text: $location)
                    TextField("指导教师", text: $teacher)
                    TextField("备注 / 分组", text: $note)
                }

                Section("时间安排") {
                    Picker("教学周", selection: $week) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text("第 \(w) 周").tag(w)
                        }
                    }
                    Picker("星期", selection: $day) {
                        ForEach(1...7, id: \.self) { d in
                            Text(TimetableLogic.dayNames[d - 1]).tag(d)
                        }
                    }
                    Picker("时间方式", selection: $timeMode) {
                        Text("按节次").tag(0)
                        Text("自定义时间").tag(1)
                    }
                    .pickerStyle(.segmented)

                    if timeMode == 0 {
                        Picker("大节", selection: $section) {
                            ForEach(TimetableLogic.combineSlots) { slot in
                                Text("第\(slot.period)大节（\(slot.start)-\(slot.end)）").tag(slot.period)
                            }
                        }
                    } else {
                        DatePicker("开始时间", selection: $startDate, displayedComponents: .hourAndMinute)
                        DatePicker("结束时间", selection: $endDate, displayedComponents: .hourAndMinute)
                        let sText = Self.timeFormatter.string(from: startDate)
                        let eText = Self.timeFormatter.string(from: endDate)
                        Text("将停靠在第 \(TimetableLogic.nearestCombineSection(for: sText)) 大节格，并显示 \(sText)-\(eText)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                if expectedScope == nil || expectedScope != app.timetableEditingScope || !validationError.isEmpty {
                    Section {
                        Text(validationError.isEmpty ? "当前学期已变化或尚未完成同步，请同步后重新打开编辑窗口。" : validationError)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }

                if let editingEntry {
                    Section {
                        Button("删除此课程", role: .destructive) {
                            if app.updateTimetableOverrides(expected: expectedScope, { $0.customCourses.removeAll { $0.id == editingEntry.id } }) {
                                dismiss()
                            } else { validationError = app.lastError }
                        }
                    }
                }
            }
            .navigationTitle(editingEntry == nil ? "添加实验 / 自定义课程" : "编辑实验 / 自定义课程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(editingEntry == nil ? "添加" : "保存") { save() }
                        .disabled(expectedScope == nil || expectedScope != app.timetableEditingScope)
                }
            }
            .onAppear { setupInitialValues() }
        }
        .adaptiveSheetSizing(.form)
    }

    private func setupInitialValues() {
        if let entry = editingEntry {
            category = entry.category
            name = entry.courseName
            location = entry.location
            teacher = entry.teacher
            note = entry.note
            day = entry.day
            section = entry.sectionIndex
            week = Int(entry.weeks.firstMatch(#"\d+"#) ?? "") ?? initialWeek
            if !entry.startTime.isEmpty && !entry.endTime.isEmpty,
               let s = Self.timeFormatter.date(from: entry.startTime),
               let e = Self.timeFormatter.date(from: entry.endTime) {
                timeMode = 1
                startDate = s
                endDate = e
            }
        } else {
            name = prefillName
            teacher = prefillTeacher
            location = prefillLocation
            week = initialWeek
            day = initialDay
            section = max(1, min(6, initialSection))
            let slot = TimetableLogic.combineSlot(for: section)
            startDate = Self.timeFormatter.date(from: slot.start) ?? Date()
            endDate = Self.timeFormatter.date(from: slot.end) ?? Date()
        }
    }

    private func save() {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            validationError = "请填写实验或课程名称"
            return
        }
        var startStr = ""
        var endStr = ""
        var finalSection = section
        if timeMode == 1 {
            startStr = Self.timeFormatter.string(from: startDate)
            endStr = Self.timeFormatter.string(from: endDate)
            guard let sm = TimetableLogic.minutes(from: startStr),
                  let em = TimetableLogic.minutes(from: endStr), em > sm else {
                validationError = "结束时间必须晚于开始时间"
                return
            }
            finalSection = TimetableLogic.nearestCombineSection(for: startStr)
        }
        let entry = CustomCourseEntry(
            id: editingEntry?.id ?? UUID().uuidString,
            courseName: trimmed,
            location: location.trimmingCharacters(in: .whitespacesAndNewlines),
            teacher: teacher.trimmingCharacters(in: .whitespacesAndNewlines),
            day: day,
            sectionIndex: finalSection,
            weeks: "第\(week)周",
            category: category,
            note: note.trimmingCharacters(in: .whitespacesAndNewlines),
            startTime: startStr,
            endTime: endStr,
            slotType: "combine",
            span: 1
        )
        guard app.updateTimetableOverrides(expected: expectedScope, { value in
            if let idx = value.customCourses.firstIndex(where: { $0.id == entry.id }) {
                value.customCourses[idx] = entry
            } else {
                value.customCourses.append(entry)
            }
        }) else {
            validationError = app.lastError
            return
        }
        dismiss()
    }
}

struct RescheduleCourseSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss

    let cell: TimetableCell
    let originWeek: Int
    var presetDay: Int? = nil
    var presetSection: Int? = nil
    var expectedScope: TimetableAcademicScope? = nil

    @State private var updateError = ""
    @State private var targetWeek = 1
    @State private var targetDay = 1
    @State private var targetSection = 1
    @State private var newLocation = ""
    @State private var newTeacher = ""
    @State private var note = ""

    private var existingEntry: TimetableRescheduleEntry? {
        guard cell.isRescheduled else { return nil }
        return app.overrides.reschedules.first { $0.id == cell.rescheduleId }
    }

    private var originDay: Int { existingEntry?.fromDay ?? cell.day }
    private var originSection: Int { existingEntry?.fromSection ?? cell.sectionIndex }
    private var baseOriginWeek: Int { existingEntry?.week ?? originWeek }
    private var targetCellId: String { existingEntry?.cellId ?? cell.id }

    private var isSameSlot: Bool {
        targetWeek == baseOriginWeek && targetDay == originDay && targetSection == originSection && newLocation.trimmingCharacters(in: .whitespaces).isEmpty
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("原排课") {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(cell.courseName).font(.headline)
                            Spacer()
                            StatusPill(
                                text: targetWeek == baseOriginWeek ? "第 \(baseOriginWeek) 周" : "第 \(baseOriginWeek) → \(targetWeek) 周",
                                color: AppTheme.brand
                            )
                        }
                        Text("第 \(baseOriginWeek) 周 \(TimetableLogic.dayNames[max(0, min(6, originDay - 1))]) 第\(originSection)大节 · \(cell.location.ifEmpty("地点待定"))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                Section("调整至") {
                    Picker("目标教学周", selection: $targetWeek) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text(w == baseOriginWeek ? "第 \(w) 周（原）" : "第 \(w) 周").tag(w)
                        }
                    }
                    Picker("目标星期", selection: $targetDay) {
                        ForEach(1...7, id: \.self) { d in
                            Text(TimetableLogic.dayNames[d - 1]).tag(d)
                        }
                    }
                    Picker("目标节次", selection: $targetSection) {
                        ForEach(TimetableLogic.combineSlots) { slot in
                            Text("第\(slot.period)大节（\(slot.start)-\(slot.end)）").tag(slot.period)
                        }
                    }
                }

                Section("可选变更") {
                    TextField("调整后教室（留空保持不变）", text: $newLocation)
                    TextField("任课教师（留空保持不变）", text: $newTeacher)
                    TextField("调课备注", text: $note)
                }

                if expectedScope == nil || expectedScope != app.timetableEditingScope || !updateError.isEmpty {
                    Section {
                        Text(updateError.isEmpty ? "当前学期已变化或尚未完成同步，请同步后重新打开编辑窗口。" : updateError)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                if isSameSlot {
                    Section {
                        Text("调整后的时间或教室必须与原有安排不同。")
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }

                if let existingEntry {
                    Section {
                        Button("还原原排课", role: .destructive) {
                            if app.updateTimetableOverrides(expected: expectedScope, { $0.reschedules.removeAll { $0.id == existingEntry.id } }) {
                                dismiss()
                            } else { updateError = app.lastError }
                        }
                    }
                }
            }
            .navigationTitle(existingEntry == nil ? "确认临时调课" : "修改临时调课")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("确认调课") { save() }
                        .disabled(isSameSlot || expectedScope == nil || expectedScope != app.timetableEditingScope)
                }
            }
            .onAppear {
                if let existing = existingEntry {
                    targetWeek = existing.effectiveTargetWeek
                    targetDay = existing.toDay
                    targetSection = existing.toSection
                    newLocation = existing.newLocation ?? ""
                    newTeacher = existing.newTeacher ?? ""
                    note = existing.note ?? ""
                } else {
                    targetWeek = originWeek
                    targetDay = presetDay ?? cell.day
                    targetSection = presetSection ?? cell.sectionIndex
                }
            }
        }
        .adaptiveSheetSizing(.form)
    }

    private func save() {
        let entry = TimetableRescheduleEntry(
            id: existingEntry?.id ?? UUID().uuidString,
            cellId: targetCellId,
            courseName: cell.courseName,
            fromDay: originDay,
            fromSection: originSection,
            toDay: targetDay,
            toSection: targetSection,
            week: baseOriginWeek,
            targetWeek: targetWeek,
            newLocation: newLocation.trimmedNonEmpty,
            newTeacher: newTeacher.trimmedNonEmpty,
            note: note.trimmedNonEmpty
        )
        guard app.updateTimetableOverrides(expected: expectedScope, { value in
            if let idx = value.reschedules.firstIndex(where: { $0.id == entry.id }) {
                value.reschedules[idx] = entry
            } else {
                value.reschedules.append(entry)
            }
        }) else {
            updateError = app.lastError
            return
        }
        app.rescheduleMode = false
        dismiss()
    }
}
