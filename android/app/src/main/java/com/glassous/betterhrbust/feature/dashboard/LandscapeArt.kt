package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import com.glassous.betterhrbust.core.datastore.Landscape
import kotlin.math.PI
import kotlin.math.sin

/** 同一套归一化构图用于封面、主题缩略图与设置预览。 */
@Composable
internal fun LandscapeArt(style: Landscape, darkness: Float, modifier: Modifier, day: Float = 1f) {
    Canvas(modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        val seed = Color(style.seed ?: 0xff5274a6.toInt())
        val night = darkness.coerceIn(0f, 1f)
        val stars = style == Landscape.STARS
        val shade = when (style) {
            Landscape.STARS -> .58f + .42f * night
            Landscape.AURORA -> .25f + .75f * night
            else -> night
        }
        val sky = lerp(seed, Color(0xff0d1435), shade)
        val horizon = lerp(lerp(Color(0xffffad83), Color(0xffbfe5fa), day),
            Color(0xff45366d), if (stars) .56f + .44f * night else shade)
        val far = lerp(sky, horizon, .4f)
        val ridge = lerp(sky, Color(0xff0f2032), .42f)
        val near = lerp(ridge, Color(0xff091628), .45f)
        drawRect(Brush.verticalGradient(listOf(sky, horizon, ridge), endY = h * 1.25f))
        fun point(x: Float, y: Float) = Offset(w * x, h * y)
        fun poly(color: Color, vararg coords: Float) {
            drawPath(Path().apply {
                moveTo(coords[0] * w, coords[1] * h)
                for (i in 2 until coords.size step 2) lineTo(coords[i] * w, coords[i+1] * h)
                close()
            }, color)
        }
        if (stars || night > .35f) repeat(if (stars) 140 else 46) { i ->
            drawCircle(Color.White.copy(alpha = (.4f + i % 5 * .1f) * if (stars) 1f else night),
                h * (.002f + i % 4 * .0013f), point(i * 73 % 157 / 157f, (i * i * 37 % 109) / 150f))
        }
        val sun = point(.73f, .43f - day * .11f)
        val light = lerp(Color(0xffffefc4), Color(0xffe0edff), night)
        drawCircle(Brush.radialGradient(listOf(light.copy(alpha = .6f), Color.Transparent), sun, h * .38f), h * .38f, sun)
        drawCircle(light, h * .086f, sun)
        when (style) {
            Landscape.AURORA -> {
                listOf(Color(0xff79edb4), Color(0xff3eb6dc), Color(0xffc8adfa)).forEachIndexed { j, color ->
                    fun y(x: Float) = .15f + j * .042f + .076f * sin(x * 8f - 2f + j * .54f) - .09f * x
                    data class Ribbon(val offset: Float, val width: Float, val alpha: Float)
                    listOf(Ribbon(0f,.105f,.045f), Ribbon(.016f,.069f,.09f), Ribbon(.03f,.034f,.18f)).forEach { layer ->
                        val points = buildList<Float> {
                            for (i in 0..32) { val u = i/32f; val x = .28f+.72f*u; add(x); add(y(x)+layer.offset) }
                            for (i in 32 downTo 0) { val u = i/32f; val x = .28f+.72f*u; add(x); add(y(x)+layer.offset+layer.width*sin(u*PI.toFloat())) }
                        }.toFloatArray()
                        poly(color.copy(alpha=layer.alpha*(.22f+.78f*night)),*points)
                    }
                }
                poly(far, 0f,.66f,.14f,.60f,.30f,.64f,.49f,.54f,.62f,.61f,.78f,.48f,1f,.63f,1f,1f,0f,1f)
                poly(light.copy(alpha=.68f), .72f,.555f,.78f,.48f,.85f,.554f,.79f,.53f,.77f,.55f)
                poly(ridge, 0f,.68f,.26f,.73f,.53f,.62f,.83f,.72f,1f,.64f,1f,1f,0f,1f)
                poly(near, 0f,.84f,.31f,.79f,.60f,.86f,1f,.76f,1f,1f,0f,1f)
            }
            Landscape.MEADOW -> {
                poly(lerp(far,Color(0xffd8b26b),.48f*(1-night)),0f,.54f,.17f,.51f,.36f,.56f,.57f,.49f,.79f,.54f,1f,.47f,1f,1f,0f,1f)
                poly(lerp(ridge,Color(0xff987039),.48f*(1-night)),0f,.67f,.19f,.60f,.39f,.67f,.58f,.59f,.81f,.65f,1f,.60f,1f,1f,0f,1f)
                poly(lerp(near,Color(0xff755e32),.4f*(1-night)),0f,.80f,.21f,.72f,.5f,.79f,.76f,.71f,1f,.77f,1f,1f,0f,1f)
                repeat(13) { i ->
                    val start = .46f + i*.045f
                    val end = start+.04f
                    poly(light.copy(alpha=.07f+.05f*(1-night)),start,.81f,end,.82f,end+.095f,1f,start+.055f,1f)
                }
            }
            Landscape.COAST -> {
                drawRect(Brush.verticalGradient(listOf(far, ridge), startY = h * .58f), point(0f,.58f), Size(w,h*.42f))
                repeat(23) { i ->
                    val x = .73f + .07f * sin(i * 7f)
                    val y = .59f + .015f * i
                    drawLine(light.copy(alpha = .56f), point(x - .04f,y), point(x + .04f,y), h * .005f)
                }
                poly(light, .53f,.69f,.58f,.44f,.58f,.69f)
                poly(far, .59f,.69f,.59f,.51f,.63f,.69f)
                poly(near, .51f,.71f,.64f,.71f,.61f,.745f,.54f,.745f)
                poly(ridge, 0f,.46f,.16f,.53f,.4f,.78f,0f,.82f)
                poly(near, 0f,.68f,.34f,.84f,.7f,1f,0f,1f)
            }
            Landscape.CITY -> {
                repeat(2) { layer ->
                    repeat(22) { i ->
                        val x = i / 21f
                        val y = .73f + layer * .11f - ((i * 13 + layer * 11) % 19) * .019f
                        drawRect(if (layer == 0) far else ridge, point(x,y), Size(w*.043f, h*(1f-y)))
                        if (layer == 1) repeat(5) { j ->
                            if ((i+j)%3 != 0) drawRect(light.copy(alpha=.32f+.64f*night), point(x+.009f,y+.04f+j*.036f), Size(w*.02f,h*.011f))
                        }
                    }
                }
                poly(near,.816f,.95f,.846f,.5f,.856f,.17f,.87f,.5f,.9f,.95f)
                drawCircle(near, h*.046f,point(.857f,.48f))
                drawRect(near,point(0f,.94f),Size(w,h*.06f))
            }
            else -> {
                poly(far,0f,.6f,.22f,.42f,.37f,.55f,.56f,.32f,.76f,.63f,.92f,.4f,1f,.48f,1f,1f,0f,1f)
                if (style == Landscape.MOUNTAIN) {
                    poly(light.copy(alpha=.85f),.45f,.454f,.56f,.32f,.65f,.46f,.57f,.41f,.55f,.45f,.53f,.4f)
                    poly(light.copy(alpha=.76f),.85f,.5f,.92f,.4f,1f,.48f,.93f,.45f,.92f,.47f,.9f,.45f)
                }
                poly(ridge,0f,.42f,.28f,.68f,.46f,.55f,.64f,.74f,.89f,.52f,1f,.63f,1f,1f,0f,1f)
                poly(near,0f,.66f,.32f,.83f,.65f,.77f,1f,.58f,1f,1f,0f,1f)
                if (style == Landscape.FOREST) repeat(38) { i ->
                    val x = i / 37f
                    val y = .35f + .25f * sin(x * 3.14f) + (i * 7 % 11) * .022f
                    repeat(3) { k ->
                        val dx = .03f + k*.009f
                        poly(near,x,y+k*.11f,x-dx,y+.24f+k*.11f,x+dx,y+.24f+k*.11f)
                    }
                }
                if (stars) repeat(3) { i ->
                    drawLine(light.copy(alpha=.66f),point(.44f + i*.21f,.36f-i*.06f),point(.54f+i*.21f,.25f-i*.06f),h*.005f)
                }
            }
        }
        drawRect(Brush.horizontalGradient(listOf(Color(0x99102039), Color.Transparent),endX=w*.8f))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color(0xff101c33)),startY=h*.8f))
    }
}
