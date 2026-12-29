package com.glassous.betterhrbust.feature.settings

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 本地离线一键抠图强度档位：
 * - [SOFT]：保守保留主体细节（浅色发丝、复杂边缘）；
 * - [BALANCED]：默认均衡档，适用于大多数插画、表情包与人像；
 * - [STRONG]：加强去除阴影、渐变与闭合背景空隙。
 */
internal enum class MattingStrength(val label: String) {
    SOFT("柔和"),
    BALANCED("标准"),
    STRONG("强力")
}

internal data class MattingResult(
    val bitmap: Bitmap,
    val removedRatio: Float,
    val alreadyTransparent: Boolean
)

/**
 * 纯本地运行的一键主体抠图引擎（无网络请求、无 GMS / 云端模型依赖）：
 * 1. CIE Lab 感知色彩空间转换 + Sobel 轮廓梯度提取；
 * 2. 边缘多聚类背景建模（降低底边权重以保护贴底半身像/头像主体）；
 * 3. 多源边缘感知测地距离（优先队列 Dijkstra），顺畅穿透渐变背景并在真实轮廓处截断，
 *    避免误删主体内部与背景同色的区域（如白底动漫人物的白眼/白衣）；
 * 4. 连通域去噪 + 闭合背景空隙识别；
 * 5. O(N) 引导滤波（Fast Guided Filter）边缘柔化 + 半透明边缘溢色去边（Color Decontamination）。
 */
internal object LocalImageMatting {
    private const val WORK_MAX_EDGE = 360

    suspend fun removeBackground(
        source: Bitmap,
        strength: MattingStrength = MattingStrength.BALANCED
    ): MattingResult = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        require(w > 0 && h > 0)

        val srcArgb = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val origPixels = IntArray(w * h)
        srcArgb.getPixels(origPixels, 0, w, 0, 0, w, h)
        if (srcArgb !== source) srcArgb.recycle()

        // 若原图本身已有明显透明区域，直接返回副本提示用户
        val existingTransparent = countTransparentPixels(origPixels)
        if (existingTransparent.toFloat() / origPixels.size > 0.03f) {
            val copy = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            copy.setPixels(origPixels, 0, w, 0, 0, w, h)
            return@withContext MattingResult(
                bitmap = copy,
                removedRatio = existingTransparent.toFloat() / origPixels.size,
                alreadyTransparent = true
            )
        }

        // 缩放到工作分辨率计算精细蒙版
        val maxEdge = max(w, h)
        val scale = if (maxEdge > WORK_MAX_EDGE) WORK_MAX_EDGE.toFloat() / maxEdge else 1f
        val workW = (w * scale).roundToInt().coerceAtLeast(16)
        val workH = (h * scale).roundToInt().coerceAtLeast(16)
        val workPixels = if (workW == w && workH == h) {
            origPixels
        } else {
            val scaled = Bitmap.createScaledBitmap(source, workW, workH, true)
            val buf = IntArray(workW * workH)
            scaled.getPixels(buf, 0, workW, 0, 0, workW, workH)
            if (scaled !== source) scaled.recycle()
            buf
        }

        val outcome = computeMattePixels(workPixels, workW, workH, strength)
        val fullAlpha = if (workW == w && workH == h) {
            outcome.alpha
        } else {
            upsampleAlphaBilinear(outcome.alpha, workW, workH, w, h)
        }

        val outPixels = applyAlphaAndDecontaminate(
            origPixels = origPixels,
            alpha = fullAlpha,
            bgRgb = outcome.dominantBgRgb
        )

