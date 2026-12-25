import Foundation
import UIKit

struct ATrustStatus: Equatable {
    var connected: Bool = false
    var message: String = "校外 aTrust 未连接"
}

/// 校外 aTrust 2.0 零信任网关客户端（统一使用内置浏览器完成认证并同步通票）。
final class ATrustClient: ObservableObject {
    static let portalBase = "https://atrust.hrbust.edu.cn"
    static let casBase = "https://auth.hrbust.edu.cn"
    static let webProxyBase = AcademicHttpClient.atrustBase
    static let sfDomain = "cas98874"
    static let clientQuery = "clientType=SDPBrowserClient&platform=Windows&lang=zh-CN"
    private static let userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    let cookies = CookieBox()
    @Published var status = ATrustStatus()
    #if DEBUG
    var demoMode = false
    #endif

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

    static func rewriteWebViewAuthUrl(_ rawUrl: String) -> String? {
        guard let url = URL(string: rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)),
              let host = url.host?.lowercased(),
              let portalHost = URL(string: portalBase)?.host?.lowercased(),
              let casHost = URL(string: casBase)?.host?.lowercased() else {
            return nil
        }
        let path = url.path
        let lowerPath = path.lowercased()
        let isAuthServer = lowerPath == "/authserver" || lowerPath.hasPrefix("/authserver/")
        if host == portalHost && lowerPath == "/passport/v1/public/caslogin" {
            let items = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems
            let sf = items?.first(where: { $0.name == "sfDomain" })?.value?.trimmingCharacters(in: .whitespacesAndNewlines)
            let domain = (sf?.isEmpty == false ? sf! : sfDomain)
            let service = "\(portalBase):443/passport/v1/auth/cas?sfDomain=\(domain)"
            let encoded = service.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? service
            return "\(casBase)/authserver/login?service=\(encoded)"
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

    func hasWebProxyToken() -> Bool {
        !(cookies.value("sdp_user_token") ?? "").isEmpty
    }

    func snapshotLocalStatus() {
        // 仅在持有有效 sdp_user_token 通票时判定为已连接，避免残留未完成 sid 误报“已连接”。
        let connected = hasWebProxyToken()
        status = ATrustStatus(connected: connected, message: connected ? "校外 aTrust 已连接" : "校外 aTrust 未连接")
    }

    func markDisconnected(_ reason: String = "校外 aTrust 会话已过期，请重新连接") {
        cookies.clear()
        status = ATrustStatus(connected: false, message: reason)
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
            status = ATrustStatus(connected: false, message: "校外 aTrust 未连接")
            return false
        }
        do {
            let url = URL(string: "\(Self.portalBase)/passport/v1/public/authConfig?needTicket=1&mod=1&\(Self.clientQuery)")!
            let (data, http, _) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
            let text = String(data: data, encoding: .utf8) ?? ""
            var online = http.statusCode == 200 && (text.contains("\"isLogin\":true") || text.contains("\"isLogin\":1"))
            if !online {
                // 兼容 authConfig 返回 401 或未带 isLogin 的场景，以独立 onlineInfo 接口为准。
                let onlineUrl = URL(string: "\(Self.portalBase)/passport/v1/user/onlineInfo?\(Self.clientQuery)")!
                let (onData, onHttp, _) = try await follow(url: onlineUrl, method: "GET", body: nil, contentType: nil)
                let onText = String(data: onData, encoding: .utf8) ?? ""
                online = onHttp.statusCode == 200 && (onText.contains("\"isOnline\":true") || onText.contains("\"isOnline\":1"))
            }
            if online {
                if !hasWebProxyToken() {
                    try await ensureWebProxyToken()
                }
                snapshotLocalStatus()
                return status.connected
            }
            if hasWebProxyToken() {
                try await ensureWebProxyToken()
                snapshotLocalStatus()
                return status.connected
            }
            markDisconnected("校外 aTrust 会话已过期，请重新连接")
            return false
        } catch {
            markDisconnected("校外 aTrust 会话已过期，请重新连接")
            return false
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

    private func ensureWebProxyToken() async throws {
        let candidates = [
            Self.webProxyBase,
            "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/"
        ]
        var lastError: Error?
        for raw in candidates {
            guard let url = URL(string: raw) else { continue }
            do {
                let (data, http, finalUrl) = try await follow(url: url, method: "GET", body: nil, contentType: nil)
                let html = String(data: data, encoding: .utf8) ?? ""
                if finalUrl.absoluteString.contains("login") || html.contains("pwdEncryptSalt") {
                    lastError = AcademicError.vpnExpired("校外 aTrust 会话已过期，请重新连接 aTrust")
                    continue
                }
                if http.statusCode >= 400 {
                    lastError = AcademicError.message("无法取得教务通票")
                    continue
                }
                if hasWebProxyToken() { return }
            } catch {
                lastError = error
            }
        }
        if hasWebProxyToken() { return }
        markDisconnected()
        throw lastError ?? AcademicError.vpnExpired("校外 aTrust 会话已过期，请重新连接 aTrust")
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
