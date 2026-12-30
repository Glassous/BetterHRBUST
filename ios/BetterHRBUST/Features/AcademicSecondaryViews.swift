import Combine
import SwiftUI

// MARK: - ProgramView (培养方案)

struct ProgramView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var expandedIds: Set<String> = []

    private var passedKeys: Set<String> {
        Set(app.scores.filter { $0.passed && PlanGroupGaps.published($0) && !$0.courseId.isEmpty }
            .map { $0.courseId.trimmingCharacters(in:.whitespacesAndNewlines) })
    }

    private var extraCategories: [CreditCategory] {
        let groupNames = Set(app.curriculum.groups.map(\.name))
        return app.credits.categories.filter { !groupNames.contains($0.name) }
    }

    var body: some View {
        ScrollView {
            let checks = PlanGroupGaps.compare(app.curriculum.groups, app.scores, major: app.profile.major)
            VStack(alignment: .leading, spacing: 14) {
                if app.curriculum.groups.isEmpty {
                    GlassCard(padding: 24) {
                        VStack(spacing: 12) {
                            IconTile(systemImage: "list.bullet.rectangle", tint: AppTheme.brand, size: 48)
                            Text("暂无培养方案数据").font(.headline)
                            Text("请下拉刷新或点击下方按钮同步培养方案。")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Button {
                                Task { await app.syncAll(manual: true) }
                            } label: {
                                Label("立即同步", systemImage: "arrow.clockwise")
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    summaryCard
                    Text("课组要求（\(app.curriculum.groups.count)）")
                        .font(.headline)
                        .padding(.horizontal, 4)

                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 340, spacing: 12),
                        spacing: 12
                    ) {
                        ForEach(Array(app.curriculum.groups.enumerated()).filter { !PlanGroupGaps.isSummary($0.element) }, id: \.offset) { _, group in
                            groupCard(group, gap: checks[PlanGroupGaps.key(group)])
                        }
                    }

                    if !extraCategories.isEmpty {
                        Text("方案外学分")
                            .font(.headline)
                            .padding(.horizontal, 4)
                        LazyVGrid(
                            columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 300, spacing: 12),
                            spacing: 10
                        ) {
                            ForEach(extraCategories) { cat in
                                GlassCard(padding: 14, cornerRadius: 18) {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(cat.name).font(.subheadline.weight(.semibold))
                                            Text(cat.property.ifEmpty("任选")).font(.caption).foregroundStyle(.secondary)
                                        }
                                        Spacer()
                                        Text("\(formatCleanNumber(cat.earned)) 学分")
                                            .font(.headline)
                                            .foregroundStyle(AppTheme.brand)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("培养方案")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.syncAll(manual: true) }
    }

    private var summaryCard: some View {
        let credits = app.credits
        return TintedCard(tint: AppTheme.brand, padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("毕业学分进度").font(.subheadline.weight(.semibold))
                        Text("\(formatCleanNumber(credits.earnedTotal)) / \(credits.requiredTotal > 0 ? formatCleanNumber(credits.requiredTotal) : "待同步")")
                            .font(.title2.bold())
                    }
                    Spacer()
                    Text("\(credits.completionPercent)%")
                        .font(.largeTitle.monospacedDigit().bold())
                        .foregroundStyle(AppTheme.brand)
                }
                if !app.profile.major.isEmpty {
                    Text("\(app.profile.college) · \(app.profile.major)\(app.profile.grade.isEmpty ? "" : "（\(app.profile.grade)级）")")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                ProgressView(value: Double(credits.completionPercent), total: 100)
                    .tint(AppTheme.brand)
            }
        }
    }

    private func groupCard(_ group: CurriculumGroup, gap: VerifiedGroupGap?) -> some View {
        let statusText = gap?.state == "met" ? "课组达标" : (gap?.state == "gap" ? "修读中" : "待核对")
        let statusColor: Color = gap?.state == "met" ? AppTheme.emerald : .secondary
        let isExpanded = expandedIds.contains(PlanGroupGaps.key(group))

        return GlassCard(padding: 16, cornerRadius: 20) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 6) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(group.name).font(.headline)
                        HStack(spacing: 6) {
                            StatusPill(text: group.property.ifEmpty("必修"), color: AppTheme.brand)
                            StatusPill(text: statusText, color: statusColor)
                        }
                    }
                    Spacer()
                    if !group.courses.isEmpty {
                        Button {
                            if isExpanded { expandedIds.remove(PlanGroupGaps.key(group)) }
                            else { expandedIds.insert(PlanGroupGaps.key(group)) }
                        } label: {
                            Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(.secondary)
                                .padding(6)
                        }
                    }
                }

                Text(gap?.label ?? "暂无已公布成绩可核对")
                    .font(.subheadline.weight(.semibold))
                let codes = group.courses.map { $0.code.trimmingCharacters(in: .whitespacesAndNewlines) }
                let candidates = Set(codes).count
                let showChoice = GpaCalculator.isProfessionalElectiveGroup(group) && !codes.contains("") && candidates > group.requiredCourses
                let count = showChoice ? "\(candidates) 选 \(group.requiredCourses)" : "\(group.requiredCourses) 门"
                let targets: [String] = group.requirementsKnown == false ? [] : [group.requiredCredits > 0 ? "\(formatCleanNumber(group.requiredCredits)) 学分" : nil,
                               group.requiredCourses > 0 ? count : nil].compactMap { $0 }
                Text(targets.isEmpty ? "教务方案未列明学分或门数要求" : "课组要求：" + targets.joined(separator:" · "))
                    .font(.caption).foregroundStyle(.secondary)

                if isExpanded && !group.courses.isEmpty {
                    Divider()
                    VStack(spacing: 8) {
                        ForEach(group.courses) { course in
                            let passed = !course.code.isEmpty && passedKeys.contains(course.code.trimmingCharacters(in:.whitespacesAndNewlines))
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(course.name).font(.subheadline.weight(.medium))
                                    Text("\(course.code)\(course.hours > 0 ? " · \(course.hours) 学时" : "")")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    Text("\(formatCleanNumber(course.credit)) 学分")
                                        .font(.caption.weight(.semibold))
                                    StatusPill(text: passed ? "已通过" : (course.code.isEmpty ? "待核对课号" : "暂无通过记录"), color: passed ? AppTheme.emerald : .secondary)
                                }
                            }
                            .padding(8)
                            .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                } else if !group.courses.isEmpty {
                    Button(isExpanded ? "收起课组内课程" : "查看课组内课程（\(group.courses.count) 门）") {
                        expandedIds.insert(PlanGroupGaps.key(group))
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(AppTheme.brand)
                }
            }
        }
    }
}

