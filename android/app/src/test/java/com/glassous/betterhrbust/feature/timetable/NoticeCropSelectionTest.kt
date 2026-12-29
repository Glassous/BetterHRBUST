package com.glassous.betterhrbust.feature.timetable

import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class NoticeCropSelectionTest {
    @Test fun fastLowerHandleDragReachesBoundaryInsteadOfFreezing() {
        val range = constrainNoticeCrop(0.2f..0.8f, 0.79f..0.8f)
        assertEquals(0.74f, range.start, 0.000001f)
        assertEquals(0.8f, range.endInclusive, 0f)
        assertTrue(noticeCropAtMinimum(range))
    }

    @Test fun fastUpperHandleDragDoesNotMoveLowerHandle() {
        val range = constrainNoticeCrop(0.2f..0.8f, 0.2f..0.21f)
        assertEquals(0.2f, range.start, 0f)
        assertEquals(0.26f, range.endInclusive, 0.000001f)
        assertTrue(noticeCropAtMinimum(range))
    }

    @Test fun draggingBackFromLimitDoesNotGetStuck() {
        val limit = constrainNoticeCrop(0.2f..0.8f, 0.79f..0.8f)
        val moved = constrainNoticeCrop(limit, 0.71f..0.8f)
        assertEquals(0.71f..0.8f, moved)
        assertFalse(noticeCropAtMinimum(moved))
    }

    @Test fun validRangesStayContinuousNoRoundingToTicks() {
        val wanted = 0.34567f..0.87654f
        assertEquals(wanted, constrainNoticeCrop(0f..1f, wanted))
        assertEquals(0f..1f, constrainNoticeCrop(wanted, 0f..1f))
    }

    @Test fun limitsAndMalformedInputNeverProduceInvalidSelection() {
        val first = constrainNoticeCrop(0f..0.1f, 0f..-5f)
        val last = constrainNoticeCrop(0.9f..1f, 5f..1f)
        assertEquals(0f, first.start, 0f)
        assertEquals(0.06f, first.endInclusive, 0.000001f)
        assertEquals(0.94f, last.start, 0.000001f)
        assertEquals(1f, last.endInclusive, 0f)
        assertEquals(first, constrainNoticeCrop(first, Float.NaN..0.9f))
        assertEquals(last, constrainNoticeCrop(last, 0.1f..Float.POSITIVE_INFINITY))
        for (left in 0..100) for (right in 0..100) {
            val range = constrainNoticeCrop(0.2f..0.8f, left / 100f..right / 100f)
            assertTrue("out of bounds: $range", range.start >= 0 && range.endInclusive <= 1)
            assertTrue("minimum: $range", range.endInclusive - range.start >= 0.06f - 0.000001f)
        }
    }

    @Test fun refactoredPixelBoundsMatchEncoderAndStayInImage() {
        for (height in listOf(1, 2, 7, 255, 1080, 2400)) {
            for (left in 0..100) for (right in left..100) {
                val range = left / 100f..right / 100f
                val expectedStart = (range.start * height).roundToInt().coerceIn(0, height - 1)
                val expectedEnd = (range.endInclusive * height).roundToInt().coerceIn(expectedStart + 1, height)
                val bounds = noticeCropPixelBounds(range, height)
                assertEquals(expectedStart, bounds.firstY)
                assertEquals(expectedEnd, bounds.endYExclusive)
                assertTrue(bounds.height > 0)
                assertTrue(bounds.endYExclusive <= height)
            }
        }
    }
}
