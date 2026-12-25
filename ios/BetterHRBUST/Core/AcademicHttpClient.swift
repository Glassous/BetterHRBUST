import Foundation

final class CookieBox {
    private(set) var cookies: [HTTPCookie] = []
    private let lock = NSLock()

    func store(from response: HTTPURLResponse, url: URL) {
        let header = response.allHeaderFields.reduce(into: [String: String]()) { result, pair in
            if let key = pair.key as? String, let value = pair.value as? String {
                result[key] = value
            }
        }
        let parsed = HTTPCookie.cookies(withResponseHeaderFields: header, for: url)
        lock.lock()
        for cookie in parsed {
            cookies.removeAll { $0.name == cookie.name && $0.domain == cookie.domain && $0.path == cookie.path }
            cookies.append(cookie)
        }
        lock.unlock()
    }

    func header(for url: URL) -> String {
        lock.lock()
        defer { lock.unlock() }
        let host = url.host ?? ""
        let matched = cookies.filter { cookie in
            host == cookie.domain || host.hasSuffix(cookie.domain.hasPrefix(".") ? cookie.domain : ".\(cookie.domain)") || cookie.domain.contains(host)
        }
        return matched.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
    }

    func clear(except names: Set<String> = []) {
        lock.lock()
        if names.isEmpty {
            cookies.removeAll()
        } else {
            cookies.removeAll { !names.contains($0.name) }
        }
        lock.unlock()
    }

    func value(_ name: String) -> String? {
        lock.lock(); defer { lock.unlock() }
        return cookies.first { $0.name == name }?.value
    }

    func importHeader(_ header: String, domain: String) {
        lock.lock()
        for part in header.split(separator: ";") {
            let pair = part.split(separator: "=", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
            guard pair.count == 2 else { continue }
            if let cookie = HTTPCookie(properties: [
                .name: pair[0], .value: pair[1], .domain: domain, .path: "/"
            ]) {
                cookies.removeAll { $0.name == cookie.name }
                cookies.append(cookie)
            }
        }
        lock.unlock()
    }
}

final class AcademicHttpClient {
    static let officialBase = "http://jwzx.hrbust.edu.cn/academic/"
    static let atrustBase = "http://jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn:1080/academic/"
    static let portalPrefix = "/homepage/"
    private static let userAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"

    var baseUrl: String
    let sessionCookies = CookieBox()
    var atrustCookies: CookieBox?
    var onSessionExpired: (() -> Void)?
    var onVpnExpired: (() -> Void)?

    private let session: URLSession

    init(baseUrl: String = officialBase) {
        self.baseUrl = AcademicHttpClient.normalizeBaseUrl(baseUrl)
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.timeoutIntervalForRequest = 12
        config.waitsForConnectivity = false
        self.session = URLSession(configuration: config)
    }

    var isUsingATrust: Bool { AcademicHttpClient.isATrustBase(baseUrl) }

    static func isOfficialBase(_ raw: String) -> Bool {
        normalizeBaseUrl(raw).caseInsensitiveCompare(officialBase) == .orderedSame
    }

    static func isATrustBase(_ raw: String) -> Bool {
        guard let host = URL(string: raw.contains("://") ? raw : "http://\(raw)")?.host else { return false }
        return host == "atrust.hrbust.edu.cn" || host.hasSuffix(".atrust.hrbust.edu.cn")
    }

    static func normalizeBaseUrl(_ raw: String) -> String {
        normalizeBaseUrlOrNull(raw) ?? officialBase
    }

    static func normalizeBaseUrlOrNull(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return nil }
        let candidate = (trimmed.lowercased().hasPrefix("http://") || trimmed.lowercased().hasPrefix("https://")) ? trimmed : "http://\(trimmed)"
        guard var comps = URLComponents(string: candidate), let scheme = comps.scheme?.lowercased(), scheme == "http" || scheme == "https", let host = comps.host, !host.isEmpty else { return nil }
        if comps.user != nil || comps.password != nil { return nil }
        if host == "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn" {
            return atrustBase
        }
        var path = comps.path
        if path.isEmpty || path == "/" || path == "/academic" { path = "/academic/" }
        if !path.hasSuffix("/") { path += "/" }
        comps.path = path
        comps.query = nil
        comps.fragment = nil
        comps.user = nil
        comps.password = nil
        return comps.string
    }

    func setBaseUrl(_ raw: String) {
        baseUrl = AcademicHttpClient.normalizeBaseUrl(raw.isEmpty ? AcademicHttpClient.officialBase : raw)
    }

