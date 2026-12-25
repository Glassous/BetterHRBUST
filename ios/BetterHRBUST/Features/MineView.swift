import SwiftUI

struct MineView: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var atrust: ATrustClient
    @State private var showLogout = false
    @State private var showATrust = false
    @State private var showAISettings = false
    @State private var updateText = "检查更新"

    var body: some View {
        List {
            Section {
                Button {
                    app.openSecondary(.profile)
                } label: {
                    HStack {
                        Image("Mascot").resizable().frame(width: 52, height: 52)
                        VStack(alignment: .leading) {
                            Text(app.realName.isEmpty ? "未登录" : app.realName).font(.headline)
                            Text(app.profile.major.isEmpty ? app.username : "\(app.profile.college) · \(app.profile.major)")
                                .font(.caption).foregroundStyle(.secondary)
                            Text("查看学籍档案").font(.caption).foregroundStyle(AppTheme.brand)
                        }
                    }
                }
            }
            Section("教务通知") {
                ForEach(app.notices.prefix(2)) { notice in
                    VStack(alignment: .leading) {
                        Text(notice.title)
                        Text(notice.date).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Button("全部 (\(app.notices.count))") { app.openSecondary(.portalAllNotices) }
            }
            Section("教务工具") {
                Button("教学评价助手") { app.openSecondary(.evaluation) }
                Button("资料查找") { app.openSecondary(.resources) }
                Button("教务资料") { app.openSecondary(.portalFiles) }
                Button("教务源站") { app.webTarget = WebContainerTarget(url: app.resolvedBaseUrl() + "index_new.jsp", title: "教务原站") }
                Button("教务原生功能") { app.openSecondary(.nativeEntries) }
                Button("AI 模型设置") { showAISettings = true }
            }
            Section("外观与提醒") {
                Picker("深浅色主题", selection: $app.appearance) {
                    ForEach(AppearanceMode.allCases) { Text($0.title).tag($0) }
                }
                Toggle("节能模式", isOn: $app.powerSaving)
                Text("关闭高级材质").font(.caption).foregroundStyle(.secondary)
            }
            Section("账号与数据") {
                Button("清理离线缓存") {
                    CacheStore.clearAcademic()
                    if app.isDemoMode { app.enterDemo(skipGuide: true) }
                }
                Button("意见反馈") { app.openSecondary(.feedback) }
                Button("校外访问（aTrust）") { showATrust = true }
                Button("重新登录") { app.isLoggedIn = false; app.sessionExpired = true }
                Button("退出登录", role: .destructive) { showLogout = true }
            }
            Section("关于与更新") {
                Button(updateText) {
                    Task {
                        await app.checkUpdate()
                        if let info = app.updateInfo {
                            updateText = "发现新版本 \(info.version)"
                        } else {
                            updateText = "已是最新"
                        }
                    }
                }
                Button("功能导览") { app.showGuide = true; app.guideStep = 0 }
                Button("开源清单与许可声明") { app.openSecondary(.licenses) }
            }
            Color.clear.frame(height: 88).listRowBackground(Color.clear)
        }
        .navigationTitle("我的")
        .safeAreaInset(edge: .bottom, spacing: 0) { Color.clear.frame(height: 96) }
        .refreshable { await app.syncAll(manual: true) }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await app.syncAll(manual: true) }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .accessibilityLabel("手动刷新教务数据")
            }
        }
        .alert("退出登录", isPresented: $showLogout) {
            Button("确定退出", role: .destructive) { Task { await app.logout() } }
            Button("取消", role: .cancel) {}
        } message: {
            Text("确定退出当前账号？")
        }
        .sheet(isPresented: $showATrust) {
            NavigationStack {
                Form {
                    Text(atrust.status.connected ? "校外 aTrust 已连接" : "校外 aTrust 未连接")
                    Text(connectionSubtitle)
                    Button("检测") { Task { _ = await atrust.checkOnline() } }
                    Button("断开") { Task { await atrust.logout() } }
                    Button("前往登录页连接") {
                        showATrust = false
                        app.isLoggedIn = false
                        app.connectionMode = .atrust
                    }
                }
                .navigationTitle("校外访问（aTrust）")
            }
        }
        .sheet(isPresented: $showAISettings) { AISettingsView() }
        .onChange(of: app.appearance) { _, _ in app.persistPreferences() }
        .onChange(of: app.powerSaving) { _, _ in app.persistPreferences() }
    }

    private var connectionSubtitle: String {
        switch app.connectionMode {
        case .direct: return "校园网直连"
        case .atrust: return atrust.status.connected ? "校外 aTrust · 已连接" : "校外 aTrust · 未连接"
        case .custom: return "自定义教务地址 · \(app.customBaseUrl)"
        }
    }
}

struct AISettingsView: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    @State private var key = ""
    var body: some View {
        NavigationStack {
            Form {
                SecureField("DeepSeek API Key", text: $key)
                Text("向当前接口发送 API Key 和一条测试消息需要网络。演示模式可直接使用本地回复。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            .navigationTitle("AI 模型设置")
            .toolbar {
                Button("保存") {
                    app.aiApiKey = key
                    KeychainStore.set(key, account: "ai_api_key")
                    dismiss()
                }
            }
            .onAppear { key = app.aiApiKey }
        }
    }
}