// MARK: - ClassroomsView (自习空教室)

struct ClassroomsView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var area = "1"
    @State private var building = "x5"
    @State private var week = "17"
    @State private var day = "1"
    @State private var searchText = ""
    @State private var minSpan = 2
    @State private var onlyFree = false
    @State private var loading = false
    @State private var visibleLimit = 40
    @State private var slotRoomLimit = 30
    @State private var expandedRoom: String?

    private var currentBuildingName: String {
        app.classroomOptions.buildings.first { $0.value == building }?.label ?? building
    }

    private var isDefaultBuilding: Bool {
        app.defaultBuildingId == building && app.defaultAreaId == area
    }

    private var filteredRooms: [ClassroomRoom] {
        app.classroomRooms.filter { room in
            let matchText = searchText.isEmpty
                || room.name.localizedCaseInsensitiveContains(searchText)
                || room.roomType.localizedCaseInsensitiveContains(searchText)
            if !matchText { return false }
            if onlyFree {
                return !AcademicParsers.freeSlots(rooms: [room], day: Int(day) ?? 1, minSpan: minSpan).isEmpty
            }
            return true
        }
    }

    private var allDayFreeCount: Int {
        let d = Int(day) ?? 1
        return app.classroomRooms.filter { room in
            room.occupancy.filter { $0.day == d }.isEmpty
        }.count
    }

    private var studyableCount: Int {
        let d = Int(day) ?? 1
        return app.classroomRooms.filter { room in
            !AcademicParsers.freeSlots(rooms: [room], day: d, minSpan: 2).isEmpty
        }.count
    }

    var body: some View {
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (horizontalSizeClass == .regular && geo.size.width >= 820) || reserved.hasActiveDivision

            Group {
                if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1040 ? 400 : 350,
                        secondaryLeadingWhenSideBySide: true
                    ) {
                        ScrollView {
                            matrixCard(showPeriodNumbers: true)
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    } secondary: {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 14) {
                                filterCard
                                summaryBar
                                freeSlotsCard
                            }
                            .padding(16)
                            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    }
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            filterCard
                            summaryBar
                            matrixCard(showPeriodNumbers: horizontalSizeClass == .regular)
                            freeSlotsCard
                        }
                        .adaptiveReadableWidth(960)
                        .padding(16)
                        .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                    }
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .onChange(of: [area, building, week, day, searchText, String(minSpan), String(onlyFree)]) { _, _ in
            expandedRoom = nil
            slotRoomLimit = 30
        }
        .navigationTitle("自习空教室")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if !app.defaultAreaId.isEmpty { area = app.defaultAreaId }
            if !app.defaultBuildingId.isEmpty { building = app.defaultBuildingId }
            week = "\(app.currentWeek)"
            day = "\(TimetableLogic.todayDayOfWeek())"
            await query()
        }
    }

    @ViewBuilder
    private var summaryBar: some View {
        if !app.classroomRooms.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    StatusPill(text: currentBuildingName, color: AppTheme.brand)
                    StatusPill(text: "第 \(week) 周", color: .teal)
                    StatusPill(text: TimetableLogic.dayNames[max(0, min(6, (Int(day) ?? 1) - 1))], color: .indigo)
                    Text("共 \(app.classroomRooms.count) 间 · 整天无课 \(allDayFreeCount) · 连续空闲至少 2 节 \(studyableCount)")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal, 2)
        }
    }

    private var filterCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Picker("教学区", selection: $area) {
                        ForEach(app.classroomOptions.areas) { Text($0.label).tag($0.value) }
                    }
                    Spacer()
                    Picker("教学楼", selection: $building) {
                        ForEach(app.classroomOptions.buildings) { Text($0.label).tag($0.value) }
                    }
                    Button {
                        if isDefaultBuilding {
                            app.defaultAreaId = ""
                            app.defaultBuildingId = ""
                            app.defaultBuildingName = ""
                        } else {
                            app.defaultAreaId = area
                            app.defaultBuildingId = building
                            app.defaultBuildingName = currentBuildingName
                        }
                        app.persistPreferences()
                    } label: {
                        Image(systemName: isDefaultBuilding ? "star.fill" : "star")
                            .foregroundStyle(isDefaultBuilding ? .orange : .secondary)
                    }
                    .accessibilityLabel("设为默认教学楼")
                }

                HStack {
                    Picker("教学周", selection: $week) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text("第\(w)周").tag("\(w)")
                        }
                    }
                    Spacer()
                    Picker("星期", selection: $day) {
                        ForEach(1...7, id: \.self) { d in
                            Text(TimetableLogic.dayNames[d - 1]).tag("\(d)")
                        }
                    }
                }

                HStack(spacing: 10) {
                    Button {
                        Task { await query() }
                    } label: {
                        HStack(spacing: 6) {
                            if loading { ProgressView().tint(.white).controlSize(.small) }
                            Text("查询")
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)

                    Button("今天") {
                        week = "\(app.currentWeek)"
                        day = "\(TimetableLogic.todayDayOfWeek())"
                        Task { await query() }
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }
            }
        }
    }

    private func matrixCard(showPeriodNumbers: Bool) -> some View {
        let d = Int(day) ?? 1
        return GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("教室占用矩阵").font(.headline)
                    Spacer()
                    Text("绿: 空闲 · 红: 课程 · 橙: 考试")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                if loading {
                    ProgressView("正在读取教务排课…")
                        .frame(maxWidth: .infinity, minHeight: 80)
                } else if app.classroomRooms.isEmpty {
                    Text("选择教学区与教学楼后点击「查询」。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(app.classroomRooms.prefix(visibleLimit)) { room in
                        let occMap = Dictionary(grouping: room.occupancy.filter { $0.day == d }.flatMap { occ in
                            (occ.start..<(occ.start + occ.span)).map { ($0, occ.type) }
                        }, by: { $0.0 }).mapValues { $0.first?.1 ?? "occupied" }

                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text(room.name).font(.subheadline.weight(.semibold))
                                Spacer()
                                Text([room.roomType, room.seats > 0 ? "\(room.seats) 座" : ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                            }
                            HStack(spacing: 3) {
                                ForEach(1...12, id: \.self) { period in
                                    let kind = occMap[period]
                                    let color: Color = {
                                        switch kind {
                                        case "course": return .red.opacity(0.75)
                                        case "exam": return .orange.opacity(0.8)
                                        case "occupied": return AppTheme.brand.opacity(0.75)
                                        default: return AppTheme.emerald.opacity(0.32)
                                        }
                                    }()
                                    ZStack {
                                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                                            .fill(color)
                                            .frame(height: showPeriodNumbers ? 22 : 16)
                                        if showPeriodNumbers {
                                            Text("\(period)")
                                                .font(.system(size: 9, weight: .semibold).monospacedDigit())
                                                .foregroundStyle(kind == nil ? Color.primary.opacity(0.7) : Color.white)
                                        }
                                    }
                                }
                            }
                            if !showPeriodNumbers {
                                HStack {
                                    Text("第1节").font(.system(size: 9)).foregroundStyle(.tertiary)
                                    Spacer()
                                    Text("第6节").font(.system(size: 9)).foregroundStyle(.tertiary)
                                    Spacer()
                                    Text("第12节").font(.system(size: 9)).foregroundStyle(.tertiary)
                                }
                            }
                        }
                        .padding(10)
                        .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    if app.classroomRooms.count > visibleLimit {
                        Button("再显示 \(min(40, app.classroomRooms.count - visibleLimit)) 间（共 \(app.classroomRooms.count) 间）") {
                            visibleLimit += 40
                        }
                        .font(.caption.weight(.semibold))
                    }
                }
            }
        }
    }

    private var freeSlotsCard: some View {
        let d = Int(day) ?? 1
        return GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text("空闲时段").font(.headline)
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("筛选教室（如 301）", text: $searchText)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(Color(.tertiarySystemFill), in: Capsule())

                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        classroomSpanButtons
                        classroomOnlyFreeToggle
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            classroomSpanButtons
                        }
                        classroomOnlyFreeToggle
                    }
                }

                if filteredRooms.isEmpty {
                    if !app.classroomRooms.isEmpty && (!searchText.isEmpty || onlyFree) {
                        Text("没有符合当前筛选的教室。").font(.subheadline).foregroundStyle(.secondary)
                        Button("查看所有教室") { searchText = ""; onlyFree = false }
                    } else {
                        Text("暂无教室排课记录").font(.subheadline).foregroundStyle(.secondary)
                    }
                } else {
                    ForEach(filteredRooms.prefix(slotRoomLimit)) { room in
                        let all = AcademicParsers.freeSlots(rooms: [room], day: d, minSpan: 1)
                        let list = ClassroomSlotList(minimum: minSpan, all: all)
                        let expanded = expandedRoom == room.id
                        VStack(alignment: .leading, spacing: 6) {
                            Text(room.name).font(.subheadline.weight(.semibold))
                            if list.matches.isEmpty {
                                Text(list.emptyDescription).font(.subheadline).foregroundStyle(.secondary)
                            } else {
                                let periods = list.visible(expanded: expanded).map(ClassroomSlotList.label)
                                Text(periods.joined(separator: " · "))
                                    .font(.subheadline.monospacedDigit())
                                    .fixedSize(horizontal: false, vertical: true)
                                if list.matches.count > 2 {
                                    Button(expanded ? "收起时段" : "展开其余 \(list.matches.count - 2) 段") {
                                        expandedRoom = expanded ? nil : room.id
                                    }
                                    .font(.subheadline.weight(.semibold))
                                    .frame(minHeight: 44)
                                    .accessibilityHint("查看或收起" + room.name + "的空闲时段")
                                }
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(10)
                        .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    if filteredRooms.count > slotRoomLimit {
                        Button("再显示 \(min(30, filteredRooms.count - slotRoomLimit)) 间教室") {
                            slotRoomLimit += 30
                        }
                    }
                }
            }
        }
    }

    private var classroomSpanButtons: some View {
        ForEach([1, 2, 3], id: \.self) { span in
            Button("连续≥\(span)节") { minSpan = span }
                .buttonStyle(.bordered)
                .tint(minSpan == span ? AppTheme.brand : .secondary)
                .controlSize(.mini)
                .fixedSize()
        }
    }

    private var classroomOnlyFreeToggle: some View {
        Toggle("只看符合条件", isOn: $onlyFree)
            .toggleStyle(.button)
            .controlSize(.mini)
            .fixedSize()
    }

    private func query() async {
        loading = true
        defer { loading = false }
        await app.queryClassrooms(area: area, building: building, week: week, day: day)
    }
}

