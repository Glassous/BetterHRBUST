import SwiftUI
import UIKit

struct AcademicHubView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    var body: some View {
        VStack(spacing: 0) {
            AppStatusBannerBar()

            Picker("学业", selection: $app.academicSegment) {
                Text("成绩单").tag(0)
                Text("考试日程").tag(1)
            }
            .pickerStyle(.segmented)
            .frame(maxWidth: horizontalSizeClass == .regular ? 360 : .infinity)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity)
            .background(Color(.secondarySystemGroupedBackground))

            if app.academicSegment == 0 {
                ScoresView()
            } else {
                ExamsView()
            }
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("学业")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            let scope = app.studentId.isEmpty ? "default" : app.studentId
            if app.academicInitializedForStudent != scope {
                app.academicInitializedForStudent = scope
                if !app.upcomingExams.isEmpty {
                    app.academicSegment = 1
                }
            }
        }
        .refreshable {
            await app.syncAll(manual: true)
        }
    }
}

struct ScoresView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    @State private var query = ""
    @State private var semester = "全部学期"
    @State private var propertyFilter = "全部"
    @State private var passFilter = "全部"
    @State private var showAlgo = false
    @State private var initializedAlgoExpansion = false
    @State private var showFilterSheet = false
    @State private var selectedScore: DedupedScore?

    private let propertyOptions = ["全部", "必修", "限选", "任选"]
    private let passOptions = ["全部", "仅及格", "未通过", "待出分"]

    private var dedupedScores: [DedupedScore] {
        GpaCalculator.dedupeScores(app.scores).sorted { a, b in
            let ka = GpaCalculator.semesterSortKey(year: a.item.year, term: a.item.term)
            let kb = GpaCalculator.semesterSortKey(year: b.item.year, term: b.item.term)
            if ka != kb { return ka > kb }
            return a.item.courseId < b.item.courseId
        }
    }

    private var semesters: [String] {
        let pairs = Set(app.scores.map { GpaCalculator.semesterLabel(year: $0.year, term: $0.term) })
        let sorted = pairs.sorted { a, b in
            let ap = a.split(separator: " ").map(String.init)
            let bp = b.split(separator: " ").map(String.init)
            return GpaCalculator.semesterSortKey(year: ap.first, term: ap.dropFirst().first) > GpaCalculator.semesterSortKey(year: bp.first, term: bp.dropFirst().first)
        }
        return ["全部学期"] + sorted
    }

    private var filtered: [DedupedScore] {
        dedupedScores.filter { entry in
            let item = entry.item
            let matchQuery = query.trimmingCharacters(in: .whitespaces).isEmpty
                || item.courseName.localizedCaseInsensitiveContains(query)
                || item.courseId.localizedCaseInsensitiveContains(query)
            let semLabel = GpaCalculator.semesterLabel(year: item.year, term: item.term)
            let matchSem = semester == "全部学期" || semLabel == semester
            let matchProp: Bool
            switch propertyFilter {
            case "必修": matchProp = GpaCalculator.resolveProperty(item.property) == "required"
            case "限选": matchProp = GpaCalculator.resolveProperty(item.property) == "limited"
            case "任选": matchProp = GpaCalculator.resolveProperty(item.property) == "elective"
            default: matchProp = true
            }
            let matchPass: Bool
            switch passFilter {
            case "仅及格": matchPass = item.passed && !item.pending
            case "未通过": matchPass = !item.passed && !item.pending
            case "待出分": matchPass = item.pending
            default: matchPass = true
            }
            return matchQuery && matchSem && matchProp && matchPass
        }
    }

    private var activeFilterCount: Int {
        var count = 0
        if semester != "全部学期" { count += 1 }
        if propertyFilter != "全部" { count += 1 }
        if passFilter != "全部" { count += 1 }
        return count
    }

    var body: some View {
        let isRegular = horizontalSizeClass == .regular
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let useSplit = (isRegular && geo.size.width >= 820) || reserved.hasActiveDivision

            Group {
                if useSplit {
                    AdaptiveSplitArrangement(
                        spacing: 16,
                        preferSideBySide: true,
                        hasActiveDivision: reserved.hasActiveDivision,
                        secondaryFixedWidth: geo.size.width >= 1040 ? 380 : 340,
                        secondaryLeadingWhenSideBySide: true
                    ) {
                        scoresListScroll(gridMinWidth: 280, includeOverview: false, overviewColumns: 2)
                    } secondary: {
                        ScrollView {
                            overviewCard(columns: 2)
                                .padding(16)
                                .adaptiveScrollBottomPadding(compact: 36, regular: 32)
                        }
                    }
                } else {
                    scoresListScroll(
                        gridMinWidth: 300,
                        includeOverview: true,
                        overviewColumns: isRegular ? 4 : 2
                    )
                }
            }
        }
        .onAppear {
            if !initializedAlgoExpansion {
                initializedAlgoExpansion = true
                if horizontalSizeClass == .regular {
                    showAlgo = true
                }
            }
        }
        .inspector(isPresented: Binding(
            get: { isRegular && selectedScore != nil },
            set: { if !$0 { selectedScore = nil } }
        )) {
            if let entry = selectedScore {
                NavigationStack {
                    ScoreDetailContent(item: entry.item)
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("关闭") { selectedScore = nil }
                            }
                        }
                }
                .inspectorColumnWidth(min: 300, ideal: 360, max: 440)
            }
        }
        .sheet(isPresented: $showFilterSheet) {
            scoreFilterSheet
        }
        .sheet(item: Binding(
            get: { isRegular ? nil : selectedScore },
            set: { selectedScore = $0 }
        )) { entry in
            ScoreDetailSheet(item: entry.item)
        }
    }

    private func scoresListScroll(gridMinWidth: CGFloat, includeOverview: Bool, overviewColumns: Int) -> some View {
        let isRegular = horizontalSizeClass == .regular
        return ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                if includeOverview {
                    overviewCard(columns: overviewColumns)
                }
                GradeForecastCard()
                    .id(GradeForecastSource.account(app.username))
                searchAndFilterBar
                Text("\(filtered.count) 门课程")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 4)

                if filtered.isEmpty {
                    ContentUnavailableView("未找到成绩记录", systemImage: "doc.text.magnifyingglass", description: Text("尝试调整搜索词或重置筛选条件"))
                        .padding(.top, 24)
                } else {
                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: isRegular, minWidth: gridMinWidth, spacing: 10),
                        spacing: 10
                    ) {
                        ForEach(filtered) { entry in
                            scoreRow(entry)
                        }
                    }
                }
            }
            .adaptiveReadableWidth(includeOverview ? 960 : 1200)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 116, regular: 32)
        }
    }

    private func overviewCard(columns: Int) -> some View {
        let s = app.stats
        let gridCols = Array(repeating: GridItem(.flexible(), spacing: 12), count: columns)
        return TintedCard(tint: app.monetEnabled ? app.coverSeed : AppTheme.brand, padding: 16) {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("学业概览")
                        .font(.headline)
                    Spacer()
                    StatusPill(text: s.risk.label, color: s.risk.level == "none" ? AppTheme.emerald : .red)
                }

                LazyVGrid(columns: gridCols, spacing: 12) {
                    statTile(title: "GPA", value: s.gpaAvailable ? String(format: "%.2f", s.gpa) : "—", tint: AppTheme.brand)
                    statTile(title: "均分", value: s.gpaAvailable ? String(format: "%.1f", s.weightedAvg) : "—", tint: .primary)
                    statTile(title: "学分", value: "\(formatCleanNumber(s.earnedCredits))/\(formatCleanNumber(s.totalCredits))", tint: .primary)
                    statTile(title: "挂科", value: "\(s.failedCount)", tint: s.failedCount > 0 ? .red : .primary)
                }

                Text("已出分 \(s.gradedCourseCount)/\(s.courseCount) 门必修课 · \(formatCleanNumber(s.gradedCredits)) 学分")
                    .font(.caption).foregroundStyle(.secondary)
                DisclosureGroup(isExpanded: $showAlgo) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(GpaCalculator.statsScopeNote)
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                            .padding(.top, 6)

                        algorithmRow(
                            title: "① 学位证算法",
                            detail: String(format: "门槛 %.1f · E 类最高 1 门 + 剩余 A–E 类最高 1 门", s.degree.threshold),
                            value: s.degree.gpaAvailable ? String(format: "%.2f", s.degree.gpa) : "—",
                            status: s.degree.gpaAvailable ? (s.degree.qualified ? "达标" : "未达标") : "待出分",
                            ok: s.degree.qualified
                        )

                        RecommendConditionView(result: s.recommend)

                        algorithmRow(
                            title: "③ 学业风险预警",
                            detail: s.risk.description,
                            value: s.risk.label,
                            status: s.risk.level == "none" ? "正常" : "预警",
                            ok: s.risk.level == "none"
                        )
                    }
                } label: {
                    Text(showAlgo ? "收起算法" : "特色算法详情")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(AppTheme.brand)
                }
            }
        }
    }

    private func statTile(title: String, value: String, tint: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
            Text(value)
                .font(.title2.monospacedDigit().bold())
                .foregroundStyle(tint)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .background(Color(.secondarySystemGroupedBackground).opacity(0.72), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func algorithmRow(title: String, detail: String, value: String, status: String, ok: Bool) -> some View {
        let tint: Color = status == "待出分" ? .secondary : (ok ? AppTheme.emerald : .red)
        return HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.caption.weight(.semibold))
                Text(detail)
                    .font(.caption2)
                    .foregroundStyle(.secondary)
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                Text(value)
                    .font(.subheadline.monospacedDigit().bold())
                    .foregroundStyle(tint)
                StatusPill(text: status, color: tint)
            }
        }
        .padding(10)
        .background(Color(.secondarySystemGroupedBackground).opacity(0.85), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var searchAndFilterBar: some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("搜索课程名或课号...", text: $query)
                    if !query.isEmpty {
                        Button { query = "" } label: {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())

                Button {
                    showFilterSheet = true
                } label: {
                    Image(systemName: "line.3.horizontal.decrease.circle")
                        .font(.title3)
                        .foregroundStyle(activeFilterCount > 0 ? AppTheme.brand : .primary)
                        .overlay(alignment: .topTrailing) {
                            if activeFilterCount > 0 {
                                Text("\(activeFilterCount)")
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(.white)
                                    .frame(width: 15, height: 15)
                                    .background(AppTheme.brand, in: Circle())
                                    .offset(x: 4, y: -4)
                            }
                        }
                }
                .buttonStyle(.plain)
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    filterChip(semester == "全部学期" ? "学期: 全部" : semester, active: semester != "全部学期") {
                        showFilterSheet = true
                    }
                    filterChip("性质: \(propertyFilter)", active: propertyFilter != "全部") {
                        if let idx = propertyOptions.firstIndex(of: propertyFilter) {
                            propertyFilter = propertyOptions[(idx + 1) % propertyOptions.count]
                        }
                    }
                    filterChip("状态: \(passFilter)", active: passFilter != "全部") {
                        if let idx = passOptions.firstIndex(of: passFilter) {
                            passFilter = passOptions[(idx + 1) % passOptions.count]
                        }
                    }
                    if activeFilterCount > 0 || !query.isEmpty {
                        Button("重置") {
                            semester = "全部学期"
                            propertyFilter = "全部"
                            passFilter = "全部"
                            query = ""
                        }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.red)
                    }
                }
            }
        }
    }

    private func filterChip(_ title: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.medium))
                .foregroundStyle(active ? .white : .primary)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(active ? AppTheme.brand : Color(.secondarySystemGroupedBackground), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func scoreRow(_ entry: DedupedScore) -> some View {
        let item = entry.item
        let scoreTint: Color = item.pending ? .secondary : (item.passed ? AppTheme.brand : .red)
        let displayScore = item.score.isEmpty ? (item.pending ? "待出分" : "—") : item.score
        return Button {
            selectedScore = entry
        } label: {
            GlassCard(padding: 14, cornerRadius: 18) {
                HStack(alignment: .center, spacing: 12) {
                    VStack(alignment: .leading, spacing: 5) {
                        Text(item.courseName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(2)
                        HStack(spacing: 6) {
                            if item.pending {
                                StatusPill(text: "待出分", color: .orange)
                            } else if !item.passed {
                                StatusPill(text: "未通过", color: .red)
                            }
                            if entry.recordCount > 1 {
                                StatusPill(text: "补考/重修已合并", color: .purple)
                            }
                        }
                        Text("\(GpaCalculator.semesterLabel(year: item.year, term: item.term)) · \(item.property) · \(formatCleanNumber(item.credit)) 学分")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text(displayScore)
                        .font(.title3.monospacedDigit().bold())
                        .foregroundStyle(scoreTint)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(scoreTint.opacity(0.12), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }
        }
        .buttonStyle(.plain)
    }

    private var scoreFilterSheet: some View {
        NavigationStack {
            Form {
                Section("学期") {
                    Picker("学期", selection: $semester) {
                        ForEach(semesters, id: \.self) { Text($0).tag($0) }
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                }
                Section("课程性质") {
                    Picker("课程性质", selection: $propertyFilter) {
                        ForEach(propertyOptions, id: \.self) { Text($0).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                Section("通过状态") {
                    Picker("通过状态", selection: $passFilter) {
                        ForEach(passOptions, id: \.self) { Text($0).tag($0) }
                    }
                    .pickerStyle(.segmented)
                }
                Section {
                    Button("全部重置", role: .destructive) {
                        semester = "全部学期"
                        propertyFilter = "全部"
                        passFilter = "全部"
                    }
                }
            }
            .navigationTitle("筛选成绩")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成（\(filtered.count) 门）") { showFilterSheet = false }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}

struct ScoreDetailContent: View {
    let item: ScoreItem

    var body: some View {
        List {
            Section {
                VStack(alignment: .leading, spacing: 6) {
                    Text(item.courseName)
                        .font(.title3.bold())
                    Text("\(item.courseId)\(item.courseSeq.isEmpty ? "" : " · \(item.courseSeq)")")
                        .font(.caption.monospaced())
                        .foregroundStyle(.secondary)
                }
                .padding(.vertical, 4)

                HStack(spacing: 10) {
                    detailMetric("总评分数", value: item.score.isEmpty ? (item.pending ? "待出分" : "—") : item.score, color: item.pending ? .secondary : (item.passed ? AppTheme.brand : .red))
                    detailMetric("学分", value: formatCleanNumber(item.credit), color: .primary)
                    detailMetric("学时", value: "\(item.hours)", color: .primary)
                }
                .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
            }

            Section("修读信息") {
                LabeledContent("修读学年学期", value: "\(item.year) 学年 第 \(item.term) 学期")
                LabeledContent("选课属性", value: item.property)
                LabeledContent("所属课组", value: item.courseGroup.ifEmpty("无"))
                LabeledContent("考试性质", value: item.examType)
            }

            Section("成绩信息") {
                LabeledContent("及格状态", value: item.pending ? "待出分" : (item.passed ? "及格\(item.passMark.isEmpty ? "" : "（\(item.passMark)）")" : "未通过\(item.passMark.isEmpty ? "" : "（\(item.passMark)）")"))
                    .foregroundStyle(item.pending ? Color.secondary : (item.passed ? Color.primary : Color.red))
                LabeledContent("单科绩点", value: GpaCalculator.hasGradedScore(item) ? String(format: "%.2f", GpaCalculator.gradePoint(item.score)) : "—")
                LabeledContent("备注", value: item.remark.ifEmpty("无"))
            }
        }
        .navigationTitle("课程成绩明细")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func detailMetric(_ title: String, value: String, color: Color) -> some View {
        VStack(spacing: 4) {
            Text(title).font(.caption2).foregroundStyle(.secondary)
            Text(value).font(.title3.bold()).foregroundStyle(color)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(Color(.tertiarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

struct ScoreDetailSheet: View {
    @Environment(\.dismiss) private var dismiss
    let item: ScoreItem

    var body: some View {
        NavigationStack {
            ScoreDetailContent(item: item)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("关闭") { dismiss() }
                    }
                }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}

struct ExamsView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    var body: some View {
        let isRegular = horizontalSizeClass == .regular
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("近期考试（\(app.upcomingExams.count) 门）")
                    .font(.headline)
                    .padding(.horizontal, 4)

                if !app.examHistoryComplete {
                    GlassCard(padding: 14) {
                        Label(app.exams.isEmpty ? "尚未获得完整考试安排，请同步重试。" : "考试历史未同步完整，当前显示本机已保存的记录。", systemImage: "clock.arrow.circlepath")
                            .font(.subheadline)
                            .foregroundStyle(.primary)
                    }
                }
                if app.upcomingExams.isEmpty {
                    GlassCard(padding: 20) {
                        VStack(alignment: .leading, spacing: 6) {
                            Label(app.examHistoryComplete ? "近期暂无待考科目" : "近期考试暂未确认", systemImage: app.examHistoryComplete ? "calendar.badge.checkmark" : "exclamationmark.circle")
                                .font(.headline)
                            Text(!app.examHistoryComplete ? "获得完整考试历史后才能确认近期安排。" : app.finishedExams.isEmpty ? "目前没有待考安排。" : "当前已公布的 \(app.finishedExams.count) 门考试均已结束，可前往二级页查看与筛选历史考试。")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                } else {
                    ExamCalendarShareButton(exams: app.upcomingExams, label: "导出近期考试日历")
                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: isRegular, minWidth: 320, spacing: 12),
                        spacing: 12
                    ) {
                        ForEach(app.upcomingExams) { exam in
                            examCard(exam)
                        }
                    }
                }

                if !app.exams.isEmpty {
                    Button {
                        app.openSecondary(.examHistory)
                    } label: {
                        GlassCard(padding: 14) {
                            HStack {
                                IconTile(systemImage: "clock.arrow.circlepath", tint: AppTheme.brand, size: 36)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("全部考试（\(app.exams.count) 门）")
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                    Text("筛选未开考与已结束的历史考试")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.tertiary)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 116, regular: 32)
        }
    }

    private func examCard(_ exam: ExamItem) -> some View {
        let urgent = exam.countdownDays <= 3
        let tint: Color = urgent ? .red : AppTheme.brand
        return TintedCard(tint: tint, padding: 16) {
            HStack(alignment: .top, spacing: 12) {
                VStack(alignment: .leading, spacing: 6) {
                    Text(exam.courseName)
                        .font(.headline)
                        .lineLimit(2)
                    Label(exam.time.ifEmpty("时间待定"), systemImage: "calendar")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Label(exam.location.ifEmpty("考场待定"), systemImage: "mappin.and.ellipse")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text([exam.property, exam.courseId].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                }
                Spacer()
                VStack(spacing: 2) {
                    if exam.countdownDays <= 0 {
                        Text("今天")
                            .font(.headline.bold())
                            .foregroundStyle(tint)
                    } else {
                        Text("\(exam.countdownDays)")
                            .font(.title2.monospacedDigit().bold())
                            .foregroundStyle(tint)
                        Text("天后")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
                .background(Color(.secondarySystemGroupedBackground).opacity(0.85), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
        }
    }
}

struct ExamHistoryView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var filter = 0
    @State private var property = "全部"
    @State private var query = ""

    private var properties: [String] {
        let all = Array(Set(app.exams.map(\.property).filter { !$0.isEmpty })).sorted()
        return all.count > 1 ? all : []
    }

    private var items: [ExamItem] {
        app.exams.filter { exam in
            let matchQuery = query.isEmpty
                || exam.courseName.localizedCaseInsensitiveContains(query)
                || exam.location.localizedCaseInsensitiveContains(query)
                || exam.courseId.localizedCaseInsensitiveContains(query)
            let matchProp = property == "全部" || exam.property == property
            let matchStatus: Bool
            switch filter {
            case 1: matchStatus = exam.isUpcoming
            case 2: matchStatus = exam.isFinished
            default: matchStatus = true
            }
            return matchQuery && matchProp && matchStatus
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if !app.examHistoryComplete {
                    GlassCard(padding: 14) {
                        Label("考试历史未同步完整，当前显示本机已保存的记录。", systemImage: "clock.arrow.circlepath")
                            .font(.subheadline)
                    }
                }
                HStack(spacing: 6) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("搜索课程名、考场或课程号", text: $query)
                    if !query.isEmpty {
                        Button { query = "" } label: {
                            Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 9)
                .background(Color(.secondarySystemGroupedBackground), in: Capsule())

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        statusChip("全部 (\(app.exams.count))", selected: filter == 0) { filter = 0 }
                        statusChip("未开考 (\(app.upcomingExams.count))", selected: filter == 1) { filter = 1 }
                        statusChip("已结束 (\(app.finishedExams.count))", selected: filter == 2) { filter = 2 }
                    }
                    .padding(.vertical, 2)
                }

                if !properties.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            ForEach(properties, id: \.self) { prop in
                                statusChip(prop, selected: property == prop) {
                                    property = (property == prop) ? "全部" : prop
                                }
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }

                if !items.isEmpty {
                    ExamCalendarShareButton(exams: items, label: "导出筛选结果到日历")
                }
                if items.isEmpty {
                    ContentUnavailableView("暂无考试记录", systemImage: "exclamationmark.circle")
                        .padding(.top, 36)
                } else {
                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 320, spacing: 12),
                        spacing: 12
                    ) {
                        ForEach(items) { exam in
                            let badge: (String, Color) = {
                                if exam.isFinished { return ("已结束", .secondary) }
                                if exam.countdownDays <= 0 { return ("今日开考", .red) }
                                if exam.countdownDays <= 3 { return ("还有 \(exam.countdownDays) 天", .red) }
                                return ("还有 \(exam.countdownDays) 天", AppTheme.brand)
                            }()
                            GlassCard(padding: 14, cornerRadius: 18) {
                                VStack(alignment: .leading, spacing: 5) {
                                    HStack(alignment: .top) {
                                        Text(exam.courseName)
                                            .font(.headline)
                                            .foregroundStyle(exam.isFinished ? .secondary : .primary)
                                        Spacer()
                                        StatusPill(text: badge.0, color: badge.1)
                                    }
                                    Label(exam.time.ifEmpty("时间待定"), systemImage: "calendar")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    Label(exam.location.ifEmpty("考场待定"), systemImage: "mappin.and.ellipse")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    Text([exam.property, exam.courseId].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption2)
                                        .foregroundStyle(.tertiary)
                                }
                            }
                        }
                    }
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 40)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("全部考试")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func statusChip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(selected ? .white : .primary)
                .padding(.horizontal, 14)
                .padding(.vertical, 7)
                .background(selected ? AppTheme.brand : Color(.secondarySystemGroupedBackground), in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

private struct RecommendConditionView: View {
    let result: RecommendStats
    var body: some View {
        VStack(alignment: .leading, spacing: 9) {
            HStack(alignment: .top, spacing: 8) {
                Text("推免成绩条件自检").font(.subheadline.weight(.semibold))
                Spacer(minLength: 0)
                StatusPill(text: result.statusLabel, color: result.status == "met" ? AppTheme.emerald : result.status == "unmet" ? .red : .secondary)
            }
            Text(result.scopeLabel).font(.caption).foregroundStyle(.secondary)
            Text(result.retakeText).font(.title2.monospacedDigit().bold())
            Text(result.policy == nil ? "已记录的必修补考/重修门数" : "补考/重修课程数（含不合格任选）").font(.caption).foregroundStyle(.secondary)
            Text((result.policy == nil ? "必修成绩" : "非任选成绩") + " · " + result.passText).font(.subheadline)
            if result.pendingCount > 0 { Text("待出分 \(result.pendingCount) 门").font(.caption).foregroundStyle(.secondary) }
            if result.unknownCount > 0 { Text("课程信息待核对 \(result.unknownCount) 门").font(.caption).foregroundStyle(.secondary) }
            if let policy=result.policy, let url=URL(string:policy.reference) {
                Text("核对第4条两项成绩条件，不含排名及其他资格条件。").font(.caption).foregroundStyle(.secondary)
                Link(destination:url) { Label("学院细则 · \(policy.date)",systemImage:"arrow.up.right.square").font(.caption.weight(.semibold)) }
            } else { Text("正式条件请查看所在学院对应年级的细则。").font(.caption).foregroundStyle(.secondary) }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.primary.opacity(0.045), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}


/// The user chooses where to send the generated calendar file in the system share sheet.
private struct ExamCalendarShareButton: View {
    let exams: [ExamItem]
    let label: String
    @State private var shareFile: ExamCalendarFile?
    @State private var failure = false

    private var records: [ExamCalendarExport.Exam] {
        exams.map { .init(courseName: $0.courseName, time: $0.time, location: $0.location, property: $0.property) }
    }

    var body: some View {
        let valid = records.compactMap(ExamCalendarExport.event).count
        VStack(alignment: .leading, spacing: 5) {
            Button {
                do {
                    let result = ExamCalendarExport.build(records)
                    guard result.exported > 0 else { return }
                    let directory = FileManager.default.temporaryDirectory.appendingPathComponent("BetterHRBUST-calendar-\(UUID().uuidString)", isDirectory: true)
                    try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
                    let url = directory.appendingPathComponent("考试日历.ics")
                    try Data(result.calendar.utf8).write(to: url, options: .atomic)
                    shareFile = ExamCalendarFile(url: url)
                } catch {
                    failure = true
                }
            } label: {
                Label("\(label) · \(valid) 场", systemImage: "calendar.badge.plus")
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.bordered)
            .disabled(valid == 0)
            if valid < exams.count {
                Text("\(exams.count - valid) 场缺少有效考试日期或时间，暂不导出")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .sheet(item: $shareFile) { file in
            ExamCalendarActivity(file: file.url)
        }
        .alert("未能导出日历文件", isPresented: $failure) {
            Button("确定", role: .cancel) {}
        }
    }
}

private struct ExamCalendarFile: Identifiable {
    let url: URL
    var id: URL { url }
}

private struct ExamCalendarActivity: UIViewControllerRepresentable {
    let file: URL
    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [file], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, _, _, _ in
            try? FileManager.default.removeItem(at: file.deletingLastPathComponent())
        }
        return controller
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
