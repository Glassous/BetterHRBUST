package com.glassous.betterhrbust.feature.timetable

import kotlin.math.abs
import java.time.LocalDate
import java.time.LocalDateTime

/** Geometry and target decisions shared by the rendered controls and drag handler. */
internal object TimetableInteractionPolicy {
    data class Point(val x: Float, val y: Float)
    data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width get() = (right - left).coerceAtLeast(0f)
        val height get() = (bottom - top).coerceAtLeast(0f)
        fun contains(p: Point) = p.x.isFinite() && p.y.isFinite() && p.x >= left && p.x < right &&
            p.y >= top && p.y < bottom
    }
    data class Row(val top: Float, val bottom: Float, val period: Int)
    data class Target(val day: Int, val period: Int)

    fun movableSource(isExam: Boolean, isMovedOut: Boolean, isCancelled: Boolean): Boolean =
        !isExam && !isMovedOut && !isCancelled

    fun showWeekendsForMove(tapMode: Boolean, dragging: Boolean): Boolean = tapMode || dragging

    fun movedEnough(start: Point, current: Point, threshold: Float): Boolean {
        if (!threshold.isFinite() || threshold < 0f || !start.x.isFinite() || !start.y.isFinite() ||
            !current.x.isFinite() || !current.y.isFinite()) return false
        val dx=current.x-start.x; val dy=current.y-start.y
        return dx*dx+dy*dy >= threshold*threshold
    }

    fun displayExamOnly(hasScopedExam: Boolean, hasProjectedExam: Boolean, lessonMode: Boolean): Boolean =
        if (lessonMode) hasScopedExam else hasProjectedExam

    /** Grid coordinates are half-open. Never turn an out-of-bounds drop into a real target. */
    fun target(finger: Point, grid: Rect, visible: Rect, days: List<Int>,
               rows: List<Row>, columnWidth: Float): Target? {
        if (!grid.contains(finger) || !visible.contains(finger) || columnWidth <= 0f ||
            !columnWidth.isFinite() || days.isEmpty()) return null
        val x = finger.x - grid.left; val y = finger.y - grid.top
        val day = days.getOrNull((x / columnWidth).toInt()) ?: return null
        val row = rows.firstOrNull { y >= it.top && y < it.bottom } ?: return null
        return Target(day, row.period)
    }

    /** Dwell targets are a dedicated strip above navigation, never the first or last day column. */
    fun weekDirection(finger: Point, strip: Rect, week: Int, maxWeek: Int): Int {
        if (!strip.contains(finger) || strip.width <= 0f) return 0
        val fraction = (finger.x - strip.left) / strip.width
        return when {
            fraction < .3f && week > 1 -> -1
            fraction >= .7f && week < maxWeek -> 1
            else -> 0
        }
    }

    /** Smooth, bounded auto-scroll in the grid's visible area; the dedicated week strip is excluded. */
    fun scrollStep(finger: Point, visible: Rect, zonePx: Float, maxStepPx: Float): Float {
        if (!visible.contains(finger) || zonePx <= 0 || maxStepPx <= 0) return 0f
        val zone = minOf(zonePx, visible.height * .25f)
        if (zone <= 0f) return 0f
        val up = ((visible.top + zone - finger.y) / zone).coerceIn(0f, 1f)
        val down = ((finger.y - (visible.bottom - zone)) / zone).coerceIn(0f, 1f)
        return (down * down - up * up) * maxStepPx
    }

    /** Place the compact drag preview away from the actual target and keep it in the content viewport. */
    fun preview(finger: Point, viewport: Rect, width: Float, height: Float, gap: Float): Point {
        var x = finger.x + gap
        if (x + width > viewport.right) x = finger.x - gap - width
        var y = finger.y - gap - height
        if (y < viewport.top) y = finger.y + gap
        return Point(x.coerceIn(viewport.left, maxOf(viewport.left, viewport.right-width)),
            y.coerceIn(viewport.top, maxOf(viewport.top, viewport.bottom-height)))
    }

    data class HeaderLayout(val modeWidth: Float, val actionWidth: Float, val stacked: Boolean)
    fun headerLayout(contentWidth: Float, fontScale: Float): HeaderLayout {
        val width = contentWidth.coerceAtLeast(0f)
        val mode = (width * .52f).coerceIn(minOf(154f, width), minOf(188f, width))
        val stacked = width < 276f || (width < 320f && fontScale > 1.65f)
        return if (stacked) HeaderLayout(width, width, true)
            else HeaderLayout(mode, (width-mode-8f).coerceAtLeast(0f), false)
    }

    fun dayStripScrollable(width: Float): Boolean = width < 7 * 48f + 6 * 2f

    /** Keep the selected date fully visible without resetting the user's own horizontal scroll. */
    fun dayStripScrollOffset(day: Int, scroll: Int, viewport: Int, cell: Int, spacing: Int, maxScroll: Int): Int {
        if (viewport <= 0 || cell <= 0) return 0
        val start = (day.coerceIn(1,7)-1) * (cell+spacing)
        val end = start+cell
        return (when {
            start < scroll -> start
            end > scroll+viewport -> end-viewport
            else -> scroll
        }).coerceIn(0,maxScroll.coerceAtLeast(0))
    }

    data class LessonPoint(val index: Int, val week: Int, val day: Int)
    /** The user can return to today explicitly; switching views otherwise keeps the browsing context. */
    fun lessonAtContext(entries: List<LessonPoint>, week: Int, day: Int, currentWeek: Int,
                        currentDay: Int, currentIndex: Int): Int {
        if (week == currentWeek && day == currentDay) return currentIndex
        if (entries.isEmpty()) return currentIndex
        val target = (week-1)*7 + day-1
        return entries.minWithOrNull(compareBy<LessonPoint> { abs((it.week-1)*7 + it.day-1 - target) }
            .thenBy { if ((it.week-1)*7 + it.day-1 >= target) 0 else 1 }
            .thenBy { it.index })!!.index
    }

    fun exactExamTime(expectedDate: LocalDate?, parsedDate: LocalDate?, start: LocalDateTime?, end: LocalDateTime?): Boolean =
        expectedDate != null && expectedDate == parsedDate && start != null && end != null &&
            start.toLocalDate() == parsedDate && end.toLocalDate() == parsedDate && end.isAfter(start)

    fun lessonReturnStepMillis(steps: Int): Int = when {
        steps <= 2 -> 240
        steps <= 5 -> 165
        steps <= 12 -> 115
        else -> 80
    }

    fun compactDeck(width: Float, height: Float, fontScale: Float): Boolean =
        width < 320f || height < 480f || fontScale >= 1.35f

    fun deckCardHeight(viewportHeight: Float): Float {
        val h = viewportHeight.coerceAtLeast(0f)
        val reserve = (h * .105f).coerceIn(minOf(28f, h * .12f), minOf(86f, h * .24f))
        return (h - reserve * 2).coerceIn(0f, 660f)
    }
}
