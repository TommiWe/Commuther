package fi.commuther.core

import java.time.Instant
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Sun's elevation above the horizon in degrees (low-precision almanac formula, well within 0.5°). */
fun sunElevationDeg(time: Instant, point: GeoPoint): Double {
    val d = time.epochSecond / 86400.0 + 2440587.5 - 2451545.0
    val g = Math.toRadians((357.529 + 0.98560028 * d) % 360)
    val q = (280.459 + 0.98564736 * d) % 360
    val l = Math.toRadians(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
    val e = Math.toRadians(23.439 - 0.00000036 * d)
    val rightAscension = atan2(cos(e) * sin(l), cos(l))
    val declination = asin(sin(e) * sin(l))
    val siderealHours = (18.697374558 + 24.06570982441908 * d) % 24
    val hourAngle = Math.toRadians(siderealHours * 15 + point.lon) - rightAscension
    val lat = Math.toRadians(point.lat)
    return Math.toDegrees(
        asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle)),
    )
}

/** Share of the ride, 0..100, that falls between sunrise and sunset. */
fun daylightPercent(start: Instant, durationMin: Int, points: List<GeoPoint>): Int {
    val steps = durationMin.coerceAtLeast(1)
    val light = (0 until steps).count { minute ->
        val f = (minute + 0.5) / steps
        sunElevationDeg(start.plusSeconds(minute * 60L + 30), pointAt(points, f)) > -0.833
    }
    return Math.round(100.0 * light / steps).toInt()
}
