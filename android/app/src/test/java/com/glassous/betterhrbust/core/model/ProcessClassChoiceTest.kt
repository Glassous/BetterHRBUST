package com.glassous.betterhrbust.core.model

import org.junit.Assert.*
import org.junit.Test

class ProcessClassChoiceTest {
    @Test fun accountAndGuestAreSeparateAndOldActionsCannotWriteAfterSwitch() {
        val a = ProcessClassChoice.scope("test-internal-A", "sample-A")
        val b = ProcessClassChoice.scope("test-internal-B", "sample-B")
        val guest = ProcessClassChoice.scope("", "sample-A")
        assertNotEquals(a, b); assertNotEquals(a, guest)
        assertNull(ProcessClassChoice.scope("test-internal-A", ""))
        assertTrue(ProcessClassChoice.isCurrent(a, 11L, a, 11L))
        assertFalse(ProcessClassChoice.isCurrent(null, 11L, null, 11L))
        assertFalse(ProcessClassChoice.isCurrent(a, 11L, b, 12L))
        assertFalse(ProcessClassChoice.isCurrent(a, 11L, a, 12L))
        assertFalse(ProcessClassChoice.isCurrent(a, 11L, guest, 11L))
    }
    @Test fun campusAndClassMustIdentifyOneRowInThatSemester() {
        val west = ProcessCampus("示例西校区",listOf(ProcessClass("样例班",8,1)))
        val east = ProcessCampus("示例东校区",listOf(ProcessClass("样例班",12,2)))
        val list = listOf(west,east)
        assertNull(ProcessClassChoice.resolve(list,"样例班"))
        assertNull(ProcessClassChoice.resolve(list,"样例班","其他校区"))
        assertNull(ProcessClassChoice.resolve(listOf(west),"样例班",east.name))
        assertEquals(2,ProcessClassChoice.resolve(list,"样例班",east.name)?.second?.patternIndex)
    }
}
