package com.glassous.betterhrbust.feature.dashboard

import org.shredzone.commons.suncalc.MoonIllumination
import org.shredzone.commons.suncalc.MoonPosition
import org.shredzone.commons.suncalc.MoonTimes
import org.shredzone.commons.suncalc.SunPosition
import org.shredzone.commons.suncalc.SunTimes
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal data class DailyEvents(
    val date: LocalDate,
    val sunrise: ZonedDateTime,
    val noon: ZonedDateTime,
    val sunset: ZonedDateTime,
    val moonrise: ZonedDateTime?,
    val moonset: ZonedDateTime?,
    val sunriseAzimuth: Float,
    val sunsetAzimuth: Float
)

internal data class SkyPosition(val altitude: Float, val azimuth: Float) {
    fun interpolate(other: SkyPosition, t: Float) = SkyPosition(
        altitude + (other.altitude - altitude) * t,
        angleBetween(azimuth, other.azimuth, t)
    )
}

private fun angleBetween(start: Float, end: Float, t: Float): Float {
    val delta = ((end - start + 540f) % 360f + 360f) % 360f - 180f
    return (start + delta * t + 360f) % 360f
}

internal data class CelestialState(
    val sun: SkyPosition,
    val moon: SkyPosition,
    val fraction: Float,
    val limbAngle: Float,
    val morning: Boolean,
    val solarX: Float
) {
    val darkness = sun.altitude.fade(-12f, 15f)
    val blueHour = sun.altitude.fade(-12f, -6f)
    val twilight = sun.altitude.fade(-6f, -.833f)
    val stars = .56f * blueHour + .44f * twilight
    val day = 1f - sun.altitude.fade(0f, 15f)
    val moonlight = fraction * (1f - moon.altitude.fade(0f, 6f)) * darkness
    val light = when {
        sun.altitude <= -12f -> Light.NIGHT
        sun.altitude >= 15f -> Light.DAY
        morning -> Light.DAWN
        else -> Light.DUSK
    }

    fun interpolate(other: CelestialState, t: Float) = CelestialState(
        sun.interpolate(other.sun, t), moon.interpolate(other.moon, t),
        fraction + (other.fraction - fraction) * t,
        angleBetween(limbAngle, other.limbAngle, t), other.morning, solarX + (other.solarX - solarX) * t
    )
}

internal object HarbinAstronomyCalculator {
    val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private const val LAT = 45.75
    private const val LON = 126.65
    private var cached: DailyEvents? = null

    @Synchronized
    fun events(date: LocalDate): DailyEvents {
        cached?.takeIf { it.date == date }?.let { return it }
        val midnight = date.atStartOfDay(zone)
        val sun = SunTimes.compute().on(midnight).at(LAT, LON).oneDay().execute()
        val moon = MoonTimes.compute().on(midnight).at(LAT, LON).oneDay().execute()
        val rise = requireNotNull(sun.rise)
        val set = requireNotNull(sun.set)
        fun azimuth(at: ZonedDateTime) = SunPosition.compute().on(at).at(LAT, LON).execute().azimuth.toFloat()
        return DailyEvents(
            date, rise, requireNotNull(sun.noon), set, moon.rise, moon.set,
            azimuth(rise), azimuth(set)
        ).also { cached = it }
    }

    fun at(instant: Instant): CelestialState {
        val local = instant.atZone(zone)
        val events = events(local.toLocalDate())
        val sun = SunPosition.compute().on(local).at(LAT, LON).execute()
        val moon = MoonPosition.compute().on(local).at(LAT, LON).execute()
        val illumination = MoonIllumination.compute().on(local).at(LAT, LON).execute()
        // MoonPosition uses the geocentric vector. Translate its vertical component to the observer.
        val altitude = Math.toRadians(moon.trueAltitude)
        val localAltitude = atan2(sin(altitude) - 6371.0 / moon.distance, cos(altitude))
        val refraction = moon.altitude - moon.trueAltitude
        val bearing = sun.azimuth.toFloat()
        val morning = local.isBefore(events.noon)
        val solarX = if (morning) {
            .69f - .21f * (180f - bearing) / (180f - events.sunriseAzimuth)
        } else {
            .69f + .17f * (bearing - 180f) / (events.sunsetAzimuth - 180f)
        }
        return CelestialState(
            SkyPosition(sun.trueAltitude.toFloat(), sun.azimuth.toFloat()),
            SkyPosition((Math.toDegrees(localAltitude) + refraction).toFloat(), moon.azimuth.toFloat()),
            illumination.fraction.toFloat().coerceIn(0f, 1f),
            (moon.parallacticAngle - illumination.angle - 90.0).toFloat(),
            morning, solarX.coerceIn(.48f, .86f)
        )
    }
}
