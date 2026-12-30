package com.glassous.betterhrbust.core.util

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.text.Normalizer
import kotlin.math.roundToInt

@Serializable
data class RevisionExamInput(val courseId: String = "", val courseName: String = "", val time: String = "", val location: String = "", val property: String = "")
@Serializable
data class RevisionCourseInput(val courseId: String = "", val courseName: String = "", val credit: Double? = null, val examWay: String = "", val property: String = "")
data class RevisionExam(val key: String, val name: String, val timeLabel: String, val day: LocalDate?, val start: Instant?, val credit: Double?, val assessment: String)
@Serializable data class RevisionTask(val id: String, val title: String, val minutes: Int, val done: Int = 0)
@Serializable data class RevisionRecord(val name: String, val tasks: List<RevisionTask>)
@Serializable data class RevisionPlan(val version: Int = 1, val budget: Int = 180, val exams: Map<String, RevisionRecord> = emptyMap())
data class RevisionChunk(val examKey: String, val course: String, val taskId: String, val title: String, val minutes: Int, val expectedDone: Int)
data class RevisionDay(val day: LocalDate, val total: Int, val chunks: List<RevisionChunk>)
data class RevisionUnallocated(val examKey: String, val course: String, val reason: String, val minutes: Int)
data class RevisionAllocation(val today: LocalDate, val days: List<RevisionDay>, val unallocated: List<RevisionUnallocated>)
data class RevisionDigest(val dateIso:String,val todayMinutes:Int,val nextCourse:String,val expiresAtEpochMs:Long)
data class RevisionProgress(val total: Int, val done: Int) { val remaining get() = total-done }
data class RevisionAction(val kind: String, val exam: RevisionExam? = null, val taskId: String = "", val title: String = "",
    val value: Int = 0, val minutes: Int = 0, val checked: Boolean = false, val expectedDone: Int? = null)

object RevisionPlanner {
    val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val datePattern = Regex("([0-9]{4})[-/.年]([0-9]{1,2})[-/.月]([0-9]{1,2})")
    private val rangePattern = Regex("([0-9]{1,2}):([0-9]{2})\\s*(?:[-–—~～]+|至|to)\\s*([0-9]{1,2}):([0-9]{2})")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun parse(raw: String): Pair<LocalDate, Instant?>? {
        val text = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val match = datePattern.find(text) ?: return null
        val day = runCatching { LocalDate.of(match.groupValues[1].toInt(), match.groupValues[2].toInt(), match.groupValues[3].toInt()) }.getOrNull() ?: return null
        val range = rangePattern.find(text) ?: return day to null
        val start = runCatching { LocalTime.of(range.groupValues[1].toInt(), range.groupValues[2].toInt()) }.getOrNull() ?: return day to null
        val end = runCatching { LocalTime.of(range.groupValues[3].toInt(), range.groupValues[4].toInt()) }.getOrNull() ?: return day to null
        if (!end.isAfter(start)) return day to null
        return day to day.atTime(start).atZone(zone).toInstant()
    }

    private fun matchingCourse(exam: RevisionExamInput, courses: List<RevisionCourseInput>): RevisionCourseInput? {
        val id=exam.courseId.trim(); val name=exam.courseName.trim()
        var candidates=if(id.isEmpty()) emptyList() else courses.filter{it.courseId.trim()==id}
        if(candidates.isEmpty()&&name.isNotEmpty()) candidates=courses.filter{it.courseName.trim()==name&&(id.isEmpty()||it.courseId.isBlank())}
        val first=candidates.firstOrNull()?:return null
        return first.takeIf{candidates.all{it.credit==first.credit&&it.property.trim()==first.property.trim()&&it.examWay.trim()==first.examWay.trim()}}
    }
    private fun <T> order(entries: List<T>, get: (T)->RevisionExam):List<T> = entries.sortedWith(
        compareBy<T>{get(it).day ?: LocalDate.MAX}.thenBy{get(it).start ?: Instant.MAX}.thenBy{get(it).name}.thenBy{get(it).key})

