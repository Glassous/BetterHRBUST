package com.glassous.betterhrbust.feature.timetable

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TimetableInteractionPolicyTest {
    private val grid = TimetableInteractionPolicy.Rect(50f, 120f, 350f, 470f)
    private val visible = TimetableInteractionPolicy.Rect(0f,140f,390f,400f)
    private val rows = listOf(TimetableInteractionPolicy.Row(0f, 100f,1),
        TimetableInteractionPolicy.Row(100f,150f,2), TimetableInteractionPolicy.Row(150f,350f,3))
    private val days = (1..5).toList()
    private val strip = TimetableInteractionPolicy.Rect(0f, 400f,390f,452f)

    @Test fun strictBoundsPreventFalseLastColumnDrop() {
        for (x in listOf(350f,351f,389f,500f)) {
            assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(x,245f),grid,visible,days,rows,60f))
        }
        assertEquals(TimetableInteractionPolicy.Target(5,2),
            TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(349.999f,245f),grid,visible,days,rows,60f))
        assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(49.99f,245f),grid,visible,days,rows,60f))
        assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(100f,470f),grid,
            TimetableInteractionPolicy.Rect(0f,0f,390f,700f),days,rows,60f))
    }

    @Test fun stickyHeaderAndDockNeverBecomeDropTargets() {
        for (y in listOf(120f,139.99f,400f,405f,451f)) {
            assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(100f,y),grid,visible,days,rows,60f))
        }
        assertEquals(TimetableInteractionPolicy.Target(1,1),
            TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(100f,140f),grid,visible,days,rows,60f))
    }

    @Test fun stationaryFingerRecomputesTargetWhenScrollingAndAcrossDifferentWeekRows() {
        val finger = TimetableInteractionPolicy.Point(130f, 245f)
        assertEquals(TimetableInteractionPolicy.Target(2,2),
            TimetableInteractionPolicy.target(finger,grid,visible,days,rows,60f))
        val scrolled = TimetableInteractionPolicy.Rect(50f,20f,350f,370f)
        assertEquals(TimetableInteractionPolicy.Target(2,3),
            TimetableInteractionPolicy.target(finger,scrolled,visible,days,rows,60f))
        val weekRows = listOf(TimetableInteractionPolicy.Row(0f,200f,1),TimetableInteractionPolicy.Row(200f,350f,2))
        assertEquals(TimetableInteractionPolicy.Target(2,1),
            TimetableInteractionPolicy.target(finger,grid,visible,days,weekRows,60f))
    }

    @Test fun noClampingIntoRowGapsAndNoInventedDay() {
        val withGap = listOf(TimetableInteractionPolicy.Row(0f,100f,1),TimetableInteractionPolicy.Row(120f,350f,2))
        assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(130f,230f),grid,visible,days,withGap,60f))
        assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(130f,230f),grid,visible,emptyList(),withGap,60f))
        assertNull(TimetableInteractionPolicy.target(TimetableInteractionPolicy.Point(Float.NaN,230f),grid,visible,days,rows,60f))
    }

    @Test fun weekChangeOnlyWithinItsDedicatedDwellStrip() {
        for (x in listOf(50f,65f,335f,349f)) {
            assertEquals(0,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(x,245f),strip,8,20))
        }
        assertEquals(-1,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(25f,420f),strip,8,20))
        assertEquals(1,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(365f,420f),strip,8,20))
        assertEquals(0,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(195f,420f),strip,8,20))
        assertEquals(0,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(25f,420f),strip,1,20))
        assertEquals(0,TimetableInteractionPolicy.weekDirection(TimetableInteractionPolicy.Point(365f,420f),strip,20,20))
    }

    @Test fun autoScrollIsClampedToVisibleGridAndChangesSmoothly() {
        assertEquals(0f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(200f,225f),visible,48f,10f),.001f)
        assertEquals(-10f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(200f,140f),visible,48f,10f),.001f)
        assertEquals(-2.5f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(200f,164f),visible,48f,10f),.001f)
        assertEquals(2.5f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(200f,376f),visible,48f,10f),.001f)
        assertEquals(0f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(200f,400f),visible,48f,10f),.001f)
        assertEquals(0f,TimetableInteractionPolicy.scrollStep(TimetableInteractionPolicy.Point(-1f,145f),visible,48f,10f),.001f)
    }

    @Test fun compactPreviewFitsViewportAndDoesNotSitUnderYourFinger() {
        for (finger in listOf(TimetableInteractionPolicy.Point(50f,140f), TimetableInteractionPolicy.Point(360f,390f),
            TimetableInteractionPolicy.Point(190f,220f))) {
            val p = TimetableInteractionPolicy.preview(finger,visible,140f,64f,12f)
            assertTrue(p.x >= visible.left && p.x+140 <= visible.right)
            assertTrue(p.y >= visible.top && p.y+64 <= visible.bottom)
            val previewRect = TimetableInteractionPolicy.Rect(p.x,p.y,p.x+140,p.y+64)
            assertFalse(previewRect.contains(finger))
        }
    }

    @Test fun headerNeverChangesAnchorWithTheModeOrReturnAvailability() {
        val phone = TimetableInteractionPolicy.headerLayout(358f,1f)
        val narrow = TimetableInteractionPolicy.headerLayout(288f,1.6f)
        assertFalse(phone.stacked)
        assertEquals(358f,phone.modeWidth+phone.actionWidth+8f,.01f)
        assertTrue(narrow.modeWidth >= 154f)
        assertTrue((narrow.modeWidth-10f)/3 >= 48f)
        assertEquals(288f,narrow.modeWidth+narrow.actionWidth+8f,.01f)
        assertTrue(TimetableInteractionPolicy.headerLayout(288f,2f).stacked)
        assertTrue(TimetableInteractionPolicy.headerLayout(260f,1f).stacked)
    }

    @Test fun dayStripScrollsOnlyWhenNeededAndKeepsTheNewSelectedDayVisible() {
        assertFalse(TimetableInteractionPolicy.dayStripScrollable(358f))
        assertTrue(TimetableInteractionPolicy.dayStripScrollable(288f))
        assertEquals(60,TimetableInteractionPolicy.dayStripScrollOffset(7,0,288,48,2,60))
        assertEquals(0,TimetableInteractionPolicy.dayStripScrollOffset(1,60,288,48,2,60))
        assertEquals(20,TimetableInteractionPolicy.dayStripScrollOffset(4,20,288,48,2,60))
    }

    @Test fun lessonSelectionRetainsBrowsingDateInsteadOfReturningToNowUnconditionally() {
        val points = listOf(TimetableInteractionPolicy.LessonPoint(0,1,2),
            TimetableInteractionPolicy.LessonPoint(1,8,2),TimetableInteractionPolicy.LessonPoint(2,8,4),
            TimetableInteractionPolicy.LessonPoint(3,8,4),TimetableInteractionPolicy.LessonPoint(4,10,1))
        assertEquals(2,TimetableInteractionPolicy.lessonAtContext(points,8,4,10,1,4))
        assertEquals(2,TimetableInteractionPolicy.lessonAtContext(points,8,3,10,1,4))
        assertEquals(4,TimetableInteractionPolicy.lessonAtContext(points,10,1,10,1,4))
        assertEquals(0,TimetableInteractionPolicy.lessonAtContext(emptyList(),1,7,10,1,0))
    }

    @Test fun lessonDeckFallsBackToScrollableCardWhereAStackCannotFit() {
        assertFalse(TimetableInteractionPolicy.compactDeck(390f,600f,1f))
        assertTrue(TimetableInteractionPolicy.compactDeck(320f,430f,1f))
        assertTrue(TimetableInteractionPolicy.compactDeck(390f,650f,1.6f))
        assertTrue(TimetableInteractionPolicy.compactDeck(800f,370f,1f))
        for (height in listOf(1f,120f,390f,480f,620f,900f)) {
            val card = TimetableInteractionPolicy.deckCardHeight(height)
            assertTrue(card>=0 && card<=height && card<=660f)
        }
    }

    @Test fun lessonReturnSpeedsUpWithoutSkippingAnimationBeyondFiveCards() {
        assertEquals(240, TimetableInteractionPolicy.lessonReturnStepMillis(1))
        assertEquals(165, TimetableInteractionPolicy.lessonReturnStepMillis(5))
        assertEquals(115, TimetableInteractionPolicy.lessonReturnStepMillis(6))
        assertEquals(115, TimetableInteractionPolicy.lessonReturnStepMillis(12))
        assertEquals(80, TimetableInteractionPolicy.lessonReturnStepMillis(38))
    }

    @Test fun uncertainExamTimeCanBeBrowsedButNotUsedAsCurrentLessonAnchor() {
        val date = java.time.LocalDate.of(2026,12,30)
        val start = date.atTime(15,30)
        val end = date.atTime(17,10)
        assertTrue(TimetableInteractionPolicy.exactExamTime(date,date,start,end))
        assertFalse(TimetableInteractionPolicy.exactExamTime(date,date,null,end))
        assertFalse(TimetableInteractionPolicy.exactExamTime(date,date,start,null))
        assertFalse(TimetableInteractionPolicy.exactExamTime(date,date,end,start))
        assertFalse(TimetableInteractionPolicy.exactExamTime(date,date,start,end.plusDays(1)))
        assertFalse(TimetableInteractionPolicy.exactExamTime(date.plusDays(1),date,start,end))
    }

    @Test fun emptyWeekendAvailableDuringMoveButLongPressWithoutMovementNeverDrops() {
        assertFalse(TimetableInteractionPolicy.showWeekendsForMove(false,false))
        assertTrue(TimetableInteractionPolicy.showWeekendsForMove(true,false))
        assertTrue(TimetableInteractionPolicy.showWeekendsForMove(false,true))
        val finger = TimetableInteractionPolicy.Point(200f,230f)
        assertFalse(TimetableInteractionPolicy.movedEnough(finger,finger,8f))
        assertFalse(TimetableInteractionPolicy.movedEnough(finger,TimetableInteractionPolicy.Point(204f,234f),8f))
        assertTrue(TimetableInteractionPolicy.movedEnough(finger,TimetableInteractionPolicy.Point(209f,230f),8f))
    }

    @Test fun onlyOrdinaryActiveCourseTypesMayBeMovedButExamsRemainDisplayable() {
        assertTrue(TimetableInteractionPolicy.movableSource(false,false,false))
        assertFalse(TimetableInteractionPolicy.movableSource(true,false,false))
        assertFalse(TimetableInteractionPolicy.movableSource(false,true,false))
        assertFalse(TimetableInteractionPolicy.movableSource(false,false,true))
        assertTrue(TimetableInteractionPolicy.displayExamOnly(true,true,false))
        assertTrue(TimetableInteractionPolicy.displayExamOnly(true,false,true))
        assertFalse(TimetableInteractionPolicy.displayExamOnly(true,false,false))
        assertFalse(TimetableInteractionPolicy.displayExamOnly(false,false,true))
    }

    @Test fun randomizedTargetsMatchRectanglesExactly() {
        val rng = Random(42)
        repeat(2000) {
            val p = TimetableInteractionPolicy.Point(rng.nextFloat()*460-30,rng.nextFloat()*420+80)
            val expected = if (!visible.contains(p)) null else days.firstNotNullOfOrNull { day ->
                rows.firstOrNull { row ->
                    TimetableInteractionPolicy.Rect(grid.left+(day-1)*60,grid.top+row.top,
                        grid.left+day*60,grid.top+row.bottom).contains(p)
                }?.let { TimetableInteractionPolicy.Target(day,it.period) }
            }
            assertEquals(expected,TimetableInteractionPolicy.target(p,grid,visible,days,rows,60f))
        }
    }
}
