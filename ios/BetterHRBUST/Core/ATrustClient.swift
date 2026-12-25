import CommonCrypto
import Foundation
import UIKit

struct ATrustStatus: Equatable {
    var connected: Bool = false
    var message: String = "校外 aTrust 未连接"
}

enum ATrustLoginOutcome {
    case needCaptcha(Data?)
    case needSms
    case fallbackBrowser(String)
    case done
}

final class ATrustClient: ObservableObject {
    static let portalBase = "https://atrust.hrbust.edu.cn"
    static let casBase = "https://auth.hrbust.edu.cn"
    static let webProxyBase = AcademicHttpClient.atrustBase
    static let sfDomain = "cas98874"
    static let clientQuery = "clientType=SDPBrowserClient&platform=Windows&lang=zh-CN"
    private static let aesChars = Array("ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678")
    private static let userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    let cookies = CookieBox()
    @Published var status = ATrustStatus()
    #if DEBUG
    var demoMode = false
    #endif

    private var challengeSalt = ""
    private var challengeExecution = ""
    private var challengeLt = ""
    private var challengeAction = ""
    private var pendingUsername = ""
    private var pendingPassword = ""
    private let session: URLSession

    init() {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        session = URLSession(configuration: config)
    }

    static func isATrustHost(_ host: String) -> Bool {
        host == "atrust.hrbust.edu.cn" || host.hasSuffix(".atrust.hrbust.edu.cn")
    }

    static func isAllowedInAppHost(_ host: String) -> Bool {
        host == "hrbust.edu.cn" || host.hasSuffix(".hrbust.edu.cn")
    }

    func snapshotLocalStatus() {
        let connected = !(cookies.value("sid") ?? "").isEmpty || !(cookies.value("sdp_user_token") ?? "").isEmpty
        status = ATrustStatus(connected: connected, message: connected ? "校外 aTrust 已连接" : "校外 aTrust 未连接")
    }

    func markDisconnected(_ reason: String = "校外 aTrust 会话已过期，请重新连接") {
        cookies.clear()
        status = ATrustStatus(connected: false, message: reason)
    }

    func beginLogin(username: String, password: String) async throws -> ATrustLoginOutcome {
        pendingUsername = username
        pendingPassword = password
        #if DEBUG
        if demoMode {
            return .needCaptcha(DemoCaptcha.image(code: "2468"))
        }
        #endif
        try await loadCasChallenge()
        if let captcha = try await fetchCasCaptchaIfNeeded(username: username) {
            return .needCaptcha(captcha)
        }
        return try await submitPassword(captcha: "")
    }

    func submitPassword(captcha: String) async throws -> ATrustLoginOutcome {
        #if DEBUG
        if demoMode {
            if captcha != "2468" && !captcha.isEmpty && captcha != "2468" {
                throw AcademicError.message("认证验证码错误")
            }
            return .needSms
        }
        #endif
        let encrypted = try Self.encryptCasPassword(password: pendingPassword, salt: challengeSalt)
        var fields = [
            "username": pendingUsername,
            "password": encrypted,
            "captcha": captcha,
            "_eventId": "submit",
            "cllt": "userNameLogin",
            "dllt": "generalLogin",
            "lt": challengeLt,
            "execution": challengeExecution
        ]
        if captcha.isEmpty { fields.removeValue(forKey: "captcha") }
        let action = challengeAction.isEmpty ? "\(Self.casBase)/authserver/login" : challengeAction
        let (_, http, finalUrl) = try await follow(url: URL(string: action)!, method: "POST", body: form(fields), contentType: "application/x-www-form-urlencoded")
        return try await interpretRedirect(finalUrl: finalUrl, status: http.statusCode)
    }

    func sendSmsCode() async throws {
        #if DEBUG
        if demoMode { return }
        #endif
        let body = form(["userName": pendingUsername, "authCodeTypeName": "reAuthDynamicCodeType"])
        _ = try await follow(url: URL(string: "\(Self.casBase)/authserver/dynamicCode/getDynamicCodeByReauth.do")!, method: "POST", body: body, contentType: "application/x-www-form-urlencoded")
    }

