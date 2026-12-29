package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.RescheduleSourceMatch
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.notify.UpcomingClassResolver
import com.glassous.betterhrbust.core.util.TimetableOverrides
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** 上课提醒的取课逻辑与后台精确唤醒计算：纯函数测试，不依赖 Android 运行时。 */
class UpcomingClassResolverTest {
    private val date = LocalDate.of(2026, 11, 9) // 周一
    private val today = date.dayOfWeek.value
    private val week = 5

    private fun cell(
        section: Int,
        weeks: String = "1-20",
        name: String = "高等数学",
        location: String = "教1-302",
        teacher: String = "张老师",
        day: Int = today
    ) = TimetableCell(
        id = "$name-$section-$day",
        courseId = "course-$name",
        day = day,
        sectionIndex = section,
        sectionLabel = "第${section}大节",
        courseName = name,
        courseSeq = "01",
        location = location,
        teacher = teacher,
        weeks = weeks,
        hoursType = ""
    )

    private fun at(hour: Int, minute: Int, second: Int = 0, nano: Int = 0): LocalTime =
        LocalTime.of(hour, minute, second, nano)

    @Test
    fun `恰好二十分钟仍提醒`() {
        val result = UpcomingClassResolver.resolve(listOf(cell(1)), date, week, at(7, 50))
        assertNotNull(result)
        assertEquals(LocalDateTime.of(date, at(8, 10)), result!!.start)
        assertEquals(20L, result.minutesUntil(LocalDateTime.of(date, at(7, 50))))
    }

    @Test
    fun `超过二十分钟不提醒`() {
        assertNull(UpcomingClassResolver.resolve(listOf(cell(1)), date, week, at(7, 49)))
    }

    @Test
    fun `已开始的大节不再作为候选`() {
        assertNull(UpcomingClassResolver.resolve(listOf(cell(1)), date, week, at(8, 11)))
    }

    @Test
    fun `多节课时选中最近的一节`() {
        val cells = listOf(cell(1, name = "大学英语"), cell(2, name = "数据结构"))
        val result = UpcomingClassResolver.resolve(cells, date, week, at(9, 55))
        assertNotNull(result)
        assertEquals("数据结构", result!!.courseName)
        assertEquals(15L, result.minutesUntil(LocalDateTime.of(date, at(9, 55))))
    }

    @Test
    fun `周次不匹配的课程被过滤`() {
        assertNull(UpcomingClassResolver.resolve(listOf(cell(1, weeks = "1-4")), date, week, at(7, 55)))
    }

    @Test
    fun `教学周未知时不提醒`() {
        assertNull(UpcomingClassResolver.resolve(listOf(cell(1)), date, null, at(7, 55)))
    }

    @Test
    fun `非当天的课程被忽略`() {
        val otherDay = if (today == 7) 1 else today + 1
        assertNull(
            UpcomingClassResolver.resolve(
                listOf(cell(1, day = otherDay)), date, week, at(7, 55)
            )
        )
    }

    @Test
    fun `空课表返回空`() {
        assertNull(UpcomingClassResolver.resolve(emptyList(), date, week, at(7, 55)))
    }

    @Test
    fun `教室缺失时回退为待公布`() {
        val result = UpcomingClassResolver.resolve(
            listOf(cell(1, location = "")), date, week, at(7, 55)
        )
        assertEquals("地点待公布", result!!.location)
    }

    @Test
    fun `节次越界不会抛异常`() {
        assertNull(UpcomingClassResolver.resolve(listOf(cell(9)), date, week, at(7, 55)))
    }

    @Test
    fun `窗口内下一整分跳变点严格递增且在最后一分钟指向开课时刻`() {
        val upcoming = UpcomingClassResolver.resolve(listOf(cell(1)), date, week, at(7, 50))!!
        // 07:50:00（显示 20分）-> 下次在 07:51:00 跳变为 19分
        val b1 = UpcomingClassResolver.nextActiveBoundary(upcoming, LocalDateTime.of(date, at(7, 50, 0)))
        assertEquals(LocalDateTime.of(date, at(7, 51, 0)), b1)
        assertEquals(19L, upcoming.minutesUntil(b1))

        // 07:50:59.900（Duration.seconds 已为 1140，显示 19分）-> 下次在 07:52:00 跳变为 18分，绝不原地死循环
        val almost51 = LocalDateTime.of(date, at(7, 50, 59, 900_000_000))
        val b2 = UpcomingClassResolver.nextActiveBoundary(upcoming, almost51)
        assertEquals(LocalDateTime.of(date, at(7, 52, 0)), b2)
        assertTrue(b2.isAfter(almost51))

        // 08:09:15（显示 1分）-> 下次直接指向 08:10:00 准点收起通知
        val bLast = UpcomingClassResolver.nextActiveBoundary(upcoming, LocalDateTime.of(date, at(8, 9, 15)))
        assertEquals(LocalDateTime.of(date, at(8, 10, 0)), bLast)
    }

