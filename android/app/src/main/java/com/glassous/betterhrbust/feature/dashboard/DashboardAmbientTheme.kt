package com.glassous.betterhrbust.feature.dashboard

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.glassous.betterhrbust.core.ui.components.LocalLiquidGlassEnabled
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import kotlin.coroutines.coroutineContext

internal object DebugSkyTime {
    var preview by mutableStateOf<LocalDateTime?>(null)
        private set

    fun choose(context: Context) {
        val current = preview ?: LocalDateTime.now(HarbinAstronomyCalculator.zone)
        val dialog = DatePickerDialog(context, { _, year, month, day ->
            TimePickerDialog(context, { _, hour, minute ->
                preview = LocalDateTime.of(year, month + 1, day, hour, minute)
            }, current.hour, current.minute, true).show()
        }, current.year, current.monthValue - 1, current.dayOfMonth)
        dialog.setButton(DatePickerDialog.BUTTON_NEUTRAL, "恢复实时") { _, _ -> preview = null }
        dialog.show()
    }
}

internal data class Observation(val localTime: LocalDateTime, val sky: CelestialState)

@Composable
internal fun rememberHarbinObservation(selected: Boolean): Observation {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val motion = LocalLiquidGlassEnabled.current
    val preview = DebugSkyTime.preview
    fun sample(): Observation {
        val zone = HarbinAstronomyCalculator.zone
        val instant = preview?.atZone(zone)?.toInstant() ?: Instant.now()
        return Observation(instant.atZone(zone).toLocalDateTime(), HarbinAstronomyCalculator.at(instant))
    }
    var observation by remember { mutableStateOf(sample()) }
    LaunchedEffect(selected, lifecycle, preview, motion) {
        if (!selected) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var resumed = true
            while (true) {
                val start = observation.sky
                val next = sample()
                val animate = motion && coroutineContext[MotionDurationScale]?.scaleFactor != 0f
                val duration = if (resumed) 800L else 20_000L
                val tick = if (resumed) 40L else 1_000L
                val began = android.os.SystemClock.elapsedRealtime()
                if (animate && start != next.sky) {
                    // Sub-pixel motion between samples needs no per-frame card recomposition.
                    for (step in 1..(duration / tick).toInt()) {
                        delay(tick)
                        observation = next.copy(sky = start.interpolate(next.sky, step * tick.toFloat() / duration))
                    }
                }
                observation = next
                if (preview != null) break
                resumed = false
                delay((30_000L - (android.os.SystemClock.elapsedRealtime() - began)).coerceAtLeast(1L))
            }
        }
    }
    return observation
}

internal fun Color.readableOn(background: Color, ratio: Float = 4.5f): Color {
    val base = background.luminance()
    val target = if (base > .179f) Color.Black else Color.White
    for (i in 0..20) {
        val candidate = lerp(this, target, i / 20f)
        val light = candidate.luminance()
        if ((maxOf(base, light) + .05f) / (minOf(base, light) + .05f) >= ratio) return candidate
    }
    return target
}

internal fun dashboardAmbientPalette(original: ColorScheme, spec: DashboardSceneSpec): ColorScheme {
    val night = spec.sky.darkness
    if (!spec.isDark && night == 0f) return original
    val tint = sceneColors(spec).accent
    val strength = (if (spec.festival == null) .045f else .075f) * if (spec.isDark) 1f else night
    fun surface(initial: Color, lightNight: Long, darkDay: Long, darkNight: Long): Color {
        val dayColor = if (spec.isDark) Color(darkDay) else initial
        val nightColor = if (spec.isDark) Color(darkNight) else Color(lightNight)
        return lerp(lerp(dayColor, nightColor, night), tint, strength)
    }
    val background = surface(original.background, 0xFFC5CCDD, 0xFF111722, 0xFF090F19)
    val card = surface(original.surfaceContainerLowest, 0xFFD7DDEB, 0xFF1C2432, 0xFF131C2B)
    val tile = surface(original.surfaceContainerLow, 0xFFCBD2E2, 0xFF222C3D, 0xFF192334)
    val primary = surface(original.primaryContainer, 0xFFBDBDDE, 0xFF383655, 0xFF292A46)
    val secondary = surface(original.secondaryContainer, 0xFFC6C6DA, 0xFF323749, 0xFF242B3D)
    val tertiary = surface(original.tertiaryContainer, 0xFFD3C6DD, 0xFF40334B, 0xFF302638)
    val text = lerp(original.onSurface, if (spec.isDark) Color(0xFFDCE3F1) else Color(0xFF182337), night)
    val muted = lerp(original.onSurfaceVariant, if (spec.isDark) Color(0xFFA5B0C5) else Color(0xFF46516A), night)
    return original.copy(
        background = background, onBackground = text.readableOn(background),
        surface = card, onSurface = text.readableOn(card), onSurfaceVariant = muted.readableOn(tile),
        surfaceContainer = card, surfaceContainerLowest = card, surfaceContainerLow = tile,
        surfaceContainerHigh = tile, surfaceContainerHighest = lerp(tile, text, .12f),
        primaryContainer = primary, onPrimaryContainer = original.onPrimaryContainer.readableOn(primary, 6f),
        secondaryContainer = secondary, onSecondaryContainer = original.onSecondaryContainer.readableOn(secondary, 6f),
        tertiaryContainer = tertiary, onTertiaryContainer = original.onTertiaryContainer.readableOn(tertiary, 6f),
        primary = original.primary.readableOn(primary, 3.3f),
        secondary = original.secondary.readableOn(secondary, 3.3f)
    )
}

@Composable
internal fun DashboardAmbientTheme(spec: DashboardSceneSpec, modifier: Modifier, content: @Composable () -> Unit) {
    val original = MaterialTheme.colorScheme
    val palette = remember(original, spec) { dashboardAmbientPalette(original, spec) }
    MaterialTheme(colorScheme = palette) {
        Box(modifier.background(palette.background)) { content() }
    }
}
