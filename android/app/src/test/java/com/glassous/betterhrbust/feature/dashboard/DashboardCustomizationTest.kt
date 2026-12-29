package com.glassous.betterhrbust.feature.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardCustomizationTest {

    @Test
    fun parseOrderReturnsDefaultWhenBlankOrNull() {
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder(null))
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder(""))
        assertEquals(DashboardCardId.DefaultOrder, DashboardCardId.parseOrder("   "))
    }

    @Test
    fun parseOrderPreservesSavedOrderDeduplicatesAndAppendsMissing() {
        val raw = "nekohub_bento, unknown_card, gpa_bento, nekohub_bento, campus_services_bento"
        val parsed = DashboardCardId.parseOrder(raw)
        assertEquals(DashboardCardId.entries.size, parsed.size)
        assertEquals(DashboardCardId.NEKOHUB, parsed[0])
        assertEquals(DashboardCardId.GPA, parsed[1])
        assertEquals(DashboardCardId.CAMPUS_SERVICES, parsed[2])
        assertEquals(DashboardCardId.entries.toSet(), parsed.toSet())
    }

    @Test
    fun serializeAndParseRoundTrip() {
        val reversed = DashboardCardId.DefaultOrder.reversed()
        val serialized = DashboardCardId.serializeOrder(reversed)
        assertEquals(reversed, DashboardCardId.parseOrder(serialized))
    }

    @Test
    fun moveByKeyReordersCardsAccurately() {
        val initial = listOf(
            DashboardCardId.GPA,
            DashboardCardId.WEEK,
            DashboardCardId.EXAM,
            DashboardCardId.PORTAL
        )
        val moved = DashboardCardId.moveByKey(initial, DashboardCardId.GPA.key, DashboardCardId.EXAM.key)
        assertEquals(
            listOf(
                DashboardCardId.WEEK,
                DashboardCardId.EXAM,
                DashboardCardId.GPA,
                DashboardCardId.PORTAL
            ),
            moved
        )
        assertEquals(initial, DashboardCardId.moveByKey(initial, "missing", DashboardCardId.GPA.key))
        assertEquals(initial, DashboardCardId.moveByKey(initial, DashboardCardId.GPA.key, DashboardCardId.GPA.key))
    }

    @Test
    fun headerHeightClampingAndRubberBandBounds() {
        assertEquals(DashboardHeaderHeightDefaults.MinExtraDp, DashboardHeaderHeightDefaults.clamp(-500f), 0.001f)
        assertEquals(DashboardHeaderHeightDefaults.MaxExtraDp, DashboardHeaderHeightDefaults.clamp(500f), 0.001f)
        assertEquals(-120f, DashboardHeaderHeightDefaults.clamp(-120f), 0.001f)
        assertEquals(42f, DashboardHeaderHeightDefaults.clamp(42f), 0.001f)

        val smallScreenMin = DashboardHeaderHeightDefaults.minExtraDpForScreen(600)
        assertEquals(-72f, smallScreenMin, 0.001f)
        val tallScreenMin = DashboardHeaderHeightDefaults.minExtraDpForScreen(900)
        assertEquals(DashboardHeaderHeightDefaults.MinExtraDp, tallScreenMin, 0.001f)

        val smallScreenCap = DashboardHeaderHeightDefaults.maxExtraDpForScreen(600)
        assertTrue(smallScreenCap in 48f..DashboardHeaderHeightDefaults.MaxExtraDp)

        val tallScreenCap = DashboardHeaderHeightDefaults.maxExtraDpForScreen(1000)
        assertEquals(DashboardHeaderHeightDefaults.MaxExtraDp, tallScreenCap, 0.001f)

        val overMax = DashboardHeaderHeightDefaults.withRubberBand(
            200f, minExtraDp = -120f, maxExtraDp = 112f, maxOvershootDp = 18f
        )
        assertTrue(overMax > 112f && overMax < 130f)

        val underMin = DashboardHeaderHeightDefaults.withRubberBand(
            -220f, minExtraDp = -120f, maxExtraDp = 112f, maxOvershootDp = 18f
        )
        assertTrue(underMin < -120f && underMin > -138f)

        assertFalse(DashboardHeaderHeightDefaults.isOutOfBounds(50f, minExtraDp = -120f, maxExtraDp = 112f))
        assertFalse(DashboardHeaderHeightDefaults.isOutOfBounds(-80f, minExtraDp = -120f, maxExtraDp = 112f))
        assertTrue(DashboardHeaderHeightDefaults.isOutOfBounds(-125f, minExtraDp = -120f, maxExtraDp = 112f))
        assertTrue(DashboardHeaderHeightDefaults.isOutOfBounds(115f, minExtraDp = -120f, maxExtraDp = 112f))
    }

    @Test
    fun hiddenItemsParseSerializeAndVisibilityQueries() {
        assertTrue(DashboardHiddenItems.parse(null).isEmpty())
        assertTrue(DashboardHiddenItems.parse("   ").isEmpty())

        val raw = "header_greeting, unknown_item, gpa_bento, header_courses, gpa_bento"
        val parsed = DashboardHiddenItems.parse(raw)
        assertEquals(
            setOf(
                DashboardHeaderItemId.GREETING.key,
                DashboardCardId.GPA.key,
                DashboardHeaderItemId.COURSES.key
            ),
            parsed
        )
        assertFalse(DashboardHiddenItems.isHeaderGreetingVisible(parsed))
        assertFalse(DashboardHiddenItems.isHeaderCoursesVisible(parsed))

        val serialized = DashboardHiddenItems.serialize(parsed)
        assertEquals(parsed, DashboardHiddenItems.parse(serialized))

        val libraryItems = DashboardHiddenItems.removedLibraryItems(parsed)
        assertEquals(
            listOf(
                DashboardLibraryItem.Header(DashboardHeaderItemId.GREETING),
                DashboardLibraryItem.Header(DashboardHeaderItemId.COURSES),
                DashboardLibraryItem.Card(DashboardCardId.GPA)
            ),
            libraryItems
        )
    }

    @Test
    fun moveToEndAndMoveToVisibleIndexBehaveCorrectly() {
        val initial = listOf(
            DashboardCardId.GPA,
            DashboardCardId.WEEK,
            DashboardCardId.EXAM,
            DashboardCardId.PORTAL
        )
        assertEquals(
            listOf(
                DashboardCardId.WEEK,
                DashboardCardId.EXAM,
                DashboardCardId.PORTAL,
                DashboardCardId.GPA
            ),
            DashboardCardId.moveToEnd(initial, DashboardCardId.GPA)
        )

        // 假设 WEEK 当前隐藏，可见卡片为 [EXAM, PORTAL]，将 GPA 拖入可见索引 1（EXAM 与 PORTAL 之间）
        val visibleWithoutGpa = listOf(DashboardCardId.EXAM, DashboardCardId.PORTAL)
        val insertedMiddle = DashboardCardId.moveToVisibleIndex(
            order = initial,
            cardId = DashboardCardId.GPA,
            visibleCardsWithoutCard = visibleWithoutGpa,
            targetVisibleIndex = 1
        )
        assertEquals(
            listOf(
                DashboardCardId.WEEK,
                DashboardCardId.EXAM,
                DashboardCardId.GPA,
                DashboardCardId.PORTAL
            ),
            insertedMiddle
        )

        // 空可见列表时插入到头部
        val insertedEmpty = DashboardCardId.moveToVisibleIndex(
            order = initial,
            cardId = DashboardCardId.PORTAL,
            visibleCardsWithoutCard = emptyList(),
            targetVisibleIndex = 0
        )
        assertEquals(DashboardCardId.PORTAL, insertedEmpty.first())
    }

    @Test
    fun replayRevealsHiddenNekoHubOnlyDuringGuide() {
        val order = listOf(DashboardCardId.GPA, DashboardCardId.NEKOHUB, DashboardCardId.NOTICE)
        val hidden = setOf(DashboardCardId.NEKOHUB.key)
        assertEquals(listOf(DashboardCardId.GPA),
            DashboardCardId.visibleOrder(order, hidden, hasLatestNotice = false, guideNekoHub = false))
        val duringGuide = DashboardCardId.visibleOrder(order, hidden, hasLatestNotice = false, guideNekoHub = true)
        assertEquals(listOf(DashboardCardId.GPA, DashboardCardId.NEKOHUB), duringGuide)
        assertEquals(2, DashboardCardId.nekoHubGridIndex(duringGuide))
        assertEquals(setOf(DashboardCardId.NEKOHUB.key), hidden)
        assertEquals(listOf(DashboardCardId.GPA),
            DashboardCardId.visibleOrder(order, hidden, hasLatestNotice = false, guideNekoHub = false))
    }

    @Test
    fun guideWithAllCardsHiddenUsesRealGridIndex() {
        val order = DashboardCardId.DefaultOrder.reversed()
        val hidden = order.map { it.key }.toSet()
        val duringGuide = DashboardCardId.visibleOrder(order, hidden, hasLatestNotice = true, guideNekoHub = true)
        assertEquals(listOf(DashboardCardId.NEKOHUB), duringGuide)
        assertEquals(1, DashboardCardId.nekoHubGridIndex(duringGuide))
        assertEquals(null, DashboardCardId.nekoHubGridIndex(emptyList()))
    }

    @Test
    fun guideDoesNotDuplicateOrReorderExistingNekoHub() {
        val order = listOf(DashboardCardId.NEKOHUB, DashboardCardId.WEEK, DashboardCardId.NOTICE)
        assertEquals(listOf(DashboardCardId.NEKOHUB, DashboardCardId.WEEK, DashboardCardId.NOTICE),
            DashboardCardId.visibleOrder(order, emptySet(), hasLatestNotice = true, guideNekoHub = true))
        assertEquals(1, DashboardCardId.nekoHubGridIndex(order))
    }
}
