import SwiftUI

struct TimetableView: View {
    @EnvironmentObject var app: AppState

    @State private var showWeekPicker = false
    @State private var showOptions = false
    @State private var selectedCell: TimetableCell?
    @State private var selectedUnarranged: UnarrangedCourse?
    @State private var showAdd = false
    @State private var addPrefillName = ""
    @State private var addPrefillTeacher = ""
    @State private var addDay = 1
    @State private var addSection = 1
    @State private var editingCustom: CustomCourseEntry?
    @State private var rescheduleRequest: RescheduleRequest?
    @State private var pendingMove: TimetableCell?
    @State private var toastMessage = ""

    private struct RescheduleRequest: Identifiable {
        var id = UUID()
        var cell: TimetableCell
        var presetDay: Int?
        var presetSection: Int?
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
        .navigationTitle(app.timetableViewMode == .lesson ? "课表" : "第 \(app.selectedWeek) 周")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button {
                    showWeekPicker = true
                } label: {
                    HStack(spacing: 4) {
                        Text("第 \(app.selectedWeek) 周")
                            .font(.headline)
                        Image(systemName: "chevron.down")
                            .font(.caption.weight(.semibold))
                    }
                }
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                if !atNow {
                    Button(app.timetableViewMode == .day ? "今天" : "本周") {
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
                .accessibilityLabel("添加实验或自定义课程")

                Button {
                    showOptions = true
                } label: {
                    Image(systemName: "slider.horizontal.3")
                }
                .accessibilityLabel("课表显示与工具")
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
                    editingCustom = entry
                },
                onReschedule: { target in
                    rescheduleRequest = RescheduleRequest(cell: target)
                }
            )
        }
        .sheet(item: $selectedUnarranged) { item in
            UnarrangedDetailSheet(item: item) {
                openAddSheet(day: app.selectedDay, section: 1, name: item.courseName, teacher: item.teacher)
            }
        }
        .sheet(isPresented: $showAdd) {
            CustomCourseEditorSheet(
                prefillName: addPrefillName,
                prefillTeacher: addPrefillTeacher,
                initialWeek: app.selectedWeek,
                initialDay: addDay,
                initialSection: addSection
            )
        }
        .sheet(item: $editingCustom) { entry in
            CustomCourseEditorSheet(editingEntry: entry, initialWeek: app.selectedWeek, initialDay: entry.day, initialSection: entry.sectionIndex)
        }
        .sheet(item: $rescheduleRequest) { req in
            RescheduleCourseSheet(
                cell: req.cell,
                originWeek: app.selectedWeek,
                presetDay: req.presetDay,
                presetSection: req.presetSection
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
                Picker("视图", selection: $app.timetableViewMode) {
                    ForEach(TimetableViewMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
                .frame(width: 150)
            }

            if app.timetableViewMode == .day {
                dayStrip
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(Color(.secondarySystemGroupedBackground))
    }

    private var controlSubtitle: String {
        if app.timetableViewMode == .day {
            let date = TimetableLogic.dateFor(week: app.selectedWeek, day: app.selectedDay, currentWeek: app.currentWeek)
            let isToday = app.selectedWeek == app.currentWeek && app.selectedDay == TimetableLogic.todayDayOfWeek()
            let count = weekCells.filter { $0.day == app.selectedDay && !$0.isMovedOut && !$0.isCancelled }.count
            return "\(TimetableLogic.monthDayText(date)) · \(isToday ? "今天" : TimetableLogic.dayNames[app.selectedDay - 1]) · \(count > 0 ? "\(count) 节课" : "无课")"
        } else {
            let month = TimetableLogic.monthTitle(week: app.selectedWeek, currentWeek: app.currentWeek)
            let weekTag = app.selectedWeek == app.currentWeek ? "本周" : "非本周"
            let count = weekCells.filter { !$0.isMovedOut && !$0.isCancelled }.count
            return "\(month) · \(weekTag) · \(count > 0 ? "\(count) 节课" : "本周无课")"
        }
    }

    private var rescheduleBanner: some View {
        HStack(spacing: 8) {
            Image(systemName: "arrow.left.arrow.right")
                .foregroundStyle(AppTheme.amber)
            Text(pendingMove == nil ? "第 \(app.selectedWeek) 周调课：轻点选课" : "已选「\(pendingMove?.courseName ?? "")」，轻点目标格")
                .font(.caption.weight(.medium))
                .lineLimit(1)
            Spacer()
            if pendingMove != nil {
                Button("重选") { pendingMove = nil }
                    .font(.caption.weight(.semibold))
            }
            Button("退出") {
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
        let rowHeight: CGFloat = app.sectionMode == .combine ? 104 : 52
        let needsHorizontalScroll = days.count > 5

        return ScrollView {
            VStack(spacing: 12) {
                if app.timetable.cells.isEmpty && app.overrides.customCourses.isEmpty {
                    ContentUnavailableView("暂无课表数据", systemImage: "calendar", description: Text("下拉刷新同步教务课表，或点击右上角 + 添加课程"))
                        .padding(.top, 60)
                } else {
                    Group {
                        if needsHorizontalScroll {
                            ScrollView(.horizontal, showsIndicators: false) {
                                gridTable(days: days, slots: slots, todayDay: todayDay, currentHighlight: currentHighlight, rowHeight: rowHeight, fixedColWidth: 68)
                            }
                        } else {
                            gridTable(days: days, slots: slots, todayDay: todayDay, currentHighlight: currentHighlight, rowHeight: rowHeight, fixedColWidth: nil)
                        }
                    }
                    .padding(6)
                    .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .padding(.horizontal, 6)
                }

                if !app.timetable.unarranged.isEmpty {
                    unarrangedSection
                        .padding(.horizontal, 12)
                }
            }
            .padding(.top, 10)
            .padding(.bottom, 124)
        }
    }

    private func gridTable(days: [Int], slots: [TimeSlot], todayDay: Int, currentHighlight: CurrentSlotHighlight?, rowHeight: CGFloat, fixedColWidth: CGFloat?) -> some View {
        VStack(spacing: 5) {
            HStack(spacing: 3) {
                Text(TimetableLogic.monthTitle(week: app.selectedWeek, currentWeek: app.currentWeek))
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .frame(width: 32)
                ForEach(days, id: \.self) { day in
                    let isToday = app.selectedWeek == app.currentWeek && day == todayDay
                    VStack(spacing: 1) {
                        Text(TimetableLogic.dayNames[day - 1])
                            .font(.caption2.weight(isToday ? .bold : .medium))
                        Text(TimetableLogic.dayDateLabel(week: app.selectedWeek, day: day, currentWeek: app.currentWeek))
                            .font(.caption2)
                            .foregroundStyle(isToday ? .white.opacity(0.9) : .secondary)
                    }
                    .foregroundStyle(isToday ? .white : .primary)
                    .frame(width: fixedColWidth)
                    .frame(maxWidth: fixedColWidth == nil ? .infinity : nil)
                    .padding(.vertical, 5)
                    .background(isToday ? AppTheme.brand : Color.clear, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }

            ForEach(slots) { slot in
                let combineSection = app.sectionMode == .combine ? slot.period : ((slot.period + 1) / 2)
                let isCurrentPeriod = app.sectionMode == .combine && currentHighlight?.period == slot.period
                HStack(alignment: .top, spacing: 3) {
                    VStack(spacing: 1) {
                        Text("\(slot.period)")
                            .font(.caption2.bold())
                            .foregroundStyle(isCurrentPeriod ? .white : .primary)
                            .padding(.horizontal, 5)
                            .padding(.vertical, 1)
                            .background(isCurrentPeriod ? AppTheme.brand : Color.clear, in: Capsule())
                        Text(slot.start)
                            .font(.system(size: 8.5))
                            .foregroundStyle(.secondary)
                        if app.sectionMode == .combine {
                            Text(slot.end)
                                .font(.system(size: 8.5))
                                .foregroundStyle(.tertiary)
                        }
                    }
                    .frame(width: 32, height: rowHeight, alignment: .center)

                    ForEach(days, id: \.self) { day in
                        let isTodayCol = app.selectedWeek == app.currentWeek && day == todayDay
                        let matches = weekCells.filter { $0.day == day && $0.sectionIndex == combineSection }
                        gridCell(matches: matches, day: day, section: combineSection, height: rowHeight, isTodayCol: isTodayCol, fixedColWidth: fixedColWidth)
                    }
                }
            }
        }
    }

    private func gridCell(matches: [TimetableCell], day: Int, section: Int, height: CGFloat, isTodayCol: Bool, fixedColWidth: CGFloat?) -> some View {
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
                    Text("调至")
                        .font(.system(size: 9, weight: .semibold))
                        .foregroundStyle(AppTheme.brand)
                }
            } else {
                VStack(spacing: 2) {
                    ForEach(matches.prefix(2)) { cell in
                        courseGridCard(cell, compact: matches.count > 1 || app.sectionMode == .base)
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
                rescheduleRequest = RescheduleRequest(cell: moveSource, presetDay: day, presetSection: section)
                pendingMove = nil
            } else if matches.isEmpty {
                openAddSheet(day: day, section: section)
            }
        }
    }

    private func courseGridCard(_ cell: TimetableCell, compact: Bool) -> some View {
        let isWeekActive = cell.isCustomCourse || cell.isRescheduled || TimetableLogic.isCourseActiveInWeek(cell.weeks, targetWeek: app.selectedWeek)
        let isSelectedForMove = pendingMove?.id == cell.id
        let baseColor = AppTheme.courseColor(cell.courseName)

        return Group {
            if cell.isMovedOut {
                VStack(alignment: .leading, spacing: 2) {
                    Text("已调出")
                        .font(.system(size: 8.5, weight: .semibold))
                        .foregroundStyle(.secondary)
                    Text(cell.courseName)
                        .font(.system(size: 10, weight: .medium))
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
                .padding(5)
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
                            .font(.system(size: 8.5, weight: .bold))
                            .padding(.horizontal, 5)
                            .padding(.vertical, 1)
                            .background(.white.opacity(0.24), in: Capsule())
                    }
                    Text(cell.courseName)
                        .font(.system(size: compact ? 9.5 : 11, weight: .bold))
                        .lineLimit(compact ? 2 : 3)
                        .minimumScaleFactor(0.86)
                    if !compact {
                        Spacer(minLength: 1)
                        Text(cell.location.ifEmpty("待定"))
                            .font(.system(size: 9.5, weight: .medium))
                            .opacity(0.94)
                            .lineLimit(2)
                            .minimumScaleFactor(0.85)
                    }
                }
                .padding(5)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .background(baseColor.opacity((isWeekActive && !cell.isCancelled) ? 0.88 : 0.36), in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                .foregroundStyle((isWeekActive && !cell.isCancelled) ? .white : .primary)
                .overlay {
                    if isSelectedForMove {
                        RoundedRectangle(cornerRadius: 9, style: .continuous)
                            .strokeBorder(AppTheme.brand, lineWidth: 2)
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
                        rescheduleRequest = RescheduleRequest(cell: moveSource, presetDay: cell.day, presetSection: cell.sectionIndex)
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
                Label("查看详情", systemImage: "info.circle")
            }
            if !cell.isExam && !cell.isMovedOut && !cell.isCustomCourse && !cell.isCancelled {
                Button {
                    rescheduleRequest = RescheduleRequest(cell: cell)
                } label: {
                    Label("临时调课", systemImage: "arrow.left.arrow.right")
                }
            }
        }
    }

    private func cellBadge(_ cell: TimetableCell, isWeekActive: Bool) -> String? {
        if cell.isCancelled { return "停课" }
        if cell.isExam { return "考试" }
        if cell.isCustomCourse { return cell.customCategory == "lab" ? "实验" : "自定" }
        if cell.isRescheduled { return "调课" }
        if !isWeekActive { return "非本周" }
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

        return ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text("\(TimetableLogic.monthDayText(date)) · \(TimetableLogic.dayNames[app.selectedDay - 1])")
                                .font(.headline)
                            if isToday {
                                StatusPill(text: "今天", color: AppTheme.brand)
                            }
                        }
                        Text(activeCount == 0 ? "全天空闲，适合自习或休息" : "共 \(activeCount) 节课程 · 约 \(activeCount * 2) 学时")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button {
                        let used = Set(dayCells.map(\.sectionIndex))
                        let freeSlot = (1...6).first { !used.contains($0) } ?? 1
                        openAddSheet(day: app.selectedDay, section: freeSlot)
                    } label: {
                        Label("添加", systemImage: "plus")
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.small)
                }

                if dayCells.isEmpty {
                    GlassCard(padding: 24) {
                        VStack(spacing: 10) {
                            IconTile(systemImage: "calendar.badge.checkmark", tint: AppTheme.emerald, size: 48)
                            Text(isToday ? "今天没有安排课程" : "这一天没有安排课程")
                                .font(.headline)
                            Text("好好休息、去自习，或手动补充实验课与个人日程")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                            Button("添加实验 / 个人日程") {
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

                if !app.timetable.unarranged.isEmpty {
                    unarrangedSection
                }
            }
            .padding(16)
            .padding(.bottom, 112)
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
                Text("第\(cell.sectionIndex)大节")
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
                                StatusPill(text: "已调出", color: .secondary)
                            } else if cell.isCancelled {
                                StatusPill(text: "已停课", color: .red)
                            } else if status.isOngoing {
                                StatusPill(text: "上课中", color: AppTheme.brand)
                            } else if let badge = cellBadge(cell, isWeekActive: true) {
                                StatusPill(text: badge, color: color)
                            }
                        }
                        if cell.isMovedOut && !cell.movedToLabel.isEmpty {
                            Text("已调出至 \(cell.movedToLabel)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        } else {
                            HStack(spacing: 12) {
                                Label(cell.location.ifEmpty("地点待定"), systemImage: "mappin.and.ellipse")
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

    // MARK: - Lesson Deck View (Aligned with Android LessonCourseCard)

    private var lessonDeckContent: some View {
        let cells = weekCells.filter { !$0.isMovedOut }.sorted { ($0.day, $0.sectionIndex) < ($1.day, $1.sectionIndex) }
        let month = Calendar.current.component(.month, from: Date())
        let holidayKind: VacationKind = (month >= 5 && month <= 9) ? .summer : .winter

        return VStack(spacing: 8) {
            Picker("视图", selection: $app.timetableViewMode) {
                ForEach(TimetableViewMode.allCases) { mode in
                    Text(mode.label).tag(mode)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.top, 8)

            if cells.isEmpty {
                ContentUnavailableView("本周暂无课程", systemImage: "sparkles", description: Text("好好休息，或切换其他教学周查看"))
            } else {
                TabView {
                    ForEach(Array(cells.enumerated()), id: \.element.id) { idx, cell in
                        lessonCard(cell, isNext: idx == 0)
                            .padding(.horizontal, 16)
                            .padding(.top, 10)
                            .padding(.bottom, 108)
                    }
                    lessonHolidayCard(kind: holidayKind)
                        .padding(.horizontal, 16)
                        .padding(.top, 10)
                        .padding(.bottom, 108)
                }
                .tabViewStyle(.page(indexDisplayMode: .automatic))
            }
        }
    }

    private func lessonCard(_ cell: TimetableCell, isNext: Bool) -> some View {
        let range = TimetableLogic.slotTimeRange(for: cell)
        let status = TimetableLogic.courseStatusLabel(cell: cell, week: app.selectedWeek, currentWeek: app.currentWeek)
        let date = TimetableLogic.dateFor(week: app.selectedWeek, day: cell.day, currentWeek: app.currentWeek)
        let color = AppTheme.courseColor(cell.courseName)
        let statusText: String = {
            if cell.isCancelled { return "已停课" }
            if status.isOngoing { return cell.isExam ? "考试进行中" : "正在上课" }
            if !status.isFinished && isNext { return cell.isExam ? "下场考试" : "下节课" }
            if !status.isFinished { return cell.isExam ? "后续考试" : "后续课程" }
            return cell.isExam ? "考试已结束" : "已结束"
        }()
        let titleSize: CGFloat = {
            let len = cell.courseName.count
            if len <= 6 { return 40 }
            if len <= 10 { return 36 }
            if len <= 15 { return 32 }
            if len <= 22 { return 28 }
            return 24
        }()
        let scheduleHeader = "第 \(app.selectedWeek) 周 · \(TimetableLogic.dayNames[max(0, min(6, cell.day - 1))]) · \(TimetableLogic.monthDayText(date))"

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
                        Text(cell.isExam ? cell.examProperty.ifEmpty("考试安排") : (cell.customTimeText.isEmpty ? "第 \(cell.sectionIndex) 大节" : cell.sectionLabel.ifEmpty("自定义时段")))
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }

                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 8) {
                            Image(systemName: "mappin.and.ellipse")
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(color)
                            Text(cell.location.ifEmpty(cell.isExam ? "考场待定" : "地点待定"))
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
                                lessonMetaChip(icon: "graduationcap", text: "\(formatCleanNumber(credit)) 学分")
                            }
                            if !cell.hoursType.isEmpty {
                                lessonMetaChip(icon: "tag", text: cell.hoursType)
                            }
                        }
                    }

                    if cell.isRescheduled && !cell.originSummary.isEmpty {
                        Label("原排课：\(cell.originSummary)", systemImage: "arrow.left.arrow.right")
                            .font(.caption.weight(.medium))
                            .foregroundStyle(.secondary)
                    }
                    if !cell.note.isEmpty {
                        Label("备注：\(cell.note)", systemImage: "note.text")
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
                    Text("未排课课程").font(.headline)
                    Spacer()
                    StatusPill(text: "\(app.timetable.unarranged.count) 门", color: .orange)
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

                        Button("排入课表") {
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
                    Text("共 \(app.semesterTotalWeeks) 教学周 · 当前第 \(app.currentWeek) 周")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 5), spacing: 10) {
                        ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { week in
                            let selected = week == app.selectedWeek
                            let current = week == app.currentWeek
                            Button {
                                app.selectedWeek = week
                                showWeekPicker = false
                            } label: {
                                VStack(spacing: 2) {
                                    Text("\(week)").font(.headline)
                                    Text(current ? "本周" : "周").font(.caption2)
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
            .navigationTitle("选择教学周")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if app.selectedWeek != app.currentWeek {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("回到本周") {
                            app.selectedWeek = app.currentWeek
                            showWeekPicker = false
                        }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("关闭") { showWeekPicker = false }
                }
            }
        }
        .presentationDetents([.medium])
    }

    private var optionsSheet: some View {
        NavigationStack {
            Form {
                Section("显示偏好") {
                    Picker("节次粒度", selection: $app.sectionMode) {
                        ForEach(SectionMode.allCases) { Text($0.label).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    Toggle("智能隐藏无课周末", isOn: $app.hideWeekend)
                    Toggle("仅看本周课程", isOn: $app.onlyThisWeek)
                }

                Section("快捷工具") {
                    Button {
                        showOptions = false
                        app.showAIAssistant = true
                    } label: {
                        Label("打开 AI 教务助手", systemImage: "sparkles")
                    }
                    Button {
                        pendingMove = nil
                        app.rescheduleMode.toggle()
                        showOptions = false
                    } label: {
                        Label(app.rescheduleMode ? "退出调课模式" : "进入调课模式", systemImage: "arrow.left.arrow.right")
                    }
                    Button {
                        showOptions = false
                        openAddSheet(day: app.selectedDay, section: 1)
                    } label: {
                        Label("添加实验 / 自定义课程", systemImage: "plus.circle")
                    }
                }

                if !app.overrides.cancelledCourses.isEmpty {
                    Section("已停课课程（\(app.overrides.cancelledCourses.count) 项）") {
                        ForEach(app.overrides.cancelledCourses) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.courseName)
                                    Text("第 \(item.week) 周")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Button("恢复") {
                                    app.overrides.cancelledCourses.removeAll { $0.id == item.id }
                                    app.saveOverrides()
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("课表显示与工具")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") {
                        app.persistPreferences()
                        showOptions = false
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    private func openAddSheet(day: Int, section: Int, name: String = "", teacher: String = "") {
        addDay = day
        addSection = section
        addPrefillName = name
        addPrefillTeacher = teacher
        showAdd = true
    }
}
