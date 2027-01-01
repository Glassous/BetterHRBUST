import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

private final class GatewayMock: URLProtocol {
    static var portalOnline = true
    static var status = 200
    static var renew = false
    static var rootWorks = false
    static var landing: String?
    static var portalFailure = false
    static var visits = 0
    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        let url = request.url!
        let isPortal = url.host == ATrustClient.portalHost
        let code = isPortal ? (Self.portalFailure ? 503 : 200) : ((Self.rootWorks && url.path == "/") ? 200 : Self.status)
        let body: String
        var headers = ["Content-Type": "text/html; charset=utf-8"]
        if isPortal {
            body = "{\"code\":0,\"data\":{\"isLogin\":\(Self.portalOnline),\"isOnline\":\(Self.portalOnline)}}"
        } else {
            Self.visits += 1
            if let landing=Self.landing { headers["Location"]=landing }
            body = "<html>synthetic academic page</html>"
            if Self.renew { headers["Set-Cookie"] = "sdp_user_token=synthetic-renewed; Path=/" }
        }
        let response = HTTPURLResponse(url: url, statusCode: code, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(body.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

@main struct ATrustOnlineProofFixture {
    static func main() async {
        let original = AcademicHttpClient()
        let url = URL(string: AcademicHttpClient.officialBase)!
        let response = HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil,
            headerFields: ["Set-Cookie": "JSESSIONID=synthetic; Path=/academic/; HttpOnly"])!
        original.sessionCookies.store(from: response, url: url)
        original.persistSession(owner: "a")
        let restored = AcademicHttpClient()
        restored.restoreSession(owner: "a")
        precondition(restored.sessionCookies.header(for: url).contains("JSESSIONID=synthetic"))
        let other = AcademicHttpClient()
        other.restoreSession(owner: "b")
        precondition(other.sessionCookies.header(for: url).isEmpty)
        let remote = AcademicHttpClient(baseUrl: "https://fixture.invalid/academic/")
        remote.restoreSession(owner: "a")
        precondition(remote.sessionCookies.snapshot().isEmpty)
        restored.forgetSession()
        other.restoreSession(owner: "a")
        precondition(other.sessionCookies.snapshot().isEmpty)
        print("PASS academic session restore, isolation and logout")
        struct Case {
            var name: String
            var portal: Bool
            var cookie: String
            var code: Int
            var renew: Bool
            var cached: Bool
            var online: Bool
            var rootWorks: Bool = false
            var landing: String? = nil
            var portalFailure: Bool = false
        }
        let cases = [
            Case(name:"portal only",portal:true,cookie:"",code:200,renew:false,cached:false,online:false),
            Case(name:"valid token",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:200,renew:false,cached:true,online:true),
            Case(name:"wrong path",portal:true,cookie:"sdp_user_token=synthetic; Path=/private",code:200,renew:false,cached:false,online:false),
            Case(name:"secure token cleartext",portal:true,cookie:"sdp_user_token=synthetic; Path=/; Secure",code:200,renew:false,cached:false,online:false),
            Case(name:"token denied",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:403,renew:false,cached:true,online:false),
            Case(name:"upstream outage",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:500,renew:false,cached:true,online:false),
            Case(name:"portal expired proxy works",portal:false,cookie:"sdp_user_token=synthetic; Path=/",code:200,renew:false,cached:true,online:true),
            Case(name:"token renewal",portal:true,cookie:"",code:200,renew:true,cached:false,online:true),
            Case(name:"root only accessible",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:403,renew:false,cached:true,online:false,rootWorks:true),
            Case(name:"official landing",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:302,renew:false,cached:true,online:true,landing:"http://jwzx.hrbust.edu.cn/academic/index.jsp"),
            Case(name:"unrelated redirect",portal:true,cookie:"sdp_user_token=synthetic; Path=/",code:302,renew:false,cached:true,online:false,landing:"https://example.invalid/"),
            Case(name:"portal outage without token",portal:false,cookie:"",code:200,renew:false,cached:false,online:false,portalFailure:true),
            Case(name:"portal outage with usable token",portal:false,cookie:"sdp_user_token=synthetic; Path=/",code:200,renew:false,cached:true,online:true,portalFailure:true)
        ]
        var failures: [String] = []
        for tc in cases {
            GatewayMock.portalOnline = tc.portal
            GatewayMock.status = tc.code
            GatewayMock.renew = tc.renew
            GatewayMock.rootWorks = tc.rootWorks
            GatewayMock.landing = tc.landing
            GatewayMock.portalFailure = tc.portalFailure
            GatewayMock.visits = 0
            let configuration = URLSessionConfiguration.ephemeral
            configuration.protocolClasses = [GatewayMock.self]
            let c = ATrustClient(configuration:configuration)
            let portal = URL(string: ATrustClient.portalBase)!
            let academic = URL(string: ATrustClient.webProxyBase)!
            func insert(_ header: String, at url: URL) {
                let response = HTTPURLResponse(url:url,statusCode:200,httpVersion:"HTTP/1.1",headerFields:["Set-Cookie":header])!
                c.cookies.store(from:response,url:url)
            }
            insert("sid=synthetic; Path=/", at: portal)
            if !tc.cookie.isEmpty { insert(tc.cookie, at: academic) }
            c.snapshotLocalStatus()
            if c.status.connected != tc.cached { failures.append("\(tc.name): local status") }
            let online = await c.checkOnline()
            if online != tc.online || c.status.connected != tc.online { failures.append("\(tc.name): explicit check returned \(online)") }
            if GatewayMock.visits == 0 && !(tc.portalFailure && tc.cookie.isEmpty) { failures.append("\(tc.name): did not probe academic endpoint") }
            if tc.code == 500 && !c.hasWebProxyToken() { failures.append("\(tc.name): transient error erased saved token") }
            let startup = StartupHarness(c)
            await startup.verifyATrustOnStartup()
            if tc.portalFailure && c.cookies.value("sid") == nil { failures.append("\(tc.name): startup erased retryable portal") }
            if startup.connectionMode != .atrust { failures.append("\(tc.name): startup switched connection mode") }
            if tc.code == 500 && !c.hasWebProxyToken() { failures.append("\(tc.name): startup erased retryable token") }
        }
        if !failures.isEmpty {
            for failure in failures { print("FAIL",failure) }
            exit(1)
        }
        print("ATrustOnlineProofFixture: 13 cases passed")
    }
}
