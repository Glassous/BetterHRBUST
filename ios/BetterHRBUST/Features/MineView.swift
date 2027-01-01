import SwiftUI

struct MineView: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var atrust: ATrustClient

    @State private var showLogout = false
    @State private var showClearCache = false
    @State private var showATrust = false
    @State private var showAISettings = false
    @State private var showUpdateDialog = false
    @State private var checkingUpdate = false
    @State private var updateStatus = ""
    @State private var selectedNotice: NoticeItem?

    private let currentVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "2.4.0"

    var body: some View {
        VStack(spacing: 0) {
            AppStatusBannerBar()
            List {
            if !app.syncBannerText.isEmpty {
                Section {
                    Label(app.syncBannerText, systemImage: app.syncBannerIsError ? "exclamationmark.triangle.fill" : "checkmark.circle.fill")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(app.syncBannerIsError ? .red : AppTheme.emerald)
                }
            }

            // 1. Profile Header
            Section {
                Button {
                    app.openSecondary(.profile)
                } label: {
                    HStack(spacing: 14) {
                        Image("Mascot")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 56, height: 56)
                            .clipShape(Circle())
                            .background(AppTheme.brand.opacity(0.12), in: Circle())
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(app.realName.isEmpty ? L10n.t("查看学籍档案", "View Enrollment Record") : app.realName)
                                    .font(.headline)
                                    .foregroundStyle(.primary)
                                let grade = app.profile.grade.trimmingCharacters(in: .whitespacesAndNewlines)
                                if !grade.isEmpty {
                                    let year = grade.trimmingCharacters(in: CharacterSet(charactersIn: "级"))
                                    StatusPill(text: L10n.isEnglish ? "Class of \(year)" : grade, color: AppTheme.brand)
                                }
                            }
                            Text(profileSubtitle)
                                .font(.caption)
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.tertiary)
                    }
                    .padding(.vertical, 4)
                }
            }

            // 2. Academic Notices Preview
            Section {
                if app.notices.isEmpty {
                    Text(L10n.t("暂无教务通知", "No academic notices"))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                } else {
                    ForEach(app.notices.prefix(2)) { notice in
                        Button {
                            selectedNotice = notice
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(notice.title)
                                        .font(.subheadline)
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    if !notice.date.isEmpty {
                                        Text(notice.date)
                                            .font(.caption2)
                                            .foregroundStyle(.secondary)
                                    }
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption2)
                                    .foregroundStyle(.tertiary)
                            }
                        }
                    }
                }
            } header: {
                HStack {
                    Text(L10n.t("教务通知", "Academic Notices"))
                    Spacer()
                    Button(L10n.isEnglish ? "All (\(app.notices.count))" : "全部 (\(app.notices.count))") {
                        app.openSecondary(.portalAllNotices)
                    }
                    .font(.caption.weight(.semibold))
                    .textCase(nil)
                }
            }

            // 3. Tools
            Section(L10n.t("教务工具", "Academic Tools")) {
                toolRow(L10n.t("教学评价助手", "Course Evaluation"), subtitle: L10n.t("一键完成期末教学质量评价", "Complete end-of-term course evaluations"), icon: "star.bubble.fill", tint: .orange) {
                    app.openSecondary(.evaluation)
                }
                toolRow(L10n.t("选课中心", "Course Registration"), subtitle: L10n.t("选课查询、余量刷新与状态提醒", "Search courses, refresh seats, and track status"), icon: "checklist.checked", tint: AppTheme.brand) {
                    app.openSecondary(.elective)
                }
                toolRow(L10n.t("资料查找", "Resource Finder"), subtitle: L10n.t("检索历年试卷与课程学习资料", "Find past exams and study materials"), icon: "folder.fill", tint: .teal) {
                    app.openSecondary(.resources)
                }
                toolRow(L10n.t("教务资料", "Academic Downloads"), subtitle: L10n.t("资料下载、常用资料与机构制度", "Forms, templates, and official policies"), icon: "books.vertical.fill", tint: .indigo) {
                    app.openSecondary(.portalFiles)
                }
                toolRow(L10n.t("教务源站", "Academic Portal"), subtitle: L10n.t("完整进入教务在线原站", "Open the full Academic Portal website"), icon: "globe", tint: .blue) {
                    app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "index_new.jsp", title: L10n.t("教务原站", "Academic Portal"))
                }
                toolRow(L10n.t("教务原生功能", "Portal Direct Links"), subtitle: L10n.t("选课、等级考试报名、重修报名与修改密码", "Registration, exams, retakes, and password"), icon: "arrow.up.right.square.fill", tint: AppTheme.brand) {
                    app.openSecondary(.nativeEntries)
                }
                toolRow(
                    L10n.t("AI 模型设置", "AI Model Settings"),
                    subtitle: app.aiKeyConfigured ? (L10n.isEnglish ? "Configured \(app.aiSettings.model) · Used for AI chat" : "已配置 \(app.aiSettings.model) · 用于 AI 助手对话") : L10n.t("未配置 · 填入 DeepSeek API Key 后开启在线对话", "Not configured · Add a DeepSeek API Key to chat online"),
                    icon: "sparkles",
                    tint: .purple
                ) {
                    showAISettings = true
                }
            }

            // 4. Appearance & Language
            Section(L10n.t("外观与语言", "Appearance & Language")) {
                Picker(L10n.t("深浅色主题", "Theme"), selection: $app.appearance) {
                    ForEach(AppearanceMode.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
                .id(app.effectiveLanguage)
                toolRow(
                    L10n.t("语言", "Language"),
                    subtitle: app.languagePreference.menuLabel,
                    icon: "globe",
                    tint: .blue
                ) {
                    app.openSecondary(.language)
                }
                .accessibilityIdentifier("language-settings-row")

            }

            // 5. Account & Data
            Section(L10n.t("账号与数据", "Account & Data")) {
                Button {
                    showClearCache = true
                } label: {
                    labelRow(L10n.t("清理离线缓存", "Clear Offline Cache"), subtitle: L10n.t("课表、成绩和考试等缓存保存在本机", "Schedule, grades, and exams cached on device"), icon: "trash", tint: .orange)
                }
                toolRow(L10n.t("意见反馈", "Feedback"), subtitle: L10n.t("提交使用中遇到的问题、建议或数据偏差", "Report bugs, suggestions, or data issues"), icon: "bubble.left.and.exclamationmark.bubble.right.fill", tint: .teal) {
                    app.openSecondary(.feedback)
                }
                toolRow(L10n.t("校外访问（aTrust）", "Off-Campus aTrust VPN"), subtitle: connectionSubtitle, icon: "lock.shield.fill", tint: atrust.status.connected ? AppTheme.emerald : .blue) {
                    showATrust = true
                }
                Button {
                    app.isLoggedIn = false
                    app.sessionExpired = true
                } label: {
                    labelRow(L10n.t("重新登录", "Sign In Again"), subtitle: L10n.t("重新认证教务会话", "Re-authenticate your portal session"), icon: "arrow.triangle.2.circlepath", tint: AppTheme.brand)
                }
                Button(role: .destructive) {
                    showLogout = true
                } label: {
                    labelRow(L10n.t("退出登录", "Sign Out"), subtitle: L10n.t("清除会话并返回登录页", "Clear session and return to sign-in"), icon: "rectangle.portrait.and.arrow.right", tint: .red)
                }
            }

            // 6. About & Update
            Section(L10n.t("关于与更新", "About & Updates")) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(L10n.t("版本更新", "App Updates"))
                        Text(L10n.isEnglish ? "Current version v\(currentVersion)" : "当前版本 v\(currentVersion)")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Spacer()
                    if checkingUpdate {
                        ProgressView().controlSize(.small)
                    } else {
                        Button(updateStatus.isEmpty ? L10n.t("检查更新", "Check for Updates") : updateStatus) {
                            Task { await performUpdateCheck() }
                        }
                        .font(.subheadline.weight(.medium))
                    }
                }

                if let info = app.updateInfo, ReleaseVersion.newer(info.version, than: currentVersion) == true {
                    Button {
                        showUpdateDialog = true
                    } label: {
                        TintedCard(tint: .orange, padding: 12, cornerRadius: 14) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(L10n.isEnglish ? "New version \(info.version)" : "发现新版本 \(info.version)")
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.primary)
                                    Text(L10n.t("点击查看更新说明", "Tap to view release notes"))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                }
                                Spacer()
                                Text(L10n.t("查看", "View")).font(.caption.weight(.bold)).foregroundStyle(.orange)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                }

                toolRow(L10n.t("功能导览", "Feature Tour"), subtitle: L10n.t("快速了解应用主要功能", "Quick tour of key features"), icon: "map.fill", tint: .blue) {
                    app.showGuide = true
                    app.guideStep = 0
                }
                toolRow(L10n.t("开源清单与许可声明", "Open Source Licenses"), subtitle: L10n.t("MIT License · 查看第三方开源组件与协议", "MIT License · Third-party libraries and notices"), icon: "doc.text.fill", tint: .secondary) {
                    app.openSecondary(.licenses)
                }
            }
        }
        .listStyle(.insetGrouped)
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 108, regularBottom: 28)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(L10n.t("我的", "Profile"))
        .navigationBarTitleDisplayMode(.inline)
        .refreshable {
            await app.syncAll(manual: true)
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await app.syncAll(manual: true) }
                } label: {
                    if app.isSyncing {
                        ProgressView().controlSize(.small)
                    } else {
                        Image(systemName: "arrow.clockwise")
                    }
                }
                .accessibilityLabel(L10n.t("手动刷新教务数据", "Manual Refresh"))
            }
        }
        .alert(L10n.t("退出登录", "Sign Out"), isPresented: $showLogout) {
            Button(L10n.t("确定退出", "Sign Out"), role: .destructive) { Task { await app.logout() } }
            Button(L10n.t("取消", "Cancel"), role: .cancel) {}
        } message: {
            Text(L10n.t("确定退出当前账号并返回登录页？", "Sign out of this account and return to the sign-in screen?"))
        }
        .alert(L10n.t("清理离线缓存", "Clear Offline Cache"), isPresented: $showClearCache) {
            Button(L10n.t("清理", "Clear"), role: .destructive) {
                app.clearGradeForecastSource()
                CacheStore.clearAcademic(prefix: app.academicPrefix)
                app.clearExamHistory()
                #if DEBUG
                if app.isDemoMode { app.enterDemo(skipGuide: true) }
                #endif
            }
            Button(L10n.t("取消", "Cancel"), role: .cancel) {}
        } message: {
            Text(L10n.t("将清理本机保存的课表、成绩、考试和通知缓存。", "Clears cached schedule, grades, exams, and notices stored on this device."))
        }
        .sheet(isPresented: $showATrust) {
            ATrustSettingsSheet()
        }
        .sheet(isPresented: $showAISettings) {
            AISettingsSheet()
        }
        .sheet(item: $selectedNotice) { notice in
            NoticeDetailSheet(notice: notice)
        }
        .sheet(isPresented: $showUpdateDialog) {
            if let info = app.updateInfo {
                UpdateSheet(info: info, currentVersion: currentVersion)
            }
        }
        .onChange(of: app.appearance) { _, _ in app.persistPreferences() }
    }

    private var profileSubtitle: String {
        let base = app.profile.studentNumber.ifEmpty(app.username)
        let tail = app.profile.major.ifEmpty(app.profile.college)
        if base.isEmpty && tail.isEmpty { return L10n.t("点击查看详细学籍信息", "Tap to view enrollment details") }
        return [base, tail].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private var connectionSubtitle: String {
        switch app.connectionMode {
        case .direct:
            return L10n.t("校园网直连 · 校外可切换 aTrust", "Campus Direct · Switch to aTrust off-campus")
        case .atrust:
            return atrust.status.connected ? L10n.t("校外 aTrust · 已连接", "Off-Campus aTrust VPN · Connected") : L10n.t("校外 aTrust · 未连接，点击管理", "Off-Campus aTrust VPN · Disconnected")
        case .custom:
            return L10n.isEnglish ? "Custom URL · \(app.customBaseUrl)" : "自定义地址 · \(app.customBaseUrl)"
        }
    }

    private func toolRow(_ title: String, subtitle: String, icon: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                IconTile(systemImage: icon, tint: tint, size: 34)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).font(.subheadline.weight(.medium)).foregroundStyle(.primary)
                    Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(2)
                }
                Spacer()
                Image(systemName: "chevron.right").font(.caption2.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .padding(.vertical, 2)
        }
    }

    private func labelRow(_ title: String, subtitle: String, icon: String, tint: Color) -> some View {
        HStack(spacing: 12) {
            IconTile(systemImage: icon, tint: tint, size: 34)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.medium)).foregroundStyle(tint == .red ? .red : .primary)
                Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(2)
            }
        }
        .padding(.vertical, 2)
    }

    private func performUpdateCheck() async {
        checkingUpdate = true
        updateStatus = ""
        defer { checkingUpdate = false }
        await app.checkUpdate()
        if let info = app.updateInfo, ReleaseVersion.newer(info.version, than: currentVersion) == true {
            updateStatus = L10n.isEnglish ? "Found \(info.version)" : "发现 \(info.version)"
            showUpdateDialog = true
        } else {
            updateStatus = app.updateInfo.flatMap { ReleaseVersion.newer($0.version, than: currentVersion) } == false
                ? L10n.t("已是最新版", "Up to date")
                : L10n.t("检查更新失败", "Update check failed")
        }
    }
}

