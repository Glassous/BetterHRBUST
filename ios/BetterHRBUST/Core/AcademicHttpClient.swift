import Foundation

/// 禁用 URLSession 自动重定向，让客户端逐跳保存 Set-Cookie 并执行同源与网关校验。
final class NoRedirectSessionDelegate: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

final class CookieBox {
    private(set) var cookies: [HTTPCookie] = []
    private let lock = NSLock()

    func store(from response: HTTPURLResponse, url: URL, filter: ((HTTPCookie) -> Bool)? = nil) {
        let header = response.allHeaderFields.reduce(into: [String: String]()) { result, pair in
            if let key = pair.key as? String, let value = pair.value as? String {
                result[key] = value
            }
        }
        let parsed = HTTPCookie.cookies(withResponseHeaderFields: header, for: url)
        let now = Date()
        lock.lock()
        for cookie in parsed {
            if let filter, !filter(cookie) { continue }
            let isExpired = (cookie.expiresDate.map { $0 <= now } ?? false) || cookie.value.isEmpty
            cookies.removeAll {
                $0.name == cookie.name &&
                    $0.domain.caseInsensitiveCompare(cookie.domain) == .orderedSame &&
                    $0.path == cookie.path
            }
            if !isExpired {
                cookies.append(cookie)
            }
        }
        lock.unlock()
    }

    struct SavedCookie: Codable {
        let name, value, domain, path: String
        let secure, httpOnly: Bool
        let expires: Date?

        init(_ cookie: HTTPCookie) {
            name = cookie.name
            value = cookie.value
            domain = cookie.domain
            path = cookie.path
            secure = cookie.isSecure
            httpOnly = cookie.isHTTPOnly
            expires = cookie.expiresDate
        }

        func restore() -> HTTPCookie? {
            var properties: [HTTPCookiePropertyKey: Any] = [
                .name: name, .value: value, .domain: domain, .path: path
            ]
            if secure { properties[.secure] = "TRUE" }
            if httpOnly { properties[HTTPCookiePropertyKey("HttpOnly")] = "TRUE" }
            if let expires {
                guard expires > Date() else { return nil }
                properties[.expires] = expires
            }
            return HTTPCookie(properties: properties)
        }
    }

    func snapshot() -> [SavedCookie] {
        lock.lock()
        defer { lock.unlock() }
        return cookies.map(SavedCookie.init)
    }

    func restore(_ saved: [SavedCookie]) {
        lock.lock()
        defer { lock.unlock() }
        cookies = saved.compactMap { $0.restore() }
    }

    func matchingCookies(for url: URL) -> [HTTPCookie] {
        lock.lock()
        defer { lock.unlock() }
        let now = Date()
        let host = (url.host ?? "").lowercased()
        let isHttps = url.scheme?.lowercased() == "https"
        // URL.path strips a trailing slash, which changes the cookie path match.
        let path = URLComponents(url: url, resolvingAgainstBaseURL: true)?.percentEncodedPath ?? url.path
        let reqPath = path.isEmpty ? "/" : path
        return cookies.filter { cookie in
            if let expires = cookie.expiresDate, expires <= now { return false }
            if cookie.isSecure && !isHttps { return false }
            let rawDomain = cookie.domain.lowercased()
            let domainMatches: Bool
            if rawDomain.hasPrefix(".") {
                let base = String(rawDomain.dropFirst())
                domainMatches = host == base || host.hasSuffix(rawDomain)
            } else {
                domainMatches = host == rawDomain
            }
            guard domainMatches else { return false }
            let cookiePath = cookie.path.isEmpty ? "/" : cookie.path
            if reqPath == cookiePath { return true }
            guard reqPath.hasPrefix(cookiePath) else { return false }
            if cookiePath.hasSuffix("/") { return true }
            let nextIdx = reqPath.index(reqPath.startIndex, offsetBy: cookiePath.count)
            return nextIdx < reqPath.endIndex && reqPath[nextIdx] == "/"
        }.sorted { $0.path.count > $1.path.count }
    }