    @Test
    fun `窗口外计算当天与跨天下一节课前二十分钟唤醒时刻`() {
        val tuesday = date.plusDays(1)
        val cells = listOf(
            cell(1, day = date.dayOfWeek.value),
            cell(2, day = tuesday.dayOfWeek.value, weeks = "6-6")
        )

        // 当天早上 07:00 -> 指向当天第一节课前 20 分钟（07:50）
        val sameDayWake = UpcomingClassResolver.nextReminderWakeup(
            cells = cells,
            now = LocalDateTime.of(date, at(7, 0)),
            weekForDate = { week }
        )
        assertEquals(LocalDateTime.of(date, at(7, 50)), sameDayWake)

        // 周日晚上 21:00，下周一进入第 6 周 -> 跨天找到周二第 6 周第二节课（10:05 开始，09:45 唤醒）
        val sundayBeforeWeek6 = tuesday.minusDays(2) // 周日
        val crossWeekWake = UpcomingClassResolver.nextReminderWakeup(
            cells = listOf(cell(2, day = tuesday.dayOfWeek.value, weeks = "6-6")),
            now = LocalDateTime.of(sundayBeforeWeek6, at(21, 0)),
            weekForDate = { d -> if (!d.isBefore(tuesday.minusDays(1))) 6 else 5 }
        )
        val expectedSection2Window = UpcomingClassResolver
            .resolve(listOf(cell(2, day = tuesday.dayOfWeek.value, weeks = "6-6")), tuesday, 6, at(9, 55))!!
            .start
            .minusMinutes(20)
        assertEquals(expectedSection2Window, crossWeekWake)

        // 空课表不注册任何闹钟
        assertNull(
            UpcomingClassResolver.nextReminderWakeup(
                cells = emptyList(),
                now = LocalDateTime.of(date, at(7, 0)),
                weekForDate = { week }
            )
        )
    }

    @Test
    fun `单周调课会抑制原时段提醒并按新时段与自定义教室触发`() {
        val original = cell(section = 1, weeks = "1-20", name = "高等数学", location = "教1-302")
        val overrides = TimetableOverridesPayload(
            reschedules = listOf(
                TimetableRescheduleEntry(
                    id = "res-notify-1",
                    week = week,
                    sourceMatch = RescheduleSourceMatch(
                        courseName = "高等数学",
                        originDay = today,
                        originCombineSection = 1,
                        originLocation = "教1-302",
                        originTeacher = "张老师"
                    ),
                    targetDay = today,
                    targetSectionMode = "combine",
                    targetCombineSection = 3,
                    location = "创新楼B405",
                    semesterId = "2026-2"
                )
            )
        )
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")

        // 原第 1 大节（08:10）已调走，07:55 不应再提醒
        assertNull(UpcomingClassResolver.resolve(listOf(original), date, week, at(7, 55), overrides = overrides, semesterScope = scope))

        // 新第 3 大节（13:30）前 20 分钟（13:15）触发提醒，且教室为自定义目标教室
        val moved = UpcomingClassResolver.resolve(listOf(original), date, week, at(13, 15), overrides = overrides, semesterScope = scope)
        assertNotNull(moved)
        assertEquals("高等数学", moved!!.courseName)
        assertEquals("创新楼B405", moved.location)
        assertEquals(LocalDateTime.of(date, at(13, 30)), moved.start)

        // 07:00 时下一次后台唤醒跳过已调走的第 1 大节，直接指向新第 3 大节前 20 分钟（13:10）
        val wakeup = UpcomingClassResolver.nextReminderWakeup(
            cells = listOf(original),
            now = LocalDateTime.of(date, at(7, 0)),
            overrides = overrides,
            weekForDate = { week },
            semesterScope = scope
        )
        assertEquals(LocalDateTime.of(date, at(13, 10)), wakeup)
    }