struct ATrustSettingsSheet: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var atrust: ATrustClient
    @Environment(\.dismiss) private var dismiss
    @State private var checking = false
    @State private var showBrowser = false

    var body: some View {
        NavigationStack {
            Form {
                Section(L10n.t("当前状态", "Current Status")) {
                    LabeledContent(L10n.t("连接模式", "Connection Mode"), value: app.connectionMode.title)
                    LabeledContent(L10n.t("aTrust 通道", "aTrust Tunnel"), value: atrust.status.connected ? L10n.t("已连接", "Connected") : L10n.t("未连接", "Disconnected"))
                    if !atrust.status.message.isEmpty {
                        Text(atrust.status.message)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                Section(L10n.t("操作", "Actions")) {
                    if !atrust.status.connected {
                        Button(L10n.t("连接 aTrust（内置浏览器）", "Connect aTrust (In-App Browser)")) {
                            showBrowser = true
                        }
                    }
                    Button {
                        checking = true
                        Task {
                            _ = await atrust.checkOnline()
                            checking = false
                        }
                    } label: {
                        HStack {
                            Text(checking ? L10n.t("正在检测…", "Checking…") : L10n.t("检测在线状态", "Check Connection"))
                            Spacer()
                            if checking { ProgressView().controlSize(.small) }
                        }
                    }
                    if atrust.status.connected {
                        Button(L10n.t("断开 aTrust", "Disconnect aTrust"), role: .destructive) {
                            Task { await atrust.logout() }
                        }
                    }
                    Button(L10n.t("前往登录页连接 / 切换", "Go to Sign-In to Switch")) {
                        dismiss()
                        app.connectionMode = .atrust
                        app.isLoggedIn = false
                    }
                }
            }
            .navigationTitle(L10n.t("校外访问（aTrust）", "Off-Campus aTrust VPN"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("完成", "Done")) { dismiss() }
                }
            }
            .sheet(isPresented: $showBrowser) {
                ATrustBrowserView(onConnected: {
                    app.applyConnectionMode(.atrust)
                })
            }
        }
        .presentationDetents([.medium])
        .adaptiveSheetSizing(.form)
    }
}

