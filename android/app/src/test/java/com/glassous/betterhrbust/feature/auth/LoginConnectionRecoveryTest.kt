package com.glassous.betterhrbust.feature.auth

import com.sun.net.httpserver.HttpServer
import org.junit.Assert.*
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO

class LoginConnectionRecoveryTest {
    private fun alternate(mode: String?, ready: Boolean = true, failed: Boolean = false,
                          gateway: Boolean = true, busy: Boolean = false, manual: Boolean = false,
                          attempted: Boolean = false) =
        LoginConnectionRecovery.alternate(mode,ready,gateway,failed,busy,manual,attempted)

    @Test fun bothWorkingRoutesAreReusedRegardlessOfPhysicalLocation() {
        assertNull(alternate("direct"))
        assertNull(alternate("atrust"))
        assertNull(alternate("direct", gateway=false))
        assertEquals(LoginConnectionRecovery.Presentation.READY,
            LoginConnectionRecovery.presentation("atrust",true,true,true,false,false,false))
        assertEquals(LoginConnectionRecovery.Presentation.READY,
            LoginConnectionRecovery.presentation("direct",true,false,true,false,false,false))
    }

    @Test fun onlyReadyOfficialAlternateIsTriedWhenSelectedRouteFails() {
        assertEquals("atrust",alternate("direct", failed=true))
        assertNull(alternate("direct", failed=true,gateway=false))
        assertEquals("direct",alternate("atrust", gateway=false))
        assertEquals("direct",alternate("atrust", failed=true))
        assertNull(alternate("atrust", ready=false, gateway=false))
    }

    @Test fun explicitCustomAndBusyPathsAreNeverAutomaticallyReplaced() {
        for (mode in listOf("direct","atrust","custom",null)) {
            assertNull(alternate(mode, failed=true, manual=true))
            assertNull(alternate(mode, failed=true, busy=true))
            assertNull(alternate(mode, failed=true, attempted=true))
        }
        assertNull(alternate("custom", failed=true, gateway=true))
    }

    @Test fun failureAndCheckingHaveDifferentPrimaryPresentation() {
        val p = LoginConnectionRecovery::presentation
        assertEquals(LoginConnectionRecovery.Presentation.NEED_GATEWAY,p("atrust",true,false,false,false,true,false))
        assertEquals(LoginConnectionRecovery.Presentation.RETRY,p("direct",true,false,false,false,true,false))
        assertEquals(LoginConnectionRecovery.Presentation.CONNECTING,p("direct",true,false,false,false,true,true))
        assertEquals(LoginConnectionRecovery.Presentation.CONNECTING,p("atrust",true,true,false,true,false,false))
        assertEquals(LoginConnectionRecovery.Presentation.CUSTOM_DRAFT,p("custom",false,false,false,false,false,false))
        assertEquals(LoginConnectionRecovery.Presentation.PREPARING,p(null,false,false,false,false,false,false))
    }

    @Test fun invalidImageHtmlHttpErrorRedirectAndOversizedImageCannotAuthorizeSwitch() {
        assertTrue(LoginConnectionRecovery.verifiedProbe(200,"image",100,40))
        for (code in listOf(302,401,403,500,503)) assertFalse(LoginConnectionRecovery.verifiedProbe(code,"image",100,40))
        assertFalse(LoginConnectionRecovery.verifiedProbe(200,"text",100,40))
        assertFalse(LoginConnectionRecovery.verifiedProbe(200,"image",-1,-1))
        assertFalse(LoginConnectionRecovery.verifiedProbe(200,"image",4096,40))
    }

    @Test fun actualLoopbackImageAndHtmlResponsesAuthorizeOnlyVerifiedCandidateOnce() {
        val hits = AtomicInteger()
        val image = ByteArrayOutputStream().use {
            ImageIO.write(BufferedImage(100,40,BufferedImage.TYPE_INT_RGB),"png",it)
            it.toByteArray()
        }
        val server=HttpServer.create(InetSocketAddress("127.0.0.1",0),0)
        server.createContext("/direct") { ex ->
            hits.incrementAndGet()
            assertEquals("GET",ex.requestMethod)
            assertNull(ex.requestHeaders.getFirst("Authorization"))
            assertNull(ex.requestHeaders.getFirst("Cookie"))
            assertEquals(-1,ex.requestBody.read())
            val bytes="gateway login page".toByteArray()
            ex.responseHeaders.set("Content-Type","text/html")
            ex.sendResponseHeaders(200,bytes.size.toLong());ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/atrust") { ex ->
            hits.incrementAndGet()
            assertEquals("GET",ex.requestMethod)
            assertNull(ex.requestHeaders.getFirst("Authorization"))
            assertEquals(-1,ex.requestBody.read())
            ex.responseHeaders.set("Content-Type","image/png")
            ex.sendResponseHeaders(200,image.size.toLong());ex.responseBody.use { it.write(image) }
        }
        server.start()
        try {
            fun verify(mode:String):Boolean {
                val conn=URL("http://127.0.0.1:${server.address.port}/$mode").openConnection() as HttpURLConnection
                conn.connectTimeout=2000;conn.readTimeout=2000;conn.instanceFollowRedirects=false
                try {
                    val bytes=conn.inputStream.use { it.readBytes() }
                    val decoded=ImageIO.read(ByteArrayInputStream(bytes))
                    return LoginConnectionRecovery.verifiedProbe(conn.responseCode,conn.contentType.substringBefore('/'),
                        decoded?.width ?: -1,decoded?.height ?: -1)
                } finally { conn.disconnect() }
            }
            // An existing valid route has no alternate probe.
            assertNull(alternate("atrust"));assertEquals(0,hits.get())
            // An inaccessible direct route leaves the chosen mode unchanged until verified.
            assertFalse(verify("direct"))
            var mode="direct"
            val candidate=alternate(mode,failed=true)!!
            assertEquals("direct",mode)
            if (verify(candidate)) mode=candidate
            assertEquals("atrust",mode)
            assertNull(alternate(mode,failed=true,attempted=true))
            assertEquals(2,hits.get())
        } finally { server.stop(0) }
    }
}
