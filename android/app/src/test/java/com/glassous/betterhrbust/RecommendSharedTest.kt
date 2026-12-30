package com.glassous.betterhrbust

import com.glassous.betterhrbust.core.model.PersonalInfo
import com.glassous.betterhrbust.core.model.ScoreItem
import com.glassous.betterhrbust.core.util.GpaCalculator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class RecommendSharedTest {
    @Serializable data class Expected(val policyId: String?,val status: String,val qualified: Boolean?,val allPassed: Boolean?,val courseCount: Int,val confirmedCount: Int,val failedCount: Int,val pendingCount: Int,val unknownCount: Int,val retakeCount: Int,val retakeLimit: Int?,val retakeWithinLimit: Boolean?,val gpa: Double?)
    @Serializable data class Vector(val name: String,val profile: PersonalInfo,val records: List<ScoreItem>,val expected: Expected)
    @Test fun sharedPolicyCases() {
        val source=generateSequence(File(".").canonicalFile){it.parentFile}.map{File(it,"shared/recommend-status-vectors.json")}.first{it.isFile}
        for ((name,profile,records,e) in Json.decodeFromString<List<Vector>>(source.readText())) {
            val s=GpaCalculator.buildStats(records,profile);val r=s.recommend
            assertEquals(name,e,Expected(r.policy?.id,r.status,r.qualified,r.allPassed,r.courseCount,r.confirmedCount,r.failedCount,r.pendingCount,r.unknownCount,r.retakeCount,r.retakeLimit,r.retakeWithinLimit,r.gpa))
            val generic=GpaCalculator.buildStats(records)
            assertEquals(name,generic.gpa,s.gpa,1e-8);assertEquals(name,generic.weightedAvg,s.weightedAvg,1e-8);assertEquals(name,generic.failedCount,s.failedCount)
        }
    }
}
