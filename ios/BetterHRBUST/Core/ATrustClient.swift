import CommonCrypto
import Foundation
import UIKit

struct ATrustStatus: Equatable {
    var connected: Bool = false
    var message: String = L10n.t("校外 aTrust 未连接", "Off-Campus aTrust VPN disconnected")
}

enum ATrustLoginOutcome {
    case needCaptcha(Data?, String)
    case needSms(maskedPhone: String, message: String)
    case fallbackBrowser(String)
    case done
}

/// 校外 aTrust 2.0 零信任网关客户端：
/// 支持原生直连 HTTPS 统一身份认证（账密 + 图形验证码 + 短信二次验证），并保留内置浏览器兜底与 Cookie 同步。
final class ATrustClient: ObservableObject {
    static let portalHost = "atrust.hrbust.edu.cn"
    static let casHost = "auth.hrbust.edu.cn"
    static let portalBase = "https://atrust.hrbust.edu.cn"
    static let casBase = "https://auth.hrbust.edu.cn"
    static let webProxyBase = AcademicHttpClient.atrustBase
    static let sfDomain = "cas98874"
    static let clientQuery = "clientType=SDPBrowserClient&platform=Windows&lang=zh-CN"
    private static let aesChars = Array("ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678")
    private static let userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
    private static let gatewayCookieNames: Set<String> = [
        "sid",
        "sid.sig",
        "sid-legacy",
        "sid-legacy.sig",
        "sdp_user_token",
        "straceid",
        "straceid.sig",
        "sdp_limit_auth_tag",
        "sdp_limit_auth_tag.sig",
        "csrftoken",
        "sdp_app_token",
        "sdp_csrf_token",
        "online"
    ]

    let cookies = CookieBox()
    private let casCookies = CookieBox()
    @Published var status = ATrustStatus()
    #if DEBUG
    var demoMode = false
    #endif

    private var challengeSalt = ""
    private var challengeExecution = ""
    private var challengeLt = ""
    private var challengeLoginUrl = ""
    private var challengeServiceUrl = ""
    private var pendingUsername = ""
    private var pendingPassword = ""

    private var mfaService = ""
    private var mfaReAuthType = "3"
    private var mfaIsMultifactor = ""
    private var mfaIsSleepAccount = ""
    private var mfaAuthCodeTypeName = "reAuthDynamicCodeType"
    private var mfaViewUrl = ""
    private var mfaExecution = ""
    private var mfaLt = ""
    private var mfaMaskedPhone = ""

    private let redirectDelegate = NoRedirectSessionDelegate()
    private let session: URLSession

    init(configuration config: URLSessionConfiguration = .ephemeral) {
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        session = URLSession(configuration: config, delegate: redirectDelegate, delegateQueue: nil)
    }

    deinit {
        session.invalidateAndCancel()
    }

    static func isATrustHost(_ host: String) -> Bool {
        let normalized = host.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return normalized == portalHost || normalized.hasSuffix(".\(portalHost)")
    }

    static func isGatewayCookieName(_ name: String) -> Bool {
        gatewayCookieNames.contains(name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }

    static func effectivePort(_ url: URL) -> Int {
        if let port = url.port { return port }
        return url.scheme?.lowercased() == "https" ? 443 : 80
    }

    static func effectiveAuthority(_ url: URL) -> String {
        "\((url.host ?? "").lowercased()):\(effectivePort(url))"
    }

    static func isATrustPortalUrl(_ url: URL, portalBase: String = portalBase) -> Bool {
        if url.host?.lowercased() == portalHost { return true }
        guard let portal = URL(string: portalBase.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            return false
        }
        return effectiveAuthority(url) == effectiveAuthority(portal)
    }

    static func isATrustVerifyUrl(_ url: URL, portalBase: String = portalBase) -> Bool {
        guard isATrustPortalUrl(url, portalBase: portalBase) else { return false }
        return url.path.lowercased().hasPrefix("/controller/v1/public/verify")
    }

    static func isATrustLoginRedirect(_ url: URL, portalBase: String = portalBase, casBase: String = casBase) -> Bool {
        let host = (url.host ?? "").lowercased()
        let path = url.path.lowercased()
        if let cas = URL(string: casBase.trimmingCharacters(in: .whitespacesAndNewlines)),
           effectiveAuthority(url) == effectiveAuthority(cas) {
            if path.contains("/authserver/login") || path.contains("/reauthcheck/") {
                return true
            }
        }
        if host == casHost && path.contains("/authserver/") {
            return true
        }
        guard isATrustPortalUrl(url, portalBase: portalBase) else { return false }
        if path.hasPrefix("/portal/shortcut.html") {
            let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems ?? []
            let dest = items.first(where: { $0.name == "dest" })?.value?.lowercased() ?? ""
            if dest.contains("login") { return true }
            let appUrl = items.first(where: { $0.name == "appUrl" })?.value ?? ""
            let source = items.first(where: { $0.name == "source" })?.value ?? ""
            if !appUrl.isEmpty && source.isEmpty { return true }
        }
        return path == "/portal" ||
            path == "/portal/" ||
            path.hasPrefix("/portal/index.html") ||
            path.hasPrefix("/passport/v1/auth/cas")
    }

    static func extractVerifyJsRedirect(html: String, currentUrl: URL) -> URL? {
        guard html.utf8.count <= 32768, html.lowercased().contains("locationurl") else { return nil }
        guard let raw = html.firstMatch(#"\bvar\s+locationUrl\s*=\s*["']([^"']+)["']"#), !raw.isEmpty else { return nil }
        guard let resolved = URL(string: raw, relativeTo: currentUrl)?.absoluteURL else { return nil }
        return isATrustVerifyUrl(resolved) ? resolved : nil
    }

    static func looksLikeATrustPortalHtml(_ html: String) -> Bool {
        if html.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return false }
        // 教务原生登录页不属于 aTrust 门户壳
        if html.range(of: "j_acegi_security_check", options: .caseInsensitive) != nil { return false }
        let lower = html.lowercased()
        return lower.contains("/portal/#!/login") ||
            lower.contains("sdpbrowserclient") ||
            lower.contains("passport/v1/public/authconfig") ||
            lower.contains("shortcut_main.js") ||
            lower.contains("shortcut_api.js") ||
            (lower.contains("atrust") && (lower.contains("portal") || lower.contains("sangfor") || lower.contains("深信服"))) ||
            (lower.contains("pwdencryptsalt") && lower.contains("authserver"))
    }

    static func isAllowedInAppHost(_ host: String) -> Bool {
        host == "hrbust.edu.cn" || host.hasSuffix(".hrbust.edu.cn")
    }

    static func directCasLoginUrl(sfDomainOverride: String? = nil) -> String {
        let domain = (sfDomainOverride?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false)
            ? sfDomainOverride!.trimmingCharacters(in: .whitespacesAndNewlines)
            : sfDomain
        let service = "\(portalBase):443/passport/v1/auth/cas?sfDomain=\(domain)"
        let encoded = service.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? service
        return "\(casBase)/authserver/login?service=\(encoded)"
    }

    static func rewriteWebViewAuthUrl(_ rawUrl: String) -> String? {
        guard let url = URL(string: rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)),
              let host = url.host?.lowercased(),
              let portalHost = URL(string: portalBase)?.host?.lowercased(),
              let casHost = URL(string: casBase)?.host?.lowercased() else {
            return nil
        }
        let path = url.path
        let lowerPath = path.lowercased()
        if lowerPath.contains("/reauthcheck/") || lowerPath.contains("/dynamiccode/") {
            return nil
        }
        let isAuthServer = lowerPath == "/authserver" || lowerPath.hasPrefix("/authserver/")
        if host == portalHost && lowerPath == "/passport/v1/public/caslogin" {
            let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems
            let sf = items?.first(where: { $0.name == "sfDomain" })?.value?.trimmingCharacters(in: .whitespacesAndNewlines)
            return directCasLoginUrl(sfDomainOverride: sf)
        }
        if isATrustHost(host) && isAuthServer {
            let query = url.query.map { "?\($0)" } ?? ""
            return "\(casBase)\(path)\(query)"
        }
        if host == casHost && url.scheme?.lowercased() == "http" && isAuthServer {
            let query = url.query.map { "?\($0)" } ?? ""
            return "\(casBase)\(path)\(query)"
        }
        return nil
    }

