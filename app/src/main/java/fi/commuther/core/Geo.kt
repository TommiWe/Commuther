package fi.commuther.core

import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_M = 6_371_000.0

fun distanceM(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/** Compass bearing from [a] to [b], 0 = north, 90 = east. */
fun bearingDeg(a: GeoPoint, b: GeoPoint): Double {
    val lat1 = Math.toRadians(a.lat)
    val lat2 = Math.toRadians(b.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val y = sin(dLon) * cos(lat2)
    val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
    return (Math.toDegrees(atan2(y, x)) + 360) % 360
}

fun routeLengthM(points: List<GeoPoint>): Double =
    points.zipWithNext().sumOf { (a, b) -> distanceM(a, b) }

/** The point at [fraction] (0..1) of the route's length. */
fun pointAt(points: List<GeoPoint>, fraction: Double): GeoPoint {
    require(points.isNotEmpty())
    var left = routeLengthM(points) * fraction.coerceIn(0.0, 1.0)
    for ((a, b) in points.zipWithNext()) {
        val d = distanceM(a, b)
        if (d > 0 && left <= d) {
            val f = left / d
            return GeoPoint(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
        }
        left -= d
    }
    return points.last()
}

/** Route fractions where the forecast is requested: the middle of each stretch of about 3 km. */
fun sampleFractions(points: List<GeoPoint>): List<Double> {
    val n = Math.ceil(routeLengthM(points) / 3000.0).toInt().coerceIn(1, 6)
    return List(n) { (it + 0.5) / n }
}
