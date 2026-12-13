package com.glassous.betterhrbust.feature.dashboard

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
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

internal val LocalHarbinObservation = staticCompositionLocalOf<State<Observation>?> { null }

internal data class Observation(val localTime: LocalDateTime, val sky: CelestialState)

@Composable
internal fun rememberHarbinObservation(motion: Boolean = LocalLiquidGlassEnabled.current): State<Observation> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val preview = DebugSkyTime.preview
    fun sample(): Observation {
        val zone = HarbinAstronomyCalculator.zone
        val instant = preview?.atZone(zone)?.toInstant() ?: Instant.now()
        return Observation(instant.atZone(zone).toLocalDateTime(), HarbinAstronomyCalculator.at(instant))
    }
    val observation = remember { mutableStateOf(sample()) }
    LaunchedEffect(lifecycle, preview, motion) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var resumed = true
            while (true) {
                val start = observation.value.sky
                val next = sample()
                val animate = motion && coroutineContext[MotionDurationScale]?.scaleFactor != 0f
                val duration = if (resumed) 800L else 20_000L
                val tick = if (resumed) 40L else 1_000L
                val began = android.os.SystemClock.elapsedRealtime()
                if (animate && start != next.sky) {
                    // Sub-pixel motion between samples needs no per-frame card recomposition.
                    for (step in 1..(duration / tick).toInt()) {
                        delay(tick)
                        observation.value = next.copy(sky = start.interpolate(next.sky, step * tick.toFloat() / duration))
                    }
                }
                observation.value = next
                if (preview != null) break
                resumed = false
                delay((30_000L - (android.os.SystemClock.elapsedRealtime() - began)).coerceAtLeast(1L))
            }
        }
    }
    return observation
}
