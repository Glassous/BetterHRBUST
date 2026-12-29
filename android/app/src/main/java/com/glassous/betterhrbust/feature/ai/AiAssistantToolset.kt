package com.glassous.betterhrbust.feature.ai

import com.glassous.betterhrbust.core.model.CancelledCourseEntry
import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.CurriculumPlanResult
import com.glassous.betterhrbust.core.model.CustomCourseEntry
import com.glassous.betterhrbust.core.model.ExamItem
import com.glassous.betterhrbust.core.model.NoticeItem
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.model.TimetableCell
import com.glassous.betterhrbust.core.model.TimetableOverridesPayload
import com.glassous.betterhrbust.core.model.TimetableRescheduleEntry
import com.glassous.betterhrbust.core.model.TimetableResult
import com.glassous.betterhrbust.core.parser.AcademicParsers
import com.glassous.betterhrbust.core.util.ClassNameMatcher
import com.glassous.betterhrbust.core.util.GpaCalculator
import com.glassous.betterhrbust.core.util.SchoolCalendar
import com.glassous.betterhrbust.core.util.TeachingWeek
import com.glassous.betterhrbust.core.util.TimetableOverrides
import com.glassous.betterhrbust.feature.timetable.BaseSlots
import com.glassous.betterhrbust.feature.timetable.CombineSlots
import com.glassous.betterhrbust.feature.timetable.SectionMode
import com.glassous.betterhrbust.feature.timetable.slotRangeText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * 本地缓存数据快照：所有只读与写操作提案工具均基于与 UI 同一份 Room 缓存快照计算，
 * 确保 GPA、学分、课表、考试与界面显示完全一致，同时便于纯单测验证。
 */
data class AcademicAssistantSnapshot(
    val studentId: String,
    val username: String,
    val today: LocalDate,
    val currentWeek: Int,
    val maxTeachingWeeks: Int,
    val semesterName: String,
    val firstMonday: LocalDate?,
    val lastSyncText: String,
    val sendMaskedProfile: Boolean,
    val timetable: TimetableResult?,
    val overrides: TimetableOverridesPayload,
    val scores: List<ScoreItem>?,
    val exams: List<ExamItem>?,
    val curriculum: CurriculumPlanResult?,
    val currentCourses: List<CurrentCourseItem>?,
    val profile: PersonalInfo?,
    val notices: List<NoticeItem>,
    val semesterScope: com.glassous.betterhrbust.core.util.SemesterScope? = null,
    // The runtime supplies campus-local time; date-only synthetic fixtures remain deterministic.
    val campusNow: LocalDateTime = today.atStartOfDay(),
    // Unknown dates were excluded by the selected-semester filter; retain their uncertainty.
    val unknownScopedExamDateCount: Int = 0
)

data class ToolExecutionResult(
    val jsonOutput: String,
    val displaySummary: String,
    val isError: Boolean = false,
    val proposal: TimetableActionProposal? = null
)

/**
 * BetterHRBUST Android 对话式 AI 工具集（8 个只读查询工具 + 3 个课表变更提案工具）。
 */
object AiAssistantToolset {

    private const val MAX_RECORDS = 40
    private val isoDate: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun toolDisplayName(toolName: String): String = when (toolName) {
        "query_overview" -> "查询学业概览"
        "query_timetable" -> "查询本地课表"
        "query_scores_and_gpa" -> "查询成绩与绩点"
        "query_exams" -> "查询考试安排"
        "query_curriculum_and_credits" -> "查询培养方案与学分"
        "query_my_courses" -> "查询在修与已修课程"
        "query_profile" -> "查询学籍信息"
        "query_notices" -> "查询校园公告"
        "propose_add_course" -> "生成加课确认卡片"
        "propose_move_course" -> "生成调课确认卡片"
        "propose_delete_or_restore_course" -> "生成删课/还原卡片"
        else -> "调用 $toolName"
    }

    /** 构造 OpenAI 兼容 tools JSON 定义；当关闭发送学籍时从定义中直接移除 query_profile。 */
    fun buildToolDefinitions(sendMaskedProfile: Boolean): JsonArray = buildJsonArray {
        add(fnTool(
            name = "query_overview",
            description = "查询综合学业概览（今日/明日课表、成绩摘要、近期考试）。仅需要多类数据汇总时使用。单问考试时间调用 query_exams；单问成绩构成/平时、期末、实验占比调用 query_my_courses；单问 GPA 调用 query_scores_and_gpa。",
            properties = buildJsonObject {
                put("exam_days", intProp("近期考试窗口天数，默认 14"))
            }
        ))
        add(fnTool(
            name = "query_timetable",
            description = "查询指定教学周、指定日期、指定星期或按课程名搜索全学期课表（含临时调课、新增自定义课、已停课记录及未排课课程）。在执行调课、删课、停课或还原前必须先调用本工具获取准确 cellId/customCourseId/rescheduleId。",
            properties = buildJsonObject {
                put("week", intProp("教学周，必须在当前学期范围；与 date 都缺省时才默认当前周"))
                put("date", strProp("按完整日期 YYYY-MM-DD 查询，仅当前学期教学日；不得与 week/day 矛盾"))
                put("day", intProp("星期几 1=周一 .. 7=周日，可选"))
                put("course_keyword", strProp("按课程名/教师/地点关键字搜索全学期排课，可选"))
            }
        ))
        add(fnTool(
            name = "query_scores_and_gpa",
            description = "查询已出成绩与官方五分制学业统计（GPA、均分、学位绩点、推免、挂科、实际成绩）。不查询课程考核构成、平时/期末/实验占比；这些用 query_my_courses。",
            properties = buildJsonObject {
                put("course_keyword", strProp("按课程名关键字筛选，可选"))
                put("semester", strProp("按学期筛选，如 2025 秋 / 2026 春，可选"))
                put("property", strProp("按课程性质筛选：必修 / 限选 / 任选，可选"))
                put("failed_only", boolProp("true 只看挂科/未通过课程，默认 false"))
                put("limit", intProp("最多返回明细条数，默认 40"))
            }
        ))
        add(fnTool(
            name = "query_exams",
            description = "查询考试日期、开考/结束时间、考场。按学校当前时间判断未开始、正在考、已结束；问今天/某日须传 date，只问下场考试使用 next_only=true，问某一门使用课程名。",
            properties = buildJsonObject {
                put("course_keyword", strProp("按课程名关键字筛选，可选"))
                put("date", strProp("只查询该完整日期（YYYY-MM-DD）的考试，可选"))
                put("upcoming_only", boolProp("true 看尚未结束考试；false 含已结束；按指定日期或课程默认含已结束"))
                put("next_only", boolProp("true 仅返回时间最近、尚未开考的下一场"))
            }
        ))
        add(fnTool(
            name = "query_curriculum_and_credits",
            description = "查询培养方案各课组学分完成进度（已获学分 / 要求学分 / 完成百分比及课组明细）。",
            properties = buildJsonObject {
                put("group_keyword", strProp("按课组名称筛选，可选"))
            }
        ))
        add(fnTool(
            name = "query_my_courses",
            description = "查询本学期在修课程的考核方式和成绩构成（平时/期末/实验占比、总评权重）、教师、学分、时间地点。问『成绩分成』『成绩构成』时使用此工具的 assessment_only=true，读取原文，不从成绩单推占比。",
            properties = buildJsonObject {
                put("keyword", strProp("按课程名或教师筛选，可选"))
                put("current_only", boolProp("true 仅返回本学期在修课程，默认 true"))
                put("assessment_only", boolProp("true 只返回指定课程的考核方式/考试类型原文"))
            }
        ))
        if (sendMaskedProfile) {
            add(fnTool(
                name = "query_profile",
                description = "查询已脱敏的个人学籍信息（姓名、学院、专业、年级、班级、在籍状态；证件号/手机号/邮箱/住址已脱敏打码）。",
                properties = buildJsonObject {}
            ))
        }
        add(fnTool(
            name = "query_notices",
            description = "查询本地缓存的校园/教务公告列表。",
            properties = buildJsonObject {
                put("keyword", strProp("按标题或正文关键字筛选，可选"))
                put("limit", intProp("最多返回条数，默认 15"))
            }
        ))
        add(fnTool(
            name = "propose_add_course",
            description = "在对话中生成「新增课程 / 补课 / 实验课」确认卡片，由用户点击确认后写入本地课表并刷新小组件与提醒。支持按日期或周次+星期、按大节/小节或 HH:mm 起止时间自动识别（如 13:30–15:10 或 5–6 节会自动合并为第3大节，切勿将一个大节拆成两次调用上传两个小节），也支持多周批量加课。",
            properties = buildJsonObject {
                put("course_name", strProp("课程名称（必填）"))
                put("date", strProp("具体上课日期 YYYY-MM-DD（支持与 week/day 二选一）"))
                put("week", intProp("教学周 1..26（若未提供 date）"))
                put("weeks", buildJsonObject {
                    put("type", "array")
                    put("items", buildJsonObject { put("type", "integer") })
                    put("description", "多周批量添加时的教学周数组，如 [14, 15, 16]，可选")
                })
                put("day", intProp("星期几 1=周一..7=周日（若未提供 date）"))
                put("combine_section", intProp("第几大节 1..6（常规 2 小节大课优先使用，1=1-2节, 2=3-4节, 3=5-6节, 4=7-8节, 5=9-10节, 6=11-12节）"))
                put("base_section", intProp("起始小节 1..12（仅当单小节或跨 3 小节等非常规节次时使用；若传奇数小节+span=2 会自动归并为对应大节）"))
                put("base_span", intProp("连续小节数 1..4，默认 2"))
                put("start_time", strProp("开始时间 HH:mm（如 13:30 / 18:00 / 14:00），结合 end_time 智能匹配大节、单小节、连续多小节或自定义时段"))
                put("end_time", strProp("结束时间 HH:mm，可选；强烈建议用户给出了明确结束时间时一并传入，便于工具智能判断是大节、小节还是跨节实验"))
                put("location", strProp("上课教室/地点，未知可留空"))
                put("teacher", strProp("任课教师，未知可留空"))
                put("category", strProp("custom（自定义/补课）或 lab（实验课），默认 custom"))
                put("note", strProp("备注说明，可选"))
            },
            required = listOf("course_name")
        ))
        add(fnTool(
            name = "propose_move_course",
            description = "在对话中生成「调课 / 跨周调课 / 换教室」确认卡片。调用前必须先用 query_timetable 查到原课程信息。",
            properties = buildJsonObject {
                put("course_name", strProp("原课程名称（必填）"))
                put("source_cell_id", strProp("原课程的 cellId（强烈推荐传入 query_timetable 返回的精确值）"))
                put("source_date", strProp("原课日期 YYYY-MM-DD，可选"))
                put("source_week", intProp("原课所在教学周 1..26"))
                put("source_day", intProp("原课星期 1..7"))
                put("source_combine_section", intProp("原课第几大节 1..6"))
                put("target_date", strProp("调整后日期 YYYY-MM-DD（可自动换算目标周与星期）"))
                put("target_week", intProp("调整后教学周 1..26"))
                put("target_day", intProp("调整后星期 1..7"))
                put("target_combine_section", intProp("调整后第几大节 1..6"))
                put("target_base_section", intProp("调整后精确小节 1..12（仅单小节调课时传）"))
                put("target_start_time", strProp("调整后开始时间 HH:mm（如 18:00），未传节次时自动映射"))
                put("location", strProp("调整后教室；若未变更可留空沿用原教室"))
                put("teacher", strProp("调整后教师；未变更可留空"))
                put("applicable_classes", buildJsonObject {
                    put("type", "array")
                    put("items", buildJsonObject { put("type", "string") })
                    put("description", "调课通知中写明的适用班级列表，如 [\"软件24-3\", \"软件24-4\"]，可选")
                })
                put("note", strProp("调课备注，可选"))
            },
            required = listOf("course_name")
        ))
        add(fnTool(
            name = "propose_delete_or_restore_course",
            description = "在对话中生成「删除自定义课 / 取消某周排课（停课）/ 还原已调课或已停课」确认卡片。调用前必须先用 query_timetable 查出目标课程。",
            properties = buildJsonObject {
                put("action", strProp("操作类型：delete_custom（删除手动添加的课）| cancel_scheduled（取消某周某次教务排课/停课）| restore_reschedule（还原已调课）| restore_cancelled（恢复已取消的课）"))
                put("course_name", strProp("课程名称"))
                put("target_id", strProp("目标记录 ID（customCourseId / cellId / rescheduleId / cancelledId）"))
                put("date", strProp("目标日期 YYYY-MM-DD，可选"))
                put("week", intProp("目标教学周 1..26"))
                put("day", intProp("目标星期 1..7，可选"))
                put("combine_section", intProp("目标第几大节 1..6，可选"))
                put("reason", strProp("删除/停课原因备注，可选"))
            },
            required = listOf("action", "course_name")
        ))
    }

