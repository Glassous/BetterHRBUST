import Combine
import SwiftUI

// MARK: - ProgramView (培养方案)

struct ProgramView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var expandedIds: Set<String> = []
    @State private var planQuery = ""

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
                            Text(L10n.t("暂无培养方案数据", "No Academic Plan Data")).font(.headline)
                            Text(L10n.t("请下拉刷新或点击下方按钮同步培养方案。", "Pull to refresh or tap below to sync your academic plan."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            Button {
                                Task { await app.syncAll(manual: true) }
                            } label: {
                                Label(L10n.t("立即同步", "Sync Now"), systemImage: "arrow.clockwise")
                            }
                            .buttonStyle(.borderedProminent)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    summaryCard
                    if !planQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        PlanCourseLookup(hits: searchPlanCourses(app.curriculum.groups, keyword: planQuery))
                    } else {
                        Text(L10n.isEnglish ? "Course Groups (\(app.curriculum.groups.count))" : "课组要求（\(app.curriculum.groups.count)）")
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
                            Text(L10n.t("方案外学分", "Outside Plan Credits"))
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
                                                Text(L10n.mapCourseProperty(cat.property.ifEmpty("任选"))).font(.caption).foregroundStyle(.secondary)
                                            }
                                            Spacer()
                                            Text(L10n.creditsLabel(cat.earned))
                                                .font(.headline)
                                                .foregroundStyle(.primary)
                                        }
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
        .navigationTitle(L10n.t("培养方案", "Academic Plan"))
        .searchable(text: $planQuery, placement: .navigationBarDrawer(displayMode: .always), prompt: L10n.t("课组、课程名或课程号", "Group, course name, or code"))
        .onChange(of: app.profile.studentNumber) { _, _ in planQuery = "" }
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.syncAll(manual: true) }
    }

    private var summaryCard: some View {
        let credits = app.credits
        return TintedCard(tint: AppTheme.brand, padding: 18) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(L10n.t("毕业学分进度", "Graduation Credit Progress")).font(.subheadline.weight(.semibold))
                        Text("\(formatCleanNumber(credits.earnedTotal)) / \(credits.requiredTotal > 0 ? formatCleanNumber(credits.requiredTotal) : L10n.t("待同步", "Pending"))")
                            .font(.title2.bold())
                    }
                    Spacer()
                    Text("\(credits.completionPercent)%")
                        .font(.largeTitle.monospacedDigit().bold())
                        .foregroundStyle(.primary)
                }
                if !app.profile.major.isEmpty {
                    Text("\(app.profile.college) · \(app.profile.major)\(app.profile.grade.isEmpty ? "" : (L10n.isEnglish ? " (Class of \(app.profile.grade))" : "（\(app.profile.grade)级）"))")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                ProgressView(value: Double(credits.completionPercent), total: 100)
                    .tint(AppTheme.brand)
            }
        }
    }

    private func groupCard(_ group: CurriculumGroup, gap: VerifiedGroupGap?) -> some View {
        let statusText = gap?.state == "met" ? L10n.t("课组达标", "Met") : (gap?.state == "gap" ? L10n.t("修读中", "In Progress") : L10n.t("待核对", "Pending"))
        let statusColor: Color = gap?.state == "met" ? AppTheme.emerald : .secondary
        let isExpanded = expandedIds.contains(PlanGroupGaps.key(group))

        return GlassCard(padding: 16, cornerRadius: 20) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 6) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(group.name).font(.headline)
                        HStack(spacing: 6) {
                            StatusPill(text: L10n.mapCourseProperty(group.property.ifEmpty("必修")), color: AppTheme.brand)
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

                Text(gap?.label ?? L10n.t("暂无已公布成绩可核对", "No published grades to check"))
                    .font(.subheadline.weight(.semibold))
                let codes = group.courses.map { $0.code.trimmingCharacters(in: .whitespacesAndNewlines) }
                let candidates = Set(codes).count
                let showChoice = GpaCalculator.isProfessionalElectiveGroup(group) && !codes.contains("") && candidates > group.requiredCourses
                let count = showChoice ? (L10n.isEnglish ? "Pick \(group.requiredCourses) of \(candidates)" : "\(candidates) 选 \(group.requiredCourses)") : (L10n.isEnglish ? "\(group.requiredCourses) courses" : "\(group.requiredCourses) 门")
                let targets: [String] = group.requirementsKnown == false ? [] : [group.requiredCredits > 0 ? L10n.creditsLabel(group.requiredCredits) : nil,
                               group.requiredCourses > 0 ? count : nil].compactMap { $0 }
                Text(targets.isEmpty ? L10n.t("教务方案未列明学分或门数要求", "Plan does not specify credit or course requirements") : L10n.t("课组要求：", "Required: ") + targets.joined(separator:" · "))
                    .font(.caption).foregroundStyle(.secondary)

                if isExpanded && !group.courses.isEmpty {
                    Divider()
                    VStack(spacing: 8) {
                        ForEach(group.courses) { course in
                            let passed = !course.code.isEmpty && passedKeys.contains(course.code.trimmingCharacters(in:.whitespacesAndNewlines))
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(course.name).font(.subheadline.weight(.medium))
                                    Text("\(course.code)\(course.hours > 0 ? (L10n.isEnglish ? " · \(course.hours) hrs" : " · \(course.hours) 学时") : "")")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 2) {
                                    Text(L10n.creditsLabel(course.credit))
                                        .font(.caption.weight(.semibold))
                                    StatusPill(text: passed ? L10n.t("已通过", "Passed") : (course.code.isEmpty ? L10n.t("待核对课号", "No Code") : L10n.t("暂无通过记录", "Not Passed")), color: passed ? AppTheme.emerald : .secondary)
                                }
                            }
                            .padding(8)
                            .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                } else if !group.courses.isEmpty {
                    Button(isExpanded ? L10n.t("收起课组内课程", "Hide Courses") : (L10n.isEnglish ? "View Courses (\(group.courses.count))" : "查看课组内课程（\(group.courses.count) 门）")) {
                        expandedIds.insert(PlanGroupGaps.key(group))
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.primary)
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
        .navigationTitle(L10n.t("自习空教室", "Available Classrooms"))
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
            let pills = HStack(spacing: 8) {
                StatusPill(text: currentBuildingName, color: AppTheme.brand)
                StatusPill(text: L10n.weekLabel(Int(week) ?? 1), color: .teal)
                StatusPill(text: L10n.weekdayShort(Int(day) ?? 1), color: .indigo)
            }
            let summary = Text(L10n.isEnglish ? "\(app.classroomRooms.count) rooms · \(allDayFreeCount) all-day free · \(studyableCount) with 2+ free" : "共 \(app.classroomRooms.count) 间 · 整天无课 \(allDayFreeCount) · 连续空闲至少 2 节 \(studyableCount)")
                .font(.caption)
                .foregroundStyle(.secondary)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    pills
                    summary.lineLimit(1)
                }
                .fixedSize(horizontal: true, vertical: false)
                VStack(alignment: .leading, spacing: 6) {
                    ScrollView(.horizontal, showsIndicators: false) { pills }
                    summary.fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 2)
        }
    }

    private var filterCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Picker(L10n.t("教学区", "Campus"), selection: $area) {
                        ForEach(app.classroomOptions.areas) { Text($0.label).tag($0.value) }
                    }
                    .lineLimit(1)
                    Spacer()
                    Picker(L10n.t("教学楼", "Building"), selection: $building) {
                        ForEach(app.classroomOptions.buildings) { Text($0.label).tag($0.value) }
                    }
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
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
                    .accessibilityLabel(L10n.t("设为默认教学楼", "Set as default building"))
                }

                HStack {
                    Picker(L10n.t("教学周", "Week"), selection: $week) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { w in
                            Text(L10n.weekLabel(w)).tag("\(w)")
                        }
                    }
                    Spacer()
                    Picker(L10n.t("星期", "Day"), selection: $day) {
                        ForEach(1...7, id: \.self) { d in
                            Text(L10n.weekdayShort(d)).tag("\(d)")
                        }
                    }
                }

                HStack(spacing: 10) {
                    Button {
                        Task { await query() }
                    } label: {
                        HStack(spacing: 6) {
                            if loading { ProgressView().tint(.white).controlSize(.small) }
                            Text(L10n.t("查询", "Search"))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.small)

                    Button(L10n.t("今天", "Today")) {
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
                    Text(L10n.t("教室占用矩阵", "Occupancy Grid")).font(.headline)
                    Spacer()
                    Text(L10n.t("绿: 空闲 · 红: 课程 · 橙: 考试", "Green: Free · Red: Class · Orange: Exam"))
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }

                if loading {
                    ProgressView(L10n.t("正在读取教务排课…", "Loading room schedules…"))
                        .frame(maxWidth: .infinity, minHeight: 80)
                } else if app.classroomRooms.isEmpty {
                    Text(L10n.t("选择教学区与教学楼后点击「查询」。", "Select a campus and building, then tap Search."))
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
                                Text([room.roomType, room.seats > 0 ? (L10n.isEnglish ? "\(room.seats) seats" : "\(room.seats) 座") : ""].filter { !$0.isEmpty }.joined(separator: " · "))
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
                                    Text(L10n.periodLabel(1)).font(.system(size: 9)).foregroundStyle(.tertiary)
                                    Spacer()
                                    Text(L10n.periodLabel(6)).font(.system(size: 9)).foregroundStyle(.tertiary)
                                    Spacer()
                                    Text(L10n.periodLabel(12)).font(.system(size: 9)).foregroundStyle(.tertiary)
                                }
                            }
                        }
                        .padding(10)
                        .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }

                    if app.classroomRooms.count > visibleLimit {
                        Button(L10n.isEnglish ? "Show \(min(40, app.classroomRooms.count - visibleLimit)) more (\(app.classroomRooms.count) total)" : "再显示 \(min(40, app.classroomRooms.count - visibleLimit)) 间（共 \(app.classroomRooms.count) 间）") {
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
                Text(L10n.t("空闲时段", "Free Slots")).font(.headline)
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField(L10n.t("筛选教室（如 301）", "Filter room (e.g. 301)"), text: $searchText)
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
                        Text(L10n.t("没有符合当前筛选的教室。", "No classrooms match your filters.")).font(.subheadline).foregroundStyle(.secondary)
                        Button(L10n.t("查看所有教室", "Show All Rooms")) { searchText = ""; onlyFree = false }
                    } else {
                        Text(L10n.t("暂无教室排课记录", "No classroom schedules found")).font(.subheadline).foregroundStyle(.secondary)
                    }
                } else {
                    ForEach(filteredRooms.prefix(slotRoomLimit)) { room in
                        let all = AcademicParsers.freeSlots(rooms: [room], day: d, minSpan: 1)
                        let list = ClassroomSlotList(minimum: minSpan, all: all)
                        let expanded = expandedRoom == room.id
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(alignment: .top) {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(room.name).font(.subheadline.weight(.semibold))
                                    let occupied = Set(room.occupancy.filter { $0.day == d }.flatMap { $0.start..<($0.start + $0.span) }).count
                                    Text(L10n.isEnglish ? "\(occupied) occupied periods" : "已排 \(occupied) 节")
                                        .font(.caption2)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                if list.matches.isEmpty {
                                    StatusPill(text: list.emptyDescription, color: .secondary)
                                } else {
                                    VStack(alignment: .trailing, spacing: 4) {
                                        ForEach(list.matches.prefix(2)) { slot in
                                            StatusPill(text: ClassroomSlotList.label(slot), color: AppTheme.emerald)
                                        }
                                    }
                                }
                            }
                            if list.matches.count > 2 {
                                if expanded {
                                    Text(list.matches.dropFirst(2).map(ClassroomSlotList.label).joined(separator: " · "))
                                        .font(.subheadline.monospacedDigit())
                                        .fixedSize(horizontal: false, vertical: true)
                                }
                                Button(expanded ? L10n.t("收起时段", "Hide Slots") : (L10n.isEnglish ? "Show \(list.matches.count - 2) more" : "展开其余 \(list.matches.count - 2) 段")) {
                                    expandedRoom = expanded ? nil : room.id
                                }
                                .font(.subheadline.weight(.semibold))
                                .frame(minHeight: 44)
                                .accessibilityHint(L10n.isEnglish ? "Show or hide free slots for \(room.name)" : "查看或收起" + room.name + "的空闲时段")
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(10)
                        .background(
                            list.matches.isEmpty ? Color(.tertiarySystemGroupedBackground) : AppTheme.emerald.opacity(0.08),
                            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                    }
                    if filteredRooms.count > slotRoomLimit {
                        Button(L10n.isEnglish ? "Show \(min(30, filteredRooms.count - slotRoomLimit)) more rooms" : "再显示 \(min(30, filteredRooms.count - slotRoomLimit)) 间教室") {
                            slotRoomLimit += 30
                        }
                    }
                }
            }
        }
    }

    private var classroomSpanButtons: some View {
        ForEach([1, 2, 3], id: \.self) { span in
            Button(L10n.isEnglish ? "≥\(span)p" : "连续≥\(span)节") { minSpan = span }
                .buttonStyle(.bordered)
                .tint(minSpan == span ? AppTheme.brand : .secondary)
                .controlSize(.mini)
                .fixedSize()
        }
    }

    private var classroomOnlyFreeToggle: some View {
        Toggle(L10n.t("只看符合条件", "Matching Only"), isOn: $onlyFree)
            .tint(AppTheme.switchTint)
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

    private func filterDisplayLabel(_ raw: String) -> String {
        switch raw {
        case "全部": return L10n.t("全部", "All")
        case "本学期在修": return L10n.t("本学期在修", "Current Term")
        case "必修课": return L10n.t("必修课", "Required")
        case "选修课": return L10n.t("选修课", "Electives")
        default: return raw
        }
    }

    var body: some View {
        let items = filtered(for: filter)
        let briefs = CourseExamBrief.index(allItems.map { ($0.code, $0.name) }, app.exams, now: now)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField(L10n.t("检索课程名称、课程号或教师...", "Search course, code, or instructor..."), text: $query)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filters, id: \.self) { f in
                            let count = filtered(for: f).count
                            Button("\(filterDisplayLabel(f)) (\(count))") { filter = f }
                                .font(.caption.weight(.medium))
                                .foregroundStyle(filter == f ? .white : .primary)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(filter == f ? AppTheme.brand : Color(.secondarySystemGroupedBackground), in: Capsule())
                        }
                    }
                }

                if items.isEmpty {
                    ContentUnavailableView(L10n.t("未找到匹配的课程", "No Matching Courses"), systemImage: "book.closed")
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
                                        Text(course.code.ifEmpty(L10n.t("暂无课号", "No Code")))
                                            .font(.caption2.monospaced())
                                            .foregroundStyle(.secondary)
                                        Spacer()
                                        if course.isCurrent {
                                            StatusPill(text: L10n.t("本学期", "Current"), color: AppTheme.brand)
                                        } else if let passed = course.passed {
                                            StatusPill(text: passed ? L10n.t("已通过", "Passed") : L10n.t("未通过", "Failed"), color: passed ? AppTheme.emerald : .red)
                                        }
                                        StatusPill(text: L10n.mapCourseProperty(course.property.ifEmpty(L10n.t("其他", "Other"))), color: .secondary)
                                    }
                                    Text(course.name).font(.headline)
                                    NavigationLink {
                                        CourseMaterialsView(code:course.code,name:course.name,
                                            sameName:allItems.contains {$0.name == course.name && $0.code != course.code})
                                    } label: {
                                        Label(L10n.t("课程资料", "Materials"),systemImage:"doc.text.magnifyingglass")
                                    }
                                    .buttonStyle(.borderless)
                                    .font(.subheadline)

                                    Text("\(course.semester == "本学期" ? L10n.t("本学期", "Current Term") : course.semester) · \(L10n.creditsLabel(course.credit))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    if course.isCurrent {
                                        Text(L10n.t("考核方式：", "Assessment: ") + course.examWay.ifEmpty(L10n.t("教务未提供", "Not provided")))
                                            .font(.subheadline)
                                        Text(briefs[course.code]?.label ?? L10n.t("当前记录里没有后续场次", "No upcoming exam recorded"))
                                            .font(.subheadline)
                                            .foregroundStyle(.secondary)
                                        Divider()
                                        if !course.teacher.isEmpty {
                                            Text(L10n.isEnglish ? "Instructor: \(course.teacher)" : "任课教师：\(course.teacher)").font(.caption).foregroundStyle(.secondary)
                                        }
                                        if !course.timeAndPlace.isEmpty {
                                            Text(course.timeAndPlace).font(.caption2).foregroundStyle(.tertiary)
                                        }
                                    } else if !course.score.isEmpty {
                                        Divider()
                                        Text(L10n.isEnglish ? "Score: \(L10n.mapScoreLevel(course.score))" : "总评：\(course.score)").font(.caption.weight(.semibold))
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
        .navigationTitle(L10n.t("我的课程名录", "My Courses"))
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
                Text(name.isEmpty ? L10n.t("课程名称未提供", "Course name unavailable") : name).font(.title2.weight(.semibold))
                if !code.isEmpty { Text(L10n.isEnglish ? "Code \(code)" : "课程号 " + code).font(.caption.monospacedDigit()).foregroundStyle(.secondary) }
            }
            Section {
                if links.isEmpty {Text(L10n.t("缺少课名，无法按课程搜索猫咖。", "Missing course name; cannot search NekoHub.")).foregroundStyle(.secondary)}
                ForEach(links) { link in
                    Link(destination:link.url) { Label(link.label,systemImage:"arrow.up.right.square") }
                }
            } header: {Text(L10n.t("理工猫咖 · 同学分享", "NekoHub · Student Shares"))}
              footer: {Text(sameName ? L10n.t("名录里有同名课程；到猫咖后请核对班级。", "Multiple courses share this name; verify your class on NekoHub.") : L10n.t("按课名查找，在浏览器打开。", "Searches by course name and opens in browser."))}
            Section {
                if let catalog=app.resources {
                    let matches=CourseMaterialLinks.school(catalog.items,code:code,name:name)
                    Text(L10n.isEnglish ? "Local index · \(catalog.updatedAt.prefix(10))" : "本地索引 · " + String(catalog.updatedAt.prefix(10))).font(.caption).foregroundStyle(.secondary)
                    if matches.isEmpty {Text(L10n.t("没有与完整课名或课程号匹配的资料。", "No matching resources found for this course.")).foregroundStyle(.secondary)}
                    ForEach(matches) { item in
                        if let url=URL(string:item.href) { Link(item.title,destination:url) }
                    }
                } else {Text(L10n.t("公开索引未能读取。", "Public resource index unavailable.")).foregroundStyle(.secondary)}
                NavigationLink(L10n.t("浏览教务处全部资料", "Browse All Academic Resources")) { ResourcesView() }
            } header: {Text(L10n.t("教务处 · 公开目录", "Academic Affairs · Public Index"))}
        }
        .navigationTitle(L10n.t("课程资料", "Course Materials"))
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
        .navigationTitle(L10n.t("课程库检索", "Course Catalog"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await doSearch() }
        .sheet(item: $selectedItem) { item in
            NavigationStack {
                List {
                    Section(item.courseName) {
                        LabeledContent(L10n.t("课程号", "Course Code"), value: item.courseId)
                        LabeledContent(L10n.t("学分", "Credits"), value: item.credit.ifEmpty("—"))
                        LabeledContent(L10n.t("学时", "Hours"), value: item.hours.ifEmpty("—"))
                        LabeledContent(L10n.t("开课院系", "Department"), value: item.college.ifEmpty("—"))
                        LabeledContent(L10n.t("考核方式", "Assessment"), value: item.examWay.ifEmpty("—"))
                        LabeledContent(L10n.t("任课教师", "Instructor"), value: item.teacher.ifEmpty("—"))
                    }
                    Section {
                        Button {
                            app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "manager/querycourse/index.jsdo", title: L10n.t("全校开课查询", "Course Offerings"))
                        } label: {
                            Label(L10n.t("在教务原站查看", "Open in Academic Portal"), systemImage: "safari")
                        }
                    }
                }
                .navigationTitle(L10n.t("课程信息", "Course Info"))
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium])
            .adaptiveSheetSizing(.form)
        }
    }

    private var librarySearchCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                Text(L10n.t("课程库检索", "Course Catalog")).font(.headline)
                Text(L10n.t("查询全校开设课程：课程号、课程名、学分、学时与开课院系。", "Search university-wide courses by code, title, credits, hours, or department."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Picker(L10n.t("查询方式", "Search By"), selection: $fieldIndex) {
                    Text(L10n.t("按课程名", "By Name")).tag(0)
                    Text(L10n.t("按课程号", "By Code")).tag(1)
                }
                .pickerStyle(.segmented)
                TextField(fieldIndex == 1 ? L10n.t("输入课程号，例如 A08", "Enter course code, e.g. A08") : L10n.t("输入课程名，例如 高等数学", "Enter course name"), text: $query)
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .submitLabel(.search)
                    .onSubmit { Task { await doSearch() } }
                Button {
                    Task { await doSearch() }
                } label: {
                    HStack {
                        if loading { ProgressView().tint(.white).controlSize(.small) }
                        Text(L10n.t("查询", "Search")).frame(maxWidth: .infinity)
                    }
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)

                HStack {
                    Text(L10n.t("结果来自教务课程库", "Sourced from Academic Portal catalog")).font(.caption2).foregroundStyle(.secondary)
                    Spacer()
                    Button(L10n.t("教务原站", "Portal")) {
                        app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "manager/querycourse/index.jsdo", title: L10n.t("全校开课查询", "Course Offerings"))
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
                    Text(L10n.t("检索结果", "Results")).font(.headline)
                    Spacer()
                    Text(L10n.isEnglish ? "\(app.courseLibrary.count) courses" : "共 \(app.courseLibrary.count) 门课程")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                if app.courseLibrary.isEmpty {
                    Text(L10n.t("没有匹配的课程，试试更短的关键词。", "No matching courses. Try a shorter keyword."))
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
                                            .foregroundStyle(.primary)
                                        Text(item.courseName)
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                            .lineLimit(1)
                                    }
                                    Text([item.credit.isEmpty ? "" : (L10n.isEnglish ? "\(item.credit) cr" : "\(item.credit) 学分"), item.hours.isEmpty ? "" : (L10n.isEnglish ? "\(item.hours) hrs" : "\(item.hours) 学时"), item.college].filter { !$0.isEmpty }.joined(separator: " · "))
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
        .navigationTitle(L10n.t("教学评价助手", "Course Evaluation"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await app.loadEvaluations() }
        .alert(L10n.t("确认批量教学评价", "Confirm Batch Evaluation"), isPresented: $confirm) {
            Button(L10n.t("确认使用以上配置提交", "Submit with These Settings")) {
                #if DEBUG
                if app.isDemoMode {
                    app.submitDemoEvaluations(ids: selectedIds)
                    statusMessage = L10n.t("演示模式已更新本地状态为「已评估」", "Demo mode marked selected courses as Evaluated locally")
                    selectedIds.removeAll()
                } else {
                    statusMessage = L10n.t("正式环境请在内置教务原站确认问卷提交", "Please submit evaluations inside the Academic Portal browser.")
                }
                #else
                statusMessage = L10n.t("正式环境请在内置教务原站确认问卷提交", "Please submit evaluations inside the Academic Portal browser.")
                #endif
            }
            Button(L10n.t("取消", "Cancel"), role: .cancel) {}
        } message: {
            #if DEBUG
            Text(L10n.isEnglish ? "Rating: \(defaultLevel)\nComment: \(commentText)\nDemo mode updates local state only." : "评分：\(defaultLevel)\n评语：\(commentText)\n演示模式仅更新本地状态，不会向学校提交。")
            #else
            Text(L10n.isEnglish ? "Rating: \(defaultLevel)\nComment: \(commentText)" : "评分：\(defaultLevel)\n评语：\(commentText)")
            #endif
        }
        .sheet(item: $resultTask) { task in
            NavigationStack {
                List {
                    Section(task.courseName) {
                        LabeledContent(L10n.t("教师", "Instructor"), value: task.teacher)
                        LabeledContent(L10n.t("状态", "Status"), value: L10n.mapEvaluationStatus(task.status))
                        LabeledContent(L10n.t("评价等级", "Rating"), value: defaultLevel)
                    }
                }
                .navigationTitle(L10n.t("评教结果", "Evaluation Result"))
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.medium])
            .adaptiveSheetSizing(.form)
        }
    }

    private var evaluationActionsCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("自动获取本学期评教任务，统一选择默认评价等级与评语后批量提交。", "Fetch this term's evaluation tasks and apply a default rating and comment."))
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
                        Label(L10n.t("刷新列表", "Refresh"), systemImage: "arrow.clockwise")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)

                    Button {
                        let pending = app.evaluations.filter { !$0.completed }.map(\.id)
                        selectedIds = Set(pending)
                        statusMessage = L10n.isEnglish ? "Selected \(pending.count) pending courses" : "已全选 \(pending.count) 门待评课程"
                    } label: {
                        Text(L10n.t("全选待评", "Select Pending"))
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }

                Button {
                    confirm = true
                } label: {
                    let count = selectedIds.isEmpty ? app.evaluations.filter { !$0.completed }.count : selectedIds.count
                    Text(L10n.isEnglish ? "Evaluate Selected (\(count))" : "一键评教（\(count) 门）")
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
                Text(L10n.t("统一评价配置", "Default Evaluation Settings")).font(.headline)
                Picker(L10n.t("默认评分", "Default Rating"), selection: $defaultLevel) {
                    ForEach(levels, id: \.self) { Text($0).tag($0) }
                }
                .pickerStyle(.segmented)
                TextField(L10n.t("评语内容", "Comment"), text: $commentText, axis: .vertical)
                    .lineLimit(2...4)
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
    }

    @ViewBuilder
    private var evaluationTasksColumn: some View {
        if app.evaluations.isEmpty {
            ContentUnavailableView(L10n.t("暂无评教任务", "No Evaluation Tasks"), systemImage: "checklist", description: Text(L10n.t("学校当前未返回评价记录，请确认评价是否开放", "No evaluation tasks returned by the portal.")))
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
                                Text("\(task.teacher) · \(L10n.mapEvaluationStatus(task.status))")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            Spacer()
                            if task.completed {
                                Button(L10n.t("查看结果", "Result")) {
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
                Text(app.confirmedProcessClass.map { L10n.isEnglish ? "This schedule does not list \"\($0.name)\"" : "这份进程表没有列出「\($0.name)」" } ?? L10n.t("还没有指定班级", "No Class Selected")).font(.headline)
                Button(L10n.t("选择班级", "Select Class"), action: openPicker).disabled(app.processClassScope == nil)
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
                    ContentUnavailableView(L10n.t("教学进程数据缺失", "Academic Calendar Unavailable"), systemImage: "calendar.badge.exclamationmark")
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
        .background(Color(.systemGroupedBackground))
        .onAppear { today = TeachingProcessDecoder.localDay() }
        .onChange(of: scenePhase) { _, phase in if phase == .active { today = TeachingProcessDecoder.localDay() } }
        .onReceive(NotificationCenter.default.publisher(for: .NSCalendarDayChanged)) { _ in today = TeachingProcessDecoder.localDay() }
        .navigationTitle(L10n.t("教学进程", "Academic Calendar & Phases"))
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
                .searchable(text: $classSearch, prompt: L10n.t("搜索班级", "Search class"))
                .navigationTitle(L10n.t("指定我的班级", "Select My Class"))
                .navigationBarTitleDisplayMode(.inline)
            }
            .adaptiveSheetSizing(.form)
        }
    }

    private func semesterHeaderCard(file: TeachingProcessFile, semester: ProcessSemester) -> some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text(L10n.t("本科教学进程", "Academic Calendar & Phases")).font(.headline)
                    Spacer()
                    if file.semesters.count > 1 {
                        Picker(L10n.t("选择学期", "Term"), selection: Binding(
                            get: { semester.id }, set: { selectedSemesterId = $0 }
                        )) {
                            ForEach(file.semesters) { item in Text(item.label).tag(item.id) }
                        }
                        .pickerStyle(.menu)
                    }
                }
                Text(L10n.isEnglish ? "\(semester.label) · \(semester.weeks.count) wks · \(semester.campuses.count) campuses / \(allClasses.count) classes" : "\(semester.label) · \(semester.weeks.count) 周 · \(semester.campuses.count) 校区 / \(allClasses.count) 个班")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Text(L10n.isEnglish ? "Source updated: \(file.sourceUpdatedAt)" : "原站更新日期：\(file.sourceUpdatedAt)")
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
                        Text(displayedClass == app.confirmedProcessClass ? L10n.t("我的班级", "My Class") : L10n.t("正在查看", "Viewing")).font(.caption).foregroundStyle(.secondary)
                        Text(klass.name).font(.title3.bold())
                        Text(L10n.isEnglish ? "\(klass.hours) hrs/week" : "周学时 \(klass.hours)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    if let previewClass, previewClass != app.confirmedProcessClass {
                        Button(L10n.t("设为我的班级", "Set as My Class")) {
                            app.setTeachingProcessClass(previewClass, for: app.processClassScope)
                            self.previewClass = nil
                        }.buttonStyle(.bordered).controlSize(.small).disabled(app.processClassScope == nil)
                    } else {
                        Button(L10n.t("换班级", "Change"), action: openPicker).buttonStyle(.bordered).controlSize(.small).disabled(app.processClassScope == nil)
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
                    Text(currentLabel.map(TeachingProcessDecoder.displayStageLabel) ?? L10n.t("原表未列本周安排", "Not listed for this week"))
                        .font(.headline)
                        .foregroundStyle(.primary)
                }

                Divider()
                Text(L10n.t("各周安排", "Weekly Schedule")).font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                ForEach(semester.weeks, id: \.w) { week in
                    let stage = TeachingProcessDecoder.classStage(cells, week: week.w)
                    let isCurrent = week.w == progress.week
                    HStack {
                        Text(L10n.weekLabel(week.w))
                            .font(.caption.weight(isCurrent ? .bold : .medium))
                            .foregroundStyle(isCurrent ? AppTheme.brand : .primary)
                            .frame(width: 60, alignment: .leading)
                        Text(stage.map(TeachingProcessDecoder.displayStageLabel) ?? L10n.t("原表未列安排", "Not listed"))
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
            DisclosureGroup(L10n.isEnglish ? "All Classes (\(allClasses.count))" : "全部班级的进程（\(allClasses.count)）", isExpanded: $showAllClasses) {
                VStack(alignment: .leading, spacing: 8) {
                    TextField(L10n.t("搜索班级，例如：软件、电气", "Search class name"), text: $classSearch)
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
            DisclosureGroup(L10n.t("符号与阶段说明", "Legend & Phase Notes"), isExpanded: $showLegend) {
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
