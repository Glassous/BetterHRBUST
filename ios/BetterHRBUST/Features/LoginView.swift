import SwiftUI
import WebKit
import UIKit

struct LoginView: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var atrust: ATrustClient
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.colorScheme) private var colorScheme
    @State private var username = ""
    @State private var password = ""
    @State private var captcha = ""
    @State private var showPassword = false
    @State private var loading = false
    @State private var error = ""
    @State private var customDraft = ""
    @State private var showBrowser = false
    @State private var atrustUser = ""
    @State private var atrustPass = ""
    @State private var atrustShowPass = false
    @State private var atrustCaptcha = ""
    @State private var atrustCaptchaImage: UIImage?
    @State private var atrustNeedCaptcha = false
    @State private var atrustNeedSms = false
    @State private var atrustMaskedPhone = ""
    @State private var atrustSmsCode = ""
    @State private var atrustSkipReAuth = true
    @State private var atrustBusy = false
    @State private var atrustTip = ""
    @State private var atrustError = ""

    var body: some View {
        NavigationStack {
            GeometryReader { geo in
                let reserved = geo.adaptiveReservedMetrics()
                let isShortLandscape = geo.size.height < 540 && geo.size.width > geo.size.height
                let useSplit = !isShortLandscape && (
                    (horizontalSizeClass == .regular && geo.size.width >= 720 && geo.size.height >= 540)
                        || reserved.hasActiveDivision
                )

                Group {
                    if isShortLandscape {
                        compactLandscapeLogin(
                            containerSize: geo.size,
                            leadingSafe: max(geo.safeAreaInsets.leading, reserved.leadingOcclusionInset),
                            trailingSafe: max(geo.safeAreaInsets.trailing, reserved.trailingOcclusionInset)
                        )
                    } else if useSplit {
                        AdaptiveSplitArrangement(
                            spacing: 0,
                            preferSideBySide: true,
                            preferNativeArrangement: false,
                            hasActiveDivision: reserved.hasActiveDivision,
                            secondaryLeadingWhenSideBySide: true
                        ) {
                            loginFormScroll(includeCompactHeader: false)
                        } secondary: {
                            brandShowcasePane(isCompactHeight: verticalSizeClass == .compact)
                        }
                    } else {
                        loginFormScroll(includeCompactHeader: true)
                    }
                }
            }
            .background(Color(.systemGroupedBackground))
            .toolbar(.hidden, for: .navigationBar)
            .task { await app.refreshCaptcha() }
        }
        .sheet(isPresented: $showBrowser) {
            ATrustBrowserView(onConnected: {
                Task { await app.refreshCaptcha() }
            })
        }
    }

    /// Keeps both primary actions ("登录" and "使用演示数据进入") comfortably above the fold
    /// on short landscape displays such as iPhone Duo closed landscape (678x466) and iPhone landscape.
    private func compactLandscapeLogin(containerSize: CGSize, leadingSafe: CGFloat, trailingSafe: CGFloat) -> some View {
        ScrollView {
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    Image("Mascot")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 34, height: 34)
                        .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                    VStack(alignment: .leading, spacing: 1) {
                        Text("BetterHRBUST")
                            .font(.headline.bold())
                        Text(L10n.t("哈尔滨理工大学教务在线", "HRBUST Academic Portal"))
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 8)
                    LanguagePickerMenu(compact: true)
                    Picker(L10n.t("连接方式", "Connection"), selection: Binding(get: { app.connectionMode }, set: { app.applyConnectionMode($0) })) {
                        ForEach(ConnectionMode.allCases) { mode in
                            Text(mode.title).tag(mode)
                        }
                    }
                    .pickerStyle(.segmented)
                    .id(app.effectiveLanguage)
                    .frame(maxWidth: 260)
                    .accessibilityIdentifier("connection-mode")
                }

                if app.connectionMode == .custom { customCard }
                if app.connectionMode == .atrust { atrustCard }
                if app.sessionExpired { expiredCard }

                HStack(alignment: .top, spacing: 12) {
                    GlassCard(padding: 12, cornerRadius: 18) {
                        VStack(alignment: .leading, spacing: 8) {
                            TextField(L10n.t("学号（例如 2401234567）", "Student ID (e.g. 2401234567)"), text: $username)
                                .keyboardType(.numberPad)
                                .textContentType(.username)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 9)
                                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                .accessibilityIdentifier("login-username")

                            HStack {
                                Group {
                                    if showPassword {
                                        TextField(L10n.t("密码", "Password"), text: $password)
                                    } else {
                                        SecureField(L10n.t("密码", "Password"), text: $password)
                                    }
                                }
                                Button {
                                    showPassword.toggle()
                                } label: {
                                    Image(systemName: showPassword ? "eye.slash" : "eye")
                                        .foregroundStyle(.secondary)
                                }
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 9)
                            .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                            HStack(spacing: 8) {
                                TextField(L10n.t("4 位验证码", "4-digit Captcha"), text: $captcha)
                                    .keyboardType(.asciiCapable)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 9)
                                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    .accessibilityIdentifier("login-captcha")
                                Button {
                                    Task { await app.refreshCaptcha() }
                                } label: {
                                    if let image = app.captchaImage {
                                        Image(uiImage: image)
                                            .resizable()
                                            .scaledToFit()
                                            .frame(width: 96, height: 36)
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    } else {
                                        Text(app.captchaFailed ? L10n.t("重试", "Retry") : L10n.t("获取中…", "Loading…"))
                                            .font(.caption2)
                                            .frame(width: 96, height: 36)
                                            .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    }
                                }
                                .accessibilityIdentifier("captcha-image")
                            }
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .onAppear {
                        if username.isEmpty { username = app.username }
                        if password.isEmpty && app.rememberPassword { password = app.savedPassword }
                    }

                    GlassCard(padding: 12, cornerRadius: 18) {
                        VStack(alignment: .leading, spacing: 10) {
                            Toggle(L10n.t("记住密码", "Remember Password"), isOn: $app.rememberPassword)
                                .tint(AppTheme.switchTint)
                                .font(.caption.weight(.medium))

                            if !error.isEmpty {
                                Label(error, systemImage: "xmark.circle.fill")
                                    .foregroundStyle(.red)
                                    .font(.caption2)
                                    .lineLimit(2)
                            }
                            if !app.lastError.isEmpty {
                                Label(app.lastError, systemImage: "exclamationmark.triangle.fill")
                                    .foregroundStyle(.orange)
                                    .font(.caption2)
                                    .lineLimit(2)
                            }

                            Button {
                                Task { await submit() }
                            } label: {
                                HStack(spacing: 6) {
                                    if loading { ProgressView().tint(.white).controlSize(.small) }
                                    Text(loading ? L10n.t("登录中...", "Signing In...") : L10n.t("登录", "Sign In"))
                                        .font(.subheadline.weight(.semibold))
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 4)
                            }
                            .buttonStyle(.borderedProminent)
                            .buttonBorderShape(.capsule)
                            .disabled(loading)
                            .accessibilityIdentifier("login-submit")

                            #if DEBUG
                            Button {
                                app.enterDemo(skipGuide: ProcessInfo.processInfo.arguments.contains("-skipGuide"))
                            } label: {
                                Text(L10n.t("使用演示数据进入", "Explore with Demo Data"))
                                    .font(.subheadline.weight(.medium))
                                    .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.bordered)
                            .buttonBorderShape(.capsule)
                            .accessibilityIdentifier("demo-login")

                            Text(L10n.t("演示模式使用本地样例数据，不登录真实教务。", "Demo mode uses local sample data and does not sign in."))
                                .font(.caption2)
                                .foregroundStyle(.secondary)
                                .lineLimit(2)
                            #endif
                        }
                    }
                    .frame(width: min(240, max(196, containerSize.width * 0.36)))
                }
            }
            .padding(.leading, 16 + leadingSafe)
            .padding(.trailing, 16 + trailingSafe)
            .padding(.vertical, 10)
            .frame(maxWidth: 760)
            .frame(maxWidth: .infinity)
        }
    }

    private func loginFormScroll(includeCompactHeader: Bool) -> some View {
        GeometryReader { formGeo in
            ScrollView {
                VStack(spacing: 16) {
                    HStack {
                        Spacer()
                        LanguagePickerMenu(compact: true)
                    }
                    if includeCompactHeader {
                        header
                    } else {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(L10n.t("登录教务在线", "Sign In to Academic Portal"))
                                .font(.title2.bold())
                            #if DEBUG
                            Text(L10n.t("支持校园网直连、校外 aTrust 通道及演示模式体验", "Supports Campus Direct, Off-Campus aTrust VPN, and Demo Mode"))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            #else
                            Text(L10n.t("支持校园网直连与校外 aTrust 通道", "Supports Campus Direct and Off-Campus aTrust VPN"))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                            #endif
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    modePicker
                    if app.connectionMode == .custom { customCard }
                    if app.connectionMode == .atrust { atrustCard }
                    if app.sessionExpired { expiredCard }
                    formCard
                    #if DEBUG
                    Button {
                        app.enterDemo(skipGuide: ProcessInfo.processInfo.arguments.contains("-skipGuide"))
                    } label: {
                        Text(L10n.t("使用演示数据进入", "Explore with Demo Data"))
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.bordered)
                    .controlSize(.large)
                    .accessibilityIdentifier("demo-login")
                    Text(L10n.t("演示模式使用本地样例数据，不会登录真实教务系统。", "Demo mode uses local sample data and will not sign in to the live portal."))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                    #endif
                    Spacer(minLength: 16)
                }
                .padding(20)
                .frame(maxWidth: 460)
                .frame(maxWidth: .infinity, minHeight: max(0, formGeo.size.height - 12))
            }
        }
    }

    private func brandShowcasePane(isCompactHeight: Bool) -> some View {
        ZStack(alignment: .bottomLeading) {
            ScenicLandscapeView(
                date: Date(),
                festival: FestivalTheme.current(date: Date()),
                vacation: nil,
                isDark: colorScheme == .dark,
                mascotBottomPadding: isCompactHeight ? 20 : 120
            )

            VStack(alignment: .leading, spacing: isCompactHeight ? 10 : 16) {
                Image("Mascot")
                    .resizable()
                    .scaledToFit()
                    .frame(width: isCompactHeight ? 52 : 72, height: isCompactHeight ? 52 : 72)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .shadow(color: .black.opacity(0.24), radius: 8, y: 4)

                VStack(alignment: .leading, spacing: 6) {
                    Text("BetterHRBUST")
                        .font(.system(size: isCompactHeight ? 30 : 38, weight: .bold))
                        .foregroundStyle(.white)
                    Text(L10n.t("哈尔滨理工大学教务在线 · 原生 SwiftUI 客户端", "HRBUST Academic Portal · Native SwiftUI Client"))
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.white.opacity(0.88))
                }
                .shadow(color: .black.opacity(0.28), radius: 6, y: 2)

                if !isCompactHeight {
                    VStack(alignment: .leading, spacing: 8) {
                        showcaseFeature(icon: "calendar", text: L10n.t("周 / 日 / 课表多视图与临时调课", "Week & day schedule views with rescheduling"))
                        showcaseFeature(icon: "chart.bar.doc.horizontal.fill", text: L10n.t("GPA、学位绩点与推免自检算法", "GPA (5.0 Scale), Degree GPA & recommendation check"))
                        showcaseFeature(icon: "sparkles", text: L10n.t("aTrust 校外直连与本地教务 AI 助手", "Off-Campus aTrust VPN & local AI assistant"))
                    }
                    .padding(14)
                    .background(.black.opacity(0.24), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
            }
            .padding(isCompactHeight ? 20 : 32)
        }
        .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
        .padding(16)
    }

    private func showcaseFeature(icon: String, text: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: icon)
                .font(.caption.weight(.semibold))
                .foregroundStyle(.white)
                .frame(width: 22)
            Text(text)
                .font(.caption.weight(.medium))
                .foregroundStyle(.white.opacity(0.92))
        }
    }

    private var header: some View {
        VStack(spacing: 10) {
            Image("Mascot")
                .resizable()
                .scaledToFit()
                .frame(width: 68, height: 68)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            Text("BetterHRBUST")
                .font(.largeTitle.bold())
            Text(L10n.t("哈尔滨理工大学教务在线", "Harbin University of Science and Technology (HRBUST)"))
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(.bottom, 4)
    }

    private var modePicker: some View {
        VStack(alignment: .leading, spacing: 8) {
            Picker(L10n.t("连接方式", "Connection Mode"), selection: Binding(get: { app.connectionMode }, set: { app.applyConnectionMode($0) })) {
                ForEach(ConnectionMode.allCases) { mode in
                    Text(mode.title).tag(mode)
                }
            }
            .pickerStyle(.segmented)
            .id(app.effectiveLanguage)
            .accessibilityIdentifier("connection-mode")

            if app.username.isEmpty && app.connectionMode == .direct && !app.sessionExpired {
                Text(L10n.t("首次登录需要校园网或校外 aTrust。校内可直接登录；校外请在上方切换到「校外 aTrust」。", "First sign-in requires campus network or Off-Campus aTrust VPN. Switch to \"Off-Campus aTrust VPN\" above when off campus."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var customCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.t("自定义教务根地址", "Custom Portal Base URL")).font(.headline)
                TextField("https://example.edu.cn/academic/", text: $customDraft)
                    .textInputAutocapitalization(.never)
                    .keyboardType(.URL)
                    .autocorrectionDisabled()
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                Button(L10n.t("应用地址", "Apply URL")) {
                    app.customBaseUrl = customDraft
                    if let message = app.applyCustomBaseUrl() { error = message }
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.small)
            }
        }
        .onAppear { customDraft = app.customBaseUrl }
    }

    private var atrustCard: some View {
        GlassCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(atrust.status.connected ? L10n.t("校外 aTrust 已连接", "Off-Campus aTrust VPN Connected") : L10n.t("校外 aTrust 未连接", "Off-Campus aTrust VPN Disconnected"))
                        .font(.headline)
                    Spacer()
                    StatusPill(text: atrust.status.connected ? L10n.t("已连接", "Connected") : L10n.t("未连接", "Disconnected"), color: atrust.status.connected ? AppTheme.emerald : .orange)
                }
                Text(atrustStatusDetail)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                if atrust.status.connected {
                    HStack(spacing: 8) {
                        Button(L10n.t("检测", "Check")) { Task { _ = await atrust.checkOnline() } }
                            .buttonStyle(.bordered)
                        Button(L10n.t("断开", "Disconnect")) {
                            Task {
                                await atrust.logout()
                                resetATrustForm()
                            }
                        }
                            .buttonStyle(.bordered)
                            .foregroundStyle(.red)
                        Spacer()
                    }
                    .font(.caption.weight(.semibold))
                } else if atrustNeedSms {
                    Text(atrustMaskedPhone.isEmpty ? L10n.t("请获取并输入统一身份认证短信验证码", "Request and enter your SSO SMS verification code") : (L10n.isEnglish ? "Request an SMS code sent to \(atrustMaskedPhone)" : "请向绑定手机 \(atrustMaskedPhone) 获取短信验证码"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    HStack(spacing: 8) {
                        TextField(L10n.t("6 位短信验证码", "6-digit SMS Code"), text: $atrustSmsCode)
                            .keyboardType(.numberPad)
                            .padding(10)
                            .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        Button(L10n.t("发送短信", "Send SMS")) {
                            Task { await sendATrustSms() }
                        }
                        .buttonStyle(.bordered)
                        .disabled(atrustBusy)
                    }
                    Toggle(L10n.t("短期内免重复短信验证", "Skip repeated SMS checks briefly"), isOn: $atrustSkipReAuth)
                        .tint(AppTheme.switchTint)
                        .font(.caption)
                    HStack(spacing: 8) {
                        Button {
                            Task { await verifyATrustSms() }
                        } label: {
                            HStack(spacing: 6) {
                                if atrustBusy { ProgressView().tint(.white).controlSize(.small) }
                                Text(atrustBusy ? L10n.t("校验中…", "Verifying…") : L10n.t("完成验证", "Verify"))
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .buttonBorderShape(.capsule)
                        .disabled(atrustBusy || atrustSmsCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

                        Button(L10n.t("返回", "Back")) {
                            atrustNeedSms = false
                            atrustSmsCode = ""
                            atrustError = ""
                        }
                        .buttonStyle(.bordered)
                        .disabled(atrustBusy)
                    }
                } else {
                    TextField(L10n.t("统一身份认证学工号", "SSO Student/Staff ID"), text: $atrustUser)
                        .keyboardType(.asciiCapable)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(10)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                    HStack {
                        Group {
                            if atrustShowPass {
                                TextField(L10n.t("统一身份认证密码", "SSO Password"), text: $atrustPass)
                            } else {
                                SecureField(L10n.t("统一身份认证密码", "SSO Password"), text: $atrustPass)
                            }
                        }
                        Button { atrustShowPass.toggle() } label: {
                            Image(systemName: atrustShowPass ? "eye.slash" : "eye")
                                .foregroundStyle(.secondary)
                        }
                    }
                    .padding(10)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                    if atrustNeedCaptcha {
                        HStack(spacing: 8) {
                            TextField(L10n.t("认证验证码", "SSO Captcha"), text: $atrustCaptcha)
                                .keyboardType(.asciiCapable)
                                .padding(10)
                                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                            Button {
                                Task { await refreshATrustCaptcha() }
                            } label: {
                                if let img = atrustCaptchaImage {
                                    Image(uiImage: img)
                                        .resizable()
                                        .scaledToFit()
                                        .frame(width: 96, height: 38)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                } else {
                                    Text(L10n.t("刷新", "Refresh"))
                                        .font(.caption)
                                        .frame(width: 96, height: 38)
                                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                                }
                            }
                        }
                    }

                    HStack(spacing: 8) {
                        Button {
                            Task { await submitATrustLogin() }
                        } label: {
                            HStack(spacing: 6) {
                                if atrustBusy { ProgressView().tint(.white).controlSize(.small) }
                                Text(atrustBusy ? L10n.t("连接中…", "Connecting…") : L10n.t("连接 aTrust", "Connect aTrust"))
                            }
                            .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.borderedProminent)
                        .buttonBorderShape(.capsule)
                        .disabled(atrustBusy)

                        Button {
                            showBrowser = true
                        } label: {
                            Label(L10n.t("浏览器", "Browser"), systemImage: "safari")
                        }
                        .buttonStyle(.bordered)
                        .buttonBorderShape(.capsule)
                        .disabled(atrustBusy)
                    }
                }
                if !atrustTip.isEmpty {
                    Text(atrustTip)
                        .font(.caption)
                        .foregroundStyle(AppTheme.emerald)
                }
                if !atrustError.isEmpty {
                    Text(atrustError)
                        .font(.caption)
                        .foregroundStyle(.red)
                }
            }
        }
        .onAppear {
            if atrustUser.isEmpty { atrustUser = username.isEmpty ? app.username : username }
        }
        .accessibilityIdentifier("atrust-card")
    }

    private func resetATrustForm() {
        atrustPass = ""
        atrustCaptcha = ""
        atrustCaptchaImage = nil
        atrustNeedCaptcha = false
        atrustNeedSms = false
        atrustSmsCode = ""
        atrustTip = ""
        atrustError = ""
    }

    private func handleATrustOutcome(_ outcome: ATrustLoginOutcome) async {
        switch outcome {
        case .done:
            resetATrustForm()
            atrustTip = L10n.t("校外 aTrust 已连接", "Off-Campus aTrust VPN Connected")
            await app.refreshCaptcha()
        case .needCaptcha(let data, let msg):
            atrustNeedCaptcha = true
            atrustCaptcha = ""
            atrustCaptchaImage = data.flatMap { UIImage(data: $0) }
            atrustError = msg
        case .needSms(let phone, let msg):
            atrustNeedCaptcha = false
            atrustNeedSms = true
            atrustMaskedPhone = phone
            atrustSmsCode = ""
            atrustTip = msg
            atrustError = ""
        case .fallbackBrowser(let reason):
            atrustError = reason
            showBrowser = true
        }
    }

    private func submitATrustLogin() async {
        atrustBusy = true
        atrustError = ""
        atrustTip = ""
        defer { atrustBusy = false }
        do {
            let outcome = try await atrust.submitPassword(username: atrustUser, password: atrustPass, captcha: atrustCaptcha)
            await handleATrustOutcome(outcome)
        } catch {
            atrustError = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func refreshATrustCaptcha() async {
        do {
            let data = try await atrust.fetchCasCaptcha()
            atrustCaptchaImage = UIImage(data: data)
            atrustCaptcha = ""
        } catch {
            atrustError = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func sendATrustSms() async {
        atrustBusy = true
        atrustError = ""
        defer { atrustBusy = false }
        do {
            let res = try await atrust.sendSmsCode()
            if !res.mobile.isEmpty { atrustMaskedPhone = res.mobile }
            atrustTip = res.message
        } catch {
            atrustError = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    private func verifyATrustSms() async {
        atrustBusy = true
        atrustError = ""
        defer { atrustBusy = false }
        do {
            let outcome = try await atrust.submitSmsCode(atrustSmsCode, skipTmpReAuth: atrustSkipReAuth)
            await handleATrustOutcome(outcome)
        } catch {
            atrustError = (error as? AcademicError)?.errorDescription ?? error.localizedDescription
        }
    }

    private var atrustStatusDetail: String {
        let fallback = atrust.status.connected
            ? ["校外 aTrust 已连接", "Off-Campus aTrust VPN connected"]
            : ["校外 aTrust 未连接", "Off-Campus aTrust VPN disconnected"]
        if fallback.contains(atrust.status.message) {
            return atrust.status.connected ? L10n.t("教务请求将通过校外通道访问。", "Academic requests will route through aTrust.") : L10n.t("连接成功后，教务请求将通过校外通道访问。", "Once connected, academic requests will route through aTrust.")
        }
        return atrust.status.message
    }

    private var expiredCard: some View {
        TintedCard(tint: AppTheme.amber, padding: 14, cornerRadius: 18) {
            VStack(alignment: .leading, spacing: 4) {
                Label(L10n.t("登录状态已失效", "Session Expired"), systemImage: "exclamationmark.triangle.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(AppTheme.amber)
                Text(L10n.t("教务会话已过期，本地缓存仍可离线查看。重新登录后将恢复在线同步。", "Your Academic Portal session has expired. Offline Cache remains readable. Sign in again to resume syncing."))
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
    }

    private var formCard: some View {
        GlassCard(padding: 16) {
            VStack(alignment: .leading, spacing: 12) {
                TextField(L10n.t("学号（例如 2401234567）", "Student ID (e.g. 2401234567)"), text: $username)
                    .keyboardType(.numberPad)
                    .textContentType(.username)
                    .padding(12)
                    .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .accessibilityIdentifier("login-username")

                HStack {
                    Group {
                        if showPassword {
                            TextField(L10n.t("密码", "Password"), text: $password)
                        } else {
                            SecureField(L10n.t("密码", "Password"), text: $password)
                        }
                    }
                    Button {
                        showPassword.toggle()
                    } label: {
                        Image(systemName: showPassword ? "eye.slash" : "eye")
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(12)
                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                HStack(spacing: 10) {
                    TextField(L10n.t("4 位验证码", "4-digit Captcha"), text: $captcha)
                        .keyboardType(.asciiCapable)
                        .padding(12)
                        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        .accessibilityIdentifier("login-captcha")
                    Button {
                        Task { await app.refreshCaptcha() }
                    } label: {
                        if let image = app.captchaImage {
                            Image(uiImage: image)
                                .resizable()
                                .scaledToFit()
                                .frame(width: 108, height: 42)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        } else {
                            Text(app.captchaFailed ? L10n.t("点击重试", "Tap to Retry") : L10n.t("获取中…", "Loading…"))
                                .font(.caption)
                                .frame(width: 108, height: 42)
                                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }
                    }
                    .accessibilityIdentifier("captcha-image")
                }

                Toggle(L10n.t("记住密码（保存在 Keychain）", "Remember Password (Keychain)"), isOn: $app.rememberPassword)
                    .tint(AppTheme.switchTint)
                    .font(.subheadline)

                if !error.isEmpty {
                    Label(error, systemImage: "xmark.circle.fill")
                        .foregroundStyle(.red)
                        .font(.caption)
                }
                if !app.lastError.isEmpty {
                    Label(app.lastError, systemImage: "exclamationmark.triangle.fill")
                        .foregroundStyle(.orange)
                        .font(.caption)
                }

                Button {
                    Task { await submit() }
                } label: {
                    HStack(spacing: 8) {
                        if loading { ProgressView().tint(.white).controlSize(.small) }
                        Text(loading ? L10n.t("正在登录...", "Signing In...") : L10n.t("登录", "Sign In"))
                            .font(.headline)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .disabled(loading)
                .accessibilityIdentifier("login-submit")
            }
        }
        .onAppear {
            if username.isEmpty { username = app.username }
            if password.isEmpty && app.rememberPassword { password = app.savedPassword }
        }
    }

    private func submit() async {
        loading = true
        error = ""
        let message = await app.login(username: username, password: password, captcha: captcha)
        if let message { error = message }
        loading = false
    }
}

struct ATrustBrowserView: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject var atrust: ATrustClient
    var onConnected: (() -> Void)? = nil

    @State private var syncHint: String?
    @State private var syncing = false
    @State private var requestSyncTick = 0

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if let syncHint, !syncHint.isEmpty {
                    Text(syncHint)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 6)
                        .background(Color(.secondarySystemBackground))
                }
                ATrustWebView(
                    atrust: atrust,
                    syncRequestTick: requestSyncTick,
                    onHint: { syncHint = $0 },
                    onConnected: {
                        onConnected?()
                        dismiss()
                    }
                )
                .ignoresSafeArea(edges: .bottom)
            }
            .navigationTitle(L10n.t("浏览器登录 aTrust", "Sign in to aTrust"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L10n.t("关闭", "Close")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(syncing ? L10n.t("校验中…", "Verifying…") : L10n.t("完成同步", "Done & Sync")) {
                        requestSyncTick += 1
                    }
                    .disabled(syncing)
                }
            }
        }
        .adaptiveSheetSizing(.page)
    }
}

private struct ATrustWebView: UIViewRepresentable {
    let atrust: ATrustClient
    let syncRequestTick: Int
    let onHint: (String?) -> Void
    let onConnected: () -> Void

    func makeCoordinator() -> Coordinator {
        Coordinator(atrust: atrust, onHint: onHint, onConnected: onConnected)
    }

    func makeUIView(context: Context) -> WKWebView {
        let webView = WKWebView()
        webView.navigationDelegate = context.coordinator
        context.coordinator.webView = webView
        if let url = URL(string: ATrustClient.directCasLoginUrl()) {
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        if context.coordinator.lastHandledSyncTick != syncRequestTick {
            context.coordinator.lastHandledSyncTick = syncRequestTick
            context.coordinator.syncCookies(auto: false)
        }
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        let atrust: ATrustClient
        let onHint: (String?) -> Void
        let onConnected: () -> Void
        weak var webView: WKWebView?
        var autoOpenedProxy = false
        var syncing = false
        var lastHandledSyncTick = 0

        init(atrust: ATrustClient, onHint: @escaping (String?) -> Void, onConnected: @escaping () -> Void) {
            self.atrust = atrust
            self.onHint = onHint
            self.onConnected = onConnected
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.allow)
                return
            }
            if let rewritten = ATrustClient.rewriteWebViewAuthUrl(url.absoluteString),
               let next = URL(string: rewritten),
               rewritten != url.absoluteString {
                decisionHandler(.cancel)
                webView.load(URLRequest(url: next))
                return
            }
            if let host = url.host?.lowercased(), !ATrustClient.isAllowedInAppHost(host) {
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            let current = webView.url?.absoluteString ?? ""
            let lower = current.lowercased()
            if lower.contains("auth.hrbust.edu.cn/authserver/login") &&
                !lower.contains("/reauthcheck/") &&
                !lower.contains("/dynamiccode/") {
                webView.evaluateJavaScript(Self.casAutoFillJS, completionHandler: nil)
            }
            // shortcut.html 是 aTrust 执行 reportEnv / authCheck 握手的过渡页，绝不能提前打断跳转
            let isPortalWorkbench = lower.contains("/portal/") &&
                !lower.contains("login") &&
                !lower.contains("shortcut.html")
            let isProxy = webView.url?.host?.lowercased() == URL(string: ATrustClient.webProxyBase)?.host?.lowercased()
            if isProxy {
                syncCookies(auto: true)
            } else if isPortalWorkbench && !autoOpenedProxy {
                autoOpenedProxy = true
                DispatchQueue.main.async { self.onHint(L10n.t("正在自动进入教务在线获取访问通票…", "Opening Academic Portal to retrieve access token…")) }
                if let target = URL(string: ATrustClient.webProxyBase) {
                    webView.load(URLRequest(url: target))
                }
            }
        }

        private static let casAutoFillJS = """
        (function(){
          if (window.__bh_autofill_installed) return;
          window.__bh_autofill_installed = true;
          var KEY = 'bh_cas_saved_v1';
          function load(){
            try { return JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch(e){ return {}; }
          }
          function save(patch){
            try {
              var cur = load();
              for (var k in patch) { if (patch[k]) cur[k] = patch[k]; }
              localStorage.setItem(KEY, JSON.stringify(cur));
            } catch(e){}
          }
          function setVal(el, v){
            if (!el || !v || el.value) return;
            var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
            if (setter && setter.set) setter.set.call(el, v); else el.value = v;
            el.dispatchEvent(new Event('input', { bubbles: true }));
            el.dispatchEvent(new Event('change', { bubbles: true }));
          }
          var root = document.querySelector('#pwdFromId, #casLoginForm');
          if (!root) return;
          var userSel = '#username, input[name="username"], input[name="userName"]';
          var passSel = '#password, input[type="password"]';
          function fill(){
            var d = load();
            setVal(root.querySelector(userSel), d.u);
            setVal(root.querySelector(passSel), d.p);
          }
          function capture(){
            var u = root.querySelector(userSel);
            var p = root.querySelector(passSel);
            save({ u: u && u.value ? u.value.trim() : '', p: p && p.value ? p.value : '' });
          }
          fill();
          setTimeout(fill, 400);
          setTimeout(fill, 1200);
          document.addEventListener('change', capture, true);
          document.addEventListener('submit', capture, true);
          document.addEventListener('click', function(ev){
            var t = ev.target;
            if (t && (t.type === 'submit' || t.tagName === 'BUTTON' || t.tagName === 'A')) capture();
          }, true);
        })();
        """

        func syncCookies(auto: Bool) {
            guard !syncing else { return }
            syncing = true
            if !auto {
                DispatchQueue.main.async { self.onHint(L10n.t("正在校验 aTrust 会话…", "Verifying aTrust session…")) }
            }
            WKWebsiteDataStore.default().httpCookieStore.getAllCookies { [weak self] allCookies in
                guard let self else { return }
                let imported = self.atrust.importBrowserCookies(allCookies)
                Task { @MainActor in
                    defer { self.syncing = false }
                    if imported && self.atrust.hasWebProxyToken() {
                        let online = await self.atrust.checkOnline()
                        if online {
                            self.onConnected()
                            return
                        }
                    }
                    let current = self.webView?.url?.absoluteString.lowercased() ?? ""
                    let onWorkbench = current.contains("/portal/") && !current.contains("login") && !current.contains("shortcut.html")
                    if !auto && onWorkbench && !self.autoOpenedProxy {
                        self.autoOpenedProxy = true
                        self.onHint(L10n.t("正在自动进入教务在线获取访问通票…", "Opening Academic Portal to retrieve access token…"))
                        if let target = URL(string: ATrustClient.webProxyBase) {
                            self.webView?.load(URLRequest(url: target))
                        }
                    } else if !auto {
                        self.onHint(L10n.t("尚未检测到有效 aTrust 通票，请先完成登录", "No valid aTrust token detected yet. Please complete sign-in first."))
                    }
                }
            }
        }
    }
}
