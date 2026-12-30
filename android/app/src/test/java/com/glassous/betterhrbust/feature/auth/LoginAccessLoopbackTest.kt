package com.glassous.betterhrbust.feature.auth

import org.junit.Assert.*
import org.junit.Test
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger

/** Exercise the gate against an actual local mock HTTP endpoint with synthetic challenges. */
class LoginAccessLoopbackTest {
    @Test fun oneJourneyReachingGatewayThenAcademicThenDisconnect() {
        val count = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/mock/captcha") { exchange ->
            val data = "mock-${count.incrementAndGet()}".toByteArray()
            exchange.sendResponseHeaders(200, data.size.toLong())
            exchange.responseBody.use { it.write(data) }
        }
        server.start()
        try {
            val endpoint = "http://127.0.0.1:${server.address.port}/mock/"
            val journey = LoginAccessJourney().applied("atrust", endpoint)
            fun request(ticket: LoginAccessJourney.Ticket?): Pair<LoginAccessJourney.Ticket,String>? =
                ticket?.let { it to URL(it.route + "captcha").readText() }

            // CAS and SMS have not produced a gateway connection yet.
            repeat(3) { assertNull(request(journey.ticket(endpoint,false,0))) }
            assertEquals(0,count.get())

            val live = journey.ticket(endpoint,true,0)
            val first = request(live)!!
            assertEquals("mock-1",first.second)
            assertTrue(LoginAccessJourney.canSubmit(live,first.first,false,false))
            assertEquals(1,count.get())

            // During disconnect the old challenge cannot be submitted.
            val broken = journey.ticket(endpoint,false,1)
            assertFalse(LoginAccessJourney.canSubmit(broken,first.first,false,false))
            assertNull(request(broken))
            assertEquals(1,count.get())

            // The new proxy session must obtain a new challenge.
            val resumed = journey.ticket(endpoint,true,1)
            assertFalse(LoginAccessJourney.canSubmit(resumed,first.first,false,false))
            val next = request(resumed)!!
            assertEquals("mock-2",next.second)
            assertTrue(LoginAccessJourney.canSubmit(resumed,next.first,false,false))
            assertEquals(2,count.get())
        } finally {
            server.stop(0)
        }
    }
}
