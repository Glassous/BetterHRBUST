import SwiftUI

struct ElectiveView: View {
    @EnvironmentObject var app: AppState

    @State private var loading = false
    @State private var overview: ElectiveOverview?
    @State private var dataset: ElectiveDataset?
    @State private var capMap: [String: ElectiveCapacity] = [:]
    @State private var selectedTab = 0
    @State private var query = ""
    @State private var groupFilter = "全部"
    @State private var openOnly = false
    @State private var banner = ""
    @State private var error = ""

    @State private var staged: [ElectiveCourse] = []
    @State private var showSubmitSheet = false
    @State private var captchaImage: UIImage?
    @State private var captchaInput = ""
    @State private var submitting = false
    @State private var pendingDrop: ElectiveFinishedCourse?

    private var service: ElectiveService { ElectiveService(client: app.http) }

    private var candidates: [ElectiveCourse] {
        guard let ov = overview, let ds = dataset, ov.meta.state == .open else { return [] }
        let tab = ov.meta.openTabs.first
        return ElectiveService.filterCourses(
            dataset: ds,
            meta: ov.meta,
            prop: tab?.prop ?? 2,
            sgid: tab?.sgid ?? "",
            selectedCids: ov.selectedCids
        )
    }

    private var filtered: [ElectiveCourse] {
        let kw = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return candidates.filter { c in
            if groupFilter != "全部" && ElectiveService.groupLetter(of: c.scheduleGroup) != groupFilter { return false }
            if openOnly {
                guard let cap = capMap[c.epid], cap.remainCapability > 0 else { return false }
            }
            if !kw.isEmpty {
                let hay = "\(c.courseName) \(c.pcourseId) \(c.teacherNames) \(c.teachers.joined(separator: " "))".lowercased()
                if !hay.contains(kw) { return false }
            }
            return true
        }
    }