    fun exams(raw: List<RevisionExamInput>, courses: List<RevisionCourseInput>, now: Instant): List<RevisionExam> {
        val today=now.atZone(zone).toLocalDate(); val seen=mutableSetOf<String>()
        val groups=linkedMapOf<String, MutableList<Pair<RevisionExam,String>>>()
        for(exam in raw){
            val id=exam.courseId.trim();val name=exam.courseName.trim().ifBlank{id}
            if(name.isBlank())continue
            val date=parse(exam.time); val course=matchingCourse(exam,courses)
            if(date!=null){if(date.first.isBefore(today)||date.second?.let{!it.isAfter(now)}==true)continue}
            else if(course==null)continue
            val day=date?.first;val periodDay=day?:today
            val period=SchoolCalendar.semesterOn(periodDay)?.label?:periodDay.toString()
            val base="exam:"+json.encodeToString(listOf(period,id.ifBlank{name},exam.property.trim().ifBlank{"考试"}))
            val signature=json.encodeToString(listOf(base,exam.time.trim(),exam.location.trim()))
            if(!seen.add(signature))continue
            val credit=course?.credit?.takeIf{it.isFinite()&&it>=0}
            val timeLabel=if(date?.second!=null)exam.time.trim() else day?.let{"$it · 时间待定"}?:"考试时间待定"
            groups.getOrPut(base){mutableListOf()}.add(RevisionExam(base,name,timeLabel,day,date?.second,credit,course?.examWay?.trim().orEmpty()) to signature)
        }
        return order(groups.values.flatMap{group->group.map{(exam,sig)->if(group.size==1)exam else exam.copy(key=sig)}}){it}
    }
    private fun quarter(n:Double)=((n/15).roundToInt()*15).coerceAtLeast(15)
    fun suggested(exam:RevisionExam):List<RevisionTask>{
        val total=exam.credit?.takeIf{it>0}?.let{quarter(it.coerceAtMost(8.0)*90).coerceIn(60,720)}?:120
        val outline=quarter(total*.30);val practice=quarter(total*.50)
        return listOf(RevisionTask("outline","梳理考点与复习资料",outline),RevisionTask("practice","练习题或往年试卷",practice),
            RevisionTask("review","整理错题与易错点",(total-outline-practice).coerceAtLeast(15)))
    }
    fun tasks(plan:RevisionPlan,exam:RevisionExam)=plan.exams[exam.key]?.tasks?:suggested(exam)
    fun normalize(plan:RevisionPlan):RevisionPlan? {
        if(plan.version!=1||plan.exams.size>120)return null
        val records=linkedMapOf<String,RevisionRecord>()
        for((key,record) in plan.exams){
            if(!(key.startsWith("exam:")||key.startsWith("[\"exam:"))||key.length>1024||record.tasks.size>30)return null
            val ids=mutableSetOf<String>()
            val tasks=record.tasks.map{
                val id=it.id.trim().take(80);val title=it.title.trim().take(80)
                if(id.isBlank()||title.isBlank()||!ids.add(id))return null
                val minutes=it.minutes.coerceIn(5,720)
                it.copy(id=id,title=title,minutes=minutes,done=it.done.coerceIn(0,minutes))
            }
            records[key]=RevisionRecord(record.name.trim().take(120),tasks)
        }
        return RevisionPlan(budget=plan.budget.coerceIn(15,480),exams=records)
    }
    fun decode(raw:String):RevisionPlan?=runCatching{normalize(json.decodeFromString<RevisionPlan>(raw))}.getOrNull()
    fun encode(plan:RevisionPlan):String=json.encodeToString(normalize(plan)?:error("复习计划格式异常"))