    func resolve(_ path: String) -> URL? {
        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            return URL(string: path)
        }
        if path.hasPrefix("/homepage/") || path.hasPrefix("homepage/") {
            let origin = URL(string: baseUrl).flatMap { URL(string: "\($0.scheme ?? "http")://\($0.host ?? "jwzx.hrbust.edu.cn")\($0.port.map { ":\($0)" } ?? "")") }
            let cleaned = path.hasPrefix("/") ? path : "/\(path)"
            return URL(string: cleaned, relativeTo: origin)?.absoluteURL
        }
        return URL(string: path, relativeTo: URL(string: baseUrl))?.absoluteURL
    }

    func downloadCaptcha() async throws -> Data {
        let url = resolve("getCaptcha.do?_t=\(Int(Date().timeIntervalSince1970 * 1000))")!
        let (data, response) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: resolve("common/security/login.jsp")?.absoluteString, sessionSensitive: false, preferred: .utf8)
        let type = (response.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
        if !type.contains("image") && data.count < 20 {
            throw AcademicError.message("验证码图片无效，请重新获取")
        }
        return data
    }

    func checkCaptcha(_ code: String) async -> Bool {
        do {
            let url = resolve("checkCaptcha.do?captchaCode=\(code.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? code)")!
            let (data, _) = try await request(url: url, method: "POST", body: Data(), contentType: "application/x-www-form-urlencoded", referer: nil, sessionSensitive: false, preferred: .utf8)
            let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
            return text != "false"
        } catch {
            return true
        }
    }

    func login(username: String, password: String, captcha: String) async throws -> String {
        let body = form(["j_username": username, "j_password": password, "j_captcha": captcha], gbk: false)
        let url = resolve("j_acegi_security_check")!
        let (data, _) = try await request(url: url, method: "POST", body: body, contentType: "application/x-www-form-urlencoded", referer: resolve("common/security/login.jsp")?.absoluteString, sessionSensitive: false, preferred: CharsetDecoder.gbk)
        return CharsetDecoder.decode(data, contentType: nil, preferred: CharsetDecoder.gbk)
    }

    func logout() async {
        if let url = resolve("logout_security_check") {
            _ = try? await request(url: url, method: "GET", body: nil, contentType: nil, referer: nil, sessionSensitive: false, preferred: .utf8)
        }
        sessionCookies.clear()
    }

    func get(_ path: String, preferred: String.Encoding, sessionSensitive: Bool = true) async throws -> String {
        guard let url = resolve(path) else { throw AcademicError.message("无效地址") }
        let (data, response) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: baseUrl, sessionSensitive: sessionSensitive, preferred: preferred)
        return CharsetDecoder.decode(data, contentType: response.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
    }

    func post(_ path: String, fields: [String: String], preferred: String.Encoding, gbk: Bool = false, sessionSensitive: Bool = true) async throws -> String {
        guard let url = resolve(path) else { throw AcademicError.message("无效地址") }
        let (data, response) = try await request(url: url, method: "POST", body: form(fields, gbk: gbk), contentType: "application/x-www-form-urlencoded", referer: baseUrl, sessionSensitive: sessionSensitive, preferred: preferred)
        return CharsetDecoder.decode(data, contentType: response.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
    }

    func getBytes(_ path: String) async throws -> Data {
        guard let url = resolve(path) else { throw AcademicError.message("无效地址") }
        let (data, _) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: baseUrl, sessionSensitive: true, preferred: .utf8)
        return data
    }

    private func form(_ fields: [String: String], gbk: Bool) -> Data {
        let encoded = fields.map { key, value in
            let k = key.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? key
            if gbk {
                let bytes = CharsetDecoder.encodeGBK(value).map { String(format: "%%%02X", $0) }.joined()
                return "\(k)=\(bytes)"
            }
            let v = value.addingPercentEncoding(withAllowedCharacters: CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")) ?? value
            return "\(k)=\(v)"
        }.joined(separator: "&")
        return Data(encoded.utf8)
    }

    private func request(url: URL, method: String, body: Data?, contentType: String?, referer: String?, sessionSensitive: Bool, preferred: String.Encoding) async throws -> (Data, HTTPURLResponse) {
        var current = url
        var currentMethod = method
        var currentBody = body
        for _ in 0..<10 {
            var req = URLRequest(url: current)
            req.httpMethod = currentMethod
            req.httpBody = currentBody
            req.setValue(AcademicHttpClient.userAgent, forHTTPHeaderField: "User-Agent")
            if let contentType { req.setValue(contentType, forHTTPHeaderField: "Content-Type") }
            if let referer { req.setValue(referer, forHTTPHeaderField: "Referer") }
            var cookie = sessionCookies.header(for: current)
            if let extra = atrustCookies?.header(for: current), !extra.isEmpty {
                cookie = cookie.isEmpty ? extra : "\(cookie); \(extra)"
            }
            if !cookie.isEmpty { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else { throw AcademicError.message("无效响应") }
            sessionCookies.store(from: http, url: current)
            atrustCookies?.store(from: http, url: current)
            if (300...399).contains(http.statusCode), let location = http.value(forHTTPHeaderField: "Location"), let next = URL(string: location, relativeTo: current)?.absoluteURL {
                if isUsingATrust && (next.absoluteString.contains("authserver/login") || next.host == "atrust.hrbust.edu.cn" && next.path.contains("login")) {
                    onVpnExpired?()
                    throw AcademicError.vpnExpired("校外 aTrust 会话已过期，请重新连接 aTrust")
                }
                current = next
                currentMethod = "GET"
                currentBody = nil
                continue
            }
            if sessionSensitive {
                let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
                let path = current.path.lowercased()
                let authFlow = path.contains("login") || path.contains("getcaptcha") || path.contains("j_acegi") || path.contains("logout")
                if !authFlow && (http.statusCode == 401 || AcademicParsers.isLoginPage(html) || current.absoluteString.lowercased().contains("login.jsp")) {
                    if current.path.contains("/homepage/") {
                        return (data, http)
                    }
                    onSessionExpired?()
                    throw AcademicError.sessionExpired
                }
            }
            return (data, http)
        }
        throw AcademicError.message("重定向次数过多")
    }
}