    static func encryptCasPassword(password: String, salt: String) throws -> String {
        let keyStr = salt.trimmingCharacters(in: .whitespacesAndNewlines)
        if keyStr.isEmpty { throw AcademicError.message(L10n.t("统一身份认证加密盐为空，拒绝以明文提交密码", "CAS encryption salt is empty; refusing to submit the password in plaintext")) }
        let keyBytes = Array(keyStr.utf8)
        guard [16, 24, 32].contains(keyBytes.count) else {
            throw AcademicError.message(L10n.t("统一身份认证加密盐长度异常（\(keyBytes.count) 字节）", "CAS encryption salt length is invalid (\(keyBytes.count) bytes)"))
        }
        let prefix = randomAesString(64)
        let ivStr = randomAesString(16)
        let plain = Array((prefix + password).utf8)
        let iv = Array(ivStr.utf8)
        var out = [UInt8](repeating: 0, count: plain.count + kCCBlockSizeAES128)
        var outLen = 0
        let status = CCCrypt(
            CCOperation(kCCEncrypt),
            CCAlgorithm(kCCAlgorithmAES),
            CCOptions(kCCOptionPKCS7Padding),
            keyBytes, keyBytes.count,
            iv,
            plain, plain.count,
            &out, out.count,
            &outLen
        )
        guard status == kCCSuccess else { throw AcademicError.message(L10n.t("统一身份认证密码加密失败", "CAS password encryption failed")) }
        return Data(out.prefix(outLen)).base64EncodedString()
    }

    func hasWebProxyToken() -> Bool {
        guard let url = URL(string: Self.webProxyBase) else { return false }
        return cookies.matchingCookies(for: url).contains { $0.name == "sdp_user_token" && !$0.value.isEmpty }
    }

    func snapshotLocalStatus() {
        // 仅在持有有效 sdp_user_token 通票时判定为已连接，避免残留未完成 sid 误报“已连接”。
        let connected = hasWebProxyToken()
        status = ATrustStatus(connected: connected, message: connected ? L10n.t("校外 aTrust 已连接", "Off-Campus aTrust VPN connected") : L10n.t("校外 aTrust 未连接", "Off-Campus aTrust VPN disconnected"))
    }

    func markDisconnected(_ reason: String = L10n.t("校外 aTrust 会话已过期，请重新连接", "Off-Campus aTrust VPN session expired. Please reconnect.")) {
        cookies.clear()
        casCookies.clear()
        resetNativeChallenge()
        status = ATrustStatus(connected: false, message: reason)
    }

    func resetNativeChallenge() {
        challengeSalt = ""
        challengeExecution = ""
        challengeLt = ""
        challengeLoginUrl = ""
        challengeServiceUrl = ""
        mfaService = ""
        mfaReAuthType = "3"
        mfaIsMultifactor = ""
        mfaIsSleepAccount = ""
        mfaAuthCodeTypeName = "reAuthDynamicCodeType"
        mfaViewUrl = ""
        mfaExecution = ""
        mfaLt = ""
        mfaMaskedPhone = ""
    }

    func submitPassword(username: String, password: String, captcha: String = "") async throws -> ATrustLoginOutcome {
        let user = username.trimmingCharacters(in: .whitespacesAndNewlines)
        if user.isEmpty { throw AcademicError.message(L10n.t("请输入统一身份认证学工号", "Please enter your CAS student/staff ID")) }
        if password.isEmpty { throw AcademicError.message(L10n.t("请输入统一身份认证密码", "Please enter your CAS password")) }
        pendingUsername = user
        pendingPassword = password
        #if DEBUG
        if demoMode {
            let trimmed = captcha.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                return .needCaptcha(DemoCaptcha.image(code: "2468"), L10n.t("统一身份认证需要输入图片验证码", "CAS requires an image verification code"))
            }
            if trimmed != "2468" {
                throw AcademicError.message(L10n.t("认证验证码错误", "Incorrect verification code"))
            }
            mfaMaskedPhone = "138****5678"
            return .needSms(maskedPhone: mfaMaskedPhone, message: L10n.t("统一身份认证要求短信验证码二次验证", "CAS requires SMS verification"))
        }
        #endif

        if challengeExecution.isEmpty || challengeSalt.isEmpty || challengeLoginUrl.isEmpty {
            if let directOutcome = try await loadCasChallenge(username: user) {
                return directOutcome
            }
        }
        let trimmedCaptcha = captcha.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedCaptcha.isEmpty, let img = try await fetchCasCaptchaIfNeeded(username: user) {
            return .needCaptcha(img, L10n.t("统一身份认证需要输入图片验证码", "CAS requires an image verification code"))
        }

        let encrypted = try Self.encryptCasPassword(password: password, salt: challengeSalt)
        let fields: [String: String] = [
            "username": user,
            "password": encrypted,
            "captcha": trimmedCaptcha,
            "_eventId": "submit",
            "cllt": "userNameLogin",
            "dllt": "generalLogin",
            "lt": challengeLt,
            "execution": challengeExecution
        ]
        guard let postUrl = URL(string: challengeLoginUrl) else {
            throw AcademicError.message(L10n.t("统一身份认证登录地址无效", "CAS sign-in URL is invalid"))
        }
        let (data, http) = try await rawRequest(
            url: postUrl,
            method: "POST",
            body: form(fields),
            contentType: "application/x-www-form-urlencoded",
            extraHeaders: ["Origin": Self.casBase, "Referer": challengeLoginUrl],
            useStagingJar: true
        )
        if [301, 302, 303, 307, 308].contains(http.statusCode),
           let location = http.value(forHTTPHeaderField: "Location"), !location.isEmpty {
            return try await followCasRedirect(baseUrl: postUrl, location: location, username: user)
        }

