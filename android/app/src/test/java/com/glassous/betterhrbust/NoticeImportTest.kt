package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.notify.UpcomingClassResolver
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.*
import com.glassous.betterhrbust.widget.TimetableWidgetModel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class NoticeImportTest {
    private val start = SchoolCalendar.semesterOn(LocalDate.parse("2026-12-04"))!!.start
    private val course = "软件体系结构与设计模式"
    private val cell = TimetableCell("a", "CS1", 5, 3, "第三大节", course, "2", "西-新D502", "老师", "4-18周", "")
    private val change = NoticeDraft(
        action = "move",
        course = course,
        classes = listOf("软件24-3", "软件24-4"),
        source = NoticeSlot("2026-12-04", 3, "combine", 5),
        target = NoticeSlot("2026-12-07", 5, "combine", 1, "18:00", "19:40"),
        room = "D502"
    )
    private val empty = TimetableOverridesPayload()

    private fun preview(
        draft: NoticeDraft = change,
        cells: List<TimetableCell> = listOf(cell),
        overrides: TimetableOverridesPayload = empty,
        studentClass: String = "软件24-4班",
        selectedSourceCellId: String? = null
    ) = draft.preview(start, 19, cells, overrides, studentClass, selectedSourceCellId)

    @Test
    fun screenshotNoticeMovesOnlyOneOccurrenceAcrossWeeksAndUpdatesWidgetAndReminder() {
        val p = preview()
        assertEquals(14, p.from!!.week)
        assertEquals(15, p.to.week)
        assertFalse(p.needsClassConfirmation)
        assertFalse(p.isRoomOnlyChange)

        val rawMove = p.moveEntry()
        // 核对 moveEntry() 大小节字段换算完全正确（第 5 大节 -> 小节 9，大节 5）
        assertEquals("combine", rawMove.targetSectionMode)
        assertEquals(5, rawMove.targetCombineSection)
        assertEquals(9, rawMove.targetBaseSection)

        val scope = SchoolCalendar.scopeFor("46", "2")!!
        val entry = TimetableOverrides.normalizeReschedule(rawMove.copy(semesterId = scope.semesterId))
        val saved = empty.copy(reschedules = listOf(entry))
        fun week(n: Int) = TimetableOverrides.buildEffectiveTimetableCells(listOf(cell), n, SectionMode.COMBINE, saved, semesterScope = scope)

        // 第 14 周仅该次原课移出
        assertTrue(week(14).single().isMovedOut)
        // 第 15 周周一第五大节出现课程
        val moved = week(15).single { it.isRescheduled }
        assertEquals("D502", moved.location)
        assertEquals(1, moved.day)
        assertEquals(5, moved.sectionIndex)
        // 其他教学周不受影响
        assertEquals(cell, week(16).single())
        assertEquals(cell, week(13).single())

        // 小组件与上课提醒读取到完全一致的变更
        val dec04 = LocalDate.parse("2026-12-04")
        val dec07 = LocalDate.parse("2026-12-07")
        val widgetWeek14Fri = TimetableWidgetModel.dayCourses(week(14), 14, dec04)
        assertTrue(widgetWeek14Fri.isEmpty())
        val widgetWeek15Mon = TimetableWidgetModel.dayCourses(week(15), 15, dec07)
        assertEquals(1, widgetWeek15Mon.size)
        assertEquals(course, widgetWeek15Mon.single().name)
        assertEquals("D502", widgetWeek15Mon.single().location)
        assertEquals("18:00–19:40", widgetWeek15Mon.single().time)

        val reminderOld = UpcomingClassResolver.resolve(listOf(cell), dec04, 14, LocalTime.of(13, 15), overrides = saved, semesterScope = scope)
        assertNull(reminderOld)
        val reminderNew = UpcomingClassResolver.resolve(listOf(cell), dec07, 15, LocalTime.of(17, 45), overrides = saved, semesterScope = scope)
        assertNotNull(reminderNew)
        assertEquals(course, reminderNew!!.courseName)
        assertEquals("D502", reminderNew.location)
        assertEquals(LocalTime.of(18, 0), reminderNew.start.toLocalTime())

        // 重复导入必须拒绝
        assertThrows(IllegalArgumentException::class.java) { preview(overrides = saved) }
    }

    @Test
    fun moveEntryConvertsBasePeriodToCombineSectionAccurately() {
        val baseMove = change.copy(target = NoticeSlot("2026-12-07", 10, "base", 1, "18:55", "19:40"))
        val moveEntry = preview(baseMove).moveEntry()
        assertEquals("base", moveEntry.targetSectionMode)
        assertEquals(10, moveEntry.targetBaseSection)
        assertEquals(5, moveEntry.targetCombineSection)
    }

    @Test
    fun sameDaySameSlotRoomChangeReplacesInPlaceWithoutGhostCard() {
        val roomChange = change.copy(
            target = NoticeSlot("2026-12-04", 3, "combine", 5, "13:30", "15:10"),
            room = "西-新D601"
        )
        val p = preview(roomChange)
        assertTrue(p.isRoomOnlyChange)
        val scope = SchoolCalendar.scopeFor("46", "2")!!
        val saved = empty.copy(reschedules = listOf(TimetableOverrides.normalizeReschedule(p.moveEntry().copy(semesterId = scope.semesterId))))
        val week14 = TimetableOverrides.buildEffectiveTimetableCells(listOf(cell), 14, SectionMode.COMBINE, saved, semesterScope = scope)
        assertEquals(1, week14.size)
        assertFalse(week14.single().isMovedOut)
        assertTrue(week14.single().isRescheduled)
        assertEquals("西-新D601", week14.single().location)

        // 同教室无变化仍拒绝
        val sameRoom = roomChange.copy(room = "西-新D502")
        assertTrue(runCatching { preview(sameRoom) }.isFailure)
    }

    @Test
    fun classNameNormalizationAndMissingStudentClassRequireConfirmation() {
        assertEquals("软件24-4", normalizedClassName("软件24-4班"))
        assertEquals("软件24-4", normalizedClassName(" 软件２４－４ 班 "))
        assertEquals("软件24-4", normalizedClassName("软件24–4"))

        val withFullWidth = preview(studentClass = "软件２４－４班")
        assertFalse(withFullWidth.needsClassConfirmation)

        // 学籍班级为空时，允许预览但要求用户显式核对适用班级
        val unknownClass = preview(studentClass = "")
        assertTrue(unknownClass.needsClassConfirmation)
    }

    @Test
    fun ambiguousOrAbbreviatedCourseNamesProvideCandidateSelection() {
        // 1. 同一时段两门同名课 -> 需要用户显式选择原课
        val cellB = cell.copy(id = "b", teacher = "王老师", location = "东-101")
        val dupRes = change.resolvePreview(start, 19, listOf(cell, cellB), empty, "软件24-4")
        assertTrue(dupRes is NoticeResolution.NeedsSourceSelection)
        val candidates = (dupRes as NoticeResolution.NeedsSourceSelection).candidates
        assertEquals(2, candidates.size)
        val resolvedDup = preview(cells = listOf(cell, cellB), selectedSourceCellId = "b")
        assertEquals("b", resolvedDup.match!!.id)

        // 2. 真实课程名带括号，通知写简称 -> 不静默猜测，提供候选供用户确认
        val bracketCell = cell.copy(id = "c", courseName = "软件体系结构与设计模式（双语）")
        val shortDraft = change.copy(course = "软件体系结构")
        val looseRes = shortDraft.resolvePreview(start, 19, listOf(bracketCell), empty, "软件24-4")
        assertTrue(looseRes is NoticeResolution.NeedsSourceSelection)
        assertEquals(listOf(bracketCell), (looseRes as NoticeResolution.NeedsSourceSelection).candidates)
        val confirmed = preview(draft = shortDraft, cells = listOf(bracketCell), selectedSourceCellId = "c")
        assertEquals("软件体系结构与设计模式（双语）", confirmed.course)
    }

    @Test
    fun calendarOutOfRangeFlagsCalibrationPath() {
        val outOfRange = change.copy(target = change.target!!.copy(date = "2027-01-20"))
        val res = outOfRange.resolvePreview(start, 19, listOf(cell), empty, "软件24-4")
        assertTrue(res is NoticeResolution.Failure)
        assertTrue((res as NoticeResolution.Failure).needsCalendarCalibration)
    }

    @Test
    fun invalidOrAmbiguousNoticesCannotApply() {
        val invalid = listOf(
            change.copy(classes = listOf("软件24-2")),
            change.copy(course = "另一门课"),
            change.copy(target = change.target!!.copy(date = "2027-01-20")),
            change.copy(target = change.target.copy(weekday = 2)),
            change.copy(target = change.target.copy(start = "19:00")),
            change.copy(target = change.target.copy(period = 12)),
            change.copy(source = null),
            change.copy(action = "unknown"),
            change.copy(action = "cancel"),
            change.copy(action = "multiple"),
            change.copy(action = "add")
        )
        invalid.forEach { assertTrue("Expected failure for $it", runCatching { preview(it) }.isFailure) }
        assertTrue(runCatching { preview(cells = listOf(cell, cell.copy(id = "b"))) }.isFailure)
        val busy = cell.copy(courseName = "实验课", id = "b", day = 1, sectionIndex = 5)
        assertTrue(runCatching { preview(cells = listOf(cell, busy)) }.isFailure)
    }

    @Test
    fun makeUpCourseUsesExistingOverridesAndPreventsDuplicateImports() {
        val add = change.copy(action = "add", source = null, target = NoticeSlot("2026-12-07", 10, "base"))
        val scope = SchoolCalendar.scopeFor("46", "2")!!
        val entry = TimetableOverrides.normalizeCustomCourse(preview(add).addedEntry().copy(semesterId = scope.semesterId))
        val saved = empty.copy(customCourses = listOf(entry))
        val scheduled = TimetableOverrides.buildEffectiveTimetableCells(listOf(cell), 15, SectionMode.COMBINE, saved, semesterScope = scope)
            .single { it.isCustomCourse }
        assertEquals("18:55", scheduled.customStartTime)
        assertEquals("19:40", scheduled.customEndTime)
        assertTrue(runCatching { preview(add, overrides = saved) }.isFailure)
    }

    @Test
    fun gridLayoutMatchesExactSpanAndHandlesOverlapsConsistently() {
        val combineCell = cell.copy(id = "c1", day = 1, sectionIndex = 5)
        val singleBase10 = TimetableOverrides.customCourseToCell(
            TimetableOverrides.normalizeCustomCourse(
                CustomCourseEntry(
                    id = "b10",
                    courseName = "补课第10节",
                    week = 15,
                    day = 1,
                    timeMode = "slot",
                    slotType = "base",
                    slotPeriod = 10,
                    slotSpan = 1
                )
            ),
            SectionMode.COMBINE
        )
        val lab3Periods = TimetableOverrides.customCourseToCell(
            TimetableOverrides.normalizeCustomCourse(
                CustomCourseEntry(
                    id = "lab3",
                    courseName = "体系结构实验",
                    week = 15,
                    day = 2,
                    timeMode = "slot",
                    slotType = "base",
                    slotPeriod = 5,
                    slotSpan = 3
                )
            ),
            SectionMode.COMBINE
        )

        // 小节模式下精确行跨度：常规第 5 大节占 9..10，单小节第 10 节仅占 10..10，三节实验占 5..7
        assertEquals(9..10, cellRowRange(combineCell, SectionMode.BASE))
        assertEquals(10..10, cellRowRange(singleBase10, SectionMode.BASE))
        assertEquals(5..7, cellRowRange(lab3Periods, SectionMode.BASE))
        assertEquals(3..4, cellRowRange(lab3Periods, SectionMode.COMBINE))

        // 部分重叠（9..10 与 10..10）分配横向并列车道，互不遮挡且均可操作
        val baseRows = computeGridRows(SectionMode.BASE, setOf(9, 10))
        val partialBlocks = layoutDayCourseBlocks(listOf(combineCell, singleBase10), baseRows, SectionMode.BASE)
        assertEquals(2, partialBlocks.size)
        assertEquals(0.5f, partialBlocks[0].widthFraction, 0.001f)
        assertEquals(0.5f, partialBlocks[1].widthFraction, 0.001f)
        assertNotEquals(partialBlocks[0].leftFraction, partialBlocks[1].leftFraction, 0.001f)

        // 同格完全重叠（同大节两门课）纵向等分堆叠，保持整列宽且互不重叠
        val stackedCell = combineCell.copy(id = "c2", courseName = "单周课程")
        val combineRows = computeGridRows(SectionMode.COMBINE, setOf(5))
        val stackedBlocks = layoutDayCourseBlocks(listOf(combineCell, stackedCell), combineRows, SectionMode.COMBINE)
        assertEquals(2, stackedBlocks.size)
        assertEquals(1f, stackedBlocks[0].widthFraction, 0.001f)
        assertEquals(1f, stackedBlocks[1].widthFraction, 0.001f)
        assertTrue(stackedBlocks[0].top + stackedBlocks[0].height < stackedBlocks[1].top)
    }

    private fun client(code: Int, content: String, check: (Request) -> Unit = {}): DeepSeekNotices {
        val transport = OkHttpClient.Builder().addInterceptor {
            check(it.request())
            Response.Builder().protocol(Protocol.HTTP_1_1).request(it.request()).message("fixture").code(code)
                .body(content.toResponseBody()).build()
        }.build()
        return DeepSeekNotices(transport)
    }

    @Test
    fun textAndImageSendOnlyExplicitInputAndParseTheSameDraft() = runBlocking {
        val json = Json.encodeToString(NoticeDraft.serializer(), change)
        val response = buildJsonObject {
            putJsonArray("choices") {
                add(buildJsonObject {
                    put("finish_reason", "stop")
                    putJsonObject("message") { put("content", json) }
                })
            }
        }.toString()
        for (image in listOf(null, "aW1hZ2U=")) {
            val transport = client(200, response) { req ->
                assertEquals("api.deepseek.com", req.url.host)
                val bytes = Buffer().also { req.body!!.writeTo(it) }.readUtf8()
                val reqObj = Json.parseToJsonElement(bytes).jsonObject
                assertEquals("deepseek-flash", reqObj.getValue("model").jsonPrimitive.content)
                assertEquals("disabled", reqObj.getValue("thinking").jsonObject.getValue("type").jsonPrimitive.content)
                assertEquals("json_object", reqObj.getValue("response_format").jsonObject.getValue("type").jsonPrimitive.content)
                val parts = reqObj.getValue("messages").jsonArray.last().jsonObject.getValue("content").jsonArray
                assertEquals(if (image == null) 1 else 2, parts.size)
                assertEquals("通知发布日期：2026-11-30\n老师发的通知", parts.first().jsonObject.getValue("text").jsonPrimitive.content)
                if (image != null) assertTrue(parts.last().toString().contains(image))
            }
            assertEquals(change, transport.parse("fixture", LocalDate.parse("2026-11-30"), "老师发的通知", image))
        }
    }

    @Test
    fun invalidHttpOrModelOutputDoesNotProduceADraft() = runBlocking {
        for ((code, body) in listOf(
            401 to "{}",
            429 to "{}",
            503 to "{}",
            200 to "{}",
            200 to """{"choices":[{"finish_reason":"stop","message":{"content":" "}}]}""",
            200 to """{"choices":[{"finish_reason":"stop","message":{"content":"oops"}}]}""",
            200 to """{"choices":[{"finish_reason":"stop","message":{"content":"{\"action\":\"move\",\"unexpected\":1}"}}]}""",
            200 to """{"choices":[{"finish_reason":"length","message":{"content":"{}"}}]}"""
        )) {
            assertTrue(runCatching { client(code, body).parse("test", start, "通知", null) }.isFailure)
        }
    }
}