    var body: some View {
        List {
            Section {
                if let meta = overview?.meta {
                    switch meta.state {
                    case .timeout:
                        VStack(alignment: .leading, spacing: 4) {
                            Text("选课通道暂不可用（超时或并发上限）").font(.headline).foregroundStyle(.red)
                            Text(meta.message.isEmpty ? "选课超时或者达到最大在线人数！" : meta.message)
                                .font(.subheadline)
                            Text("请点击右上角刷新重试（将经模块入口重新初始化）。")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    case .closed:
                        VStack(alignment: .leading, spacing: 4) {
                            Text("当前选课未开放").font(.headline)
                            Text(meta.message.isEmpty ? "现在不能选课！" : meta.message)
                                .font(.subheadline)
                                .foregroundStyle(.orange)
                            Text("窗口关闭期间可打开教务原站或稍后刷新重试。")
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    case .open:
                        VStack(alignment: .leading, spacing: 4) {
                            Label("选课开放中", systemImage: "checkmark.circle.fill")
                                .font(.headline)
                                .foregroundStyle(AppTheme.emerald)
                            if let msg = overview?.messages, !msg.startTime.isEmpty {
                                Text("\(msg.startTime) ~ \(msg.endTime)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            if let memo = overview?.messages.ruleMemo, !memo.isEmpty {
                                Text(memo).font(.caption).foregroundStyle(AppTheme.brand)
                            }
                        }
                    case .sessionExpired:
                        Text(meta.message.isEmpty ? "教务会话已失效，请重新登录" : meta.message)
                            .foregroundStyle(.red)
                    }
                } else {
                    Text(loading ? "正在检测选课窗口..." : "点击右上角刷新选课状态")
                        .foregroundStyle(.secondary)
                }
                if !banner.isEmpty {
                    Text(banner).font(.caption).foregroundStyle(AppTheme.brand)
                }
                if !error.isEmpty {
                    Text(error).font(.caption).foregroundStyle(.red)
                }
            }

            Section {
                Picker("视图", selection: $selectedTab) {
                    Text("待选").tag(0)
                    Text("已选").tag(1)
                    Text("课组").tag(2)
                }
                .pickerStyle(.segmented)
            }

            if selectedTab == 0 {
                Section("筛选") {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(["全部", "A", "B", "C", "D", "E"], id: \.self) { g in
                                Button(g == "全部" ? "全部" : "\(g)类") {
                                    groupFilter = g
                                }
                                .buttonStyle(.bordered)
                                .tint(groupFilter == g ? AppTheme.brand : .gray)
                                .controlSize(.small)
                            }
                        }
                    }
                    Toggle("仅看有余量", isOn: $openOnly)
                }

                Section("候选课程（\(filtered.count) / \(candidates.count)）") {
                    if filtered.isEmpty {
                        Text(overview?.meta.state == .open ? "无匹配课程" : "当前不在选课时间内")
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(filtered) { course in
                            HStack(alignment: .top, spacing: 10) {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(course.courseName).font(.subheadline.weight(.semibold))
                                    Text("\(course.pcourseId) · \(course.credit, specifier: "%.1f")学分 · \(course.teachers.isEmpty ? course.teacherNames : course.teachers.joined(separator: "、"))")
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    if !course.arrangements.isEmpty {
                                        Text(course.arrangements.map { [$0.hourDist, $0.weeks, $0.sectionName, $0.roomName].filter { !$0.isEmpty }.joined(separator: " ") }.joined(separator: " / "))
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                Spacer()
                                VStack(alignment: .trailing, spacing: 6) {
                                    if let cap = capMap[course.epid] {
                                        Text("余 \(cap.remainCapability)/\(cap.courseCapability)")
                                            .font(.caption.monospacedDigit())
                                            .foregroundStyle(cap.remainCapability > 0 ? AppTheme.emerald : .secondary)
                                    } else {
                                        Text("未排课").font(.caption2).foregroundStyle(.secondary)
                                    }
                                    let isStaged = staged.contains { $0.epid == course.epid }
                                    Button(isStaged ? "已暂存" : "暂存") {
                                        toggleStage(course)
                                    }
                                    .buttonStyle(.bordered)
                                    .controlSize(.mini)
                                    .disabled(!(overview?.meta.canAdd ?? false) || course.alreadyTaken)
                                }
                            }
                        }
                    }
                }
            } else if selectedTab == 1 {
                Section("已选课程") {
                    let list = overview?.finished ?? []
                    if list.isEmpty {
                        Text("暂无已选课程记录").foregroundStyle(.secondary)
                    } else {
                        ForEach(list) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.courseName).font(.subheadline.weight(.medium))
                                    Text("\(item.pcourseId) · \(item.courseProp) · \(item.credit)学分")
                                        .font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if item.canDrop {
                                    Button("退课", role: .destructive) { pendingDrop = item }
                                        .buttonStyle(.bordered).controlSize(.mini)
                                } else {
                                    Text(item.dropLockReason).font(.caption2).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            } else {
                Section("通识任选修读统计") {
                    let stats = overview?.courseStats ?? []
                    if stats.isEmpty {
                        Text("暂无课组统计数据").foregroundStyle(.secondary)
                    } else {
                        ForEach(stats) { s in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.groupName).font(.subheadline)
                                Text("已过 \(s.passedCredit, specifier: "%.1f") 学分 / \(s.passedAmount) 门 · 要求 \(s.reqCredit, specifier: "%.1f") 学分 / \(s.reqAmount) 门")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $query, prompt: "搜索课程名/课程号/教师")
        .navigationTitle("选课中心")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    let url = overview?.meta.entryUrl ?? (app.resolvedBaseUrl() + "manager/electcourse/elective.do")
                    Task {
                        await service.ensureModuleSession()
                        app.webTarget = WebContainerTarget(url: url, title: "教务选课原站")
                    }
                } label: { Image(systemName: "safari") }
                Button {
                    Task { await loadAll() }
                } label: {
                    if loading { ProgressView().controlSize(.small) } else { Image(systemName: "arrow.clockwise") }
                }
            }
        }
        .safeAreaInset(edge: .bottom) {
            if !staged.isEmpty {
                HStack {
                    Text("已暂存 \(staged.count)/\(overview?.meta.batchMaxNum ?? 1) 门")
                        .font(.subheadline.weight(.medium))
                    Spacer()
                    Button("核对提交") {
                        captchaInput = ""
                        showSubmitSheet = true
                        if overview?.meta.captchaRequired == true {
                            Task { await loadCaptcha() }
                        }
                    }
                    .buttonStyle(.borderedProminent)
                }
                .padding()
                .background(.ultraThinMaterial)
            }
        }
        .sheet(isPresented: $showSubmitSheet) {
            NavigationStack {
                Form {
                    Section("待提交课程") {
                        ForEach(staged) { c in
                            Text("\(c.courseName)（\(c.credit, specifier: "%.1f") 学分）")
                        }
                    }
                    if overview?.meta.captchaRequired == true {
                        Section("验证码") {
                            HStack {
                                if let img = captchaImage {
                                    Image(uiImage: img)
                                        .resizable().scaledToFit().frame(height: 36)
                                }
                                Spacer()
                                Button("换一张") { Task { await loadCaptcha() } }
                            }
                            TextField("输入图中验证码", text: $captchaInput)
                        }
                    }
                }
                .navigationTitle("确认提交选课")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("取消") { showSubmitSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("单次提交") {
                            Task { await submitAdd() }
                        }
                        .disabled(submitting)
                    }
                }
            }
        }
        .alert("确认退课", isPresented: Binding(get: { pendingDrop != nil }, set: { if !$0 { pendingDrop = nil } })) {
            Button("确认退课", role: .destructive) {
                if let item = pendingDrop {
                    pendingDrop = nil
                    Task { await submitDrop(item) }
                }
            }
            Button("取消", role: .cancel) { pendingDrop = nil }
        } message: {
            Text("确定退选「\(pendingDrop?.courseName ?? "")」吗？该操作将修改教务数据。")
        }
        .task { await loadAll() }
    }

    private func toggleStage(_ course: ElectiveCourse) {
        if let idx = staged.firstIndex(where: { $0.epid == course.epid }) {
            staged.remove(at: idx)
            return
        }
        let maxN = overview?.meta.batchMaxNum ?? 1
        if staged.count >= maxN {
            error = "超过单次批量上限（最多 \(maxN) 门）"
            return
        }
        staged.append(course)
    }

    private func loadAll() async {
        loading = true
        error = ""
        defer { loading = false }
        do {
            let ov = try await service.loadOverview()
            overview = ov
            if ov.meta.state == .open {
                let ds = await service.loadDataset(meta: ov.meta)
                dataset = ds
                let tab = ov.meta.openTabs.first
                let list = ElectiveService.filterCourses(dataset: ds, meta: ov.meta, prop: tab?.prop ?? 2, sgid: tab?.sgid ?? "", selectedCids: ov.selectedCids)
                capMap = try await service.refreshCapacities(epids: list.map(\.epid))
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func loadCaptcha() async {
        do {
            let data = try await service.fetchCaptcha()
            captchaImage = UIImage(data: data)
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func submitAdd() async {
        submitting = true
        defer { submitting = false }
        do {
            let (status, msg) = try await service.submitAdd(
                epids: staged.map(\.epid),
                captchaCode: captchaInput,
                needCaptcha: overview?.meta.captchaRequired ?? true
            )
            banner = msg.isEmpty ? (status == 0 ? "提交成功" : "提交失败") : msg
            showSubmitSheet = false
            if status == 0 {
                staged.removeAll()
                await loadAll()
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func submitDrop(_ item: ElectiveFinishedCourse) async {
        do {
            let (status, msg) = try await service.submitDrop(epid: item.epid, rollId: item.scoreId)
            banner = msg.isEmpty ? (status == 0 ? "退课成功" : "退课失败") : msg
            if status == 0 { await loadAll() }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
