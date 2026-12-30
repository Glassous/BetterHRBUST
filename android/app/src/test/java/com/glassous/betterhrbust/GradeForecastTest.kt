package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.CurrentCourseItem
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.util.GradeForecast
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class GradeForecastTest {
    private val fixture by lazy {
        val file = System.getProperty("forecast.fixture")?.let(::File) ?: listOf(
            File("../../shared/grade-forecast-vectors.json"),File("../shared/grade-forecast-vectors.json"),File("shared/grade-forecast-vectors.json")
        ).first { it.exists() }
        Json.parseToJsonElement(file.readText()).jsonObject
    }
    private fun JsonObject.text(key:String)=get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun JsonObject.double(key:String)=get(key)?.jsonPrimitive?.doubleOrNull
    private fun JsonObject.flag(key:String)=get(key)?.jsonPrimitive?.booleanOrNull?:false
    private fun near(expected:Double?,actual:Double?){
        if(expected==null){assertNull(actual)}else{assertNotNull(actual);assertEquals(expected,actual!!,1e-8)}
    }
    private fun course(c:JsonObject)=CurrentCourseItem(c.text("courseId"),"",c.text("courseName"),"",c.double("credit")?:0.0,c.text("property"),c.text("examWay"),"","")
    private fun score(c:JsonObject)=ScoreItem("2026","秋",c.text("courseId"),c.text("courseName"),"","",c.text("score"),c.double("credit")?:0.0,0,c.text("property"),"","","",c.flag("passed"),c.flag("pending"))
    @Test fun sharedAssessmentsAndManualInput(){
        fixture.getValue("assessments").jsonArray.forEach{raw->
            val row=raw.jsonObject
            val parts=GradeForecast.assessmentParts(row.text("raw"))
            val expected=row.getValue("parts").jsonArray.map{it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int}
            assertEquals(expected,parts.map{it.label to it.weight})
            val values=row.getValue("values").jsonObject.mapValues{it.value.jsonPrimitive.content}
            near(row.double("total"),GradeForecast.weightedTotal(parts,values))
            assertEquals(row.get("need")?.jsonPrimitive?.intOrNull,GradeForecast.targetScore(parts,values,row.text("target"),row.text("unknown")))
        }
        fixture.getValue("manual").jsonArray.forEach{value->
            val row=value.jsonObject
            near(row.double("total"),GradeForecast.manualTotal(row.text("raw")))
        }
    }
    @Test fun sharedGpaHypothesesDoNotMutateScores(){
        fixture.getValue("projection").jsonArray.forEach{raw->
            val row=raw.jsonObject
            val scores=row.getValue("scores").jsonArray.map{score(it.jsonObject)}
            val before=scores.toList()
            val result=GradeForecast.project(scores,course(row.getValue("course").jsonObject),row.double("total"))
            near(row.double("before"),result.before);near(row.double("after"),result.after)
            assertEquals(row.flag("repeated"),result.repeated)
            assertEquals(before,scores)
        }
    }
    @Test fun targetMatchesIntegerEnumeration(){
        val parts=GradeForecast.assessmentParts("报告33.33%+期末66.67%")
        for(a in 0..100 step 4)for(goal in 0..100){
            val actual=GradeForecast.targetScore(parts,mapOf("报告" to "$a"),"$goal","期末")!!
            val first=(0..100).firstOrNull{ a*3333+it*6667>=goal*10000 }
            if(first==null)assertTrue(actual>100) else assertEquals(first,actual)
        }
    }
}
