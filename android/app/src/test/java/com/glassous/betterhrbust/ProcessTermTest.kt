package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.*
import com.glassous.betterhrbust.core.util.TeachingProcessCalculator
import java.io.File
import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ProcessTermTest {
    @Test fun activeWeekComesFromTheSelectedSheet() {
        val file = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "shared/parity/scenarios/process-term.json") }.first { it.isFile }
        val f = Json.parseToJsonElement(file.readText()).jsonObject
        val weeks = f.getValue("weeks").jsonArray.map { it.jsonObject }.map {
            ProcessWeek(it.getValue("w").jsonPrimitive.int,it.getValue("mon").jsonPrimitive.content,it.getValue("sun").jsonPrimitive.content)
        }
        for (row in f.getValue("cases").jsonArray.map { it.jsonObject }) {
            val p = TeachingProcessCalculator.termOn(weeks, LocalDate.parse(row.getValue("day").jsonPrimitive.content))
            assertEquals(row.getValue("phase").jsonPrimitive.content, p.phase)
            assertEquals(row.getValue("week").jsonPrimitive.intOrNull, p.week)
        }
        assertEquals("unknown", TeachingProcessCalculator.termOn(emptyList()).phase)
    }
    @Test fun missingColumnIsNotRegularTeaching() {
        val groups = listOf(ProcessClass("示例甲",4,0), ProcessClass("示例乙",4,1))
        val r = TeachingProcessCalculator.snapshotAt(groups,listOf("|：|","|："),2)
        assertEquals(1, r.single().count)
        assertEquals("idle", r.single().group)
    }
}
