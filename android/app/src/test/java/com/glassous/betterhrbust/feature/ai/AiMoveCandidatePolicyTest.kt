package com.glassous.betterhrbust.feature.ai

import org.junit.Assert.*
import org.junit.Test

class AiMoveCandidatePolicyTest {
    @Test fun divergentSourceDaysRequireTargetDay() {
        assertEquals(listOf("目标日期或星期"), ambiguousMoveTargetFields(listOf(2, 4), listOf(3, 3), false, false))
        assertTrue(ambiguousMoveTargetFields(listOf(2, 4), listOf(3, 3), true, false).isEmpty())
    }

    @Test fun divergentPeriodsRequireTargetPeriodEvenIfDayIsExplicit() {
        assertEquals(listOf("目标节次"), ambiguousMoveTargetFields(listOf(2, 4), listOf(1, 5), true, false))
        assertEquals(2, ambiguousMoveTargetFields(listOf(2, 4), listOf(1, 5), false, false).size)
        assertTrue(ambiguousMoveTargetFields(listOf(2, 4), listOf(1, 5), true, true).isEmpty())
    }

    @Test fun coincidentTimeAllowsInheritedSlotAndExplicitMetadataWins() {
        assertTrue(ambiguousMoveTargetFields(listOf(3, 3), listOf(2, 2), false, false).isEmpty())
        assertEquals("新教室", resolveMoveField("新教室", "原教室 B"))
        assertEquals("教师 B", resolveMoveField("", "教师 B"))
    }

    @Test fun reselectingCandidatesNeverInheritsPreviousRoom() {
        val requested = ""
        val unresolved = "第 5 周 周四 · 第 2 大节 · 沿用所选原课程教室"
        val chosenA = moveTargetWithLocation(unresolved, resolveMoveField(requested, "教室 A"))
        val chosenB = moveTargetWithLocation(chosenA, resolveMoveField(requested, "教室 B"))
        assertEquals("第 5 周 周四 · 第 2 大节 · 教室 B", chosenB)
        assertFalse(chosenB.contains("教室 A"))
        assertEquals("第 5 周 周四 · 第 2 大节 · 待定教室", moveTargetWithLocation(chosenB, ""))
    }
}
