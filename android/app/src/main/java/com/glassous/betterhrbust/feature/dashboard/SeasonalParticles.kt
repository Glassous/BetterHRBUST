package com.glassous.betterhrbust.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

private data class Particle(val x: Float, val y: Float, val radius: Float, val speed: Float, val phase: Float)

@Composable
internal fun SeasonalParticles(spec: DashboardSceneSpec, layout: SkyLayout, time: FloatState, progress: State<Float>, modifier: Modifier) {
    if (spec.season == Season.WINTER && !spec.snowEnabled) return
    val snow = spec.snowEnabled
    val fireflies = spec.season == Season.SUMMER && spec.sky.stars > .6f
    val particles = remember(spec.dailySeed, snow) {
        val rng = Random(spec.dailySeed)
        List(if (snow) 81 else rng.nextInt(13, 22)) { i ->
            val r = rng.nextFloat()
            val v = rng.nextFloat()
            val (radius, speed) = when {
                !snow -> 2f + r * 2f to 9 + v * 12f
                i < 45 -> .5f + r * .5f to 6 + v * 8f
                i < 71 -> 1f + r to 15 + v * 13f
                else -> 2f + r * 1.5f to 28 + v * 18f
            }
            Particle(rng.nextFloat(), rng.nextFloat(), radius, speed, rng.nextFloat() * 6.28f)
        }
    }
    val leaf = remember(spec.season) {
        Path().apply {
            moveTo(0f, -1.5f)
            if (spec.season == Season.AUTUMN) {
                lineTo(.4f,-.45f); lineTo(1.1f,-.8f); lineTo(.8f,0f)
                lineTo(1.35f,.2f); lineTo(0f,1f); lineTo(-1.35f,.2f)
                lineTo(-.8f,0f); lineTo(-1.1f,-.8f); lineTo(-.4f,-.45f)
            } else {
                cubicTo(1.7f,-1.2f,1f,.5f,0f,1.3f)
                cubicTo(-1f,.5f,-1.7f,-1.2f,0f,-1.5f)
            }
            close()
        }
    }
    Canvas(modifier) {
        val t = time.floatValue
        val fade = progress.value.fade(.1f, .57f)
        val wind = sin(spec.dailySeed.toFloat()) * 7.dp.toPx()
        particles.forEachIndexed { i, p ->
            val wave = sin(p.phase + t * (.54f + p.x))
            val x = ((size.width*p.x + t*wind + wave*14.dp.toPx()) % size.width + size.width) % size.width
            val y = if (fireflies) size.height * (.49f + .37f*p.y + .06f*wave)
                else (size.height*p.y + p.speed.dp.toPx()*t) % size.height
            val center = Offset(x,y)
            val brightness = if (snow) {
                val light = layout.dominant.illumination(x / size.width, y / size.height)
                (if (spec.isDark) .59f else .8f) + light * .34f
            } else 1f
            val a = brightness * fade * (.44f + .35f*p.y) * (y / size.height).fade(.75f, .96f) *
                if (x < size.width*.5f && y < size.height*.63f) .36f else 1f
            val r = p.radius.dp.toPx()
            when {
                snow && i >= 76 -> rotate(t * 16f, center) {
                    repeat(3) { k ->
                        rotate(k * 60f, center) {
                            drawLine(Color.White.copy(a), center - Offset(r,0f), center + Offset(r,0f), .85.dp.toPx())
                        }
                    }
                }
                snow -> drawCircle(Color.White.copy(a), r, center)
                fireflies -> {
                    drawCircle(Color(0xFFFFED84).copy(a*.28f), r*1.6f, center)
                    drawCircle(Color(0xFFFFFFAA).copy(a*(.6f+.4f*wave)), r*.45f, center)
                }
                else -> translate(x,y) {
                    rotate(t*40f+p.phase*90f, Offset.Zero) {
                        scale(r*(.72f+.28f*wave),r, Offset.Zero) {
                            val color = when (spec.season) {
                                Season.SPRING -> Color(0xFFFFCCDC)
                                Season.AUTUMN -> if (i%2==0) Color(0xFFFFAB42) else Color(0xFFFF7144)
                                else -> Color(0xFFA8E995)
                            }
                            drawPath(leaf, color.copy(a))
                        }
                    }
                }
            }
        }
    }
}
