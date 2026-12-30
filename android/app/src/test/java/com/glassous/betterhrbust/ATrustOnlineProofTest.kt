package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.network.ATrustClient
import com.glassous.betterhrbust.core.network.ATrustCookieJar
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

class ATrustOnlineProofTest {
    @Test fun portalAndAcademicProofAreIndependent() = runBlocking {
        data class Case(val name: String, val portal: Boolean, val path: String?, val secure: Boolean, val http: Int, val renew: Boolean, val online: Boolean, val rootWorks: Boolean = false, val landing: String? = null, val portalFailure: Boolean = false)
        val cases = listOf(
            Case("portal only", true, null, false, 200, false, false),
            Case("valid token", true, "/", false, 200, false, true),
            Case("wrong path", true, "/private", false, 200, false, false),
            Case("secure token cleartext", true, "/", true, 200, false, false),
            Case("token denied", true, "/", false, 403, false, false),
            Case("upstream outage", true, "/", false, 500, false, false),
            Case("portal expired proxy works", false, "/", false, 200, false, true),
            Case("token renewal", true, null, false, 200, true, true),
            Case("root only accessible", true, "/", false, 403, false, false, rootWorks = true),
            Case("official landing",true,"/",false,302,false,true,landing="http://jwzx.hrbust.edu.cn/academic/index.jsp"),
            Case("unrelated redirect",true,"/",false,302,false,false,landing="https://example.invalid/"),
            Case("portal outage without token",false,null,false,200,false,false,portalFailure=true),
            Case("portal outage with usable token",false,"/",false,200,false,true,portalFailure=true)
        )
        val failures = mutableListOf<String>()
        for (case in cases) {
            val portal = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val academic = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val portalBase = "http://127.0.0.1:${portal.address.port}"
            val academicBase = "http://127.0.0.1:${academic.address.port}/academic/"
            val visits = AtomicInteger()
            portal.createContext("/") { ex ->
                val bytes = """{"code":0,"data":{"isLogin":${case.portal},"isOnline":${case.portal}}}""".toByteArray()
                ex.sendResponseHeaders(if (case.portalFailure) 503 else 200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            academic.createContext("/") { ex ->
                visits.incrementAndGet()
                case.landing?.let { ex.responseHeaders.add("Location",it) }
                if (case.renew) ex.responseHeaders.add("Set-Cookie", "sdp_user_token=synthetic-renewed; Path=/")
                val body = "<html>synthetic academic page</html>".toByteArray()
                ex.sendResponseHeaders(if (case.rootWorks && ex.requestURI.path == "/") 200 else case.http, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            portal.start()
            academic.start()
            try {
                val jar = ATrustCookieJar()
                val portalUrl = portalBase.toHttpUrl()
                val proxyUrl = academicBase.toHttpUrl()
                jar.saveFromResponse(portalUrl, listOf(Cookie.Builder().name("sid").value("synthetic-sid").path("/").hostOnlyDomain(portalUrl.host).build()))
                if (case.path != null) {
                    val token = Cookie.Builder().name("sdp_user_token").value("synthetic-token").path(case.path).hostOnlyDomain(proxyUrl.host)
                    if (case.secure) token.secure()
                    jar.saveFromResponse(proxyUrl, listOf(token.build()))
                }
                val client = ATrustClient(jar, portalOrigin = portalBase, casOrigin = portalBase, academicBaseUrl = academicBase)
                val cached = case.path == "/" && !case.secure
                if (client.snapshotLocalStatus().connected != cached) failures += "${case.name}: invalid local status"
                val result = runCatching { client.checkOnline() }
                if (result.isFailure || result.getOrNull()?.connected != case.online) failures += "${case.name}: online result ${result.getOrNull()} / ${result.exceptionOrNull()?.message}"
                if (visits.get() == 0 && !(case.portalFailure && case.path == null)) failures += "${case.name}: no academic probe"
                if (case.portalFailure && !jar.hasPortalSession(portalUrl.host)) failures += "${case.name}: transient failure erased portal"
                if (case.http == 500 && jar.loadForRequest(proxyUrl).none { it.name == "sdp_user_token" }) failures += "${case.name}: transient failure erased token"
            } finally {
                academic.stop(0)
                portal.stop(0)
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
