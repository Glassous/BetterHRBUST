import SwiftUI
import UIKit

struct LoginView: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var atrust: ATrustClient
    @State private var username = ""
    @State private var password = ""
    @State private var captcha = ""
    @State private var showPassword = false
    @State private var loading = false
    @State private var error = ""
    @State private var customDraft = ""
    @State private var casUser = ""
    @State private var casPassword = ""
    @State private var casCaptcha = ""
    @State private var smsCode = ""
    @State private var atrustStep: ATrustStep = .idle
    @State private var showBrowser = false

    enum ATrustStep { case idle, captcha, sms }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    header
                    modePicker
                    if app.connectionMode == .custom { customCard }
                    if app.connectionMode == .atrust { atrustCard }
                    if app.sessionExpired { expiredCard }
                    formCard
                    Button {
                        app.enterDemo(skipGuide: ProcessInfo.processInfo.arguments.contains("-skipGuide"))
                    } label: {
                        Text("使用演示数据进入")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .accessibilityIdentifier("demo-login")
                    Text("演示模式使用本地样例数据，不会登录真实教务系统。")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .padding(20)
            }
            .background(background)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.hidden, for: .navigationBar)
            .task { await app.refreshCaptcha() }
        }
        .sheet(isPresented: $showBrowser) {
            ATrustBrowserView()
        }
    }

    private var background: some View {
        LinearGradient(colors: [AppTheme.brand.opacity(0.18), Color(.systemBackground)], startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea()
    }

    private var header: some View {
        HStack(spacing: 12) {
            Image("Mascot").resizable().scaledToFit().frame(width: 56, height: 56)
            VStack(alignment: .leading) {
                Text("BetterHRBUST").font(.largeTitle.bold())
                Text("哈尔滨理工大学教务在线").foregroundStyle(.secondary)
            }
        }
    }

    private var modePicker: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("连接方式").font(.headline)
            Picker("连接方式", selection: Binding(get: { app.connectionMode }, set: { app.applyConnectionMode($0) })) {
                ForEach(ConnectionMode.allCases) { mode in
                    Text(mode.title).tag(mode)
                }
            }
            .pickerStyle(.segmented)
            .accessibilityIdentifier("connection-mode")
            if app.username.isEmpty && app.connectionMode == .direct {
                Text("首次登录需要校园网或校外 aTrust。校内可直接登录；校外请在上方切换到「校外 aTrust」。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var customCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 8) {
                Text("自定义教务根地址").font(.headline)
                TextField("https://example.edu.cn/academic/", text: $customDraft)
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                Button("应用") {
                    app.customBaseUrl = customDraft
                    if let message = app.applyCustomBaseUrl() { error = message }
                }
            }
        }
        .onAppear { customDraft = app.customBaseUrl }
    }

    private var atrustCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 10) {
                Text(atrust.status.connected ? "校外 aTrust 已连接" : "校外 aTrust 未连接").font(.headline)
                Text(atrustStatusDetail).font(.caption).foregroundStyle(.secondary)
                TextField("统一身份认证学工号", text: $casUser).textInputAutocapitalization(.never)
                SecureField("统一身份认证密码", text: $casPassword)
                if atrustStep == .captcha {
                    HStack {
                        TextField("认证验证码", text: $casCaptcha)
                        if let image = app.atrustCaptchaImage {
                            Image(uiImage: image).resizable().frame(width: 96, height: 32).onTapGesture {
                                Task { await startATrust() }
                            }
                        }
                    }
                }
                if atrustStep == .sms {
                    HStack {
                        TextField("短信验证码", text: $smsCode).keyboardType(.numberPad)
                        Button("发送短信") { Task { try? await atrust.sendSmsCode() } }
                    }
                }
                HStack {
                    Button("连接 aTrust") { Task { await startATrust() } }.buttonStyle(.borderedProminent)
                    Button("浏览器登录") { showBrowser = true }
                    Button("检测") { Task { _ = await atrust.checkOnline() } }
                    Button("断开") { Task { await atrust.logout() } }
                }
                .font(.caption)
            }
        }
        .accessibilityIdentifier("atrust-card")
    }

    private var atrustStatusDetail: String {
        let fallback = atrust.status.connected ? "校外 aTrust 已连接" : "校外 aTrust 未连接"
        if atrust.status.message == fallback {
            return atrust.status.connected ? "教务请求将通过校外通道访问。" : "连接成功后，教务请求将通过校外通道访问。"
        }
        return atrust.status.message
    }

    private var expiredCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 6) {
                Text("登录状态已失效").font(.headline)
                Text("教务会话已过期，本地缓存的课表 / 成绩 / 考试数据仍可离线查看。重新登录后将恢复在线同步。")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var formCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                TextField("学号", text: $username)
                    .keyboardType(.numberPad)
                    .textContentType(.username)
                    .accessibilityIdentifier("login-username")
                HStack {
                    Group {
                        if showPassword { TextField("密码", text: $password) }
                        else { SecureField("密码", text: $password) }
                    }
                    Button { showPassword.toggle() } label: { Image(systemName: showPassword ? "eye.slash" : "eye") }
                }
                HStack {
                    TextField("验证码", text: $captcha).keyboardType(.asciiCapable).accessibilityIdentifier("login-captcha")
                    Button {
                        Task { await app.refreshCaptcha() }
                    } label: {
                        if let image = app.captchaImage {
                            Image(uiImage: image).resizable().scaledToFit().frame(width: 96, height: 32)
                        } else {
                            Text(app.lastError.contains("验证码") ? "点击获取" : "正在获取验证码…")
                                .font(.caption)
                                .frame(width: 96, height: 32)
                        }
                    }
                    .accessibilityIdentifier("captcha-image")
                }
                Toggle("记住密码", isOn: $app.rememberPassword)
                if !error.isEmpty { Text(error).foregroundStyle(.red).font(.caption) }
                if !app.lastError.isEmpty { Text(app.lastError).foregroundStyle(.orange).font(.caption) }
                Button {
                    Task { await submit() }
                } label: {
                    Text(loading ? "正在登录..." : "登录").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(loading)
                .accessibilityIdentifier("login-submit")
            }
        }
        .onAppear {
            username = app.username
            if app.rememberPassword { password = app.savedPassword }
        }
    }

    private func submit() async {
        loading = true
        error = ""
        if app.isDemoMode == false && username == MockData.studentNumber {
            // keep live path unless demo button used
        }
        let message = await app.login(username: username, password: password, captcha: captcha)
        if let message { error = message }
        loading = false
    }

    private func startATrust() async {
        app.atrust.demoMode = true
        do {
            let outcome = try await atrust.beginLogin(username: casUser.isEmpty ? "demo" : casUser, password: casPassword.isEmpty ? "demo" : casPassword)
            switch outcome {
            case .needCaptcha(let data):
                atrustStep = .captcha
                if let data { app.atrustCaptchaImage = UIImage(data: data) }
                if !casCaptcha.isEmpty {
                    let next = try await atrust.submitPassword(captcha: casCaptcha)
                    await handle(next)
                }
            case .needSms:
                atrustStep = .sms
            case .fallbackBrowser:
                showBrowser = true
            case .done:
                atrustStep = .idle
            }
            if atrustStep == .sms && smsCode == MockData.smsCode {
                _ = try await atrust.submitSmsCode(smsCode)
            }
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func handle(_ outcome: ATrustLoginOutcome) async {
        switch outcome {
        case .needSms: atrustStep = .sms
        case .fallbackBrowser: showBrowser = true
        case .done: atrustStep = .idle
        case .needCaptcha: atrustStep = .captcha
        }
    }
}

struct ATrustBrowserView: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject var atrust: ATrustClient
    var body: some View {
        NavigationStack {
            WebContainerView(url: "https://atrust.hrbust.edu.cn/", title: "校外 aTrust", restrictCampusHosts: true)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("完成同步") {
                            atrust.completeBrowserSession(cookieHeader: "sid=browser-sid")
                            dismiss()
                        }
                    }
                }
        }
    }
}
