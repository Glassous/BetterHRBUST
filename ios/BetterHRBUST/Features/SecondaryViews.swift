import SwiftUI
import UIKit
import WebKit

struct ProgramView: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        List {
            if app.curriculum.groups.isEmpty {
                ContentUnavailableView("暂无培养方案数据", systemImage: "list.bullet.rectangle", description: Text("立即同步"))
                Button("立即同步") { Task { await app.syncAll(manual: true) } }
            }
            Section {
                LabeledContent("已获得学分", value: String(format: "%.1f", app.credits.earnedTotal))
                LabeledContent("方案要求", value: String(format: "%.1f", app.credits.requiredTotal))
                ProgressView(value: Double(app.credits.completionPercent), total: 100)
            }
            ForEach(app.curriculum.groups) { group in
                Section("\(group.name) · 要求 \(String(format: "%g", group.requiredCredits)) 学分") {
                    if GpaCalculator.isProfessionalElectiveGroup(group) {
                        Text("专业选修课显示为 \(group.courses.count) 门候选中选 4 门")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                    ForEach(group.courses) { course in
                        LabeledContent(course.name, value: "\(course.credit) 学分")
                    }
                }
            }
        }
        .navigationTitle("培养方案")
    }
}

struct ClassroomsView: View {
    @EnvironmentObject var app: AppState
    @State private var area = "1"
    @State private var building = "x5"
    @State private var week = "17"
    @State private var day = "1"
    var body: some View {
        List {
            Picker("校区", selection: $area) {
                ForEach(app.classroomOptions.areas) { Text($0.label).tag($0.value) }
            }
            Picker("教学楼", selection: $building) {
                ForEach(app.classroomOptions.buildings) { Text($0.label).tag($0.value) }
            }
            Button("查询") {
                Task { await app.queryClassrooms(area: area, building: building, week: week, day: day) }
            }
            if app.classroomRooms.isEmpty { Text("尚未查询") }
            Section("空闲时段") {
                ForEach(AcademicParsers.freeSlots(rooms: app.classroomRooms, day: Int(day) ?? 1)) { slot in
                    Text("\(slot.room) 第\(slot.start)节起连续 \(slot.span) 节")
                }
            }
            Section("教室占用矩阵") {
                ForEach(app.classroomRooms) { room in
                    VStack(alignment: .leading) {
                        Text(room.name)
                        Text(room.occupancy.isEmpty ? "全天空闲" : "占用 \(room.occupancy.count) 个节次")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .navigationTitle("自习空教室")
        .task { await app.queryClassrooms(area: area, building: building, week: week, day: day) }
    }
}

struct CoursesView: View {
    @EnvironmentObject var app: AppState
    @State private var filter = "全部"
    var items: [CurrentCourseItem] {
        app.courses.filter { course in
            switch filter {
            case "必修课": return course.property.contains("必修")
            case "选修课": return course.property.contains("选")
            default: return true
            }
        }
    }
    var body: some View {
        List {
            Picker("筛选", selection: $filter) {
                Text("全部").tag("全部")
                Text("本学期在修").tag("本学期在修")
                Text("必修课").tag("必修课")
                Text("选修课").tag("选修课")
            }
            if items.isEmpty { Text("未找到匹配的课程") }
            ForEach(items) { course in
                VStack(alignment: .leading) {
                    Text(course.courseName).font(.headline)
                    Text("\(course.teacher) · \(String(format: "%g", course.credit)) 学分 · \(course.property)").font(.caption).foregroundStyle(.secondary)
                    Text(course.timeAndPlace).font(.caption)
                }
            }
        }
        .navigationTitle("我的课程名录")
    }
}

struct CourseLibraryView: View {
    @EnvironmentObject var app: AppState
    @State private var query = ""
    var body: some View {
        List {
            TextField("搜索课程", text: $query)
            Button("检索") { Task { await app.searchCourses(keyword: query) } }
            Button("全校开课查询") {
                app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "manager/querycourse/index.jsdo", title: "全校开课查询")
            }
            ForEach(app.courseLibrary) { item in
                VStack(alignment: .leading) {
                    Text(item.courseName)
                    Text("\(item.courseId) · \(item.teacher) · \(item.college)").font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("课程库检索")
        .task { await app.searchCourses(keyword: "") }
    }
}

struct ProfileView: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        List {
            LabeledContent("学号", value: app.profile.studentNumber)
            LabeledContent("姓名", value: app.profile.realName)
            LabeledContent("院系", value: app.profile.college)
            LabeledContent("专业", value: app.profile.major)
            LabeledContent("班级", value: app.profile.className)
            LabeledContent("年级", value: app.profile.grade)
            LabeledContent("状态", value: app.profile.status)
            LabeledContent("电话", value: app.profile.phone)
            LabeledContent("邮箱", value: app.profile.email)
            if !app.profile.changes.isEmpty {
                Section("学籍异动") {
                    ForEach(app.profile.changes) { change in
                        VStack(alignment: .leading) {
                            Text(change.type)
                            Text("\(change.date) \(change.reason)").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("学籍档案")
    }
}

struct EvaluationView: View {
    @EnvironmentObject var app: AppState
    @State private var confirm = false
    var body: some View {
        List {
            Button("刷新列表") { Task { await app.loadEvaluations() } }
            ForEach(app.evaluations) { task in
                HStack {
                    VStack(alignment: .leading) {
                        Text(task.courseName)
                        Text("\(task.teacher) · \(task.status)").font(.caption).foregroundStyle(.secondary)
                    }
                    Spacer()
                    if task.completed { Image(systemName: "checkmark.circle.fill").foregroundStyle(.green) }
                }
            }
            Button("一键评教") { confirm = true }
        }
        .navigationTitle("教学评价助手")
        .task { await app.loadEvaluations() }
        .alert("确认批量教学评价", isPresented: $confirm) {
            Button("确认使用以上配置提交") {
                if app.isDemoMode { app.submitDemoEvaluations() }
            }
            Button("取消", role: .cancel) {}
        } message: {
            Text("演示模式仅更新本地状态，不会向学校提交。")
        }
    }
}

struct ResourcesView: View {
    @EnvironmentObject var app: AppState
    @State private var query = ""
    @State private var category = "全部"
    var items: [ResourceItem] {
        (app.resources?.items ?? []).filter { item in
            (category == "全部" || item.category == category) && (query.isEmpty || item.title.contains(query))
        }
    }
    var body: some View {
        List {
            TextField("搜索标题：学生证、缓考、四六级…", text: $query)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    chip("全部")
                    ForEach(app.resources?.categories ?? []) { cat in chip(cat.name) }
                }
            }
            if app.resources == nil { Text("资料索引读取失败") }
            ForEach(items) { item in
                Button(item.title) {
                    app.webTarget = WebContainerTarget(url: item.href, title: item.title)
                }
            }
            Button("打开教务处资料下载原站") {
                app.webTarget = WebContainerTarget(url: app.resources?.source ?? "http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=344", title: "资料下载")
            }
        }
        .navigationTitle("资料查找")
    }

    private func chip(_ name: String) -> some View {
        Button(name) { category = name }
            .buttonStyle(.bordered)
            .tint(category == name ? AppTheme.brand : .secondary)
    }
}

struct PortalNewsView: View {
    @EnvironmentObject var app: AppState
    @State private var article: PortalArticle?
    var body: some View {
        List {
            Section("教务公告") {
                ForEach(app.portalNews.filter { $0.column.contains("公告") || $0.column.contains("新闻") }.prefix(5)) { item in
                    Button(item.title) { article = MockData.article(for: item) }
                }
                Button("查看全部") { app.pushSecondary(.portalAllNotices) }
            }
            Section("教学新闻") {
                ForEach(app.portalNews) { item in
                    Button(item.title) { article = app.isDemoMode ? MockData.article(for: item) : MockData.article(for: item) }
                }
                Button("查看全部") { app.pushSecondary(.portalAllNews) }
            }
            Button("教务资料") { app.openSecondary(.portalFiles) }
        }
        .navigationTitle("教务动态")
        .task { await app.loadPortal() }
        .sheet(item: Binding(get: { article.map { ArticleBox(article: $0) } }, set: { article = $0?.article })) { box in
            ArticleSheet(article: box.article)
        }
    }
}

struct PortalFilesView: View {
    @EnvironmentObject var app: AppState
    @State private var article: PortalArticle?
    var body: some View {
        List {
            Text("资料下载、常用资料与办事依据").font(.caption).foregroundStyle(.secondary)
            ForEach(app.portalFiles) { item in
                Button(item.title) { article = MockData.article(for: item) }
            }
            Button("教务动态") { app.openSecondary(.portalNews) }
        }
        .navigationTitle("教务资料")
        .sheet(item: Binding(get: { article.map { ArticleBox(article: $0) } }, set: { article = $0?.article })) { box in
            ArticleSheet(article: box.article)
        }
    }
}

struct PortalAllArticlesView: View {
    let title: String
    let items: [PortalListItem]
    var body: some View {
        List(items) { item in
            VStack(alignment: .leading) {
                Text(item.title)
                Text(item.date).font(.caption).foregroundStyle(.secondary)
            }
        }
        .navigationTitle(title)
    }
}

struct ArticleBox: Identifiable {
    var id: String { article.title }
    var article: PortalArticle
}

struct ArticleSheet: View {
    let article: PortalArticle
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text(article.title).font(.title2.bold())
                    Text(article.date).foregroundStyle(.secondary)
                    Text(article.body)
                    ForEach(article.attachments) { file in
                        Text(file.name).foregroundStyle(AppTheme.brand)
                    }
                }
                .padding()
            }
            .navigationTitle("正文")
        }
    }
}

struct CampusServicesView: View {
    @EnvironmentObject var app: AppState
    private let services = [
        ("哈尔滨理工大学官网", "https://www.hrbust.edu.cn/", "学校门户"),
        ("网上办事大厅", "https://ehall.hrbust.edu.cn/", "办事服务"),
        ("教师个人主页", "https://faculty.hrbust.edu.cn/", "师资信息"),
        ("图书馆", "https://lib.hrbust.edu.cn/", "馆藏与借阅")
    ]
    var body: some View {
        List {
            Text("校内网页服务").font(.caption).foregroundStyle(.secondary)
            ForEach(services, id: \.0) { item in
                Button {
                    app.webTarget = WebContainerTarget(url: item.1, title: item.0)
                } label: {
                    VStack(alignment: .leading) {
                        Text(item.0)
                        Text(item.2).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .navigationTitle("校园服务")
    }
}

struct NativeEntriesView: View {
    @EnvironmentObject var app: AppState
    private let entries = [
        ("选课", "manager/electcourse/elective.do"),
        ("等级考试报名", "student/skilltest/index.jsdo"),
        ("重修报名", "student/retake/index.jsdo"),
        ("修改密码", "sysmgr/user_password.jsdo")
    ]
    var body: some View {
        List {
            Text("选课 / 等级考试报名 / 重修报名 / 改密将在内置浏览器中打开教务原站。")
                .font(.caption).foregroundStyle(.secondary)
            ForEach(entries, id: \.0) { item in
                Button(item.0) {
                    app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + item.1, title: item.0)
                }
            }
        }
        .navigationTitle("教务原生功能")
    }
}

struct TeachingProcessView: View {
    @EnvironmentObject var app: AppState
    var semester: ProcessSemester? { app.teachingProcess?.semesters.first }
    var classes: [ProcessClass] {
        semester?.campuses.flatMap(\.classes) ?? []
    }
    var resolvedClass: ProcessClass? {
        if let exact = classes.first(where: { $0.name == app.selectedProcessClass }) { return exact }
        let hint = app.profile.className
        if let fuzzy = classes.first(where: { hint.hasPrefix($0.name.prefix(3)) || $0.name.contains("软件24") }) {
            return fuzzy
        }
        return classes.first
    }
    var body: some View {
        List {
            if let file = app.teachingProcess {
                Text("原站更新日期 \(file.sourceUpdatedAt)").font(.caption).foregroundStyle(.secondary)
            }
            Picker("我的班级", selection: $app.selectedProcessClass) {
                ForEach(classes) { item in
                    Text(item.name).tag(item.name)
                }
            }
            if let semester, let klass = resolvedClass {
                let cells = TeachingProcessDecoder.decodePattern(app.teachingProcess?.patterns[safe: klass.patternIndex] ?? "")
                Section(semester.label) {
                    Text("班级 \(klass.name)")
                    if let current = semester.weeks.first(where: { $0.w == app.currentWeek }),
                       cells.indices.contains(app.currentWeek - 1) {
                        LabeledContent("本周安排", value: TeachingProcessDecoder.label(for: cells[app.currentWeek - 1]))
                        Text("第 \(current.w) 周 \(current.mon) ~ \(current.sun)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    ForEach(semester.weeks, id: \.w) { week in
                        let cell = cells.indices.contains(week.w - 1) ? cells[week.w - 1] : ""
                        VStack(alignment: .leading, spacing: 2) {
                            Text("第 \(week.w) 周 · \(TeachingProcessDecoder.label(for: cell))")
                            Text("\(week.mon) ~ \(week.sun)")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("教学进程")
        .onAppear {
            if let klass = resolvedClass, app.selectedProcessClass != klass.name {
                app.selectedProcessClass = klass.name
            }
        }
    }
}

struct NekoHubView: View {
    var body: some View {
        WebContainerView(url: "https://hrbustnekohub.vodyanitsa.top", title: "NekoHub", restrictCampusHosts: false)
            .navigationTitle("NekoHub")
            .safeAreaInset(edge: .bottom) {
                Text("可浏览学习资料，按需在站内登录并验证学生身份")
                    .font(.caption)
                    .padding(8)
            }
    }
}

struct FeedbackView: View {
    @EnvironmentObject var app: AppState
    @State private var content = ""
    @State private var contact = ""
    @State private var message = ""
    var body: some View {
        Form {
            if !app.isLoggedIn {
                Text("请先登录后再提交反馈")
            }
            TextEditor(text: $content).frame(minHeight: 140)
            TextField("联系方式（可选）", text: $contact)
            Button("提交") {
                Task { await submit() }
            }
            if !message.isEmpty { Text(message) }
        }
        .navigationTitle("意见反馈")
    }

    private func submit() async {
        if content.count < 5 || content.count > 2000 {
            message = "反馈内容需在 5 - 2000 字之间"
            return
        }
        if app.isDemoMode {
            message = "反馈已提交，感谢你的反馈（演示模式未发送到服务器）"
            return
        }
        var req = URLRequest(url: URL(string: "https://bthadmin.vodyanitsa.top/api/feedback")!)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: [
            "content": content, "contact": contact, "signature": app.realName, "anonymous": false
        ])
        do {
            _ = try await URLSession.shared.data(for: req)
            message = "反馈已提交，感谢你的反馈"
        } catch {
            message = error.localizedDescription
        }
    }
}

struct LicensesView: View {
    var body: some View {
        List {
            Section("BetterHRBUST") {
                Text("MIT License · 查看第三方开源组件与协议")
                Link("查看仓库", destination: URL(string: "https://github.com/Glassous/BetterHRBUST")!)
            }
            Section("第三方") {
                Text("SwiftSoup 2.15.1 · MIT")
            }
            Section("Contributors 贡献者") {
                Text("贡献者列表来自 GitHub 仓库公开信息。")
            }
        }
        .navigationTitle("开源清单与许可声明")
    }
}

struct AIAssistantView: View {
    @EnvironmentObject var app: AppState
    @State private var input = ""
    var body: some View {
        VStack {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 10) {
                    ForEach(app.aiMessages) { msg in
                        Text(msg.text)
                            .padding(10)
                            .background(msg.role == "user" ? AppTheme.brand.opacity(0.15) : Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .frame(maxWidth: .infinity, alignment: msg.role == "user" ? .trailing : .leading)
                    }
                }
                .padding()
            }
            HStack {
                TextField("询问课表、成绩或调课需求", text: $input)
                Button("发送") { send() }
            }
            .padding()
        }
        .navigationTitle("AI 教务助手")
        .onAppear {
            if app.aiMessages.isEmpty {
                app.aiMessages = [AIMessage(role: "assistant", text: "你好，我可以根据当前缓存的课表、成绩和考试回答问题。演示模式下使用本地样例数据。")]
            }
        }
    }

    private func send() {
        let text = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        app.aiMessages.append(AIMessage(role: "user", text: text))
        input = ""
        let reply: String
        if text.contains("成绩") || text.contains("GPA") {
            reply = "当前演示 GPA 为 \(String(format: "%.2f", app.stats.gpa))，已获必修学分 \(app.stats.earnedCredits)。"
        } else if text.contains("考试") {
            reply = app.upcomingExams.first.map { "最近考试是 \($0.courseName)，时间 \($0.time)。" } ?? "目前没有待考安排。"
        } else if text.contains("课") {
            reply = "本周课表已加载 \(app.effectiveCells(week: app.selectedWeek).count) 个教学单元。可在课表页查看周 / 日 / 课视图。"
        } else {
            reply = "已收到。演示模式不会调用外部模型；配置 DeepSeek API Key 后可走真实对话接口。"
        }
        app.aiMessages.append(AIMessage(role: "assistant", text: reply))
    }
}

struct GuideOverlay: View {
    @EnvironmentObject var app: AppState
    private let pages: [(String, String, AppTab)] = [
        ("查看你的课表", "在课表页切换周 / 日 / 课视图，并选择教学周。", .timetable),
        ("查询学期成绩", "学业页可查看 GPA、学位算法与成绩明细。", .academic),
        ("查看考试安排", "学业页可切换到考试日程。", .academic),
        ("教学评价", "在「我的」打开教学评价助手。", .mine),
        ("探索 NekoHub", "概览页可进入校园社区。", .dashboard),
        ("配置 AI 助手", "底栏可打开 AI 教务助手。", .dashboard),
        ("数据与隐私", "演示数据仅保存在本机，正式登录后的密码存放在 Keychain。", .mine)
    ]

    var body: some View {
        VStack {
            Spacer()
            VStack(alignment: .leading, spacing: 12) {
                Text(pages[min(app.guideStep, pages.count - 1)].0).font(.title3.bold())
                Text(pages[min(app.guideStep, pages.count - 1)].1)
                HStack {
                    Button("上一步") { app.guideStep = max(0, app.guideStep - 1) }
                    Spacer()
                    Button(app.guideStep >= pages.count - 1 ? "结束导览" : "下一步") {
                        if app.guideStep >= pages.count - 1 {
                            app.showGuide = false
                            PreferenceStore.set(true, key: "guide_done")
                        } else {
                            app.guideStep += 1
                            app.selectedTab = pages[app.guideStep].2
                        }
                    }
                    .buttonStyle(.borderedProminent)
                }
            }
            .padding()
            .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .padding()
        }
        .background(Color.black.opacity(0.25).ignoresSafeArea())
        .onAppear { app.selectedTab = pages[min(app.guideStep, pages.count - 1)].2 }
    }
}

struct WebContainerView: View {
    let url: String
    let title: String
    var restrictCampusHosts: Bool
    var body: some View {
        WebViewRepresentable(urlString: url, restrictCampusHosts: restrictCampusHosts)
            .navigationTitle(title)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    if let link = URL(string: url) {
                        Link("用默认浏览器打开", destination: link)
                    }
                }
            }
    }
}

struct WebViewRepresentable: UIViewRepresentable {
    let urlString: String
    var restrictCampusHosts: Bool

    func makeCoordinator() -> Coordinator { Coordinator(restrictCampusHosts: restrictCampusHosts) }

    func makeUIView(context: Context) -> WKWebView {
        let view = WKWebView()
        view.navigationDelegate = context.coordinator
        if let url = URL(string: urlString) {
            view.load(URLRequest(url: url))
        }
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        let restrictCampusHosts: Bool
        init(restrictCampusHosts: Bool) { self.restrictCampusHosts = restrictCampusHosts }
        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard restrictCampusHosts, let host = navigationAction.request.url?.host else {
                decisionHandler(.allow)
                return
            }
            if ATrustClient.isAllowedInAppHost(host) {
                decisionHandler(.allow)
            } else {
                decisionHandler(.cancel)
            }
        }
    }
}

extension Array {
    subscript(safe index: Int) -> Element? {
        indices.contains(index) ? self[index] : nil
    }
}