        val removedCount = fullAlpha.count { (it.toInt() and 0xFF) < 16 }
        val resultBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        resultBitmap.setPixels(outPixels, 0, w, 0, 0, w, h)
        MattingResult(
            bitmap = resultBitmap,
            removedRatio = removedCount.toFloat() / fullAlpha.size,
            alreadyTransparent = false
        )
    }

    internal data class MatteOutcome(
        val alpha: ByteArray,
        val dominantBgRgb: IntArray // [r, g, b]
    )

    internal fun countTransparentPixels(pixels: IntArray): Int {
        var count = 0
        for (p in pixels) {
            if ((p ushr 24) < 245) count++
        }
        return count
    }

    /**
     * 纯数组核心实现，便于在 JVM 单元测试中直接验证各种背景和边界场景。
     */
    internal fun computeMattePixels(
        pixels: IntArray,
        w: Int,
        h: Int,
        strength: MattingStrength = MattingStrength.BALANCED
    ): MatteOutcome {
        val n = w * h
        val lArr = FloatArray(n)
        val aArr = FloatArray(n)
        val bArr = FloatArray(n)
        val gray = FloatArray(n)

        for (i in 0 until n) {
            val p = pixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            gray[i] = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            rgbToLab(r, g, b, lArr, aArr, bArr, i)
        }

        // 1. 计算 CIE Lab Sobel 边缘梯度
        val grad = computeLabGradient(lArr, aArr, bArr, w, h)

        // 2. 从四条边采集背景样本并做确定性 K-means 聚类（顶/左/右边高权重，底边低权重保护半身主体）
        val borderClusters = buildBorderClusters(pixels, lArr, aArr, bArr, w, h)
        val bgDist = FloatArray(n)
        for (i in 0 until n) {
            var best = Float.MAX_VALUE
            for (c in 0 until borderClusters.count) {
                val d = labDist(
                    lArr[i], aArr[i], bArr[i],
                    borderClusters.l[c], borderClusters.a[c], borderClusters.b[c]
                )
                if (d < best) best = d
            }
            bgDist[i] = best
        }

        // 3. 多源边缘感知测地距离（Dijkstra）
        val (edgeWeight, seedDistLimit, geoScale) = when (strength) {
            MattingStrength.SOFT -> Triple(2.6f, 20f, 0.78f)
            MattingStrength.BALANCED -> Triple(2.0f, 26f, 1.0f)
            MattingStrength.STRONG -> Triple(1.45f, 34f, 1.32f)
        }

        val geo = computeGeodesicDistance(
            lArr = lArr,
            aArr = aArr,
            bArr = bArr,
            grad = grad,
            bgDist = bgDist,
            w = w,
            h = h,
            edgeWeight = edgeWeight,
            seedDistLimit = seedDistLimit
        )

        // 4. 自适应阈值划分前景/背景（结合中心先验与测地距离分布）
        val geoThreshold = estimateGeoThreshold(geo, w, h, geoScale)
        val fgMask = BooleanArray(n)
        for (i in 0 until n) {
            fgMask[i] = geo[i] >= geoThreshold
        }

        // 5. 安全校验：若前景占比异常过小（<3%），尝试基于中心区域放宽阈值重算
        val initialFgCount = fgMask.count { it }
        if (initialFgCount < n * 0.03f) {
            val fallbackThresh = estimatePercentileThreshold(geo, 0.45f)
            for (i in 0 until n) {
                fgMask[i] = geo[i] >= fallbackThresh
            }
        }

        // 6. 强力模式下（或大块与背景色高度一致的内部空隙）挖除闭合背景孔洞
        punchEnclosedBackgroundHoles(fgMask, bgDist, grad, w, h, strength, borderClusters)

        // 7. 边缘保护形态学平滑 + 保留主前景连通域（去除背景零星噪点）
        smoothMask(fgMask, bgDist, w, h)
        keepSignificantComponents(fgMask, w, h)

        // 8. 基于测地距离与局部边界生成初始软蒙版，再用 Fast Guided Filter 对齐主体真实边缘
        val softMask = FloatArray(n)
        val band = (geoThreshold * 0.22f).coerceAtLeast(8f)
        for (i in 0 until n) {
            softMask[i] = if (fgMask[i]) {
                val margin = ((geo[i] - geoThreshold) / band).coerceIn(0f, 1f)
                0.55f + 0.45f * margin
            } else {
                val margin = ((geoThreshold - geo[i]) / band).coerceIn(0f, 1f)
                (1f - margin) * 0.35f
            }
        }

        val guided = fastGuidedFilter(
            guide = gray,
            src = softMask,
            w = w,
            h = h,
            radius = 3,
            eps = 0.0045f
        )

        // 锐化主体内部与纯背景区域，同时保留 1.5~2px 柔和抗锯齿边缘
        val alpha = ByteArray(n)
        for (i in 0 until n) {
            val v = guided[i]
            val refined = when {
                v <= 0.16f -> 0f
                v >= 0.84f -> 1f
                else -> smoothstep(0.16f, 0.84f, v)
            }
            alpha[i] = (refined * 255f).roundToInt().coerceIn(0, 255).toByte()
        }

        return MatteOutcome(alpha = alpha, dominantBgRgb = borderClusters.dominantRgb)
    }

    internal fun applyAlphaAndDecontaminate(
        origPixels: IntArray,
        alpha: ByteArray,
        bgRgb: IntArray
    ): IntArray {
        val out = IntArray(origPixels.size)
        val bgR = bgRgb[0].toFloat()
        val bgG = bgRgb[1].toFloat()
        val bgB = bgRgb[2].toFloat()

        for (i in origPixels.indices) {
            val aInt = alpha[i].toInt() and 0xFF
            if (aInt <= 2) {
                out[i] = 0
                continue
            }
            val p = origPixels[i]
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            if (aInt >= 248) {
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            } else {
                // 边缘溢色去边：从半透明像素中减去背景色贡献，消除深色背景下的白边/彩边
                val a = aInt / 255f
                val denom = max(a, 0.25f)
                val blend = 0.68f * (1f - a)
                val dr = ((r - (1f - a) * bgR) / denom).coerceIn(0f, 255f)
                val dg = ((g - (1f - a) * bgG) / denom).coerceIn(0f, 255f)
                val db = ((b - (1f - a) * bgB) / denom).coerceIn(0f, 255f)
                val fr = (r * (1f - blend) + dr * blend).roundToInt().coerceIn(0, 255)
                val fg = (g * (1f - blend) + dg * blend).roundToInt().coerceIn(0, 255)
                val fb = (b * (1f - blend) + db * blend).roundToInt().coerceIn(0, 255)
                out[i] = (aInt shl 24) or (fr shl 16) or (fg shl 8) or fb
            }
        }
        return out
    }

    private fun upsampleAlphaBilinear(
        src: ByteArray,
        sw: Int,
        sh: Int,
        dw: Int,
        dh: Int
    ): ByteArray {
        val dst = ByteArray(dw * dh)
        val scaleX = sw.toFloat() / dw
        val scaleY = sh.toFloat() / dh
        for (y in 0 until dh) {
            val fy = (y + 0.5f) * scaleY - 0.5f
            val y0 = fy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceIn(0, sh - 1)
            val wy = (fy - y0).coerceIn(0f, 1f)
            val row0 = y0 * sw
            val row1 = y1 * sw
            val dstRow = y * dw
            for (x in 0 until dw) {
                val fx = (x + 0.5f) * scaleX - 0.5f
                val x0 = fx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceIn(0, sw - 1)
                val wx = (fx - x0).coerceIn(0f, 1f)
                val v00 = src[row0 + x0].toInt() and 0xFF
                val v10 = src[row0 + x1].toInt() and 0xFF
                val v01 = src[row1 + x0].toInt() and 0xFF
                val v11 = src[row1 + x1].toInt() and 0xFF
                val top = v00 + (v10 - v00) * wx
                val bot = v01 + (v11 - v01) * wx
                val v = (top + (bot - top) * wy).roundToInt().coerceIn(0, 255)
                dst[dstRow + x] = v.toByte()
            }
        }
        return dst
    }

    private class BorderClusters(
        val count: Int,
        val l: FloatArray,
        val a: FloatArray,
        val b: FloatArray,
        val dominantRgb: IntArray,
        val dominantChromaticity: Float
    )

    private fun buildBorderClusters(
        pixels: IntArray,
        lArr: FloatArray,
        aArr: FloatArray,
        bArr: FloatArray,
        w: Int,
        h: Int
    ): BorderClusters {
        val sampleIdx = IntArray(min(600, (w + h) * 3))
        val sampleWeight = FloatArray(sampleIdx.size)
        var count = 0
        fun addSample(x: Int, y: Int, weight: Float) {
            if (count >= sampleIdx.size) return
            sampleIdx[count] = y * w + x
            sampleWeight[count] = weight
            count++
        }

        val stepX = max(1, w / 64)
        val stepY = max(1, h / 64)
        // 顶边与左右两边权重更高（半身头像/角色通常贴底边）
        var x = 0
        while (x < w) {
            addSample(x, 0, 2.2f)
            if (h > 3) addSample(x, 2, 1.4f)
            addSample(x, h - 1, 0.7f)
            x += stepX
        }
        var y = 0
        while (y < h) {
            addSample(0, y, 2.0f)
            addSample(w - 1, y, 2.0f)
            if (w > 3) {
                addSample(2, y, 1.2f)
                addSample(w - 3, y, 1.2f)
            }
            y += stepY
        }

        val k = 4
        val cL = FloatArray(k)
        val cA = FloatArray(k)
        val cB = FloatArray(k)
        val initCoords = intArrayOf(
            0,
            w - 1,
            (h / 3) * w,
            (h / 3) * w + (w - 1)
        )
        for (c in 0 until k) {
            val idx = initCoords[c].coerceIn(0, w * h - 1)
            cL[c] = lArr[idx]
            cA[c] = aArr[idx]
            cB[c] = bArr[idx]
        }

        val assign = IntArray(count)
        val sumW = FloatArray(k)
        val sumL = FloatArray(k)
        val sumA = FloatArray(k)
        val sumB = FloatArray(k)
        repeat(8) {
            sumW.fill(0f)
            sumL.fill(0f)
            sumA.fill(0f)
            sumB.fill(0f)
            for (s in 0 until count) {
                val idx = sampleIdx[s]
                var bestC = 0
                var bestD = Float.MAX_VALUE
                for (c in 0 until k) {
                    val d = labDist(lArr[idx], aArr[idx], bArr[idx], cL[c], cA[c], cB[c])
                    if (d < bestD) {
                        bestD = d
                        bestC = c
                    }
                }
                assign[s] = bestC
                val wt = sampleWeight[s]
                sumW[bestC] += wt
                sumL[bestC] += lArr[idx] * wt
                sumA[bestC] += aArr[idx] * wt
                sumB[bestC] += bArr[idx] * wt
            }
            for (c in 0 until k) {
                if (sumW[c] > 0f) {
                    cL[c] = sumL[c] / sumW[c]
                    cA[c] = sumA[c] / sumW[c]
                    cB[c] = sumB[c] / sumW[c]
                }
            }
        }

        val totalW = sumW.sum().coerceAtLeast(1f)
        var domC = 0
        for (c in 1 until k) {
            if (sumW[c] > sumW[domC]) domC = c
        }

        // 计算主背景簇的平均 RGB（供边缘溢色去边使用）
        var rAcc = 0f
        var gAcc = 0f
        var bAcc = 0f
        var domWAcc = 0f
        for (s in 0 until count) {
            if (assign[s] == domC) {
                val p = pixels[sampleIdx[s]]
                val wt = sampleWeight[s]
                rAcc += ((p ushr 16) and 0xFF) * wt
                gAcc += ((p ushr 8) and 0xFF) * wt
                bAcc += (p and 0xFF) * wt
                domWAcc += wt
            }
        }
        val domRgb = if (domWAcc > 0f) {
            intArrayOf(
                (rAcc / domWAcc).roundToInt().coerceIn(0, 255),
                (gAcc / domWAcc).roundToInt().coerceIn(0, 255),
                (bAcc / domWAcc).roundToInt().coerceIn(0, 255)
            )
        } else {
            val p = pixels[0]
            intArrayOf((p ushr 16) and 0xFF, (p ushr 8) and 0xFF, p and 0xFF)
        }

        // 仅保留占比 >= 10% 的有效背景簇（避免边缘局部贴边的主体颜色混入背景模型）
        val keepL = FloatArray(k)
        val keepA = FloatArray(k)
        val keepB = FloatArray(k)
        var kept = 0
        for (c in 0 until k) {
            if (c == domC || sumW[c] / totalW >= 0.10f) {
                keepL[kept] = cL[c]
                keepA[kept] = cA[c]
                keepB[kept] = cB[c]
                kept++
            }
        }
        val domChroma = sqrt(cA[domC] * cA[domC] + cB[domC] * cB[domC])
        return BorderClusters(kept, keepL, keepA, keepB, domRgb, domChroma)
    }

    private fun computeLabGradient(
        lArr: FloatArray,
        aArr: FloatArray,
        bArr: FloatArray,
        w: Int,
        h: Int
    ): FloatArray {
        val grad = FloatArray(w * h)
        for (y in 1 until h - 1) {
            val row = y * w
            val up = row - w
            val dn = row + w
            for (x in 1 until w - 1) {
                val idx = row + x
                val gxL = (lArr[up + x + 1] + 2f * lArr[row + x + 1] + lArr[dn + x + 1]) -
                    (lArr[up + x - 1] + 2f * lArr[row + x - 1] + lArr[dn + x - 1])
                val gyL = (lArr[dn + x - 1] + 2f * lArr[dn + x] + lArr[dn + x + 1]) -
                    (lArr[up + x - 1] + 2f * lArr[up + x] + lArr[up + x + 1])

                val gxA = (aArr[row + x + 1] - aArr[row + x - 1]) * 2f
                val gyA = (aArr[dn + x] - aArr[up + x]) * 2f
                val gxB = (bArr[row + x + 1] - bArr[row + x - 1]) * 2f
                val gyB = (bArr[dn + x] - bArr[up + x]) * 2f

                val gL = sqrt(gxL * gxL + gyL * gyL) * 0.25f
                val gC = sqrt(gxA * gxA + gyA * gyA + gxB * gxB + gyB * gyB) * 0.35f
                grad[idx] = gL + gC
            }
        }
        return grad
    }

    private fun computeGeodesicDistance(
        lArr: FloatArray,
        aArr: FloatArray,
        bArr: FloatArray,
        grad: FloatArray,
        bgDist: FloatArray,
        w: Int,
        h: Int,
        edgeWeight: Float,
        seedDistLimit: Float
    ): FloatArray {
        val n = w * h
        val dist = FloatArray(n) { Float.MAX_VALUE }
        val heap = FloatMinHeap(n)

        fun trySeed(idx: Int, limit: Float) {
            val d = bgDist[idx]
            if (d <= limit) {
                val initCost = d * 0.25f
                if (initCost < dist[idx]) {
                    dist[idx] = initCost
                    heap.push(idx, initCost)
                }
            }
        }

        for (x in 0 until w) {
            trySeed(x, seedDistLimit) // 顶边
            trySeed((h - 1) * w + x, seedDistLimit * 0.72f) // 底边更保守，保护贴底半身像
        }
        for (y in 0 until h) {
            trySeed(y * w, seedDistLimit) // 左边
            trySeed(y * w + (w - 1), seedDistLimit) // 右边
        }
        // 兜底：若边缘极度复杂未命中种子，取上边左右角中背景距离较小者作为种子
        if (heap.isEmpty()) {
            val corners = intArrayOf(0, w - 1, (h - 1) * w, n - 1)
            for (c in corners) {
                dist[c] = 0f
                heap.push(c, 0f)
            }
        }

        val dx = intArrayOf(-1, 1, 0, 0, -1, 1, -1, 1)
        val dy = intArrayOf(0, 0, -1, 1, -1, -1, 1, 1)
        val stepMul = floatArrayOf(1f, 1f, 1f, 1f, 1.414f, 1.414f, 1.414f, 1.414f)

        while (!heap.isEmpty()) {
            val u = heap.popNode()
            val du = heap.lastPoppedKey
            if (du > dist[u] + 1e-4f) continue

            val ux = u % w
            val uy = u / w
            val ul = lArr[u]
            val ua = aArr[u]
            val ub = bArr[u]

            for (dir in 0 until 8) {
                val vx = ux + dx[dir]
                val vy = uy + dy[dir]
                if (vx < 0 || vx >= w || vy < 0 || vy >= h) continue
                val v = vy * w + vx
                val colorStep = labDist(ul, ua, ub, lArr[v], aArr[v], bArr[v])
                val edgeCost = grad[v] * edgeWeight
                val bgPenalty = bgDist[v] * 0.16f
                // 低对比度渐变区域近乎零代价穿过；轮廓边界处代价陡增
                val incremental = (colorStep * 1.1f + edgeCost + bgPenalty) * stepMul[dir]
                val next = du + incremental
                if (next < dist[v]) {
                    dist[v] = next
                    heap.push(v, next)
                }
            }
        }
        return dist
    }

    private fun estimateGeoThreshold(
        geo: FloatArray,
        w: Int,
        h: Int,
        geoScale: Float
    ): Float {
        // 采样中心主体区域（中心 44% 区域）与边缘区域测地距离分布
        val x0 = (w * 0.28f).toInt()
        val x1 = (w * 0.72f).toInt().coerceAtLeast(x0 + 1)
        val y0 = (h * 0.22f).toInt()
        val y1 = (h * 0.78f).toInt().coerceAtLeast(y0 + 1)
        val centerSamples = FloatArray((x1 - x0) * (y1 - y0))
        var ci = 0
        for (y in y0 until y1) {
            val row = y * w
            for (x in x0 until x1) {
                centerSamples[ci++] = geo[row + x]
            }
        }
        centerSamples.sort()
        val centerMedian = centerSamples[centerSamples.size / 2]
        val centerP75 = centerSamples[(centerSamples.size * 3) / 4]

        // 计算 Otsu 风格双峰切分点，并约束在合理感知区间内
        val maxVal = min(centerP75 * 1.5f, 360f).coerceAtLeast(50f)
        val bins = 64
        val hist = IntArray(bins)
        val total = geo.size
        for (v in geo) {
            val b = ((v / maxVal) * (bins - 1)).toInt().coerceIn(0, bins - 1)
            hist[b]++
        }
        var sumAll = 0.0
        for (b in 0 until bins) sumAll += b * hist[b].toDouble()
        var wB = 0
        var sumB = 0.0
        var maxVar = -1.0
        var bestBin = bins / 3
        for (b in 0 until bins - 1) {
            wB += hist[b]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += b * hist[b].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val between = wB.toDouble() * wF.toDouble() * diff * diff
            if (between > maxVar) {
                maxVar = between
                bestBin = b
            }
        }
        val otsu = (bestBin + 0.5f) / bins * maxVal
        val blended = if (centerMedian > 45f) {
            min(otsu, centerMedian * 0.62f)
        } else {
            otsu
        }
        return (blended * geoScale).coerceIn(22f, 190f)
    }

    private fun estimatePercentileThreshold(values: FloatArray, percentile: Float): Float {
        val copy = values.copyOf()
        copy.sort()
        val idx = (copy.size * percentile).toInt().coerceIn(0, copy.size - 1)
        return copy[idx].coerceAtLeast(10f)
    }

    private fun punchEnclosedBackgroundHoles(
        fgMask: BooleanArray,
        bgDist: FloatArray,
        grad: FloatArray,
        w: Int,
        h: Int,
        strength: MattingStrength,
        clusters: BorderClusters
    ) {
        if (strength == MattingStrength.SOFT) return
        val n = w * h
        // 非白色/有色背景可较积极挖除闭合孔洞；纯白/浅灰背景在标准模式下不挖除内部闭合区，
        // 避免误挖角色眼睛、白衣或高光，仅在强力模式下按需清理大块闭合背景。
        val chromaticBg = clusters.dominantChromaticity > 10f
        if (!chromaticBg && strength != MattingStrength.STRONG) return
        val distThresh = when {
            strength == MattingStrength.STRONG && chromaticBg -> 16f
            strength == MattingStrength.STRONG -> 9f
            else -> 11f
        }
        val minHolePixels = if (chromaticBg) (n * 0.004f).toInt().coerceAtLeast(24)
        else (n * 0.025f).toInt().coerceAtLeast(96)

        val visited = BooleanArray(n)
        val queue = IntArray(n)
        val comp = IntArray(n)

        for (start in 0 until n) {
            if (!fgMask[start] || visited[start]) continue
            if (bgDist[start] > distThresh || grad[start] > 14f) continue
            var head = 0
            var tail = 0
            queue[tail++] = start
            visited[start] = true
            var compLen = 0
            var distSum = 0f

            while (head < tail) {
                val u = queue[head++]
                comp[compLen++] = u
                distSum += bgDist[u]
                val ux = u % w
                val uy = u / w
                if (ux > 0) {
                    val v = u - 1
                    if (fgMask[v] && !visited[v] && bgDist[v] <= distThresh) {
                        visited[v] = true; queue[tail++] = v
                    }
                }
                if (ux + 1 < w) {
                    val v = u + 1
                    if (fgMask[v] && !visited[v] && bgDist[v] <= distThresh) {
                        visited[v] = true; queue[tail++] = v
                    }
                }
                if (uy > 0) {
                    val v = u - w
                    if (fgMask[v] && !visited[v] && bgDist[v] <= distThresh) {
                        visited[v] = true; queue[tail++] = v
                    }
                }
                if (uy + 1 < h) {
                    val v = u + w
                    if (fgMask[v] && !visited[v] && bgDist[v] <= distThresh) {
                        visited[v] = true; queue[tail++] = v
                    }
                }
            }

            if (compLen >= minHolePixels && distSum / compLen <= distThresh * 0.72f) {
                for (k in 0 until compLen) {
                    fgMask[comp[k]] = false
                }
            }
        }
    }

    private fun smoothMask(fgMask: BooleanArray, bgDist: FloatArray, w: Int, h: Int) {
        val next = fgMask.copyOf()
        repeat(2) {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    var fgNeighbors = 0
                    for (dy in -1..1) {
                        val nr = (y + dy) * w
                        for (dx in -1..1) {
                            if (dx == 0 && dy == 0) continue
                            if (fgMask[nr + x + dx]) fgNeighbors++
                        }
                    }
                    next[idx] = when {
                        fgNeighbors >= 6 -> true
                        fgNeighbors <= 2 -> false
                        else -> fgMask[idx]
                    }
                }
            }
            next.copyInto(fgMask)
        }
        // 清理最外圈 1px 残留的孤立背景色像素
        for (x in 0 until w) {
            if (bgDist[x] < 12f) fgMask[x] = false
        }
    }

    private fun keepSignificantComponents(fgMask: BooleanArray, w: Int, h: Int) {
        val n = w * h
        val labels = IntArray(n)
        val queue = IntArray(n)
        val sizes = ArrayList<Int>(16)
        sizes.add(0) // label 0 unused
        var nextLabel = 1
        var maxSize = 0

        for (start in 0 until n) {
            if (!fgMask[start] || labels[start] != 0) continue
            val label = nextLabel++
            var head = 0
            var tail = 0
            queue[tail++] = start
            labels[start] = label
            while (head < tail) {
                val u = queue[head++]
                val ux = u % w
                val uy = u / w
                if (ux > 0) {
                    val v = u - 1
                    if (fgMask[v] && labels[v] == 0) { labels[v] = label; queue[tail++] = v }
                }
                if (ux + 1 < w) {
                    val v = u + 1
                    if (fgMask[v] && labels[v] == 0) { labels[v] = label; queue[tail++] = v }
                }
                if (uy > 0) {
                    val v = u - w
                    if (fgMask[v] && labels[v] == 0) { labels[v] = label; queue[tail++] = v }
                }
                if (uy + 1 < h) {
                    val v = u + w
                    if (fgMask[v] && labels[v] == 0) { labels[v] = label; queue[tail++] = v }
                }
            }
            sizes.add(tail)
            if (tail > maxSize) maxSize = tail
        }

        if (maxSize == 0) return
        val minKeep = max((maxSize * 0.04f).toInt(), (n * 0.003f).toInt())
        for (i in 0 until n) {
            val lbl = labels[i]
            if (lbl != 0 && sizes[lbl] < minKeep) {
                fgMask[i] = false
            }
        }
    }

    /** O(N) 灰度引导滤波：利用积分图做均值盒滤波，将蒙版边缘精确贴合原图边界。 */
    private fun fastGuidedFilter(
        guide: FloatArray,
        src: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float
    ): FloatArray {
        val n = w * h
        val meanI = boxFilter(guide, w, h, radius)
        val meanP = boxFilter(src, w, h, radius)

        val ii = FloatArray(n) { guide[it] * guide[it] }
        val ip = FloatArray(n) { guide[it] * src[it] }
        val meanII = boxFilter(ii, w, h, radius)
        val meanIP = boxFilter(ip, w, h, radius)

        val a = FloatArray(n)
        val b = FloatArray(n)
        for (i in 0 until n) {
            val varI = (meanII[i] - meanI[i] * meanI[i]).coerceAtLeast(0f)
            val covIP = meanIP[i] - meanI[i] * meanP[i]
            val ai = covIP / (varI + eps)
            a[i] = ai
            b[i] = meanP[i] - ai * meanI[i]
        }

        val meanA = boxFilter(a, w, h, radius)
        val meanB = boxFilter(b, w, h, radius)
        return FloatArray(n) { i -> (meanA[i] * guide[i] + meanB[i]).coerceIn(0f, 1f) }
    }

    private fun boxFilter(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val temp = FloatArray(w * h)
        val out = FloatArray(w * h)
        // 水平方向滑动窗口
        for (y in 0 until h) {
            val row = y * w
            var acc = 0f
            var cnt = 0
            for (x in 0..min(radius, w - 1)) {
                acc += src[row + x]
                cnt++
            }
            for (x in 0 until w) {
                temp[row + x] = acc / cnt
                val removeX = x - radius
                if (removeX >= 0) {
                    acc -= src[row + removeX]
                    cnt--
                }
                val addX = x + radius + 1
                if (addX < w) {
                    acc += src[row + addX]
                    cnt++
                }
            }
        }
        // 垂直方向滑动窗口
        for (x in 0 until w) {
            var acc = 0f
            var cnt = 0
            for (y in 0..min(radius, h - 1)) {
                acc += temp[y * w + x]
                cnt++
            }
            for (y in 0 until h) {
                out[y * w + x] = acc / cnt
                val removeY = y - radius
                if (removeY >= 0) {
                    acc -= temp[removeY * w + x]
                    cnt--
                }
                val addY = y + radius + 1
                if (addY < h) {
                    acc += temp[addY * w + x]
                    cnt++
                }
            }
        }
        return out
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun labDist(l1: Float, a1: Float, b1: Float, l2: Float, a2: Float, b2: Float): Float {
        val dl = l1 - l2
        val da = a1 - a2
        val db = b1 - b2
        return sqrt(dl * dl + da * da + db * db)
    }

    private val srgbLinearLut = FloatArray(256) { v ->
        val c = v / 255f
        if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }

    private fun rgbToLab(
        r: Int,
        g: Int,
        b: Int,
        lOut: FloatArray,
        aOut: FloatArray,
        bOut: FloatArray,
        index: Int
    ) {
        val rl = srgbLinearLut[r]
        val gl = srgbLinearLut[g]
        val bl = srgbLinearLut[b]

        val x = (0.4124564f * rl + 0.3575761f * gl + 0.1804375f * bl) / 0.95047f
        val y = (0.2126729f * rl + 0.7151522f * gl + 0.0721750f * bl)
        val z = (0.0193339f * rl + 0.1191920f * gl + 0.9503041f * bl) / 1.08883f

        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)

        lOut[index] = 116f * fy - 16f
        aOut[index] = 500f * (fx - fy)
        bOut[index] = 200f * (fy - fz)
    }

    private fun labF(t: Float): Float =
        if (t > 0.008856f) cbrt(t.toDouble()).toFloat() else (7.787f * t + 16f / 116f)

    /** 零装箱基础类型小顶堆，支撑快速测地距离 Dijkstra 扩展。 */
    private class FloatMinHeap(initialCapacity: Int) {
        private var nodes = IntArray(initialCapacity.coerceAtLeast(64))
        private var keys = FloatArray(initialCapacity.coerceAtLeast(64))
        private var size = 0
        var lastPoppedKey = 0f
            private set

        fun isEmpty(): Boolean = size == 0

        fun push(node: Int, key: Float) {
            if (size >= nodes.size) {
                val newCap = nodes.size * 2
                nodes = nodes.copyOf(newCap)
                keys = keys.copyOf(newCap)
            }
            var i = size++
            nodes[i] = node
            keys[i] = key
            while (i > 0) {
                val parent = (i - 1) ushr 1
                if (keys[parent] <= keys[i]) break
                swap(i, parent)
                i = parent
            }
        }

        fun popNode(): Int {
            val topNode = nodes[0]
            lastPoppedKey = keys[0]
            size--
            if (size > 0) {
                nodes[0] = nodes[size]
                keys[0] = keys[size]
                var i = 0
                while (true) {
                    val left = (i shl 1) + 1
                    if (left >= size) break
                    val right = left + 1
                    var smallest = left
                    if (right < size && keys[right] < keys[left]) smallest = right
                    if (keys[i] <= keys[smallest]) break
                    swap(i, smallest)
                    i = smallest
                }
            }
            return topNode
        }

        private fun swap(i: Int, j: Int) {
            val tn = nodes[i]; nodes[i] = nodes[j]; nodes[j] = tn
            val tk = keys[i]; keys[i] = keys[j]; keys[j] = tk
        }
    }
}