// MARK: - CoursesView (我的课程名录)

struct CoursesView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var query = ""
    @State private var filter = "全部"

    @State private var now = Date()
    private let filters = ["全部", "本学期在修", "必修课", "选修课"]

    private struct UnifiedCourse: Identifiable {
        var id: String
        var code: String
        var name: String
        var property: String
        var credit: Double
        var teacher: String
        var examWay: String = ""
        var timeAndPlace: String
        var semester: String
        var score: String
        var passed: Bool?
        var isCurrent: Bool
    }

    private var allItems: [UnifiedCourse] {
        var list: [UnifiedCourse] = app.courses.map {
            UnifiedCourse(
                id: "cur-\($0.id)",
                code: $0.courseId,
                name: $0.courseName,
                property: $0.property,
                credit: $0.credit,
                teacher: $0.teacher,
                examWay: $0.examWay,
                timeAndPlace: $0.timeAndPlace,
                semester: "本学期",
                score: "",
                passed: nil,
                isCurrent: true
            )
        }
        let deduped = GpaCalculator.dedupeScores(app.scores)
        for entry in deduped {
            let s = entry.item
            if !list.contains(where: { $0.code == s.courseId && $0.name == s.courseName }) {
                list.append(
                    UnifiedCourse(
                        id: "his-\(s.id)",
                        code: s.courseId,
                        name: s.courseName,
                        property: s.property,
                        credit: s.credit,
                        teacher: "",
                        timeAndPlace: "",
                        semester: GpaCalculator.semesterLabel(year: s.year, term: s.term),
                        score: s.score,
                        passed: s.passed,
                        isCurrent: false
                    )
                )
            }
        }
        return list
    }

    private func filtered(for target: String) -> [UnifiedCourse] {
        allItems.filter { item in
            let matchQuery = query.isEmpty
                || item.name.localizedCaseInsensitiveContains(query)
                || item.code.localizedCaseInsensitiveContains(query)
                || item.teacher.localizedCaseInsensitiveContains(query)
            let matchFilter: Bool
            switch target {
            case "本学期在修": matchFilter = item.isCurrent
            case "必修课": matchFilter = item.property.contains("必修")
            case "选修课": matchFilter = item.property.contains("选")
            default: matchFilter = true
            }
            return matchQuery && matchFilter
        }
    }

    var body: some View {
        let items = filtered(for: filter)
        let briefs = CourseExamBrief.index(allItems.map { ($0.code, $0.name) }, app.exams, now: now)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("检索课程名称、课程号或教师...", text: $query)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filters, id: \.self) { f in
                            let count = filtered(for: f).count
                            Button("\(f) (\(count))") { filter = f }
                                .font(.caption.weight(.medium))
                                .foregroundStyle(filter == f ? .white : .primary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(filter == f ? AppTheme.brand : Color(.secondarySystemGroupedBackground), in: Capsule())
                        }
                    }
                }

                if items.isEmpty {
                    ContentUnavailableView("未找到匹配的课程", systemImage: "book.closed")
                        .padding(.top, 36)
                } else {
                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 320, spacing: 12),
                        spacing: 12
                    ) {
                        ForEach(items) { course in
                            GlassCard(padding: 14, cornerRadius: 18) {
                                VStack(alignment: .leading, spacing: 6) {
                                    HStack(spacing: 6) {
                                        Text(course.code.ifEmpty("暂无课号"))
                                            .font(.caption2.monospaced())
                                            .foregroundStyle(.secondary)
                                        Spacer()
                                        if course.isCurrent {
                                            StatusPill(text: "本学期", color: AppTheme.brand)
                                        } else if let passed = course.passed {
                                            StatusPill(text: passed ? "已通过" : "未通过", color: passed ? AppTheme.emerald : .red)
                                        }
                                        StatusPill(text: course.property.ifEmpty("其他"), color: .secondary)
                                    }
                                    Text(course.name).font(.headline)
                                    NavigationLink {
                                        CourseMaterialsView(code:course.code,name:course.name,
                                            sameName:allItems.contains {$0.name == course.name && $0.code != course.code})
                                    } label: {
                                        Label("课程资料",systemImage:"doc.text.magnifyingglass")
                                    }
                                    .buttonStyle(.borderless)
                                    .font(.subheadline)

                                    Text("\(course.semester) · \(formatCleanNumber(course.credit)) 学分")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    if course.isCurrent {
                                        Text("考核方式：" + course.examWay.ifEmpty("教务未提供"))
                                            .font(.subheadline)
                                        Text(briefs[course.code]?.label ?? "当前记录里没有后续场次")
                                            .font(.subheadline)
                                            .foregroundStyle(.secondary)
                                        Divider()
                                        if !course.teacher.isEmpty {
                                            Text("任课教师：\(course.teacher)").font(.caption).foregroundStyle(.secondary)
                                        }
                                        if !course.timeAndPlace.isEmpty {
                                            Text(course.timeAndPlace).font(.caption2).foregroundStyle(.tertiary)
                                        }
                                    } else if !course.score.isEmpty {
                                        Divider()
                                        Text("总评：\(course.score)").font(.caption.weight(.semibold))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
        }
        .background(Color(.systemGroupedBackground))
        .onReceive(Timer.publish(every: 30, on: .main, in: .common).autoconnect()) { now = $0 }
        .navigationTitle("我的课程名录")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.syncAll(manual: true) }
    }
}

private struct CourseMaterialsView: View {
    @EnvironmentObject var app:AppState
    let code:String, name:String, sameName:Bool
    var body: some View {
        let links=CourseMaterialLinks.community(name)
        List {
            Section {
                Text(name.isEmpty ? "课程名称未提供" : name).font(.title2.weight(.semibold))
                if !code.isEmpty { Text("课程号 " + code).font(.caption.monospacedDigit()).foregroundStyle(.secondary) }
            }
            Section {
                if links.isEmpty {Text("缺少课名，无法按课程搜索猫咖。").foregroundStyle(.secondary)}
                ForEach(links) { link in
                    Link(destination:link.url) { Label(link.label,systemImage:"arrow.up.right.square") }
                }
            } header: {Text("理工猫咖 · 同学分享")}
              footer: {Text(sameName ? "名录里有同名课程；到猫咖后请核对班级。" : "按课名查找，在浏览器打开。")}
            Section {
                if let catalog=app.resources {
                    let matches=CourseMaterialLinks.school(catalog.items,code:code,name:name)
                    Text("本地索引 · " + String(catalog.updatedAt.prefix(10))).font(.caption).foregroundStyle(.secondary)
                    if matches.isEmpty {Text("没有与完整课名或课程号匹配的资料。").foregroundStyle(.secondary)}
                    ForEach(matches) { item in
                        if let url=URL(string:item.href) { Link(item.title,destination:url) }
                    }
                } else {Text("公开索引未能读取。").foregroundStyle(.secondary)}
                NavigationLink("浏览教务处全部资料") { ResourcesView() }
            } header: {Text("教务处 · 公开目录")}
        }
        .navigationTitle("课程资料")
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - CourseLibraryView (课程库检索)

struct CourseLibraryView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var query = ""
    @State private var fieldIndex = 0 // 0=name, 1=code
    @State private var loading = false
    @State private var selectedItem: CourseSearchItem?

    var body: some View {
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (horizontalSizeClass == .regular && geo.size.width >= 820) || reserved.hasActiveDivision

            Group {
                if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1040 ? 380 : 340,
                        secondaryLeadingWhenSideBySide: true
                    ) {
                        ScrollView {
                            libraryResultsCard
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    } secondary: {
                        ScrollView {
                            librarySearchCard
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    }
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            librarySearchCard
                            libraryResultsCard
                        }
                        .adaptiveReadableWidth(920)
                        .padding(16)
                        .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                    }
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("课程库检索")
        .navigationBarTitleDisplayMode(.inline)
        .task { await doSearch() }
        .sheet(item: $selectedItem) { item in
            NavigationStack {
                List {
                    Section(item.courseName) {
                        LabeledContent("课程号", value: item.courseId)
                        LabeledContent("学分", value: item.credit.ifEmpty("—"))
                        LabeledContent("学时", value: item.hours.ifEmpty("—"))
                        LabeledContent("开课院系", value: item.college.ifEmpty("—"))
                        LabeledContent("考核方式", value: item.examWay.ifEmpty("—"))
                        LabeledContent("任课教师", value: item.teacher.ifEmpty("—"))
                    }
                    Section {
                        Button {
                            app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "manager/querycourse/index.jsdo", title: "全校开课查询")
                        } label: {
                            Label("在教务原站查看", systemImage: "safari")
                        }
                    }
                }
                .navigationTitle("课程信息")
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium])
            .adaptiveSheetSizing(.form)
        }
    }

    private var librarySearchCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                Text("课程库检索").font(.headline)
                Text("查询全校开设课程：课程号、课程名、学分、学时与开课院系。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Picker("查询方式", selection: $fieldIndex) {
                    Text("按课程名").tag(0)
                    Text("按课程号").tag(1)
                }
                .pickerStyle(.segmented)
                TextField(fieldIndex == 1 ? "输入课程号，例如 A08" : "输入课程名，例如 高等数学", text: $query)
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .submitLabel(.search)
                    .onSubmit { Task { await doSearch() } }
                Button {
                    Task { await doSearch() }
                } label: {
                    HStack {
                        if loading { ProgressView().tint(.white).controlSize(.small) }
                        Text("查询").frame(maxWidth: .infinity)
                    }
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)

                HStack {
                    Text("结果来自教务课程库").font(.caption2).foregroundStyle(.secondary)
                    Spacer()
                    Button("教务原站") {
                        app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "manager/querycourse/index.jsdo", title: "全校开课查询")
                    }
                    .font(.caption.weight(.semibold))
                }
            }
        }
    }

    private var libraryResultsCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("检索结果").font(.headline)
                    Spacer()
                    Text("共 \(app.courseLibrary.count) 门课程")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if app.courseLibrary.isEmpty {
                    Text("没有匹配的课程，试试更短的关键词。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(app.courseLibrary) { item in
                        Button {
                            selectedItem = item
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 6) {
                                        Text(item.courseId)
                                            .font(.caption2.monospaced())
                                            .foregroundStyle(AppTheme.brand)
                                        Text(item.courseName)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                    }
                                    Text([item.credit.isEmpty ? "" : "\(item.credit) 学分", item.hours.isEmpty ? "" : "\(item.hours) 学时", item.college].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").font(.caption2).foregroundStyle(.tertiary)
                            }
                            .padding(.vertical, 4)
                        }
                        .buttonStyle(.plain)
                        if item.id != app.courseLibrary.last?.id { Divider() }
                    }
                }
            }
        }
    }

    private func doSearch() async {
        loading = true
        defer { loading = false }
        await app.searchCourses(keyword: query, byCourseCode: fieldIndex == 1)
    }
}

