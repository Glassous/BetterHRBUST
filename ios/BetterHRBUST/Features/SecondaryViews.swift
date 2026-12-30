import SwiftUI
import UIKit
import WebKit

// MARK: - ProfileView (学籍档案)

struct ProfileView: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    Image("Mascot")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 68, height: 68)
                        .clipShape(Circle())
                        .background(AppTheme.brand.opacity(0.12), in: Circle())
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 8) {
                            Text(app.profile.realName.ifEmpty("哈理工同学"))
                                .font(.title3.bold())
                            if let status = app.profile.verifiedStatus {
                                StatusPill(text: status, color: .secondary)
                            }
                        }
                        Text("学号：\(app.profile.studentNumber.ifEmpty(app.username))")
                            .font(.caption.monospaced())
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 6)
            }

            Section("学业学籍信息") {
                LabeledContent("所在院系", value: app.profile.college.ifEmpty("未登记"))
                LabeledContent("专业名称", value: app.profile.major.ifEmpty("未登记"))
                if !app.profile.direction.isEmpty {
                    LabeledContent("专业方向", value: app.profile.direction)
                }
                LabeledContent("行政班级", value: app.profile.className.ifEmpty("未登记"))
                LabeledContent("入学年级", value: app.profile.grade.ifEmpty("未登记"))
                LabeledContent("学生类别", value: app.profile.studentType.ifEmpty("本科生"))
                LabeledContent("学籍状态", value: app.profile.verifiedStatus ?? "未记录")
            }

            Section("个人联络资料") {
                LabeledContent("联系电话", value: app.profile.phone.ifEmpty("未登记"))
                LabeledContent("电子邮箱", value: app.profile.email.ifEmpty("未登记"))
                LabeledContent("通讯地址", value: app.profile.address.ifEmpty("未登记"))
                LabeledContent("邮政编码", value: app.profile.postalCode.ifEmpty("未登记"))
            }

            if !app.profile.changes.isEmpty {
                Section("学籍异动记录（\(app.profile.changes.count) 条）") {
                    ForEach(app.profile.changes) { change in
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(change.type).font(.subheadline.weight(.semibold))
                                Spacer()
                                Text(change.date).font(.caption).foregroundStyle(.secondary)
                            }
                            if !change.reason.isEmpty {
                                Text("原因：\(change.reason)").font(.caption).foregroundStyle(.secondary)
                            }
                            if !change.remark.isEmpty {
                                Text("备注：\(change.remark)").font(.caption2).foregroundStyle(.tertiary)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 108, regularBottom: 28)
        .navigationTitle("学籍档案")
        .navigationBarTitleDisplayMode(.inline)
        .refreshable { await app.syncAll(manual: true) }
    }
}

// MARK: - ResourcesView (资料查找)

