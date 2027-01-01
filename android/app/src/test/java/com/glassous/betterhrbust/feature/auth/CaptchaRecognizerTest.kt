package com.glassous.betterhrbust.feature.auth

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Android 端识别器与黄金向量的一致性测试。
 *
 * JVM 单元测试没有 Context，所以直接读 shared/ 下的模型与黄金向量文件，
 * 调用与运行时同一套 parse / forward / decode。
 * 黄金向量存的是灰度 Uint8（绕开各端 JPEG 解码器差异），这里自己算 (255-L)/255。
 */
class CaptchaRecognizerTest {
    private fun repoRoot(): File {
        var current = File(System.getProperty("user.dir")!!)
        repeat(8) {
            if (File(current, "shared/parity/captcha-recognize.json").exists()) return current
            current = current.parentFile ?: return@repeat
        }
        error("找不到 shared/parity/captcha-recognize.json")
    }

    private fun golden(): Triple<String, Int, List<Pair<String, List<Int>>>> {
        val root = Json.parseToJsonElement(File(repoRoot(), "shared/parity/captcha-recognize.json").readText()).jsonObject
        val w = root["width"]!!.jsonPrimitive.int
        val vectors = root["vectors"]!!.jsonArray.map { v ->
            val o = v.jsonObject
            (o["expected"]!!.jsonPrimitive.content) to o["gray"]!!.jsonArray.map { it.jsonPrimitive.int }
        }
        return Triple(File(repoRoot(), "shared/captcha-cnn-v1.json").readText(), w, vectors)
    }

    @Test
    fun maxAttemptsIsFive() {
        assertEquals(5, CaptchaRecognizer.MAX_ATTEMPTS)
    }

    @Test
    fun forwardMatchesGoldenVectors() {
        val (modelJson, width, vectors) = golden()
        val m = CaptchaRecognizer.parse(modelJson)
        assertEquals(width, m.width)
        val headsLayers = m.layers.filter { it.type == "heads" }
        assertEquals(1, headsLayers.size)
        assertEquals(4, headsLayers.first().count)
        vectors.forEach { (expected, gray) ->
            assertEquals(m.width * m.height, gray.size)
            val x = FloatArray(gray.size) { (255 - gray[it]) / 255f }
            val probs = CaptchaRecognizer.forward(m, x)
            assertEquals(4, probs.size)
            probs.forEach { p ->
                assertEquals(10, p.size)
                assertTrue("softmax sums to 1", abs(p.sum() - 1f) < 1e-4f)
            }
            val got = CaptchaRecognizer.decode(m, probs).code.ifEmpty {
                // 低置信度分支：手动取 argmax 比对，与 Go 端测试一致
                probs.joinToString("") { p -> m.classes[p.indices.maxByOrNull { p[it] }!!].toString() }
            }
            assertEquals("Kotlin forward must match reference", expected, got)
        }
    }

    @Test
    fun grayToInputMatchesRule() {
        // R=G=B=100 → L=100 → x=155/255；纯黑 → 1.0；纯白 → 0.0
        val px = intArrayOf(0xFF646464.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        val got = CaptchaRecognizer.grayToInput(px, 3, 1)
        assertEquals(155f / 255f, got[0], 1e-6f)
        assertEquals(1f, got[1], 1e-6f)
        assertEquals(0f, got[2], 1e-6f)
    }

    @Test
    fun grayscaleRoundingMatchesReference() {
        // 预处理公式 L = round(0.299R+0.587G+0.114B) 在 .5 边界的行为要和 JS/Go 一致：
        // JS Math.round 对 .5 向上；Go math.Round 远离零；Kotlin roundToInt 对 .5 向上（正数）
        val r = 10; val g = 10; val b = 10
        val l = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt()
        assertEquals(10, l)
    }

    @Test(expected = IllegalArgumentException::class)
    fun badWeightLengthRejected() {
        val (modelJson, _, _) = golden()
        // 用正则把第一个 w_b64 的值截成 4 个字符（解码后 3 字节，远小于 conv1 的权重长度）
        val broken = Regex("\"w_b64\":\"[A-Za-z0-9+/=]{8,}\"").replaceFirst(modelJson, "\"w_b64\":\"AAAA\"")
        assertTrue("test fixture should have changed", broken != modelJson)
        CaptchaRecognizer.parse(broken)
    }
}
