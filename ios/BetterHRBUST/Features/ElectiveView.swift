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
                            Text(L10n.t("选课通道暂不可用（超时或并发上限）", "Registration temporarily unavailable (timeout or capacity limit)")).font(.headline).foregroundStyle(.red)
                            Text(meta.message.isEmpty ? L10n.t("选课超时或者达到最大在线人数！", "Registration timed out or reached max online users!") : meta.message)
                                .font(.subheadline)
                            Text(L10n.t("请点击右上角刷新重试（将经模块入口重新初始化）。", "Tap refresh in the top-right corner to re-initialize."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    case .closed:
                        VStack(alignment: .leading, spacing: 4) {
                            Text(L10n.t("当前选课未开放", "Registration Closed")).font(.headline)
                            Text(meta.message.isEmpty ? L10n.t("现在不能选课！", "Course registration is not open right now.") : meta.message)
                                .font(.subheadline)
                                .foregroundStyle(.orange)
                            Text(L10n.t("窗口关闭期间可打开教务原站或稍后刷新重试。", "You can open the Academic Portal directly or refresh later."))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    case .open:
                        VStack(alignment: .leading, spacing: 4) {
                            Label(L10n.t("选课开放中", "Registration Open"), systemImage: "checkmark.circle.fill")
                                .font(.headline)
                                .foregroundStyle(AppTheme.emerald)
                            if let msg = overview?.messages, !msg.startTime.isEmpty {
                                Text("\(msg.startTime) ~ \(msg.endTime)")
                                    .font(.caption)
                                    .foregroundStyle(.secondary)
                            }
                            if let memo = overview?.messages.ruleMemo, !memo.isEmpty {
                                Text(memo).font(.caption).foregroundStyle(.primary)
                            }
                        }
                    case .sessionExpired:
                        Text(meta.message.isEmpty ? L10n.t("教务会话已失效，请重新登录", "Academic Portal session expired. Please sign in again.") : meta.message)
                            .foregroundStyle(.red)
                    }
                } else {
                    Text(loading ? L10n.t("正在检测选课窗口...", "Checking registration window...") : L10n.t("点击右上角刷新选课状态", "Tap refresh to check registration status"))
                        .foregroundStyle(.secondary)
                }
                if !banner.isEmpty {
                    Text(banner).font(.caption).foregroundStyle(.primary)
                }
                if !error.isEmpty {
                    Text(error).font(.caption).foregroundStyle(.red)
                }
            }

            Section {
                Picker(L10n.t("视图", "View"), selection: $selectedTab) {
                    Text(L10n.t("待选", "Available")).tag(0)
                    Text(L10n.t("已选", "Enrolled")).tag(1)
                    Text(L10n.t("课组", "Groups")).tag(2)
                }
                .pickerStyle(.segmented)
            }

            if selectedTab == 0 {
                Section(L10n.t("筛选", "Filter")) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(["全部", "A", "B", "C", "D", "E"], id: \.self) { g in
                                Button(g == "全部" ? L10n.t("全部", "All") : (L10n.isEnglish ? "Group \(g)" : "\(g)类")) {
                                    groupFilter = g
                                }
                                .buttonStyle(.bordered)
                                .tint(groupFilter == g ? AppTheme.brand : .gray)
                                .controlSize(.small)
                            }
                        }
                    }
                    Toggle(L10n.t("仅看有余量", "Open seats only"), isOn: $openOnly)
                        .tint(AppTheme.switchTint)
                }

                Section(L10n.isEnglish ? "Available Courses (\(filtered.count) / \(candidates.count))" : "候选课程（\(filtered.count) / \(candidates.count)）") {
                    if filtered.isEmpty {
                        Text(overview?.meta.state == .open ? L10n.t("无匹配课程", "No matching courses") : L10n.t("当前不在选课时间内", "Outside registration window"))
                            .foregroundStyle(.secondary)
                    } else {
                        ForEach(filtered) { course in
                            HStack(alignment: .top, spacing: 10) {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(course.courseName).font(.subheadline.weight(.semibold))
                                    Text("\(course.pcourseId) · \(L10n.creditsLabel(course.credit)) · \(course.teachers.isEmpty ? course.teacherNames : course.teachers.joined(separator: L10n.isEnglish ? ", " : "、"))")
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
                                        Text(L10n.isEnglish ? "\(cap.remainCapability)/\(cap.courseCapability) left" : "余 \(cap.remainCapability)/\(cap.courseCapability)")
                                            .font(.caption.monospacedDigit())
                                            .foregroundStyle(cap.remainCapability > 0 ? AppTheme.emerald : .secondary)
                                    } else {
                                        Text(L10n.t("未排课", "Unscheduled")).font(.caption2).foregroundStyle(.secondary)
                                    }
                                    let isStaged = staged.contains { $0.epid == course.epid }
                                    Button(isStaged ? L10n.t("已暂存", "Staged") : L10n.t("暂存", "Stage")) {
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
                Section(L10n.t("已选课程", "Enrolled Courses")) {
                    let list = overview?.finished ?? []
                    if list.isEmpty {
                        Text(L10n.t("暂无已选课程记录", "No enrolled courses yet")).foregroundStyle(.secondary)
                    } else {
                        ForEach(list) { item in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.courseName).font(.subheadline.weight(.medium))
                                    Text("\(item.pcourseId) · \(L10n.mapCourseProperty(item.courseProp)) · \(item.credit)\(L10n.isEnglish ? " cr" : "学分")")
                                        .font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer()
                                if item.canDrop {
                                    Button(L10n.t("退课", "Drop"), role: .destructive) { pendingDrop = item }
                                        .buttonStyle(.bordered).controlSize(.mini)
                                } else {
                                    Text(item.dropLockReason).font(.caption2).foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            } else {
                Section(L10n.t("通识任选修读统计", "Free Elective Group Progress")) {
                    let stats = overview?.courseStats ?? []
                    if stats.isEmpty {
                        Text(L10n.t("暂无课组统计数据", "No group stats available")).foregroundStyle(.secondary)
                    } else {
                        ForEach(stats) { s in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(s.groupName).font(.subheadline)
                                Text(L10n.isEnglish ? String(format: "Passed %.1f cr / %d · Required %.1f cr / %d", s.passedCredit, s.passedAmount, s.reqCredit, s.reqAmount) : "已过 \(String(format: "%.1f", s.passedCredit)) 学分 / \(s.passedAmount) 门 · 要求 \(String(format: "%.1f", s.reqCredit)) 学分 / \(s.reqAmount) 门")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .searchable(text: $query, prompt: L10n.t("搜索课程名/课程号/教师", "Search course, code, or instructor"))
        .navigationTitle(L10n.t("选课中心", "Course Registration"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    let url = overview?.meta.entryUrl ?? (app.resolvedBaseUrl() + "manager/electcourse/elective.do")
                    Task {
                        await service.ensureModuleSession()
                        app.webTarget = WebContainerTarget(url: url, title: L10n.t("教务选课原站", "Registration Portal"))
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
                    Text(L10n.isEnglish ? "Staged \(staged.count)/\(overview?.meta.batchMaxNum ?? 1)" : "已暂存 \(staged.count)/\(overview?.meta.batchMaxNum ?? 1) 门")
                        .font(.subheadline.weight(.medium))
                    Spacer()
                    Button(L10n.t("核对提交", "Review & Submit")) {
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
                    Section(L10n.t("待提交课程", "Courses to Submit")) {
                        ForEach(staged) { c in
                            Text("\(c.courseName) (\(L10n.creditsLabel(c.credit)))")
                        }
                    }
                    if overview?.meta.captchaRequired == true {
                        Section(L10n.t("验证码", "Captcha")) {
                            HStack {
                                if let img = captchaImage {
                                    Image(uiImage: img)
                                        .resizable().scaledToFit().frame(height: 36)
                                }
                                Spacer()
                                Button(L10n.t("换一张", "Refresh")) { Task { await loadCaptcha() } }
                            }
                            TextField(L10n.t("输入图中验证码", "Enter captcha"), text: $captchaInput)
                        }
                    }
                }
                .navigationTitle(L10n.t("确认提交选课", "Confirm Submission"))
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button(L10n.t("取消", "Cancel")) { showSubmitSheet = false } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(L10n.t("单次提交", "Submit")) {
                            Task { await submitAdd() }
                        }
                        .disabled(submitting)
                    }
                }
            }
        }
        .alert(L10n.t("确认退课", "Confirm Drop"), isPresented: Binding(get: { pendingDrop != nil }, set: { if !$0 { pendingDrop = nil } })) {
            Button(L10n.t("确认退课", "Drop"), role: .destructive) {
                if let item = pendingDrop {
                    pendingDrop = nil
                    Task { await submitDrop(item) }
                }
            }
            Button(L10n.t("取消", "Cancel"), role: .cancel) { pendingDrop = nil }
        } message: {
            Text(L10n.isEnglish ? "Drop \"\(pendingDrop?.courseName ?? "")\"? This modifies your Academic Portal record." : "确定退选「\(pendingDrop?.courseName ?? "")」吗？该操作将修改教务数据。")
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
            error = L10n.isEnglish ? "Exceeds batch limit (max \(maxN))" : "超过单次批量上限（最多 \(maxN) 门）"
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
            banner = msg.isEmpty ? (status == 0 ? L10n.t("提交成功", "Submitted successfully") : L10n.t("提交失败", "Submission failed")) : msg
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
            banner = msg.isEmpty ? (status == 0 ? L10n.t("退课成功", "Dropped successfully") : L10n.t("退课失败", "Drop failed")) : msg
            if status == 0 { await loadAll() }
        } catch {
            self.error = error.localizedDescription
        }
    }
}