    /** 执行单个工具调用，返回回填给模型的 JSON 以及可选的内联确认卡片。 */
    fun invoke(
        toolName: String,
        args: JsonObject,
        snapshot: AcademicAssistantSnapshot
    ): ToolExecutionResult = when (toolName) {
        "query_overview" -> handleOverview(args, snapshot)
        "query_timetable" -> handleTimetable(args, snapshot)
        "query_scores_and_gpa" -> handleScores(args, snapshot)
        "query_exams" -> handleExams(args, snapshot)
        "query_curriculum_and_credits" -> handleCurriculum(args, snapshot)
        "query_my_courses" -> handleMyCourses(args, snapshot)
        "query_profile" -> handleProfile(snapshot)
        "query_notices" -> handleNotices(args, snapshot)
        "propose_add_course" -> handleProposeAddCourse(args, snapshot)
        "propose_move_course" -> handleProposeMoveCourse(args, snapshot)
        "propose_delete_or_restore_course" -> handleProposeDeleteOrRestore(args, snapshot)
        else -> ToolExecutionResult(
            jsonOutput = errorJson("未知工具：$toolName"),
            displaySummary = "未知工具",
            isError = true
        )
    }

    // ==================== 只读查询工具 ====================

    private fun handleOverview(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val examWindow = (args.intArg("exam_days") ?: 14).coerceIn(1, 365)
        val today = snap.campusNow.toLocalDate()
        val tomorrow = today.plusDays(1)
        val todayWeekDay = dateToWeekDay(today, snap)
        val tomorrowWeekDay = dateToWeekDay(tomorrow, snap)

        fun coursesOn(day: Pair<Int, Int>?): List<TimetableCell> =
            day?.let { (week, weekday) ->
                effectiveActiveCells(snap, week).filter { it.day == weekday }
                    .sortedWith(compareBy<TimetableCell> { TimetableOverrides.effectiveTimeRangeOf(it)?.first ?: java.time.LocalTime.MAX }
                        .thenBy { it.sectionIndex })
            }.orEmpty()
        fun timetableState(day: Pair<Int, Int>?): String = when {
            snap.timetable == null -> "cache_missing"
            day == null -> "outside_teaching_days"
            else -> "known"
        }
        val todayCourses = coursesOn(todayWeekDay)
        val tomorrowCourses = coursesOn(tomorrowWeekDay)

        val stats = snap.scores?.takeIf { it.isNotEmpty() }?.let { GpaCalculator.buildStats(it) }
        val upcomingExams = orderedExams(snap.exams.orEmpty(), snap.campusNow).filter { exam ->
            examStatus(exam, snap.campusNow).isUnfinished &&
                parseExamDate(exam.time)?.let { ChronoUnit.DAYS.between(today, it) in 0..examWindow } == true
        }.take(10)

        val out = buildJsonObject {
            put("ok", true)
            put("today", today.format(isoDate))
            put("weekday", AiAssistantPrompt.weekdayCn(today.dayOfWeek))
            put("semester", snap.semesterName)
            put("currentWeek", snap.currentWeek)
            put("maxTeachingWeeks", snap.maxTeachingWeeks)
            put("lastSyncText", snap.lastSyncText)
            if (snap.sendMaskedProfile && snap.profile != null) {
                put("studentClass", snap.profile.className)
                put("major", snap.profile.major)
            }
            if (stats != null) {
                put("stats", buildStatsJson(stats))
            } else {
                put("statsNote", "本地暂无成绩缓存")
            }
            put("todayTimetableState", timetableState(todayWeekDay))
            put("todayCourses", buildJsonArray { todayCourses.forEach { add(cellToJson(it, dateOverride = today)) } })
            put("tomorrowDate", tomorrow.format(isoDate))
            put("tomorrowWeekday", AiAssistantPrompt.weekdayCn(tomorrow.dayOfWeek))
            put("tomorrowTimetableState", timetableState(tomorrowWeekDay))
            put("tomorrowCourses", buildJsonArray { tomorrowCourses.forEach { add(cellToJson(it, dateOverride = tomorrow)) } })
            put("upcomingExams", buildJsonArray { upcomingExams.forEach { add(examToJson(it, snap.campusNow)) } })
            put("unknownExamDateCount", snap.exams.orEmpty().count {
                AcademicParsers.parseExamDateTime(it.time) == null
            } + snap.unknownScopedExamDateCount)
            put("unknownExamTimeCount", snap.exams.orEmpty().count {
                examStatus(it, snap.campusNow) != AiExamStatus.Ended &&
                    confirmedExamRange(AcademicParsers.parseExamDateTime(it.time)) == null
            } + snap.unknownScopedExamDateCount)
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = (if (timetableState(todayWeekDay) == "known") "今日 ${todayCourses.size} 节课"
                else if (snap.timetable == null) "暂无课表缓存" else "今日不在当前教学周") + " · 近期 ${upcomingExams.size} 场考试"
        )
    }

