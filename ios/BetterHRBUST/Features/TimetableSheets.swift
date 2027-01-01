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
                            text: cell.isMovedOut ? L10n.t("已调出", "Moved Out") : (cell.isCancelled ? L10n.t("已停课", "Cancelled") : (weekActive ? (L10n.isEnglish ? "Week \(week)" : "第 \(week) 周开设") : L10n.t("非本周课程", "Not This Week"))),
                            color: cell.isCancelled ? .red : (weekActive ? color : .secondary)
                        )
                        if cell.isExam {
                            StatusPill(text: cell.examProperty.ifEmpty(L10n.t("考试", "Exam")), color: .orange)
                        } else if cell.isCustomCourse {
                            StatusPill(text: cell.customCategory == "lab" ? L10n.t("实验课", "Lab") : L10n.t("自定义", "Custom"), color: .teal)
                        } else if cell.isRescheduled {
                            StatusPill(text: L10n.t("已调课", "Moved"), color: .purple)
                        }
                    }

                    Text(cell.courseName)
                        .font(.title2.bold())
                        .strikethrough(cell.isMovedOut)

                    HStack(spacing: 14) {
                        Label(cell.location.ifEmpty(L10n.t("地点待定", "Room TBD")), systemImage: "mappin.and.ellipse")
                        Label(cell.teacher.ifEmpty("—"), systemImage: "person")
                    }
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)
            }

            Section(cell.isExam ? L10n.t("考试安排", "Exam Details") : L10n.t("课程安排", "Schedule")) {
                if cell.isExam {
                    LabeledContent(L10n.t("考试时间", "Exam Time"), value: cell.examTimeText.ifEmpty(cell.customStartTime.isEmpty ? L10n.t("时间待定", "Time TBD") : "\(range.start)–\(range.end)"))
                    if !cell.examProperty.isEmpty {
                        LabeledContent(L10n.t("考试性质", "Exam Type"), value: cell.examProperty)
                    }
                    LabeledContent(L10n.t("所在周次", "Week"), value: cell.weeks.ifEmpty(L10n.weekLabel(week)))
                } else {
                    LabeledContent(L10n.t("上课周次", "Weeks"), value: cell.weeks.ifEmpty(L10n.t("全周", "All Weeks")))
                    LabeledContent(L10n.t("节次时间", "Time & Block"), value: "\(L10n.weekdayShort(cell.day)) \(L10n.blockLabel(cell.sectionIndex)) · \(range.start)–\(range.end)")
                }
                if let credit = cell.credit, !cell.isCustomCourse {
                    LabeledContent(L10n.t("学分", "Credits"), value: formatCleanNumber(credit))
                }
                if !cell.isCustomCourse {
                    let examWay = lookupCourseExamWay(
                        courseName: cell.courseName,
                        courseSeq: cell.courseSeq,
                        courseId: cell.courseId,
                        courses: app.courses
                    )
                    if !examWay.isEmpty {
                        LabeledContent(L10n.t("考核方式", "Assessment"), value: examWay)
                    }
                }
                if cell.isMovedOut && !cell.movedToLabel.isEmpty {
                    LabeledContent(L10n.t("已调至", "Moved To"), value: cell.movedToLabel)
                }
                if cell.isRescheduled && !cell.originSummary.isEmpty {
                    LabeledContent(L10n.t("原排课", "Original Slot"), value: cell.originSummary)
                }
                if !cell.hoursType.isEmpty {
                    LabeledContent(L10n.t("课程类型", "Course Type"), value: cell.hoursType == "实验" ? L10n.t("实验", "Lab") : (cell.hoursType == "自定" ? L10n.t("自定", "Custom") : cell.hoursType))
                }
                if !cell.note.isEmpty {
                    LabeledContent(L10n.t("备注", "Note"), value: cell.note)
                }
            }

            if !cell.isExam {
                Section(L10n.t("快捷操作", "Quick Actions")) {
                    if cell.isCustomCourse,
                       let entry = app.overrides.customCourses.first(where: { $0.id == cell.id }) {
                        Button {
                            onClose?()
                            onEditCustom?(entry)
                        } label: {
                            Label(L10n.t("编辑课程", "Edit Class"), systemImage: "pencil")
                        }
                        Button(role: .destructive) {
                            update { $0.customCourses.removeAll { $0.id == cell.id } }
                        } label: {
                            Label(L10n.t("删除课程", "Delete Class"), systemImage: "trash")
                        }
                    } else if cell.isRescheduled {
                        Button {
                            onClose?()
                            onReschedule?(cell)
                        } label: {
                            Label(L10n.t("修改调课", "Edit Reschedule"), systemImage: "arrow.left.arrow.right")
                        }
                        Button(role: .destructive) {
                            update { $0.reschedules.removeAll { $0.id == cell.rescheduleId } }
                        } label: {
                            Label(L10n.t("还原原排课", "Restore Original"), systemImage: "arrow.counterclockwise")
                        }
                    } else if cell.isMovedOut {
                        Button(role: .destructive) {
                            update { $0.reschedules.removeAll { $0.cellId == cell.id && $0.week == week } }
                        } label: {
                            Label(L10n.t("取消本次调课并还原", "Undo Reschedule"), systemImage: "arrow.counterclockwise")
                        }
                    } else if cell.isCancelled {
                        Button {
                            update { $0.cancelledCourses.removeAll { $0.id == cell.cancelledId } }
                        } label: {
                            Label(L10n.t("恢复本周上课", "Restore This Week"), systemImage: "arrow.counterclockwise")
                        }
                    } else if weekActive {
                        Button {
                            onClose?()
                            onReschedule?(cell)
                        } label: {
                            Label(L10n.t("本周调课", "Reschedule This Week"), systemImage: "arrow.left.arrow.right")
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
                            Label(L10n.t("本周停课", "Cancel This Week"), systemImage: "eye.slash")
                        }
                    }
                }
                .disabled(!canUpdate)
                if !canUpdate || !updateError.isEmpty {
                    Section {
                        Text(updateError.isEmpty ? L10n.t("同步当前学期课表后，即可调课、停课或编辑课程。", "Sync this term's schedule to reschedule, cancel, or edit classes.") : updateError)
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
            .navigationTitle(L10n.t("课程详情", "Course Details"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("完成", "Done")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}

private func lookupCourseExamWay(
    courseName: String,
    courseSeq: String,
    courseId: String,
    courses: [CurrentCourseItem]
) -> String {
    guard !courses.isEmpty else { return "" }
    let name = courseName.trimmingCharacters(in: .whitespacesAndNewlines)
    let seq = courseSeq.trimmingCharacters(in: .whitespacesAndNewlines)
    let id = courseId.trimmingCharacters(in: .whitespacesAndNewlines)

    var byKey = Set<String>()
    var byID = Set<String>()
    var byName = Set<String>()
    for c in courses {
        let way = c.examWay.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !way.isEmpty else { continue }
        let cn = c.courseName.trimmingCharacters(in: .whitespacesAndNewlines)
        let cs = c.courseSeq.trimmingCharacters(in: .whitespacesAndNewlines)
        let cid = c.courseId.trimmingCharacters(in: .whitespacesAndNewlines)
        if cn == name && cs == seq { byKey.insert(way) }
        if !id.isEmpty && cid == id { byID.insert(way) }
        if cn == name { byName.insert(way) }
    }
    if byKey.count == 1, let only = byKey.first { return only }
    if byID.count == 1, let only = byID.first { return only }
    if seq.isEmpty && byName.count == 1, let only = byName.first { return only }
    return ""
}

struct UnarrangedDetailSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    let item: UnarrangedCourse
    var onSchedule: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        StatusPill(text: L10n.t("未排课课程", "Unscheduled"), color: .orange)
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

                Section(L10n.t("排课信息", "Course Info")) {
                    LabeledContent(L10n.t("教学周次", "Weeks"), value: item.weeks.ifEmpty(L10n.t("待定", "TBD")))
                    let examWay = lookupCourseExamWay(
                        courseName: item.courseName,
                        courseSeq: item.courseSeq,
                        courseId: item.courseId,
                        courses: app.courses
                    )
                    if !examWay.isEmpty {
                        LabeledContent(L10n.t("考核方式", "Assessment"), value: examWay)
                    }
                    LabeledContent(L10n.t("教学班级", "Class Group"), value: item.mergeClass.ifEmpty("—"))
                    LabeledContent(L10n.t("排课提示", "Note"), value: item.day.ifEmpty(L10n.t("需手动排入课表", "Add manually")))
                    LabeledContent(L10n.t("课程编号", "Course Code"), value: item.courseId.ifEmpty("—"))
                }

                Section {
                    Button {
                        dismiss()
                        onSchedule()
                    } label: {
                        Label(L10n.t("排入课表", "Add to Schedule"), systemImage: "calendar.badge.plus")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .listRowBackground(Color.clear)
                }
            }
            .navigationTitle(L10n.t("未排课详情", "Unscheduled Course"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("关闭", "Close")) { dismiss() }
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
                Section(L10n.t("类型", "Type")) {
                    Picker(L10n.t("课程类型", "Category"), selection: $category) {
                        Label(L10n.t("实验课", "Lab"), systemImage: "flask").tag("lab")
                        Label(L10n.t("自定义课程", "Custom Class"), systemImage: "calendar.badge.plus").tag("custom")
                    }
                    .pickerStyle(.segmented)
                }

                if editingEntry == nil && !suggestions.isEmpty {
                    Section(L10n.t("快速填入", "Quick Fill")) {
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

                Section(L10n.t("基本信息", "Details")) {
                    TextField(category == "lab" ? L10n.t("实验名称 *", "Lab Name *") : L10n.t("课程名称 *", "Class Name *"), text: $name)
                    TextField(category == "lab" ? L10n.t("实验室 / 教室", "Lab / Room") : L10n.t("上课地点", "Location"), text: $location)
                    TextField(L10n.t("指导教师", "Instructor"), text: $teacher)
                    TextField(L10n.t("备注 / 分组", "Note / Group"), text: $note)
                }

                Section(L10n.t("时间安排", "Time")) {
                    Picker(L10n.t("教学周", "Week"), selection: $week) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text(L10n.weekLabel(w)).tag(w)
                        }
                    }
                    Picker(L10n.t("星期", "Day"), selection: $day) {
                        ForEach(1...7, id: \.self) { d in
                            Text(L10n.weekdayShort(d)).tag(d)
                        }
                    }
                    Picker(L10n.t("时间方式", "Time Mode"), selection: $timeMode) {
                        Text(L10n.t("按节次", "By Block")).tag(0)
                        Text(L10n.t("自定义时间", "Custom Time")).tag(1)
                    }
                    .pickerStyle(.segmented)

                    if timeMode == 0 {
                        Picker(L10n.t("大节", "Block"), selection: $section) {
                            ForEach(TimetableLogic.combineSlots) { slot in
                                Text(L10n.isEnglish ? "\(L10n.blockLabel(slot.period)) (\(slot.start)–\(slot.end))" : "第\(slot.period)大节（\(slot.start)-\(slot.end)）").tag(slot.period)
                            }
                        }
                    } else {
                        DatePicker(L10n.t("开始时间", "Start"), selection: $startDate, displayedComponents: .hourAndMinute)
                        DatePicker(L10n.t("结束时间", "End"), selection: $endDate, displayedComponents: .hourAndMinute)
                        let sText = Self.timeFormatter.string(from: startDate)
                        let eText = Self.timeFormatter.string(from: endDate)
                        Text(L10n.isEnglish ? "Snaps to \(L10n.blockLabel(TimetableLogic.nearestCombineSection(for: sText))) and shows \(sText)–\(eText)" : "将停靠在第 \(TimetableLogic.nearestCombineSection(for: sText)) 大节格，并显示 \(sText)-\(eText)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                if expectedScope == nil || expectedScope != app.timetableEditingScope || !validationError.isEmpty {
                    Section {
                        Text(validationError.isEmpty ? L10n.t("当前学期已变化或尚未完成同步，请同步后重新打开编辑窗口。", "Term changed or not synced yet. Sync and reopen this editor.") : validationError)
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }

                if let editingEntry {
                    Section {
                        Button(L10n.t("删除此课程", "Delete Class"), role: .destructive) {
                            if app.updateTimetableOverrides(expected: expectedScope, { $0.customCourses.removeAll { $0.id == editingEntry.id } }) {
                                dismiss()
                            } else { validationError = app.lastError }
                        }
                    }
                }
            }
            .navigationTitle(editingEntry == nil ? L10n.t("添加实验 / 自定义课程", "Add Lab / Custom Class") : L10n.t("编辑实验 / 自定义课程", "Edit Lab / Custom Class"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("取消", "Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(editingEntry == nil ? L10n.t("添加", "Add") : L10n.t("保存", "Save")) { save() }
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
            validationError = L10n.t("请填写实验或课程名称", "Please enter a class name")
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
                validationError = L10n.t("结束时间必须晚于开始时间", "End time must be after start time")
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
                Section(L10n.t("原排课", "Original Slot")) {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack {
                            Text(cell.courseName).font(.headline)
                            Spacer()
                            StatusPill(
                                text: targetWeek == baseOriginWeek ? L10n.weekLabel(baseOriginWeek) : (L10n.isEnglish ? "W\(baseOriginWeek) → W\(targetWeek)" : "第 \(baseOriginWeek) → \(targetWeek) 周"),
                                color: AppTheme.brand
                            )
                        }
                        Text("\(L10n.weekLabel(baseOriginWeek)) · \(L10n.weekdayShort(originDay)) · \(L10n.blockLabel(originSection)) · \(cell.location.ifEmpty(L10n.t("地点待定", "Room TBD")))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }

                Section(L10n.t("调整至", "Move To")) {
                    Picker(L10n.t("目标教学周", "Target Week"), selection: $targetWeek) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text(w == baseOriginWeek ? (L10n.isEnglish ? "Week \(w) (Original)" : "第 \(w) 周（原）") : L10n.weekLabel(w)).tag(w)
                        }
                    }
                    Picker(L10n.t("目标星期", "Target Day"), selection: $targetDay) {
                        ForEach(1...7, id: \.self) { d in
                            Text(L10n.weekdayShort(d)).tag(d)
                        }
                    }
                    Picker(L10n.t("目标节次", "Target Block"), selection: $targetSection) {
                        ForEach(TimetableLogic.combineSlots) { slot in
                            Text(L10n.isEnglish ? "\(L10n.blockLabel(slot.period)) (\(slot.start)–\(slot.end))" : "第\(slot.period)大节（\(slot.start)-\(slot.end)）").tag(slot.period)
                        }
                    }
                }

                Section(L10n.t("可选变更", "Optional Changes")) {
                    TextField(L10n.t("调整后教室（留空保持不变）", "New room (blank to keep)"), text: $newLocation)
                    TextField(L10n.t("任课教师（留空保持不变）", "Instructor (blank to keep)"), text: $newTeacher)
                    TextField(L10n.t("调课备注", "Note"), text: $note)
                }

                if expectedScope == nil || expectedScope != app.timetableEditingScope || !updateError.isEmpty {
                    Section {
                        Text(updateError.isEmpty ? L10n.t("当前学期已变化或尚未完成同步，请同步后重新打开编辑窗口。", "Term changed or not synced yet. Sync and reopen this editor.") : updateError)
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                if isSameSlot {
                    Section {
                        Text(L10n.t("调整后的时间或教室必须与原有安排不同。", "The new time or room must differ from the original slot."))
                            .font(.caption)
                            .foregroundStyle(.red)
                    }
                }

                if let existingEntry {
                    Section {
                        Button(L10n.t("还原原排课", "Restore Original"), role: .destructive) {
                            if app.updateTimetableOverrides(expected: expectedScope, { $0.reschedules.removeAll { $0.id == existingEntry.id } }) {
                                dismiss()
                            } else { updateError = app.lastError }
                        }
                    }
                }
            }
            .navigationTitle(existingEntry == nil ? L10n.t("确认临时调课", "Confirm Reschedule") : L10n.t("修改临时调课", "Edit Reschedule"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("取消", "Cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("确认调课", "Confirm")) { save() }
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
