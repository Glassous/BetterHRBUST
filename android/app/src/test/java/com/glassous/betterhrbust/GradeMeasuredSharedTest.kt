package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.util.GpaCalculator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Identical data to the Web, Swift and Go tests, decoded by the real model. */
class GradeMeasuredSharedTest {
    @Serializable data class Expected(
        val gpaAvailable: Boolean, val gpa: Double, val weightedAvg: Double,
        val gradedCourseCount: Int, val gradedCredits: Double, val excellentRate: Double,
        val failedCount: Int, val degreeIds: List<String>, val degreeGpa: Double,
        val bestScore: Map<String,String> = emptyMap()
    )
    @Serializable data class Vector(val name: String, val records: List<ScoreItem>, val expected: Expected)

    @Test fun sharedMeasuredGrades() {
        val source = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { File(it, "shared/grade-measured-vectors.json") }.first { it.isFile }
        val cases = Json { ignoreUnknownKeys = true }.decodeFromString<List<Vector>>(source.readText())
        for ((name, records, expected) in cases) {
            val s = GpaCalculator.buildStats(records)
            assertEquals(name, expected.gpaAvailable, s.gpaAvailable)
            assertEquals(name, expected.gpa, s.gpa, 1e-8)
            assertEquals(name, expected.weightedAvg, s.weightedAvg, 1e-8)
            assertEquals(name, expected.gradedCourseCount, s.gradedCourseCount)
            assertEquals(name, expected.gradedCredits, s.gradedCredits, 1e-8)
            assertEquals(name, expected.excellentRate, s.excellentRate, 1e-8)
            assertEquals(name, expected.failedCount, s.failedCount)
            assertEquals(name, expected.degreeGpa, s.degree.gpa, 1e-8)
            assertEquals(name, expected.degreeIds, GpaCalculator.degreeCourses(records).map { it.courseId })
            GpaCalculator.dedupeScores(records).forEach { d ->
                expected.bestScore[d.item.courseId]?.let { assertEquals(name, it, d.item.score) }
            }
        }
    }
}