struct UpdateSheet: View {
    @Environment(\.dismiss) private var dismiss
    let info: ReleaseInfo
    let currentVersion: String

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(L10n.isEnglish ? "New Version \(info.version)" : "发现新版本 \(info.version)").font(.title3.bold())
                            Text(L10n.isEnglish ? "Current version v\(currentVersion)" : "当前版本 v\(currentVersion)").font(.caption).foregroundStyle(.secondary)
                        }
                        Spacer()
                        StatusPill(text: L10n.t("可更新", "Update"), color: AppTheme.emerald)
                    }
                    Divider()
                    ReleaseNotes(markdown: info.notes.isEmpty ? L10n.t("该版本未提供更新说明，可前往 Release 页面查看详情。", "No release notes provided. Visit the Release page for details.") : info.notes)
                        .font(.body)
                        .textSelection(.enabled)
                    if let url = URL(string: info.htmlUrl) {
                        Link(destination: url) {
                            Label(L10n.t("前往下载 / Release 页面", "Open Download / Release Page"), systemImage: "arrow.down.circle.fill")
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .padding(.top, 8)
                    }
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .navigationTitle(L10n.t("版本更新", "App Update"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(L10n.t("稍后", "Later")) { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .adaptiveSheetSizing(.form)
    }
}

struct LanguageSettingsView: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        List {
            Section {
                ForEach(AppLanguage.allCases) { option in
                    Button {
                        app.setLanguage(option)
                    } label: {
                        HStack(spacing: 12) {
                            Text(option.menuLabel)
                                .font(.body)
                                .foregroundStyle(.primary)
                            Spacer()
                            if app.languagePreference == option {
                                Image(systemName: "checkmark")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(.primary)
                            }
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(option.menuLabel)
                    .accessibilityAddTraits(app.languagePreference == option ? .isSelected : [])
                    .accessibilityIdentifier("language-option-\(option.rawValue)")
                }
            }
        }
        .listStyle(.insetGrouped)
        .adaptiveListReadableMargins(maxWidth: 820, compactBottom: 32, regularBottom: 28)
        .background(Color(.systemGroupedBackground))
        .navigationTitle(L10n.t("语言", "Language"))
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct ReleaseNotes: View {
    let markdown: String

    var body: some View {
        VStack(alignment: .leading, spacing: 7) {
            ForEach(Array(markdown.components(separatedBy: "\n").enumerated()), id: \.offset) { _, raw in
                let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                let heading = line.prefix { $0 == "#" }.count
                let bullet = ["- ", "* ", "+ "].contains { line.hasPrefix($0) }
                let content = bullet ? "• " + String(line.dropFirst(2)) : String(line.dropFirst(heading))
                if ["---", "***"].contains(line) {
                    Divider()
                } else if !line.isEmpty {
                    Text((try? AttributedString(markdown: content, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace))) ?? AttributedString(content))
                        .font(heading == 0 ? .body : (heading <= 2 ? .title3.bold() : .headline))
                        .padding(.top, heading > 0 ? 6 : 0)
                }
            }
        }
    }
}
