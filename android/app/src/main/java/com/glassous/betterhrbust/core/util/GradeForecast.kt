package com.glassous.betterhrbust.core.util

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import java.text.Normalizer
import kotlin.math.max

data class ForecastPart(val label: String, val weight: Int)
data class ForecastProjection(val before: Double?, val after: Double?, val repeated: Boolean)
data class GradeForecastResult(val total: Double?, val point: Double?, val targetNeed: Int?, val projection: ForecastProjection)

/** Hypothetical inputs never enter the real score repository or change its statistics. */
object GradeForecast {
    private val number=Regex("^[0-9]{1,3}(?:\\.[0-9]{1,2})?$")
    private val prefix=Regex("^(?:分散考核|集中考核|考核方式|成绩构成)\\s*:\\s*")
    private val part=Regex("^([\\p{L}]{1,15})\\s*:?\\s*([0-9]{1,3}(?:\\.[0-9]{1,2})?)\\s*%")

    fun hundredths(raw:String?):Int?{
        val text=raw?.trim().orEmpty()
        if(!number.matches(text))return null
        val pieces=text.split('.')
        val n=pieces[0].toInt()*100+(pieces.getOrNull(1)?.padEnd(2,'0')?.toInt()?:0)
        return n.takeIf{it<=10000}
    }
    fun manualTotal(raw:String?):Double?=hundredths(raw)?.div(100.0)

    fun assessmentParts(raw:String?):List<ForecastPart>{
        var text=Normalizer.normalize(raw.orEmpty(),Normalizer.Form.NFKC).trim().replaceFirst(prefix,"")
        val parts=mutableListOf<ForecastPart>()
        val labels=mutableSetOf<String>()
        while(text.isNotEmpty()){
            val token=part.find(text)?:return emptyList()
            val label=token.groupValues[1]
            val weight=hundredths(token.groupValues[2])?:return emptyList()
            if(weight<=0||!labels.add(label))return emptyList()
            parts.add(ForecastPart(label,weight))
            text=text.substring(token.range.last+1).trimStart()
            if(text.isNotEmpty()&&text.first() in "+,、;，；"){
                text=text.substring(1).trimStart()
                if(text.isEmpty())return emptyList()
            }
        }
        return parts.takeIf{it.sumOf{p->p.weight}==10000}.orEmpty()
    }
    fun weightedTotal(parts:List<ForecastPart>,values:Map<String,String>):Double?{
        if(parts.isEmpty())return null
        var numerator=0
        for(p in parts){val score=hundredths(values[p.label])?:return null;numerator+=score*p.weight}
        return numerator/1000000.0
    }
    fun targetScore(parts:List<ForecastPart>,values:Map<String,String>,target:String,unknown:String):Int?{
        val goal=hundredths(target)?:return null
        val weight=parts.firstOrNull{it.label==unknown}?.weight?:return null
        var need=goal*10000
        for(p in parts){if(p.label==unknown)continue;val score=hundredths(values[p.label])?:return null;need-=score*p.weight}
        return max(0,(need+weight*100-1)/(weight*100))
    }
    private fun key(id:String,name:String)=id.trim().ifEmpty{name}
    private fun required(rows:List<ScoreItem>)=GpaCalculator.dedupeScores(rows).map{it.item}.filter{
        GpaCalculator.isRequired(it.property)&&it.credit.isFinite()&&it.credit>0}
    private fun gpa(rows:List<ScoreItem>):Double?{
        val credit=rows.sumOf{it.credit}
        return if(credit>0)rows.sumOf{GpaCalculator.parseScoreValue(it.score).gradePoint*it.credit}/credit else null
    }
    fun project(scores:List<ScoreItem>,course:CurrentCourseItem?,total:Double?):ForecastProjection{
        val known=scores.filter{!it.pending&&GpaCalculator.parseScoreValue(it.score).estimated!=null}
        val before=gpa(required(known))
        if(course==null||total==null||!total.isFinite()||total !in 0.0..100.0||
            key(course.courseId,course.courseName).isBlank()||!GpaCalculator.isRequired(course.property)||!course.credit.isFinite()||course.credit<=0)
            return ForecastProjection(before,null,false)
        val repeated=known.any{key(it.courseId,it.courseName)==key(course.courseId,course.courseName)}
        val scenario=ScoreItem(year="",term="",courseId=course.courseId,courseName=course.courseName,courseSeq=course.courseSeq,
            courseGroup="",score=total.toString(),credit=course.credit,hours=0,property=course.property,remark="",examType="",passMark="",passed=total>=60)
        return ForecastProjection(before,gpa(required(known+scenario)),repeated)
    }
    fun calculate(scores:List<ScoreItem>,course:CurrentCourseItem,values:Map<String,String>,manual:String,target:String,unknown:String):GradeForecastResult{
        val parts=assessmentParts(course.examWay)
        val total=if(parts.isEmpty())manualTotal(manual) else weightedTotal(parts,values)
        return GradeForecastResult(total,total?.let{GpaCalculator.parseScoreValue(it.toString()).gradePoint},
            if(parts.isEmpty())null else targetScore(parts,values,target,unknown),project(scores,course,total))
    }
}
