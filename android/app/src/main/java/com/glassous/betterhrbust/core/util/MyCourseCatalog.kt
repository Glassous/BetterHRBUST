package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem

enum class MyCourseFilter(val label: String) {
    ALL("全部"),
    CURRENT("本学期在修"),
    REQUIRED("必修课"),
    ELECTIVE("选修课")
}

data class MyCourseItem(
    val id: String,
    val name: String,
    val courseSeq: String = "",
    val property: String = "",
    val group: String = "",
    val credit: Double = 0.0,
    val hours: Int = 0,
    val teacher: String = "",
    val examWay: String = "",
    val examType: String = "",
    val timeAndPlace: String = "",
    val semester: String = "",
    val latestScore: String = "",
    val passed: Boolean? = null,
    val pending: Boolean = false,
    val isCurrent: Boolean = false,
    /** Every distinct row from the current-course table, not just its first course number. */
    val offerings: List<CurrentCourseItem> = emptyList(),
    /** Original historical attempts; the summary still uses the existing best-score policy. */
    val attempts: List<ScoreItem> = emptyList()
)

/**
 * 「我的课程名录」：本学期优先，一门课一张卡；不同课序/教师/排课
 * 归入同一课程的真实课次，完全相同的记录才去重。历史仍沿用原来
 * 最优成绩与学期排序，原始尝试保留在课程详情，当前状态不由旧成绩冒充。
 */
object MyCourseCatalog {

    private fun courseKey(id: String, name: String): String = id.trim().ifEmpty { name.trim() }

    fun key(item: MyCourseItem): String = courseKey(item.id,item.name)

    fun displayName(item: MyCourseItem): String = item.name.ifBlank { item.id.ifBlank { "未命名课程" } }

    private fun normalize(c:CurrentCourseItem):CurrentCourseItem=c.copy(
        courseId=c.courseId.trim(),courseSeq=c.courseSeq.trim(),courseName=c.courseName.trim(),
        teacher=c.teacher.trim(),property=c.property.trim(),examWay=c.examWay.trim(),
        examType=c.examType.trim(),timeAndPlace=c.timeAndPlace.trim()
    )

    private fun normalizedScore(s:ScoreItem):ScoreItem=s.copy(
        courseId=s.courseId.trim(),courseName=s.courseName.trim(),courseSeq=s.courseSeq.trim()
    )

    private fun joined(values:List<String>, separator:String="、"):String =
        values.map{it.trim()}.filter{it.isNotEmpty()}.distinct().joinToString(separator)

    fun build(currentCourses: List<CurrentCourseItem>, scores: List<ScoreItem>): List<MyCourseItem> {
        val normalizedScores=scores.map(::normalizedScore).filter{courseKey(it.courseId,it.courseName).isNotEmpty()}.distinct()
        val attemptsByKey=normalizedScores.sortedByDescending{GpaCalculator.semesterSortKey(it.year,it.term)}
            .groupBy{courseKey(it.courseId,it.courseName)}
        val dedupedScores=GpaCalculator.dedupeScores(normalizedScores).map{it.item}
            .sortedByDescending{GpaCalculator.semesterSortKey(it.year,it.term)}
        val scoreByKey=dedupedScores.associateBy{courseKey(it.courseId,it.courseName)}

        val result=mutableListOf<MyCourseItem>()
        // A course number identifies the course, not each course-table row.
        // Group distinct course sequences/teachers/schedules into one inspectable card.
        val currentByKey=currentCourses.map(::normalize).filter{courseKey(it.courseId,it.courseName).isNotEmpty()}
            .distinct().groupBy{courseKey(it.courseId,it.courseName)}
        for((key,offerings)in currentByKey) {
            val first=offerings.first()
            val matched=scoreByKey[key]
            result += MyCourseItem(
                id=first.courseId,
                name=offerings.firstOrNull{it.courseName.isNotEmpty()}?.courseName.orEmpty(),
                courseSeq=joined(offerings.map{it.courseSeq}),
                // Missing current course nature stays unknown; a former attempt is
                // not proof of the nature of the currently selected offering.
                property=joined(offerings.map{it.property}," / "),
                group=matched?.courseGroup?.trim().orEmpty(),
                credit=offerings.firstOrNull{it.credit>0}?.credit ?: (matched?.credit ?: 0.0),
                hours=matched?.hours ?: 0,
                teacher=joined(offerings.map{it.teacher}),
                examWay=joined(offerings.map{it.examWay}," / "),
                examType=joined(offerings.map{it.examType}," / "),
                timeAndPlace=joined(offerings.map{it.timeAndPlace},"\n"),
                isCurrent=true,
                offerings=offerings,
                attempts=attemptsByKey[key].orEmpty()
            )
        }
        for(s in dedupedScores) {
            val key=courseKey(s.courseId,s.courseName)
            if(key in currentByKey) continue
            result += MyCourseItem(
                id=s.courseId,name=s.courseName,courseSeq=s.courseSeq,property=s.property.trim(),
                group=s.courseGroup.trim(),credit=s.credit,hours=s.hours,
                examType=s.examType.trim(),semester=GpaCalculator.semesterLabel(s.year,s.term),
                latestScore=s.score.trim(),passed=s.passed,pending=s.pending,
                attempts=attemptsByKey[key].orEmpty()
            )
        }
        return result
    }

    fun matchesCategory(item:MyCourseItem, filter:MyCourseFilter):Boolean {
        val properties=if(item.offerings.isNotEmpty())item.offerings.map{it.property} else listOf(item.property)
        return when(filter) {
            MyCourseFilter.ALL -> true
            MyCourseFilter.CURRENT -> item.isCurrent
            MyCourseFilter.REQUIRED -> properties.any(GpaCalculator::isRequired)
            MyCourseFilter.ELECTIVE -> properties.any {
                val nature=GpaCalculator.resolveProperty(it)
                nature=="elective" || nature=="limited"
            }
        }
    }

    fun filter(items: List<MyCourseItem>, query: String, filter: MyCourseFilter): List<MyCourseItem> {
        val terms=query.trim().split(Regex("""\s+""")).filter{it.isNotEmpty()}
        return items.filter { item ->
            if(!matchesCategory(item,filter))return@filter false
            if(terms.isEmpty())return@filter true
            val fields=buildList {
                addAll(listOf(item.name,item.id,item.teacher,item.group,item.courseSeq,item.property,
                    item.timeAndPlace,item.examWay,item.examType,item.semester))
                for (row in item.offerings) addAll(listOf(row.teacher,row.courseSeq,row.timeAndPlace,
                    row.examWay,row.examType,row.property,row.courseName))
                for (attempt in item.attempts) addAll(listOf(attempt.courseName,attempt.courseSeq,
                    attempt.courseGroup,attempt.property,GpaCalculator.semesterLabel(attempt.year,attempt.term),attempt.examType))
            }
            terms.all{q->fields.any{it.contains(q,ignoreCase=true)}}
        }
    }
}
