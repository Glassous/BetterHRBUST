package com.glassous.betterhrbust.feature.ai

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class AiRequestPolicyTransportTest {
    private data class Capture(val endpoint: String, val payload: JsonObject, val bytes: Int)
    private class FakeBackend(private vararg val bodies: Pair<String, String>) {
        val requests = mutableListOf<Capture>()
        val transport = DeepSeekAssistantClient(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val buffer = Buffer()
            request.body!!.writeTo(buffer)
            val raw = buffer.readUtf8()
            val json = Json.parseToJsonElement(raw).jsonObject
            assertEquals("Bearer fixture-key", request.header("Authorization"))
            val index = requests.size
            requests.add(Capture(request.url.toString(), json, raw.toByteArray().size))
            assertTrue("Unexpected HTTP request $index", index < bodies.size)
            val body = bodies[index]
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .header("Content-Type", body.first)
                .body(body.second.toResponseBody(body.first.toMediaType())).build()
        }.build())
    }
    private fun finished(content: String = "测试回答") = "application/json" to
        buildJsonObject {
            put("choices", buildJsonArray {
                add(buildJsonObject { put("finish_reason", "stop"); put("message", buildJsonObject {
                    put("role", "assistant"); put("content", content)
                }) })
            })
        }.toString()
    private val default = AiAssistantSettings(apiKeyConfigured = true)
    private val allTools = AiAssistantToolset.buildToolDefinitions(false)
    private fun tools(policy: AiRequestPolicy) = selectedAiTools(allTools, policy)
    private fun prompt(policy: AiRequestPolicy) = AiAssistantPrompt.buildSystemPrompt(
        java.time.LocalDate.of(2026, 12, 30), 18, 20, "2026 秋",
        java.time.LocalDate.of(2026, 8, 31), "fixture-class", true,
        java.time.LocalDateTime.of(2026, 12, 30, 14, 0), policy.kind)
    private fun messages(policy: AiRequestPolicy, text: String, image: String? = null) =
        listOf(WireMessage("system", prompt(policy)), WireMessage("user", text, image))

    @Test fun quickAcademicOnlySendsRelevantToolAndSmallRequest() = runBlocking {
        val query = "我的GPA多少"
        val policy = chooseAiRequestPolicy(query, false)
        assertEquals(AiTaskKind.QuickAcademic, policy.kind)
        val toolResponse = "application/json" to """{"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":"","tool_calls":[{"id":"score-fixture","type":"function","function":{"name":"query_scores_and_gpa","arguments":"{}"}}]}}]}"""
        val fake = FakeBackend(toolResponse, finished("测试绩点"))
        val sent = messages(policy, query)
        val first = fake.transport.completePlannedStreaming(default, "fixture-key", sent, tools(policy), policy.copy(requireTool=true)) {}
        val next = sent + WireMessage("assistant", first.content, toolCalls=first.toolCalls) +
            WireMessage("tool", """{"stats":{"requiredGpa":3.0}}""", toolCallId="score-fixture")
        fake.transport.completePlannedStreaming(default, "fixture-key", next, tools(policy), policy.copy(forceFinal=true)) {}
        val req = fake.requests.first().payload
        assertEquals("deepseek-flash", req["model"]!!.jsonPrimitive.content)
        assertEquals("2048", req["max_tokens"]!!.jsonPrimitive.content)
        assertEquals("disabled", req["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertNull(req["reasoning_effort"])
        assertEquals("required", req["tool_choice"]!!.jsonPrimitive.content)
        assertEquals(1, req["tools"]!!.jsonArray.size)
        assertTrue(req["tools"].toString().contains("query_scores_and_gpa"))
        assertFalse(req["tools"].toString().contains("propose_move_course"))
        assertFalse(prompt(policy).contains("fixture-class"))
        assertEquals("none", fake.requests.last().payload["tool_choice"]!!.jsonPrimitive.content)
        println("BENCH quick academic mock: requests=2 payload_bytes=${fake.requests.map { it.bytes }} tools=1 cap=2048")

    }

    @Test fun officialComplexThinkingReplaysOnlyCurrentRoundProtocolAndNeverRendersIt() = runBlocking {
        val query = "帮我把本周四下午课程调到下周一，核对截图"
        val policy = chooseAiRequestPolicy(query, true)
        val sse = """data: {"choices":[{"delta":{"reasoning_content":"protocol-fixture-A"}}]}

data: {"choices":[{"delta":{"content":"正在核对"}}]}

data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"fixture-call","function":{"name":"query_timetable","arguments":"{}"}}]},"finish_reason":"tool_calls"}]}

data: [DONE]

"""
        val fake = FakeBackend("text/event-stream" to sse, finished("已核对测试课表"))
        val history = listOf(
            WireMessage("system", prompt(policy)), WireMessage("user", "历史可见问题"),
            WireMessage("assistant", "历史可见答案", providerReasoning = "old-private-fixture"),
            WireMessage("user", query, imageBase64Jpeg = "fixture-image")
        )
        val visible = StringBuilder()
        val first = fake.transport.completePlannedStreaming(default, "fixture-key", history, tools(policy), policy) { visible.append(it) }
        assertEquals("正在核对", visible.toString())
        assertEquals("protocol-fixture-A", first.providerReasoning)
        assertFalse(first.toString().contains("protocol-fixture-A"))
        val continued = history + WireMessage("assistant", first.content, toolCalls = first.toolCalls,
            providerReasoning = first.providerReasoning) + WireMessage("tool", """{"ok":true}""", toolCallId = "fixture-call")
        fake.transport.completePlannedStreaming(default, "fixture-key", continued, tools(policy), policy.copy(forceFinal = true)) {}
        val a = fake.requests[0].payload
        val b = fake.requests[1].payload
        assertEquals("high", a["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("enabled", a["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("12288", a["max_tokens"]!!.jsonPrimitive.content)
        assertNull(a["temperature"])
        assertTrue(a["messages"].toString().contains("历史可见答案"))
        assertFalse(a["messages"].toString().contains("old-private-fixture"))
        assertFalse(a["messages"].toString().contains("protocol-fixture-A"))
        assertTrue(b["messages"].toString().contains("protocol-fixture-A"))
        assertFalse(b["messages"].toString().contains("old-private-fixture"))
        assertEquals("none", b["tool_choice"]!!.jsonPrimitive.content)
        assertEquals("fixture-call", b["messages"]!!.jsonArray.last().jsonObject["tool_call_id"]!!.jsonPrimitive.content)
        println("BENCH complex vision tool mock: requests=2 payload_bytes=${fake.requests.map { it.bytes }} tools=${tools(policy).size} cap=12288")
    }

    @Test fun compatibleEndpointPreservesChosenModelAndSkipsVendorReasoning() = runBlocking {
        val query = "帮我调课"
        val policy = chooseAiRequestPolicy(query, false)
        val fake = FakeBackend(finished())
        val cfg = default.copy(baseUrl = "https://fixture.invalid/v1", model = "selected-compatible-model")
        fake.transport.completePlannedStreaming(cfg, "fixture-key", messages(policy, query), tools(policy), policy) {}
        val req = fake.requests.single()
        assertEquals("https://fixture.invalid/v1/chat/completions", req.endpoint)
        assertEquals("selected-compatible-model", req.payload["model"]!!.jsonPrimitive.content)
        assertNull(req.payload["thinking"])
        assertNull(req.payload["reasoning_effort"])
        assertEquals("12288", req.payload["max_tokens"]!!.jsonPrimitive.content)
    }

    @Test fun deepGeneralNoPrivateAcademicPromptOrToolsAndNoVendorChangeForUnknownModel() = runBlocking {
        val query = "详细分析二分查找为什么正确"
        val policy = chooseAiRequestPolicy(query, false)
        assertEquals(AiTaskKind.DeepGeneral, policy.kind)
        val fake = FakeBackend(finished(), finished())
        fake.transport.completePlannedStreaming(default, "fixture-key", messages(policy, query), tools(policy), policy) {}
        fake.transport.completePlannedStreaming(default.copy(model="custom-official-model"), "fixture-key",
            messages(policy, query), tools(policy), policy) {}
        val req = fake.requests[0].payload
        assertNull(req["tools"])
        assertNull(req["tool_choice"])
        assertEquals("high", req["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("16384", req["max_tokens"]!!.jsonPrimitive.content)
        assertFalse(prompt(policy).contains("fixture-class"))
        assertFalse(prompt(policy).contains("作息"))
        assertNull(fake.requests[1].payload["reasoning_effort"])
        assertEquals("custom-official-model", fake.requests[1].payload["model"]!!.jsonPrimitive.content)
        println("BENCH general mock: requests=1 payload_bytes=${fake.requests[0].bytes} tools=0 cap=16384")
    }

    @Test fun thinkingRequestWithMissingProtocolFieldFailsBeforeHttp() = runBlocking {
        val policy = chooseAiRequestPolicy("帮我调课", false)
        val fake = FakeBackend()
        val history = messages(policy, "帮我调课") +
            WireMessage("assistant", toolCalls = listOf(WireToolCall("id", "query_timetable", "{}"))) +
            WireMessage("tool", "{}", toolCallId = "id")
        val failed = runCatching {
            fake.transport.completePlannedStreaming(default, "fixture-key", history, tools(policy), policy) {}
        }
        assertTrue(failed.isFailure)
        assertTrue(fake.requests.isEmpty())
    }

    @Test fun oldToolContextsMayBeFoldedButCurrentRoundIsNotTruncated() {
        val history = mutableListOf(WireMessage("system", "sys"))
        repeat(20) { i ->
            history += WireMessage("user", "q$i")
            history += WireMessage("assistant", toolCalls = listOf(WireToolCall("old$i", "query_timetable", "{}")))
            history += WireMessage("tool", """{"ok":true,"old":$i}""", toolCallId = "old$i")
            history += WireMessage("assistant", "answer$i")
        }
        history += WireMessage("user", "active")
        repeat(10) { i ->
            history += WireMessage("assistant", toolCalls = listOf(WireToolCall("new$i", "query_timetable", "{}")))
            history += WireMessage("tool", """{"new":$i}""", toolCallId = "new$i")
        }
        val out = DeepSeekAssistantClient.prepareOutgoingMessages(history)
        assertEquals("system", out.first().role)
        assertEquals("user", out[1].role)
        for (i in 0..9) assertTrue(out.any { it.toolCallId == "new$i" && it.text == """{"new":$i}""" })
        val noTools = DeepSeekAssistantClient.prepareOutgoingMessages(history, includeTools = false)
        assertFalse(noTools.any { it.role == "tool" || it.toolCalls.isNotEmpty() })
    }

    @Test fun priorContextFoldingPreservesOriginalRegression() {
        val history = mutableListOf(WireMessage("system", "sys"))
        repeat(20) { i ->
            history += WireMessage("user", "q$i")
            history += WireMessage("assistant", toolCalls = listOf(WireToolCall("call$i", "query_overview", "{}")))
            history += WireMessage("tool", """{"ok":true,"n":$i}""", toolCallId = "call$i")
            history += WireMessage("assistant", "a$i")
        }
        val outgoing = DeepSeekAssistantClient.prepareOutgoingMessages(history)
        assertEquals("system", outgoing.first().role)
        assertEquals("user", outgoing[1].role)
        val tools = outgoing.filter { it.role == "tool" }
        assertTrue(tools.first().text.contains("truncated"))
        assertTrue(tools.last().text.contains("ok"))
    }

    @Test fun canonicalDuplicateQueriesAndToolPrivacyBoundary() {
        val a = Json.parseToJsonElement("""{"week":1,"filter":{"b":2,"a":1}}""").jsonObject
        val b = Json.parseToJsonElement("""{"filter":{"a":1,"b":2},"week":1}""").jsonObject
        assertEquals(aiToolCallKey("query_timetable", a), aiToolCallKey("query_timetable", b))
        assertNotEquals(aiToolCallKey("query_exams", a), aiToolCallKey("query_timetable", b))
        val plan = chooseAiRequestPolicy("那个呢", false)
        assertFalse(tools(plan).toString().contains("propose_"))
        assertFalse(tools(plan).toString().contains("query_profile")) // preference disabled
        assertTrue(chooseAiRequestPolicy("根据我的考试日程帮我规划复习", false).allowedTools!!.contains("query_exams"))
    }
}