    @Test
    fun `手动实验课支持自定义精确起止时间并参与提醒与唤醒调度`() {
        val overrides = TimetableOverridesPayload(
            customCourses = listOf(
                CustomCourseEntry(
                    id = "lab-notify-1",
                    category = "lab",
                    courseName = "大学物理实验",
                    location = "实验楼A302",
                    teacher = "李老师",
                    week = week,
                    day = today,
                    timeMode = "custom",
                    startTime = "14:15",
                    endTime = "16:45",
                    semesterId = "2026-2"
                )
            )
        )
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")

        // 13:54 超过 20 分钟不触发；13:55 恰好 20 分钟触发
        assertNull(UpcomingClassResolver.resolve(emptyList(), date, week, at(13, 54), overrides = overrides, semesterScope = scope))
        val lab = UpcomingClassResolver.resolve(emptyList(), date, week, at(13, 55), overrides = overrides, semesterScope = scope)
        assertNotNull(lab)
        assertEquals("大学物理实验", lab!!.courseName)
        assertEquals("实验楼A302", lab.location)
        assertEquals(LocalDateTime.of(date, at(14, 15)), lab.start)
        assertEquals(LocalDateTime.of(date, at(16, 45)), lab.end)

        // 即使原始教务课表为空，自定义实验课仍注册精确唤醒闹钟（13:55）
        val wakeup = UpcomingClassResolver.nextReminderWakeup(
            cells = emptyList(),
            now = LocalDateTime.of(date, at(12, 0)),
            overrides = overrides,
            weekForDate = { week },
            semesterScope = scope
        )
        assertEquals(LocalDateTime.of(date, at(13, 55)), wakeup)
    }

    @Test
    fun `提醒携带课程性质标签：调课与实验`() {
        val original = cell(section = 1, weeks = "1-20", name = "高等数学", location = "教1-302")
        val reschedule = TimetableOverridesPayload(
            reschedules = listOf(
                TimetableRescheduleEntry(
                    id = "res-tag",
                    week = week,
                    sourceMatch = RescheduleSourceMatch(
                        courseName = "高等数学",
                        originDay = today,
                        originCombineSection = 1,
                        originLocation = "教1-302",
                        originTeacher = "张老师"
                    ),
                    targetDay = today,
                    targetSectionMode = "combine",
                    targetCombineSection = 3,
                    location = "创新楼B405",
                    semesterId = "2026-2"
                )
            )
        )
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")
        val moved = UpcomingClassResolver.resolve(listOf(original), date, week, at(13, 15), overrides = reschedule, semesterScope = scope)
        assertNotNull(moved)
        assertEquals("调课", moved!!.tag)
        assertFalse(moved.isExam)

        val lab = UpcomingClassResolver.resolve(
            emptyList(),
            date,
            week,
            at(13, 55),
            overrides = TimetableOverridesPayload(
                customCourses = listOf(
                    CustomCourseEntry(
                        id = "lab-tag",
                        category = "lab",
                        courseName = "大学物理实验",
                        location = "实验楼A302",
                        week = week,
                        day = today,
                        timeMode = "custom",
                        startTime = "14:15",
                        endTime = "16:45",
                        semesterId = "2026-2"
                    )
                )
            ),
            semesterScope = scope
        )
        assertNotNull(lab)
        assertEquals("实验", lab!!.tag)

        // 普通课程没有标签
        val plain = UpcomingClassResolver.resolve(listOf(cell(1)), date, week, at(7, 50))
        assertNotNull(plain)
        assertEquals("", plain!!.tag)
    }

    @Test
    fun `本周已停课的课程不再提醒也不参与唤醒调度`() {
        val original = cell(section = 1, weeks = "1-20", name = "高等数学", location = "教1-302")
        val second = cell(section = 2, weeks = "1-20", name = "数据结构", location = "教1-305")
        val overrides = TimetableOverridesPayload(
            cancelledCourses = listOf(
                CancelledCourseEntry(
                    id = "cancel-1",
                    week = week,
                    sourceMatch = TimetableOverrides.buildRescheduleSourceMatch(original),
                    reason = "运动会",
                    semesterId = "2026-2"
                )
            )
        )
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")

        // 07:50 处于已停课的第 1 大节课前 20 分钟内：不应提醒
        assertNull(UpcomingClassResolver.resolve(listOf(original, second), date, week, at(7, 50), overrides = overrides, semesterScope = scope))

        // 唤醒调度跳过已停课时段，指向第 2 大节（10:10）前 20 分钟
        val wakeup = UpcomingClassResolver.nextReminderWakeup(
            cells = listOf(original, second),
            now = LocalDateTime.of(date, at(7, 0)),
            overrides = overrides,
            weekForDate = { week },
            semesterScope = scope
        )
        assertEquals(LocalDateTime.of(date, at(9, 50)), wakeup)

        // 下一周该课程恢复正常提醒
        assertNotNull(UpcomingClassResolver.resolve(listOf(original, second), date, week + 1, at(7, 50), overrides = overrides, semesterScope = scope))
    }