// MARK: - EvaluationView (教学评价助手)

struct EvaluationView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var selectedIds: Set<String> = []
    @State private var defaultLevel = "非常满意"
    @State private var commentText = "老师授课认真负责，课程内容充实。"
    @State private var loading = false
    @State private var confirm = false
    @State private var statusMessage = ""
    @State private var resultTask: EvaluationTask?

    private let levels = ["非常满意", "满意", "基本满意", "不满意"]

    var body: some View {
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (horizontalSizeClass == .regular && geo.size.width >= 820) || reserved.hasActiveDivision

            Group {
                if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1040 ? 390 : 340,
                        secondaryLeadingWhenSideBySide: true
                    ) {
                        ScrollView {
                            evaluationTasksColumn
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    } secondary: {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 14) {
                                evaluationActionsCard
                                evaluationConfigCard
                            }
                            .padding(16)
                            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    }
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            evaluationActionsCard
                            evaluationConfigCard
                            evaluationTasksColumn
                        }
                        .adaptiveReadableWidth(920)
                        .padding(16)
                        .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                    }
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("教学评价助手")
        .navigationBarTitleDisplayMode(.inline)
        .task { await app.loadEvaluations() }
        .alert("确认批量教学评价", isPresented: $confirm) {
            Button("确认使用以上配置提交") {
                #if DEBUG
                if app.isDemoMode {
                    app.submitDemoEvaluations(ids: selectedIds)
                    statusMessage = "演示模式已更新本地状态为「已评估」"
                    selectedIds.removeAll()
                } else {
                    statusMessage = "正式环境请在内置教务原站确认问卷提交"
                }
                #else
                statusMessage = "正式环境请在内置教务原站确认问卷提交"
                #endif
            }
            Button("取消", role: .cancel) {}
        } message: {
            #if DEBUG
            Text("评分：\(defaultLevel)\n评语：\(commentText)\n演示模式仅更新本地状态，不会向学校提交。")
            #else
            Text("评分：\(defaultLevel)\n评语：\(commentText)")
            #endif
        }
        .sheet(item: $resultTask) { task in
            NavigationStack {
                List {
                    Section(task.courseName) {
                        LabeledContent("教师", value: task.teacher)
                        LabeledContent("状态", value: task.status)
                        LabeledContent("评价等级", value: defaultLevel)
                    }
                }
                .navigationTitle("评教结果")
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium])
            .adaptiveSheetSizing(.form)
        }
    }

    private var evaluationActionsCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("自动获取本学期评教任务，统一选择默认评价等级与评语后批量提交。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                HStack(spacing: 10) {
                    Button {
                        Task {
                            loading = true
                            await app.loadEvaluations()
                            loading = false
                        }
                    } label: {
                        Label("刷新列表", systemImage: "arrow.clockwise")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)

                    Button {
                        let pending = app.evaluations.filter { !$0.completed }.map(\.id)
                        selectedIds = Set(pending)
                        statusMessage = "已全选 \(pending.count) 门待评课程"
                    } label: {
                        Text("全选待评")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }

                Button {
                    confirm = true
                } label: {
                    Text("一键评教（\(selectedIds.isEmpty ? app.evaluations.filter { !$0.completed }.count : selectedIds.count) 门）")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .disabled(app.evaluations.allSatisfy(\.completed))

                if loading { ProgressView() }
                if !statusMessage.isEmpty {
                    Text(statusMessage).font(.caption).foregroundStyle(AppTheme.emerald)
                }
            }
        }
    }

    private var evaluationConfigCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("统一评价配置").font(.headline)
                Picker("默认评分", selection: $defaultLevel) {
                    ForEach(levels, id: \.self) { Text($0).tag($0) }
                }
                .pickerStyle(.segmented)
                TextField("评语内容", text: $commentText, axis: .vertical)
                    .lineLimit(2...4)
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
    }

    @ViewBuilder
    private var evaluationTasksColumn: some View {
        if app.evaluations.isEmpty {
            ContentUnavailableView("暂无评教任务", systemImage: "checklist", description: Text("学校当前未返回评价记录，请确认评价是否开放"))
                .padding(.top, 20)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                ForEach(app.evaluations) { task in
                    let checked = selectedIds.contains(task.id)
                    GlassCard(padding: 14, cornerRadius: 18) {
                        HStack(spacing: 12) {
                            Button {
                                if task.completed { return }
                                if checked { selectedIds.remove(task.id) }
                                else { selectedIds.insert(task.id) }
                            } label: {
                                Image(systemName: task.completed ? "checkmark.circle.fill" : (checked ? "checkmark.square.fill" : "square"))
                                    .font(.title3)
                                    .foregroundStyle(task.completed ? AppTheme.emerald : (checked ? AppTheme.brand : .secondary))
                            }
                            .buttonStyle(.plain)

                            VStack(alignment: .leading, spacing: 2) {
                                Text(task.courseName).font(.subheadline.weight(.semibold))
                                Text("\(task.teacher) · \(task.status)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if task.completed {
                                Button("查看结果") {
                                    resultTask = task
                                }
                                .font(.caption.weight(.semibold))
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - TeachingProcessView (教学进程)

struct TeachingProcessView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var showPicker = false
    @State private var showAllClasses = false
    @State private var showLegend = false
    @State private var classSearch = ""
    @State private var previewClass: ConfirmedProcessClass?
    @State private var pickerScope: String?

    @Environment(\.scenePhase) private var scenePhase
    @State private var today = TeachingProcessDecoder.localDay()
    @State private var selectedSemesterId: String?
    private var semester: ProcessSemester? {
        TeachingProcessDecoder.selectedSemester(app.teachingProcess?.semesters ?? [], id: selectedSemesterId, day: today)
    }

    private var allClasses: [ProcessClass] {
        semester?.campuses.flatMap(\.classes) ?? []
    }

    private var displayedClass: ConfirmedProcessClass? { previewClass ?? app.confirmedProcessClass }
    private var resolvedClass: ProcessClass? { displayedClass?.resolve(in: semester?.campuses ?? []) }
    private var filteredChoices: [ConfirmedProcessClass] {
        (semester?.campuses ?? []).flatMap { campus in
            campus.classes.filter { classSearch.isEmpty || $0.name.localizedCaseInsensitiveContains(classSearch) }
                .map { ConfirmedProcessClass(campus: campus.name, name: $0.name) }
        }
    }
    private func openPicker() { pickerScope = app.processClassScope; classSearch = ""; showPicker = true }
    private var noClassCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 8) {
                Text(app.confirmedProcessClass.map { "这份进程表没有列出「\($0.name)」" } ?? "还没有指定班级").font(.headline)
                Button("选择班级", action: openPicker).disabled(app.processClassScope == nil)
            }
        }
    }

    var body: some View {
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (horizontalSizeClass == .regular && geo.size.width >= 820) || reserved.hasActiveDivision

            Group {
                if let file = app.teachingProcess, let semester {
                    if useSplit {
                        AdaptiveSplitArrangement(
                            spacing: 16,
                            preferSideBySide: true,
                            hasActiveDivision: reserved.hasActiveDivision,
                            secondaryFixedWidth: geo.size.width >= 1040 ? 380 : 340,
                            secondaryLeadingWhenSideBySide: true
                        ) {
                            ScrollView {
                                Group {
                                    if let klass = resolvedClass {
                                        classScheduleCard(file: file, semester: semester, klass: klass)
                                    } else { noClassCard }
                                }
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                            }
                        } secondary: {
                            ScrollView {
                                VStack(alignment: .leading, spacing: 14) {
                                    semesterHeaderCard(file: file, semester: semester)
                                    allClassesCard
                                    legendCard(semester: semester)
                                }
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                            }
                        }
                    } else {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 14) {
                                semesterHeaderCard(file: file, semester: semester)
                                if let klass = resolvedClass {
                                    classScheduleCard(file: file, semester: semester, klass: klass)
                                } else { noClassCard }
                                allClassesCard
                                legendCard(semester: semester)
                            }
                            .adaptiveReadableWidth(920)
                            .padding(16)
                            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
                        }
                    }
                } else {
                    ContentUnavailableView("教学进程数据缺失", systemImage: "calendar.badge.exclamationmark")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .onAppear { today = TeachingProcessDecoder.localDay() }
        .onChange(of: scenePhase) { _, phase in if phase == .active { today = TeachingProcessDecoder.localDay() } }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in today = TeachingProcessDecoder.localDay() }
        .navigationTitle("教学进程")
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: app.processClassScope) { _, _ in previewClass = nil; showPicker = false }
        .onChange(of: semester?.id) { _, _ in previewClass = nil }
        .sheet(isPresented: $showPicker) {
            NavigationStack {
                List {
                    ForEach(filteredChoices) { choice in
                        Button {
                            app.setTeachingProcessClass(choice, for: pickerScope)
                            previewClass = nil
                            showPicker = false
                        } label: {
                            HStack {
                                Text(choice.name).foregroundStyle(.primary)
                                Text(choice.campus).font(.caption).foregroundStyle(.secondary)
                                Spacer()
                                if choice == app.confirmedProcessClass {
                                    Image(systemName: "checkmark").foregroundStyle(AppTheme.brand)
                                }
                            }
                        }
                    }
                }
                .searchable(text: $classSearch, prompt: "搜索班级")
                .navigationTitle("指定我的班级")
                .navigationBarTitleDisplayMode(.inline)
            }
            .adaptiveSheetSizing(.form)
        }
    }

    private func semesterHeaderCard(file: TeachingProcessFile, semester: ProcessSemester) -> some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text("本科教学进程").font(.headline)
                    Spacer()
                    if file.semesters.count > 1 {
                        Picker("选择学期", selection: Binding(
                            get: { semester.id }, set: { selectedSemesterId = $0 }
                        )) {
                            ForEach(file.semesters) { item in Text(item.label).tag(item.id) }
                        }
                        .pickerStyle(.menu)
                    }
                }
                Text("\(semester.label) · \(semester.weeks.count) 周 · \(semester.campuses.count) 校区 / \(allClasses.count) 个班")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Text("原站更新日期：\(file.sourceUpdatedAt)")
                    .font(.caption2)
                    .foregroundStyle(.tertiary)
            }
        }
    }

    private func classScheduleCard(file: TeachingProcessFile, semester: ProcessSemester, klass: ProcessClass) -> some View {
        let cells = TeachingProcessDecoder.decodePattern(file.patterns[safe: klass.patternIndex] ?? "")
        let progress = TeachingProcessDecoder.termOn(semester.weeks, day: today)
        let currentWeekInfo = semester.weeks.first { $0.w == progress.week }
        let currentLabel = progress.week.flatMap { TeachingProcessDecoder.classStage(cells, week: $0) }

        return TintedCard(tint: AppTheme.brand, padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(displayedClass == app.confirmedProcessClass ? "我的班级" : "正在查看").font(.caption).foregroundStyle(.secondary)
                        Text(klass.name).font(.title3.bold())
                        Text("周学时 \(klass.hours)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    if let previewClass, previewClass != app.confirmedProcessClass {
                        Button("设为我的班级") {
                            app.setTeachingProcessClass(previewClass, for: app.processClassScope)
                            self.previewClass = nil
                        }.buttonStyle(.bordered).controlSize(.small).disabled(app.processClassScope == nil)
                    } else {
                        Button("换班级", action: openPicker).buttonStyle(.bordered).controlSize(.small).disabled(app.processClassScope == nil)
                    }
                }
                HStack(spacing: 8) {
                    StatusPill(text: progress.label, color: progress.week == nil ? .secondary : AppTheme.brand)
                    if let currentWeekInfo {
                        Text("\(currentWeekInfo.mon) ~ \(currentWeekInfo.sun)")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
                if progress.week != nil {
                    Text(currentLabel ?? "原表未列本周安排")
                        .font(.headline)
                        .foregroundStyle(AppTheme.brand)
                }

                Divider()
                Text("各周安排").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                ForEach(semester.weeks, id: \.w) { week in
                    let stage = TeachingProcessDecoder.classStage(cells, week: week.w)
                    let isCurrent = week.w == progress.week
                    HStack {
                        Text("第 \(week.w) 周")
                            .font(.caption.weight(isCurrent ? .bold : .medium))
                            .foregroundStyle(isCurrent ? AppTheme.brand : .primary)
                            .frame(width: 56, alignment: .leading)
                        Text(stage ?? "原表未列安排")
                            .font(.caption.weight(isCurrent ? .semibold : .regular))
                        Spacer()
                        Text("\(week.mon)~\(week.sun)")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 3)
                    .padding(.horizontal, 8)
                    .background(isCurrent ? AppTheme.brand.opacity(0.12) : Color.clear, in: RoundedRectangle(cornerRadius: 8))
                }
            }
        }
    }

    private var allClassesCard: some View {
        GlassCard(padding: 14) {
            DisclosureGroup("全部班级的进程（\(allClasses.count)）", isExpanded: $showAllClasses) {
                VStack(alignment: .leading, spacing: 8) {
                    TextField("搜索班级，例如：软件、电气", text: $classSearch)
                        .padding(8)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 8))
                        .padding(.top, 6)
                    ForEach(filteredChoices.prefix(30)) { choice in
                        Button {
                            previewClass = choice
                        } label: {
                            HStack {
                                Text(choice.name).font(.subheadline).foregroundStyle(.primary)
                                Spacer()
                                Text(choice.campus).font(.caption).foregroundStyle(.secondary)
                            }
                            .padding(.vertical, 4)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private func legendCard(semester: ProcessSemester) -> some View {
        GlassCard(padding: 14) {
            DisclosureGroup("符号与阶段说明", isExpanded: $showLegend) {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(semester.legend, id: \.self) { line in
                        Text(line).font(.caption).foregroundStyle(.secondary)
                    }
                }
                .padding(.top, 6)
            }
        }
    }
}
