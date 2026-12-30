import SwiftUI

struct TimetableView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.tabBarPlacement) private var tabBarPlacement

    @State private var showWeekPicker = false
    @State private var showOptions = false
    @State private var optionsScope: TimetableAcademicScope?
    @State private var legacyToRestore: TimetableLegacyItem?
    @State private var restoreError = ""
    @State private var selectedCell: TimetableCell?
    @State private var selectedUnarranged: UnarrangedCourse?
    @State private var selectedLessonIndex: Int = 0
    @State private var addRequest: AddCourseRequest?
    @State private var editRequest: EditCustomRequest?
    @State private var rescheduleRequest: RescheduleRequest?
    @State private var pendingMove: TimetableCell?
    @State private var toastMessage = ""

    private struct AddCourseRequest: Identifiable {
        var id = UUID()
        var day: Int
        var section: Int
        var prefillName: String
        var prefillTeacher: String
        var expectedScope: TimetableAcademicScope?
    }

    private struct EditCustomRequest: Identifiable {
        var id = UUID()
        var entry: CustomCourseEntry
        var expectedScope: TimetableAcademicScope?
    }

    private struct RescheduleRequest: Identifiable {
        var id = UUID()
        var cell: TimetableCell
        var presetDay: Int?
        var presetSection: Int?
        var expectedScope: TimetableAcademicScope?
    }

    private var isRegularWidth: Bool {
        horizontalSizeClass == .regular
    }

    private var hasBottomTabBar: Bool {
        if let placement = tabBarPlacement {
            return placement == .bottomBar
        }
        return !isRegularWidth
    }

    private var weekCells: [TimetableCell] {
        app.effectiveCells(week: app.selectedWeek)
    }

    private var atNow: Bool {
        if app.timetableViewMode == .day {
            return app.selectedWeek == app.currentWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()
        }
        return app.selectedWeek == app.currentWeek
    }

    var body: some View {
        VStack(spacing: 0) {
            AppStatusBannerBar()

            if app.timetableViewMode != .lesson {
                controlBar
            }

            if app.rescheduleMode {
                rescheduleBanner
            }

            if !toastMessage.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(AppTheme.emerald)
                    Text(toastMessage).font(.caption.weight(.medium))
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .background(AppTheme.emerald.opacity(0.12))
            }

            Group {
                switch app.timetableViewMode {
                case .week:
                    weekGridContent
                case .day:
                    dayAgendaContent
                case .lesson:
                    lessonDeckContent
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(app.timetableViewMode == .lesson ? L10n.t("课表", "Schedule") : L10n.weekLabel(app.selectedWeek))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                Button {
                    showWeekPicker = true
                } label: {
                    HStack(spacing: 4) {
                        Text(L10n.weekLabel(app.selectedWeek))
                            .font(.headline)
                            .foregroundStyle(.primary)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(Color(.tertiarySystemFill).opacity(0.7), in: Capsule())
                }
                .buttonStyle(.plain)
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                if !atNow {
                    Button(app.timetableViewMode == .day ? L10n.t("今天", "Today") : L10n.t("本周", "This Week")) {
                        app.selectedWeek = app.currentWeek
                        app.selectedDay = TimetableLogic.todayDayOfWeek()
                    }
                    .font(.subheadline.weight(.semibold))
                }
                Button {
                    openAddSheet(day: app.selectedDay, section: 1)
                } label: {
                    Image(systemName: "plus")
                }
                .accessibilityLabel(L10n.t("添加实验或自定义课程", "Add Lab or Custom Class"))

                Button {
                    optionsScope = app.timetableEditingScope
                    restoreError = ""
                    showOptions = true
                } label: {
                    Image(systemName: "slider.horizontal.3")
                }
                .accessibilityLabel(L10n.t("课表显示与工具", "Schedule Options"))
            }
        }
        .refreshable {
            await app.syncAll(manual: true)
        }
        .onChange(of: app.pendingTimetableJump) { _, jump in
            guard let jump else { return }
            app.selectedWeek = jump.week
            app.selectedDay = jump.day
            if !jump.message.isEmpty {
                toastMessage = jump.message
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 3_000_000_000)
                    if toastMessage == jump.message { toastMessage = "" }
                }
            }
            app.pendingTimetableJump = nil
        }
        .onChange(of: app.timetableViewMode) { _, _ in
            app.persistPreferences()
        }
        .onChange(of: app.activeTermScope) { _, _ in
            selectedCell = nil
            selectedUnarranged = nil
            pendingMove = nil
            app.rescheduleMode = false
        }
        .onChange(of: app.selectedWeek) { _, _ in
            selectedLessonIndex = 0
        }
        .sheet(isPresented: $showWeekPicker) {
            weekPickerSheet
        }
        .sheet(isPresented: $showOptions) {
            optionsSheet
        }
        .inspector(isPresented: Binding(
            get: { isRegularWidth && app.timetableViewMode != .day && selectedCell != nil },
            set: { if !$0 { selectedCell = nil } }
        )) {
            if let cell = selectedCell {
                NavigationStack {
                    CourseDetailContent(
                        cell: cell,
                        week: app.selectedWeek,
                        onClose: { selectedCell = nil },
                        onEditCustom: { entry in
                            editRequest = EditCustomRequest(entry: entry, expectedScope: app.timetableEditingScope)
                        },
                        onReschedule: { target in
                            rescheduleRequest = RescheduleRequest(cell: target, expectedScope: app.timetableEditingScope)
                        }
                    )
                    .navigationTitle(L10n.t("课程详情", "Course Details"))
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .confirmationAction) {
                            Button(L10n.t("关闭", "Close")) { selectedCell = nil }
                        }
                    }
                }
                .inspectorColumnWidth(min: 300, ideal: 360, max: 440)
            }
        }
        .sheet(item: Binding(
            get: { isRegularWidth ? nil : selectedCell },
            set: { selectedCell = $0 }
        )) { cell in
            CourseDetailSheet(
                cell: cell,
                week: app.selectedWeek,
                onEditCustom: { entry in
                    editRequest = EditCustomRequest(entry: entry, expectedScope: app.timetableEditingScope)
                },
                onReschedule: { target in
                    rescheduleRequest = RescheduleRequest(cell: target, expectedScope: app.timetableEditingScope)
                }
            )
        }
        .sheet(item: $selectedUnarranged) { item in
            UnarrangedDetailSheet(item: item) {
                openAddSheet(day: app.selectedDay, section: 1, name: item.courseName, teacher: item.teacher)
            }
        }
        .sheet(item: $addRequest) { req in
            CustomCourseEditorSheet(
                prefillName: req.prefillName,
                prefillTeacher: req.prefillTeacher,
                initialWeek: app.selectedWeek,
                initialDay: req.day,
                initialSection: req.section,
                expectedScope: req.expectedScope
            )
        }
        .sheet(item: $editRequest) { req in
            CustomCourseEditorSheet(
                editingEntry: req.entry,
                initialWeek: app.selectedWeek,
                initialDay: req.entry.day,
                initialSection: req.entry.sectionIndex,
                expectedScope: req.expectedScope
            )
        }
        .sheet(item: $rescheduleRequest) { req in
            RescheduleCourseSheet(
                cell: req.cell,
                originWeek: app.selectedWeek,
                presetDay: req.presetDay,
                presetSection: req.presetSection,
                expectedScope: req.expectedScope
            )
        }
    }

    // MARK: - Top Control Bar

    private var controlBar: some View {
        VStack(spacing: 10) {
            HStack {
                Text(controlSubtitle)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(app.selectedWeek == app.currentWeek ? AppTheme.brand : .secondary)
                    .lineLimit(1)
                Spacer()
                Picker(L10n.t("视图", "View"), selection: $app.timetableViewMode) {
                    ForEach(TimetableViewMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
                .frame(width: isRegularWidth ? 220 : 150)
            }

            if app.timetableViewMode == .day {
                dayStrip
                    .frame(maxWidth: isRegularWidth ? 680 : .infinity)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(maxWidth: 1240)
        .frame(maxWidth: .infinity)
        .background(Color(.secondarySystemGroupedBackground))
    }

    private var controlSubtitle: String {
        if app.timetableViewMode == .day {
            let date = TimetableLogic.dateFor(week: app.selectedWeek, day: app.selectedDay, currentWeek: app.currentWeek)
            let isToday = app.selectedWeek == app.currentWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()
            let count = weekCells.filter { $0.day == app.selectedDay && !$0.isMovedOut && !$0.isCancelled }.count
            return "\(L10n.shortDate(date)) · \(isToday ? L10n.t("今天", "Today") : L10n.weekdayShort(app.selectedDay)) · \(count > 0 ? (L10n.isEnglish ? "\(count) classes" : "\(count) 节课") : L10n.t("无课", "Free"))"
        } else {
            let month = TimetableLogic.monthTitle(week: app.selectedWeek, currentWeek: app.currentWeek)
            let weekTag = app.selectedWeek == app.currentWeek ? L10n.t("本周", "Current") : L10n.t("非本周", "Other Week")
            let count = weekCells.filter { !$0.isMovedOut && !$0.isCancelled }.count
            return "\(month) · \(weekTag) · \(count > 0 ? (L10n.isEnglish ? "\(count) classes" : "\(count) 节课") : L10n.t("本周无课", "No Classes"))"
        }
    }

    private var rescheduleBanner: some View {
        HStack(spacing: 8) {
            Image(systemName: "arrow.left.arrow.right")
                .foregroundStyle(AppTheme.amber)
            Text(pendingMove == nil ? (L10n.isEnglish ? "Week \(app.selectedWeek) Move: tap a class" : "第 \(app.selectedWeek) 周调课：轻点选课") : (L10n.isEnglish ? "Selected \"\(pendingMove?.courseName ?? "")\" — tap destination" : "已选「\(pendingMove?.courseName ?? "")」，轻点目标格"))
                .font(.caption.weight(.medium))
                .lineLimit(1)
            Spacer()
            if pendingMove != nil {
                Button(L10n.t("重选", "Reselect")) { pendingMove = nil }
                    .font(.caption.weight(.semibold))
            }
            Button(L10n.t("退出", "Exit")) {
                pendingMove = nil
                app.rescheduleMode = false
            }
            .font(.caption.weight(.semibold))
            .foregroundStyle(.red)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(AppTheme.amber.opacity(0.16))
    }

    // MARK: - Week Grid View

    private var weekGridContent: some View {
        let days = TimetableLogic.resolveVisibleDays(
            cells: weekCells,
            week: app.selectedWeek,
            currentWeek: app.currentWeek,
            hideWeekend: app.hideWeekend,
            rescheduleMode: app.rescheduleMode
        )
        let todayDay = TimetableLogic.todayDayOfWeek()
        let currentHighlight = app.selectedWeek == app.currentWeek ? TimetableLogic.currentSlotHighlight(mode: .combine) : nil
        let slots = app.sectionMode == .combine ? TimetableLogic.combineSlots : TimetableLogic.baseSlots

        return GeometryReader { geo in
            let isRegular = isRegularWidth
            let timeAxisWidth: CGFloat = isRegular ? 46 : 32
            let colSpacing: CGFloat = isRegular ? 5 : 3
            let horizontalInset: CGFloat = isRegular ? 16 : 6
            let cardInnerPad: CGFloat = isRegular ? 10 : 6
            let availableForCols = geo.size.width - (horizontalInset + cardInnerPad) * 2 - timeAxisWidth - CGFloat(max(0, days.count)) * colSpacing
            let estimatedColWidth = availableForCols / CGFloat(max(1, days.count))
            let needsHorizontalScroll = estimatedColWidth < 62
            let showTeacher = !needsHorizontalScroll && estimatedColWidth >= 100
            let rowHeight: CGFloat = {
                if app.sectionMode == .combine {
                    if isRegular {
                        return max(108, min(144, (geo.size.height - 104) / 6))
                    }
                    return 104
                }
                return isRegular ? 58 : 52
            }()

            ScrollView {
                VStack(spacing: 12) {
                    if app.timetable.cells.isEmpty && app.overrides.customCourses.isEmpty {
                        ContentUnavailableView(L10n.t("暂无课表数据", "No Schedule Data"), systemImage: "calendar", description: Text(L10n.t("下拉刷新同步教务课表，或点击右上角 + 添加课程", "Pull to refresh or tap + to add a custom class")))
                            .padding(.top, 60)
                    } else {
                        Group {
                            if needsHorizontalScroll {
                                ScrollView(.horizontal, showsIndicators: false) {
                                    gridTable(
                                        days: days,
                                        slots: slots,
                                        todayDay: todayDay,
                                        currentHighlight: currentHighlight,
                                        rowHeight: rowHeight,
                                        fixedColWidth: 68,
                                        timeAxisWidth: timeAxisWidth,
                                        colSpacing: colSpacing,
                                        showTeacher: false
                                    )
                                }
                            } else {
                                gridTable(
                                    days: days,
                                    slots: slots,
                                    todayDay: todayDay,
                                    currentHighlight: currentHighlight,
                                    rowHeight: rowHeight,
                                    fixedColWidth: nil,
                                    timeAxisWidth: timeAxisWidth,
                                    colSpacing: colSpacing,
                                    showTeacher: showTeacher
                                )
                            }
                        }
                        .padding(cardInnerPad)
                        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                        .padding(.horizontal, horizontalInset)
                    }

                    if !app.timetable.unarranged.isEmpty {
                        unarrangedSection
                            .padding(.horizontal, isRegular ? 16 : 12)
                    }
                }
                .adaptiveReadableWidth(1280)
                .padding(.top, 10)
                .adaptiveScrollBottomPadding(compact: 124, regular: 32)
            }
        }
    }

    private func gridTable(
        days: [Int],
        slots: [TimeSlot],
        todayDay: Int,
        currentHighlight: CurrentSlotHighlight?,
        rowHeight: CGFloat,
        fixedColWidth: CGFloat?,
        timeAxisWidth: CGFloat,
        colSpacing: CGFloat,
        showTeacher: Bool
    ) -> some View {
        VStack(spacing: isRegularWidth ? 6 : 5) {
            HStack(spacing: colSpacing) {
                Text(TimetableLogic.monthTitle(week: app.selectedWeek, currentWeek: app.currentWeek))
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: timeAxisWidth)
                ForEach(days, id: \.self) { day in
                    let isToday = app.selectedWeek == app.currentWeek && day == todayDay
                    VStack(spacing: 1) {
                        Text(TimetableLogic.dayNames[day - 1])
                            .font(isRegularWidth ? .caption.weight(isToday ? .bold : .semibold) : .caption2.weight(isToday ? .bold : .medium))
                        Text(TimetableLogic.dayDateLabel(week: app.selectedWeek, day: day, currentWeek: app.currentWeek))
                            .font(.caption2)
                            .foregroundStyle(isToday ? .white.opacity(0.9) : .secondary)
                    }
                    .foregroundStyle(isToday ? .white : .primary)
                    .frame(width: fixedColWidth)
                    .frame(maxWidth: fixedColWidth == nil ? .infinity : nil)
                    .padding(.vertical, isRegularWidth ? 7 : 5)
                    .background(isToday ? AppTheme.brand : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }

            ForEach(slots) { slot in
                let combineSection = app.sectionMode == .combine ? slot.period : ((slot.period + 1) / 2)
                let isCurrentPeriod = app.sectionMode == .combine && currentHighlight?.period == slot.period
                HStack(alignment: .top, spacing: colSpacing) {
                    VStack(spacing: 1) {
                        Text("\(slot.period)")
                            .font((isRegularWidth ? Font.caption : Font.caption2).bold())
                            .foregroundStyle(isCurrentPeriod ? .white : .primary)
                            .padding(.horizontal, 5)
                            .padding(.vertical, 1)
                            .background(isCurrentPeriod ? AppTheme.brand : Color.clear, in: Capsule())
                        Text(slot.start)
                            .font(.system(size: isRegularWidth ? 10 : 8.5))
                            .foregroundStyle(.secondary)
                        if app.sectionMode == .combine {
                            Text(slot.end)
                                .font(.system(size: isRegularWidth ? 10 : 8.5))
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .frame(width: timeAxisWidth, height: rowHeight, alignment: .center)

                    ForEach(days, id: \.self) { day in
                        let isTodayCol = app.selectedWeek == app.currentWeek && day == todayDay
                        let matches = weekCells.filter { $0.day == day && $0.sectionIndex == combineSection }
                        gridCell(
                            matches: matches,
                            day: day,
                            section: combineSection,
                            height: rowHeight,
                            isTodayCol: isTodayCol,
                            fixedColWidth: fixedColWidth,
                            showTeacher: showTeacher
                        )
                    }
                }
            }
        }
    }

    private func gridCell(
        matches: [TimetableCell],
        day: Int,
        section: Int,
        height: CGFloat,
        isTodayCol: Bool,
        fixedColWidth: CGFloat?,
        showTeacher: Bool
    ) -> some View {
        let activeMatches = matches.filter { !$0.isMovedOut }
        return ZStack {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(isTodayCol ? AppTheme.brand.opacity(0.06) : Color(.tertiarySystemGroupedBackground).opacity(0.65))
                .overlay {
                    if app.rescheduleMode && pendingMove != nil && activeMatches.isEmpty {
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .strokeBorder(AppTheme.brand.opacity(0.45), style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
                    }
                }

            if matches.isEmpty {
                if app.rescheduleMode && pendingMove != nil {
                    Text(L10n.t("调至", "Move"))
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(AppTheme.brand)
                }
            } else {
                VStack(spacing: 2) {
                    ForEach(matches.prefix(2)) { cell in
                        courseGridCard(
                            cell,
                            compact: matches.count > 1 || app.sectionMode == .base,
                            showTeacher: showTeacher
                        )
                    }
                }
                .padding(1)
            }
        }
        .frame(width: fixedColWidth)
        .frame(maxWidth: fixedColWidth == nil ? .infinity : nil)
        .frame(height: height)
        .contentShape(Rectangle())
        .onTapGesture {
            if app.rescheduleMode, let moveSource = pendingMove, matches.isEmpty {
                rescheduleRequest = RescheduleRequest(cell: moveSource, presetDay: day, presetSection: section, expectedScope: app.timetableEditingScope)
                pendingMove = nil
            } else if matches.isEmpty {
                openAddSheet(day: day, section: section)
            }
        }
    }

    private func courseGridCard(_ cell: TimetableCell, compact: Bool, showTeacher: Bool) -> some View {
        let isWeekActive = cell.isCustomCourse || cell.isRescheduled || TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: app.selectedWeek)
        let isSelectedForMove = pendingMove?.id == cell.id
        let isInspectorSelected = isRegularWidth && selectedCell?.id == cell.id
        let baseColor = AppTheme.courseColor(cell.courseName)

        return Group {
            if cell.isMovedOut {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.t("已调出", "Moved"))
                        .font(.system(size: 8.5, weight: .semibold))
                        .foregroundStyle(.secondary)
                    Text(cell.courseName)
                        .font(.system(size: showTeacher ? 11 : 10, weight: .medium))
                        .strikethrough()
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                    if !compact && !cell.movedToLabel.isEmpty {
                        Text("→ \(cell.movedToLabel)")
                            .font(.system(size: 8.5))
                            .foregroundStyle(.tertiary)
                            .lineLimit(1)
                    }
                }
                .padding(showTeacher ? 7 : 5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(Color(.tertiarySystemFill).opacity(0.55), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 9, style: .continuous)
                        .strokeBorder(Color.secondary.opacity(0.45), style: StrokeStyle(lineWidth: 1, dash: [3, 2]))
                )
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    if !compact, let badge = cellBadge(cell, isWeekActive: isWeekActive) {
                        Text(badge)
                            .font(.system(size: showTeacher ? 9.5 : 8.5, weight: .bold))
                            .padding(.horizontal, 5)
                            .padding(.vertical, 1)
                            .background(.white.opacity(0.24), in: Capsule())
                    }
                    Text(cell.courseName)
                        .font(.system(size: compact ? (showTeacher ? 10.5 : 9.5) : (showTeacher ? 12.5 : 11), weight: .bold))
                        .lineLimit(compact ? 2 : 3)
                        .minimumScaleFactor(0.86)
                    if !compact {
                        Spacer(minLength: 1)
                        Text(cell.location.ifEmpty(L10n.t("待定", "TBD")))
                            .font(.system(size: showTeacher ? 10.5 : 9.5, weight: .medium))
                            .opacity(0.94)
                            .lineLimit(2)
                            .minimumScaleFactor(0.85)
                        if showTeacher && !cell.teacher.isEmpty {
                            Text(cell.teacher)
                                .font(.system(size: 9.5))
                                .opacity(0.82)
                                .lineLimit(1)
                        }
                    }
                }
                .padding(showTeacher ? 7 : 5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(baseColor.opacity((isWeekActive && !cell.isCancelled) ? 0.88 : 0.36), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .foregroundStyle((isWeekActive && !cell.isCancelled) ? .white : .primary)
                .overlay {
                    if isSelectedForMove || isInspectorSelected {
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(isSelectedForMove ? AppTheme.brand : Color.white.opacity(0.85), lineWidth: 2)
                    }
                }
            }
        }
        .onTapGesture {
            if app.rescheduleMode {
                if let moveSource = pendingMove {
                    if moveSource.id == cell.id {
                        pendingMove = nil
                    } else {
                        rescheduleRequest = RescheduleRequest(cell: moveSource, presetDay: cell.day, presetSection: cell.sectionIndex, expectedScope: app.timetableEditingScope)
                        pendingMove = nil
                    }
                } else if !cell.isMovedOut && !cell.isCustomCourse && !cell.isCancelled {
                    pendingMove = cell
                } else {
                    selectedCell = cell
                }
            } else {
                selectedCell = cell
            }
        }
        .contextMenu {
            Button {
                selectedCell = cell
            } label: {
                Label(L10n.t("查看详情", "Details"), systemImage: "info.circle")
            }
            if !cell.isExam && !cell.isMovedOut && !cell.isCustomCourse && !cell.isCancelled {
                Button {
                    rescheduleRequest = RescheduleRequest(cell: cell, expectedScope: app.timetableEditingScope)
                } label: {
                    Label(L10n.t("临时调课", "Reschedule"), systemImage: "arrow.left.arrow.right")
                }
            }
        }
    }

    private func cellBadge(_ cell: TimetableCell, isWeekActive: Bool) -> String? {
        if cell.isCancelled { return L10n.t("停课", "Off") }
        if cell.isExam { return L10n.t("考试", "Exam") }
        if cell.isCustomCourse { return cell.customCategory == "lab" ? L10n.t("实验", "Lab") : L10n.t("自定", "Custom") }
        if cell.isRescheduled { return L10n.t("调课", "Moved") }
        if !isWeekActive { return L10n.t("非本周", "Other") }
        return nil
    }

    // MARK: - Day Agenda View

    private var dayStrip: some View {
        let todayDay = TimetableLogic.todayDayOfWeek()
        return HStack(spacing: 4) {
            ForEach(1...7, id: \.self) { day in
                let isSelected = app.selectedDay == day
                let isToday = app.selectedWeek == app.currentWeek && day == todayDay
                let hasClass = weekCells.contains { $0.day == day && !$0.isMovedOut && !$0.isCancelled }
                Button {
                    app.selectedDay = day
                } label: {
                    VStack(spacing: 3) {
                        Text(TimetableLogic.dayShortNames[day - 1])
                            .font(.caption2.weight(.medium))
                        Text(TimetableLogic.dayDateLabel(week: app.selectedWeek, day: day, currentWeek: app.currentWeek))
                            .font(.caption.weight(isSelected || isToday ? .bold : .regular))
                        Circle()
                            .fill(hasClass ? (isSelected ? .white : AppTheme.brand) : .clear)
                            .frame(width: 4, height: 4)
                    }
                    .foregroundStyle(isSelected ? .white : (isToday ? AppTheme.brand : .primary))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .background(
                        isSelected ? AppTheme.brand : (isToday ? AppTheme.brand.opacity(0.14) : Color.clear),
                        in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var dayAgendaContent: some View {
        let dayCells = weekCells.filter { $0.day == app.selectedDay }.sorted { $0.sectionIndex < $1.sectionIndex }
        let activeCount = dayCells.filter { !$0.isMovedOut && !$0.isCancelled }.count
        let date = TimetableLogic.dateFor(week: app.selectedWeek, day: app.selectedDay, currentWeek: app.currentWeek)
        let isToday = app.selectedWeek == app.currentWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()

        return GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (isRegularWidth && geo.size.width >= 720) || reserved.hasActiveDivision

            if useSplit {
                AdaptiveSplitArrangement(
                    spacing: 16,
                    preferSideBySide: true,
                    hasActiveDivision: reserved.hasActiveDivision,
                    secondaryFixedWidth: geo.size.width >= 980 ? 390 : 330
                ) {
                    dayTimelineScroll(
                        dayCells: dayCells,
                        activeCount: activeCount,
                        date: date,
                        isToday: isToday,
                        includeUnarranged: false
                    )
                } secondary: {
                    dayDetailCompanionPane(dayCells: dayCells, activeCount: activeCount)
                }
                .padding(.horizontal, 12)
            } else {
                dayTimelineScroll(
                    dayCells: dayCells,
                    activeCount: activeCount,
                    date: date,
                    isToday: isToday,
                    includeUnarranged: true
                )
            }
        }
    }

    private func dayTimelineScroll(
        dayCells: [TimetableCell],
        activeCount: Int,
        date: Date,
        isToday: Bool,
        includeUnarranged: Bool
    ) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text("\(L10n.shortDate(date)) · \(L10n.weekdayShort(app.selectedDay))")
                                .font(.headline)
                            if isToday {
                                StatusPill(text: L10n.t("今天", "Today"), color: AppTheme.brand)
                            }
                        }
                        Text(activeCount == 0 ? L10n.t("全天空闲，适合自习或休息", "No classes today — free for study or rest") : (L10n.isEnglish ? "\(activeCount) classes · ~\(activeCount * 2) hrs" : "共 \(activeCount) 节课程 · 约 \(activeCount * 2) 学时"))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button {
                        let used = Set(dayCells.map(\.sectionIndex))
                        let freeSlot = (1...6).first { !used.contains($0) } ?? 1
                        openAddSheet(day: app.selectedDay, section: freeSlot)
                    } label: {
                        Label(L10n.t("添加", "Add"), systemImage: "plus")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }

                if dayCells.isEmpty {
                    GlassCard(padding: 24) {
                        VStack(spacing: 10) {
                            IconTile(systemImage: "calendar.badge.checkmark", tint: AppTheme.emerald, size: 48)
                            Text(isToday ? L10n.t("今天没有安排课程", "No Classes Today") : L10n.t("这一天没有安排课程", "No Classes on This Day"))
                                .font(.headline)
                            Text(L10n.t("好好休息、去自习，或手动补充实验课与个人日程", "Rest, study, or add a lab or personal event."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                            Button(L10n.t("添加实验 / 个人日程", "Add Lab / Event")) {
                                openAddSheet(day: app.selectedDay, section: 1)
                            }
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    ForEach(Array(dayCells.enumerated()), id: \.element.id) { index, cell in
                        dayTimelineRow(cell: cell, isLast: index == dayCells.count - 1)
                    }
                }

                if includeUnarranged && !app.timetable.unarranged.isEmpty {
                    unarrangedSection
                }
            }
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 32)
        }
    }

    @ViewBuilder
    private func dayDetailCompanionPane(dayCells: [TimetableCell], activeCount: Int) -> some View {
        let focusedCell = selectedCell.flatMap { sel in dayCells.first(where: { $0.id == sel.id }) } ?? dayCells.first
        if let cell = focusedCell {
            VStack(spacing: 0) {
                CourseDetailContent(
                    cell: cell,
                    week: app.selectedWeek,
                    onClose: { selectedCell = nil },
                    onEditCustom: { entry in
                        editRequest = EditCustomRequest(entry: entry, expectedScope: app.timetableEditingScope)
                    },
                    onReschedule: { target in
                        rescheduleRequest = RescheduleRequest(cell: target, expectedScope: app.timetableEditingScope)
                    }
                )
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            }
            .padding(.vertical, 12)
        } else {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    GlassCard(padding: 18) {
                        VStack(alignment: .leading, spacing: 8) {
                            Label(L10n.t("当日安排概览", "Daily Summary"), systemImage: "sparkles")
                                .font(.headline)
                            Text(activeCount == 0 ? L10n.t("当日没有排课，点击任意课程卡片可在此查看详情与调课操作。", "No classes scheduled. Tap any class card to inspect details or reschedule.") : L10n.t("轻点左侧课程查看时间、教室与快捷调课选项。", "Select a class on the left for time, room, and rescheduling options."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                    if !app.timetable.unarranged.isEmpty {
                        unarrangedSection
                    }
                }
                .padding(.vertical, 16)
                .adaptiveScrollBottomPadding(compact: 40, regular: 32)
            }
        }
    }

    private func dayTimelineRow(cell: TimetableCell, isLast: Bool) -> some View {
        let range = TimetableLogic.slotTimeRange(for: cell)
        let status = TimetableLogic.courseStatusLabel(cell: cell, week: app.selectedWeek, currentWeek: app.currentWeek)
        let color = AppTheme.courseColor(cell.courseName)

        return HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .trailing, spacing: 2) {
                Text(range.start)
                    .font(.caption.monospacedDigit().weight(.bold))
                    .foregroundStyle(status.isOngoing ? AppTheme.brand : .primary)
                Text(range.end)
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(.secondary)
                Text(L10n.blockLabel(cell.sectionIndex))
                    .font(.system(size: 9))
                    .foregroundStyle(.tertiary)
            }
            .frame(width: 48, alignment: .trailing)

            VStack(spacing: 0) {
                Circle()
                    .fill(status.isOngoing ? AppTheme.brand : (status.isFinished ? Color.secondary.opacity(0.4) : color))
                    .frame(width: 10, height: 10)
                    .padding(.top, 6)
                if !isLast {
                    Rectangle()
                        .fill(Color.secondary.opacity(0.22))
                        .frame(width: 2)
                        .frame(maxHeight: .infinity)
                        .padding(.top, 4)
                }
            }

            Button {
                selectedCell = cell
            } label: {
                GlassCard(padding: 14, cornerRadius: 18) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(cell.courseName)
                                .font(.headline)
                                .strikethrough(cell.isMovedOut)
                                .foregroundStyle(cell.isMovedOut ? .secondary : .primary)
                            Spacer()
                            if cell.isMovedOut {
                                StatusPill(text: L10n.t("已调出", "Moved"), color: .secondary)
                            } else if cell.isCancelled {
                                StatusPill(text: L10n.t("已停课", "Cancelled"), color: .red)
                            } else if status.isOngoing {
                                StatusPill(text: L10n.t("上课中", "Ongoing"), color: AppTheme.brand)
                            } else if let badge = cellBadge(cell, isWeekActive: true) {
                                StatusPill(text: badge, color: color)
                            }
                        }
                        if cell.isMovedOut && !cell.movedToLabel.isEmpty {
                            Text(L10n.isEnglish ? "Moved to \(cell.movedToLabel)" : "已调出至 \(cell.movedToLabel)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            HStack(spacing: 12) {
                                Label(cell.location.ifEmpty(L10n.t("地点待定", "Room TBD")), systemImage: "mappin.and.ellipse")
                                if !cell.teacher.isEmpty {
                                    Label(cell.teacher, systemImage: "person")
                                }
                            }
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            if !cell.weeks.isEmpty || !cell.note.isEmpty {
                                Text([cell.weeks, cell.note].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                    }
                }
                .opacity(status.isFinished && !cell.isMovedOut ? 0.72 : 1)
            }
            .buttonStyle(.plain)
        }
    }

    // MARK: - Lesson Deck View (Aligned with Android LessonCourseCard + Wide Split Queue)

    private var lessonDeckContent: some View {
        let cells = weekCells.filter { !$0.isMovedOut }.sorted { ($0.day, $0.sectionIndex) < ($1.day, $1.sectionIndex) }
        let month = Calendar.current.component(.month, from: Date())
        let holidayKind: VacationKind = (month >= 5 && month <= 9) ? .summer : .winter

        return GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (isRegularWidth && geo.size.width >= 740) || reserved.hasActiveDivision

            VStack(spacing: 8) {
                Picker(L10n.t("视图", "View"), selection: $app.timetableViewMode) {
                    ForEach(TimetableViewMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
                .frame(maxWidth: isRegularWidth ? 320 : .infinity)
                .padding(.horizontal, 16)
                .padding(.top, 8)

                if cells.isEmpty {
                    ContentUnavailableView(L10n.t("本周暂无课程", "No Classes This Week"), systemImage: "sparkles", description: Text(L10n.t("好好休息，或切换其他教学周查看", "Take a break or switch to another teaching week")))
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1000 ? 340 : 290
                    ) {
                        lessonDeckPager(cells: cells, holidayKind: holidayKind, bottomPadding: hasBottomTabBar ? 108 : 28)
                            .frame(maxWidth: 540)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                    } secondary: {
                        lessonDeckQueuePane(cells: cells)
                    }
                    .padding(.horizontal, 16)
                } else {
                    lessonDeckPager(cells: cells, holidayKind: holidayKind, bottomPadding: hasBottomTabBar ? 108 : 28)
                        .frame(maxWidth: 540)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
        }
    }

    private func lessonDeckPager(cells: [TimetableCell], holidayKind: VacationKind, bottomPadding: CGFloat) -> some View {
        TabView(selection: $selectedLessonIndex) {
            ForEach(Array(cells.enumerated()), id: \.element.id) { idx, cell in
                lessonCard(cell, isNext: idx == 0)
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .padding(.bottom, bottomPadding)
                    .tag(idx)
            }
            lessonHolidayCard(kind: holidayKind)
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, bottomPadding)
                .tag(cells.count)
        }
        .tabViewStyle(.page(indexDisplayMode: .automatic))
    }

    private func lessonDeckQueuePane(cells: [TimetableCell]) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(L10n.t("本周课程队列", "This Week's Classes"))
                        .font(.headline)
                    Spacer()
                    StatusPill(text: L10n.isEnglish ? "\(cells.count)" : "\(cells.count) 节", color: AppTheme.brand)
                }
                .padding(.horizontal, 4)

                ForEach(Array(cells.enumerated()), id: \.element.id) { idx, cell in
                    let range = TimetableLogic.slotTimeRange(for: cell)
                    let isSelected = selectedLessonIndex == idx
                    let color = AppTheme.courseColor(cell.courseName)
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            selectedLessonIndex = idx
                        }
                    } label: {
                        HStack(spacing: 10) {
                            RoundedRectangle(cornerRadius: 2)
                                .fill(color)
                                .frame(width: 4, height: 34)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(cell.courseName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                    .lineLimit(1)
                                Text("\(L10n.weekdayShort(cell.day)) · \(range.start)–\(range.end) · \(cell.location.ifEmpty(L10n.t("待定", "TBD")))")
                                    .font(.caption2)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            if isSelected {
                                Image(systemName: "checkmark.circle.fill")
                                    .foregroundStyle(AppTheme.brand)
                            }
                        }
                        .padding(12)
                        .background(
                            isSelected ? AppTheme.brand.opacity(0.14) : Color(.secondarySystemGroupedBackground),
                            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.vertical, 10)
            .adaptiveScrollBottomPadding(compact: 108, regular: 28)
        }
    }

    private func lessonCard(_ cell: TimetableCell, isNext: Bool) -> some View {
        let range = TimetableLogic.slotTimeRange(for: cell)
        let status = TimetableLogic.courseStatusLabel(cell: cell, week: app.selectedWeek, currentWeek: app.currentWeek)
        let date = TimetableLogic.dateFor(week: app.selectedWeek, day: cell.day, currentWeek: app.currentWeek)
        let color = AppTheme.courseColor(cell.courseName)
        let statusText: String = {
            if cell.isCancelled { return L10n.t("已停课", "Cancelled") }
            if status.isOngoing { return cell.isExam ? L10n.t("考试进行中", "Exam Ongoing") : L10n.t("正在上课", "In Class") }
            if !status.isFinished && isNext { return cell.isExam ? L10n.t("下场考试", "Next Exam") : L10n.t("下节课", "Next Class") }
            if !status.isFinished { return cell.isExam ? L10n.t("后续考试", "Later Exam") : L10n.t("后续课程", "Later Class") }
            return cell.isExam ? L10n.t("考试已结束", "Exam Done") : L10n.t("已结束", "Done")
        }()
        let titleSize: CGFloat = {
            let len = cell.courseName.count
            if len <= 6 { return 40 }
            if len <= 10 { return 36 }
            if len <= 15 { return 32 }
            if len <= 22 { return 28 }
            return 24
        }()
        let scheduleHeader = "\(L10n.weekLabel(app.selectedWeek)) · \(L10n.weekdayShort(cell.day)) · \(L10n.shortDate(date))"

        return Button {
            selectedCell = cell
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                // Top: status + kind + week/date + oversized course name
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 8) {
                        HStack(spacing: 5) {
                            if status.isOngoing {
                                Circle().fill(.white).frame(width: 6, height: 6)
                            }
                            Text(statusText)
                                .font(.caption.weight(.bold))
                        }
                        .foregroundStyle(status.isOngoing ? .white : color)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(status.isOngoing ? color : color.opacity(0.16), in: Capsule())

                        if let badge = cellBadge(cell, isWeekActive: true) {
                            Text(badge)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(color)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(color.opacity(0.22), in: Capsule())
                        }

                        Spacer(minLength: 4)

                        Text(scheduleHeader)
                            .font(.caption.weight(.bold))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }

                    Text(cell.courseName)
                        .font(.system(size: titleSize, weight: .heavy))
                        .foregroundStyle(.primary)
                        .lineLimit(3)
                        .multilineTextAlignment(.leading)
                }

                Spacer(minLength: 20)

                // Middle: oversized time + section + location + teacher
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(range.start) - \(range.end)")
                            .font(.system(size: 32, weight: .black, design: .rounded))
                            .monospacedDigit()
                            .foregroundStyle(.primary)
                        Text(cell.isExam ? cell.examProperty.ifEmpty(L10n.t("考试安排", "Exam")) : (cell.customTimeText.isEmpty ? L10n.blockLabel(cell.sectionIndex) : cell.sectionLabel.ifEmpty(L10n.t("自定义时段", "Custom Time"))))
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }

                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(color)
                            Text(cell.location.ifEmpty(cell.isExam ? L10n.t("考场待定", "Room TBD") : L10n.t("地点待定", "Room TBD")))
                                .font(.title3.bold())
                                .foregroundStyle(.primary)
                                .lineLimit(2)
                        }
                        HStack(spacing: 8) {
                            Image(systemName: "person.fill")
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                            Text(cell.teacher.ifEmpty("—"))
                                .font(.headline.weight(.semibold))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                }

                Spacer(minLength: 20)

                // Bottom: embedded metadata chips (no divider, matching Android)
                VStack(alignment: .leading, spacing: 8) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            if !cell.weeks.isEmpty {
                                lessonMetaChip(icon: "calendar", text: cell.weeks)
                            }
                            if let credit = cell.credit, !cell.isCustomCourse {
                                lessonMetaChip(icon: "graduationcap", text: L10n.creditsLabel(credit))
                            }
                            if !cell.hoursType.isEmpty {
                                lessonMetaChip(icon: "tag", text: cell.hoursType == "实验" ? L10n.t("实验", "Lab") : (cell.hoursType == "自定" ? L10n.t("自定", "Custom") : cell.hoursType))
                            }
                        }
                    }

                    if cell.isRescheduled && !cell.originSummary.isEmpty {
                        Label(L10n.isEnglish ? "Original: \(cell.originSummary)" : "原排课：\(cell.originSummary)", systemImage: "arrow.left.arrow.right")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                    if !cell.note.isEmpty {
                        Label(L10n.isEnglish ? "Note: \(cell.note)" : "备注：\(cell.note)", systemImage: "note.text")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(color.opacity(0.14), in: RoundedRectangle(cornerRadius: 34, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 34, style: .continuous)
                    .strokeBorder(status.isOngoing ? color : color.opacity(0.24), lineWidth: status.isOngoing ? 2 : 1)
            )
        }
        .buttonStyle(.plain)
    }

    private func lessonMetaChip(icon: String, text: String) -> some View {
        Label(text, systemImage: icon)
            .font(.caption.weight(.semibold))
            .foregroundStyle(.primary.opacity(0.85))
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(Color(.secondarySystemGroupedBackground).opacity(0.75), in: Capsule())
    }

    private func lessonHolidayCard(kind: VacationKind) -> some View {
        ZStack(alignment: .topLeading) {
            ScenicLandscapeView(
                date: Date(),
                festival: nil,
                vacation: kind,
                isDark: false,
                mascotBottomPadding: 28
            )
            VStack(alignment: .leading, spacing: 6) {
                Text(kind.title)
                    .font(.system(size: 36, weight: .heavy))
                    .foregroundStyle(.white)
                Text(kind.subtitle)
                    .font(.headline)
                    .foregroundStyle(.white.opacity(0.88))
            }
            .shadow(color: .black.opacity(0.28), radius: 6, y: 2)
            .padding(28)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .clipShape(RoundedRectangle(cornerRadius: 34, style: .continuous))
    }

    // MARK: - Unarranged Courses Footer

    private var unarrangedSection: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(L10n.t("未排课课程", "Unscheduled Courses")).font(.headline)
                    Spacer()
                    StatusPill(text: L10n.isEnglish ? "\(app.timetable.unarranged.count)" : "\(app.timetable.unarranged.count) 门", color: .orange)
                }
                ForEach(app.timetable.unarranged) { item in
                    HStack(spacing: 10) {
                        Button {
                            selectedUnarranged = item
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.courseName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                                Text([item.teacher, item.mergeClass, item.weeks].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .buttonStyle(.plain)

                        Button(L10n.t("排入课表", "Schedule")) {
                            openAddSheet(day: app.selectedDay, section: 1, name: item.courseName, teacher: item.teacher)
                        }
                        .buttonStyle(.bordered)
                        .controlSize(.mini)
                    }
                }
            }
        }
    }

    // MARK: - Sheets

    private var weekPickerSheet: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text(L10n.isEnglish ? "\(app.semesterTotalWeeks) teaching weeks · Currently Week \(app.currentWeek)" : "共 \(app.semesterTotalWeeks) 教学周 · 当前第 \(app.currentWeek) 周")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: isRegularWidth ? 7 : 5), spacing: 10) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { week in
                            let selected = week == app.selectedWeek
                            let current = week == app.currentWeek
                            Button {
                                app.selectedWeek = week
                                showWeekPicker = false
                            } label: {
                                VStack(spacing: 2) {
                                    Text("\(week)").font(.headline)
                                    Text(current ? L10n.t("本周", "Now") : L10n.t("周", "Wk")).font(.caption2)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 10)
                                .foregroundStyle(selected ? .white : (current ? AppTheme.brand : .primary))
                                .background(
                                    selected ? AppTheme.brand : (current ? AppTheme.brand.opacity(0.14) : Color(.secondarySystemGroupedBackground)),
                                    in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding()
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(L10n.t("选择教学周", "Select Teaching Week"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if app.selectedWeek != app.currentWeek {
                    ToolbarItem(placement: .topBarLeading) {
                        Button(L10n.t("回到本周", "This Week")) {
                            app.selectedWeek = app.currentWeek
                            showWeekPicker = false
                        }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("关闭", "Close")) { showWeekPicker = false }
                }
            }
        }
        .presentationDetents([.medium])
        .adaptiveSheetSizing(.form)
    }

    private var optionsSheet: some View {
        NavigationStack {
            Form {
                Section(L10n.t("显示偏好", "Display")) {
                    Picker(L10n.t("节次粒度", "Granularity"), selection: $app.sectionMode) {
                        ForEach(SectionMode.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    Toggle(L10n.t("智能隐藏无课周末", "Hide Empty Weekends"), isOn: $app.hideWeekend)
                    Toggle(L10n.t("仅看本周课程", "This Week Only"), isOn: $app.onlyThisWeek)
                }

                Section(L10n.t("快捷工具", "Tools")) {
                    Button {
                        showOptions = false
                        app.requestAIAssistant()
                    } label: {
                        Label(L10n.t("打开 AI 教务助手", "Open AI Assistant"), systemImage: "sparkles")
                    }
                    Button {
                        pendingMove = nil
                        app.rescheduleMode.toggle()
                        showOptions = false
                    } label: {
                        Label(app.rescheduleMode ? L10n.t("退出调课模式", "Exit Move Mode") : L10n.t("进入调课模式", "Move Mode"), systemImage: "arrow.left.arrow.right")
                    }
                    Button {
                        showOptions = false
                        openAddSheet(day: app.selectedDay, section: 1)
                    } label: {
                        Label(L10n.t("添加实验 / 自定义课程", "Add Lab / Custom Class"), systemImage: "plus.circle")
                    }
                }

                if optionsScope == nil || optionsScope != app.timetableEditingScope {
                    Section {
                        Label(L10n.t("同步当前学期后即可修改课程", "Sync this term to edit classes"), systemImage: "arrow.clockwise")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
                if !restoreError.isEmpty {
                    Section { Text(restoreError).font(.footnote).foregroundStyle(.secondary) }
                }

                if !app.pendingLegacyTimetableItems.isEmpty {
                    Section {
                        ForEach(app.pendingLegacyTimetableItems) { item in
                            VStack(alignment: .leading, spacing: 6) {
                                Text(item.name).font(.body.weight(.semibold))
                                Text("\(item.kind.title) · \(item.detail)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                                Button(L10n.t("恢复至本学期", "Restore to Term")) { legacyToRestore = item }
                                    .buttonStyle(.borderless)
                                    .disabled(optionsScope == nil || optionsScope != app.timetableEditingScope)
                            }
                            .padding(.vertical, 3)
                        }
                    } header: {
                        Text(L10n.t("旧版本的本地课程", "Legacy Local Classes"))
                    } footer: {
                        Text(L10n.t("旧版本没有记录学期。请核对每项安排，再选择是否恢复至当前学期。", "Older versions did not record term metadata. Review each item before restoring."))
                    }
                }

                if !app.overrides.cancelledCourses.isEmpty {
                    Section(L10n.isEnglish ? "Cancelled Classes (\(app.overrides.cancelledCourses.count))" : "已停课课程（\(app.overrides.cancelledCourses.count) 项）") {
                        ForEach(app.overrides.cancelledCourses) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.courseName)
                                    Text(L10n.weekLabel(item.week))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Button(L10n.t("恢复", "Restore")) {
                                    if !app.updateTimetableOverrides(expected: optionsScope, { $0.cancelledCourses.removeAll { $0.id == item.id } }) {
                                        restoreError = app.lastError
                                    }
                                }
                                .disabled(optionsScope == nil || optionsScope != app.timetableEditingScope)
                            }
                        }
                    }
                }
            }
            .navigationTitle(L10n.t("课表显示与工具", "Schedule Options"))
            .navigationBarTitleDisplayMode(.inline)
            .confirmationDialog(L10n.t("恢复至当前学期？", "Restore to Current Term?"), isPresented: Binding(
                get: { legacyToRestore != nil },
                set: { if !$0 { legacyToRestore = nil } }
            ), titleVisibility: .visible, presenting: legacyToRestore) { item in
                Button(L10n.t("恢复该记录", "Restore Item")) {
                    if !app.restoreLegacyTimetableItem(item, expected: optionsScope) { restoreError = app.lastError }
                    legacyToRestore = nil
                }
                Button(L10n.t("取消", "Cancel"), role: .cancel) { legacyToRestore = nil }
            } message: { item in
                Text("\(item.name) · \(item.detail)")
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("完成", "Done")) {
                        app.persistPreferences()
                        showOptions = false
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }

    private func openAddSheet(day: Int, section: Int, name: String = "", teacher: String = "") {
        addRequest = AddCourseRequest(
            day: day,
            section: section,
            prefillName: name,
            prefillTeacher: teacher,
            expectedScope: app.timetableEditingScope
        )
    }
}
