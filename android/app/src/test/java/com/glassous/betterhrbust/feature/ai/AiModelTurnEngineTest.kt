package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class AiModelTurnEngineTest {
    private class Scripted(private vararg val replies: WireCompletionResult): AiChatTransport {
        val plans=mutableListOf<AiRequestPolicy>()
        val histories=mutableListOf<List<WireMessage>>()
        override suspend fun complete(settings: AiAssistantSettings, apiKey: String, messages: List<WireMessage>, tools: JsonArray) =
            error("Expected planned request")
        override suspend fun completePlannedStreaming(
            settings: AiAssistantSettings, apiKey: String, messages: List<WireMessage>,
            tools: JsonArray, policy: AiRequestPolicy, onTextDelta: suspend (String) -> Unit
        ): WireCompletionResult {
            histories.add(messages.toList())
            val response=replies[plans.size]
            plans.add(policy)
            if(response.content.isNotBlank()) onTextDelta(response.content)
            return response
        }
    }

    private val default = AiAssistantSettings(apiKeyConfigured = true)
    private fun snap() = AcademicAssistantSnapshot(
        "fixture","fixture", LocalDate.of(2026,12,30), 18,19,"2026 秋",LocalDate.of(2026,8,31),"",false,
        TimetableResult(), TimetableOverridesPayload(),
        listOf(ScoreItem("2026","秋","fixture","示例课程","01","","90",2.0,32,"必修","","正常","60",true)),
        null,null,null,null,emptyList(),campusNow=LocalDateTime.of(2026,12,30,14,0)
    )

    @Test fun repeatedRealWriteProposalIsOnlyCreatedOnceAndForcesFinalReply() = runBlocking {
        val first=WireToolCall("a","propose_add_course","""{"course_name":"示例新增","date":"2026-12-31","combine_section":3}""")
        val duplicate=WireToolCall("b","propose_add_course","""{"combine_section":3,"date":"2026-12-31","course_name":"示例新增"}""")
        val scripted=Scripted(
            WireCompletionResult("",listOf(first),"tool_calls","fixture-proto-A"),
            WireCompletionResult("",listOf(duplicate),"tool_calls","fixture-proto-B"),
            WireCompletionResult("已生成确认卡片",emptyList(),"stop","fixture-proto-C")
        )
        val stable=listOf(WireMessage("system","old"),WireMessage("user","历史"),WireMessage("assistant","回答"))
        val engine=AiModelTurnEngine(scripted)
        val result=engine.run(default,"fixture-key","帮我加一节课",null,stable,snap(),{snap()},{true}) { _,_,_ -> }
        assertEquals(1,result.proposals.size)
        assertEquals(3,scripted.plans.size)
        assertTrue(scripted.plans.last().forceFinal)
        assertTrue(result.traces.any { it.summary == "复用本轮查询" })
        assertTrue(result.wireHistory.none { it.providerReasoning != null })
        val toolReplies = scripted.histories.last().filter { it.role == "tool" }
        assertEquals(2,toolReplies.size)
        assertEquals(toolReplies[0].text,toolReplies[1].text)
        assertEquals(3,stable.size)
    }

    @Test fun personalFactAnswerWithoutActualToolCannotBeDisplayed() = runBlocking {
        val scripted=Scripted(WireCompletionResult("你的GPA是4.99",emptyList(),"stop"))
        val visible=mutableListOf<String>()
        val result=AiModelTurnEngine(scripted).run(default,"fixture-key","我的GPA多少",null,emptyList(),snap(),{snap()},{true}) { markdown,_,_ ->
            markdown?.let(visible::add)
        }
        assertFalse(result.markdown.contains("4.99"))
        assertTrue(result.markdown.contains("未取得"))
        assertTrue(visible.none { it.contains("4.99") })
        assertTrue(scripted.plans.single().requireTool)
    }

    @Test fun unauthorizedToolCallInGeneralQuestionDoesNotRun() = runBlocking {
        val scripted=Scripted(WireCompletionResult("已修改",listOf(WireToolCall("x","propose_delete_or_restore_course","{}")),"tool_calls"))
        val result=AiModelTurnEngine(scripted).run(default,"fixture-key","详细分析二分查找",null,emptyList(),snap(),{snap()},{true}) { _,_,_ -> }
        assertTrue(result.proposals.isEmpty())
        assertTrue(result.traces.isEmpty())
        assertTrue(result.markdown.contains("未执行"))
        assertFalse(result.markdown.contains("已修改"))
    }

    @Test fun interruptedTurnCannotCommitProviderResults() = runBlocking {
        val scripted=Scripted(WireCompletionResult("fixture",emptyList(),"stop"))
        val result=runCatching { AiModelTurnEngine(scripted).run(default,"fixture-key","我的GPA多少",null,
            emptyList(),snap(),{snap()},{false}) { _,_,_ -> } }
        assertTrue(result.isFailure)
        assertTrue(scripted.plans.isEmpty())
    }

    @Test fun adaptivePromptUsesTheExistingNavigationCopy() {
        val oldGuide=AiAssistantPrompt.buildSystemPrompt(LocalDate.of(2026,12,30),18,19,"2026 秋",
            LocalDate.of(2026,8,31),"",false).lineSequence().first { it.contains("**其他常用入口**") }
        val literal = oldGuide.substringAfter("**其他常用入口**：").trim()
        val prompt=adaptiveAiSystemPrompt(snap(),AiTaskKind.Balanced)
        assertTrue(prompt.contains(literal))
    }
}
