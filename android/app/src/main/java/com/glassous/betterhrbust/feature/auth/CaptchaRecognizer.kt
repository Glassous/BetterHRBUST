package com.glassous.betterhrbust.feature.auth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.glassous.betterhrbust.core.network.VpnExpiredException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Base64
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 内嵌验证码识别器：用随 APK 打包的 tiny CNN（assets/captcha-cnn-v1.json）在本机识别 4 位数字。
 *
 * 与 Web（JS）/ Go 端按同一套 schema 解释执行，黄金向量测试保证三端一致。
 * 量化约定：权重 int8 对称量化，w = q * scale；bias 保持 float。
 * 预处理：L = round(0.299R + 0.587G + 0.114B)，x = (255 - L) / 255（墨迹为高值）。
 */
object CaptchaRecognizer {
    const val MAX_ATTEMPTS = 5
    const val MIN_CONFIDENCE = 0.6
    private const val ASSET = "captcha-cnn-v1.json"

    data class Result(val code: String, val confidence: Double)

    internal class Layer(
        val type: String,
        val `in`: Int,
        val out: Int,
        val k: Int,
        val count: Int,
        val scale: Double,
        val relu: Boolean,
        val w: ByteArray,
        val b: FloatArray
    )

    internal class Model(val width: Int, val height: Int, val classes: String, val layers: List<Layer>)

    @Volatile private var loaded: Model? = null

    private fun load(context: Context): Model {
        loaded?.let { return it }
        return synchronized(this) {
            loaded?.let { return@synchronized it }
            val json = context.assets.open(ASSET).bufferedReader().use { it.readText() }
            parse(json).also { loaded = it }
        }
    }

    /** 从模型 JSON 文本解析（与 Context 解耦，JVM 单元测试直接调，不污染单例缓存）。 */
    internal fun parse(json: String): Model {
        val root = Json.parseToJsonElement(json).jsonObject
        require(root["version"]?.jsonPrimitive?.intOrNull == 1) { "验证码识别模型版本不支持" }
        val input = root["input"]!!.jsonObject
        return Model(
            width = input["width"]!!.jsonPrimitive.int,
            height = input["height"]!!.jsonPrimitive.int,
            classes = root["classes"]!!.jsonPrimitive.contentOrNull ?: "0123456789",
            layers = root["layers"]!!.jsonArray.map { el -> parseLayer(el.jsonObject) }
        )
    }

    private fun parseLayer(o: JsonObject): Layer {
        val type = o["type"]!!.jsonPrimitive.contentOrNull!!
        val nIn = o["in"]?.jsonPrimitive?.intOrNull ?: 0
        val out = o["out"]?.jsonPrimitive?.intOrNull ?: 0
        val k = o["k"]?.jsonPrimitive?.intOrNull ?: 0
        val count = o["count"]?.jsonPrimitive?.intOrNull ?: 0
        val scale = o["scale"]?.jsonPrimitive?.doubleOrNull ?: 1.0
        val relu = o["relu"]?.jsonPrimitive?.booleanOrNull ?: false
        val wLen = when (type) {
            "conv" -> nIn * out * k * k
            "fc" -> nIn * out
            "heads" -> nIn * count * out
            else -> 0
        }
        val w = if (wLen == 0) ByteArray(0) else {
            val raw = Base64.getDecoder().decode(o["w_b64"]!!.jsonPrimitive.contentOrNull!!)
            require(raw.size == wLen) { "$type 权重长度不符：${raw.size} != $wLen" }
            raw
        }
        val bLen = when (type) { "conv", "fc" -> out; "heads" -> count * out; else -> 0 }
        val b = if (bLen == 0) FloatArray(0) else flattenBias(o["b"]!!, bLen, type)
        return Layer(type, nIn, out, k, count, scale, relu, w, b)
    }

    /** bias 在 schema 里统一是一维；若遇到嵌套数组（旧导出 (K,cout) 形状）按行展平。 */
    private fun flattenBias(el: JsonElement, expected: Int, type: String): FloatArray {
        val flat = FloatArray(expected)
        var i = 0
        fun walk(e: JsonElement) {
            when (e) {
                is JsonArray -> e.forEach { walk(it) }
                is JsonPrimitive -> {
                    require(i < expected) { "$type bias 长度不符" }
                    flat[i++] = e.float
                }
                else -> error("$type bias 格式错误")
            }
        }
        walk(el)
        require(i == expected) { "$type bias 长度不符：$i != $expected" }
        return flat
    }

    /** 从 RGB 像素算归一化输入（与 JS rgbaToInput / Go GrayToInput 位精确一致）。 */
    fun grayToInput(pixels: IntArray, width: Int, height: Int): FloatArray {
        val out = FloatArray(width * height)
        for (i in out.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val l = (0.299 * r + 0.587 * g + 0.114 * b).roundToInt()
            out[i] = (255 - l) / 255f
        }
        return out
    }

    /** 识别一张验证码图片的字节。置信度不足时 code 为空串。 */
    fun recognize(context: Context, bytes: ByteArray): Result {
        val m = load(context)
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("验证码图片解码失败")
        return try {
            recognizeBitmap(context, bmp)
        } finally {
            bmp.recycle()
        }
    }

    fun recognizeBitmap(context: Context, bmp: Bitmap): Result {
        val m = load(context)
        require(bmp.width == m.width && bmp.height == m.height) {
            "验证码尺寸不符：${bmp.width}×${bmp.height}，期望 ${m.width}×${m.height}"
        }
        val pixels = IntArray(m.width * m.height)
        bmp.getPixels(pixels, 0, m.width, 0, 0, m.width, m.height)
        val probs = forward(m, grayToInput(pixels, m.width, m.height))
        return decode(m, probs)
    }

