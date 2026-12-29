package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.feature.timetable.DeepSeekNotices
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AiNoticeRequestPolicyTest {
    @Test fun actualLegacyClientChoosesSmallTextAndDeepImageAndRetainsJsonOutput() = runBlocking {
        val bodies = mutableListOf<kotlinx.serialization.json.JsonObject>()
        val backend = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://api.deepseek.com/chat/completions", request.url.toString())
            assertEquals("Bearer fixture-key", request.header("Authorization"))
            val body = Buffer()
            request.body!!.writeTo(body)
            bodies.add(Json.parseToJsonElement(body.readUtf8()).jsonObject)
            val response = """{"choices":[{"finish_reason":"stop","message":{"content":"{\"action\":\"unknown\",\"reason\":\"示例通知\"}"}}]}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val client = DeepSeekNotices(backend)
        val date = LocalDate.of(2026, 12, 30)
        assertEquals("unknown", client.parse("fixture-key", date, "测试短通知", null).action)
        assertEquals("unknown", client.parse("fixture-key", date, "", "fixture-image").action)
        val short = bodies[0]; val image = bodies[1]
        assertEquals("3072", short["max_tokens"]!!.jsonPrimitive.content)
        assertEquals("disabled", short["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("12288", image["max_tokens"]!!.jsonPrimitive.content)
        assertEquals("enabled", image["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("high", image["reasoning_effort"]!!.jsonPrimitive.content)
        assertNull(image["temperature"])
        assertEquals("json_object", image["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertTrue(image["messages"].toString().contains("fixture-image"))
    }

    @Test fun legacyJsonExtractionStillRejectsTruncatedOutputBeforeCreatingDraft() = runBlocking {
        val backend = OkHttpClient.Builder().addInterceptor { chain ->
            val response = """{"choices":[{"finish_reason":"length","message":{"content":"{\"action\":\"add\"}"}}]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val result = runCatching {
            DeepSeekNotices(backend).parse("fixture-key", LocalDate.of(2026,12,30), "", "fixture-image")
        }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("截断"))
    }
}
