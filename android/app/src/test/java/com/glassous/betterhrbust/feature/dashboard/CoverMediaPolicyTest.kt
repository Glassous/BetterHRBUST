package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class CoverMediaPolicyTest {
    @Test fun kindAndPlaybackParsingDefaultsToLegacyStaticAndLoop() {
        assertEquals(CoverKind.STATIC, CoverKind.parse(null))
        assertEquals(CoverKind.STATIC, CoverKind.parse("unknown"))
        assertEquals(CoverKind.ANIMATED, CoverKind.parse("animated"))
        assertEquals(CoverKind.VIDEO, CoverKind.parse("VIDEO"))
        assertEquals(CoverPlayback.LOOP, CoverPlayback.parse(null))
        assertEquals(CoverPlayback.ONCE, CoverPlayback.parse("once"))
        assertEquals(CoverPlayback.LOOP, CoverPlayback.parse("bad"))
        assertEquals("播完停止", CoverPlayback.ONCE.label)
    }

    @Test fun mediaTypeDetectionFromMimeAndName() {
        assertEquals(CoverKind.VIDEO, CoverMediaPolicy.kindFromMime("video/mp4", null))
        assertEquals(CoverKind.VIDEO, CoverMediaPolicy.kindFromMime(null, "clip.MP4"))
        assertEquals(CoverKind.ANIMATED, CoverMediaPolicy.kindFromMime("image/gif", null))
        assertEquals(CoverKind.ANIMATED, CoverMediaPolicy.kindFromMime("image/webp", null))
        assertEquals(CoverKind.ANIMATED, CoverMediaPolicy.kindFromMime(null, "sticker.gif"))
        assertEquals(CoverKind.STATIC, CoverMediaPolicy.kindFromMime("image/jpeg", null))
        assertEquals(CoverKind.STATIC, CoverMediaPolicy.kindFromMime(null, "photo.png"))
        assertEquals("mp4", CoverMediaPolicy.extensionFor("video/mp4", null))
        assertEquals("gif", CoverMediaPolicy.extensionFor("image/gif", "a"))
        assertEquals("webp", CoverMediaPolicy.extensionFor("image/webp", "a"))
        assertEquals("png", CoverMediaPolicy.extensionFor(null, "photo.PNG"))
    }

    @Test fun sizeAndDurationLimitsAreEnforcedWithUserVisibleMessages() {
        assertNull(CoverMediaPolicy.validateSize(CoverKind.ANIMATED, CoverMediaPolicy.MAX_ANIMATED_BYTES))
        assertEquals(
            "动图文件不能超过 30MB",
            CoverMediaPolicy.validateSize(CoverKind.ANIMATED, CoverMediaPolicy.MAX_ANIMATED_BYTES + 1)
        )
        assertNull(CoverMediaPolicy.validateSize(CoverKind.VIDEO, CoverMediaPolicy.MAX_VIDEO_BYTES))
        assertEquals(
            "视频文件不能超过 100MB",
            CoverMediaPolicy.validateSize(CoverKind.VIDEO, CoverMediaPolicy.MAX_VIDEO_BYTES + 1)
        )
        assertNull(CoverMediaPolicy.validateSize(CoverKind.STATIC, Long.MAX_VALUE))
        assertNull(CoverMediaPolicy.validateVideoDuration(null))
        assertNull(CoverMediaPolicy.validateVideoDuration(60_000L))
        assertEquals("视频时长不能超过 60 秒", CoverMediaPolicy.validateVideoDuration(60_001L))
    }

    @Test fun cropSpecRoundTripsAndRejectsCorruption() {
        val crop = CoverCrop(1.5f, Offset(-12.5f, -40f))
        val frame = IntSize(1080, 1280)
        val spec = CoverCropSpec.from(crop, frame)
        val parsed = CoverCropSpec.parse(spec.encode())
        assertEquals(spec, parsed)
        assertEquals(crop, parsed!!.toCrop())
        assertEquals(frame, parsed.toFrame())
        assertNull(CoverCropSpec.parse(null))
        assertNull(CoverCropSpec.parse(""))
        assertNull(CoverCropSpec.parse("1,2,3,4"))
        assertNull(CoverCropSpec.parse("NaN,0,0,100,100"))
        assertNull(CoverCropSpec.parse("0,0,0,100,100"))
        assertNull(CoverCropSpec.parse("1,0,0,0,100"))
    }
}