    private fun handleTimetable(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val rawTable = snap.timetable
            ?: return ToolExecutionResult(
                jsonOutput = errorJson("本地尚无课表缓存，请先在课表页下拉同步"),
                displaySummary = "暂无课表缓存",
                isError = true
            )

        val keyword = args.strArg("course_keyword").orEmpty().trim()
        fun invalid(message: String) = ToolExecutionResult(errorJson(message), "无法确定查询日期或教学周", isError = true)
        val requestedDate = args.strArg("date")
        val dateArg = if ("date" in args) {
            parseExplicitQueryDate(requestedDate) ?: return invalid("请输入完整有效的查询日期（YYYY-MM-DD）")
        } else null
        val weekFromDate = dateArg?.let { dateToWeekDay(it, snap) }
        if (dateArg != null && weekFromDate == null) {
            return invalid(if (snap.firstMonday == null && snap.semesterScope == null) "本地尚未确定当前学期的起始日期，请同步或校准教学周"
                else "$dateArg 不在当前缓存学期的教学日内，请核对学期或日期")
        }
        val explicitWeek = args.intArg("week")
        val explicitDay = args.intArg("day")
        if ("week" in args && (explicitWeek == null || explicitWeek !in 1..snap.maxTeachingWeeks)) {
            return invalid("教学周必须在 1..${snap.maxTeachingWeeks} 范围内")
        }
        if ("day" in args && (explicitDay == null || explicitDay !in 1..7)) {
            return invalid("星期必须在 1..7 范围内")
        }
        if (weekFromDate != null && (explicitWeek != null && explicitWeek != weekFromDate.first ||
                explicitDay != null && explicitDay != weekFromDate.second)) {
            return invalid("查询日期与所给教学周或星期不一致，请核对后重试")
        }
        val filterDay = weekFromDate?.second ?: explicitDay
        val semesterSearch = keyword.isNotBlank() && explicitWeek == null && explicitDay == null && dateArg == null
        if (!semesterSearch && dateArg == null && explicitWeek == null && snap.semesterScope != null &&
            dateToWeekDay(snap.campusNow.toLocalDate(), snap) == null) {
            return invalid("今天不在当前缓存学期的教学日内，请指定要查询的教学周或日期")
        }
        val targetWeek = weekFromDate?.first ?: explicitWeek ?: snap.currentWeek
        if (targetWeek !in 1..snap.maxTeachingWeeks) return invalid("本地尚未确定有效的当前教学周")
        if (filterDay != null && snap.semesterScope != null) {
            val requested = snap.semesterScope.startDate.plusWeeks((targetWeek - 1).toLong()).plusDays((filterDay - 1).toLong())
            if (dateToWeekDay(requested, snap) != (targetWeek to filterDay)) {
                return invalid("$requested 不在当前缓存学期的教学日内，请核对学期或日期")
            }
        }
        val scopedOverrides = TimetableOverrides.scopeToSemester(snap.overrides, snap.semesterScope?.semesterId)

        if (semesterSearch) {
            val q = normalizeCourseName(keyword)
            val matchedRaw = rawTable.cells.filter {
                normalizeCourseName(it.courseName).contains(q) ||
                    it.teacher.contains(keyword, ignoreCase = true) ||
                    it.location.contains(keyword, ignoreCase = true)
            }.take(MAX_RECORDS)
            val matchedCustom = scopedOverrides.customCourses.filter {
                normalizeCourseName(it.courseName).contains(q) ||
                    it.teacher.contains(keyword, ignoreCase = true) ||
                    it.location.contains(keyword, ignoreCase = true)
            }.take(20)
            val matchedResched = scopedOverrides.reschedules.filter {
                normalizeCourseName(it.sourceMatch.courseName).contains(q)
            }.take(20)
            val matchedUnarranged = rawTable.unarranged.filter {
                normalizeCourseName(it.courseName).contains(q)
            }.take(15)

            val out = buildJsonObject {
                put("ok", true)
                put("mode", "semester_search")
                put("keyword", keyword)
                put("currentWeek", snap.currentWeek)
                put("scheduledCourses", buildJsonArray { matchedRaw.forEach { add(cellToJson(it)) } })
                put("customCourses", buildJsonArray {
                    matchedCustom.forEach { c ->
                        val cell = TimetableOverrides.customCourseToCell(c, SectionMode.COMBINE)
                        add(cellToJson(cell, weekOverride = c.week))
                    }
                })
                put("reschedules", buildJsonArray { matchedResched.forEach { add(rescheduleToJson(it)) } })
                put("unarranged", buildJsonArray {
                    matchedUnarranged.forEach { u ->
                        add(buildJsonObject {
                            put("courseName", u.courseName)
                            put("teacher", u.teacher)
                            put("weeks", u.weeks)
                            put("location", u.location)
                        })
                    }
                })
            }
            return ToolExecutionResult(
                jsonOutput = out.toString(),
                displaySummary = "找到 ${matchedRaw.size + matchedCustom.size} 条匹配排课"
            )
        }

        val allWeekCells = TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = rawTable.cells,
            week = targetWeek,
            sectionMode = SectionMode.COMBINE,
            overrides = snap.overrides,
            semesterScope = snap.semesterScope
        )
        val active = allWeekCells.filter {
            !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, targetWeek) &&
                (snap.semesterScope == null || weekDayToDate(targetWeek, it.day, snap)?.let { date -> dateToWeekDay(date, snap) == (targetWeek to it.day) } == true)
        }
            .let { list -> if (filterDay != null) list.filter { it.day == filterDay } else list }
            .let { list ->
                if (keyword.isBlank()) list
                else {
                    val q = normalizeCourseName(keyword)
                    list.filter {
                        normalizeCourseName(it.courseName).contains(q) ||
                            it.teacher.contains(keyword, ignoreCase = true) ||
                            it.location.contains(keyword, ignoreCase = true)
                    }
                }
            }
            .sortedWith(compareBy<TimetableCell> { it.day }.thenBy { TimetableOverrides.effectiveTimeRangeOf(it)?.first ?: java.time.LocalTime.MAX }.thenBy { it.sectionIndex })

        val weekCancelled = scopedOverrides.cancelledCourses.filter {
            it.week == targetWeek && (filterDay == null || it.sourceMatch.originDay == filterDay)
        }
        val weekReschedules = scopedOverrides.reschedules.filter {
            (it.week == targetWeek && (filterDay == null || it.sourceMatch.originDay == filterDay)) ||
                (TimetableOverrides.effectiveTargetWeek(it) == targetWeek && (filterDay == null || it.targetDay == filterDay))
        }
        val weekDateRange = (snap.semesterScope?.startDate ?: snap.firstMonday)?.plusWeeks((targetWeek - 1).toLong())?.let { mon ->
            val end = snap.semesterScope?.teachingEndDate?.let { minOf(it, mon.plusDays(6)) } ?: mon.plusDays(6)
            mon.format(isoDate) + " ~ " + end.format(isoDate)
        }.orEmpty()

        val out = buildJsonObject {
            put("ok", true)
            put("week", targetWeek)
            if (snap.firstMonday == null && snap.semesterScope == null) put("dateMappingStatus", "unverified")
            if (weekDateRange.isNotBlank()) put("weekDateRange", weekDateRange)
            if (filterDay != null) put("day", filterDay)
            if (dateArg != null) put("date", dateArg.format(isoDate))
            put("courses", buildJsonArray { active.forEach {
                add(cellToJson(it, weekOverride = targetWeek, dateOverride = weekDayToDate(targetWeek, it.day, snap)))
            } })
            put("reschedulesInWeek", buildJsonArray { weekReschedules.forEach { add(rescheduleToJson(it)) } })
            put("cancelledInWeek", buildJsonArray {
                weekCancelled.forEach { c ->
                    add(buildJsonObject {
                        put("cancelledId", c.id)
                        put("week", c.week)
                        put("courseName", c.sourceMatch.courseName)
                        put("day", c.sourceMatch.originDay)
                        put("combineSection", c.sourceMatch.originCombineSection)
                        put("reason", c.reason)
                    })
                }
            })
            put("lastSyncText", snap.lastSyncText)
        }
        val label = if (filterDay != null) "第${targetWeek}周${AiAssistantPrompt.weekdayCn(filterDay)} ${active.size} 节课"
        else "第${targetWeek}周 ${active.size} 节课"
        return ToolExecutionResult(jsonOutput = out.toString(), displaySummary = label)
    }

    private fun handleScores(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val scores = snap.scores
            ?: return ToolExecutionResult(
                jsonOutput = errorJson("本地尚无成绩缓存，请先在学业/成绩页刷新同步"),
                displaySummary = "暂无成绩缓存",
                isError = true
            )
        val stats = GpaCalculator.buildStats(scores)
        val deduped = GpaCalculator.dedupeScores(scores)
        val keyword = args.strArg("course_keyword").orEmpty().trim()
        val semester = args.strArg("semester").orEmpty().trim()
        val prop = args.strArg("property").orEmpty().trim()
        val failedOnly = args.boolArg("failed_only") == true
        val max = (args.intArg("limit") ?: MAX_RECORDS).coerceIn(1, 200)

        var filtered = deduped
        if (keyword.isNotBlank()) {
            filtered = filtered.filter { it.item.courseName.contains(keyword, ignoreCase = true) }
        }
        if (semester.isNotBlank()) {
            val sNorm = semester.replace(" ", "")
            filtered = filtered.filter {
                GpaCalculator.semesterLabel(it.item.year, it.item.term).replace(" ", "").contains(sNorm, ignoreCase = true)
            }
        }
        if (prop.isNotBlank()) {
            filtered = filtered.filter { it.item.property.contains(prop, ignoreCase = true) }
        }
        if (failedOnly) {
            filtered = filtered.filter { !it.item.passed && !it.item.pending }
        }

        // 各学期 GPA 概览
        val byTerm = scores.groupBy { GpaCalculator.semesterLabel(it.year, it.term) }
            .entries
            .sortedBy { entry ->
                val first = entry.value.firstOrNull()
                GpaCalculator.semesterSortKey(first?.year, first?.term)
            }

        val shown = filtered.take(max)
        val out = buildJsonObject {
            put("ok", true)
            put("lastSyncText", snap.lastSyncText)
            put("stats", buildStatsJson(stats))
            put("semesterBreakdown", buildJsonArray {
                byTerm.forEach { (label, items) ->
                    val termStats = GpaCalculator.buildStats(items)
                    add(buildJsonObject {
                        put("semester", label)
                        put("requiredGpa", termStats.gpa)
                        put("weightedAvg", termStats.weightedAvg)
                        put("courseCount", items.size)
                    })
                }
            })
            put("totalMatched", filtered.size)
            put("truncated", filtered.size > shown.size)
            put("courses", buildJsonArray {
                shown.forEach { d ->
                    add(buildJsonObject {
                        put("name", d.item.courseName)
                        put("score", d.item.score)
                        put("gradePoint", d.gradePoint)
                        put("credit", d.item.credit)
                        put("property", d.item.property)
                        put("passed", d.item.passed)
                        put("pending", d.item.pending)
                        put("retake", d.isRetake)
                        put("semester", GpaCalculator.semesterLabel(d.item.year, d.item.term))
                    })
                }
            })
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "GPA ${stats.gpa} · 命中 ${filtered.size} 门成绩"
        )
    }

    private fun handleExams(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val exams = snap.exams
            ?: return ToolExecutionResult(
                jsonOutput = errorJson("本地尚无考试缓存，请先在学业页刷新同步"),
                displaySummary = "暂无考试缓存",
                isError = true
            )
        val keyword = args.strArg("course_keyword").orEmpty().trim()
        val date = if ("date" in args) {
            parseExplicitQueryDate(args.strArg("date")) ?: return ToolExecutionResult(
                errorJson("请输入完整有效的考试查询日期（YYYY-MM-DD）"), "考试日期无效", isError = true)
        } else null
        val upcomingOnly = args.boolArg("upcoming_only") ?: (keyword.isBlank() && date == null)
        val nextOnly = args.boolArg("next_only") == true
        var list = orderedExams(exams, snap.campusNow)
        if (keyword.isNotBlank()) list = list.filter { it.courseName.contains(keyword, ignoreCase = true) }
        val hiddenUnknown = if (keyword.isBlank()) snap.unknownScopedExamDateCount else 0
        val unknownDateCount = list.count { AcademicParsers.parseExamDateTime(it.time) == null } + hiddenUnknown
        if (date != null) list = list.filter { AcademicParsers.parseExamDateTime(it.time)?.date == date }
        val unknownTimeCount = list.count { examStatus(it, snap.campusNow) != AiExamStatus.Ended &&
            confirmedExamRange(AcademicParsers.parseExamDateTime(it.time)) == null } + if (date == null) hiddenUnknown else 0
        if (nextOnly) {
            list = list.filter { examStatus(it, snap.campusNow) == AiExamStatus.Upcoming &&
                confirmedExamRange(AcademicParsers.parseExamDateTime(it.time)) != null }.take(1)
        } else if (upcomingOnly) {
            list = list.filter { examStatus(it, snap.campusNow).isUnfinished }
        }
        val shown = list.take(MAX_RECORDS)
        val out = buildJsonObject {
            put("ok", true)
            put("campusNow", snap.campusNow.toString())
            put("timezone", "Asia/Shanghai")
            put("lastSyncText", snap.lastSyncText)
            put("total", list.size)
            put("unknownTimeCount", unknownTimeCount)
            put("unknownDateCount", unknownDateCount)
            if (date != null) put("date", date.format(isoDate))
            put("exams", buildJsonArray { shown.forEach { add(examToJson(it, snap.campusNow)) } })
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "共 ${list.size} 场考试"
        )
    }

    private fun handleCurriculum(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val plan = snap.curriculum
        val scores = snap.scores.orEmpty()
        if (plan == null && scores.isEmpty()) {
            return ToolExecutionResult(
                jsonOutput = errorJson("本地暂无培养方案与成绩缓存，请先在学业页同步"),
                displaySummary = "暂无培养方案缓存",
                isError = true
            )
        }
        val progress = GpaCalculator.computeCreditsProgress(
            scores = scores,
            groups = plan?.groups.orEmpty(),
            planTotalCredits = plan?.totalRequiredCredits
        )
        val keyword = args.strArg("group_keyword").orEmpty().trim()
        val categories = progress.categories.let { list ->
            if (keyword.isBlank()) list else list.filter { it.name.contains(keyword, ignoreCase = true) }
        }
        val out = buildJsonObject {
            put("ok", true)
            put("lastSyncText", snap.lastSyncText)
            put("earnedTotal", progress.earnedTotal)
            put("requiredTotal", progress.requiredTotal)
            put("completionPercent", progress.completionPercent)
            put("categories", buildJsonArray {
                categories.forEach { cat ->
                    add(buildJsonObject {
                        put("name", cat.name)
                        put("property", cat.property)
                        put("earned", cat.earned)
                        put("required", cat.required)
                        put("remaining", (cat.required - cat.earned).coerceAtLeast(0.0))
                    })
                }
            })
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "已修 ${progress.earnedTotal}/${progress.requiredTotal} 学分（${progress.completionPercent}%）"
        )
    }

    private fun handleMyCourses(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val assessmentOnly = args.boolArg("assessment_only") == true
        val currentOnly = assessmentOnly || (args.boolArg("current_only") ?: true)
        val keyword = args.strArg("keyword").orEmpty().trim()
        if (snap.currentCourses == null && currentOnly) {
            return ToolExecutionResult(errorJson("本地暂无在修课程缓存，请先同步课程。"), "暂无在修课程缓存", isError = true)
        }
        val current = snap.currentCourses.orEmpty().let { list ->
            if (keyword.isBlank()) list else list.filter {
                it.courseName.contains(keyword, ignoreCase = true) || it.teacher.contains(keyword, ignoreCase = true)
            }
        }
        val shownCurrent = current.take(MAX_RECORDS)
        val out = buildJsonObject {
            put("ok", true)
            put("lastSyncText", snap.lastSyncText)
            put("currentCoursesCount", current.size)
            put("currentCourses", buildJsonArray {
                shownCurrent.forEach { c ->
                    add(buildJsonObject {
                        put("courseName", c.courseName)
                        put("examWay", c.examWay)
                        put("examType", c.examType)
                        if (assessmentOnly) put("courseSeq", c.courseSeq)
                        if (!assessmentOnly) {
                            put("teacher", c.teacher)
                            put("credit", c.credit)
                            put("property", c.property)
                            put("timeAndPlace", c.timeAndPlace)
                        }
                    })
                }
            })
            if (!currentOnly) {
                val past = GpaCalculator.dedupeScores(snap.scores.orEmpty()).let { list ->
                    if (keyword.isBlank()) list else list.filter { it.item.courseName.contains(keyword, ignoreCase = true) }
                }.take(MAX_RECORDS)
                put("pastCourses", buildJsonArray {
                    past.forEach { d ->
                        add(buildJsonObject {
                            put("courseName", d.item.courseName)
                            put("credit", d.item.credit)
                            put("property", d.item.property)
                            put("score", d.item.score)
                            put("semester", GpaCalculator.semesterLabel(d.item.year, d.item.term))
                        })
                    }
                })
            }
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "本学期 ${current.size} 门课"
        )
    }

    private fun handleProfile(snap: AcademicAssistantSnapshot): ToolExecutionResult {
        if (!snap.sendMaskedProfile) {
            return ToolExecutionResult(
                jsonOutput = errorJson("用户已在设置中关闭发送学籍信息"),
                displaySummary = "学籍查询已关闭",
                isError = true
            )
        }
        val p = snap.profile
            ?: return ToolExecutionResult(
                jsonOutput = errorJson("本地尚无个人学籍缓存，请先在「我的 → 个人信息」查看并同步"),
                displaySummary = "暂无学籍缓存",
                isError = true
            )
        val out = buildJsonObject {
            put("ok", true)
            put("realName", p.realName)
            put("studentNumber", maskStudentNumber(p.studentNumber))
            put("college", p.college)
            put("major", p.major)
            put("direction", p.direction)
            put("grade", p.grade)
            put("className", p.className)
            put("status", p.status)
            put("idCard", maskGeneral(p.idCard, keepHead = 3, keepTail = 2))
            put("phone", maskGeneral(p.phone, keepHead = 3, keepTail = 2))
            put("email", maskEmail(p.email))
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "${p.major.ifBlank { p.college }} · ${p.className}".trim(' ', '·')
        )
    }

    private fun handleNotices(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val keyword = args.strArg("keyword").orEmpty().trim()
        val limit = (args.intArg("limit") ?: 15).coerceIn(1, 30)
        val filtered = snap.notices.let { list ->
            if (keyword.isBlank()) list else list.filter {
                it.title.contains(keyword, ignoreCase = true) || it.content.contains(keyword, ignoreCase = true)
            }
        }
        val shown = filtered.take(limit)
        val out = buildJsonObject {
            put("ok", true)
            put("total", filtered.size)
            put("notices", buildJsonArray {
                shown.forEach { n ->
                    add(buildJsonObject {
                        put("title", n.title)
                        put("content", n.content.take(400))
                    })
                }
            })
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "共 ${filtered.size} 条公告"
        )
    }

    // ==================== 写操作确认卡片生成工具 ====================

    private fun handleProposeAddCourse(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val courseName = args.strArg("course_name").orEmpty().trim()
        if (courseName.isBlank()) {
            return ToolExecutionResult(errorJson("缺少课程名称 course_name"), "缺少课程名", isError = true)
        }

        val dateArg = args.strArg("date")?.let { parseFlexibleDate(it, snap.today) }
        val fromDate = dateArg?.let { dateToWeekDay(it, snap) }
        if (args.strArg("date") != null && dateArg == null) {
            return ToolExecutionResult(
                errorJson("日期格式无法解析：${args.strArg("date")}，请换算为 YYYY-MM-DD 后重试"),
                "日期格式异常",
                isError = true
            )
        }
        if (dateArg != null && fromDate == null) {
            return ToolExecutionResult(
                errorJson("日期 ${dateArg.format(isoDate)} 超出当前学期 1..${snap.maxTeachingWeeks} 周范围，请确认日期或学期校历"),
                "日期超出学期范围",
                isError = true
            )
        }

        val multiWeeks = args["weeks"]?.let { el ->
            runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.intOrNull }.filter { it in 1..snap.maxTeachingWeeks }.distinct().sorted() }.getOrNull()
        }.orEmpty()

        val weeks = when {
            multiWeeks.isNotEmpty() -> multiWeeks
            fromDate != null -> listOf(fromDate.first)
            args.intArg("week") != null -> listOf(args.intArg("week")!!.coerceIn(1, snap.maxTeachingWeeks))
            else -> listOf(snap.currentWeek)
        }
        val day = fromDate?.second ?: args.intArg("day")?.coerceIn(1, 7)
            ?: return ToolExecutionResult(
                errorJson("请提供具体日期 date（YYYY-MM-DD）或星期 day（1..7）"),
                "缺少日期或星期",
                isError = true
            )

        val slotResolved = resolveAddTimeSlot(
            combineSection = args.intArg("combine_section"),
            baseSection = args.intArg("base_section"),
            baseSpan = args.intArg("base_span"),
            startTimeRaw = args.strArg("start_time"),
            endTimeRaw = args.strArg("end_time")
        ) ?: return ToolExecutionResult(
            errorJson("请提供上课节次（combine_section 1..6 或 base_section 1..12）或开始时间 start_time（HH:mm）"),
            "缺少上课时间",
            isError = true
        )

        val location = args.strArg("location").orEmpty().trim()
        val teacher = args.strArg("teacher").orEmpty().trim()
        val category = if (args.strArg("category")?.lowercase() == "lab") "lab" else "custom"
        val note = args.strArg("note").orEmpty().trim()

        // 检查目标时段是否有冲突或重复自定义课
        val conflictLines = mutableListOf<String>()
        var duplicateWarning = ""
        for (w in weeks) {
            val active = effectiveActiveCells(snap, w).filter { it.day == day }
            val sameSlot = active.filter { cellOverlapsSlot(it, slotResolved) }
            if (sameSlot.isNotEmpty()) {
                val names = sameSlot.joinToString("、") { it.courseName }
                conflictLines.add("第${w}周该时段已有：$names")
            }
            val dup = snap.overrides.customCourses.any { existing ->
                existing.week == w && existing.day == day &&
                    normalizeCourseName(existing.courseName) == normalizeCourseName(courseName) &&
                    existing.timeMode == slotResolved.timeMode &&
                    existing.slotType == slotResolved.slotType &&
                    existing.slotPeriod == slotResolved.slotPeriod
            }
            if (dup && duplicateWarning.isBlank()) {
                duplicateWarning = "第${w}周同一时段已存在同名的手动课程"
            }
        }

        val weekSummary = if (weeks.size == 1) {
            val d = weekDayToDate(weeks.first(), day, snap)
            val datePart = d?.let { "（${it.format(isoDate)}）" }.orEmpty()
            "第 ${weeks.first()} 周 ${AiAssistantPrompt.weekdayCn(day)}$datePart"
        } else {
            "第 ${weeks.joinToString("、")} 周 ${AiAssistantPrompt.weekdayCn(day)}（共 ${weeks.size} 周）"
        }

        val proposal = TimetableActionProposal.AddCourse(
            courseName = courseName,
            weeks = weeks,
            day = day,
            dateSummary = weekSummary,
            timeMode = slotResolved.timeMode,
            slotType = slotResolved.slotType,
            slotPeriod = slotResolved.slotPeriod,
            slotSpan = slotResolved.slotSpan,
            startTime = slotResolved.startTime,
            endTime = slotResolved.endTime,
            timeLabel = slotResolved.label,
            location = location,
            teacher = teacher,
            category = category,
            note = note,
            conflictWarning = conflictLines.take(2).joinToString("；"),
            duplicateWarning = duplicateWarning
        )

        val out = buildJsonObject {
            put("ok", true)
            put("proposalCreated", true)
            put("proposalId", proposal.id)
            put("summary", "$courseName · $weekSummary · ${slotResolved.label}${if (location.isNotBlank()) " · $location" else ""}")
            if (proposal.conflictWarning.isNotBlank()) put("conflictWarning", proposal.conflictWarning)
            if (proposal.duplicateWarning.isNotBlank()) put("duplicateWarning", proposal.duplicateWarning)
            put("note", "已生成确认卡片，等待用户在卡片上点击「确认保存」")
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "已生成加课卡片：$courseName",
            proposal = proposal
        )
    }

    private fun handleProposeMoveCourse(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val rawTable = snap.timetable
            ?: return ToolExecutionResult(errorJson("本地尚无课表缓存，请先在课表页同步"), "暂无课表缓存", isError = true)

        val courseName = args.strArg("course_name").orEmpty().trim()
        val sourceCellId = args.strArg("source_cell_id").orEmpty().trim()
        val sourceDate = args.strArg("source_date")?.let { parseFlexibleDate(it, snap.today) }
        val sourceWeekDay = sourceDate?.let { dateToWeekDay(it, snap) }
        val sourceWeek = args.intArg("source_week")?.coerceIn(1, snap.maxTeachingWeeks)
            ?: sourceWeekDay?.first
            ?: snap.currentWeek
        val sourceDay = args.intArg("source_day")?.coerceIn(1, 7) ?: sourceWeekDay?.second
        val sourceCombine = args.intArg("source_combine_section")?.coerceIn(1, CombineSlots.size)

        val targetDate = args.strArg("target_date")?.let { parseFlexibleDate(it, snap.today) }
        val targetWeekDay = targetDate?.let { dateToWeekDay(it, snap) }
        if (args.strArg("target_date") != null && targetDate == null) {
            return ToolExecutionResult(errorJson("目标日期格式无法解析，请使用 YYYY-MM-DD"), "目标日期无效", isError = true)
        }
        if (targetDate != null && targetWeekDay == null) {
            return ToolExecutionResult(errorJson("目标日期超出当前学期范围"), "日期超出学期", isError = true)
        }

        // 查找原课程候选
        val activeRawInWeek = rawTable.cells.filter { AcademicParsers.isCourseActiveInWeek(it.weeks, sourceWeek) }
        val matched = findSourceCandidates(
            cells = activeRawInWeek,
            sourceCellId = sourceCellId,
            courseName = courseName,
            day = sourceDay,
            combineSection = sourceCombine
        )
        if (matched.isEmpty()) {
            return ToolExecutionResult(
                jsonOutput = errorJson("第 $sourceWeek 周课表中未找到「$courseName」对应的原排课，请先调用 query_timetable 核对周次、星期与完整课程名"),
                displaySummary = "未找到原课程",
                isError = true
            )
        }

        val chosen = if (matched.size == 1) matched.first() else null
        val refCell = chosen ?: matched.first()

        val targetWeek = args.intArg("target_week")?.coerceIn(1, snap.maxTeachingWeeks)
            ?: targetWeekDay?.first
            ?: sourceWeek
        val targetDay = args.intArg("target_day")?.coerceIn(1, 7)
            ?: targetWeekDay?.second
            ?: refCell.day

        val targetBaseArg = args.intArg("target_base_section")?.coerceIn(1, BaseSlots.size)
        val targetCombineArg = args.intArg("target_combine_section")?.coerceIn(1, CombineSlots.size)
            ?: args.strArg("target_start_time")?.let { inferCombineSectionFromStartTime(it) }

        val targetMode = if (targetBaseArg != null && targetCombineArg == null) "base" else "combine"
        val targetCombine = if (targetMode == "base") ((targetBaseArg!! + 1) / 2) else (targetCombineArg ?: refCell.sectionIndex)
        val targetBase = if (targetMode == "base") targetBaseArg!! else ((targetCombine - 1) * 2 + 1)

        val newLocation = args.strArg("location").orEmpty().trim().ifBlank { refCell.location }
        val newTeacher = args.strArg("teacher").orEmpty().trim().ifBlank { refCell.teacher }
        val note = args.strArg("note").orEmpty().trim()
        val applicableClasses = args["applicable_classes"]?.let { el ->
            runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }.filter { it.isNotEmpty() } }.getOrNull()
        }.orEmpty()

        val studentClass = snap.profile?.className.orEmpty().trim()
        val classNotice = buildClassNotice(applicableClasses, studentClass)

        val isRoomOnly = chosen != null &&
            targetWeek == sourceWeek &&
            targetDay == chosen.day &&
            targetMode == "combine" &&
            targetCombine == chosen.sectionIndex

        // 目标时段冲突检查
        val targetActive = effectiveActiveCells(snap, targetWeek).filter { cell ->
            cell.day == targetDay &&
                cell.sectionIndex == targetCombine &&
                (chosen == null || cell.id != chosen.id)
        }
        val conflictWarning = if (targetActive.isNotEmpty()) {
            "第${targetWeek}周目标时段已有：${targetActive.joinToString("、") { it.courseName }}"
        } else ""

        val srcDateText = weekDayToDate(sourceWeek, refCell.day, snap)?.let { "（${it.format(isoDate)}）" }.orEmpty()
        val dstDateText = weekDayToDate(targetWeek, targetDay, snap)?.let { "（${it.format(isoDate)}）" }.orEmpty()
        val srcSlotText = CombineSlots.getOrNull(refCell.sectionIndex - 1)?.let { "第 ${refCell.sectionIndex} 大节 ${slotRangeText(it)}" }
            ?: "第 ${refCell.sectionIndex} 大节"
        val dstSlotText = if (targetMode == "base") {
            BaseSlots.getOrNull(targetBase - 1)?.let { "第 $targetBase 小节 ${slotRangeText(it)}" } ?: "第 $targetBase 小节"
        } else {
            CombineSlots.getOrNull(targetCombine - 1)?.let { "第 $targetCombine 大节 ${slotRangeText(it)}" } ?: "第 $targetCombine 大节"
        }

        val proposal = TimetableActionProposal.MoveCourse(
            courseName = refCell.courseName,
            sourceWeek = sourceWeek,
            sourceCell = chosen,
            candidates = if (chosen == null) matched else emptyList(),
            sourceSummary = "第 $sourceWeek 周 ${AiAssistantPrompt.weekdayCn(refCell.day)}$srcDateText · $srcSlotText · ${refCell.location.ifBlank { "待定教室" }}",
            targetWeek = targetWeek,
            targetDay = targetDay,
            targetSectionMode = targetMode,
            targetCombineSection = targetCombine,
            targetBaseSection = targetBase,
            targetSummary = "第 $targetWeek 周 ${AiAssistantPrompt.weekdayCn(targetDay)}$dstDateText · $dstSlotText · ${newLocation.ifBlank { "待定教室" }}",
            location = newLocation,
            teacher = newTeacher,
            note = note,
            isRoomOnlyChange = isRoomOnly,
            applicableClasses = applicableClasses,
            classNotice = classNotice,
            conflictWarning = conflictWarning
        )

        val out = buildJsonObject {
            put("ok", true)
            put("proposalCreated", true)
            put("proposalId", proposal.id)
            put("courseName", proposal.courseName)
            put("needsCandidateSelection", chosen == null)
            put("candidateCount", matched.size)
            put("from", proposal.sourceSummary)
            put("to", proposal.targetSummary)
            if (classNotice.isNotBlank()) put("classNotice", classNotice)
            if (conflictWarning.isNotBlank()) put("conflictWarning", conflictWarning)
            put("note", "已生成调课确认卡片，等待用户在卡片上点击「确认调课」")
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "已生成调课卡片：${proposal.courseName}",
            proposal = proposal
        )
    }

    private fun handleProposeDeleteOrRestore(args: JsonObject, snap: AcademicAssistantSnapshot): ToolExecutionResult {
        val actionRaw = args.strArg("action").orEmpty().trim().lowercase()
        val courseName = args.strArg("course_name").orEmpty().trim()
        val targetId = args.strArg("target_id").orEmpty().trim()
        val dateArg = args.strArg("date")?.let { parseFlexibleDate(it, snap.today) }
        val weekDay = dateArg?.let { dateToWeekDay(it, snap) }
        val week = args.intArg("week")?.coerceIn(1, snap.maxTeachingWeeks) ?: weekDay?.first ?: snap.currentWeek
        val day = args.intArg("day")?.coerceIn(1, 7) ?: weekDay?.second
        val combineSec = args.intArg("combine_section")?.coerceIn(1, CombineSlots.size)
        val reason = args.strArg("reason").orEmpty().trim()

        val kind = when (actionRaw) {
            "delete_custom" -> DeleteRestoreKind.DELETE_CUSTOM
            "cancel_scheduled" -> DeleteRestoreKind.CANCEL_SCHEDULED
            "restore_reschedule" -> DeleteRestoreKind.RESTORE_RESCHEDULE
            "restore_cancelled" -> DeleteRestoreKind.RESTORE_CANCELLED
            else -> return ToolExecutionResult(
                errorJson("不支持的 action：$actionRaw，可选 delete_custom / cancel_scheduled / restore_reschedule / restore_cancelled"),
                "无效操作类型",
                isError = true
            )
        }

        val proposal: TimetableActionProposal.DeleteOrRestore = when (kind) {
            DeleteRestoreKind.DELETE_CUSTOM -> {
                val found = snap.overrides.customCourses.firstOrNull { c ->
                    (targetId.isNotBlank() && c.id == targetId) ||
                        (c.week == week &&
                            (day == null || c.day == day) &&
                            normalizeCourseName(c.courseName).contains(normalizeCourseName(courseName)))
                } ?: return ToolExecutionResult(
                    errorJson("未找到匹配的手动添加课程「$courseName」（第 $week 周），如要取消教务原始课表中的某次课请改用 action=cancel_scheduled"),
                    "未找到自定义课程",
                    isError = true
                )
                val sched = TimetableOverrides.resolveCustomCourseSchedule(found)
                TimetableActionProposal.DeleteOrRestore(
                    kind = kind,
                    courseName = found.courseName,
                    week = found.week,
                    day = found.day,
                    timeSummary = "第 ${found.week} 周 ${AiAssistantPrompt.weekdayCn(found.day)} · ${sched.slotNote}",
                    detailSummary = "删除手动新增课程${if (found.location.isNotBlank()) "（${found.location}）" else ""}",
                    targetId = found.id,
                    reason = reason
                )
            }

            DeleteRestoreKind.CANCEL_SCHEDULED -> {
                val rawTable = snap.timetable
                    ?: return ToolExecutionResult(errorJson("本地暂无课表缓存"), "暂无课表缓存", isError = true)
                val activeRaw = rawTable.cells.filter { AcademicParsers.isCourseActiveInWeek(it.weeks, week) }
                val matched = findSourceCandidates(activeRaw, targetId, courseName, day, combineSec)
                val cell = matched.firstOrNull()
                    ?: return ToolExecutionResult(
                        errorJson("第 $week 周课表中未找到「$courseName」，请先调用 query_timetable 确认课程名与周次"),
                        "未找到目标课程",
                        isError = true
                    )
                val slotText = CombineSlots.getOrNull(cell.sectionIndex - 1)?.let { "第 ${cell.sectionIndex} 大节 ${slotRangeText(it)}" }
                    ?: "第 ${cell.sectionIndex} 大节"
                TimetableActionProposal.DeleteOrRestore(
                    kind = kind,
                    courseName = cell.courseName,
                    week = week,
                    day = cell.day,
                    timeSummary = "第 $week 周 ${AiAssistantPrompt.weekdayCn(cell.day)} · $slotText",
                    detailSummary = "仅隐藏第 $week 周这一次排课（教务原始课表保留，随时可恢复）",
                    targetId = cell.id,
                    sourceMatch = TimetableOverrides.buildRescheduleSourceMatch(cell),
                    reason = reason.ifBlank { "停课/取消" }
                )
            }

            DeleteRestoreKind.RESTORE_RESCHEDULE -> {
                val found = snap.overrides.reschedules.firstOrNull { r ->
                    (targetId.isNotBlank() && r.id == targetId) ||
                        ((r.week == week || TimetableOverrides.effectiveTargetWeek(r) == week) &&
                            normalizeCourseName(r.sourceMatch.courseName).contains(normalizeCourseName(courseName)))
                } ?: return ToolExecutionResult(
                    errorJson("未找到「$courseName」对应的调课记录"),
                    "未找到调课记录",
                    isError = true
                )
                TimetableActionProposal.DeleteOrRestore(
                    kind = kind,
                    courseName = found.sourceMatch.courseName,
                    week = found.week,
                    day = found.sourceMatch.originDay,
                    timeSummary = "还原至第 ${found.week} 周 ${AiAssistantPrompt.weekdayCn(found.sourceMatch.originDay)} 第 ${found.sourceMatch.originCombineSection} 大节",
                    detailSummary = "撤销临时调课并恢复教务原排课",
                    targetId = found.id,
                    reason = reason
                )
            }

            DeleteRestoreKind.RESTORE_CANCELLED -> {
                val found = snap.overrides.cancelledCourses.firstOrNull { c ->
                    (targetId.isNotBlank() && c.id == targetId) ||
                        (c.week == week && normalizeCourseName(c.sourceMatch.courseName).contains(normalizeCourseName(courseName)))
                } ?: return ToolExecutionResult(
                    errorJson("未找到「$courseName」在第 $week 周的停课/取消记录"),
                    "未找到停课记录",
                    isError = true
                )
                TimetableActionProposal.DeleteOrRestore(
                    kind = kind,
                    courseName = found.sourceMatch.courseName,
                    week = found.week,
                    day = found.sourceMatch.originDay,
                    timeSummary = "恢复第 ${found.week} 周 ${AiAssistantPrompt.weekdayCn(found.sourceMatch.originDay)} 第 ${found.sourceMatch.originCombineSection} 大节",
                    detailSummary = "恢复此前取消的排课",
                    targetId = found.id,
                    reason = reason
                )
            }
        }

        val out = buildJsonObject {
            put("ok", true)
            put("proposalCreated", true)
            put("proposalId", proposal.id)
            put("summary", "${proposal.courseName} · ${proposal.timeSummary}")
            put("note", "已生成操作确认卡片，等待用户在卡片上点击确认")
        }
        return ToolExecutionResult(
            jsonOutput = out.toString(),
            displaySummary = "已生成确认卡片：${proposal.courseName}",
            proposal = proposal
        )
    }

    // ==================== 纯解析与辅助工具函数 ====================

    internal data class ResolvedAddSlot(
        val timeMode: String,
        val slotType: String,
        val slotPeriod: Int,
        val slotSpan: Int,
        val startTime: String,
        val endTime: String,
        val label: String
    )

    internal fun resolveAddTimeSlot(
        combineSection: Int?,
        baseSection: Int?,
        baseSpan: Int?,
        startTimeRaw: String?,
        endTimeRaw: String?
    ): ResolvedAddSlot? {
        if (combineSection != null && combineSection in 1..CombineSlots.size) {
            return buildCombineResolvedSlot(combineSection)
        }
        if (baseSection != null && baseSection in 1..BaseSlots.size) {
            val span = (baseSpan ?: 2).coerceIn(1, 4)
            // 奇数小节起 + 连上 2 节（1-2, 3-4, 5-6, 7-8, 9-10, 11-12）严格等价于一个标准大节，自动归并为大节
            if (span == 2 && baseSection % 2 == 1) {
                return buildCombineResolvedSlot((baseSection + 1) / 2)
            }
            return buildBaseResolvedSlot(baseSection, span)
        }

        val startClean = normalizeHhmm(startTimeRaw) ?: return null
        val endClean = normalizeHhmm(endTimeRaw)
        val startMin = TimetableOverrides.parseTimeToMinutes(startClean) ?: return null
        val endMin = endClean?.let { TimetableOverrides.parseTimeToMinutes(it) }?.takeIf { it > startMin }

        if (endMin == null) {
            // 未给出结束时间：先按 ±10 分钟匹配标准大节起始（如 08:00/08:10 → 第1大节，13:30 → 第3大节）
            val matchedCombine = CombineSlots.minByOrNull { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: Int.MAX_VALUE
                kotlin.math.abs(startMin - s)
            }?.takeIf { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: return@takeIf false
                kotlin.math.abs(startMin - s) <= 10
            }
            if (matchedCombine != null) {
                return buildCombineResolvedSlot(matchedCombine.period)
            }
            // 若精准落在偶数小节起始（如 09:05 / 14:25），识别为对应单小节
            val matchedEvenBase = BaseSlots.firstOrNull { slot ->
                slot.period % 2 == 0 &&
                    TimetableOverrides.parseTimeToMinutes(slot.start)?.let { kotlin.math.abs(startMin - it) <= 5 } == true
            }
            if (matchedEvenBase != null) {
                return buildBaseResolvedSlot(matchedEvenBase.period, span = 1)
            }
            val endResolved = TimetableOverrides.formatMinutes(startMin + 100)
            val anchor = TimetableOverrides.resolveCustomTimeAnchor(startClean, endResolved)
            return ResolvedAddSlot(
                timeMode = "custom",
                slotType = "combine",
                slotPeriod = anchor.combineSection,
                slotSpan = 1,
                startTime = startClean,
                endTime = endResolved,
                label = "$startClean–$endResolved（约第 ${anchor.combineSection} 大节）"
            )
        }

        val durationMin = endMin - startMin

        // 1) 标准大节识别（75–120 分钟，且起止均落在某标准大节 ±15 分钟容差内，如 13:30-15:10 / 13:30-15:00 / 08:00-09:40）
        if (durationMin in 75..120) {
            val matchedCombine = CombineSlots.minByOrNull { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: Int.MAX_VALUE
                val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: Int.MAX_VALUE
                kotlin.math.abs(startMin - s) + kotlin.math.abs(endMin - e)
            }?.takeIf { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: return@takeIf false
                val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: return@takeIf false
                kotlin.math.abs(startMin - s) <= 15 && kotlin.math.abs(endMin - e) <= 15
            }
            if (matchedCombine != null) {
                return buildCombineResolvedSlot(matchedCombine.period)
            }
        }

        // 2) 单小节识别（35–60 分钟，且起止均落在某标准小节 ±10 分钟容差内，如 13:30-14:15 → 第5小节）
        if (durationMin in 35..60) {
            val matchedBase = BaseSlots.minByOrNull { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: Int.MAX_VALUE
                val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: Int.MAX_VALUE
                kotlin.math.abs(startMin - s) + kotlin.math.abs(endMin - e)
            }?.takeIf { slot ->
                val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: return@takeIf false
                val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: return@takeIf false
                kotlin.math.abs(startMin - s) <= 10 && kotlin.math.abs(endMin - e) <= 10
            }
            if (matchedBase != null) {
                return buildBaseResolvedSlot(matchedBase.period, span = 1)
            }
        }

        // 3) 连续多小节识别（如 13:30-16:15 → 第5-7小节；13:30-17:10 → 第3-4大节/第5-8小节）
        val matchedStartBase = BaseSlots.minByOrNull { slot ->
            kotlin.math.abs(startMin - (TimetableOverrides.parseTimeToMinutes(slot.start) ?: Int.MAX_VALUE))
        }?.takeIf { slot ->
            val s = TimetableOverrides.parseTimeToMinutes(slot.start) ?: return@takeIf false
            kotlin.math.abs(startMin - s) <= 10
        }
        val matchedEndBase = BaseSlots.minByOrNull { slot ->
            kotlin.math.abs(endMin - (TimetableOverrides.parseTimeToMinutes(slot.end) ?: Int.MAX_VALUE))
        }?.takeIf { slot ->
            val e = TimetableOverrides.parseTimeToMinutes(slot.end) ?: return@takeIf false
            kotlin.math.abs(endMin - e) <= 10
        }
        if (matchedStartBase != null && matchedEndBase != null && matchedEndBase.period >= matchedStartBase.period) {
            val span = matchedEndBase.period - matchedStartBase.period + 1
            if (span == 2 && matchedStartBase.period % 2 == 1) {
                return buildCombineResolvedSlot((matchedStartBase.period + 1) / 2)
            }
            if (span in 1..4) {
                return buildBaseResolvedSlot(matchedStartBase.period, span)
            }
        }

        // 4) 其余非常规起止时间保留为自定义时段
        val anchor = TimetableOverrides.resolveCustomTimeAnchor(startClean, endClean)
        return ResolvedAddSlot(
            timeMode = "custom",
            slotType = "combine",
            slotPeriod = anchor.combineSection,
            slotSpan = 1,
            startTime = startClean,
            endTime = endClean,
            label = "$startClean–$endClean（约第 ${anchor.combineSection} 大节）"
        )
    }

    private fun buildCombineResolvedSlot(combineSection: Int): ResolvedAddSlot {
        val period = combineSection.coerceIn(1, CombineSlots.size)
        val slot = CombineSlots[period - 1]
        return ResolvedAddSlot(
            timeMode = "slot",
            slotType = "combine",
            slotPeriod = period,
            slotSpan = 1,
            startTime = slot.start,
            endTime = slot.end,
            label = "第 $period 大节（${slotRangeText(slot)}）"
        )
    }

    private fun buildBaseResolvedSlot(baseSection: Int, span: Int): ResolvedAddSlot {
        val startPeriod = baseSection.coerceIn(1, BaseSlots.size)
        val clampedSpan = span.coerceIn(1, 4)
        val endPeriod = (startPeriod + clampedSpan - 1).coerceAtMost(BaseSlots.size)
        val actualSpan = endPeriod - startPeriod + 1
        val start = BaseSlots[startPeriod - 1].start
        val end = BaseSlots[endPeriod - 1].end
        val label = when {
            actualSpan == 1 -> "第 $startPeriod 小节（$start–$end）"
            actualSpan == 4 && startPeriod % 2 == 1 -> {
                val c1 = (startPeriod + 1) / 2
                val c2 = c1 + 1
                "第 $c1–$c2 大节（第 $startPeriod–$endPeriod 小节，$start–$end）"
            }
            else -> "第 $startPeriod–$endPeriod 小节（$start–$end）"
        }
        return ResolvedAddSlot(
            timeMode = "slot",
            slotType = "base",
            slotPeriod = startPeriod,
            slotSpan = actualSpan,
            startTime = start,
            endTime = end,
            label = label
        )
    }

    /**
     * 智能归并同一轮工具调用中模型拆分生成的相邻小节/自定义时段加课卡片：
     * 例如模型误把「周四下午 5-6 节算法课」拆成第 5 小节 + 第 6 小节两条 `AddCourse` 卡片时，
     * 自动合并并升级为单张「第 3 大节（13:30–15:10）」确认卡片，并去除完全重复项。
     */
    fun coalesceProposals(proposals: List<TimetableActionProposal>): List<TimetableActionProposal> {
        if (proposals.size <= 1) return proposals
        val result = mutableListOf<TimetableActionProposal>()
        for (item in proposals) {
            if (item !is TimetableActionProposal.AddCourse) {
                result.add(item)
                continue
            }
            val mergeIdx = result.indexOfLast { existing ->
                existing is TimetableActionProposal.AddCourse && canCoalesceAddCourses(existing, item)
            }
            if (mergeIdx >= 0) {
                val existing = result[mergeIdx] as TimetableActionProposal.AddCourse
                result[mergeIdx] = mergeTwoAddCourses(existing, item)
            } else {
                result.add(item)
            }
        }
        return result
    }

    private fun canCoalesceAddCourses(
        a: TimetableActionProposal.AddCourse,
        b: TimetableActionProposal.AddCourse
    ): Boolean {
        if (a.status != ProposalStatus.PENDING || b.status != ProposalStatus.PENDING) return false
        if (a.day != b.day || a.weeks != b.weeks) return false
        if (normalizeCourseName(a.courseName) != normalizeCourseName(b.courseName)) return false
        if (a.location.trim() != b.location.trim() || a.teacher.trim() != b.teacher.trim()) return false
        if (a.category != b.category) return false

        // 完全重复项直接归并去重
        if (a.timeMode == b.timeMode &&
            a.slotType == b.slotType &&
            a.slotPeriod == b.slotPeriod &&
            a.slotSpan == b.slotSpan &&
            a.startTime == b.startTime &&
            a.endTime == b.endTime
        ) {
            return true
        }

        // 两条都已是标准整大节且不同大节时，保留各自独立大节（如上午第1大节 + 第2大节）
        val aIsFullCombine = a.timeMode == "slot" && a.slotType == "combine"
        val bIsFullCombine = b.timeMode == "slot" && b.slotType == "combine"
        if (aIsFullCombine && bIsFullCombine) return false

        // 若两者均为小节或自定义时段（或一侧为小节碎片），检查起止时间是否相邻/重叠（课间 <= 25 分钟）且合并后总跨度 <= 4 小节（约 220 分钟）
        val aStart = TimetableOverrides.parseTimeToMinutes(a.startTime) ?: return false
        val aEnd = TimetableOverrides.parseTimeToMinutes(a.endTime) ?: return false
        val bStart = TimetableOverrides.parseTimeToMinutes(b.startTime) ?: return false
        val bEnd = TimetableOverrides.parseTimeToMinutes(b.endTime) ?: return false

        val minStart = minOf(aStart, bStart)
        val maxEnd = maxOf(aEnd, bEnd)
        val gap = maxOf(aStart, bStart) - minOf(aEnd, bEnd)
        return gap <= 25 && (maxEnd - minStart) <= 225
    }

    private fun mergeTwoAddCourses(
        a: TimetableActionProposal.AddCourse,
        b: TimetableActionProposal.AddCourse
    ): TimetableActionProposal.AddCourse {
        val aStart = TimetableOverrides.parseTimeToMinutes(a.startTime) ?: 0
        val aEnd = TimetableOverrides.parseTimeToMinutes(a.endTime) ?: 0
        val bStart = TimetableOverrides.parseTimeToMinutes(b.startTime) ?: 0
        val bEnd = TimetableOverrides.parseTimeToMinutes(b.endTime) ?: 0

        val mergedStart = TimetableOverrides.formatMinutes(minOf(aStart, bStart))
        val mergedEnd = TimetableOverrides.formatMinutes(maxOf(aEnd, bEnd))

        // 若两者都是 slotType="base"，优先按精确小节区间归并（如 5 + 6 → 5..6 → 第3大节）
        val resolved = if (a.timeMode == "slot" && a.slotType == "base" &&
            b.timeMode == "slot" && b.slotType == "base"
        ) {
            val firstBase = minOf(a.slotPeriod, b.slotPeriod)
            val lastBase = maxOf(a.slotPeriod + a.slotSpan - 1, b.slotPeriod + b.slotSpan - 1)
            val span = (lastBase - firstBase + 1).coerceIn(1, 4)
            resolveAddTimeSlot(
                combineSection = null,
                baseSection = firstBase,
                baseSpan = span,
                startTimeRaw = null,
                endTimeRaw = null
            )
        } else {
            resolveAddTimeSlot(
                combineSection = null,
                baseSection = null,
                baseSpan = null,
                startTimeRaw = mergedStart,
                endTimeRaw = mergedEnd
            )
        } ?: return a

        val mergedConflict = listOf(a.conflictWarning, b.conflictWarning)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("；")
        val mergedDup = a.duplicateWarning.ifBlank { b.duplicateWarning }
        val mergedNote = a.note.ifBlank { b.note }

        return a.copy(
            timeMode = resolved.timeMode,
            slotType = resolved.slotType,
            slotPeriod = resolved.slotPeriod,
            slotSpan = resolved.slotSpan,
            startTime = resolved.startTime,
            endTime = resolved.endTime,
            timeLabel = resolved.label,
            note = mergedNote,
            conflictWarning = mergedConflict,
            duplicateWarning = mergedDup
        )
    }

    internal fun inferCombineSectionFromStartTime(raw: String): Int? {
        val clean = normalizeHhmm(raw) ?: return null
        CombineSlots.firstOrNull { it.start == clean }?.let { return it.period }
        val min = TimetableOverrides.parseTimeToMinutes(clean) ?: return null
        return TimetableOverrides.resolveCustomTimeAnchor(clean, TimetableOverrides.formatMinutes(min + 90)).combineSection
    }

    internal fun normalizeHhmm(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return null
        val match = Regex("""(\d{1,2})[:：](\d{2})""").find(s) ?: return null
        val h = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return "%02d:%02d".format(h, m)
    }

    internal fun parseFlexibleDate(raw: String, today: LocalDate): LocalDate? {
        val trimmed = raw.trim()
        runCatching { LocalDate.parse(trimmed) }.getOrNull()?.let { return it }
        val ymd = Regex("""^(\d{4})[./年-](\d{1,2})[./月-](\d{1,2})日?$""").matchEntire(trimmed)
        if (ymd != null) {
            return runCatching {
                LocalDate.of(ymd.groupValues[1].toInt(), ymd.groupValues[2].toInt(), ymd.groupValues[3].toInt())
            }.getOrNull()
        }
        val md = Regex("""^(\d{1,2})[./月-](\d{1,2})[日号]?$""").matchEntire(trimmed)
        if (md != null) {
            return runCatching {
                LocalDate.of(today.year, md.groupValues[1].toInt(), md.groupValues[2].toInt())
            }.getOrNull()
        }
        return null
    }

    internal fun parseExplicitQueryDate(raw: String?): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (!Regex("^[0-9]{4}[-./年]").containsMatchIn(text)) return null
        return parseFlexibleDate(text, LocalDate.of(2000, 1, 1))
    }

    internal fun dateToWeekDay(date: LocalDate, snap: AcademicAssistantSnapshot): Pair<Int, Int>? {
        snap.semesterScope?.let { scope ->
            val week = scope.teachingWeekOn(date) ?: return null
            if (week !in 1..snap.maxTeachingWeeks) return null
            return week to date.dayOfWeek.value
        }
        val monday = snap.firstMonday ?: return null
        val days = ChronoUnit.DAYS.between(monday, date).toInt()
        if (days < 0) return null
        val week = days / 7 + 1
        if (week !in 1..snap.maxTeachingWeeks) return null
        return week to date.dayOfWeek.value
    }

    internal fun weekDayToDate(week: Int, day: Int, snap: AcademicAssistantSnapshot): LocalDate? {
        val monday = snap.semesterScope?.startDate ?: snap.firstMonday ?: return null
        return monday.plusWeeks((week - 1).toLong()).plusDays((day - 1).toLong())
    }

    internal fun resolveSemesterFirstMonday(
        today: LocalDate,
        currentWeek: Int,
        referenceDate: String,
        maxTeachingWeeks: Int
    ): LocalDate? {
        SchoolCalendar.semesterOn(today)?.start?.let { return it }
        return TeachingWeek.mondayForWeek(
            referenceWeek = currentWeek,
            referenceDate = referenceDate,
            selectedWeek = 1,
            maxWeeks = maxTeachingWeeks
        )
    }

    private fun effectiveActiveCells(snap: AcademicAssistantSnapshot, week: Int): List<TimetableCell> {
        val raw = snap.timetable?.cells ?: return emptyList()
        return TimetableOverrides.buildEffectiveTimetableCells(
            rawCells = raw,
            week = week,
            sectionMode = SectionMode.COMBINE,
            overrides = snap.overrides,
            semesterScope = snap.semesterScope
        ).filter { !it.isMovedOut && !it.isCancelled && AcademicParsers.isCourseActiveInWeek(it.weeks, week) }
    }

    private fun cellOverlapsSlot(cell: TimetableCell, slot: ResolvedAddSlot): Boolean {
        val targetCombine = if (slot.slotType == "base") (slot.slotPeriod + 1) / 2 else slot.slotPeriod
        return cell.sectionIndex == targetCombine
    }

    private fun findSourceCandidates(
        cells: List<TimetableCell>,
        sourceCellId: String,
        courseName: String,
        day: Int?,
        combineSection: Int?
    ): List<TimetableCell> {
        if (sourceCellId.isNotBlank()) {
            cells.firstOrNull { it.id == sourceCellId }?.let { return listOf(it) }
        }
        val q = normalizeCourseName(courseName)
        var pool = cells
        if (day != null) {
            val byDay = pool.filter { it.day == day }
            if (byDay.isNotEmpty()) pool = byDay
        }
        if (combineSection != null) {
            val bySec = pool.filter { it.sectionIndex == combineSection }
            if (bySec.isNotEmpty()) pool = bySec
        }
        if (q.isBlank()) return pool

        val exact = pool.filter { normalizeCourseName(it.courseName) == q }
        if (exact.isNotEmpty()) return exact

        val contains = pool.filter {
            val n = normalizeCourseName(it.courseName)
            n.contains(q) || q.contains(n)
        }
        if (contains.isNotEmpty()) return contains

        // 放宽日期/节次约束做一次全周模糊搜索
        return cells.filter {
            val n = normalizeCourseName(it.courseName)
            n == q || n.contains(q) || q.contains(n)
        }
    }

    private fun buildClassNotice(applicableClasses: List<String>, studentClass: String): String {
        if (applicableClasses.isEmpty()) return ""
        val joined = applicableClasses.joinToString("、")
        if (studentClass.isBlank()) {
            return "通知适用班级：$joined（本地暂未读到你的班级，请自行核对是否适用）"
        }
        val hit = applicableClasses.any { target ->
            val a = normalizeClass(studentClass)
            val b = normalizeClass(target)
            a == b || a.contains(b) || b.contains(a) ||
                ClassNameMatcher.normalizeClassName(studentClass) == ClassNameMatcher.normalizeClassName(target)
        }
        return if (hit) {
            "适用班级已匹配：$studentClass ∈ [$joined]"
        } else {
            "⚠ 班级提醒：通知适用 [$joined]，但本地学籍班级为「$studentClass」，请核对后再确认"
        }
    }

    private fun normalizeCourseName(raw: String): String =
        raw.trim().lowercase()
            .replace(Regex("""[（(][^）)]*[）)]"""), "")
            .replace(Regex("""[\s·•\-—_《》“”"']"""), "")

    private fun normalizeClass(raw: String): String =
        raw.trim().lowercase()
            .replace('－', '-').replace('—', '-').replace('–', '-')
            .replace(Regex("""\s+"""), "")
            .removeSuffix("班")

    private fun parseExamDate(raw: String): LocalDate? = AcademicParsers.parseExamDateTime(raw)?.date

    private enum class AiExamStatus(val wire: String, val isUnfinished: Boolean) {
        Upcoming("未开始", true), Ongoing("正在考试", true), Ended("已结束", false),
        FutureUnknown("日期已定，时间待定", true), TodayUnknown("今日时间待定", false),
        Unknown("日期待定", false)
    }

    /** A partial, impossible or inverted time range is not a confirmed start/end. */
    private fun confirmedExamRange(parsed: AcademicParsers.ParsedExamDateTime?): Pair<LocalDateTime, LocalDateTime>? {
        val start = parsed?.start ?: return null
        val end = parsed.end ?: return null
        return if (end.isAfter(start)) start to end else null
    }

    private fun examStatus(e: ExamItem, now: LocalDateTime): AiExamStatus {
        val parsed = AcademicParsers.parseExamDateTime(e.time) ?: return AiExamStatus.Unknown
        val today = now.toLocalDate()
        val range = confirmedExamRange(parsed)
        if (parsed.date.isBefore(today)) return AiExamStatus.Ended
        if (parsed.date.isAfter(today)) return if (range == null) AiExamStatus.FutureUnknown else AiExamStatus.Upcoming
        if (range == null) return AiExamStatus.TodayUnknown
        if (!range.second.isAfter(now)) return AiExamStatus.Ended
        if (range.first.isAfter(now)) return AiExamStatus.Upcoming
        return AiExamStatus.Ongoing
    }

    private fun orderedExams(exams: List<ExamItem>, now: LocalDateTime): List<ExamItem> =
        exams.sortedWith(compareBy<ExamItem> {
            if (examStatus(it, now).isUnfinished) 0 else if (examStatus(it, now) == AiExamStatus.Ended) 1 else 2
        }.thenBy {
            val parsed = AcademicParsers.parseExamDateTime(it.time)
            confirmedExamRange(parsed)?.first ?: parsed?.date?.atTime(23, 59) ?: LocalDateTime.MAX
        }.thenBy { it.courseName })

    private fun buildStatsJson(stats: com.glassous.betterhrbust.core.model.ScoreStats): JsonObject = buildJsonObject {
        put("requiredGpa", stats.gpa)
        put("weightedAvg", stats.weightedAvg)
        put("totalRequiredCredits", stats.totalCredits)
        put("earnedRequiredCredits", stats.earnedCredits)
        put("failedCount", stats.failedCount)
        put("failedCredits", stats.failedCredits)
        put("excellentRatePercent", stats.excellentRate)
        put("degreeGpa", stats.degree.gpa)
        put("degreeQualified", stats.degree.qualified)
        put("recommendQualified", stats.recommend.qualified)
        put("recommendRetakeCount", stats.recommend.retakeCount)
        put("riskLevel", stats.risk.level)
        put("riskLabel", stats.risk.label)
        put("riskDescription", stats.risk.description)
        put("scopeNote", GpaCalculator.STATS_SCOPE_NOTE)
    }

    private fun cellToJson(cell: TimetableCell, weekOverride: Int? = null, dateOverride: LocalDate? = null): JsonObject = buildJsonObject {
        put("cellId", cell.id)
        if (weekOverride != null) put("week", weekOverride)
        if (dateOverride != null) put("date", dateOverride.format(isoDate))
        put("day", cell.day)
        put("weekday", AiAssistantPrompt.weekdayCn(cell.day))
        put("combineSection", cell.sectionIndex)
        val slot = CombineSlots.getOrNull(cell.sectionIndex - 1)
        put("time", cell.customTimeText.ifBlank { slot?.let { slotRangeText(it) }.orEmpty() })
        TimetableOverrides.effectiveTimeRangeOf(cell)?.let { (start, end) ->
            put("startTime", start.format(DateTimeFormatter.ofPattern("HH:mm")))
            put("endTime", end.format(DateTimeFormatter.ofPattern("HH:mm")))
        }
        put("courseName", cell.courseName)
        put("location", cell.location)
        put("teacher", cell.teacher)
        put("weeks", cell.weeks)
        if (cell.isCustomCourse) {
            put("isCustomCourse", true)
            put("customCourseId", cell.id)
        }
        if (cell.isRescheduled) {
            put("isRescheduled", true)
            put("rescheduleId", cell.rescheduleId)
            put("originSummary", cell.originSummary)
        }
    }

    private fun rescheduleToJson(r: TimetableRescheduleEntry): JsonObject = buildJsonObject {
        put("rescheduleId", r.id)
        put("courseName", r.sourceMatch.courseName)
        put("fromWeek", r.week)
        put("fromDay", r.sourceMatch.originDay)
        put("fromCombineSection", r.sourceMatch.originCombineSection)
        put("toWeek", TimetableOverrides.effectiveTargetWeek(r))
        put("toDay", r.targetDay)
        put("toCombineSection", r.targetCombineSection)
        put("location", r.location)
    }

    private fun examToJson(e: ExamItem, now: LocalDateTime): JsonObject = buildJsonObject {
        put("courseName", e.courseName)
        put("location", e.location)
        put("property", e.property)
        val parsed = AcademicParsers.parseExamDateTime(e.time)
        val range = confirmedExamRange(parsed)
        val status = examStatus(e, now)
        put("status", status.wire)
        put("isUpcoming", status.isUnfinished)
        put("timeConfirmed", range != null)
        if (parsed != null) {
            put("date", parsed.date.toString())
            put("daysFromToday", ChronoUnit.DAYS.between(now.toLocalDate(), parsed.date).toInt())
        }
        if (range != null) {
            val start = range.first.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
            val end = range.second.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
            put("startTime", start)
            put("endTime", end)
            put("time", range.first.toLocalDate().toString() + " " + start + "–" + end)
        } else {
            // Do not put misleading invalid source time into the model's prompt.
            put("time", parsed?.date?.toString()?.plus(" 时间待定") ?: "日期待定")
        }
    }

    private fun maskStudentNumber(raw: String): String = maskGeneral(raw, keepHead = 4, keepTail = 2)

    private fun maskGeneral(raw: String, keepHead: Int, keepTail: Int): String {
        val s = raw.trim()
        if (s.length <= keepHead + keepTail) return if (s.isEmpty()) "" else "****"
        return s.take(keepHead) + "*".repeat((s.length - keepHead - keepTail).coerceAtMost(8)) + s.takeLast(keepTail)
    }

    private fun maskEmail(raw: String): String {
        val s = raw.trim()
        val at = s.indexOf('@')
        if (at <= 1) return if (s.isEmpty()) "" else "***"
        return s.take(2) + "***" + s.substring(at)
    }

    private fun errorJson(msg: String): String = buildJsonObject {
        put("ok", false)
        put("error", msg)
    }.toString()

    private fun fnTool(
        name: String,
        description: String,
        properties: JsonObject,
        required: List<String> = emptyList()
    ): JsonObject = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", name)
            put("description", description)
            put("parameters", buildJsonObject {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
                }
            })
        })
    }

    private fun strProp(desc: String) = buildJsonObject {
        put("type", "string")
        put("description", desc)
    }

    private fun intProp(desc: String) = buildJsonObject {
        put("type", "integer")
        put("description", desc)
    }

    private fun boolProp(desc: String) = buildJsonObject {
        put("type", "boolean")
        put("description", desc)
    }

    private fun JsonObject.strArg(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }

    private fun JsonObject.intArg(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull
            ?: (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()

    private fun JsonObject.boolArg(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
            ?: (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()?.toBooleanStrictOrNull()
}