    func submitSmsCode(_ code: String) async throws -> ATrustLoginOutcome {
        #if DEBUG
        if demoMode {
            if code != "123456" { throw AcademicError.message("短信验证码错误") }
            cookies.importHeader("sid=demo-sid; sdp_user_token=demo-token", domain: "atrust.hrbust.edu.cn")
            snapshotLocalStatus()
            return .done
        }
        #endif
        let service = "\(Self.portalBase)/passport/v1/auth/cas?sfDomain=\(Self.sfDomain)"
        let body = form([
            "service": service,
            "reAuthType": "3",
            "dynamicCode": code,
            "skipTmpReAuth": "false"
        ])
        _ = try await follow(url: URL(string: "\(Self.casBase)/authserver/reAuthCheck/reAuthSubmit.do")!, method: "POST", body: body, contentType: "application/x-www-form-urlencoded")
        let login = URL(string: "\(Self.casBase)/authserver/login?service=\(service.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? service)")!
        let (_, http, finalUrl) = try await follow(url: login, method: "GET", body: nil, contentType: nil)
        return try await interpretRedirect(finalUrl: finalUrl, status: http.statusCode)
    }

    func checkOnline() async -> Bool {
        #if DEBUG
        if demoMode {
            snapshotLocalStatus()
            return status.connected
        }
        #endif
        do {
            let url = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?mod=1&\(Self.clientQuery)")!
            let (data, _, _) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
            let text = String(data: data, encoding: .utf8) ?? ""
            let online = text.contains("\"isLogin\":true") || text.contains("\"isOnline\":true") || !(cookies.value("sid") ?? "").isEmpty
            if online {
                try await ensureWebProxyToken()
            }
            snapshotLocalStatus()
            return status.connected
        } catch {
            snapshotLocalStatus()
            return status.connected
        }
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
        markDisconnected("校外 aTrust 未连接")
    }

    func completeBrowserSession(cookieHeader: String) {
        cookies.importHeader(cookieHeader, domain: ".atrust.hrbust.edu.cn")
        snapshotLocalStatus()
    }