        let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: .utf8)
        parseCasLoginHtml(html, serviceUrl: challengeServiceUrl, loginUrl: challengeLoginUrl)
        let tip = extractCasErrorTip(html)
        if tip.contains("验证码") {
            let img = try? await fetchCasCaptcha()
            return .needCaptcha(img, tip.isEmpty ? L10n.t("统一身份认证需要输入图片验证码", "CAS requires an image verification code") : tip)
        }
        if let img = try? await fetchCasCaptchaIfNeeded(username: user) {
            return .needCaptcha(img, tip.isEmpty ? L10n.t("统一身份认证需要输入图片验证码", "CAS requires an image verification code") : tip)
        }
        throw AcademicError.message(tip.isEmpty ? L10n.t("统一身份认证登录失败（HTTP \(http.statusCode)），请检查学工号与密码", "CAS sign-in failed (HTTP \(http.statusCode)). Check your student/staff ID and password.") : tip)
    }

    func fetchCasCaptcha() async throws -> Data {
        #if DEBUG
        if demoMode { return DemoCaptcha.image(code: "2468") }
        #endif
        let endpoint = URL(string: "\(Self.casBase)/authserver/getCaptcha.htl?_t=\(Int(Date().timeIntervalSince1970 * 1000))")!
        let (data, http) = try await rawRequest(url: endpoint, method: "GET", body: nil, contentType: nil, useStagingJar: true)
        if http.statusCode >= 400 || data.isEmpty {
            throw AcademicError.message(L10n.t("获取统一身份认证验证码失败（HTTP \(http.statusCode)）", "Failed to fetch the CAS verification code (HTTP \(http.statusCode))"))
        }
        return data
    }

    func sendSmsCode() async throws -> (mobile: String, message: String, cooldown: Int) {
        #if DEBUG
        if demoMode {
            return ("138****5678", L10n.t("短信验证码已发送", "SMS verification code sent"), 120)
        }
        #endif
        guard !pendingUsername.isEmpty else {
            throw AcademicError.message(L10n.t("缺少二次验证上下文，请重新提交账号密码", "Missing two-factor context. Please submit your account and password again."))
        }
        var fields: [String: String] = [
            "userName": pendingUsername,
            "authCodeTypeName": mfaAuthCodeTypeName.isEmpty ? "reAuthDynamicCodeType" : mfaAuthCodeTypeName
        ]
        if !mfaExecution.isEmpty { fields["execution"] = mfaExecution }
        if !mfaLt.isEmpty { fields["lt"] = mfaLt }
        let endpoint = URL(string: "\(Self.casBase)/authserver/dynamicCode/getDynamicCodeByReauth.do")!
        let referer = mfaViewUrl.isEmpty ? "\(Self.casBase)/authserver/reAuthCheck/reAuthLoginView.do" : mfaViewUrl
        let (data, http) = try await rawRequest(
            url: endpoint,
            method: "POST",
            body: form(fields),
            contentType: "application/x-www-form-urlencoded; charset=UTF-8",
            extraHeaders: [
                "X-Requested-With": "XMLHttpRequest",
                "Origin": Self.casBase,
                "Referer": referer,
                "Accept": "application/json, text/javascript, */*; q=0.01"
            ],
            useStagingJar: true
        )
        if http.statusCode >= 400 {
            throw AcademicError.message(L10n.t("短信验证码接口返回异常（HTTP \(http.statusCode)）", "SMS code endpoint returned an error (HTTP \(http.statusCode))"))
        }
        guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw AcademicError.message(L10n.t("解析短信接口响应失败（HTTP \(http.statusCode)）", "Failed to parse the SMS endpoint response (HTTP \(http.statusCode))"))
        }
        let res = (obj["res"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let msg = (obj["returnMessage"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            ?? (obj["msg"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            ?? ""
        if !["success", "ok", "true", "1"].contains(res) {
            throw AcademicError.message(msg.isEmpty ? L10n.t("短信验证码发送失败，请稍后重试", "Failed to send the SMS code. Please try again later.") : msg)
        }
        let mobile = (obj["mobile"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? mfaMaskedPhone
        if !mobile.isEmpty { mfaMaskedPhone = mobile }
        let cooldown = (obj["codeTime"] as? Int).flatMap { $0 > 0 ? $0 : nil } ?? 120
        return (mobile, msg.isEmpty ? L10n.t("短信验证码已发送", "SMS verification code sent") : msg, cooldown)
    }

    func submitSmsCode(_ code: String, skipTmpReAuth: Bool = true) async throws -> ATrustLoginOutcome {
        let trimmedCode = code.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmedCode.isEmpty { throw AcademicError.message(L10n.t("请输入短信验证码", "Please enter the SMS verification code")) }
        #if DEBUG
        if demoMode {
            if trimmedCode != "123456" { throw AcademicError.message(L10n.t("短信验证码错误", "Incorrect SMS verification code")) }
            cookies.importHeader("sid=demo-sid; sdp_user_token=demo-token", domain: ".atrust.hrbust.edu.cn")
            snapshotLocalStatus()
            return .done
        }
        #endif
        let service = mfaService.isEmpty ? "\(Self.portalBase):443/passport/v1/auth/cas?sfDomain=\(Self.sfDomain)" : mfaService
        let submitUrl = URL(string: "\(Self.casBase)/authserver/reAuthCheck/reAuthSubmit.do")!
        let referer = mfaViewUrl.isEmpty ? "\(Self.casBase)/authserver/reAuthCheck/reAuthLoginView.do" : mfaViewUrl

        func submitOnce(skipParam: Bool?) async throws -> (Bool, String, HTTPURLResponse) {
            let normalizedMulti = mfaIsMultifactor.trimmingCharacters(in: .whitespacesAndNewlines)
            var fields: [String: String] = [
                "service": service,
                "reAuthType": mfaReAuthType.isEmpty ? "3" : mfaReAuthType,
                "isMultifactor": normalizedMulti.lowercased() == "null" ? "" : normalizedMulti,
                "password": "",
                "dynamicCode": trimmedCode,
                "uuid": "",
                "answer1": "",
                "answer2": "",
                "otpCode": ""
            ]
            if let skipParam {
                fields["skipTmpReAuth"] = skipParam ? "true" : "false"
            }
            if !mfaExecution.isEmpty { fields["execution"] = mfaExecution }
            if !mfaLt.isEmpty { fields["lt"] = mfaLt }
            let (data, http) = try await rawRequest(
                url: submitUrl,
                method: "POST",
                body: form(fields),
                contentType: "application/x-www-form-urlencoded; charset=UTF-8",
                extraHeaders: [
                    "X-Requested-With": "XMLHttpRequest",
                    "Origin": Self.casBase,
                    "Referer": referer,
                    "Accept": "application/json, text/javascript, */*; q=0.01"
                ],
                useStagingJar: true
            )
            if [301, 302, 303, 307, 308].contains(http.statusCode) {
                return (true, http.value(forHTTPHeaderField: "Location") ?? "", http)
            }
            if http.statusCode >= 400 {
                throw AcademicError.message(L10n.t("短信验证码校验接口返回异常（HTTP \(http.statusCode)）", "SMS verification endpoint returned an error (HTTP \(http.statusCode))"))
            }
            guard let obj = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
                throw AcademicError.message(L10n.t("解析短信验证响应失败（HTTP \(http.statusCode)）", "Failed to parse the SMS verification response (HTTP \(http.statusCode))"))
            }
            let rawCode = String(describing: obj["code"] ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            let msg = (obj["msg"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                ?? (obj["message"] as? String).flatMap { $0.isEmpty ? nil : $0 }
                ?? ""
            let ok = ["reauth_success", "reauth_passed", "success", "0", "1", "200", "ok"].contains(rawCode)
            return (ok, ok ? "" : (msg.isEmpty ? L10n.t("短信验证码错误或已过期", "SMS verification code is incorrect or expired") : msg), http)
        }

        let initialSkip: Bool? = mfaIsSleepAccount == "1" ? nil : skipTmpReAuth
        var (ok, detail, resp) = try await submitOnce(skipParam: initialSkip)
        if !ok && initialSkip == true {
            let retry = try await submitOnce(skipParam: false)
            if retry.0 {
                ok = true; detail = retry.1; resp = retry.2
            } else if !retry.1.isEmpty {
                detail = retry.1
            }
        }
        if !ok && initialSkip != nil {
            let retryNoSkip = try await submitOnce(skipParam: nil)
            if retryNoSkip.0 {
                ok = true; detail = retryNoSkip.1; resp = retryNoSkip.2
            } else if !retryNoSkip.1.isEmpty {
                detail = retryNoSkip.1
            }
        }
        if !ok {
            throw AcademicError.message(detail.isEmpty ? L10n.t("短信验证码错误或已过期", "SMS verification code is incorrect or expired") : detail)
        }
        if [301, 302, 303, 307, 308].contains(resp.statusCode), !detail.isEmpty {
            return try await followCasRedirect(baseUrl: submitUrl, location: detail, username: pendingUsername)
        }
        let encoded = service.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? service
        let retryUrl = URL(string: "\(Self.casBase)/authserver/login?service=\(encoded)")!
        let (_, retryHttp) = try await rawRequest(url: retryUrl, method: "GET", body: nil, contentType: nil, useStagingJar: true)
        guard [301, 302, 303, 307, 308].contains(retryHttp.statusCode),
              let loc = retryHttp.value(forHTTPHeaderField: "Location"), !loc.isEmpty else {
            throw AcademicError.message(L10n.t("短信认证已通过，但未能获取 aTrust 登录票据（HTTP \(retryHttp.statusCode)）", "SMS verification succeeded, but the aTrust sign-in ticket was not issued (HTTP \(retryHttp.statusCode))"))
        }
        return try await followCasRedirect(baseUrl: retryUrl, location: loc, username: pendingUsername)
    }

    func checkOnline() async -> Bool {
        #if DEBUG
        if demoMode {
            snapshotLocalStatus()
            return status.connected
        }
        #endif
        let hasAny = !(cookies.value("sid") ?? "").isEmpty || hasWebProxyToken()
        guard hasAny else {
            status = ATrustStatus(connected: false, message: L10n.t("校外 aTrust 未连接", "Off-Campus aTrust VPN disconnected"))
            return false
        }
        // 门户在线不是教务 WebProxy 在线。已有通票也必须实际探测一次。
        var portalOnline = false
        var portalError: Error?
        do {
            let url = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?needTicket=1&mod=1&\(Self.clientQuery)")!
            let (data, http, _) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
            portalOnline = Self.portalFlag(data, http: http, key: "isLogin")
            if !portalOnline {
                let onlineUrl = URL(string: "\(Self.portalBase)/passport/v1/user/onlineInfo?\(Self.clientQuery)")!
                let (onData, onHttp, _) = try await follow(url: onlineUrl, method: "GET", body: nil, contentType: nil)
                portalOnline = Self.portalFlag(onData, http: onHttp, key: "isOnline")
                if !portalOnline && !Self.portalResponded(data,http:http) && !Self.portalResponded(onData,http:onHttp) {
                    portalError = AcademicError.message(L10n.t("统一认证状态接口暂不可用", "CAS status endpoint is temporarily unavailable"))
                }
            }
        } catch { portalError = error }
        if portalOnline || hasWebProxyToken() {
            do {
                try await ensureWebProxyToken()
                snapshotLocalStatus()
                return status.connected
            } catch AcademicError.vpnExpired(_) {
                cookies.discard("sdp_user_token")
                status = ATrustStatus(connected: false, message: L10n.t("未能取得教务通票，请重试连接", "Could not obtain the academic ticket. Please retry the connection."))
                return false
            } catch {
                status = ATrustStatus(connected: false, message: L10n.t("暂无法检查教务通道：\(error.localizedDescription)", "Unable to check the academic tunnel: \(error.localizedDescription)"))
                return false
            }
        }
        if let portalError {
            status = ATrustStatus(connected: false, message: L10n.t("暂无法检查 aTrust 门户：\(portalError.localizedDescription)", "Unable to check the aTrust portal: \(portalError.localizedDescription)"))
        } else {
            markDisconnected(L10n.t("校外 aTrust 会话已过期，请重新连接", "Off-Campus aTrust VPN session expired. Please reconnect."))
        }
        return false
    }

    private static func portalResponded(_ data: Data, http: HTTPURLResponse) -> Bool {
        if [401, 403].contains(http.statusCode) { return true }
        return http.statusCode == 200 && (try? JSONSerialization.jsonObject(with: data)) is [String: Any]
    }

    private static func portalFlag(_ data: Data, http: HTTPURLResponse, key: String) -> Bool {
        guard http.statusCode == 200,
              let payload = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let code = payload["code"] as? Int, code == 0,
              let values = payload["data"] as? [String: Any] else { return false }
        if let value = values[key] as? String { return value == "1" || value == "true" }
        if let value = values[key] as? NSNumber { return value.doubleValue == 1 }
        return false
    }


    func logout() async {
        #if DEBUG
        let shouldRemoteLogout = !demoMode
        #else
        let shouldRemoteLogout = true
        #endif
        if shouldRemoteLogout {
            let url = URL(string: "\(Self.portalBase)/passport/v1/auth/logout?\(Self.clientQuery)")!
            _ = try? await follow(url: url, method: "POST", body: Data(), contentType: "application/x-www-form-urlencoded")
        }
        markDisconnected(L10n.t("校外 aTrust 未连接", "Off-Campus aTrust VPN disconnected"))
    }

    func completeBrowserSession(cookieHeader: String) {
        cookies.importHeader(cookieHeader, domain: ".atrust.hrbust.edu.cn")
        snapshotLocalStatus()
    }

    @discardableResult
    func importBrowserCookies(_ httpCookies: [HTTPCookie]) -> Bool {
        let gateway = httpCookies.filter { ck in
            let host = ck.domain.trimmingCharacters(in: CharacterSet(charactersIn: ".")).lowercased()
            return Self.isATrustHost(host) && ck.name.lowercased() != "jsessionid" && !ck.value.isEmpty
        }
        guard !gateway.isEmpty else { return false }
        let header = gateway.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
        cookies.importHeader(header, domain: ".atrust.hrbust.edu.cn")
        snapshotLocalStatus()
        return true
    }

    private func loadCasChallenge(username: String) async throws -> ATrustLoginOutcome? {
        casCookies.clear()
        resetNativeChallenge()
        let initUrl = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?needTicket=1&\(Self.clientQuery)")!
        let initTraceId = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16))
        _ = try await rawRequest(
            url: initUrl,
            method: "GET",
            body: nil,
            contentType: nil,
            extraHeaders: [
                "x-sdp-traceid": initTraceId,
                "Accept": "application/json, text/plain, */*"
            ],
            useStagingJar: true
        )

        let serviceUrl = "\(Self.portalBase):443/passport/v1/auth/cas?sfDomain=\(Self.sfDomain)"
        let loginUrlStr = Self.directCasLoginUrl()
        guard let loginUrl = URL(string: loginUrlStr) else {
            throw AcademicError.message(L10n.t("统一身份认证地址无效", "CAS URL is invalid"))
        }
        let (data, http) = try await rawRequest(url: loginUrl, method: "GET", body: nil, contentType: nil, useStagingJar: true)
        if [301, 302, 303, 307, 308].contains(http.statusCode),
           let loc = http.value(forHTTPHeaderField: "Location"), !loc.isEmpty {
            return try await followCasRedirect(baseUrl: loginUrl, location: loc, username: username)
        }
        if http.statusCode >= 400 {
            throw AcademicError.message(L10n.t("统一身份认证登录页返回异常（HTTP \(http.statusCode)）", "CAS sign-in page returned an error (HTTP \(http.statusCode))"))
        }
        let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: .utf8)
        parseCasLoginHtml(html, serviceUrl: serviceUrl, loginUrl: loginUrlStr)
        if challengeExecution.isEmpty || challengeSalt.isEmpty {
            throw AcademicError.message(L10n.t("未能解析统一身份认证参数，请改用内置浏览器登录", "Could not parse CAS parameters. Please sign in with the in-app browser."))
        }
        return nil
    }

    private func parseCasLoginHtml(_ html: String, serviceUrl: String, loginUrl: String) {
        challengeServiceUrl = serviceUrl
        challengeLoginUrl = loginUrl
        let salt = html.firstMatch(#"id=["']pwdEncryptSalt["'][^>]*value=["']([^"']+)["']"#)
            ?? html.firstMatch(#"value=["']([^"']+)["'][^>]*id=["']pwdEncryptSalt["']"#)
            ?? html.firstMatch(#"pwdEncryptSalt\s*=\s*["']([^"']+)["']"#)
            ?? html.firstMatch(#"pwdDefaultEncryptSalt\s*=\s*["']([^"']+)["']"#)
            ?? ""
        let exec = html.firstMatch(#"name=["']execution["'][^>]*value=["']([^"']+)["']"#)
            ?? html.firstMatch(#"value=["']([^"']+)["'][^>]*name=["']execution["']"#)
            ?? ""
        let lt = html.firstMatch(#"name=["']lt["'][^>]*value=["']([^"']+)["']"#)
            ?? html.firstMatch(#"value=["']([^"']+)["'][^>]*name=["']lt["']"#)
            ?? ""
        if !salt.isEmpty { challengeSalt = salt }
        if !exec.isEmpty { challengeExecution = exec }
        if !lt.isEmpty { challengeLt = lt }
    }

    private func extractCasErrorTip(_ html: String) -> String {
        for pattern in [
            #"id=["'](?:showErrorTip|msg|errorMsg)["'][^>]*>([^<]+)<"#,
            #"class=["'][^"']*(?:auth_error|error_tip)[^"']*["'][^>]*>([^<]+)<"#
        ] {
            if let m = html.firstMatch(pattern)?.trimmingCharacters(in: .whitespacesAndNewlines), !m.isEmpty {
                return m
            }
        }
        return ""
    }

    private func fetchCasCaptchaIfNeeded(username: String) async throws -> Data? {
        let encodedUser = username.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? username
        let checkUrl = URL(string: "\(Self.casBase)/authserver/checkNeedCaptcha.htl?username=\(encodedUser)&_=\(Int(Date().timeIntervalSince1970 * 1000))")!
        let (data, http) = try await rawRequest(
            url: checkUrl,
            method: "GET",
            body: nil,
            contentType: nil,
            extraHeaders: ["X-Requested-With": "XMLHttpRequest"],
            useStagingJar: true
        )
        guard http.statusCode < 400 else { return nil }
        let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
        if text == "true" || text.contains("\"isneed\":true") {
            return try await fetchCasCaptcha()
        }
        return nil
    }

    private func followCasRedirect(baseUrl: URL, location: String, username: String) async throws -> ATrustLoginOutcome {
        var currentBase = baseUrl
        var nextLoc = location.trimmingCharacters(in: .whitespacesAndNewlines)
        for _ in 0..<8 {
            guard !nextLoc.isEmpty, let resolved = URL(string: nextLoc, relativeTo: currentBase)?.absoluteURL else {
                break
            }
            if resolved.scheme?.lowercased() != "https" {
                throw AcademicError.message(L10n.t("拒绝不安全的认证降级跳转（HTTP）", "Refused an insecure HTTP authentication downgrade redirect"))
            }
            let lowerPath = resolved.path.lowercased()
            let isPortal = Self.isATrustPortalUrl(resolved)
            let isCas = resolved.host?.lowercased() == Self.casHost
            if isCas && lowerPath.contains("/reauthcheck/") {
                return try await loadMfaChallenge(viewUrl: resolved, username: username)
            }
            if isPortal && lowerPath.hasPrefix("/passport/v1/auth/cas") {
                return try await completeATrustCallback(callbackUrl: resolved)
            }
            if isCas && lowerPath.hasPrefix("/authserver/login") {
                let (data, http) = try await rawRequest(url: resolved, method: "GET", body: nil, contentType: nil, useStagingJar: true)
                if [301, 302, 303, 307, 308].contains(http.statusCode),
                   let loc = http.value(forHTTPHeaderField: "Location"), !loc.isEmpty {
                    currentBase = resolved
                    nextLoc = loc
                    continue
                }
                let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: .utf8)
                parseCasLoginHtml(html, serviceUrl: challengeServiceUrl, loginUrl: resolved.absoluteString)
                let tip = extractCasErrorTip(html)
                throw AcademicError.message(tip.isEmpty ? L10n.t("统一身份认证会话已失效，请重新提交", "CAS session expired. Please submit again.") : tip)
            }
            if !isPortal && !isCas {
                return .fallbackBrowser(L10n.t("统一身份认证跳转至非预期域名（\(resolved.host ?? "")），请改用内置浏览器完成登录", "CAS redirected to an unexpected domain (\(resolved.host ?? "")). Please finish signing in with the in-app browser."))
            }
            let (_, http) = try await rawRequest(url: resolved, method: "GET", body: nil, contentType: nil, useStagingJar: true)
            guard [301, 302, 303, 307, 308].contains(http.statusCode),
                  let loc = http.value(forHTTPHeaderField: "Location"), !loc.isEmpty else {
                break
            }
            currentBase = resolved
            nextLoc = loc
        }
        return .fallbackBrowser(L10n.t("统一身份认证跳转至未预期的验证页，请改用内置浏览器登录 aTrust", "CAS redirected to an unexpected verification page. Please sign in to aTrust with the in-app browser."))
    }

    private func loadMfaChallenge(viewUrl: URL, username: String) async throws -> ATrustLoginOutcome {
        let (data, http) = try await rawRequest(url: viewUrl, method: "GET", body: nil, contentType: nil, useStagingJar: true)
        if http.statusCode >= 400 {
            throw AcademicError.message(L10n.t("二次验证页面返回异常（HTTP \(http.statusCode)）", "Two-factor page returned an error (HTTP \(http.statusCode))"))
        }
        let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: .utf8)
        mfaViewUrl = viewUrl.absoluteString
        mfaService = html.firstMatch(#"service\s*:\s*["']([^"']+)["']"#) ?? challengeServiceUrl
        mfaReAuthType = html.firstMatch(#"reAuthType\s*:\s*["']?([^"',}\s]+)["']?"#)
            ?? html.firstMatch(#"name=["']reAuthType["'][^>]*value=["']([^"']+)["']"#)
            ?? ""
        let rawMulti = html.firstMatch(#"isMultifactor\s*:\s*["']?([^"',}\s]+)["']?"#) ?? ""
        mfaIsMultifactor = rawMulti.lowercased() == "null" ? "" : rawMulti
        let rawSleep = html.firstMatch(#"isSleepAccount\s*:\s*["']?([^"',}\s]+)["']?"#) ?? ""
        mfaIsSleepAccount = rawSleep.lowercased() == "null" ? "" : rawSleep
        let parsedUser = html.firstMatch(#"reAuthUserId\s*:\s*["']([^"']+)["']"#)
            ?? html.firstMatch(#"userName\s*:\s*["']([^"']+)["']"#)
            ?? ""
        mfaExecution = html.firstMatch(#"name=["']execution["'][^>]*value=["']([^"']+)["']"#) ?? ""
        mfaLt = html.firstMatch(#"name=["']lt["'][^>]*value=["']([^"']+)["']"#) ?? ""
        mfaMaskedPhone = html.firstMatch(#"(1\d{2}\*{3,5}\d{3,4})"#) ?? ""
        let lowerHtml = html.lowercased()
        let supportedSms = mfaReAuthType == "3" || (mfaReAuthType.isEmpty && (lowerHtml.contains("getdynamiccodebyreauth") || lowerHtml.contains("dynamiccode")))
        if !supportedSms {
            return .fallbackBrowser(L10n.t("当前账号触发了非短信二次验证（类型 \(mfaReAuthType.isEmpty ? "未知" : mfaReAuthType)），请改用内置浏览器完成 aTrust 登录", "This account triggered a non-SMS two-factor check (type \(mfaReAuthType.isEmpty ? "unknown" : mfaReAuthType)). Please finish aTrust sign-in with the in-app browser."))
        }
        if mfaReAuthType.isEmpty { mfaReAuthType = "3" }
        pendingUsername = parsedUser.isEmpty ? username : parsedUser
        return .needSms(maskedPhone: mfaMaskedPhone, message: L10n.t("统一身份认证要求短信验证码二次验证", "CAS requires SMS verification"))
    }

    private func completeATrustCallback(callbackUrl: URL) async throws -> ATrustLoginOutcome {
        let (_, cbHttp) = try await rawRequest(url: callbackUrl, method: "GET", body: nil, contentType: nil, useStagingJar: true)
        if cbHttp.statusCode >= 400 {
            throw AcademicError.message(L10n.t("aTrust 回调返回异常（HTTP \(cbHttp.statusCode)）", "aTrust callback returned an error (HTTP \(cbHttp.statusCode))"))
        }
        var envTicket = ""
        if let loc = cbHttp.value(forHTTPHeaderField: "Location"),
           let resolved = URL(string: loc, relativeTo: callbackUrl)?.absoluteURL {
            if let dataStr = URLComponents(url: resolved, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "data" })?.value,
               let raw = dataStr.data(using: .utf8),
               let obj = (try? JSONSerialization.jsonObject(with: raw)) as? [String: Any],
               let t = obj["ticket"] as? String {
                envTicket = t
            }
        }
        // 与官方 common.js SFSDP.createTraceID(8) 对齐：16 位十六进制随机串；严禁复用 73 位 straceid Cookie（否则网关返回 401）。
        let traceId = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16))
        let cfgUrl = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?mod=1&\(Self.clientQuery)")!
        let (cfgData, cfgHttp) = try await rawRequest(
            url: cfgUrl,
            method: "GET",
            body: nil,
            contentType: nil,
            extraHeaders: ["x-sdp-traceid": traceId, "Referer": "\(Self.portalBase)/portal/shortcut.html"],
            useStagingJar: true
        )
        if cfgHttp.statusCode >= 400 {
            throw AcademicError.message(L10n.t("读取 aTrust 会话配置异常（HTTP \(cfgHttp.statusCode)）", "Failed to read aTrust session config (HTTP \(cfgHttp.statusCode))"))
        }
        var csrfToken = cfgHttp.value(forHTTPHeaderField: "x-csrf-token") ?? ""
        if let cfgObj = (try? JSONSerialization.jsonObject(with: cfgData)) as? [String: Any],
           let dataObj = cfgObj["data"] as? [String: Any] {
            if let sec = dataObj["security"] as? [String: Any], let tok = sec["csrfToken"] as? String, !tok.isEmpty {
                csrfToken = tok
            } else if let tok = dataObj["csrfToken"] as? String, !tok.isEmpty {
                csrfToken = tok
            }
        }
        if csrfToken.isEmpty {
            throw AcademicError.message(L10n.t("读取 aTrust 会话配置未返回 CSRF Token", "aTrust session config did not return a CSRF token"))
        }

        var reported = Set<String>()
        func reportEnv(_ ticket: String) async throws {
            let devId = deviceId()
            let payload: [String: Any] = [
                "ticket": ticket,
                "deviceId": devId,
                "env": [
                    "endpoint": [
                        "device_id": devId,
                        "device": ["type": "browser"]
                    ]
                ]
            ]
            let body = try JSONSerialization.data(withJSONObject: payload)
            let repUrl = URL(string: "\(Self.portalBase)/controller/v1/public/reportEnv?\(Self.clientQuery)")!
            let (_, repHttp) = try await rawRequest(
                url: repUrl,
                method: "POST",
                body: body,
                contentType: "application/json; charset=UTF-8",
                extraHeaders: ["x-csrf-token": csrfToken, "x-sdp-traceid": traceId, "Origin": Self.portalBase, "Referer": "\(Self.portalBase)/portal/shortcut.html"],
                useStagingJar: true
            )
            if repHttp.statusCode >= 400 {
                throw AcademicError.message(L10n.t("上报 aTrust 浏览器环境失败（HTTP \(repHttp.statusCode)）", "Failed to report the aTrust browser environment (HTTP \(repHttp.statusCode))"))
            }
        }
        if !envTicket.isEmpty {
            try await reportEnv(envTicket)
            reported.insert(envTicket)
        }

        for _ in 0..<5 {
            let chkUrl = URL(string: "\(Self.portalBase)/passport/v1/auth/authCheck?\(Self.clientQuery)")!
            let (chkData, chkHttp) = try await rawRequest(
                url: chkUrl,
                method: "GET",
                body: nil,
                contentType: nil,
                extraHeaders: ["x-csrf-token": csrfToken, "x-sdp-traceid": traceId, "Referer": "\(Self.portalBase)/portal/shortcut.html"],
                useStagingJar: true
            )
            if chkHttp.statusCode >= 400 {
                throw AcademicError.message(L10n.t("aTrust 在线确认失败（HTTP \(chkHttp.statusCode)）", "aTrust online check failed (HTTP \(chkHttp.statusCode))"))
            }
            guard let chkObj = (try? JSONSerialization.jsonObject(with: chkData)) as? [String: Any] else {
                throw AcademicError.message(L10n.t("解析 aTrust 在线确认响应失败", "Failed to parse the aTrust online-check response"))
            }
            let code = chkObj["code"] as? Int ?? -1
            let dataObj = chkObj["data"] as? [String: Any]
            if let envObj = dataObj?["env"] as? [String: Any], (envObj["need"] as? Bool) == true,
               let t = dataObj?["ticket"] as? String, !t.isEmpty, !reported.contains(t) {
                try await reportEnv(t)
                reported.insert(t)
            }
            if code != 0 && code != 75500006 {
                let msg = chkObj["message"] as? String ?? L10n.t("认证确认失败", "Authentication confirmation failed")
                if msg == "failed in concurrency login" { continue }
                throw AcademicError.message(L10n.t("aTrust 认证确认失败（\(code)）：\(msg)", "aTrust authentication confirmation failed (\(code)): \(msg)"))
            }
            let nextSvc = (code == 75500006) ? "" : ((dataObj?["nextService"] as? String) ?? "")
            if nextSvc.isEmpty { break }
            if nextSvc == "auth/authCheck" { continue }
            if nextSvc == "auth/accessCheck" {
                let accUrl = URL(string: "\(Self.portalBase)/passport/v1/auth/accessCheck?\(Self.clientQuery)")!
                let accBody = try JSONSerialization.data(withJSONObject: ["rnd": Int(Date().timeIntervalSince1970 * 1000)])
                let (_, accHttp) = try await rawRequest(
                    url: accUrl,
                    method: "POST",
                    body: accBody,
                    contentType: "application/json; charset=UTF-8",
                    extraHeaders: ["x-csrf-token": csrfToken, "x-sdp-traceid": traceId, "Origin": Self.portalBase, "Referer": "\(Self.portalBase)/portal/shortcut.html"],
                    useStagingJar: true
                )
                if accHttp.statusCode >= 400 {
                    throw AcademicError.message(L10n.t("aTrust 访问权限检查未通过，请改用内置浏览器登录", "aTrust access check failed. Please sign in with the in-app browser."))
                }
                continue
            }
            return .fallbackBrowser(L10n.t("aTrust 网关要求额外认证步骤（\(nextSvc)），请改用内置浏览器完成登录", "The aTrust gateway requires an extra authentication step (\(nextSvc)). Please finish signing in with the in-app browser."))
        }

        let onlineUrl = URL(string: "\(Self.portalBase)/passport/v1/user/onlineInfo?\(Self.clientQuery)")!
        let (onData, onHttp) = try await rawRequest(
            url: onlineUrl,
            method: "GET",
            body: nil,
            contentType: nil,
            extraHeaders: ["x-csrf-token": csrfToken, "x-sdp-traceid": traceId, "Referer": "\(Self.portalBase)/portal/shortcut.html"],
            useStagingJar: true
        )
        let onText = String(data: onData, encoding: .utf8) ?? ""
        guard onHttp.statusCode == 200 && (onText.contains("\"isOnline\":true") || onText.contains("\"isOnline\":1")) else {
            throw AcademicError.message(L10n.t("aTrust 认证未处于在线状态，请重新登录或改用内置浏览器", "aTrust authentication is not online. Sign in again or use the in-app browser."))
        }

        // onlineInfo 确认在线后，将暂存的门户 Cookie 提升写入主网关容器并换取 sdp_user_token
        let portalCookies = casCookies.cookies.filter { ck in
            let host = ck.domain.trimmingCharacters(in: CharacterSet(charactersIn: ".")).lowercased()
            return Self.isATrustHost(host) && ck.name.lowercased() != "jsessionid"
        }
        _ = importBrowserCookies(portalCookies)
        do {
            try await ensureWebProxyToken()
        } catch {
            markDisconnected(error.localizedDescription)
            throw error
        }
        resetNativeChallenge()
        snapshotLocalStatus()
        return .done
    }

    private func ensureWebProxyToken() async throws {
        let academic = URL(string: Self.webProxyBase)!
        var root = URLComponents(url: academic, resolvingAgainstBaseURL: false)!
        root.path = "/"
        let candidates = [academic, root.url!]
        var lastError: Error = AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
        for (index, url) in candidates.enumerated() {
            do {
                try await probeWebProxy(url)
                // 根入口只负责补换通票，不代表 /academic/ 已恢复。
                if index != 0 { try await probeWebProxy(academic) }
                return
            } catch AcademicError.vpnExpired(let message) {
                lastError = AcademicError.vpnExpired(message)
            } catch {
                // 暂时网络错误不删除可重试的会话。
                throw error
            }
        }
        throw lastError
    }

    private func probeWebProxy(_ url: URL) async throws {
        let (data, http, finalUrl) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
        let html = String(data: data, encoding: .utf8) ?? ""
        if Self.isATrustLoginRedirect(finalUrl) || Self.isATrustPortalUrl(finalUrl) ||
            Self.looksLikeATrustPortalHtml(html) || [401, 403].contains(http.statusCode) {
            throw AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
        }
        if [301, 302, 303, 307, 308].contains(http.statusCode) {
            // 部分部署签发通票后跳回真正的校内教务页面，无需从校外再访问该内网域名。
            guard let loc = http.value(forHTTPHeaderField: "Location"),
                  let target = URL(string: loc, relativeTo: finalUrl)?.absoluteURL,
                  target.host?.lowercased() == "jwzx.hrbust.edu.cn",
                  ["/academic/", "/homepage/"].contains(where: { target.path.lowercased().hasPrefix($0) }),
                  hasWebProxyToken() else {
                throw AcademicError.vpnExpired(L10n.t("无法取得教务通票", "Could not obtain the academic ticket"))
            }
            return
        }
        guard (200..<300).contains(http.statusCode) else {
            throw AcademicError.message(L10n.t("通过 aTrust 访问教务异常（HTTP \(http.statusCode)）", "aTrust academic request failed (HTTP \(http.statusCode))"))
        }
        guard hasWebProxyToken() else { throw AcademicError.vpnExpired(L10n.t("无法取得教务通票", "Could not obtain the academic ticket")) }
    }


    private func rawRequest(
        url: URL,
        method: String,
        body: Data?,
        contentType: String?,
        extraHeaders: [String: String] = [:],
        useStagingJar: Bool
    ) async throws -> (Data, HTTPURLResponse) {
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.httpBody = body
        req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
        req.setValue("no-store", forHTTPHeaderField: "Cache-Control")
        if let contentType { req.setValue(contentType, forHTTPHeaderField: "Content-Type") }
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        let jar = useStagingJar ? casCookies : cookies
        let cookie = jar.header(for: url)
        if !cookie.isEmpty { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else { throw AcademicError.message(L10n.t("无效响应", "Invalid response")) }
        if useStagingJar {
            casCookies.store(from: http, url: url)
        } else {
            cookies.store(from: http, url: url) { $0.name.lowercased() != "jsessionid" }
        }
        return (data, http)
    }

    private func follow(url: URL, method: String, body: Data?, contentType: String?) async throws -> (Data, HTTPURLResponse, URL) {
        var current = url
        var currentMethod = method
        var currentBody = body
        var currentContentType = contentType
        for _ in 0..<10 {
            var req = URLRequest(url: current)
            req.httpMethod = currentMethod
            req.httpBody = currentBody
            req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
            req.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
            req.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
            req.setValue(String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(16)), forHTTPHeaderField: "x-sdp-traceid")
            if let token = cookies.value("csrftoken") { req.setValue(token, forHTTPHeaderField: "x-csrf-token") }
            if let currentContentType { req.setValue(currentContentType, forHTTPHeaderField: "Content-Type") }
            let cookie = cookies.header(for: current)
            if !cookie.isEmpty { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else { throw AcademicError.message(L10n.t("无效响应", "Invalid response")) }
            cookies.store(from: http, url: current) { $0.name.lowercased() != "jsessionid" }
            if [301, 302, 303, 307, 308].contains(http.statusCode),
               let location = http.value(forHTTPHeaderField: "Location"),
               let next = URL(string: location, relativeTo: current)?.absoluteURL {
                if currentMethod == "POST" && (http.statusCode == 307 || http.statusCode == 308) {
                    throw AcademicError.message(L10n.t("网关要求重新提交表单，已停止以避免重复提交", "The gateway asked to resubmit the form. Stopped to avoid a duplicate submit."))
                }
                if let nextHost = next.host?.lowercased(), !Self.isATrustHost(nextHost) {
                    // 通票已签发后若后端 302 跳往原始校内域名（如 jwzx.hrbust.edu.cn），直接返回视为通票就绪，避免校外外跳超时
                    if hasWebProxyToken() {
                        return (data, http, current)
                    }
                    throw AcademicError.message(L10n.t("代理跳转到未知域名（\(nextHost)）", "Proxy redirected to an unknown domain (\(nextHost))"))
                }
                current = next
                currentMethod = "GET"
                currentBody = nil
                currentContentType = nil
                continue
            }
            if currentMethod == "GET" && data.count <= 32768 {
                let text = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: .utf8)
                if let jsVerify = Self.extractVerifyJsRedirect(html: text, currentUrl: current) {
                    current = jsVerify
                    currentMethod = "GET"
                    currentBody = nil
                    currentContentType = nil
                    continue
                }
            }
            return (data, http, current)
        }
        throw AcademicError.message(L10n.t("aTrust 重定向次数过多", "Too many aTrust redirects"))
    }

    private func form(_ fields: [String: String]) -> Data {
        let encoded = fields.map { key, value in
            let k = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
            let v = value.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? value
            return "\(k)=\(v)"
        }.joined(separator: "&")
        return Data(encoded.utf8)
    }

    private static func randomAesString(_ length: Int) -> String {
        String((0..<length).map { _ in aesChars.randomElement()! })
    }

    private func deviceId() -> String {
        let existing = PreferenceStore.string("atrust_device_id").trimmingCharacters(in: .whitespacesAndNewlines)
        if !existing.isEmpty { return existing }
        let id = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
        PreferenceStore.set(id, key: "atrust_device_id")
        return id
    }
}

#if DEBUG
enum DemoCaptcha {
    static func image(code: String) -> Data {
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: 96, height: 32))
        let image = renderer.image { ctx in
            UIColor.systemGray6.setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: 96, height: 32))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.monospacedDigitSystemFont(ofSize: 18, weight: .bold),
                .foregroundColor: UIColor.label
            ]
            (code as NSString).draw(at: CGPoint(x: 18, y: 6), withAttributes: attrs)
        }
        return image.jpegData(compressionQuality: 0.9) ?? Data()
    }
}
#endif
