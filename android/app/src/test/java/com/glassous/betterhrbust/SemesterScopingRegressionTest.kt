package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.database.CurrentCoursesEntity
import com.glassous.betterhrbust.core.database.TimetableEntity
import com.glassous.betterhrbust.core.datastore.AppPreferences
import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.notify.UpcomingClassResolver
import com.glassous.betterhrbust.core.util.LessonTimelineBuilder
import com.glassous.betterhrbust.core.util.LessonTimelineEntry
import com.glassous.betterhrbust.core.util.ScheduleAdvance
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.dashboard.DashboardUpcomingResolver
import com.glassous.betterhrbust.feature.timetable.SectionMode
import com.glassous.betterhrbust.feature.timetable.TimetableJumpRequest
import com.glassous.betterhrbust.feature.timetable.TimetableJumpSource
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class SemesterScopingRegressionTest {

    private val fall2026Prefs = AppPreferences(
        username = "20240001",
        studentId = "1001",
        year = "46", // 2026
        term = "2",  // 秋 -> 2026-2
        semesterTeachingWeeks = 19,
        currentWeek = 16
    )

    private val fall2026Scope = fall2026Prefs.currentSemesterScope()!!

    private fun sampleCell(
        id: String = "c1",
        name: String = "高等数学",
        day: Int = 1,
        section: Int = 1,
        weeks: String = "1-19周"
    ) = TimetableCell(
        id = id,
        courseId = id,
        day = day,
        sectionIndex = section,
        sectionLabel = "第 $section 大节",
        courseName = name,
        courseSeq = "01",
        location = "东1-101",
        teacher = "张老师",
        weeks = weeks,
        hoursType = "讲课学时"
    )

    @Test
    fun lessonTimelineAndViewsFilterOutPastAndNextSemesterExamsButKeepExamWeekAndCurrentMakeup() {
        val exams = listOf(
            // 往学期考试（2026 春）
            ExamItem("past_1", "C语言程序设计", "2026-06-20 08:30--10:30", "东1-201", "正常考试", isUpcoming = false),
            // 往学期补考（2026 春期间）
            ExamItem("past_makeup", "大学物理", "2026-03-15 08:30--10:30", "东1-202", "补考", isUpcoming = false),
            // 本学期教学周内考试（2026 秋第 10 周）
            ExamItem("curr_mid", "线性代数", "2026-11-04 14:00--16:00", "东1-301", "正常考试", isUpcoming = true),
            // 本学期内进行的补考/缓考（即使课程来自往学期）
            ExamItem("curr_makeup", "电路理论（往学期）", "2026-09-12 08:30--10:30", "东1-302", "补考", isUpcoming = false),
            // 本学期考试周考试（超出 19 个教学周，2027-01-18 在 2026 秋 periodEndDate 2027-02-24 之内）
            ExamItem("curr_final", "高等数学期末", "2027-01-18 08:30--10:30", "东1-303", "正常考试", isUpcoming = true),
            // 下一学期考试（2027 春第 2 周，相同教学周编号不能误投影到 2026 秋第 2 周）
            ExamItem("next_1", "操作系统", "2027-03-08 08:30--10:30", "东1-401", "正常考试", isUpcoming = true),
            // 下一学期补考
            ExamItem("next_makeup", "概率论", "2027-03-10 08:30--10:30", "东1-402", "缓考", isUpcoming = true)
        )

        // 1. 课视图（LessonTimelineBuilder）：只保留本学期 3 场考试
        val entries = LessonTimelineBuilder.build(
            rawCells = listOf(sampleCell()),
            overrides = TimetableOverridesPayload(),
            exams = exams,
            semesterTeachingWeeks = 19,
            firstWeekMonday = fall2026Scope.startDate,
            weekForDate = fall2026Prefs::teachingWeekOn,
            today = LocalDate.of(2026, 12, 16),
            semesterScope = fall2026Scope
        )
        val examNames = entries.filterIsInstance<LessonTimelineEntry.Lesson>()
            .filter { it.cell.isExam }
            .map { it.cell.courseName }
            .toSet()
        assertEquals(setOf("线性代数", "电路理论（往学期）", "高等数学期末"), examNames)

        // 2. 周视图/日视图（第 2 周）：不能混入 2027 春第 2 周的“操作系统”或“概率论”
        val week2Cells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = listOf(sampleCell()),
            week = 2,
            sectionMode = SectionMode.COMBINE,
            overrides = TimetableOverridesPayload(),
            exams = exams,
            weekForDate = fall2026Prefs::teachingWeekOn,
            semesterScope = fall2026Scope
        )
        val week2ExamNames = week2Cells.filter { it.isExam }.map { it.courseName }.toSet()
        assertEquals(setOf("电路理论（往学期）"), week2ExamNames)
        assertNull(fall2026Prefs.teachingWeekOn(LocalDate.of(2027, 3, 8)))

        // 3. 上课提醒（UpcomingClassResolver）：下学期日期不触发当前学期考试提醒
        assertNull(
            UpcomingClassResolver.resolve(
                cells = emptyList(),
                date = LocalDate.of(2027, 3, 8),
                week = fall2026Prefs.teachingWeekOn(LocalDate.of(2027, 3, 8)),
                now = LocalTime.of(8, 15),
                exams = exams,
                semesterScope = fall2026Scope
            )
        )

        // 4. 学期推进与概览预告：不把下学期考试算作本学期未结束的考试
        assertFalse(ScheduleAdvance.hasUpcomingExams(exams, semesterScope = null))
        val advance = ScheduleAdvance.resolve(
            rawCells = emptyList(),
            overrides = TimetableOverridesPayload(),
            exams = exams,
            currentWeek = 19,
            semesterTeachingWeeks = 19,
            today = LocalDate.of(2027, 1, 10),
            now = LocalTime.of(22, 0),
            weekForDate = fall2026Prefs::teachingWeekOn,
            semesterScope = fall2026Scope
        )
        assertTrue(advance.hasUpcomingExams) // 2027-01-18 的本学期期末考
        assertNull(
            DashboardUpcomingResolver.resolve(
                rawCells = emptyList(),
                overrides = TimetableOverridesPayload(),
                exams = exams,
                currentWeek = 19,
                semesterTeachingWeeks = 19,
                today = LocalDate.of(2027, 1, 10),
                now = LocalTime.of(22, 0),
                weekForDate = fall2026Prefs::teachingWeekOn,
                advance = advance,
                semesterScope = fall2026Scope
            )
        )
    }

    @Test
    fun legacyAndPreviousSemesterOverridesAreHiddenWithoutSilentDeletion() {
        val raw = sampleCell(id = "math_1", name = "高等数学", day = 1, section = 1)
        val legacyJson = """
            {
              "reschedules": [
                {
                  "id": "old_resched",
                  "week": 6,
                  "targetWeek": 6,
                  "sourceMatch": {
                    "cellId": "math_1",
                    "courseId": "math_1",
                    "courseName": "高等数学",
                    "originDay": 1,
                    "originCombineSection": 1
                  },
                  "targetDay": 3,
                  "targetSectionMode": "combine",
                  "targetCombineSection": 2,
                  "location": "旧楼101"
                }
              ],
              "customCourses": [
                {
                  "id": "old_lab",
                  "category": "lab",
                  "courseName": "上学期遗留实验",
                  "week": 6,
                  "day": 2,
                  "slotPeriod": 3
                }
              ],
              "cancelledCourses": [
                {
                  "id": "old_cancel",
                  "week": 6,
                  "sourceMatch": {
                    "cellId": "math_1",
                    "courseId": "math_1",
                    "courseName": "高等数学",
                    "originDay": 1,
                    "originCombineSection": 1
                  },
                  "reason": "上学期停课"
                }
              ]
            }
        """.trimIndent()

        // 1. 旧版 JSON 可安全反序列化（semesterId 默认为 ""）
        val decoded = Json { ignoreUnknownKeys = true }.decodeFromString<TimetableOverridesPayload>(legacyJson)
        assertEquals(1, decoded.reschedules.size)
        assertEquals("", decoded.reschedules.single().semesterId)

        // 2. 合并前一学期与本学期的记录
        val combined = decoded.copy(
            customCourses = decoded.customCourses + listOf(
                CustomCourseEntry(
                    id = "prev_sem_lab",
                    courseName = "2026春实验",
                    week = 6,
                    day = 4,
                    semesterId = "2026-1"
                ),
                CustomCourseEntry(
                    id = "curr_sem_lab",
                    courseName = "2026秋实验",
                    week = 6,
                    day = 5,
                    semesterId = "2026-2"
                )
            ),
            reschedules = decoded.reschedules + TimetableRescheduleEntry(
                id = "prev_resched",
                week = 6,
                sourceMatch = RescheduleSourceMatch(cellId = "math_1", courseName = "高等数学", originDay = 1, originCombineSection = 1),
                targetDay = 2,
                semesterId = "2026-1"
            ),
            cancelledCourses = decoded.cancelledCourses + CancelledCourseEntry(
                id = "prev_cancel",
                week = 6,
                sourceMatch = RescheduleSourceMatch(cellId = "math_1", courseName = "高等数学", originDay = 1, originCombineSection = 1),
                semesterId = "2026-1"
            )
        )

        val week6 = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = listOf(raw),
            week = 6,
            sectionMode = SectionMode.COMBINE,
            overrides = combined,
            semesterScope = fall2026Scope
        )
        // 旧记录与 2026-1 记录不生效：高等数学不被停课/调出，只新增 2026-2 的实验
        assertTrue(week6.any { it.courseName == "高等数学" && !it.isCancelled && !it.isMovedOut })
        assertEquals(listOf("2026秋实验"), week6.filter { it.isCustomCourse }.map { it.courseName })
        // 原始列表未丢失，保留归档恢复可能
        assertEquals(3, combined.customCourses.size)
    }

    @Test
    fun unconfirmedSemesterScopeNeverFallsBackToShowingAllExamsOrOverrides() {
        val exams = listOf(ExamItem("e1", "高等数学", "2026-11-04 14:00--16:00", "东1-101", "正常考试"))
        val overrides = TimetableOverridesPayload(
            customCourses = listOf(
                CustomCourseEntry(id = "c1", courseName = "实验课", week = 1, day = 1, semesterId = "2026-2")
            )
        )
        val week1 = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = emptyList(),
            week = 1,
            sectionMode = SectionMode.COMBINE,
            overrides = overrides,
            exams = exams,
            weekForDate = { 1 },
            semesterScope = null
        )
        assertTrue(week1.isEmpty())

        val timeline = LessonTimelineBuilder.build(
            rawCells = emptyList(),
            overrides = overrides,
            exams = exams,
            semesterTeachingWeeks = 19,
            firstWeekMonday = LocalDate.of(2026, 8, 31),
            weekForDate = { 1 },
            today = LocalDate.of(2026, 9, 1),
            semesterScope = null
        )
        // 只剩末卡 Holiday
        assertEquals(1, timeline.size)
        assertTrue(timeline.single() is LessonTimelineEntry.Holiday)
    }

    @Test
    fun timetableAndCurrentCourseCacheEntitiesRequireMatchingSemesterId() {
        val staleTimetable = TimetableEntity(studentId = "1001", json = "{}", semesterId = "2026-1")
        val legacyTimetable = TimetableEntity(studentId = "1001", json = "{}")
        val validTimetable = TimetableEntity(studentId = "1001", json = "{}", semesterId = "2026-2")

        val currentId = SchoolCalendar.normalizeSemesterId("46", "2")
        assertEquals("2026-2", currentId)
        assertFalse(staleTimetable.semesterId == currentId)
        assertFalse(legacyTimetable.semesterId == currentId)
        assertTrue(validTimetable.semesterId == currentId)

        val staleCourses = CurrentCoursesEntity(studentId = "1001", json = "[]", semesterId = "2026-1")
        assertFalse(staleCourses.semesterId == currentId)
    }

    @Test
    fun timetableJumpRequestDistinguishesDashboardPreviewAnimationAndNoticeImport() {
        val previewJump = TimetableJumpRequest(
            week = 17,
            day = 1,
            animateTabSwitch = true,
            source = TimetableJumpSource.DASHBOARD_PREVIEW
        )
        assertTrue(previewJump.animateTabSwitch)
        assertEquals(TimetableJumpSource.DASHBOARD_PREVIEW, previewJump.source)

        val noticeJump = TimetableJumpRequest(
            week = 15,
            day = 3,
            message = "已保存调课"
        )
        assertFalse(noticeJump.animateTabSwitch)
        assertEquals(TimetableJumpSource.NOTICE_IMPORT, noticeJump.source)
        assertEquals("已保存调课", noticeJump.message)
    }
}