    @Test
    fun `周日夜间能提醒次周一凌晨的自定义课程且按目标周次`() {
        val monday = date
        val sunday = monday.minusDays(1)
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")!!
        val overrides = TimetableOverridesPayload(
            customCourses = listOf(
                CustomCourseEntry(
                    id = "midnight-class",
                    courseName = "凌晨自定义课",
                    week = scope.teachingWeekOn(monday)!!,
                    day = monday.dayOfWeek.value,
                    timeMode = "custom",
                    startTime = "00:05",
                    endTime = "01:00",
                    semesterId = scope.semesterId
                )
            )
        )
        val open = sunday.atTime(23, 45)
        val weekForDate = scope::teachingWeekOn
        assertEquals(
            open,
            UpcomingClassResolver.nextReminderWakeup(
                emptyList(), open.minusMinutes(1), weekForDate,
                overrides = overrides, semesterScope = scope
            )
        )
        assertNull(
            UpcomingClassResolver.resolveCurrentWindow(
                emptyList(), open.minusNanos(1), weekForDate,
                overrides = overrides, semesterScope = scope
            )
        )
        val candidate = UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), open, weekForDate,
            overrides = overrides, semesterScope = scope
        )
        assertEquals("凌晨自定义课", candidate?.courseName)
        assertEquals(monday.atTime(0, 5), candidate?.start)
        assertEquals(open.plusMinutes(1), UpcomingClassResolver.nextReminderWakeup(
            emptyList(), open, weekForDate, overrides = overrides, semesterScope = scope
        ))
        // Midnight does not switch back to the preceding teaching week or drop the reminder.
        assertEquals(candidate?.start, UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), monday.atStartOfDay(), weekForDate,
            overrides = overrides, semesterScope = scope
        )?.start)
        assertNull(UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), monday.atTime(0, 5), weekForDate,
            overrides = overrides, semesterScope = scope
        ))
    }

    @Test
    fun `次日凌晨考试在前一晚三十分钟窗口提醒且不需要教学周`() {
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")!!
        val open = date.minusDays(1).atTime(23, 40)
        val exams = listOf(ExamItem("demo-exam", "模拟考试", "$date 00:10-01:10", "示例考场", "考试"))
        assertEquals(open, UpcomingClassResolver.nextReminderWakeup(
            emptyList(), open.minusSeconds(1), { null }, exams = exams, semesterScope = scope
        ))
        val candidate = UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), open, { null }, exams = exams, semesterScope = scope
        )
        assertTrue(candidate?.isExam == true)
        assertEquals(date.atTime(0, 10), candidate?.start)
        assertNull(UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), open, { null }, exams = exams, semesterScope = null
        ))
    }

    @Test
    fun `次日考试的窗口早于今日晚课时调度较早窗口且候选按开课时间切换`() {
        val sunday = date.minusDays(1)
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")!!
        val overrides = TimetableOverridesPayload(
            customCourses = listOf(CustomCourseEntry(
                id = "late-class",
                courseName = "深夜自定义课",
                week = scope.teachingWeekOn(sunday)!!,
                day = sunday.dayOfWeek.value,
                timeMode = "custom",
                startTime = "23:55",
                endTime = "23:59",
                semesterId = scope.semesterId
            ))
        )
        val exams = listOf(ExamItem("demo-exam", "模拟考试", "$date 00:01-01:10", "示例考场", "考试"))
        // 23:55 course opens at 23:35; 00:01 exam opens earlier at 23:31.
        val weekForDate = scope::teachingWeekOn
        assertEquals(sunday.atTime(23, 31), UpcomingClassResolver.nextReminderWakeup(
            emptyList(), sunday.atTime(23, 0), weekForDate,
            overrides = overrides, exams = exams, semesterScope = scope
        ))
        assertTrue(UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), sunday.atTime(23, 31), weekForDate,
            overrides = overrides, exams = exams, semesterScope = scope
        )?.isExam == true)
        assertEquals("深夜自定义课", UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), sunday.atTime(23, 35), weekForDate,
            overrides = overrides, exams = exams, semesterScope = scope
        )?.courseName)
    }

    @Test
    fun `跨日教学周未知时不猜测凌晨课程`() {
        val scope = com.glassous.betterhrbust.core.util.SchoolCalendar.scopeFor("46", "2")!!
        val overrides = TimetableOverridesPayload(customCourses = listOf(CustomCourseEntry(
            id = "unknown-week",
            courseName = "凌晨课",
            week = scope.teachingWeekOn(date)!!,
            day = date.dayOfWeek.value,
            timeMode = "custom",
            startTime = "00:05",
            endTime = "01:00",
            semesterId = scope.semesterId
        )))
        val sunday = date.minusDays(1)
        assertNull(UpcomingClassResolver.resolveCurrentWindow(
            emptyList(), sunday.atTime(23, 50), { queried ->
                if (queried == sunday) scope.teachingWeekOn(sunday) else null
            },
            overrides = overrides, semesterScope = scope
        ))
    }
}
