package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.util.ExamCalendarExport
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.Instant
import java.util.TimeZone

class ExamCalendarExportTest {
    @Test fun sharedVectorsInFourDeviceZones() {
        val path = sequenceOf(
            System.getenv("BTH_EXAM_ICS_FIXTURE")?.let(::File),
            File("../../shared/testdata/exam-ics.json"), File("shared/testdata/exam-ics.json")
        ).filterNotNull().firstOrNull { it.isFile } ?: error("Missing shared exam ICS fixture")
        val vectors = Json.parseToJsonElement(path.readText()).jsonArray
        val previous = TimeZone.getDefault()
        try {
            for (zone in listOf("UTC", "Asia/Shanghai", "Asia/Tokyo", "America/Los_Angeles")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                for (value in vectors) {
                    val record = value.jsonObject
                    val raw = record["text"]!!.jsonPrimitive.content
                    val start = record["start"]!!.jsonPrimitive.content
                    val end = record["end"]!!.jsonPrimitive.content
                    val generated = ExamCalendarExport.build(listOf(ExamCalendarExport.Exam("示例",raw)),Instant.EPOCH)
                    val lines = generated.calendar.split("\r\n")
                    assertEquals("$zone: $raw",start.isNotEmpty(),generated.exported==1)
                    if(start.isNotEmpty()){
                        assertTrue("$zone: $raw",start in lines)
                        assertEquals(end.ifEmpty{null},lines.firstOrNull{it.startsWith("DTEND:")})
                        assertEquals(start.startsWith("DTSTART:"),"BEGIN:VALARM" in lines)
                        assertEquals(start.startsWith("DTSTART;VALUE=DATE:"),"TRANSP:TRANSPARENT" in lines)
                    }
                }
            }
        }finally{TimeZone.setDefault(previous)}
    }
    @Test fun interoperableUids() {
        val fixture = sequenceOf(
            System.getenv("BTH_EXAM_ICS_FIXTURE")?.let { File(it).parentFile.resolve("exam-ics-uid.json") },
            File("../../shared/testdata/exam-ics-uid.json"), File("shared/testdata/exam-ics-uid.json")
        ).filterNotNull().first { it.isFile }
        for(value in Json.parseToJsonElement(fixture.readText()).jsonArray){
            val v=value.jsonObject
            val exam=ExamCalendarExport.Exam(v["courseName"]!!.jsonPrimitive.content,v["time"]!!.jsonPrimitive.content)
            val uid="UID:"+v["uid"]!!.jsonPrimitive.content
            assertTrue(uid in ExamCalendarExport.build(listOf(exam),Instant.EPOCH).calendar.split("\r\n"))
        }
    }
    @Test fun calendarTextEscapedAndFoldedByBytes() {
        val name="课程🙂".repeat(50)+",;\\\r\nBEGIN:VEVENT"
        val result=ExamCalendarExport.build(listOf(ExamCalendarExport.Exam(name,"2027-01-05","教A310")),Instant.EPOCH)
        val lines=result.calendar.split("\r\n")
        val again=ExamCalendarExport.build(listOf(ExamCalendarExport.Exam(name,"2027-01-05","教A310")),Instant.ofEpochSecond(1))
        assertEquals(lines.first { it.startsWith("UID:") },again.calendar.split("\r\n").first{it.startsWith("UID:")})
        assertTrue(lines.all{it.toByteArray(Charsets.UTF_8).size<=75})
        assertEquals(1,lines.count{it=="BEGIN:VEVENT"})
        val unfolded=result.calendar.replace("\r\n ","")
        assertTrue(unfolded.contains(ExamCalendarExport.escape(name)))
        assertFalse(unfolded.contains("\r\nBEGIN:VEVENT\r\nBEGIN:VEVENT"))
        assertEquals("a\\nb\\,\\;\\\\",ExamCalendarExport.escape("a\r\nb,;\\"))
    }
}
