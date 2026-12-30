package com.glassous.betterhrbust
import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.parser.AcademicParsers
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
class ProfileStatusParityTest {
    private fun vectors() = Json.parseToJsonElement(
        listOf(File("../../shared/testdata/profile-status.json"), File("shared/testdata/profile-status.json"))
            .first { it.isFile }.readText()
    ).jsonObject
    @Test fun sharedParserVectors() {
        val root=vectors()
        for(row in root.getValue("parser").jsonArray) {
            val v=row.jsonObject
            val name=v.getValue("name").jsonPrimitive.content
            val expected=v.getValue("status").jsonPrimitive.content.ifEmpty { null }
            val p=AcademicParsers.parsePersonalInfo(v.getValue("html").jsonPrimitive.content)
            assertEquals(name,expected,p.verifiedStatus)
        }
    }
    @Test fun sharedCacheVectors() {
        val root=vectors()
        for(row in root.getValue("cache").jsonArray) {
            val v=row.jsonObject
            val name=v.getValue("name").jsonPrimitive.content
            val expected=v.getValue("status").jsonPrimitive.content.ifEmpty { null }
            val p=Json.decodeFromJsonElement<PersonalInfo>(v.getValue("profile"))
            assertEquals(name,expected,p.verifiedStatus)
        }
    }
}