struct ResourcesView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var query = ""
    @State private var category = "全部"

    private var items: [ResourceItem] {
        ResourceCatalogSearch.results(app.resources?.items ?? [], query: query, category: category == "全部" ? nil : category)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                GlassCard(padding: 16) {
                    VStack(alignment: .leading, spacing: 10) {
                        Text("教务处公开资料目录，原文与附件在学校网站打开。")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        HStack(spacing: 6) {
                            Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                            TextField("搜文章标题或附件名", text: $query)
                            if !query.isEmpty {
                                Button { query = "" } label: {
                                    Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                                }
                                .accessibilityLabel("清除搜索词")
                            }
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(Color(.tertiarySystemFill), in: Capsule())

                        if let catalog = app.resources {
                            Text("\(items.count) 条结果 · 索引更新 \(catalog.updatedAt.prefix(10))")
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                        }
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        categoryChip("全部")
                        ForEach(app.resources?.categories ?? []) { cat in
                            categoryChip(cat.name)
                        }
                    }
                }

                if app.resources == nil {
                    Text("资料索引读取失败").foregroundStyle(.red)
                } else if items.isEmpty {
                    ContentUnavailableView {
                        Label("没找到这份资料", systemImage: "folder.badge.questionmark")
                    } description: {
                        Text("试试文章标题、附件名，或只输文件名的一部分。")
                    } actions: {
                        if category != "全部" {
                            Button("搜索全部分类") { category = "全部" }
                        } else if !query.isEmpty {
                            Button("清除搜索词") { query = "" }
                        }
                    }
                    .padding(.top, 24)
                } else {
                    LazyVGrid(
                        columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 320, spacing: 12),
                        spacing: 12
                    ) {
                        ForEach(items) { item in
                            GlassCard(padding: 14, cornerRadius: 18) {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(item.title).font(.subheadline.weight(.semibold))
                                    Text([item.category, item.date ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                    HStack {
                                        Button("查看学校原文") {
                                            app.webTarget = WebContainerTarget(url: item.href, title: item.title)
                                        }
                                        .buttonStyle(.bordered)
                                        .controlSize(.small)
                                    }
                                    if let attachments = item.attachments, !attachments.isEmpty {
                                        ForEach(attachments, id: \.href) { file in
                                            Button {
                                                app.webTarget = WebContainerTarget(url: file.href, title: file.name)
                                            } label: {
                                                Label(file.name.ifEmpty("附件"), systemImage: "arrow.down.doc")
                                                    .font(.caption)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button {
                    app.webTarget = WebContainerTarget(
                        url: app.resources?.source ?? "http://jwzx.hrbust.edu.cn/homepage/info.do?columnId=344",
                        title: "资料下载"
                    )
                } label: {
                    Label("打开教务处资料下载原站", systemImage: "safari")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.bordered)
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("资料查找")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func categoryChip(_ name: String) -> some View {
        Button(name) { category = name }
            .font(.caption.weight(.medium))
            .foregroundStyle(category == name ? .white : .primary)
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(category == name ? AppTheme.brand : Color(.secondarySystemGroupedBackground), in: Capsule())
    }
}

// MARK: - CampusServicesView (校园服务)

struct CampusServicesView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private let services: [(name: String, url: String, tag: String, desc: String, icon: String, tint: Color)] = [
        ("哈尔滨理工大学官网", "https://www.hrbust.edu.cn/", "学校官网", "学校门户、新闻动态与通知公告", "globe", .blue),
        ("网上办事大厅", "https://ehall.hrbust.edu.cn/", "办事大厅", "校内各项线上业务统一办理入口", "square.grid.2x2.fill", AppTheme.brand),
        ("教师个人主页", "https://faculty.hrbust.edu.cn/", "师资主页", "查询教师简历、研究方向与联系方式", "person.crop.rectangle.fill", .teal),
        ("图书馆", "https://lib.hrbust.edu.cn/", "图书资源", "馆藏检索、借阅查询与电子资源", "books.vertical.fill", .orange)
    ]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                GlassCard(padding: 16) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("校内网页服务").font(.headline)
                        Text("点击后在内置浏览器中打开，保留登录状态。")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                LazyVGrid(
                    columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 320, spacing: 12),
                    spacing: 12
                ) {
                    ForEach(services, id: \.name) { site in
                        Button {
                            app.webTarget = WebContainerTarget(url: site.url, title: site.name)
                        } label: {
                            GlassCard(padding: 14, cornerRadius: 18) {
                                HStack(spacing: 12) {
                                    IconTile(systemImage: site.icon, tint: site.tint, size: 42)
                                    VStack(alignment: .leading, spacing: 3) {
                                        HStack(spacing: 6) {
                                            Text(site.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                                            StatusPill(text: site.tag, color: site.tint)
                                        }
                                        Text(site.desc).font(.caption).foregroundStyle(.secondary)
                                        Text(site.url).font(.caption2).foregroundStyle(site.tint).lineLimit(1)
                                    }
                                    Spacer()
                                    Image(systemName: "arrow.up.right.square").font(.caption).foregroundStyle(.tertiary)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("校园服务")
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - NativeEntriesView (教务原生功能)

struct NativeEntriesView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                GlassCard(padding: 16) {
                    Text("以下功能涉及选课、报名或账号安全，将在内置浏览器中打开教务原站，应用不会代提交。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }

                Button {
                    app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "index_new.jsp", title: "完整教务源站")
                } label: {
                    TintedCard(tint: AppTheme.brand, padding: 16) {
                        HStack(spacing: 12) {
                            IconTile(systemImage: "globe", tint: AppTheme.brand, size: 42)
                            VStack(alignment: .leading, spacing: 3) {
                                HStack {
                                    Text("完整教务源站").font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                                    StatusPill(text: "内置引擎", color: AppTheme.brand)
                                }
                                Text("直接访问教务在线原站主页").font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Image(systemName: "arrow.up.right.square").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
                .buttonStyle(.plain)

                LazyVGrid(
                    columns: AdaptiveLayout.gridColumns(isRegular: horizontalSizeClass == .regular, minWidth: 320, spacing: 12),
                    spacing: 12
                ) {
                    ForEach(PortalCatalog.nativeEntries) { entry in
                        Button {
                            app.webTarget = WebContainerTarget(
                                url: app.resolvedBaseUrl() + PortalCatalog.nativeEntryPath(moduleId: entry.moduleId),
                                title: entry.name
                            )
                        } label: {
                            GlassCard(padding: 14, cornerRadius: 18) {
                                HStack(spacing: 12) {
                                    IconTile(systemImage: entry.icon, tint: .indigo, size: 40)
                                    VStack(alignment: .leading, spacing: 3) {
                                        HStack {
                                            Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                                            StatusPill(text: "教务原站", color: .secondary)
                                        }
                                        Text(entry.description).font(.caption).foregroundStyle(.secondary)
                                        Text(entry.note).font(.caption2).foregroundStyle(.tertiary)
                                    }
                                    Spacer()
                                    Image(systemName: "arrow.up.right.square").font(.caption).foregroundStyle(.tertiary)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }

                GlassCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("为什么这些功能不在应用内实现").font(.subheadline.weight(.semibold))
                        Text("• 选课与报名关系到个人学业结果，原站提示与规则以教务处实时页面为准。")
                            .font(.caption).foregroundStyle(.secondary)
                        Text("• 修改密码属于高敏感操作，直接在原站完成更安全。")
                            .font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .adaptiveReadableWidth(1120)
            .padding(16)
            .adaptiveScrollBottomPadding(compact: 112, regular: 28)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("教务原生功能")
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - NekoHubView

struct NekoHubView: View {
    var body: some View {
        WebContainerView(url: "https://hrbustnekohub.vodyanitsa.top", title: "NekoHub", restrictCampusHosts: false)
            .safeAreaInset(edge: .bottom, spacing: 0) {
                Text("可浏览学习资料，按需在站内登录并验证学生身份")
                    .font(.caption2)
                    .foregroundStyle(.secondary)
                    .padding(8)
                    .frame(maxWidth: .infinity)
                    .background(.bar)
            }
    }
}

// MARK: - FeedbackView (意见反馈)

struct FeedbackView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss

    @State private var content = ""
    @State private var realNameEnabled = false
    @State private var signature = ""
    @State private var contact = ""
    @State private var submitting = false
    @State private var receipt: FeedbackReceipt?
    @State private var previewOnly = false
    @State private var accompanyingFields = ""
    @State private var errorMessage = ""

    var body: some View {
        Form {
            Section {
                Text("遇到问题或想提建议，可以从这里发给维护者。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            if !app.isLoggedIn {
                Section {
                    Label("请先登录教务在线后再提交反馈", systemImage: "lock.fill")
                        .foregroundStyle(.orange)
                    Button("前往登录") {
                        app.isLoggedIn = false
                    }
                }
            } else if receipt != nil || previewOnly {
                Section {
                    VStack(spacing: 10) {
                        IconTile(systemImage: "checkmark.circle.fill", tint: AppTheme.emerald, size: 48)
                        if let receipt {
                            Text("反馈已收到").font(.headline)
                            Text("回执：\(receipt.id)").font(.subheadline).textSelection(.enabled)
                            Text(receipt.receivedAt.formatted(date:.abbreviated,time:.standard))
                                .font(.caption).foregroundStyle(.secondary)
                            Text(accompanyingFields).font(.caption).foregroundStyle(.secondary)
                        } else {
                            Text("演示预览").font(.headline)
                            Text("这条反馈没有发送。").font(.caption).foregroundStyle(.secondary)
                        }
                        HStack(spacing: 12) {
                            Button("再写一条") {
                                content = ""
                                contact = ""
                                signature = ""
                                realNameEnabled = false
                                receipt = nil
                                previewOnly = false
                                accompanyingFields = ""
                            }
                            .buttonStyle(.bordered)
                            Button("返回") { dismiss() }
                                .buttonStyle(.borderedProminent)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                }
            } else {
                Section {
                    TextEditor(text: $content)
                        .frame(minHeight: 140)
                    HStack {
                        Spacer()
                        Text("\(content.trimmingCharacters(in: .whitespacesAndNewlines).unicodeScalars.count) / 2000")
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(content.trimmingCharacters(in: .whitespacesAndNewlines).unicodeScalars.count > 2000 ? .red : .secondary)
                    }
                } header: {
                    Text("反馈内容（5 - 2000 字）")
                }

                Section("署名与联系（选填）") {
                    Toggle("实名发布", isOn: $realNameEnabled)
                    if realNameEnabled {
                        TextField("姓名", text: $signature)
                    }
                    TextField("邮箱、手机号或 QQ（可选）", text: $contact)
                }

                if !errorMessage.isEmpty {
                    Section {
                        Text(errorMessage).font(.caption).foregroundStyle(.red)
                    }
                }

                Section {
                    Button {
                        Task { await submit() }
                    } label: {
                        HStack {
                            if submitting { ProgressView().controlSize(.small) }
                            Text(submitting ? "正在提交…" : "提交反馈")
                                .frame(maxWidth: .infinity)
                        }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(submitting)
                    .listRowBackground(Color.clear)
                }
            }

            Section("关于隐私") {
                Label("仅保存反馈内容、可选联系方式、可选署名与提交时间。", systemImage: "checkmark.shield")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Label("不会自动附上学号、成绩、课表、Cookie 或设备识别信息。", systemImage: "eye.slash")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 108, regularBottom: 28)
        .disabled(submitting)
        .navigationTitle("意见反馈")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            signature = app.realName
        }
    }

    @MainActor
    private func submit() async {
        guard !submitting else { return }
        errorMessage = ""
        let draft = FeedbackDraft(content: content, contact: contact, signature: signature, anonymous: !realNameEnabled)
        if let error = draft.validationError { errorMessage = error; return }
        #if DEBUG
        if app.isDemoMode { previewOnly = true; return }
        #endif
        submitting = true
        defer { submitting = false }
        do {
            receipt = try await FeedbackSubmission.submit(draft)
            accompanyingFields = draft.accompanyingFields
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

// MARK: - LicensesView (开源清单与许可声明)

struct LicensesView: View {
    private let libraries: [(name: String, version: String, license: String, url: String)] = [
        ("SwiftSoup", "2.15.1", "MIT", "https://github.com/scinfu/SwiftSoup"),
        ("Hrbust-Auto-Eva（参考）", "1.8", "MIT", "https://github.com/Leisurelybear/Hrbust-Auto-Eva")
    ]

    var body: some View {
        List {
            Section("BetterHRBUST") {
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text("BetterHRBUST iOS").font(.headline)
                        Spacer()
                        StatusPill(text: "MIT License", color: AppTheme.brand)
                    }
                    Text("Copyright (c) 2026 Glassous")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Link("GitHub 仓库", destination: URL(string: "https://github.com/Glassous/BetterHRBUST")!)
                Link("查看 LICENSE", destination: URL(string: "https://github.com/Glassous/BetterHRBUST/blob/main/LICENSE")!)
            }

            Section("Contributors 贡献者") {
                Text("贡献者列表来自 GitHub 仓库公开信息，感谢所有参与维护与反馈的同学。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }

            Section("第三方开源清单") {
                ForEach(libraries, id: \.name) { lib in
                    if let link = URL(string: lib.url) {
                        Link(destination: link) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(lib.name).foregroundStyle(.primary)
                                    Text("v\(lib.version)").font(.caption2).foregroundStyle(.secondary)
                                }
                                Spacer()
                                StatusPill(text: lib.license, color: .secondary)
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 108, regularBottom: 28)
        .navigationTitle("开源清单与许可声明")
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - GuideOverlay (首次引导)

struct GuideOverlay: View {
    @EnvironmentObject var app: AppState

    private var pages: [(String, String, AppTab)] {
        #if DEBUG
        let privacySubtitle = "演示数据仅保存在本机，密码与 API Key 保存在 Keychain。"
        #else
        let privacySubtitle = "学籍数据仅保存在本机，密码与 API Key 保存在 Keychain。"
        #endif
        return [
            ("查看你的课表", "在课表页切换周 / 日 / 课视图，点击顶部周数选择教学周。", .timetable),
            ("查询学期成绩", "学业页可查看 GPA、内联特色算法详情与成绩筛选。", .academic),
            ("查看考试安排", "学业页顶部切换「考试日程」，查看倒计时与历史考试。", .academic),
            ("教学评价", "在「我的」打开教学评价助手快速完成评价。", .mine),
            ("探索概览与校园社区", "概览大顶部展示下一节课，瀑布流卡片直达常用工具与 NekoHub。", .dashboard),
            ("AI 教务助手", "点击导航栏或侧边栏「AI」即可随时打开助手查课、查成绩。", .dashboard),
            ("数据与隐私", privacySubtitle, .mine)
        ]
    }

    var body: some View {
        let index = min(max(0, app.guideStep), pages.count - 1)
        let current = pages[index]
        GeometryReader { geo in
            let reserved = geo.adaptiveReservedMetrics()
            let leadingInset = max(geo.safeAreaInsets.leading, reserved.leadingOcclusionInset)
            let trailingInset = max(geo.safeAreaInsets.trailing, reserved.trailingOcclusionInset)
            let bottomInset = max(geo.safeAreaInsets.bottom, reserved.bottomOcclusionInset)
            let verticalFoldShift: CGFloat = {
                if case .vertical(let rect) = reserved.division {
                    return rect.maxX
                }
                return 0
            }()

            VStack {
                Spacer()
                HStack {
                    if verticalFoldShift > 0 {
                        Spacer(minLength: verticalFoldShift + 12)
                    } else {
                        Spacer(minLength: 0)
                    }
                    VStack(alignment: .leading, spacing: 12) {
                        HStack {
                            Text(current.0).font(.title3.bold())
                            Spacer()
                            StatusPill(text: "\(index + 1)/\(pages.count)", color: AppTheme.brand)
                        }
                        Text(current.1)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                        HStack {
                            if index > 0 {
                                Button("上一步") {
                                    app.guideStep = max(0, index - 1)
                                    app.selectedTab = pages[app.guideStep].2
                                }
                            }
                            Spacer()
                            Button(index >= pages.count - 1 ? "结束导览" : "下一步") {
                                if index >= pages.count - 1 {
                                    app.showGuide = false
                                    PreferenceStore.set(true, key: "guide_done")
                                } else {
                                    app.guideStep = index + 1
                                    app.selectedTab = pages[app.guideStep].2
                                }
                            }
                            .buttonStyle(.borderedProminent)
                            .buttonBorderShape(.capsule)
                        }
                    }
                    .padding(18)
                    .frame(maxWidth: 460)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                    Spacer(minLength: 0)
                }
                .padding(.leading, 16 + leadingInset)
                .padding(.trailing, 16 + trailingInset)
                .padding(.bottom, 16 + bottomInset)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .background(Color.black.opacity(0.28).ignoresSafeArea())
        .onAppear {
            app.selectedTab = current.2
        }
    }
}

// MARK: - WebContainerView (内置浏览器)

struct WebContainerView: View {
    @EnvironmentObject var app: AppState
    let url: String
    let title: String
    var restrictCampusHosts: Bool
    @State private var isLoading = true

    private var cookiesToInject: [HTTPCookie] {
        guard let parsed = URL(string: url) else { return [] }
        return app.http.cookiesForWebView(url: parsed)
    }

    var body: some View {
        VStack(spacing: 0) {
            if isLoading {
                ProgressView()
                    .progressViewStyle(.linear)
            }
            WebViewRepresentable(
                urlString: url,
                restrictCampusHosts: restrictCampusHosts,
                cookies: cookiesToInject,
                isLoading: $isLoading
            )
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                if let link = URL(string: url) {
                    Link(destination: link) {
                        Image(systemName: "safari")
                    }
                    .accessibilityLabel("用默认浏览器打开")
                }
            }
        }
    }
}

struct WebViewRepresentable: UIViewRepresentable {
    let urlString: String
    var restrictCampusHosts: Bool
    var cookies: [HTTPCookie] = []
    @Binding var isLoading: Bool

    func makeCoordinator() -> Coordinator {
        Coordinator(restrictCampusHosts: restrictCampusHosts, isLoading: $isLoading)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .default()
        let view = WKWebView(frame: .zero, configuration: config)
        view.navigationDelegate = context.coordinator
        guard let url = URL(string: urlString) else { return view }
        if cookies.isEmpty {
            view.load(URLRequest(url: url))
            return view
        }
        let store = config.websiteDataStore.httpCookieStore
        let group = DispatchGroup()
        for cookie in cookies {
            group.enter()
            store.setCookie(cookie) { group.leave() }
        }
        group.notify(queue: .main) {
            view.load(URLRequest(url: url))
        }
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        let restrictCampusHosts: Bool
        @Binding var isLoading: Bool

        init(restrictCampusHosts: Bool, isLoading: Binding<Bool>) {
            self.restrictCampusHosts = restrictCampusHosts
            self._isLoading = isLoading
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            isLoading = true
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            isLoading = false
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            isLoading = false
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            isLoading = false
        }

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
