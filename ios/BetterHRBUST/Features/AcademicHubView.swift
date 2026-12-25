import SwiftUI

struct AcademicHubView: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        VStack {
            Picker("学业", selection: $app.academicSegment) {
                Text("成绩单").tag(0)
                Text("考试日程").tag(1)
            }
            .pickerStyle(.segmented)
            .padding()
            if app.academicSegment == 0 { ScoresView() } else { ExamsView() }
        }
        .navigationTitle("学业")
        .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: 96) }
        .onAppear {
            if !app.upcomingExams.isEmpty { app.academicSegment = 1 }
        }
        .refreshable { await app.syncAll(manual: true) }
    }
}

struct ScoresView: View {
    @EnvironmentObject var app: AppState
    @State private var query = ""
    @State private var semester = "全部学期"
    @State private var selected: ScoreItem?
    @State private var showAlgo = false

    var filtered: [ScoreItem] {
        app.scores.filter { item in
            let matchQuery = query.isEmpty || item.courseName.contains(query) || item.courseId.contains(query)
            let label = GpaCalculator.semesterLabel(year: item.year, term: item.term)
            let matchSem = semester == "全部学期" || label == semester
            return matchQuery && matchSem
        }
    }

    var semesters: [String] {
        ["全部学期"] + Array(Set(app.scores.map { GpaCalculator.semesterLabel(year: $0.year, term: $0.term) })).sorted()
    }

    var body: some View {
        List {
            Section("学业概览") {
                LabeledContent("GPA", value: String(format: "%.2f", app.stats.gpa))
                LabeledContent("均分", value: String(format: "%.1f", app.stats.weightedAvg))
                LabeledContent("学分", value: String(format: "%.1f", app.stats.earnedCredits))
                LabeledContent("挂科", value: "\(app.stats.failedCount) 门")
                Button("特色算法详情") { showAlgo = true }
            }
            Section {
                TextField("搜索课程名或课号...", text: $query)
                Picker("学期", selection: $semester) {
                    ForEach(semesters, id: \.self) { Text($0) }
                }
            }
            Section("成绩明细") {
                if filtered.isEmpty { Text("未找到成绩记录") }
                ForEach(filtered) { item in
                    Button {
                        selected = item
                    } label: {
                        HStack {
                            VStack(alignment: .leading) {
                                Text(item.courseName)
                                Text("\(item.year) \(item.term) · \(item.property)").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Text(item.score).foregroundStyle(item.passed ? Color.primary : Color.red)
                        }
                    }
                }
            }
            Color.clear.frame(height: 88).listRowBackground(Color.clear)
        }
        .sheet(isPresented: $showAlgo) { AlgorithmSheet() }
        .sheet(item: $selected) { item in
            NavigationStack {
                List {
                    LabeledContent("课程号", value: item.courseId)
                    LabeledContent("成绩", value: item.score)
                    LabeledContent("学分", value: String(item.credit))
                    LabeledContent("属性", value: item.property)
                    LabeledContent("考试性质", value: item.examType)
                    LabeledContent("课组", value: item.courseGroup)
                }
                .navigationTitle(item.courseName)
            }
        }
    }
}

struct AlgorithmSheet: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        NavigationStack {
            List {
                Section("① 学位证算法") {
                    LabeledContent("学位绩点", value: String(format: "%.2f", app.stats.degree.gpa))
                    LabeledContent("门槛", value: "≥ 1.5")
                    Text(app.stats.degree.qualified ? "达到学位绩点门槛" : "未达到学位绩点门槛")
                    Text(GpaCalculator.statsScopeNote).font(.caption).foregroundStyle(.secondary)
                }
                Section("② 推免资格自检") {
                    Text(app.stats.recommend.allPassed ? "必修课全部合格" : "存在未合格必修课")
                    Text("补考重修累计 \(app.stats.recommend.retakeCount) 门，上限 \(app.stats.recommend.retakeLimit) 门")
                    Text(app.stats.recommend.qualified ? "当前口径下符合推免自检" : "当前口径下未满足推免自检")
                }
                Section("③ 学业风险预警") {
                    Text(app.stats.risk.label)
                    Text(app.stats.risk.description)
                    Text("阈值以学校教务处口径为准").font(.caption).foregroundStyle(.secondary)
                }
            }
            .navigationTitle("特色算法详情")
        }
    }
}

struct ExamsView: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        List {
            if app.upcomingExams.isEmpty {
                Text(app.finishedExams.isEmpty ? "目前没有待考安排" : "本期考试已结束，可在下方查看历史考试。")
            }
            ForEach(app.upcomingExams) { exam in
                examRow(exam)
            }
            if !app.finishedExams.isEmpty {
                Section("已结束") {
                    ForEach(app.finishedExams) { examRow($0) }
                }
            }
            Button("全部考试 (\(app.exams.count) 门)") { app.openSecondary(.examHistory) }
            Color.clear.frame(height: 88).listRowBackground(Color.clear)
        }
    }

    private func examRow(_ exam: ExamItem) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(exam.courseName).font(.headline)
            Text(exam.time).font(.caption)
            Text(exam.location).font(.caption).foregroundStyle(.secondary)
            if exam.isUpcoming { Text("\(max(exam.countdownDays, 0)) 天后").font(.caption.weight(.semibold)).foregroundStyle(AppTheme.brand) }
        }
    }
}

struct ExamHistoryView: View {
    @EnvironmentObject var app: AppState
    @State private var filter = 0
    @State private var query = ""
    var items: [ExamItem] {
        app.exams.filter { exam in
            let match = query.isEmpty || exam.courseName.contains(query)
            switch filter {
            case 1: return match && exam.isUpcoming
            case 2: return match && exam.isFinished
            default: return match
            }
        }
    }
    var body: some View {
        List {
            Picker("筛选", selection: $filter) {
                Text("全部").tag(0)
                Text("未开考").tag(1)
                Text("已结束").tag(2)
            }
            .pickerStyle(.segmented)
            TextField("搜索课程", text: $query)
            if items.isEmpty { Text("暂无考试记录") }
            ForEach(items) { exam in
                VStack(alignment: .leading) {
                    Text(exam.courseName)
                    Text("\(exam.time) · \(exam.location)").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("全部考试")
    }
}