    fun update(plan:RevisionPlan,action:RevisionAction):RevisionPlan {
        val base=normalize(plan)?:error("复习计划格式异常")
        if(action.kind=="budget")return base.copy(budget=action.value.coerceIn(15,480))
        val exam=action.exam?:error("找不到考试")
        val tasks=tasks(base,exam).toMutableList()
        if(action.kind=="add"){
            val title=action.title.trim().take(80);require(title.isNotBlank()&&tasks.size<30){"请输入任务标题，单门考试最多30项"}
            var n=1;while(tasks.any{it.id=="custom-$n"})n++
            tasks.add(RevisionTask("custom-$n",title,30))
        }else{
            val i=tasks.indexOfFirst{it.id==action.taskId};require(i>=0){"任务已变更，请重新读取"}
            val t=tasks[i]
            when(action.kind){
                "delete"->tasks.removeAt(i)
                "title","edit"->{val title=action.title.trim().take(80);require(title.isNotBlank()){"标题不能为空"};val minutes=if(action.kind=="edit")action.value.coerceIn(5,720)else t.minutes;tasks[i]=t.copy(title=title,minutes=minutes,done=t.done.coerceAtMost(minutes))}
                "duration"->{val minutes=action.value.coerceIn(5,720);tasks[i]=t.copy(minutes=minutes,done=t.done.coerceAtMost(minutes))}
                "checked"->tasks[i]=t.copy(done=if(action.checked)t.minutes else 0)
                "progress"->{require(action.expectedDone==null||action.expectedDone==t.done){"任务进度已变更，请刷新"};tasks[i]=t.copy(done=(t.done+action.minutes).coerceIn(0,t.minutes))}
                else->error("未知复习操作")
            }
        }
        return normalize(base.copy(exams=base.exams+(exam.key to RevisionRecord(exam.name,tasks))))?:error("复习计划记录已达上限")
    }
    fun progress(tasks:List<RevisionTask>)=RevisionProgress(tasks.sumOf{it.minutes},tasks.sumOf{it.done})
    fun digest(entries:List<RevisionExam>,plan:RevisionPlan,now:Instant):RevisionDigest?{
        if(entries.isEmpty())return null
        val allocation=allocate(entries,plan,now)
        val midnight=allocation.today.plusDays(1).atStartOfDay(zone).toInstant()
        val expiry=entries.mapNotNull{it.start?.minusSeconds(1800)}.filter{it.isAfter(now)&&it.isBefore(midnight)}.minOrNull()?:midnight
        return RevisionDigest(allocation.today.toString(),allocation.days.firstOrNull{it.day==allocation.today}?.total?:0,
            entries.first().name,expiry.toEpochMilli())
    }
    fun allocate(entries:List<RevisionExam>,plan:RevisionPlan,now:Instant):RevisionAllocation {
        val today=now.atZone(zone).toLocalDate();val budget=plan.budget.coerceIn(15,480)
        data class State(val exam:RevisionExam,val tasks:List<RevisionTask>,val left:MutableList<Int>)
        val states=order(entries.map{exam->val tasks=tasks(plan,exam);State(exam,tasks,tasks.map{(it.minutes-it.done).coerceAtLeast(0)}.toMutableList())}){it.exam}
        val days=mutableListOf<RevisionDay>()
        for(n in 0 until 45){
            val day=today.plusDays(n.toLong());val midnight=day.atStartOfDay(zone).toInstant()
            val dayBudget=if(n==0)Duration.between(now,day.plusDays(1).atStartOfDay(zone).toInstant()).toMinutes().toInt().coerceIn(0,budget)else budget
            var used=0;val chunks=mutableListOf<RevisionChunk>()
            for(s in states){
                val due=s.exam.day?:continue;if(due.isBefore(day))continue
                val cutoff=if(due==day)s.exam.start?.let{Duration.between(maxOf(now,midnight),it).toMinutes().toInt()-30}?:0 else dayBudget
                var room=(minOf(dayBudget,cutoff)-used).coerceAtLeast(0)
                for((j,t) in s.tasks.withIndex()){
                    if(room<=0)break
                    val minutes=minOf(s.left[j],room);if(minutes<=0)continue
                    chunks.add(RevisionChunk(s.exam.key,s.exam.name,t.id,t.title,minutes,t.done))
                    used+=minutes;room-=minutes;s.left[j]-=minutes
                }
                if(used>=dayBudget)break
            }
            if(chunks.isNotEmpty())days.add(RevisionDay(day,used,chunks))
        }
        val missing=states.mapNotNull{s->val minutes=s.left.sum();if(minutes<=0)null else RevisionUnallocated(s.exam.key,s.exam.name,if(s.exam.day==null)"unknown-time" else "deadline",minutes)}
        return RevisionAllocation(today,days,missing)
    }
}
