package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class CoverCropTest {
    @Test fun centerCropAndZoomKeepTheFocusInPlace() {
        val source = IntSize(400, 800)
        val frame = IntSize(400, 200)
        val initial = CoverCrop.centered(source, frame)
        assertEquals(Offset(0f, -300f), initial.origin)
        val focus = Offset(100f, 75f)
        val zoomed = initial.transform(source, frame, focus, Offset.Zero, 2f)
        assertEquals(focus - initial.origin, (focus - zoomed.origin) / zoomed.scale)
    }

    @Test fun draggingAndZoomingNeverExposeBlankEdges() {
        val frame = IntSize(702, 367)
        for (source in listOf(IntSize(500, 3000), IntSize(4096, 512), IntSize(1, 1))) {
            val initial = CoverCrop.centered(source, frame)
            for (delta in listOf(-10000f, 10000f)) {
                for (zoom in listOf(.01f, 1.5f, 50f)) {
                    val result = initial.transform(source, frame, Offset.Zero, Offset(delta, -delta), zoom)
                    assertTrue(result.scale in initial.scale..initial.scale * 6)
                    assertTrue(result.origin.x <= 0 && result.origin.y <= 0)
                    assertTrue(result.origin.x + source.width * result.scale >= frame.width - .001f)
                    assertTrue(result.origin.y + source.height * result.scale >= frame.height - .001f)
                }
            }
        }
    }
}
