package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.ai.AcademicAssistantSnapshot
import com.glassous.betterhrbust.feature.ai.AiAssistantPrompt
import com.glassous.betterhrbust.feature.ai.AiAssistantToolset
import com.glassous.betterhrbust.feature.ai.AiChatHistoryStore
import com.glassous.betterhrbust.feature.ai.AiChatMessage
import com.glassous.betterhrbust.feature.ai.DeepSeekAsrClient
import com.glassous.betterhrbust.feature.ai.DeepSeekAssistantClient
import com.glassous.betterhrbust.feature.ai.DeepSeekWavEncoder
import com.glassous.betterhrbust.feature.ai.DeleteRestoreKind
import com.glassous.betterhrbust.feature.ai.ProposalStatus
import com.glassous.betterhrbust.feature.ai.TimetableActionProposal
import com.glassous.betterhrbust.feature.ai.ToolCallTrace
import com.glassous.betterhrbust.feature.ai.WireMessage
import com.glassous.betterhrbust.feature.ai.WireToolCall
import com.glassous.betterhrbust.feature.timetable.SectionMode
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AiAssistantTest {

    private val firstMonday = LocalDate.of(2026, 8, 31)
    private val today = LocalDate.of(2026, 11, 30) // 2026秋 第14周 周一

    private fun sampleCells() = listOf(
        TimetableCell(
            id = "cell_arch_fri_3",
            courseId = "C101",
            day = 5,
            sectionIndex = 3,
            sectionLabel = "第3大节",
            courseName = "软件体系结构与设计模式",
            courseSeq = "01",
            location = "西-新D502",
            teacher = "张教授",
            weeks = "1-16周",
            hoursType = "讲课"
        ),
        TimetableCell(
            id = "cell_os_mon_1",
            courseId = "C102",
            day = 1,
            sectionIndex = 1,
            sectionLabel = "第1大节",
            courseName = "操作系统原理",
            courseSeq = "01",
            location = "西-主楼E0412",
            teacher = "李老师",
            weeks = "1-16周",
            hoursType = "讲课"
        )
    )

    private fun sampleSnapshot(
        sendMaskedProfile: Boolean = true,
        overrides: TimetableOverridesPayload = TimetableOverridesPayload()
    ) = AcademicAssistantSnapshot(
        studentId = "2404010401",
        username = "2404010401",
        today = today,
        currentWeek = 14,
        maxTeachingWeeks = 20,
        semesterName = "2026 秋",
        firstMonday = firstMonday,
        lastSyncText = "2026-11-30 20:00",
        sendMaskedProfile = sendMaskedProfile,
        timetable = TimetableResult(cells = sampleCells()),
        overrides = overrides,
        scores = listOf(
            ScoreItem(
                year = "2025", term = "秋", courseId = "S1", courseName = "数据结构",
                courseSeq = "01", courseGroup = "专业核心", score = "92", credit = 4.0,
                hours = 64, property = "必修", remark = "", examType = "正常", passMark = "60", passed = true
            ),
            ScoreItem(
                year = "2026", term = "春", courseId = "S2", courseName = "计算机组成原理",
                courseSeq = "01", courseGroup = "专业核心", score = "85", credit = 3.5,
                hours = 56, property = "必修", remark = "", examType = "正常", passMark = "60", passed = true
            )
        ),
        exams = listOf(
            ExamItem(
                courseId = "C101",
                courseName = "软件体系结构与设计模式",
                time = "2026-12-10 14:00-16:00",
                location = "西-新D301",
                property = "期末考试"
            )
        ),
        curriculum = null,
        currentCourses = null,
        profile = PersonalInfo(
            studentNumber = "2404010401",
            realName = "示例同学",
            college = "计算机科学与技术学院",
            major = "软件工程",
            grade = "2024",
            className = "软件24-4",
            idCard = "230101200601011234",
            phone = "13800138000",
            email = "student@hrbust.edu.cn"
        ),
        notices = emptyList(),
        semesterId = "2026-2"
    )

    @Test
    fun systemPromptContainsExactThisWeekAndNextWeekCalendar() {
        val prompt = AiAssistantPrompt.buildSystemPrompt(
            today = today,
            currentWeek = 14,
            maxTeachingWeeks = 20,
            semesterName = "2026 秋",
            firstMonday = firstMonday,
            studentClass = "软件24-4",
            sendMaskedProfile = true
        )
        assertTrue(prompt.contains("今天：2026-11-30（周一）"))
        assertTrue(prompt.contains("周四=2026-12-03"))
        assertTrue(prompt.contains("周一=2026-12-07"))
        assertTrue(prompt.contains("13:30–15:10"))
    }

    @Test
    fun proposeAddCourseResolvesRelativeDateAndHalfPastOneCleanly() {
        val snap = sampleSnapshot()
        // 对应用户真实吐槽样例："帮我在本周周四下午1点半的时候加一节算法课" / "12.3下午1点半"
        val res1 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "2026-12-03")
                put("start_time", "13:30")
            },
            snapshot = snap
        )
        assertFalse(res1.isError)
        val add1 = res1.proposal as? TimetableActionProposal.AddCourse
        assertNotNull(add1)
        assertEquals(listOf(14), add1!!.weeks)
        assertEquals(4, add1.day)
        assertEquals("slot", add1.timeMode)
        assertEquals("combine", add1.slotType)
        assertEquals(3, add1.slotPeriod)
        assertEquals("13:30", add1.startTime)
        assertEquals("15:10", add1.endTime)

        // 兼容 "12.3" 简写日期
        val res2 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "12.3")
                put("start_time", "13:30")
            },
            snapshot = snap
        )
        assertFalse(res2.isError)
        val add2 = res2.proposal as TimetableActionProposal.AddCourse
        assertEquals(listOf(14), add2.weeks)
        assertEquals(4, add2.day)
        assertEquals(3, add2.slotPeriod)
    }

    @Test
    fun proposeMoveCourseHandlesCrossWeekRescheduleAndClassCheck() {
        val snap = sampleSnapshot()
        val res = AiAssistantToolset.invoke(
            toolName = "propose_move_course",
            args = buildJsonObject {
                put("course_name", "软件体系结构与设计模式")
                put("source_date", "2026-12-04")
                put("source_combine_section", 3)
                put("target_date", "2026-12-07")
                put("target_combine_section", 5)
                put("location", "D502")
                put("applicable_classes", buildJsonArray {
                    add(kotlinx.serialization.json.JsonPrimitive("软件24-3"))
                    add(kotlinx.serialization.json.JsonPrimitive("软件24-4"))
                })
            },
            snapshot = snap
        )
        assertFalse(res.isError)
        val move = res.proposal as TimetableActionProposal.MoveCourse
        assertEquals(14, move.sourceWeek)
        assertEquals(15, move.targetWeek)
        assertEquals(1, move.targetDay)
        assertEquals(5, move.targetCombineSection)
        assertEquals("D502", move.location)
        assertNotNull(move.sourceCell)
        assertTrue(move.classNotice.contains("已匹配"))
    }

    @Test
    fun cancelScheduledCourseHidesOnlyTargetWeekOccurrence() {
        val snap = sampleSnapshot()
        val res = AiAssistantToolset.invoke(
            toolName = "propose_delete_or_restore_course",
            args = buildJsonObject {
                put("action", "cancel_scheduled")
                put("course_name", "软件体系结构")
                put("week", 14)
                put("day", 5)
                put("reason", "老师出差停课")
            },
            snapshot = snap
        )
        assertFalse(res.isError)
        val del = res.proposal as TimetableActionProposal.DeleteOrRestore
        assertEquals(DeleteRestoreKind.CANCEL_SCHEDULED, del.kind)
        assertNotNull(del.sourceMatch)

        val overrides = TimetableOverridesPayload(
            cancelledCourses = listOf(
                CancelledCourseEntry(
                    id = "cancel_1",
                    week = 14,
                    sourceMatch = del.sourceMatch!!,
                    reason = "老师出差停课",
                    semesterId = "2026-2"
                )
            )
        )
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")
        val week14Cells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = sampleCells(),
            week = 14,
            sectionMode = SectionMode.COMBINE,
            overrides = overrides,
            semesterScope = scope
        )
        val week15Cells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = sampleCells(),
            week = 15,
            sectionMode = SectionMode.COMBINE,
            overrides = overrides,
            semesterScope = scope
        )
        assertFalse(week14Cells.any { it.courseName.contains("软件体系结构") && !it.isCancelled })
        assertTrue(week14Cells.any { it.courseName.contains("软件体系结构") && it.isCancelled })
        assertTrue(week15Cells.any { it.courseName.contains("软件体系结构") && !it.isCancelled })
    }

    @Test
    fun deleteCustomCourseFindsAndTargetsCustomEntry() {
        val custom = CustomCourseEntry(
            id = "custom_algo_1",
            courseName = "算法课",
            week = 14,
            day = 4,
            timeMode = "slot",
            slotType = "combine",
            slotPeriod = 3
        )
        val snap = sampleSnapshot(overrides = TimetableOverridesPayload(customCourses = listOf(custom)))
        val res = AiAssistantToolset.invoke(
            toolName = "propose_delete_or_restore_course",
            args = buildJsonObject {
                put("action", "delete_custom")
                put("course_name", "算法课")
                put("week", 14)
            },
            snapshot = snap
        )
        assertFalse(res.isError)
        val del = res.proposal as TimetableActionProposal.DeleteOrRestore
        assertEquals("custom_algo_1", del.targetId)
        assertEquals(DeleteRestoreKind.DELETE_CUSTOM, del.kind)
    }

    @Test
    fun queryScoresAndProfileRespectCalculatorsAndMasking() {
        val snap = sampleSnapshot(sendMaskedProfile = true)
        val scoreRes = AiAssistantToolset.invoke("query_scores_and_gpa", buildJsonObject {}, snap)
        assertFalse(scoreRes.isError)
        val scoreObj = Json.parseToJsonElement(scoreRes.jsonOutput).jsonObject
        val stats = scoreObj["stats"]!!.jsonObject
        assertTrue(stats["requiredGpa"]!!.jsonPrimitive.content.toDouble() > 3.5)

        val profileRes = AiAssistantToolset.invoke("query_profile", buildJsonObject {}, snap)
        assertFalse(profileRes.isError)
        assertFalse(profileRes.jsonOutput.contains("230101200601011234"))
        assertFalse(profileRes.jsonOutput.contains("13800138000"))
        assertTrue(profileRes.jsonOutput.contains("软件24-4"))

        // 当关闭发送学籍时，工具定义中直接移除 query_profile
        val defsOff = AiAssistantToolset.buildToolDefinitions(sendMaskedProfile = false).toString()
        assertFalse(defsOff.contains("query_profile"))
    }

    @Test
    fun historyTrimmingNeverLeavesOrphanToolMessages() {
        val history = mutableListOf(WireMessage(role = "system", text = "sys"))
        repeat(20) { i ->
            history.add(WireMessage(role = "user", text = "q$i"))
            history.add(
                WireMessage(
                    role = "assistant",
                    toolCalls = listOf(WireToolCall("call_$i", "query_overview", "{}"))
                )
            )
            history.add(WireMessage(role = "tool", toolCallId = "call_$i", text = """{"ok":true,"n":$i}"""))
            history.add(WireMessage(role = "assistant", text = "a$i"))
        }
        val outgoing = DeepSeekAssistantClient.prepareOutgoingMessages(history)
        assertEquals("system", outgoing.first().role)
        assertEquals("user", outgoing[1].role)
        // 较早的 tool 结果应被折叠，最近的保留原内容
        val toolMsgs = outgoing.filter { it.role == "tool" }
        assertTrue(toolMsgs.first().text.contains("truncated"))
        assertTrue(toolMsgs.last().text.contains("\"ok\":true"))
    }

    @Test
    fun smartTimeSlotNormalizesBigSmallAndMultiSectionRanges() {
        // 1) 奇数小节 + 2 节自动归并为标准大节（第 5-6 小节 → 第 3 大节）
        val pairSlot = AiAssistantToolset.resolveAddTimeSlot(
            combineSection = null,
            baseSection = 5,
            baseSpan = 2,
            startTimeRaw = null,
            endTimeRaw = null
        )!!
        assertEquals("slot", pairSlot.timeMode)
        assertEquals("combine", pairSlot.slotType)
        assertEquals(3, pairSlot.slotPeriod)
        assertEquals(1, pairSlot.slotSpan)
        assertTrue(pairSlot.label.contains("第 3 大节"))

        // 2) 接近标准大节的起止时间（如 13:30-15:00 或 08:00-09:40）自动匹配对应大节
        val nearCombine = AiAssistantToolset.resolveAddTimeSlot(
            combineSection = null,
            baseSection = null,
            baseSpan = null,
            startTimeRaw = "13:30",
            endTimeRaw = "15:00"
        )!!
        assertEquals("slot", nearCombine.timeMode)
        assertEquals("combine", nearCombine.slotType)
        assertEquals(3, nearCombine.slotPeriod)

        // 3) 单小节时间（14:25-15:10）精准识别为第 6 小节
        val singleBase = AiAssistantToolset.resolveAddTimeSlot(
            combineSection = null,
            baseSection = null,
            baseSpan = null,
            startTimeRaw = "14:25",
            endTimeRaw = "15:10"
        )!!
        assertEquals("slot", singleBase.timeMode)
        assertEquals("base", singleBase.slotType)
        assertEquals(6, singleBase.slotPeriod)
        assertEquals(1, singleBase.slotSpan)

        // 4) 跨 3 小节实验课（13:30-16:15）精准识别为第 5-7 小节
        val threeBase = AiAssistantToolset.resolveAddTimeSlot(
            combineSection = null,
            baseSection = null,
            baseSpan = null,
            startTimeRaw = "13:30",
            endTimeRaw = "16:15"
        )!!
        assertEquals("slot", threeBase.timeMode)
        assertEquals("base", threeBase.slotType)
        assertEquals(5, threeBase.slotPeriod)
        assertEquals(3, threeBase.slotSpan)

        // 5) 非标准自定义时段（14:00-16:30）保留 custom
        val custom = AiAssistantToolset.resolveAddTimeSlot(
            combineSection = null,
            baseSection = null,
            baseSpan = null,
            startTimeRaw = "14:00",
            endTimeRaw = "16:30"
        )!!
        assertEquals("custom", custom.timeMode)
        assertEquals("14:00", custom.startTime)
        assertEquals("16:30", custom.endTime)
    }

    @Test
    fun coalesceProposalsMergesSplitSmallSectionsIntoSingleCombinePeriod() {
        val snap = sampleSnapshot()
        // 模拟模型错误地把一个大节拆成两次单小节调用（第5小节 + 第6小节）
        val p1 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "2026-12-03")
                put("base_section", 5)
                put("base_span", 1)
                put("location", "西-新D302")
            },
            snapshot = snap
        ).proposal!!
        val p2 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "2026-12-03")
                put("base_section", 6)
                put("base_span", 1)
                put("location", "西-新D302")
            },
            snapshot = snap
        ).proposal!!

        val merged = AiAssistantToolset.coalesceProposals(listOf(p1, p2))
        assertEquals(1, merged.size)
        val combined = merged.single() as TimetableActionProposal.AddCourse
        assertEquals("slot", combined.timeMode)
        assertEquals("combine", combined.slotType)
        assertEquals(3, combined.slotPeriod)
        assertEquals(1, combined.slotSpan)
        assertEquals("13:30", combined.startTime)
        assertEquals("15:10", combined.endTime)
        assertTrue(combined.timeLabel.contains("第 3 大节"))

        // 同样测试按起止时间拆成两小节（13:30-14:15 + 14:25-15:10）也能合并为一个大节
        val t1 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "2026-12-03")
                put("start_time", "13:30")
                put("end_time", "14:15")
            },
            snapshot = snap
        ).proposal!!
        val t2 = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "算法课")
                put("date", "2026-12-03")
                put("start_time", "14:25")
                put("end_time", "15:10")
            },
            snapshot = snap
        ).proposal!!

        val mergedByTime = AiAssistantToolset.coalesceProposals(listOf(t1, t2))
        assertEquals(1, mergedByTime.size)
        val combinedByTime = mergedByTime.single() as TimetableActionProposal.AddCourse
        assertEquals("combine", combinedByTime.slotType)
        assertEquals(3, combinedByTime.slotPeriod)
    }

    @Test
    fun chatHistoryRoundTripPreservesMessagesProposalsAndStripsImages() {
        val snap = sampleSnapshot()
        val addProposal = AiAssistantToolset.invoke(
            toolName = "propose_add_course",
            args = buildJsonObject {
                put("course_name", "机器学习")
                put("date", "2026-12-03")
                put("combine_section", 3)
                put("location", "西-新D302")
            },
            snapshot = snap
        ).proposal!!.withStatus(ProposalStatus.APPLIED, "已写入课表")

        val messages = listOf(
            AiChatMessage.User(id = "u1", text = "帮我加一节机器学习课", hadImage = true),
            AiChatMessage.Assistant(
                id = "a1",
                markdown = "已为你生成加课卡片。",
                toolTraces = listOf(
                    ToolCallTrace(
                        id = "t1",
                        toolName = "propose_add_course",
                        label = "生成加课卡片",
                        summary = "机器学习",
                        isRunning = false
                    )
                ),
                proposals = listOf(addProposal),
                isLoading = false
            ),
            AiChatMessage.Error(id = "e1", message = "瞬时错误不应落盘")
        )

        val encodedMsgs = AiChatHistoryStore.encodeMessagesForTest(messages)
        val decodedMsgs = AiChatHistoryStore.decodeMessagesForTest(encodedMsgs)
        assertEquals(2, decodedMsgs.size)
        val u = decodedMsgs[0] as AiChatMessage.User
        assertTrue(u.hadImage)
        assertEquals("帮我加一节机器学习课", u.text)
        val a = decodedMsgs[1] as AiChatMessage.Assistant
        assertEquals("已为你生成加课卡片。", a.markdown)
        assertEquals(1, a.toolTraces.size)
        assertEquals(ProposalStatus.APPLIED, a.proposals.single().status)

        val wire = listOf(
            WireMessage(role = "system", text = "sys"),
            WireMessage(role = "user", text = "看图", imageBase64Jpeg = "AAAA"),
            WireMessage(role = "assistant", text = "好的")
        )
        val decodedWire = AiChatHistoryStore.decodeWireForTest(AiChatHistoryStore.encodeWireForTest(wire))
        assertEquals(3, decodedWire.size)
        assertEquals(null, decodedWire[1].imageBase64Jpeg)
        assertTrue(decodedWire[1].text.contains("[附带一张图片]"))
        assertEquals("帮我加一节机器学习课", AiChatHistoryStore.deriveTitle(messages))
    }

    @Test
    fun deepSeekWavHeaderMatches16kMonoPcmSpec() {
        val pcmSize = 32000
        val header = DeepSeekWavEncoder.buildWavHeader(pcmSize)
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(header, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(header, 36, 4, Charsets.US_ASCII))

        fun readIntLE(offset: Int): Int =
            (header[offset].toInt() and 0xFF) or
                ((header[offset + 1].toInt() and 0xFF) shl 8) or
                ((header[offset + 2].toInt() and 0xFF) shl 16) or
                ((header[offset + 3].toInt() and 0xFF) shl 24)

        assertEquals(pcmSize + 36, readIntLE(4))
        assertEquals(16000, readIntLE(24))
        assertEquals(32000, readIntLE(28))
        assertEquals(pcmSize, readIntLE(40))
    }

    @Test
    fun deepSeekAsrClientParsesTextAndHandlesAuthHeader() = runBlocking {
        val tmpWav = File.createTempFile("asr_test_", ".wav").apply {
            writeBytes(DeepSeekWavEncoder.buildWavHeader(1600) + ByteArray(1600))
            deleteOnExit()
        }
        var seenAuth = ""
        var seenContentType = ""
        val mockClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                seenAuth = req.header("Authorization").orEmpty()
                seenContentType = req.body?.contentType()?.toString().orEmpty()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(
                        """{"request_id":"req_1","text":"明天上午第二节什么课","duration_ms":1800}"""
                            .toResponseBody("application/json".toMediaType())
                    )
                    .build()
            }
            .build()

        val client = DeepSeekAsrClient(httpClient = mockClient)
        val text = client.transcribe("sk-test-123", tmpWav)
        assertEquals("Bearer sk-test-123", seenAuth)
        assertTrue(seenContentType.startsWith("multipart/form-data"))
        assertEquals("明天上午第二节什么课", text)
    }

    @Test
    fun deepSeekAsrMapsErrorCodesToChineseMessages() = runBlocking {
        val tmpWav = File.createTempFile("asr_err_", ".wav").apply {
            writeBytes(DeepSeekWavEncoder.buildWavHeader(1600) + ByteArray(1600))
            deleteOnExit()
        }

        fun clientReturning(code: Int): DeepSeekAsrClient {
            val http = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("ERR")
                        .body(
                            """{"error":{"message":"boom"}}"""
                                .toResponseBody("application/json".toMediaType())
                        )
                        .build()
                }
                .build()
            return DeepSeekAsrClient(httpClient = http)
        }

        val unauthorized = runCatching { clientReturning(401).transcribe("sk-bad", tmpWav) }
            .exceptionOrNull()
        assertNotNull(unauthorized)
        assertTrue(unauthorized!!.message.orEmpty().contains("API Key 无效"))

        val tooLarge = runCatching { clientReturning(413).transcribe("sk-ok", tmpWav) }
            .exceptionOrNull()
        assertNotNull(tooLarge)
        assertTrue(tooLarge!!.message.orEmpty().contains("录音文件过大"))

        val rateLimited = runCatching { clientReturning(429).transcribe("sk-ok", tmpWav) }
            .exceptionOrNull()
        assertNotNull(rateLimited)
        assertTrue(rateLimited!!.message.orEmpty().contains("过于频繁"))
    }

    @Test
    fun parseStreamingSseAggregatesTextAndToolCallDeltas() = runBlocking {
        val ssePayload = buildString {
            appendLine(": keepalive")
            appendLine("""data: {"choices":[{"delta":{"content":"你好，"}}]}""")
            appendLine("""data: {"choices":[{"delta":{"content":"这是流式回复。"}}]}""")
            appendLine("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_1","function":{"name":"query_","arguments":"{\"week\":"}}]}}]}""")
            appendLine("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"name":"timetable","arguments":"14}"}}]},"finish_reason":"tool_calls"}]}""")
            appendLine("data: [DONE]")
        }
        val client = DeepSeekAssistantClient()
        val deltas = mutableListOf<String>()
        val source = okio.Buffer().writeUtf8(ssePayload)
        val result = client.parseStreamingSse(source) { delta ->
            deltas.add(delta)
        }

        assertEquals(listOf("你好，", "这是流式回复。"), deltas)
        assertEquals("你好，这是流式回复。", result.content)
        assertEquals("tool_calls", result.finishReason)
        assertEquals(1, result.toolCalls.size)
        assertEquals("call_1", result.toolCalls[0].id)
        assertEquals("query_timetable", result.toolCalls[0].name)
        assertEquals("""{"week":14}""", result.toolCalls[0].argumentsJson)
    }
}
