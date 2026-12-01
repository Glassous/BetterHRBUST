package com.glassous.betterhrbust.core.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.glassous.betterhrbust.BetterHrbustApp
import com.glassous.betterhrbust.core.ui.theme.AppShapes

/**
 * 门户图片：自研加载 + 采样解码。
 *
 * 项目没有引入图片加载库（与 `MarkdownText` 保持零依赖一致），而门户正文图片是
 * 教务处贴图（`downloadTheolFile.do`），单张常超过 2000px 宽。这里按容器宽度做
 * `inSampleSize` 降采样，并用 32 条上限的 [LruCache] 兜住滚动复用的重复请求。
 */
@Composable
fun PortalImage(
    src: String,
    alt: String,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(src) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(src) { mutableStateOf(false) }
    var targetWidthPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(src, targetWidthPx) {
        if (src.isBlank() || targetWidthPx <= 0) return@LaunchedEffect
        PortalImageCache.get(src, targetWidthPx)?.let {
            bitmap = it
            failed = false
            return@LaunchedEffect
        }
        val bytes = runCatching { BetterHrbustApp.instance.httpClient.getBytes(src) }.getOrNull()
        val decoded = bytes?.let { decodeSampled(it, targetWidthPx) }
        if (decoded == null) {
            failed = true
        } else {
            failed = false
            bitmap = decoded
            PortalImageCache.put(src, targetWidthPx, decoded)
        }
    }

    val image = bitmap
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { targetWidthPx = it.width }
            .clip(AppShapes.InnerCard)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        when {
            image != null -> Image(
                bitmap = image,
                contentDescription = alt.ifBlank { "门户图片" },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(
                        (image.width.toFloat() / image.height.toFloat().coerceAtLeast(1f))
                            .coerceIn(0.25f, 4f)
                    ),
                contentScale = ContentScale.FillWidth
            )

            failed -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "图片加载失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            else -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            )
        }
    }
}

private object PortalImageCache {
    private const val MAX_ENTRIES = 32
    private val cache = LruCache<String, ImageBitmap>(MAX_ENTRIES)

    fun get(src: String, widthPx: Int): ImageBitmap? = cache.get(key(src, widthPx))

    fun put(src: String, widthPx: Int, bitmap: ImageBitmap) {
        cache.put(key(src, widthPx), bitmap)
    }

    /** 按目标宽度分桶：同一张图在手机 / 平板上采样率不同，不能共用键 */
    private fun key(src: String, widthPx: Int): String = "${widthPx / 64}|$src"
}

private fun decodeSampled(bytes: ByteArray, targetWidthPx: Int): ImageBitmap? {
    if (bytes.isEmpty()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (bounds.outWidth / (sampleSize * 2) >= targetWidthPx.coerceAtLeast(1)) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