    private class Tensor(val data: FloatArray, val c: Int, val h: Int, val w: Int)

    /** 按 schema 解释执行，返回每个头的 softmax 概率。 */
    internal fun forward(m: Model, x: FloatArray): Array<FloatArray> {
        var t = Tensor(x, 1, m.height, m.width)
        var flat: FloatArray? = null
        for (l in m.layers) {
            when (l.type) {
                "conv" -> t = convReLU(t, l)
                "pool" -> t = maxPool(t, l.k)
                "fc" -> {
                    val input = flat ?: t.data
                    flat = dense(input, l)
                }
                "heads" -> {
                    val f = flat!!
                    val probs = Array(l.count) { h ->
                        val logits = FloatArray(l.out) { o ->
                            var acc = 0.0
                            for (i in 0 until l.`in`) {
                                acc += l.w[i * l.count * l.out + h * l.out + o] * f[i]
                            }
                            (acc * l.scale + l.b[h * l.out + o]).toFloat()
                        }
                        softmax(logits)
                    }
                    return probs
                }
            }
        }
        error("模型缺少 heads 层")
    }

    private fun convReLU(t: Tensor, l: Layer): Tensor {
        val oh = t.h - l.k + 1
        val ow = t.w - l.k + 1
        val y = FloatArray(l.out * oh * ow)
        for (co in 0 until l.out) {
            val bias = l.b[co]
            val wBase = co * t.c * l.k * l.k
            for (oy in 0 until oh) {
                for (ox in 0 until ow) {
                    var acc = 0.0
                    var wi = wBase
                    for (ci in 0 until t.c) {
                        val xBase = ci * t.h * t.w + oy * t.w + ox
                        for (ky in 0 until l.k) {
                            val xr = xBase + ky * t.w
                            for (kx in 0 until l.k) {
                                acc += l.w[wi] * t.data[xr + kx]
                                wi++
                            }
                        }
                    }
                    y[co * oh * ow + oy * ow + ox] = max(0f, (acc * l.scale + bias).toFloat())
                }
            }
        }
        return Tensor(y, l.out, oh, ow)
    }

    private fun maxPool(t: Tensor, k: Int): Tensor {
        val oh = t.h / k
        val ow = t.w / k
        val y = FloatArray(t.c * oh * ow)
        for (c in 0 until t.c) {
            for (oy in 0 until oh) {
                for (ox in 0 until ow) {
                    var mx = Float.NEGATIVE_INFINITY
                    for (ky in 0 until k) {
                        val xr = c * t.h * t.w + (oy * k + ky) * t.w + ox * k
                        for (kx in 0 until k) {
                            val v = t.data[xr + kx]
                            if (v > mx) mx = v
                        }
                    }
                    y[c * oh * ow + oy * ow + ox] = mx
                }
            }
        }
        return Tensor(y, t.c, oh, ow)
    }

    private fun dense(x: FloatArray, l: Layer): FloatArray {
        val y = FloatArray(l.out)
        for (o in 0 until l.out) {
            var acc = 0.0
            for (i in 0 until l.`in`) {
                acc += l.w[i * l.out + o] * x[i]
            }
            val v = (acc * l.scale + l.b[o]).toFloat()
            y[o] = if (l.relu && v < 0) 0f else v
        }
        return y
    }

    private fun softmax(l: FloatArray): FloatArray {
        var mx = Float.NEGATIVE_INFINITY
        for (v in l) if (v > mx) mx = v
        val p = FloatArray(l.size)
        var sum = 0.0
        for (i in l.indices) {
            p[i] = exp((l[i] - mx).toDouble()).toFloat()
            sum += p[i]
        }
        for (i in p.indices) p[i] = (p[i] / sum).toFloat()
        return p
    }

    internal fun decode(m: Model, probs: Array<FloatArray>): Result {
        val code = StringBuilder(probs.size)
        var conf = 1.0
        for (p in probs) {
            var best = 0
            for (i in 1 until p.size) if (p[i] > p[best]) best = i
            val c = p[best].toDouble()
            if (c < MIN_CONFIDENCE) return Result("", c)
            if (best < m.classes.length) code.append(m.classes[best])
            if (c < conf) conf = c
        }
        return Result(code.toString(), conf)
    }

    data class RetryOutcome(
        val code: String?,
        val lastBytes: ByteArray?
    )

    /**
     * 最多尝试 MAX_ATTEMPTS 次拉取并识别验证码，每次由 verifyCaptcha 做服务端校验。
     * 不需要 AI 配置或 API Key；识别在本机完成。
     */
    suspend fun solveWithRetry(
        context: Context,
        fetchCaptcha: suspend () -> ByteArray,
        verifyCaptcha: suspend (String) -> Boolean = { true },
        shouldStop: () -> Boolean = { false },
        onImageReady: (ByteArray) -> Unit = {}
    ): RetryOutcome {
        var lastBytes: ByteArray? = null
        repeat(MAX_ATTEMPTS) {
            if (shouldStop()) return RetryOutcome(null, lastBytes)
            try {
                val bytes = fetchCaptcha()
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw java.io.IOException("验证码图片无效")
                try {
                    lastBytes = bytes
                    onImageReady(bytes)
                    if (shouldStop()) return RetryOutcome(null, lastBytes)
                    val code = recognizeBitmap(context, bmp).code
                    if (code.isNotEmpty() && verifyCaptcha(code)) {
                        return RetryOutcome(code, lastBytes)
                    }
                } finally {
                    bmp.recycle()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: VpnExpiredException) {
                throw e
            } catch (_: Exception) {
                // 失败计入重试上限，继续下一次尝试
            }
        }
        return RetryOutcome(null, lastBytes)
    }
}
