package fi.commuther.core

import java.time.Instant
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Weather over one ride that starts at [departure]. */
data class RideWeather(
    val departure: Instant,
    val minTemp: Double,
    val maxTemp: Double,
    val avgTemp: Double,
    val rainMm: Double,
    /** Heaviest rain met on the way, mm/h. */
    val peakRain: Double,
    val windSpeed: Double,
    /** Positive pushes the rider, negative is headwind. */
    val tailwind: Double,
    /** Positive blows towards the rider's right. */
    val crosswind: Double,
    val daylight: Int,
) {
    /** Direction the wind blows relative to travel: 0 = tailwind, 180 = headwind, 90 = to the right. */
    val windAngle: Double get() = Math.toDegrees(atan2(crosswind, tailwind))

    val rainDrops: Int
        get() = when {
            peakRain < 0.05 -> 0
            peakRain < 0.5 -> 1
            peakRain < 2.0 -> 2
            peakRain < 4.0 -> 3
            else -> 4
        }
}

private class Segment(val mid: Double, val share: Double, val bearing: Double)

private fun segments(points: List<GeoPoint>): List<Segment> {
    val total = routeLengthM(points)
    if (total <= 0) return emptyList()
    var done = 0.0
    return points.zipWithNext().mapNotNull { (a, b) ->
        val d = distanceM(a, b)
        if (d <= 0) return@mapNotNull null
        val s = Segment((done + d / 2) / total, d / total, bearingDeg(a, b))
        done += d
        s
    }
}

/**
 * Weather for each departure time, assuming a steady pace. [forecasts] belong to [fractions] of the
 * route. A departure is null when the forecast does not cover the whole ride.
 */
fun rideWeather(
    points: List<GeoPoint>,
    durationMin: Int,
    departures: List<Instant>,
    fractions: List<Double>,
    forecasts: List<PointForecast>,
): List<RideWeather?> {
    require(fractions.size == forecasts.size && fractions.isNotEmpty())
    val segments = segments(points)
    val seconds = durationMin * 60.0

    fun nearest(fraction: Double) =
        forecasts[fractions.indices.minByOrNull { abs(fractions[it] - fraction) }!!]

    return departures.map { departure ->
        fun timeAt(fraction: Double) = departure.plusSeconds((fraction * seconds).toLong())

        val temps = mutableListOf<Double>()
        var rainRate = 0.0
        var peak = 0.0
        var speed = 0.0
        for (i in fractions.indices) {
            val time = timeAt(fractions[i])
            val f = forecasts[i]
            temps += f.temperature.at(time) ?: return@map null
            val rain = (f.rain.at(time) ?: return@map null).coerceAtLeast(0.0)
            rainRate += rain / fractions.size
            peak = maxOf(peak, rain)
            speed += (f.windSpeed.at(time) ?: return@map null) / fractions.size
        }

        var tail = 0.0
        var cross = 0.0
        for (s in segments) {
            val time = timeAt(s.mid)
            val f = nearest(s.mid)
            val wind = f.windSpeed.at(time) ?: return@map null
            val from = f.windFrom.directionAt(time) ?: return@map null
            val relative = Math.toRadians(from + 180 - s.bearing)
            tail += wind * cos(relative) * s.share
            cross += wind * sin(relative) * s.share
        }

        RideWeather(
            departure = departure,
            minTemp = temps.minOrNull()!!,
            maxTemp = temps.maxOrNull()!!,
            avgTemp = temps.average(),
            rainMm = rainRate * durationMin / 60.0,
            peakRain = peak,
            windSpeed = speed,
            tailwind = tail,
            crosswind = cross,
            daylight = daylightPercent(departure, durationMin, points),
        )
    }
}

private fun rainScore(r: RideWeather) = (r.rainMm * 10).roundToInt()

/**
 * The best stretch of departure times as first and last index into [rides]. Least rain wins, then
 * most tailwind, then most daylight. Neighbours that are nearly as good belong to the same window.
 */
fun optimalWindow(rides: List<RideWeather?>): IntRange? {
    val best = rides.indices.filter { rides[it] != null }.minWithOrNull(
        compareBy<Int> { rainScore(rides[it]!!) }
            .thenByDescending { (rides[it]!!.tailwind * 2).roundToInt() }
            .thenByDescending { rides[it]!!.daylight },
    ) ?: return null
    val b = rides[best]!!
    fun good(i: Int): Boolean {
        val r = rides.getOrNull(i) ?: return false
        return rainScore(r) <= rainScore(b) + 1 &&
            r.tailwind >= b.tailwind - 0.5 &&
            r.daylight >= b.daylight - 5
    }
    var first = best
    var last = best
    while (good(first - 1)) first--
    while (good(last + 1)) last++
    return first..last
}
