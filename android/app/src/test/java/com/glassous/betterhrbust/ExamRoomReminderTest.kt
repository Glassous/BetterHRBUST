package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.util.ExamRoomReminder
import com.glassous.betterhrbust.core.model.ExamItem
import java.io.File
import java.time.OffsetDateTime
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ExamRoomReminderTest {
    @Test fun sharedExamReminders() {
        val fixture=generateSequence(File(System.getProperty("user.dir")).absoluteFile){it.parentFile}
            .map {File(it,"shared/parity/scenarios/exam-room-reminder.json")}.first{it.isFile}
        val f=Json.parseToJsonElement(fixture.readText()).jsonObject
        val now=OffsetDateTime.parse(f.getValue("now").jsonPrimitive.content).toInstant().toEpochMilli()
        for(scenario in f.getValue("cases").jsonArray){
            val c=scenario.jsonObject
            val rows=c.getValue("rows").jsonArray.map { raw->val r=raw.jsonObject
               fun str(k:String)=r.getValue(k).jsonPrimitive.content
               ExamItem(str("courseId"),str("courseName"),str("time"),str("location"),"考试")
            }
            val actual=ExamRoomReminder.needed(rows,now-c.getValue("ageHours").jsonPrimitive.long*3_600_000L,c.getValue("failed").jsonPrimitive.boolean,now)
            assertEquals(c.getValue("title").jsonPrimitive.content,c.getValue("expected").jsonPrimitive.boolean,actual)
        }
    }
}
