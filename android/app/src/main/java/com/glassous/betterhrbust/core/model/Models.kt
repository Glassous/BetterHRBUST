package com.glassous.betterhrbust.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

@Serializable
data class Credentials(
    val username: String = "",
    val password: String = ""
)

@Serializable
sealed interface AuthState {
    @Serializable
    data object Unauthenticated : AuthState

    @Serializable
    data class Authenticated(
        val username: String,
        val studentId: String
    ) : AuthState

    @Serializable
    data class Error(
        val message: String
    ) : AuthState
}

@Serializable
data class StudentContext(
    val studentId: String,
    val year: String,
    val term: String,
    val courses: List<CurrentCourseItem> = emptyList()
)

@Serializable
data class CurrentCourseItem(
    val courseId: String,
    val courseSeq: String,
    val courseName: String,
    val teacher: String,
    val credit: Double,
    val property: String,
    val examWay: String,
    val examType: String,
    val timeAndPlace: String
)

@Serializable
data class PersonalInfo(
    val studentNumber: String = "",
    val realName: String = "",
    val college: String = "",
    val major: String = "",
    val direction: String = "",
    val studentType: String = "",
    val grade: String = "",
    val className: String = "",
    val idCard: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    val postalCode: String = "",
    @Serializable(with = ProfileStatusTextSerializer::class)
    val status: String = "",
    val photoUrl: String = "",
    val changes: List<StatusChange> = emptyList(),
    // Old caches lacked provenance and may contain the legacy fixed status.
    @Serializable(with = ProfileStatusKnownSerializer::class)
    val statusKnown: Boolean = false
) {
    val verifiedStatus: String? get() = status.trim().takeIf { statusKnown && it.isNotEmpty() }
}

// kotlinx.serialization's JSON decoder accepts quoted booleans and coerces some
// primitives. Provenance must be a literal boolean, and status itself a string.
object ProfileStatusKnownSerializer : KSerializer<Boolean> {
    override val descriptor = PrimitiveSerialDescriptor("ProfileStatusKnown", PrimitiveKind.BOOLEAN)
    override fun serialize(encoder: Encoder, value: Boolean) = encoder.encodeBoolean(value)
    override fun deserialize(decoder: Decoder): Boolean {
        if (decoder !is JsonDecoder) return decoder.decodeBoolean()
        val value = decoder.decodeJsonElement() as? JsonPrimitive ?: return false
        return !value.isString && value.booleanOrNull == true
    }
}

