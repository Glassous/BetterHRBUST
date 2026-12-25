import SwiftUI

struct TimetableView: View {
    @EnvironmentObject var app: AppState
    @State private var viewMode = 0
    @State private var showWeekPicker = false
    @State private var showOptions = false
    @State private var selected: TimetableCell?
    @State private var showAdd = false
    @State private var pendingMove: TimetableCell?

    var body: some View {
        VStack(spacing: 0) {
            toolbar
            if app.rescheduleMode {
                Text("第 \(app.selectedWeek) 周调课：轻点选课或长按拖拽")
                    .font(.caption)
                    .padding(8)
                    .frame(maxWidth: .infinity)
                    .background(AppTheme.amber.opacity(0.2))
            }
            Group {
                switch viewMode {
                case 1: dayAgenda
                case 2: lessonDeck
                default: weekGrid
                }
            }
        }
        .navigationTitle("第 \(app.selectedWeek) 周")
        .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: 96) }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { showOptions = true } label: { Image(systemName: "slider.horizontal.3") }
            }
        }
        .refreshable { await app.syncAll(manual: true) }
        .sheet(isPresented: $showWeekPicker) { weekPicker }
        .sheet(isPresented: $showOptions) { optionsSheet }
        .sheet(item: $selected) { cell in
            CourseDetailSheet(cell: cell)
        }
        .sheet(isPresented: $showAdd) { AddCourseSheet() }
        .overlay {
            if app.timetable.cells.isEmpty {
                ContentUnavailableView("暂无课表数据", systemImage: "calendar", description: Text("本学期暂无排课"))
            }
        }
    }

    private var toolbar: some View {
        HStack {
            Button("选择教学周") { showWeekPicker = true }
            Spacer()
            Picker("视图", selection: $viewMode) {
                Text("周").tag(0)
                Text("日").tag(1)
                Text("课").tag(2)
            }
            .pickerStyle(.segmented)
            .frame(width: 140)
            Button("今天") {
                app.selectedWeek = app.currentWeek
            }
            Button { showAdd = true } label: { Image(systemName: "plus") }
        }
        .padding(.horizontal)
        .padding(.vertical, 8)
    }

    private var weekGrid: some View {
        let days = app.hideWeekend ? Array(1...5) : Array(1...7)
        let slots = TimetableLogic.slots(for: app.sectionMode)
        let cells = app.effectiveCells(week: app.selectedWeek)
        return ScrollView([.horizontal, .vertical]) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 4) {
                    Text("").frame(width: 44)
                    ForEach(days, id: \.self) { day in
                        Text(TimetableLogic.dayShortNames[day - 1]).frame(width: 72)
                    }
                }
                ForEach(slots) { slot in
                    HStack(alignment: .top, spacing: 4) {
                        VStack {
                            Text("\(slot.period)").font(.caption.bold())
                            Text(slot.start).font(.caption2).foregroundStyle(.secondary)
                        }
                        .frame(width: 44)
                        ForEach(days, id: \.self) { day in
                            let section = app.sectionMode == .combine ? slot.period : ((slot.period + 1) / 2)
                            let match = cells.first { $0.day == day && $0.sectionIndex == section && !$0.isMovedOut }
                            cellView(match, day: day, section: section)
                        }
                    }
                }
            }
            .padding()
            .padding(.bottom, 28)
        }
    }

    private func cellView(_ cell: TimetableCell?, day: Int, section: Int) -> some View {
        Group {
            if let cell {
                VStack(alignment: .leading, spacing: 2) {
                    Text(cell.courseName).font(.caption2.weight(.semibold)).lineLimit(2)
                    Text(cell.location).font(.caption2).lineLimit(1)
                    if cell.isCancelled { Text("本周停课").font(.caption2).foregroundStyle(.red) }
                    if cell.isRescheduled { Text("调课").font(.caption2) }
                    if cell.isCustomCourse { Text(cell.customCategory == "lab" ? "实验" : "自定").font(.caption2) }
                }
                .padding(6)
                .frame(width: 72, height: app.sectionMode == .combine ? 78 : 52, alignment: .topLeading)
                .background(AppTheme.courseColor(cell.courseName).opacity(cell.isCancelled ? 0.25 : 0.85), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .foregroundStyle(.white)
                .onTapGesture {
                    if app.rescheduleMode {
                        if let pendingMove {
                            app.overrides.reschedules.append(TimetableRescheduleEntry(id: UUID().uuidString, cellId: pendingMove.id, courseName: pendingMove.courseName, fromDay: pendingMove.day, fromSection: pendingMove.sectionIndex, toDay: day, toSection: section, week: app.selectedWeek))
                            app.saveOverrides()
                            self.pendingMove = nil
                        } else {
                            pendingMove = cell
                        }
                    } else {
                        selected = cell
                    }
                }
            } else {
                RoundedRectangle(cornerRadius: 10).fill(Color(.tertiarySystemBackground)).frame(width: 72, height: app.sectionMode == .combine ? 78 : 52)
                    .onTapGesture {
                        if app.rescheduleMode, let pendingMove {
                            app.overrides.reschedules.append(TimetableRescheduleEntry(id: UUID().uuidString, cellId: pendingMove.id, courseName: pendingMove.courseName, fromDay: pendingMove.day, fromSection: pendingMove.sectionIndex, toDay: day, toSection: section, week: app.selectedWeek))
                            app.saveOverrides()
                            self.pendingMove = nil
                        }
                    }
            }
        }
    }

    private var dayAgenda: some View {
        let today = Calendar.current.component(.weekday, from: Date())
        let day = today == 1 ? 7 : today - 1
        let cells = app.effectiveCells(week: app.selectedWeek).filter { $0.day == day }.sorted { $0.sectionIndex < $1.sectionIndex }
        return List(cells) { cell in
            Button {
                selected = cell
            } label: {
                VStack(alignment: .leading) {
                    Text(cell.courseName).font(.headline)
                    Text("第\(cell.sectionIndex)大节 · \(cell.location) · \(cell.teacher)").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }

    private var lessonDeck: some View {
        let cells = app.effectiveCells(week: app.selectedWeek).sorted { ($0.day, $0.sectionIndex) < ($1.day, $1.sectionIndex) }
        return TabView {
            ForEach(cells) { cell in
                GlassCard {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(cell.courseName).font(.title.bold())
                        Text("\(TimetableLogic.dayNames[cell.day - 1]) 第\(cell.sectionIndex)大节")
                        Text(cell.location)
                        Text(cell.teacher)
                        Text(cell.weeks)
                    }
                    .padding()
                }
                .padding()
                .onTapGesture { selected = cell }
            }
        }
        .tabViewStyle(.page)
    }

    private var weekPicker: some View {
        NavigationStack {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: 5), spacing: 10) {
                ForEach(1...TimetableLogic.maxTeachingWeek, id: \.self) { week in
                    Button("第\(week)周") {
                        app.selectedWeek = week
                        showWeekPicker = false
                    }
                    .buttonStyle(.bordered)
                    .tint(week == app.selectedWeek ? AppTheme.brand : .secondary)
                }
            }
            .padding()
            .navigationTitle("选择教学周")
            .toolbar { Button("回到本周") { app.selectedWeek = app.currentWeek; showWeekPicker = false } }
        }
        .presentationDetents([.medium])
    }

    private var optionsSheet: some View {
        NavigationStack {
            Form {
                Picker("节次粒度", selection: $app.sectionMode) {
                    ForEach(SectionMode.allCases) { Text($0.label).tag($0) }
                }
                Toggle("智能隐藏无课周末", isOn: $app.hideWeekend)
                Toggle("仅看本周课程", isOn: $app.onlyThisWeek)
                Button("打开 AI 教务助手") { showOptions = false; app.openSecondary(.aiAssistant) }
                Button(app.rescheduleMode ? "退出调课模式" : "进入调课模式") { app.rescheduleMode.toggle() }
                Button("添加实验 / 自定义课程") { showOptions = false; showAdd = true }
                if !app.overrides.cancelledCourses.isEmpty {
                    Section("已停课课程 (\(app.overrides.cancelledCourses.count) 项)") {
                        ForEach(app.overrides.cancelledCourses) { item in
                            HStack {
                                Text(item.courseName)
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
        }
    }
}

struct CourseDetailSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    let cell: TimetableCell
    var body: some View {
        NavigationStack {
            List {
                Section(cell.courseName) {
                    LabeledContent("教师", value: cell.teacher)
                    LabeledContent("地点", value: cell.location)
                    LabeledContent("上课周次", value: cell.weeks)
                    LabeledContent("节次", value: "周\(cell.day) 第\(cell.sectionIndex)大节")
                    if let credit = cell.credit { LabeledContent("学分", value: String(credit)) }
                }
                Button("本周停课") {
                    app.overrides.cancelledCourses.append(CancelledCourseEntry(id: UUID().uuidString, cellId: cell.id, courseName: cell.courseName, week: app.selectedWeek))
                    app.saveOverrides()
                    dismiss()
                }
                if cell.isRescheduled {
                    Button("还原原排课") {
                        app.overrides.reschedules.removeAll { $0.id == cell.rescheduleId }
                        app.saveOverrides()
                        dismiss()
                    }
                }
                if cell.isCustomCourse {
                    Button("删除", role: .destructive) {
                        app.overrides.customCourses.removeAll { $0.id == cell.id }
                        app.saveOverrides()
                        dismiss()
                    }
                }
            }
            .navigationTitle("课程详情")
        }
    }
}

struct AddCourseSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var location = ""
    @State private var teacher = ""
    @State private var day = 1
    @State private var section = 1
    @State private var category = "lab"
    var body: some View {
        NavigationStack {
            Form {
                TextField("课程名", text: $name)
                TextField("地点", text: $location)
                TextField("教师", text: $teacher)
                Picker("星期", selection: $day) { ForEach(1...7, id: \.self) { Text(TimetableLogic.dayNames[$0 - 1]).tag($0) } }
                Picker("大节", selection: $section) { ForEach(1...6, id: \.self) { Text("第\($0)大节").tag($0) } }
                Picker("类型", selection: $category) {
                    Text("实验课").tag("lab")
                    Text("自定义课程").tag("custom")
                }
            }
            .navigationTitle(category == "lab" ? "实验课" : "自定义课程")
            .toolbar {
                Button("保存") {
                    app.overrides.customCourses.append(CustomCourseEntry(id: UUID().uuidString, courseName: name, location: location, teacher: teacher, day: day, sectionIndex: section, weeks: "1-20周", category: category, note: "", startTime: "", endTime: ""))
                    app.saveOverrides()
                    dismiss()
                }
            }
        }
    }
}
