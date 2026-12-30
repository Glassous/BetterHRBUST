package com.glassous.betterhrbust

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glassous.betterhrbust.data.repository.FeedbackRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class FeedbackServerTimeTest {
    private fun result(time: String?) = runBlocking {
        val listener = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        listener.soTimeout = 5000
        val body = if (time == null) """{"code":0,"data":{"id":"local-test"}}"""
            else """{"code":0,"data":{"id":"local-test","createdAt":"$time"}}"""
        val worker = thread(isDaemon = true) {
            listener.use { srv -> srv.accept().use { s ->
                s.soTimeout = 5000
                val stream=s.getInputStream().buffered()
                fun headerLine(): String {
                    val line=StringBuilder()
                    while(true) {
                        val b=stream.read()
                        if (b < 0 || b == 10) break
                        if (b != 13) line.append(b.toChar())
                    }
                    return line.toString()
                }
                var length=0
                while(true) {
                    val line=headerLine()
                    if(line.isEmpty()) break
                    if(line.substringBefore(':').equals("Content-Length",true)) length=line.substringAfter(':').trim().toInt()
                }
                repeat(length){check(stream.read()>=0)}
                val bytes=body.toByteArray()
                val header="HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                s.getOutputStream().apply { write(header.toByteArray());write(bytes); flush() }
            }}
        }
        try { FeedbackRepository("http://127.0.0.1:${listener.localPort}").submit("本机时间回执测试") }
        finally { worker.join(6000);listener.close() }
    }
    @Test fun missingOrInvalidTimeCannotBeSubstitutedWithDeviceTime() {
        for (time in listOf(null,"","刚刚","2030-02-31T12:00:00Z")) {
            assertTrue("unconfirmed: $time",result(time).isFailure)
        }
    }
    @Test fun realServerTimeWithFractionAndOffsetIsPreserved() {
        val time="2030-01-10T08:09:10.123456+08:00"
        assertEquals(time,result(time).getOrThrow().createdAt)
    }
}
