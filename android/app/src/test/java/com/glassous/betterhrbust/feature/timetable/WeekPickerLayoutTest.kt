package com.glassous.betterhrbust.feature.timetable

import org.junit.Assert.*
import org.junit.Test

class WeekPickerLayoutTest {
    @Test fun standardSizePreservesFiveColumns() {
        assertEquals(5, weekPickerColumns(320f, 1f))
        assertEquals(5, weekPickerColumns(600f, 1f))
    }

    @Test fun narrowAndLargeFontRetainTouchWidths() {
        for (panelWidth in listOf(280f, 300f, 320f, 360f, 600f)) {
            for (fontScale in listOf(1f, 1.3f, 1.6f, 2f)) {
                val available = panelWidth - 40f
                val columns = weekPickerColumns(available, fontScale)
                val cellWidth = (available - (columns - 1) * WEEK_PICKER_GAP_DP) / columns
                assertTrue("$panelWidth/$fontScale: $cellWidth", cellWidth >= 48f)
            }
        }
        assertEquals(4, weekPickerColumns(260f, 1f))
        assertEquals(3, weekPickerColumns(280f, 2f))
    }

    @Test fun headersStackBeforeCompetingForSpace() {
        assertFalse(stackWeekPickerHeader(320f, 1f))
        assertTrue(stackWeekPickerHeader(280f, 1f))
        assertTrue(stackWeekPickerHeader(600f, 1.6f))
    }

    @Test fun arbitraryTeachingWeekCountsAreNeverDroppedOrInvented() {
        for (count in listOf(1, 17, 19, 20, 22, 26)) for (columns in 1..5) {
            val rows = weekPickerRows(count, columns)
            assertEquals((1..count).toList(), rows.flatten())
            assertTrue(rows.all { it.size <= columns })
        }
        assertTrue(weekPickerRows(0, 4).isEmpty())
    }

    @Test fun returnActionUsesOnlyAValidDifferentWeek() {
        assertTrue(showReturnToCurrentWeek(16, 12, 20))
        assertFalse(showReturnToCurrentWeek(12, 12, 20))
        assertFalse(showReturnToCurrentWeek(16, 21, 20))
        assertFalse(showReturnToCurrentWeek(16, 0, 20))
    }
}