object ProfileStatusTextSerializer : KSerializer<String> {
    override val descriptor = PrimitiveSerialDescriptor("ProfileStatusText", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
    override fun deserialize(decoder: Decoder): String {
        if (decoder !is JsonDecoder) return decoder.decodeString()
        val value = decoder.decodeJsonElement() as? JsonPrimitive ?: return ""
        return if (value.isString) value.content else ""
    }
}

@Serializable
data class StatusChange(
    val type: String,
    val date: String,
    val reason: String,
    val remark: String
)

@Serializable
data class TimetableResult(
    val cells: List<TimetableCell> = emptyList(),
    val unarranged: List<UnarrangedCourse> = emptyList(),
    val completeGrid: Boolean = false
)

@Serializable
data class TimetableCell(
    val id: String,
    val courseId: String,
    val day: Int,           // 1..7 (周一至周日)
    val sectionIndex: Int,  // 1..6 大节
    val sectionLabel: String,
    val courseName: String,
    val courseSeq: String,
    val location: String,
    val teacher: String,
    val weeks: String,
    val hoursType: String,
    /** 学分：课表页不提供，联网同步时用本学期课程列表（currcourse.jsdo）补齐；旧缓存为 null */
    val credit: Double? = null,
    /** 考核方式（如「分散（46）」「集中（平20末60过20）」）：课表页不提供，由 currcourse.jsdo 补齐 */
    val examWay: String = "",
    val rawLines: List<String> = emptyList(),
    // 运行时合并扩展字段（不修改原始教务缓存）
    val isCustomCourse: Boolean = false,
    val customCategory: String = "", // "lab" | "custom"
    val customTimeText: String = "",
    val customStartTime: String = "",
    val customEndTime: String = "",
    val note: String = "",
    val isRescheduled: Boolean = false,
    val rescheduleId: String = "",
    val originSummary: String = "",
    val isMovedOut: Boolean = false,
    val movedToLabel: String = "",
    val isCancelled: Boolean = false,
    val cancelledId: String = "",
    val isExam: Boolean = false,
    val examProperty: String = "",
    val examTimeText: String = ""
)

@Serializable
data class CustomCourseEntry(
    val id: String,
    val category: String = "lab", // "lab" | "custom"
    val courseName: String,
    val location: String = "",
    val teacher: String = "",
    val week: Int = 1,
    val day: Int = 1,
    val timeMode: String = "slot", // "slot" | "custom"
    val slotType: String = "combine", // "combine" | "base"
    val slotPeriod: Int = 1,
    val slotSpan: Int = 1,
    val startTime: String = "",
    val endTime: String = "",
    val note: String = "",
    val semesterId: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class RescheduleSourceMatch(
    val cellId: String = "",
    val courseId: String = "",
    val courseName: String = "",
    val courseSeq: String = "",
    val originDay: Int = 1,
    val originCombineSection: Int = 1,
    val originBaseSections: List<Int> = listOf(1, 2),
    val originLocation: String = "",
    val originTeacher: String = ""
)

@Serializable
data class TimetableRescheduleEntry(
    val id: String,
    val week: Int = 1,
    val targetWeek: Int = 0,
    val sourceMatch: RescheduleSourceMatch,
    val targetDay: Int = 1,
    val targetSectionMode: String = "combine", // "combine" | "base"
    val targetCombineSection: Int = 1,
    val targetBaseSection: Int = 1,
    val location: String = "",
    val teacher: String = "",
    val note: String = "",
    val semesterId: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class CancelledCourseEntry(
    val id: String,
    val week: Int = 1,
    val sourceMatch: RescheduleSourceMatch,
    val reason: String = "",
    val semesterId: String = "",
    val createdAt: Long = 0L
)

@Serializable
data class TimetableOverridesPayload(
    val reschedules: List<TimetableRescheduleEntry> = emptyList(),
    val customCourses: List<CustomCourseEntry> = emptyList(),
    val cancelledCourses: List<CancelledCourseEntry> = emptyList()
)

@Serializable
data class UnarrangedCourse(
    val courseId: String,
    val courseName: String,
    val courseSeq: String,
    val teacher: String,
    val mergeClass: String,
    val weeks: String,
    val day: String,
    val location: String
)

@Serializable
data class ScoreResult(
    val scores: List<ScoreItem> = emptyList(),
    val yearOptions: List<YearOption> = emptyList()
)

@Serializable
data class ScoreItem(
    val year: String,
    val term: String,
    val courseId: String,
    val courseName: String,
    val courseSeq: String,
    val courseGroup: String,
    val score: String,
    val credit: Double,
    val hours: Int,
    val property: String,
    val remark: String,
    val examType: String,
    val passMark: String,
    val passed: Boolean,
    /** 未出分 / 缓考 / 缺考等无明确结论：不计入已获学分，也不计入挂科 */
    val pending: Boolean = false
)

@Serializable
data class YearOption(
    val value: String,
    val label: String
)

@Serializable
data class ScoreStats(
    val gpa: Double,
    val weightedAvg: Double,
    val totalCredits: Double,
    val earnedCredits: Double,
    val failedCount: Int,
    val excellentRate: Double,
    // ---- 以下为五分制改造新增字段，均带默认值以保证向后兼容 ----
    /** 累计挂科学分（去重后仍未通过的课程学分之和） */
    val failedCredits: Double = 0.0,
    /** 参与统计的必修课门数（去重后） */
    val courseCount: Int = 0,
    /** 原始成绩记录条数 */
    val rawCourseCount: Int = 0,
    /** 去重后课程总门数（含选修，仅用于展示合并效果） */
    val dedupedCount: Int = 0,
    val retakeCount: Int = 0,
    val degree: DegreeStats = DegreeStats(),
    val recommend: RecommendStats = RecommendStats(),
    val risk: RiskStats = RiskStats(),
    val earlyGraduation: EarlyGradStats = EarlyGradStats(),
    val gpaAvailable: Boolean = false,
    val gradedCourseCount: Int = 0,
    val gradedCredits: Double = 0.0
)

/** 特色算法 ① 学位证：学位课（必修 + 限选）平均学分绩点与达标判定 */
@Serializable
data class DegreeStats(
    val gpa: Double = 0.0,
    val courseCount: Int = 0,
    val requiredCredits: Double = 0.0,
    val earnedCredits: Double = 0.0,
    val allPassed: Boolean = false,
    val threshold: Double = 1.5,
    val qualified: Boolean = false,
    val gpaAvailable: Boolean = false
)

/** 已发布且适用当前学籍的推免细则。 */
@Serializable
data class RecommendPolicy(val id: String, val title: String, val date: String, val reference: String)

/** 仅核对适用细则第4条的两项成绩条件，不代表正式推免资格。 */
@Serializable
data class RecommendStats(
    val gpa: Double? = null,
    val courseCount: Int = 0,
    val allPassed: Boolean? = null,
    val retakeCount: Int = 0,
    val retakeLimit: Int? = null,
    val qualified: Boolean? = null,
    val policy: RecommendPolicy? = null,
    val status: String = "rule-unknown",
    val confirmedCount: Int = 0,
    val failedCount: Int = 0,
    val pendingCount: Int = 0,
    val unknownCount: Int = 0
) {
    val retakeWithinLimit: Boolean? get() = retakeLimit?.let { retakeCount <= it }
    val statusLabel: String get() = when (status) {
        "met" -> "当前两项符合"; "unmet" -> "有条件未满足"; "pending" -> "待确认"; else -> "规则待确认"
    }
    val scopeLabel: String get() = policy?.title ?: "未匹配学院细则 · 显示必修记录"
    val retakeText: String get() = if (courseCount == 0 && retakeCount == 0) "—" else if (retakeLimit != null) "$retakeCount/$retakeLimit 门" else "$retakeCount 门"
    val passText: String get() = if (failedCount > 0) "$failedCount 门未通过" else if (confirmedCount > 0) "已确认的成绩均合格" else "暂无已确认成绩"
}

/** 特色算法 ③ 学业风险预警（累计挂科学分） */
@Serializable
data class RiskStats(
    val failedCredits: Double = 0.0,
    val downgradeLine: Double = 15.0,
    val expelLine: Double = 25.0,
    /** none / downgrade / expel */
    val level: String = "none",
    val label: String = "正常",
    val description: String = ""
)

/** 特色算法 ④ 提前毕业判定 */
@Serializable
data class EarlyGradStats(
    val gpa: Double = 0.0,
    val threshold: Double = 4.0,
    val qualified: Boolean = false
)

/** 去重后的课程记录（附带合并标记），用于成绩列表展示 */
@Serializable
data class DedupedScore(
    val item: ScoreItem,
    val recordCount: Int = 1,
    val isRetake: Boolean = false,
    val gradePoint: Double = 0.0
)

/** 培养方案课组学分完成度（概览页与培养方案页共用口径） */
@Serializable
data class CreditCategory(
    val name: String,
    val property: String = "",
    val required: Double = 0.0,
    val earned: Double = 0.0,
    val groupKey: String? = null
)

@Serializable
data class CreditsProgress(
    val categories: List<CreditCategory> = emptyList(),
    val earnedTotal: Double = 0.0,
    val requiredTotal: Double = 160.0,
    val completionPercent: Int = 0,
    /** 是否只统计必修课（选修课不计入已获得学分） */
    val requiredOnly: Boolean = true
)

@Serializable
data class ExamItem(
    val courseId: String,
    val courseName: String,
    val time: String,
    val location: String,
    val property: String,
    val countdownDays: Int? = null,
    val isUpcoming: Boolean = true
)

@Serializable
data class CurriculumPlanResult(
    val groups: List<CurriculumGroup> = emptyList(),
    val totalRequiredCredits: Double? = null
)

@Serializable
data class CurriculumGroup(
    val id: String,
    val name: String,
    val property: String,
    val requiredCredits: Double,
    val requiredCourses: Int,
    val earnedCredits: Double = 0.0,
    val passedCourses: Int = 0,
    val courses: List<PlanCourseDetail> = emptyList(),
    // Null denotes a legacy cache without source-availability metadata.
    val requirementsKnown: Boolean? = null
)

@Serializable
data class PlanCourseDetail(
    val code: String,
    val name: String,
    val credit: Double,
    val hours: Int,
    val property: String
)

@Serializable
data class ClassroomQueryOptions(
    val areas: List<NamedOption> = emptyList(),
    val buildings: List<NamedOption> = emptyList(),
    val rooms: List<NamedOption> = emptyList(),
    // 第几周（1-26）与星期几（1=周一），来自查询页的 whichweek / week 下拉
    val weeks: List<NamedOption> = emptyList(),
    val days: List<NamedOption> = emptyList()
)

@Serializable
data class NamedOption(
    val id: String,
    val name: String
)

/**
 * 单条占用：day 1-7（周一=1），start 1-12 小节，span 连堂节数。
 * type: course（课程）/ exam（课程考试）/ other（其它）/ occupied（未知）
 */
@Serializable
data class ClassroomOccupancy(
    val day: Int,
    val start: Int,
    val span: Int = 1,
    val type: String = "occupied",
    val reason: String = ""
)

@Serializable
data class ClassroomRoom(
    val id: String = "",
    val name: String = "",
    val seats: Int = 0,
    val roomType: String = "",
    val deskType: String = "",
    val occupancy: List<ClassroomOccupancy> = emptyList()
)

/** 按周查询结果：一栋教学楼 × 一个周次 × 一个星期 × 12 小节 */
@Serializable
data class ClassroomDaySchedule(
    val semester: String = "",
    val buildingName: String = "",
    val week: Int = 0,
    val day: Int = 0,
    val date: String = "",
    val rooms: List<ClassroomRoom> = emptyList()
)

@Serializable
data class FreeClassroomSlot(
    val roomName: String,
    val buildingName: String,
    val day: Int,
    val startSection: Int,
    val endSection: Int
)

@Serializable
data class CourseSearchItem(
    val courseId: String,
    val courseName: String,
    val credit: Double,
    val hours: Int,
    val department: String,
    val examWay: String = "",
    val teacher: String = "",
    val isCurrent: Boolean = false,
    val creditKnown: Boolean = true
)

@Serializable
data class CalendarInfo(
    val teachingWeeks: Int? = null,
    /** 0 means the page did not identify a current teaching week. */
    val currentWeek: Int = 0,
    val semesterName: String = "",
    val notices: List<NoticeItem> = emptyList(),
    /** A recognized empty list differs from a missing or malformed response. */
    val noticesKnown: Boolean = false
)

@Serializable
data class NoticeItem(
    val id: String = "",
    val title: String,
    val content: String,
    val date: String
)
