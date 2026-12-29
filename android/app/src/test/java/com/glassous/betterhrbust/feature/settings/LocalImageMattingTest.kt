package com.glassous.betterhrbust.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class LocalImageMattingTest {
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    @Test
    fun removesSolidWhiteBackgroundAndPreservesWhiteInnerDetails() {
        val w = 96
        val h = 96
        val pixels = IntArray(w * h) { argb(255, 255, 255) }
        val cx = w / 2f
        val cy = h / 2f

        // 中心深蓝圆形角色 + 内部白色高光/眼睛（检验测地距离不会误删轮廓内部同色区域）
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = x - cx
                val dy = y - cy
                val d = sqrt(dx * dx + dy * dy)
                if (d <= 26f) {
                    pixels[y * w + x] = argb(40, 80, 175)
                }
                if (d <= 8f) {
                    pixels[y * w + x] = argb(255, 255, 255)
                }
            }
        }

        val outcome = LocalImageMatting.computeMattePixels(pixels, w, h, MattingStrength.BALANCED)
        val cornerAlpha = outcome.alpha[0].toInt() and 0xFF
        val ringAlpha = outcome.alpha[(h / 2) * w + (w / 2 + 16)].toInt() and 0xFF
        val innerWhiteAlpha = outcome.alpha[(h / 2) * w + (w / 2)].toInt() and 0xFF

        assertTrue("Corner background should be transparent, got $cornerAlpha", cornerAlpha < 16)
        assertTrue("Subject body should stay opaque, got $ringAlpha", ringAlpha > 235)
        assertTrue("Inner white detail inside contour should stay opaque, got $innerWhiteAlpha", innerWhiteAlpha > 220)
    }

    @Test
    fun removesGradientBackgroundAndProtectsBottomTouchingBust() {
        val w = 96
        val h = 96
        val pixels = IntArray(w * h)
        // 顶部浅天蓝到中部淡蓝渐变背景
        for (y in 0 until h) {
            val t = y.toFloat() / (h - 1)
            val r = (225 - 25 * t).toInt()
            val g = (238 - 18 * t).toInt()
            val b = (252 - 8 * t).toInt()
            for (x in 0 until w) {
                pixels[y * w + x] = argb(r, g, b)
            }
        }
        // 贴底部的暖橙色半身主体
        for (y in 26 until h) {
            for (x in 28 until 68) {
                pixels[y * w + x] = argb(218, 96, 48)
            }
        }

        val outcome = LocalImageMatting.computeMattePixels(pixels, w, h, MattingStrength.BALANCED)
        val topLeft = outcome.alpha[2 * w + 2].toInt() and 0xFF
        val topRight = outcome.alpha[2 * w + (w - 3)].toInt() and 0xFF
        val bustCenter = outcome.alpha[64 * w + 48].toInt() and 0xFF
        val bustBottom = outcome.alpha[(h - 3) * w + 48].toInt() and 0xFF

        assertTrue("Top-left gradient background should be removed, got $topLeft", topLeft < 20)
        assertTrue("Top-right gradient background should be removed, got $topRight", topRight < 20)
        assertTrue("Bust center should remain opaque, got $bustCenter", bustCenter > 235)
        assertTrue("Bottom-touching bust should not be eaten as background, got $bustBottom", bustBottom > 220)
    }

    @Test
    fun squareCropRoundTripAndBounds() {
        val crop = SquareCrop(zoom = 2.25f, x = 0.2f, y = 0.8f)
        val parsed = SquareCrop.parse(crop.encode())
        assertEquals(crop, parsed)

        val rect = crop.sourceRect(1000, 500)
        assertEquals(222, rect.width)
        assertEquals(222, rect.height)
        assertTrue(rect.left >= 0 && rect.right <= 1000)
        assertTrue(rect.top >= 0 && rect.bottom <= 500)
    }
}
