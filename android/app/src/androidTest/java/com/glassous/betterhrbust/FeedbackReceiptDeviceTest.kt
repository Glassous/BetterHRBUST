package com.glassous.betterhrbust

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glassous.betterhrbust.data.repository.FeedbackRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class FeedbackReceiptDeviceTest {
    private val success = """{"code":0,"data":{"id":"test-receipt","createdAt":"2026-12-30T00:00:00Z"}}"""

    private fun submit(
        status: Int = 200,
        body: String = success,
        anonymous: Boolean = true,
        signature: String = "Tester",
        redirect: Boolean = false,
        retryAfter: Boolean = false
    ) = runBlocking {
        val requests = AtomicInteger()
        val sent = AtomicReference("")
        val failure = AtomicReference<Throwable?>(null)
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 3_000
            val base = "http://127.0.0.1:${server.localPort}"
            val worker = thread {
                try {
                    repeat(if (redirect || retryAfter) 2 else 1) { index ->
                        server.accept().use { socket ->
                            requests.incrementAndGet()
                            socket.soTimeout = 3_000
                            val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                            input.readLine()
                            var length = 0
                            while (true) {
                                val line = input.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("Content-Length:", true)) length = line.substringAfter(':').trim().toInt()
                            }
                            if (length > 0) {
                                val chars = CharArray(length)
                                var n = 0
                                while (n < length) {
                                    val count = input.read(chars, n, length - n)
                                    if (count < 0) break
                                    n += count
                                }
                                if (index == 0) sent.set(String(chars, 0, n))
                            }
                            val bytes = body.toByteArray(Charsets.UTF_8)
                            val responseStatus = when {
                                redirect && index == 0 -> 307
                                retryAfter && index == 0 -> 503
                                else -> status
                            }
                            val location = when {
                                redirect && index == 0 -> "Location: $base/other\r\n"
                                retryAfter && index == 0 -> "Retry-After: 0\r\n"
                                else -> ""
                            }
                            val out = socket.getOutputStream()
                            out.write(("HTTP/1.1 $responseStatus Result\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n${location}Connection: close\r\n\r\n").toByteArray())
                            out.write(bytes)
                            out.flush()
                        }
                    }
                } catch (e: SocketTimeoutException) {
                    if ((!redirect && !retryAfter) || requests.get() == 0) failure.set(e)
                } catch (e: Throwable) {
                    failure.set(e)
                }
            }
            val result = FeedbackRepository(base).submit("Test feedback", "contact@example.test", signature, anonymous)
            worker.join(4_500L)
            assertFalse("Loopback server still running", worker.isAlive)
            failure.get()?.let { throw AssertionError(it) }
            Triple(result, sent.get(), requests.get())
        }
    }

    @Test fun actualReceiptIsRequired() {
        val (result, _, _) = submit()
        assertEquals("test-receipt", result.getOrThrow().id)
        assertTrue(submit(body = """{"code":0}""").first.isFailure)
        assertTrue(submit(body = """{"code":0,"data":{"id":""}}""").first.isFailure)
    }

    @Test fun httpFailureIsNotSuccessfulEvenWithBusinessCodeZero() {
        assertTrue(submit(status = 500).first.isFailure)
    }

    @Test fun anonymousPayloadNeverContainsSignature() {
        val (result, payload, _) = submit()
        assertTrue(result.isSuccess)
        val data = Json.parseToJsonElement(payload).jsonObject
        assertEquals("", data.getValue("signature").jsonPrimitive.content)
        assertEquals("true", data.getValue("anonymous").jsonPrimitive.content)
        assertEquals("contact@example.test", data.getValue("contact").jsonPrimitive.content)
        assertEquals(setOf("content", "contact", "signature", "anonymous"), data.keys)
    }

    @Test fun namedPayloadPreservesExplicitSignature() {
        val result = submit(anonymous = false)
        val data = Json.parseToJsonElement(result.second).jsonObject
        assertEquals("Tester", data.getValue("signature").jsonPrimitive.content)
        assertEquals("false", data.getValue("anonymous").jsonPrimitive.content)
    }

    @Test fun retryAfterZeroDoesNotReplayFeedbackSubmission() {
        val (result, _, requests) = submit(retryAfter = true)
        assertTrue(result.isFailure)
        assertEquals(1, requests)
    }

    @Test fun redirectIsNotFollowedForFeedbackSubmission() {
        val (result, _, requests) = submit(redirect = true)
        assertTrue(result.isFailure)
        assertEquals(1, requests)
    }
}