    static func encryptCasPassword(password: String, salt: String) throws -> String {
        let keyStr = salt.trimmingCharacters(in: .whitespacesAndNewlines)
        if keyStr.isEmpty { throw AcademicError.message("统一身份认证加密盐为空，拒绝以明文提交密码") }
        let keyBytes = Array(keyStr.utf8)
        guard [16, 24, 32].contains(keyBytes.count) else {
            throw AcademicError.message("统一身份认证加密盐长度异常（\(keyBytes.count) 字节）")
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
        guard status == kCCSuccess else { throw AcademicError.message("统一身份认证密码加密失败") }
        return Data(out.prefix(outLen)).base64EncodedString()
    }

    private func loadCasChallenge() async throws {
        let service = "\(URL(string: Self.portalBase)!.host!):443/passport/v1/auth/cas?sfDomain=\(Self.sfDomain)"
        let encoded = service.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? service
        let url = URL(string: "\(Self.casBase)/authserver/login?service=\(encoded)")!
        let (data, _, _) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
        let html = String(data: data, encoding: .utf8) ?? CharsetDecoder.decode(data, contentType: nil, preferred: .utf8)
        challengeSalt = html.firstMatch(#"id=["']pwdEncryptSalt["'][^>]*value=["']([^"']+)["']"#)
            ?? html.firstMatch(#"pwdEncryptSalt\s*=\s*["']([^"']+)["']"#)
            ?? html.firstMatch(#"pwdDefaultEncryptSalt\s*=\s*["']([^"']+)["']"#)
            ?? ""
        challengeExecution = html.firstMatch(#"name=["']execution["'][^>]*value=["']([^"']+)["']"#) ?? ""
        challengeLt = html.firstMatch(#"name=["']lt["'][^>]*value=["']([^"']+)["']"#) ?? ""
        challengeAction = html.firstMatch(#"<form[^>]*id=["']loginForm["'][^>]*action=["']([^"']+)["']"#) ?? "\(Self.casBase)/authserver/login"
        if challengeSalt.isEmpty {
            throw AcademicError.message("未能解析统一身份认证加密参数（pwdEncryptSalt），请稍后重试或改用浏览器登录")
        }
    }

    private func fetchCasCaptchaIfNeeded(username: String) async throws -> Data? {
        let check = URL(string: "\(Self.casBase)/authserver/checkNeedCaptcha.htl?username=\(username.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? username)&_=\(Int(Date().timeIntervalSince1970 * 1000))")!
        let (data, _, _) = try await follow(url: check, method: "GET", body: nil, contentType: nil)
        let text = String(data: data, encoding: .utf8) ?? ""
        if text.contains("true") {
            let img = URL(string: "\(Self.casBase)/authserver/getCaptcha.htl?_t=\(Int(Date().timeIntervalSince1970 * 1000))")!
            let (bytes, _, _) = try await follow(url: img, method: "GET", body: nil, contentType: nil)
            return bytes
        }
        return nil
    }

    private func interpretRedirect(finalUrl: URL, status: Int) async throws -> ATrustLoginOutcome {
        let url = finalUrl.absoluteString
        if url.contains("/reauthcheck") || url.contains("reAuth") {
            return .needSms
        }
        if url.contains("/passport/v1/auth/cas") {
            try await completeCallback(finalUrl)
            try await ensureWebProxyToken()
            snapshotLocalStatus()
            return .done
        }
        if let host = finalUrl.host, !Self.isATrustHost(host) && host != "auth.hrbust.edu.cn" {
            return .fallbackBrowser("当前账号触发了非短信二次验证，请改用内置浏览器")
        }
        if status == 200 && url.contains("authserver/login") {
            throw AcademicError.message("统一身份认证失败，请检查学工号与密码")
        }
        return .fallbackBrowser("需要在内置浏览器中完成校外认证")
    }

    private func completeCallback(_ url: URL) async throws {
        _ = try await follow(url: url, method: "GET", body: nil, contentType: nil)
        let config = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?mod=1&\(Self.clientQuery)")!
        _ = try await follow(url: config, method: "GET", body: nil, contentType: nil)
        if let ticket = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "ticket" })?.value {
            let reqBody: [String: Any] = ["ticket": ticket, "deviceId": deviceId()]
            let json = try JSONSerialization.data(withJSONObject: reqBody)
            let report = URL(string: "\(Self.portalBase)/controller/v1/public/reportEnv?\(Self.clientQuery)")!
            _ = try await follow(url: report, method: "POST", body: json, contentType: "application/json")
        }
        let check = URL(string: "\(Self.portalBase)/passport/v1/auth/authCheck?\(Self.clientQuery)")!
        _ = try await follow(url: check, method: "GET", body: nil, contentType: nil)
    }

    private func ensureWebProxyToken() async throws {
        let url = URL(string: Self.webProxyBase)!
        let (data, http, finalUrl) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
        let html = String(data: data, encoding: .utf8) ?? ""
        if finalUrl.absoluteString.contains("login") || html.contains("pwdEncryptSalt") {
            markDisconnected()
            throw AcademicError.vpnExpired("校外 aTrust 会话已过期，请重新连接 aTrust")
        }
        if http.statusCode >= 400 {
            throw AcademicError.message("无法取得教务通票")
        }
    }

    private func follow(url: URL, method: String, body: Data?, contentType: String?) async throws -> (Data, HTTPURLResponse, URL) {
        var current = url
        var currentMethod = method
        var currentBody = body
        for _ in 0..<10 {
            var req = URLRequest(url: current)
            req.httpMethod = currentMethod
            req.httpBody = currentBody
            req.setValue(Self.userAgent, forHTTPHeaderField: "User-Agent")
            req.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
            req.setValue(UUID().uuidString.replacingOccurrences(of: "-", with: ""), forHTTPHeaderField: "x-sdp-traceid")
            if let token = cookies.value("csrftoken") { req.setValue(token, forHTTPHeaderField: "x-csrf-token") }
            if let contentType { req.setValue(contentType, forHTTPHeaderField: "Content-Type") }
            let cookie = cookies.header(for: current)
            if !cookie.isEmpty { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else { throw AcademicError.message("无效响应") }
            cookies.store(from: http, url: current)
            if (300...399).contains(http.statusCode), let location = http.value(forHTTPHeaderField: "Location"), let next = URL(string: location, relativeTo: current)?.absoluteURL {
                current = next
                currentMethod = "GET"
                currentBody = nil
                continue
            }
            return (data, http, current)
        }
        throw AcademicError.message("aTrust 重定向次数过多")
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
        if let existing = PreferenceStore.string("atrust_device_id").nilIfEmpty { return existing }
        let id = UUID().uuidString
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