    func header(for url: URL) -> String {
        matchingCookies(for: url).map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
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

    func discard(_ name: String) {
        lock.lock()
        defer { lock.unlock() }
        cookies.removeAll { $0.name == name }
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

    private let redirectDelegate = NoRedirectSessionDelegate()
    private let session: URLSession

    init(baseUrl: String = officialBase) {
        self.baseUrl = AcademicHttpClient.normalizeBaseUrl(baseUrl)
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.timeoutIntervalForRequest = 12
        config.waitsForConnectivity = false
        self.session = URLSession(configuration: config, delegate: redirectDelegate, delegateQueue: nil)
    }

    deinit {
        session.invalidateAndCancel()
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

    private struct SavedSession: Codable {
        let owner, endpoint: String
        let deadline: Date
        let cookies: [CookieBox.SavedCookie]
    }

    private let sessionLock = NSLock()
    private var sessionOwner: String?
    private var deadline = Date.distantPast
    private var generation = 0
    private static let sessionKey = "academic.session.v1"

    func restoreSession(owner: String) {
        sessionLock.lock()
        defer { sessionLock.unlock() }
        guard let raw = KeychainStore.get(Self.sessionKey),
              let saved = try? JSONDecoder().decode(SavedSession.self, from: Data(raw.utf8)),
              saved.owner == owner, saved.endpoint == baseUrl else { return }
        deadline = saved.deadline
        sessionOwner = owner
        sessionCookies.restore(saved.cookies.filter { ($0.expires ?? deadline) > Date() })
    }

    func persistSession(owner: String) {
        sessionLock.lock()
        defer { sessionLock.unlock() }
        sessionOwner = owner
        // Match Android's upper bound for cookies with no explicit lifetime.
        deadline = Date().addingTimeInterval(7 * 86400)
        saveSessionLocked()
    }

    private func saveSessionLocked() {
        guard let owner = sessionOwner else { return }
        let snapshot = SavedSession(owner: owner, endpoint: baseUrl, deadline: deadline, cookies: sessionCookies.snapshot())
        if let data = try? JSONEncoder().encode(snapshot) {
            KeychainStore.set(String(decoding: data, as: UTF8.self), account: Self.sessionKey)
        }
    }

    @discardableResult
    func forgetSession(clearCookies: Bool = true, expectedGeneration: Int? = nil) -> Bool {
        sessionLock.lock()
        defer { sessionLock.unlock() }
        if let expectedGeneration, expectedGeneration != generation { return false }
        generation += 1
        sessionOwner = nil
        KeychainStore.delete(Self.sessionKey)
        if clearCookies { sessionCookies.clear() }
        return true
    }

    private func requestGeneration() -> Int {
        sessionLock.lock()
        defer { sessionLock.unlock() }
        return generation
    }

    private func accept(_ response: HTTPURLResponse, url: URL, proxy: Bool, epoch: Int) throws {
        sessionLock.lock()
        defer { sessionLock.unlock() }
        guard epoch == generation else { throw CancellationError() }
        storeCookies(from: response, url: url, aTrustContext: proxy)
        if response.value(forHTTPHeaderField: "Set-Cookie") != nil { saveSessionLocked() }
    }

    func setBaseUrl(_ raw: String) {
        if baseUrl != AcademicHttpClient.normalizeBaseUrl(raw) { forgetSession() }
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
        let baseSnapshot = baseUrl
        let url = try resolveRequestUrl("getCaptcha.do?_t=\(Int(Date().timeIntervalSince1970 * 1000))", baseSnapshot: baseSnapshot)
        let referer = try? resolveRequestUrl("common/security/login.jsp", baseSnapshot: baseSnapshot).absoluteString
        let (data, response) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: referer, sessionSensitive: false, preferred: .utf8, baseSnapshot: baseSnapshot)
        let type = (response.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
        if !type.contains("image") && data.count < 20 {
            throw AcademicError.message(L10n.t("验证码图片无效，请重新获取", "Captcha image is invalid. Please fetch a new one."))
        }
        return data
    }

    func checkCaptcha(_ code: String) async -> Bool {
        do {
            let baseSnapshot = baseUrl
            let encoded = code.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? code
            let url = try resolveRequestUrl("checkCaptcha.do?captchaCode=\(encoded)", baseSnapshot: baseSnapshot)
            let (data, _) = try await request(url: url, method: "POST", body: Data(), contentType: "application/x-www-form-urlencoded", referer: nil, sessionSensitive: false, preferred: .utf8, baseSnapshot: baseSnapshot)
            let text = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
            return text != "false"
        } catch {
            return true
        }
    }

    func login(username: String, password: String, captcha: String) async throws -> String {
        let baseSnapshot = baseUrl
        let body = form(["j_username": username, "j_password": password, "j_captcha": captcha], gbk: false)
        let url = try resolveRequestUrl("j_acegi_security_check", baseSnapshot: baseSnapshot)
        let referer = try? resolveRequestUrl("common/security/login.jsp", baseSnapshot: baseSnapshot).absoluteString
        let (data, _) = try await request(url: url, method: "POST", body: body, contentType: "application/x-www-form-urlencoded", referer: referer, sessionSensitive: false, preferred: CharsetDecoder.gbk, baseSnapshot: baseSnapshot)
        return CharsetDecoder.decode(data, contentType: nil, preferred: CharsetDecoder.gbk)
    }

    func logout() async {
        let epoch = requestGeneration()
        let baseSnapshot = baseUrl
        if let url = try? resolveRequestUrl("logout_security_check", baseSnapshot: baseSnapshot) {
            _ = try? await request(url: url, method: "GET", body: nil, contentType: nil, referer: nil, sessionSensitive: false, preferred: .utf8, baseSnapshot: baseSnapshot)
        }
        if epoch == requestGeneration() { sessionCookies.clear() }
    }

    func get(_ path: String, preferred: String.Encoding, sessionSensitive: Bool = true) async throws -> String {
        let baseSnapshot = baseUrl
        let url = try resolveRequestUrl(path, baseSnapshot: baseSnapshot)
        let (data, response) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: baseSnapshot, sessionSensitive: sessionSensitive, preferred: preferred, baseSnapshot: baseSnapshot)
        return CharsetDecoder.decode(data, contentType: response.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
    }

    func post(_ path: String, fields: [String: String], preferred: String.Encoding, gbk: Bool = false, sessionSensitive: Bool = true) async throws -> String {
        let baseSnapshot = baseUrl
        let url = try resolveRequestUrl(path, baseSnapshot: baseSnapshot)
        let (data, response) = try await request(url: url, method: "POST", body: form(fields, gbk: gbk), contentType: "application/x-www-form-urlencoded", referer: baseSnapshot, sessionSensitive: sessionSensitive, preferred: preferred, baseSnapshot: baseSnapshot)
        return CharsetDecoder.decode(data, contentType: response.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
    }

    func postEncoded(_ path: String, encodedBody: String, referer: String? = nil, preferred: String.Encoding = .utf8, sessionSensitive: Bool = true) async throws -> String {
        let baseSnapshot = baseUrl
        let url = try resolveRequestUrl(path, baseSnapshot: baseSnapshot)
        let (data, response) = try await request(
            url: url,
            method: "POST",
            body: Data(encodedBody.utf8),
            contentType: "application/x-www-form-urlencoded; charset=UTF-8",
            referer: referer ?? baseSnapshot,
            sessionSensitive: sessionSensitive,
            preferred: preferred,
            baseSnapshot: baseSnapshot
        )
        return CharsetDecoder.decode(data, contentType: response.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
    }

    func cookiesForWebView(url: URL) -> [HTTPCookie] {
        guard let host = url.host?.lowercased(), !host.isEmpty else { return [] }
        let isOfficialAcademic = host == "jwzx.hrbust.edu.cn" ||
            host == "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn" ||
            host == (URL(string: baseUrl)?.host?.lowercased() ?? "")
        guard isOfficialAcademic else { return [] }
        let acad = academicCookiesWithOfficialPair(for: url).map { cookie -> HTTPCookie in
            guard cookie.domain.lowercased() != host,
                  var props = cookie.properties else { return cookie }
            props[.domain] = host
            props.removeValue(forKey: .secure)
            return HTTPCookie(properties: props) ?? cookie
        }
        guard let gwJar = atrustCookies, isUsingATrust else {
            return acad
        }
        let gw = gwJar.matchingCookies(for: url)
        var merged: [HTTPCookie] = []
        var indexByKey: [String: Int] = [:]
        for cookie in gw + acad {
            let key = "\(cookie.name)|\(cookie.domain.lowercased())|\(cookie.path)"
            if let existing = indexByKey[key] {
                merged[existing] = cookie
            } else {
                indexByKey[key] = merged.count
                merged.append(cookie)
            }
        }
        return merged
    }

    func getBytes(_ path: String) async throws -> Data {
        let baseSnapshot = baseUrl
        let url = try resolveRequestUrl(path, baseSnapshot: baseSnapshot)
        let (data, _) = try await request(url: url, method: "GET", body: nil, contentType: nil, referer: baseSnapshot, sessionSensitive: true, preferred: .utf8, baseSnapshot: baseSnapshot)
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

    private func isAuthEndpoint(_ url: URL) -> Bool {
        let raw = url.absoluteString.lowercased()
        return raw.contains("login") || raw.contains("logout") || raw.contains("getcaptcha") || raw.contains("j_acegi_security_check")
    }

    private func isAllowedPath(_ path: String, base: URL) -> Bool {
        let basePath = base.path.isEmpty ? "/academic/" : (base.path.hasSuffix("/") ? base.path : base.path + "/")
        return path.hasPrefix(basePath) || path.hasPrefix(AcademicHttpClient.portalPrefix)
    }

    private func rewriteOrigin(_ url: URL, to base: URL) -> URL? {
        guard var comps = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        comps.scheme = base.scheme
        comps.host = base.host
        comps.port = base.port
        return comps.url
    }

    private func resolveRequestUrl(_ path: String, baseSnapshot: String) throws -> URL {
        guard let base = URL(string: baseSnapshot) else {
            throw AcademicError.message(L10n.t("教务地址无效", "Invalid Academic Portal URL"))
        }
        let aTrustContext = AcademicHttpClient.isATrustBase(baseSnapshot)
        let resolved: URL
        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            guard let parsed = URL(string: path) else { throw AcademicError.message(L10n.t("教务地址无效", "Invalid Academic Portal URL")) }
            if aTrustContext,
               parsed.host?.lowercased() == "jwzx.hrbust.edu.cn",
               isAllowedPath(parsed.path, base: base),
               let rewritten = rewriteOrigin(parsed, to: base) {
                resolved = rewritten
            } else {
                resolved = parsed
            }
        } else if path.hasPrefix("/homepage/") || path.hasPrefix("homepage/") {
            let origin = URL(string: "\(base.scheme ?? "http")://\(base.host ?? "jwzx.hrbust.edu.cn")\(base.port.map { ":\($0)" } ?? "")/")
            let cleaned = path.hasPrefix("/") ? path : "/\(path)"
            guard let portalUrl = URL(string: cleaned, relativeTo: origin)?.absoluteURL else {
                throw AcademicError.message(L10n.t("门户地址无效", "Invalid portal URL"))
            }
            resolved = portalUrl
        } else {
            let trimmed = path.hasPrefix("/academic/") ? String(path.dropFirst("/academic/".count)) : path
            guard let academicUrl = URL(string: trimmed, relativeTo: base)?.absoluteURL else {
                throw AcademicError.message(L10n.t("教务地址无效", "Invalid Academic Portal URL"))
            }
            resolved = academicUrl
        }
        guard resolved.host?.lowercased() == base.host?.lowercased(),
              resolved.user == nil,
              resolved.password == nil,
              isAllowedPath(resolved.path, base: base),
              let normalized = rewriteOrigin(resolved, to: base) else {
            throw AcademicError.message(L10n.t("拒绝请求非同源教务地址", "Refused a cross-origin Academic Portal request"))
        }
        return normalized
    }

    private func resolveRedirectTarget(_ target: URL, baseSnapshot: String) throws -> URL {
        guard let base = URL(string: baseSnapshot) else {
            throw AcademicError.message(L10n.t("教务地址无效", "Invalid Academic Portal URL"))
        }
        let aTrustContext = AcademicHttpClient.isATrustBase(baseSnapshot)
        if aTrustContext && ATrustClient.isATrustLoginRedirect(target) {
            onVpnExpired?()
            throw AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
        }
        if aTrustContext && ATrustClient.isATrustVerifyUrl(target) {
            return target
        }
        if aTrustContext,
           target.host?.lowercased() == base.host?.lowercased(),
           let items = URLComponents(url: target, resolvingAgainstBaseURL: false)?.queryItems,
           items.contains(where: { $0.name == "sdpAppCode" }),
           let normalized = rewriteOrigin(target, to: base) {
            return normalized
        }
        return try resolveRequestUrl(target.absoluteString, baseSnapshot: baseSnapshot)
    }

    private func isHomepagePath(_ path: String) -> Bool {
        let lower = path.lowercased()
        return lower == "/homepage" || lower.hasPrefix(AcademicHttpClient.portalPrefix)
    }

    private func storeCookies(from response: HTTPURLResponse, url: URL, aTrustContext: Bool) {
        guard let gwJar = atrustCookies, aTrustContext else {
            sessionCookies.store(from: response, url: url) { cookie in
                !(cookie.name.caseInsensitiveCompare("JSESSIONID") == .orderedSame &&
                    self.isHomepagePath(cookie.path))
            }
            return
        }
        if ATrustClient.isATrustPortalUrl(url) {
            gwJar.store(from: response, url: url) { $0.name.lowercased() != "jsessionid" }
            return
        }
        gwJar.store(from: response, url: url) { ATrustClient.isGatewayCookieName($0.name) }
        sessionCookies.store(from: response, url: url) { cookie in
            if ATrustClient.isGatewayCookieName(cookie.name) { return false }
            if cookie.name.caseInsensitiveCompare("JSESSIONID") == .orderedSame &&
                self.isHomepagePath(cookie.path) {
                return false
            }
            return true
        }
    }

    private func academicCookiesWithOfficialPair(for url: URL) -> [HTTPCookie] {
        let direct = sessionCookies.matchingCookies(for: url)
        if direct.contains(where: { $0.name.caseInsensitiveCompare("JSESSIONID") == .orderedSame }) {
            return direct
        }
        // 校园网直连与官方 aTrust 代理指向同一台教务服务器，仅在两者之间复用有效 JSESSIONID；
        // 第三方自定义镜像绝不共享。
        let host = (url.host ?? "").lowercased()
        let pairedHost: String?
        if host == "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn" {
            pairedHost = "jwzx.hrbust.edu.cn"
        } else if host == "jwzx.hrbust.edu.cn" {
            pairedHost = "jwzx-hrbust-edu-cn.atrust.hrbust.edu.cn"
        } else {
            pairedHost = nil
        }
        guard let pairedHost,
              var comps = URLComponents(url: url, resolvingAgainstBaseURL: false) else {
            return direct
        }
        comps.host = pairedHost
        guard let pairedUrl = comps.url else { return direct }
        let paired = sessionCookies.matchingCookies(for: pairedUrl)
        if paired.isEmpty { return direct }
        if direct.isEmpty { return paired }
        var merged = paired
        for c in direct {
            merged.removeAll { $0.name == c.name && $0.path == c.path }
            merged.append(c)
        }
        return merged.sorted { $0.path.count > $1.path.count }
    }

    private func cookieHeader(for url: URL, aTrustContext: Bool) -> String {
        guard let gwJar = atrustCookies, aTrustContext else {
            return academicCookiesWithOfficialPair(for: url).map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
        }
        if ATrustClient.isATrustPortalUrl(url) {
            return gwJar.header(for: url)
        }
        let gw = gwJar.matchingCookies(for: url)
        let acad = academicCookiesWithOfficialPair(for: url)
        if gw.isEmpty {
            return acad.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
        }
        var merged: [HTTPCookie] = []
        var indexByKey: [String: Int] = [:]
        for cookie in gw + acad {
            let key = "\(cookie.name)|\(cookie.domain.lowercased())|\(cookie.path)"
            if let existing = indexByKey[key] {
                merged[existing] = cookie
            } else {
                indexByKey[key] = merged.count
                merged.append(cookie)
            }
        }
        merged.sort { $0.path.count > $1.path.count }
        return merged.map { "\($0.name)=\($0.value)" }.joined(separator: "; ")
    }

    private func request(
        url: URL,
        method: String,
        body: Data?,
        contentType: String?,
        referer: String?,
        sessionSensitive: Bool,
        preferred: String.Encoding,
        baseSnapshot: String
    ) async throws -> (Data, HTTPURLResponse) {
        let aTrustContext = AcademicHttpClient.isATrustBase(baseSnapshot)
        let epoch = requestGeneration()
        var current = url
        var currentMethod = method
        var currentBody = body
        var currentContentType = contentType
        var currentReferer = referer
        for _ in 0..<10 {
            var req = URLRequest(url: current)
            req.httpMethod = currentMethod
            req.httpBody = currentBody
            req.setValue(AcademicHttpClient.userAgent, forHTTPHeaderField: "User-Agent")
            req.setValue("text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8", forHTTPHeaderField: "Accept")
            req.setValue("zh-CN,zh;q=0.9", forHTTPHeaderField: "Accept-Language")
            req.setValue("no-store", forHTTPHeaderField: "Cache-Control")
            if let currentContentType { req.setValue(currentContentType, forHTTPHeaderField: "Content-Type") }
            if !ATrustClient.isATrustPortalUrl(current), let currentReferer {
                req.setValue(currentReferer, forHTTPHeaderField: "Referer")
            }
            let cookie = cookieHeader(for: current, aTrustContext: aTrustContext)
            guard epoch == requestGeneration() else { throw CancellationError() }
            if !cookie.isEmpty { req.setValue(cookie, forHTTPHeaderField: "Cookie") }
            let (data, response) = try await session.data(for: req)
            guard let http = response as? HTTPURLResponse else { throw AcademicError.message(L10n.t("无效响应", "Invalid response")) }
            try accept(http, url: current, proxy: aTrustContext, epoch: epoch)
            if [301, 302, 303, 307, 308].contains(http.statusCode) {
                let location = http.value(forHTTPHeaderField: "Location")
                let target = location.flatMap { URL(string: $0, relativeTo: current)?.absoluteURL }
                if aTrustContext, let target {
                    if ATrustClient.isATrustLoginRedirect(target) {
                        onVpnExpired?()
                        throw AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
                    }
                    if currentMethod == "POST" && ATrustClient.isATrustVerifyUrl(target) {
                        onVpnExpired?()
                        throw AcademicError.vpnExpired(L10n.t("校外 aTrust 通票需要续签，请先重新连接或刷新后再提交", "Off-Campus aTrust VPN ticket needs renewal. Reconnect or refresh before submitting."))
                    }
                }
                if currentMethod == "POST" && (http.statusCode == 307 || http.statusCode == 308) {
                    throw AcademicError.message(L10n.t("教务要求重新提交表单，已停止以避免重复提交", "The Academic Portal asked to resubmit the form. Stopped to avoid a duplicate submit."))
                }
                if currentMethod == "POST" && current.path.hasPrefix("/academic/eva/") {
                    return (Data(), http)
                }
                guard location != nil else { throw AcademicError.message(L10n.t("教务跳转缺少目标地址", "Academic Portal redirect is missing a target URL")) }
                guard let target else { throw AcademicError.message(L10n.t("教务跳转地址无效", "Academic Portal redirect URL is invalid")) }
                // 校外登录的 302 可能指向代理之外的门户。Cookie 已保存，
                // 只跟进教务登录页以读取失败原因，其余落地页交给上层用个人资料接口核验。
                let cleanTargetPath = target.path.split(separator: ";", maxSplits: 1).first.map(String.init) ?? target.path
                if aTrustContext && currentMethod == "POST" &&
                    current.path == "/academic/j_acegi_security_check" &&
                    !cleanTargetPath.lowercased().hasSuffix("/login.jsp") {
                    return (Data(), http)
                }
                let nextUrl = try resolveRedirectTarget(target, baseSnapshot: baseSnapshot)
                if ATrustClient.effectiveAuthority(nextUrl) != ATrustClient.effectiveAuthority(current) ||
                    ATrustClient.isATrustVerifyUrl(nextUrl) {
                    currentReferer = nil
                }
                current = nextUrl
                currentMethod = "GET"
                currentBody = nil
                currentContentType = nil
                continue
            }
            if aTrustContext && ATrustClient.isATrustPortalUrl(current) {
                onVpnExpired?()
                throw AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
            }
            if http.statusCode >= 500 {
                throw AcademicError.message(L10n.t("教务服务暂时不可用", "Academic service unavailable"))
            }
            let respContentType = (http.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
            let isImageResponse = respContentType.hasPrefix("image/")
            if !isImageResponse {
                let html = CharsetDecoder.decode(data, contentType: http.value(forHTTPHeaderField: "Content-Type"), preferred: preferred)
                if aTrustContext, data.count <= 32768,
                   let jsVerify = ATrustClient.extractVerifyJsRedirect(html: html, currentUrl: current) {
                    if currentMethod == "POST" {
                        onVpnExpired?()
                        throw AcademicError.vpnExpired(L10n.t("校外 aTrust 通票需要续签，请先重新连接或刷新后再提交", "Off-Campus aTrust VPN ticket needs renewal. Reconnect or refresh before submitting."))
                    }
                    current = jsVerify
                    currentMethod = "GET"
                    currentBody = nil
                    currentContentType = nil
                    currentReferer = nil
                    continue
                }
                if aTrustContext && ATrustClient.looksLikeATrustPortalHtml(html) {
                    onVpnExpired?()
                    throw AcademicError.vpnExpired(L10n.t("校外 aTrust 会话已过期，请重新连接 aTrust", "Off-Campus aTrust VPN session expired. Please reconnect aTrust."))
                }
                // 网关跳转、门户地址和壳页已在上方判定；正常教务代理也是 aTrust 子域，这里只判断教务会话。
                if sessionSensitive && !isAuthEndpoint(url) {
                    if current.path.hasPrefix(AcademicHttpClient.portalPrefix) {
                        return (data, http)
                    }
                    if http.statusCode == 401 || AcademicParsers.isLoginPage(html) || current.absoluteString.lowercased().contains("login") {
                        guard forgetSession(expectedGeneration: epoch) else { throw CancellationError() }
                        onSessionExpired?()
                        throw AcademicError.sessionExpired
                    }
                }
            }
            return (data, http)
        }
        throw AcademicError.message(L10n.t("重定向次数过多", "Too many redirects"))
    }
}
