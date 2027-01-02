import SwiftUI
import UIKit

struct TimetableView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.tabBarPlacement) private var tabBarPlacement
    @Environment(\.colorScheme) private var colorScheme

    @State private var showWeekPicker = false
    @State private var showOptions = false
    @State private var optionsScope: TimetableAcademicScope?
    @State private var legacyToRestore: TimetableLegacyItem?
    @State private var restoreError = ""
    @State private var selectedCell: TimetableCell?
    @State private var focusedDayCellID: String?
    @State private var selectedUnarranged: UnarrangedCourse?
    @State private var lessonIndex: Int = 0
    @State private var lessonUserBrowsed = false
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

    private var totalWeeks: Int {
        max(1, app.semesterTotalWeeks)
    }

    private var weekCells: [TimetableCell] {
        app.effectiveCells(week: app.selectedWeek)
    }

    private var atNow: Bool {
        if app.timetableViewMode == .day {
            return app.selectedWeek == app.activeWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()
        }
        return app.selectedWeek == app.activeWeek
    }

    private var dayPageBinding: Binding<Int> {
        Binding(
            get: {
                let w = max(1, min(totalWeeks, app.selectedWeek))
                let d = max(1, min(7, app.selectedDay))
                return (w - 1) * 7 + (d - 1)
            },
            set: { newPage in
                let clamped = max(0, min(totalWeeks * 7 - 1, newPage))
                let newWeek = clamped / 7 + 1
                let newDay = clamped % 7 + 1
                if app.selectedWeek != newWeek { app.selectedWeek = newWeek }
                if app.selectedDay != newDay { app.selectedDay = newDay }
            }
        )
    }

    private var lessonEntries: [LessonTimelineEntry] {
        app.lessonTimeline(now: Date())
    }

    private var lessonInitialIndex: Int {
        let entries = lessonEntries
        guard !entries.isEmpty else { return 0 }
        let isBreakWithNoExams = app.activeWeek == nil && app.upcomingExams.isEmpty &&
            SchoolCalendar.currentSemester() != nil && SchoolCalendar.weekOn() == nil
        return LessonTimelineBuilder.resolveInitialIndex(
            entries: entries,
            now: Date(),
            currentWeekFallback: app.currentWeek,
            forceHoliday: isBreakWithNoExams
        )
    }

    private var effectiveLessonIndex: Int {
        let entries = lessonEntries
        guard !entries.isEmpty else { return 0 }
        if !lessonUserBrowsed {
            return min(max(0, lessonInitialIndex), entries.count - 1)
        }
        return min(max(0, lessonIndex), entries.count - 1)
    }

    var body: some View {
        VStack(spacing: 0) {
            AppStatusBannerBar()

            if app.timetableViewMode != .lesson {
                controlBar
            }

            if app.rescheduleMode && app.timetableViewMode != .lesson {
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
        .toolbar(app.timetableViewMode == .lesson ? .hidden : .visible, for: .navigationBar)
        .toolbar {
            if app.timetableViewMode != .lesson {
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
                    if app.activeWeek != nil && !atNow {
                        Button(app.timetableViewMode == .day ? L10n.t("今天", "Today") : L10n.t("本周", "This Week")) {
                            withAnimation(.easeInOut(duration: 0.25)) {
                                app.selectedWeek = app.currentWeek
                                app.selectedDay = TimetableLogic.todayDayOfWeek()
                            }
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
        .onChange(of: app.timetableViewMode) { _, newMode in
            app.persistPreferences()
            if newMode == .lesson {
                app.rescheduleMode = false
                pendingMove = nil
                lessonUserBrowsed = false
                lessonIndex = lessonInitialIndex
            }
        }
        .onChange(of: app.activeTermScope) { _, _ in
            selectedCell = nil
            focusedDayCellID = nil
            selectedUnarranged = nil
            pendingMove = nil
            app.rescheduleMode = false
            lessonUserBrowsed = false
            lessonIndex = lessonInitialIndex
        }
        .sheet(isPresented: $showWeekPicker) {
            weekPickerSheet
        }
        .sheet(isPresented: $showOptions) {
            optionsSheet
        }
        .sheet(item: $selectedCell) { cell in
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
                    .foregroundStyle(app.selectedWeek == app.activeWeek ? Color.primary : .secondary)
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
            let date = app.teachingCalendar.date(week: app.selectedWeek, day: app.selectedDay)
            let isToday = app.selectedWeek == app.activeWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()
            let active = weekCells.filter { $0.day == app.selectedDay && !$0.isMovedOut && !$0.isCancelled }
            let examCount = active.filter(\.isExam).count
            let classCount = active.count - examCount
            let countLabel: String = {
                if active.isEmpty { return L10n.t("无课", "Free") }
                if examCount > 0 && classCount > 0 {
                    return L10n.isEnglish ? "\(classCount) classes · \(examCount) exams" : "\(classCount) 节课 · \(examCount) 场考试"
                }
                if examCount > 0 {
                    return L10n.isEnglish ? "\(examCount) exams" : "\(examCount) 场考试"
                }
                return L10n.isEnglish ? "\(classCount) classes" : "\(classCount) 节课"
            }()
            return "\(date.map { L10n.shortDate($0) } ?? "—") · \(isToday ? L10n.t("今天", "Today") : L10n.weekdayShort(app.selectedDay)) · \(countLabel)"
        } else {
            let month = app.teachingCalendar.monthTitle(week: app.selectedWeek)
            let weekTag = app.selectedWeek == app.activeWeek ? L10n.t("本周", "Current") : L10n.t("非本周", "Other Week")
            let count = weekCells.filter { !$0.isMovedOut && !$0.isCancelled }.count
            return "\(month) · \(weekTag) · \(count > 0 ? (L10n.isEnglish ? "\(count) items" : "\(count) 项安排") : L10n.t("本周无课", "No Classes"))"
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

    // MARK: - Week Grid View (Horizontal Swipe + Full-Width Weekend Columns)

    private var weekGridContent: some View {
        TabView(selection: $app.selectedWeek) {
            ForEach(1...totalWeeks, id: \.self) { week in
                weekGridPage(for: week)
                    .tag(week)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
    }

    private func weekGridPage(for week: Int) -> some View {
        let cells = app.effectiveCells(week: week)
        let days = TimetableLogic.resolveVisibleDays(
            cells: cells,
            week: week,
            currentWeek: app.currentWeek,
            hideWeekend: app.hideWeekend,
            rescheduleMode: app.rescheduleMode
        )
        let todayDay = TimetableLogic.todayDayOfWeek()
        let currentHighlight = week == app.activeWeek ? TimetableLogic.currentSlotHighlight(mode: .combine) : nil
        let slots = app.sectionMode == .combine ? TimetableLogic.combineSlots : TimetableLogic.baseSlots

        return GeometryReader { geo in
            let isRegular = isRegularWidth
            let isSevenCompact = !isRegular && days.count >= 7
            let timeAxisWidth: CGFloat = isRegular ? 46 : (isSevenCompact ? 28 : 32)
            let colSpacing: CGFloat = isRegular ? 5 : (isSevenCompact ? 2 : 3)
            let horizontalInset: CGFloat = isRegular ? 16 : (isSevenCompact ? 4 : 6)
            let cardInnerPad: CGFloat = isRegular ? 10 : (isSevenCompact ? 4 : 6)
            let availableForCols = geo.size.width - (horizontalInset + cardInnerPad) * 2 - timeAxisWidth - CGFloat(max(0, days.count)) * colSpacing
            let estimatedColWidth = availableForCols / CGFloat(max(1, days.count))
            let showTeacher = estimatedColWidth >= 100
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
                    if app.timetable.cells.isEmpty && app.overrides.customCourses.isEmpty && cells.isEmpty {
                        ContentUnavailableView(L10n.t("暂无课表数据", "No Schedule Data"), systemImage: "calendar", description: Text(L10n.t("下拉刷新同步教务课表，或点击右上角 + 添加课程", "Pull to refresh or tap + to add a custom class")))
                            .padding(.top, 60)
                    } else {
                        gridTable(
                            week: week,
                            cells: cells,
                            days: days,
                            slots: slots,
                            todayDay: todayDay,
                            currentHighlight: currentHighlight,
                            rowHeight: rowHeight,
                            timeAxisWidth: timeAxisWidth,
                            colSpacing: colSpacing,
                            showTeacher: showTeacher,
                            isDense: isSevenCompact
                        )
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

    private struct GridPosition: Hashable {
        let day: Int
        let section: Int
    }

    private func gridTable(
        week: Int,
        cells: [TimetableCell],
        days: [Int],
        slots: [TimeSlot],
        todayDay: Int,
        currentHighlight: CurrentSlotHighlight?,
        rowHeight: CGFloat,
        timeAxisWidth: CGFloat,
        colSpacing: CGFloat,
        showTeacher: Bool,
        isDense: Bool
    ) -> some View {
        let byPosition = Dictionary(grouping: cells) {
            GridPosition(day: $0.day, section: $0.sectionIndex)
        }
        return VStack(spacing: isRegularWidth ? 6 : 5) {
            HStack(spacing: colSpacing) {
                Text(app.teachingCalendar.monthTitle(week: week))
                    .font(.system(size: isDense ? 10 : 11, weight: .semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: timeAxisWidth)
                ForEach(days, id: \.self) { day in
                    let isToday = week == app.activeWeek && day == todayDay
                    VStack(spacing: 1) {
                        Text(isDense ? TimetableLogic.dayShortNames[day - 1] : TimetableLogic.dayNames[day - 1])
                            .font(isRegularWidth ? .caption.weight(isToday ? .bold : .semibold) : .caption2.weight(isToday ? .bold : .medium))
                        Text(app.teachingCalendar.dayLabel(week: week, day: day))
                            .font(.system(size: isDense ? 9.5 : 10.5))
                            .foregroundStyle(isToday ? .white.opacity(0.9) : .secondary)
                    }
                    .foregroundStyle(isToday ? .white : .primary)
                    .frame(maxWidth: .infinity)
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
                            .padding(.horizontal, isDense ? 3 : 5)
                            .padding(.vertical, 1)
                            .background(isCurrentPeriod ? AppTheme.brand : Color.clear, in: Capsule())
                        Text(slot.start)
                            .font(.system(size: isRegularWidth ? 10 : (isDense ? 7.5 : 8.5)))
                            .foregroundStyle(.secondary)
                        if app.sectionMode == .combine {
                            Text(slot.end)
                                .font(.system(size: isRegularWidth ? 10 : (isDense ? 7.5 : 8.5)))
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .frame(width: timeAxisWidth, height: rowHeight, alignment: .center)

                    ForEach(days, id: \.self) { day in
                        let isTodayCol = week == app.activeWeek && day == todayDay
                        let matches = byPosition[GridPosition(day: day, section: combineSection)] ?? []
                        gridCell(
                            week: week,
                            matches: matches,
                            day: day,
                            section: combineSection,
                            height: rowHeight,
                            isTodayCol: isTodayCol,
                            showTeacher: showTeacher,
                            isDense: isDense
                        )
                    }
                }
            }
        }
    }

    private func gridCell(
        week: Int,
        matches: [TimetableCell],
        day: Int,
        section: Int,
        height: CGFloat,
        isTodayCol: Bool,
        showTeacher: Bool,
        isDense: Bool
    ) -> some View {
        let activeMatches = matches.filter { !$0.isMovedOut }
        return ZStack {
            RoundedRectangle(cornerRadius: isDense ? 8 : 10, style: .continuous)
                .fill(isTodayCol ? AppTheme.brand.opacity(0.06) : Color(.tertiarySystemGroupedBackground).opacity(0.65))
                .overlay {
                    if app.rescheduleMode && pendingMove != nil && activeMatches.isEmpty {
                        RoundedRectangle(cornerRadius: isDense ? 8 : 10, style: .continuous)
                            .strokeBorder(AppTheme.brand.opacity(0.45), style: StrokeStyle(lineWidth: 1, dash: [4, 3]))
                    }
                }

            if matches.isEmpty {
                if app.rescheduleMode && pendingMove != nil {
                    Text(L10n.t("调至", "Move"))
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(.primary)
                }
            } else {
                VStack(spacing: 2) {
                    ForEach(matches.prefix(2)) { cell in
                        courseGridCard(
                            cell,
                            week: week,
                            compact: matches.count > 1 || app.sectionMode == .base,
                            showTeacher: showTeacher,
                            isDense: isDense
                        )
                    }
                }
                .padding(1)
            }
        }
        .frame(maxWidth: .infinity)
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

    private func courseGridCard(_ cell: TimetableCell, week: Int, compact: Bool, showTeacher: Bool, isDense: Bool) -> some View {
        let isWeekActive = cell.isExam || cell.isCustomCourse || cell.isRescheduled || TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: week)
        let isSelectedForMove = pendingMove?.id == cell.id
        let baseColor = cell.isExam ? Color.orange : AppTheme.courseColor(cell.courseName)

        return Group {
            if cell.isMovedOut {
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.t("已调出", "Moved"))
                        .font(.system(size: isDense ? 7.5 : 8.5, weight: .semibold))
                        .foregroundStyle(.secondary)
                    Text(cell.courseName)
                        .font(.system(size: showTeacher ? 11 : (isDense ? 9 : 10), weight: .medium))
                        .strikethrough()
                        .foregroundStyle(.secondary)
                        .lineLimit(2)
                    if !compact && !cell.movedToLabel.isEmpty {
                        Text("→ \(cell.movedToLabel)")
                            .font(.system(size: isDense ? 7.5 : 8.5))
                            .foregroundStyle(.tertiary)
                            .lineLimit(1)
                    }
                }
                .padding(showTeacher ? 7 : (isDense ? 3.5 : 5))
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(Color(.tertiarySystemFill).opacity(0.55), in: RoundedRectangle(cornerRadius: isDense ? 7 : 9, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: isDense ? 7 : 9, style: .continuous)
                        .strokeBorder(Color.secondary.opacity(0.45), style: StrokeStyle(lineWidth: 1, dash: [3, 2]))
                )
            } else {
                VStack(alignment: .leading, spacing: isDense ? 1.5 : 2) {
                    if !compact, let badge = cellBadge(cell, isWeekActive: isWeekActive) {
                        Text(badge)
                            .font(.system(size: showTeacher ? 9.5 : (isDense ? 7.5 : 8.5), weight: .bold))
                            .padding(.horizontal, isDense ? 3.5 : 5)
                            .padding(.vertical, 1)
                            .background(.white.opacity(0.24), in: Capsule())
                    }
                    Text(cell.courseName)
                        .font(.system(size: compact ? (showTeacher ? 10.5 : (isDense ? 8.5 : 9.5)) : (showTeacher ? 12.5 : (isDense ? 9.5 : 11)), weight: .bold))
                        .lineLimit(compact ? 2 : 3)
                        .minimumScaleFactor(0.76)
                    if !compact {
                        Spacer(minLength: 1)
                        Text(cell.location.ifEmpty(cell.isExam ? L10n.t("考场待定", "Room TBD") : L10n.t("待定", "TBD")))
                            .font(.system(size: showTeacher ? 10.5 : (isDense ? 8 : 9.5), weight: .medium))
                            .opacity(0.94)
                            .lineLimit(2)
                            .minimumScaleFactor(0.78)
                        if showTeacher && !cell.teacher.isEmpty {
                            Text(cell.teacher)
                                .font(.system(size: 9.5))
                                .opacity(0.82)
                                .lineLimit(1)
                        }
                    }
                }
                .padding(showTeacher ? 7 : (isDense ? 3.5 : 5))
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(baseColor.opacity((isWeekActive && !cell.isCancelled) ? 0.88 : 0.36), in: RoundedRectangle(cornerRadius: isDense ? 7 : 9, style: .continuous))
                .foregroundStyle((isWeekActive && !cell.isCancelled) ? .white : .primary)
                .overlay {
                    if isSelectedForMove {
                        RoundedRectangle(cornerRadius: isDense ? 7 : 9, style: .continuous)
                            .strokeBorder(AppTheme.brand, lineWidth: 2)
                    } else if cell.isExam {
                        RoundedRectangle(cornerRadius: isDense ? 7 : 9, style: .continuous)
                            .strokeBorder(.white.opacity(0.55), lineWidth: 1.2)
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
                } else if !cell.isExam && !cell.isMovedOut && !cell.isCustomCourse && !cell.isCancelled {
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

    // MARK: - Day Agenda View (Horizontal Swipe Across Days & Weeks)

    private var dayStrip: some View {
        let activeDays = Set(weekCells.lazy.filter { !$0.isMovedOut && !$0.isCancelled }.map(\.day))
        let todayDay = TimetableLogic.todayDayOfWeek()
        return HStack(spacing: 4) {
            ForEach(1...7, id: \.self) { day in
                let isSelected = app.selectedDay == day
                let isToday = app.selectedWeek == app.activeWeek && day == todayDay
                let hasClass = activeDays.contains(day)
                Button {
                    withAnimation(.easeInOut(duration: 0.22)) {
                        app.selectedDay = day
                    }
                } label: {
                    VStack(spacing: 3) {
                        Text(TimetableLogic.dayShortNames[day - 1])
                            .font(.caption2.weight(.medium))
                        Text(app.teachingCalendar.dayLabel(week: app.selectedWeek, day: day))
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
        TabView(selection: dayPageBinding) {
            ForEach(0..<(totalWeeks * 7), id: \.self) { page in
                let week = page / 7 + 1
                let day = page % 7 + 1
                dayAgendaPage(week: week, day: day)
                    .tag(page)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .never))
    }

    private func dayAgendaPage(week: Int, day: Int) -> some View {
        let dayCells = app.effectiveCells(week: week)
            .filter { $0.day == day }
            .sorted { a, b in
                let aMin = TimetableLogic.minutes(from: TimetableLogic.slotTimeRange(for: a).start) ?? (a.sectionIndex * 100)
                let bMin = TimetableLogic.minutes(from: TimetableLogic.slotTimeRange(for: b).start) ?? (b.sectionIndex * 100)
                if aMin != bMin { return aMin < bMin }
                return a.sectionIndex < b.sectionIndex
            }
        let activeCount = dayCells.filter { !$0.isMovedOut && !$0.isCancelled }.count
        let date = app.teachingCalendar.date(week: week, day: day)
        let isToday = week == app.activeWeek && day == TimetableLogic.todayDayOfWeek()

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
                        week: week,
                        day: day,
                        dayCells: dayCells,
                        activeCount: activeCount,
                        date: date,
                        isToday: isToday,
                        showsCompanion: true
                    )
                } secondary: {
                    dayDetailCompanionPane(week: week, dayCells: dayCells, activeCount: activeCount)
                }
                .padding(.horizontal, 12)
            } else {
                dayTimelineScroll(
                    week: week,
                    day: day,
                    dayCells: dayCells,
                    activeCount: activeCount,
                    date: date,
                    isToday: isToday,
                    showsCompanion: false
                )
            }
        }
    }

    private func dayTimelineScroll(
        week: Int,
        day: Int,
        dayCells: [TimetableCell],
        activeCount: Int,
        date: Date?,
        isToday: Bool,
        showsCompanion: Bool
    ) -> some View {
        let activeCells = dayCells.filter { !$0.isMovedOut && !$0.isCancelled }
        let examCount = activeCells.filter(\.isExam).count
        let classCount = activeCells.count - examCount
        let summaryText: String = {
            if activeCount == 0 { return L10n.t("全天空闲，适合自习或休息", "No classes today — free for study or rest") }
            if examCount > 0 && classCount > 0 {
                return L10n.isEnglish ? "\(classCount) classes · \(examCount) exams" : "共 \(classCount) 节课程 · \(examCount) 场考试"
            }
            if examCount > 0 {
                return L10n.isEnglish ? "\(examCount) exams scheduled" : "共 \(examCount) 场考试"
            }
            return L10n.isEnglish ? "\(classCount) classes · ~\(classCount * 2) hrs" : "共 \(classCount) 节课程 · 约 \(classCount * 2) 学时"
        }()

        return ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text("\(date.map { L10n.shortDate($0) } ?? "—") · \(L10n.weekdayShort(day))")
                                .font(.headline)
                            if isToday {
                                StatusPill(text: L10n.t("今天", "Today"), color: AppTheme.brand)
                            }
                        }
                        Text(summaryText)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button {
                        let used = Set(dayCells.map(\.sectionIndex))
                        let freeSlot = (1...6).first { !used.contains($0) } ?? 1
                        openAddSheet(day: day, section: freeSlot)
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
                                openAddSheet(day: day, section: 1)
                            }
                            .buttonStyle(.borderedProminent)
                            .controlSize(.small)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    ForEach(Array(dayCells.enumerated()), id: \.element.id) { index, cell in
                        dayTimelineRow(week: week, cell: cell, isLast: index == dayCells.count - 1, showsCompanion: showsCompanion)
                    }
                }

                if !showsCompanion && !app.timetable.unarranged.isEmpty {
                    unarrangedSection
                }
            }
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 32)
        }
    }

    @ViewBuilder
    private func dayDetailCompanionPane(week: Int, dayCells: [TimetableCell], activeCount: Int) -> some View {
        let focusedCell = dayCells.first(where: { $0.id == focusedDayCellID }) ?? dayCells.first
        if let cell = focusedCell {
            VStack(spacing: 0) {
                CourseDetailContent(
                    cell: cell,
                    week: week,
                    onClose: { focusedDayCellID = nil },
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

    private func dayTimelineRow(week: Int, cell: TimetableCell, isLast: Bool, showsCompanion: Bool) -> some View {
        let range = TimetableLogic.slotTimeRange(for: cell)
        let status = app.teachingCalendar.status(for: cell, week: week)
        let color = cell.isExam ? Color.orange : AppTheme.courseColor(cell.courseName)

        return HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .trailing, spacing: 2) {
                Text(cell.isExam && cell.customStartTime.isEmpty ? L10n.t("待定", "TBD") : range.start)
                    .font(.caption.monospacedDigit().weight(.bold))
                    .foregroundStyle(status.isOngoing ? AppTheme.brand : .primary)
                if !(cell.isExam && cell.customEndTime.isEmpty) {
                    Text(range.end)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(.secondary)
                }
                Text(cell.isExam ? L10n.t("考试", "Exam") : L10n.blockLabel(cell.sectionIndex))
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
                if showsCompanion { focusedDayCellID = cell.id }
                else { selectedCell = cell }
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
                                StatusPill(text: cell.isExam ? L10n.t("考试中", "Exam") : L10n.t("上课中", "Ongoing"), color: AppTheme.brand)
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
                                Label(cell.location.ifEmpty(cell.isExam ? L10n.t("考场待定", "Room TBD") : L10n.t("地点待定", "Room TBD")), systemImage: "mappin.and.ellipse")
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

    // MARK: - Redesigned Unified All-Weeks + Exams Lesson Deck View (Full-Bleed Immersive, Aligned with Android)

    private var lessonDeckContent: some View {
        let entries = lessonEntries
        let initialIdx = lessonInitialIndex
        let currentIdx = effectiveLessonIndex
        let showBackToCurrent = !entries.isEmpty && currentIdx != initialIdx

        return GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (isRegularWidth && geo.size.width >= 740) || reserved.hasActiveDivision
            let topTabBarFloor: CGFloat = (tabBarPlacement == .topBar) ? 76 : 12
            let topSafeInset = max(geo.safeAreaInsets.top, reserved.topOcclusionInset, topTabBarFloor) + 52
            let bottomSafeInset = max(geo.safeAreaInsets.bottom, hasBottomTabBar ? 88 : 20)

            ZStack(alignment: .topTrailing) {
                if entries.isEmpty {
                    ContentUnavailableView(
                        L10n.t("本学期暂无排课", "No Classes This Term"),
                        systemImage: "sparkles",
                        description: Text(L10n.t("切回周/日视图可下拉刷新课表", "Switch to Week or Day view and pull to refresh"))
                    )
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1000 ? 340 : 290
                    ) {
                        LessonDeckStackView(
                            entries: entries,
                            currentIndex: currentIdx,
                            currentWeek: app.currentWeek,
                            isDark: colorScheme == .dark,
                            topSafeInset: topSafeInset,
                            bottomSafeInset: bottomSafeInset,
                            onIndexChange: { next in
                                lessonIndex = next
                                lessonUserBrowsed = (next != initialIdx)
                            }
                        )
                    } secondary: {
                        lessonTimelineQueuePane(entries: entries, currentIndex: currentIdx, initialIndex: initialIdx)
                            .padding(.top, topSafeInset)
                    }
                    .padding(.horizontal, 16)
                    .ignoresSafeArea()
                } else {
                    LessonDeckStackView(
                        entries: entries,
                        currentIndex: currentIdx,
                        currentWeek: app.currentWeek,
                        isDark: colorScheme == .dark,
                        topSafeInset: topSafeInset,
                        bottomSafeInset: bottomSafeInset,
                        onIndexChange: { next in
                            lessonIndex = next
                            lessonUserBrowsed = (next != initialIdx)
                        }
                    )
                    .ignoresSafeArea()
                }

                // 沉浸式右上角悬浮玻璃控制区（不占位、不裁切下方堆叠卡片）
                VStack(alignment: .trailing, spacing: 8) {
                    Picker(L10n.t("视图", "View"), selection: $app.timetableViewMode) {
                        ForEach(TimetableViewMode.allCases) { mode in
                            Text(mode.label).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)
                    .frame(width: isRegularWidth ? 196 : 156)
                    .padding(3)
                    .background(.ultraThinMaterial, in: Capsule())
                    .overlay(Capsule().strokeBorder(.white.opacity(0.24), lineWidth: 0.8))
                    .shadow(color: .black.opacity(0.10), radius: 8, y: 2)

                    if showBackToCurrent {
                        Button {
                            withAnimation(.spring(response: 0.36, dampingFraction: 0.84)) {
                                lessonIndex = initialIdx
                                lessonUserBrowsed = false
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "arrow.uturn.backward")
                                    .font(.caption.weight(.bold))
                                Text(L10n.t("回到本节", "Current"))
                                    .font(.caption.weight(.semibold))
                            }
                            .foregroundStyle(.primary)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(.ultraThinMaterial, in: Capsule())
                            .overlay(Capsule().strokeBorder(.white.opacity(0.24), lineWidth: 0.8))
                            .shadow(color: .black.opacity(0.10), radius: 8, y: 2)
                        }
                        .buttonStyle(.plain)
                        .transition(.opacity.combined(with: .scale(scale: 0.9, anchor: .topTrailing)))
                    }
                }
                .padding(.top, max(geo.safeAreaInsets.top, reserved.topOcclusionInset, topTabBarFloor) + 6)
                .padding(.trailing, max(geo.safeAreaInsets.trailing, reserved.trailingOcclusionInset) + 14)
                .ignoresSafeArea(edges: .top)
                .animation(.spring(response: 0.30, dampingFraction: 0.82), value: showBackToCurrent)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func lessonTimelineQueuePane(entries: [LessonTimelineEntry], currentIndex: Int, initialIndex: Int) -> some View {
        let now = Date()
        return ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text(L10n.t("全学期课程与考试", "Full Term Timeline"))
                            .font(.headline)
                        Spacer()
                        StatusPill(text: L10n.isEnglish ? "\(entries.count)" : "\(entries.count) 张", color: AppTheme.brand)
                    }
                    .padding(.horizontal, 4)

                    ForEach(Array(entries.enumerated()), id: \.element.id) { idx, entry in
                        let isSelected = currentIndex == idx
                        Button {
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
                                lessonIndex = idx
                                lessonUserBrowsed = (idx != initialIndex)
                            }
                        } label: {
                            switch entry {
                            case .lesson(let lesson):
                                let color = lesson.cell.isExam ? Color.orange : AppTheme.courseColor(lesson.cell.courseName)
                                let state = LessonTimelineBuilder.temporalState(of: lesson, now: now, currentWeekFallback: app.currentWeek)
                                HStack(spacing: 10) {
                                    RoundedRectangle(cornerRadius: 2)
                                        .fill(color)
                                        .frame(width: 4, height: 34)
                                    VStack(alignment: .leading, spacing: 2) {
                                        HStack(spacing: 6) {
                                            Text(lesson.cell.courseName)
                                                .font(.subheadline.weight(.semibold))
                                                .foregroundStyle(.primary)
                                                .lineLimit(1)
                                            if lesson.cell.isExam {
                                                StatusPill(text: L10n.t("考试", "Exam"), color: .orange)
                                            }
                                        }
                                        Text("\(L10n.weekLabel(lesson.week)) · \(L10n.weekdayShort(lesson.cell.day)) · \(lesson.displayTimeRange)")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                    if isSelected {
                                        Image(systemName: "checkmark.circle.fill")
                                            .foregroundStyle(AppTheme.brand)
                                    } else if state == .ongoing {
                                        Circle().fill(AppTheme.brand).frame(width: 7, height: 7)
                                    }
                                }
                                .padding(12)
                                .background(
                                    isSelected ? AppTheme.brand.opacity(0.14) : Color(.secondarySystemGroupedBackground),
                                    in: RoundedRectangle(cornerRadius: 14, style: .continuous)
                                )
                                .opacity(state == .past && !isSelected ? 0.65 : 1)
                            case .holiday(let holiday):
                                HStack(spacing: 10) {
                                    IconTile(systemImage: holiday.isWinterHoliday ? "snowflake" : "sun.max.fill", tint: .teal, size: 32)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(holiday.isWinterHoliday ? L10n.t("寒假快乐", "Happy Winter Break") : L10n.t("暑假快乐", "Happy Summer Break"))
                                            .font(.subheadline.weight(.semibold))
                                            .foregroundStyle(.primary)
                                        Text(L10n.isEnglish ? "\(holiday.totalLessons) classes · \(holiday.totalExams) exams" : "共 \(holiday.totalLessons) 节课 · \(holiday.totalExams) 场考试")
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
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
                        }
                        .buttonStyle(.plain)
                        .id(idx)
                    }
                }
                .padding(.vertical, 10)
                .adaptiveScrollBottomPadding(compact: 108, regular: 28)
            }
            .onAppear {
                proxy.scrollTo(currentIndex, anchor: .center)
            }
            .onChange(of: currentIndex) { _, target in
                withAnimation { proxy.scrollTo(target, anchor: .center) }
            }
        }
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
                    Text(app.activeWeek == nil ? L10n.t("当前无可确认的教学周", "No confirmed teaching week") : L10n.isEnglish ? "\(app.semesterTotalWeeks) teaching weeks · Currently Week \(app.currentWeek)" : "共 \(app.semesterTotalWeeks) 教学周 · 当前第 \(app.currentWeek) 周")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: isRegularWidth ? 7 : 5), spacing: 10) {
                        ForEach(1...totalWeeks, id: \.self) { week in
                            let selected = week == app.selectedWeek
                            let current = week == app.activeWeek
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
                if app.activeWeek != nil && app.selectedWeek != app.currentWeek {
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
                        .tint(AppTheme.switchTint)
                    Toggle(L10n.t("仅看本周课程", "This Week Only"), isOn: $app.onlyThisWeek)
                        .tint(AppTheme.switchTint)
                }

                Section(L10n.t("快捷工具", "Tools")) {
                    WeekCalendarButton(cells: weekCells, week: app.selectedWeek, calendar: app.teachingCalendar)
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

private struct WeekCalendarButton: View {
    let cells: [TimetableCell]
    let week: Int
    let calendar: TeachingCalendar

    var body: some View {
        let result = TimetableCalendarExport.build(cells: cells, week: week, calendar: calendar)
        CalendarShareButton(filename: "hrbust-week\(week).ics", build: { result }) {
            Label {
                VStack(alignment: .leading, spacing: 3) {
                    Text(L10n.t("导出第 \(week) 周课表", "Export Week \(week) Schedule"))
                    Text(detail(result)).font(.caption).foregroundStyle(.secondary)
                }
            } icon: {
                Image(systemName: "calendar.badge.plus")
            }
        }
        .accessibilityIdentifier("export-week-calendar")
        .disabled(result.exported == 0)
    }

    private func detail(_ result: ICalendar.Result) -> String {
        if calendar.date(week: week, day: 1) == nil {
            return L10n.t("无法确定本周日期", "Week dates unavailable")
        }
        if result.skipped > 0 {
            return L10n.t("可导出 \(result.exported) 节，另有 \(result.skipped) 节缺少有效日期或时间",
                          "\(result.exported) to export, \(result.skipped) skipped due to missing or invalid times")
        }
        if result.exported == 0 {
            return L10n.t("本周没有可导出的课程", "No classes to export this week")
        }
        return L10n.t("\(result.exported) 节课 · 日历文件 (.ics)", "Classes: \(result.exported) · Calendar file (.ics)")
    }
}

// MARK: - Vertical Stacked Lesson Deck (Aligned with Android TimetableLessonDeck)

private struct LessonDeckStackView: View {
    let entries: [LessonTimelineEntry]
    let currentIndex: Int
    let currentWeek: Int
    let isDark: Bool
    let topSafeInset: CGFloat
    let bottomSafeInset: CGFloat
    let onIndexChange: (Int) -> Void

    @State private var dragProgress: CGFloat = 0

    private struct SlotPose {
        let tx: CGFloat
        let ty: CGFloat
        let scale: CGFloat
        let rotation: Double
        let opacity: Double
    }

    private var safeIndex: Int {
        guard !entries.isEmpty else { return 0 }
        return min(max(0, currentIndex), entries.count - 1)
    }

    private var nextLessonIndex: Int? {
        let now = Date()
        return entries.firstIndex { entry in
            guard case .lesson(let lesson) = entry else { return false }
            let knownTime = !lesson.cell.isExam || !lesson.cell.customStartTime.isEmpty
            return knownTime && LessonTimelineBuilder.temporalState(of: lesson, now: now, currentWeekFallback: currentWeek) == .upcoming
        }
    }

    var body: some View {
        GeometryReader { geo in
            let availW = geo.size.width
            let safeH = max(320, geo.size.height - topSafeInset - bottomSafeInset)
            let centerOffsetY = (topSafeInset - bottomSafeInset) * 0.5
            let cardWidth = min(500, max(260, availW - 22))
            let cardHeight = min(560, max(320, safeH * 0.78))
            let dragUnit = max(165, cardHeight * 0.54)
            let stepOffsetY = cardHeight * 0.52 + 16
            let layerGapY: CGFloat = 14
            let departLift = cardHeight * 0.32

            let minVisible = max(0, safeIndex - 3)
            let maxVisible = min(entries.count - 1, safeIndex + 3)
            let absProgress = min(1, abs(dragProgress))

            ZStack {
                ForEach(minVisible...maxVisible, id: \.self) { index in
                    let entry = entries[index]
                    let rel = index - safeIndex
                    let effectiveSlot = CGFloat(rel) + dragProgress
                    let pose = poseForSlot(effectiveSlot, stepOffsetY: stepOffsetY, layerGapY: layerGapY)
                    let departArc: CGFloat = {
                        guard rel == 0 && absProgress > 0.001 else { return 0 }
                        let arc = sin(absProgress * .pi)
                        return (dragProgress < 0 ? -1 : 1) * departLift * arc
                    }()
                    let zIndexVal: Double = {
                        if rel == 0 { return absProgress < 0.55 ? 20 : 12 }
                        if (dragProgress < 0 && rel == 1) || (dragProgress > 0 && rel == -1) {
                            return absProgress < 0.55 ? 14 : 20
                        }
                        return 8 - Double(min(4, abs(effectiveSlot))) * 1.5
                    }()

                    lessonEntryCard(entry: entry, isNextLesson: index == nextLessonIndex)
                        .frame(width: cardWidth, height: cardHeight)
                        .shadow(color: .black.opacity(zIndexVal >= 18 ? 0.18 : 0.09), radius: zIndexVal >= 18 ? 18 : 8, y: zIndexVal >= 18 ? 8 : 4)
                        .scaleEffect(pose.scale)
                        .rotationEffect(.degrees(pose.rotation))
                        .offset(x: pose.tx, y: centerOffsetY + pose.ty + departArc)
                        .opacity(pose.opacity)
                        .zIndex(zIndexVal)
                        .onTapGesture {
                            if rel != 0 {
                                stepCard(by: rel > 0 ? 1 : -1)
                            }
                        }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 8)
                    .onChanged { value in
                        let raw = value.translation.height / dragUnit
                        let canNext = safeIndex < entries.count - 1
                        let canPrev = safeIndex > 0
                        let damped: CGFloat = {
                            if raw < 0 && !canNext { return raw * 0.16 }
                            if raw > 0 && !canPrev { return raw * 0.16 }
                            return raw
                        }()
                        dragProgress = min(1.08, max(-1.08, damped))
                    }
                    .onEnded { value in
                        let velocityY = value.predictedEndTranslation.height - value.translation.height
                        let canNext = safeIndex < entries.count - 1
                        let canPrev = safeIndex > 0
                        let commitNext = canNext && (dragProgress <= -0.20 || (velocityY < -140 && dragProgress < -0.04))
                        let commitPrev = canPrev && (dragProgress >= 0.20 || (velocityY > 140 && dragProgress > 0.04))

                        if commitNext {
                            stepCard(by: 1)
                        } else if commitPrev {
                            stepCard(by: -1)
                        } else {
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.76)) {
                                dragProgress = 0
                            }
                        }
                    }
            )
        }
    }

    private func stepCard(by delta: Int) {
        let target = min(max(0, safeIndex + delta), entries.count - 1)
        guard target != safeIndex else {
            withAnimation(.spring(response: 0.32, dampingFraction: 0.78)) { dragProgress = 0 }
            return
        }
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        withAnimation(.spring(response: 0.32, dampingFraction: 0.84)) {
            onIndexChange(target)
            dragProgress = 0
        }
    }

    private func poseForSlot(_ slot: CGFloat, stepOffsetY: CGFloat, layerGapY: CGFloat) -> SlotPose {
        func discrete(_ s: Int) -> SlotPose {
            switch s {
            case ...(-4): return SlotPose(tx: -58, ty: -stepOffsetY - layerGapY * 3, scale: 0.72, rotation: -7.2, opacity: 0)
            case -3:      return SlotPose(tx: -46, ty: -stepOffsetY - layerGapY * 2, scale: 0.78, rotation: -5.6, opacity: 0.54)
            case -2:      return SlotPose(tx: -34, ty: -stepOffsetY - layerGapY,     scale: 0.84, rotation: -4.0, opacity: 0.76)
            case -1:      return SlotPose(tx: -20, ty: -stepOffsetY,                 scale: 0.90, rotation: -2.4, opacity: 0.94)
            case 0:       return SlotPose(tx: 0,   ty: 0,                            scale: 1.00, rotation: 0.0,  opacity: 1.00)
            case 1:       return SlotPose(tx: 20,  ty: stepOffsetY,                  scale: 0.90, rotation: 2.4,  opacity: 0.94)
            case 2:       return SlotPose(tx: 34,  ty: stepOffsetY + layerGapY,      scale: 0.84, rotation: 4.0,  opacity: 0.76)
            case 3:       return SlotPose(tx: 46,  ty: stepOffsetY + layerGapY * 2,  scale: 0.78, rotation: 5.6,  opacity: 0.54)
            default:      return SlotPose(tx: 58,  ty: stepOffsetY + layerGapY * 3,  scale: 0.72, rotation: 7.2,  opacity: 0)
            }
        }
        let clamped = min(4, max(-4, slot))
        let low = Int(floor(clamped))
        let high = min(4, low + 1)
        let t = clamped - CGFloat(low)
        let a = discrete(low)
        let b = discrete(high)
        return SlotPose(
            tx: a.tx + (b.tx - a.tx) * t,
            ty: a.ty + (b.ty - a.ty) * t,
            scale: a.scale + (b.scale - a.scale) * t,
            rotation: a.rotation + (b.rotation - a.rotation) * Double(t),
            opacity: a.opacity + (b.opacity - a.opacity) * Double(t)
        )
    }

    @ViewBuilder
    private func lessonEntryCard(entry: LessonTimelineEntry, isNextLesson: Bool) -> some View {
        switch entry {
        case .lesson(let lesson):
            lessonCourseCard(lesson: lesson, isNextLesson: isNextLesson)
        case .holiday(let holiday):
            lessonHolidayCard(holiday: holiday)
        }
    }

    private func lessonCourseCard(lesson: LessonTimelineEntry.LessonEntry, isNextLesson: Bool) -> some View {
        let cell = lesson.cell
        let now = Date()
        let color = cell.isExam ? Color.orange : AppTheme.courseColor(cell.courseName)
        let unknownExamTime = cell.isExam && cell.customStartTime.isEmpty
        let temporalState: LessonTemporalState? = unknownExamTime
            ? nil
            : LessonTimelineBuilder.temporalState(of: lesson, now: now, currentWeekFallback: currentWeek)
        let isOngoing = temporalState == .ongoing

        let statusText: String = {
            if unknownExamTime { return L10n.t("时间待定", "Time TBD") }
            switch temporalState {
            case .ongoing:
                return cell.isExam ? L10n.t("考试进行中", "Exam Ongoing") : L10n.t("正在上课", "In Class")
            case .upcoming:
                if isNextLesson {
                    return cell.isExam ? L10n.t("下场考试", "Next Exam") : L10n.t("下节课", "Next Class")
                }
                if let d = lesson.date, Calendar.current.isDate(d, inSameDayAs: now) {
                    return cell.isExam ? L10n.t("今日考试", "Today's Exam") : L10n.t("后续课程", "Later Today")
                }
                return cell.isExam ? L10n.t("后续考试", "Later Exam") : L10n.t("后续课程", "Later Class")
            case .past, .none:
                return cell.isExam ? L10n.t("考试已结束", "Exam Done") : L10n.t("已结束", "Done")
            }
        }()

        let kindTag: String? = {
            if cell.isExam { return L10n.t("考试", "Exam") }
            if cell.customCategory == "lab" { return L10n.t("实验", "Lab") }
            if cell.isCustomCourse { return L10n.t("自定义", "Custom") }
            if cell.isRescheduled { return L10n.t("已调课", "Moved") }
            return nil
        }()

        let scheduleHeader = [
            L10n.weekLabel(lesson.week),
            L10n.weekdayShort(cell.day),
            lesson.date.map { L10n.shortDate($0) }
        ].compactMap { $0 }.joined(separator: " · ")

        let sectionDesc: String = {
            if cell.isExam { return cell.examProperty.ifEmpty(L10n.t("考试安排", "Exam")) }
            if !cell.customTimeText.isEmpty { return cell.sectionLabel.ifEmpty(L10n.t("自定义时段", "Custom Time")) }
            return L10n.blockLabel(cell.sectionIndex)
        }()

        let titleSize: CGFloat = {
            let len = cell.courseName.count
            if len <= 6 { return 40 }
            if len <= 10 { return 36 }
            if len <= 15 { return 32 }
            if len <= 22 { return 28 }
            return 24
        }()

        return ZStack {
            // Solid tinted card surface + decorative accent blobs
            RoundedRectangle(cornerRadius: 34, style: .continuous)
                .fill(Color(.secondarySystemGroupedBackground))
                .overlay(
                    RoundedRectangle(cornerRadius: 34, style: .continuous)
                        .fill(color.opacity(isDark ? 0.22 : 0.14))
                )

            GeometryReader { cardGeo in
                Circle()
                    .fill(color.opacity(isDark ? 0.18 : 0.16))
                    .frame(width: 190, height: 190)
                    .position(x: cardGeo.size.width - 10, y: 20)
                Circle()
                    .fill(color.opacity(isDark ? 0.10 : 0.08))
                    .frame(width: 150, height: 150)
                    .position(x: 10, y: cardGeo.size.height - 10)
            }
            .allowsHitTesting(false)

            VStack(alignment: .leading, spacing: 0) {
                // Top: status + kind + week/date + oversized course name
                VStack(alignment: .leading, spacing: 12) {
                    HStack(spacing: 6) {
                        HStack(spacing: 5) {
                            if isOngoing {
                                Circle().fill(.white).frame(width: 6, height: 6)
                            }
                            Text(statusText)
                                .font(.caption.weight(.bold))
                        }
                        .foregroundStyle(isOngoing ? .white : color)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(isOngoing ? color : color.opacity(0.16), in: Capsule())

                        if let kindTag {
                            Text(kindTag)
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
                            .minimumScaleFactor(0.85)
                    }

                    Text(cell.courseName)
                        .font(.system(size: titleSize, weight: .heavy))
                        .foregroundStyle(.primary)
                        .lineLimit(3)
                        .minimumScaleFactor(0.82)
                        .multilineTextAlignment(.leading)
                }

                Spacer(minLength: 16)

                // Middle: oversized time + section + location + teacher
                VStack(alignment: .leading, spacing: 14) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(lesson.displayTimeRange)
                            .font(.system(size: 30, weight: .black, design: .rounded))
                            .monospacedDigit()
                            .foregroundStyle(.primary)
                            .minimumScaleFactor(0.8)
                            .lineLimit(1)
                        Text(sectionDesc)
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }

                    VStack(alignment: .leading, spacing: 9) {
                        HStack(spacing: 8) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(color)
                            Text(cell.location.ifEmpty(cell.isExam ? L10n.t("考场待定", "Room TBD") : L10n.t("地点待定", "Room TBD")))
                                .font(.title3.bold())
                                .foregroundStyle(.primary)
                                .lineLimit(2)
                        }
                        if !cell.teacher.isEmpty {
                            HStack(spacing: 8) {
                                Image(systemName: "person.fill")
                                    .font(.subheadline)
                                    .foregroundStyle(.secondary)
                                Text(cell.teacher)
                                    .font(.headline.weight(.semibold))
                                    .foregroundStyle(.secondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                }

                Spacer(minLength: 16)

                // Bottom: metadata chips (no divider, aligned with Android)
                VStack(alignment: .leading, spacing: 8) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            if !cell.weeks.isEmpty {
                                lessonMetaChip(icon: "calendar", text: cell.weeks)
                            }
                            if let credit = cell.credit, !cell.isCustomCourse && !cell.isExam {
                                lessonMetaChip(icon: "graduationcap", text: L10n.creditsLabel(credit))
                            }
                            if !cell.hoursType.isEmpty {
                                lessonMetaChip(
                                    icon: "tag",
                                    text: cell.hoursType == "实验" ? L10n.t("实验", "Lab")
                                        : (cell.hoursType == "自定" ? L10n.t("自定", "Custom")
                                           : (cell.hoursType == "考试" ? L10n.t("考试", "Exam") : cell.hoursType))
                                )
                            }
                        }
                    }

                    if cell.isRescheduled && !cell.originSummary.isEmpty {
                        Label(L10n.isEnglish ? "Original: \(cell.originSummary)" : "原排课：\(cell.originSummary)", systemImage: "arrow.left.arrow.right")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                    if !cell.note.isEmpty && (!cell.isExam || cell.note != cell.examProperty) {
                        Label(L10n.isEnglish ? "Note: \(cell.note)" : "备注：\(cell.note)", systemImage: "note.text")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .padding(24)
        }
        .clipShape(RoundedRectangle(cornerRadius: 34, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 34, style: .continuous)
                .strokeBorder(
                    isOngoing ? color : (cell.isExam ? color.opacity(0.72) : color.opacity(0.24)),
                    lineWidth: (isOngoing || cell.isExam) ? 2 : 1
                )
        )
    }

    private func lessonMetaChip(icon: String, text: String) -> some View {
        Label(text, systemImage: icon)
            .font(.caption.weight(.semibold))
            .foregroundStyle(.primary.opacity(0.85))
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(Color(.secondarySystemGroupedBackground).opacity(0.82), in: Capsule())
    }

    private func lessonHolidayCard(holiday: LessonTimelineEntry.HolidayEntry) -> some View {
        let kind: VacationKind = holiday.isWinterHoliday ? .winter : .summer
        return ZStack(alignment: .topLeading) {
            ScenicLandscapeView(
                date: Date(),
                festival: nil,
                vacation: kind,
                isDark: isDark,
                mascotBottomPadding: 28
            )
            VStack(alignment: .leading, spacing: 8) {
                Text(kind.title)
                    .font(.system(size: 36, weight: .heavy))
                    .foregroundStyle(.white)
                Text(kind.subtitle)
                    .font(.headline)
                    .foregroundStyle(.white.opacity(0.88))
                Spacer()
                if holiday.totalLessons > 0 || holiday.totalExams > 0 {
                    Text(L10n.isEnglish
                         ? "This term: \(holiday.totalLessons) classes · \(holiday.totalExams) exams"
                         : "本学期共 \(holiday.totalLessons) 节课 · \(holiday.totalExams) 场考试")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white.opacity(0.92))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(.black.opacity(0.24), in: Capsule())
                }
            }
            .shadow(color: .black.opacity(0.28), radius: 6, y: 2)
            .padding(28)
        }
        .clipShape(RoundedRectangle(cornerRadius: 34, style: .continuous))
    }
}
