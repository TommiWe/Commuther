package fi.commuther.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

private val zone = ZoneId.of("Europe/Helsinki")
private val east = listOf(GeoPoint(60.18, 24.83), GeoPoint(60.18, 24.95))

private fun series(start: Instant, value: Double) =
    Series(LongArray(4) { start.epochSecond + it * 3600 }, DoubleArray(4) { value })

private fun forecast(start: Instant, windFrom: Double, rain: Double = 0.6) = PointForecast(
    series(start, 8.0), series(start, rain), series(start, 4.0), series(start, windFrom),
)

class CoreTest {
    @Test
    fun bearingAndLength() {
        assertEquals(90.0, bearingDeg(east[0], east[1]), 0.2)
        assertEquals(6640.0, routeLengthM(east), 50.0)
        assertEquals(24.89, pointAt(east, 0.5).lon, 0.001)
    }

    @Test
    fun gpxTrackWithTimes() {
        val gpx = """<?xml version="1.0"?><gpx><metadata><time>2020-01-01T00:00:00Z</time></metadata><trk><trkseg>
            <trkpt lat="60.18" lon="24.83"><time>2026-09-01T05:00:00Z</time></trkpt>
            <trkpt lat="60.19" lon="24.90"><time>2026-09-01T05:40:00.500Z</time></trkpt>
            </trkseg></trk></gpx>"""
        val track = parseGpx(gpx.byteInputStream())
        assertEquals(2, track.points.size)
        assertEquals(40, track.durationMin)
    }

    @Test(expected = IllegalArgumentException::class)
    fun gpxWithoutRouteIsRejected() {
        parseGpx("<gpx></gpx>".byteInputStream())
    }

    @Test
    fun fmiResponse() {
        fun member(name: String, value: String) = """
            <wfs:member><wml2:MeasurementTimeseries gml:id="mts-1-1-$name"><wml2:point><wml2:MeasurementTVP>
            <wml2:time>2026-10-01T05:00:00Z</wml2:time><wml2:value>$value</wml2:value>
            </wml2:MeasurementTVP></wml2:point></wml2:MeasurementTimeseries></wfs:member>"""
        val xml = """<wfs:FeatureCollection xmlns:wfs="w" xmlns:wml2="m" xmlns:gml="g">
            ${member("Temperature", "7.5")}${member("Precipitation1h", "NaN")}
            </wfs:FeatureCollection>"""
        val result = parseFmi(xml.byteInputStream())
        val time = Instant.parse("2026-10-01T05:00:00Z")
        assertEquals(7.5, result.temperature.at(time)!!, 0.001)
        assertNull(result.rain.at(time))
    }

    @Test
    fun windDirectionWrapsAroundNorth() {
        val s = Series(longArrayOf(0, 3600), doubleArrayOf(350.0, 10.0))
        assertEquals(0.0, s.directionAt(Instant.ofEpochSecond(1800))!!, 0.001)
    }

    @Test
    fun westWindIsTailwindWhenRidingEast() {
        val start = Instant.parse("2026-10-01T05:00:00Z")
        val ride = rideWeather(east, 30, listOf(start), listOf(0.5), listOf(forecast(start, 270.0)))[0]!!
        assertEquals(4.0, ride.tailwind, 0.05)
        assertEquals(0.3, ride.rainMm, 0.001)
        assertEquals(2, ride.rainDrops)
    }

    @Test
    fun noRideBeyondForecast() {
        val start = Instant.parse("2026-10-01T05:00:00Z")
        val late = start.plusSeconds(10 * 3600)
        assertNull(rideWeather(east, 30, listOf(late), listOf(0.5), listOf(forecast(start, 0.0)))[0])
    }

    @Test
    fun daylightInHelsinki() {
        assertEquals(100, daylightPercent(Instant.parse("2026-06-21T09:00:00Z"), 40, east))
        assertEquals(0, daylightPercent(Instant.parse("2026-12-21T03:00:00Z"), 40, east))
        // Sunrise on 21 December is about 9:24 local (07:24 UTC).
        assertTrue(daylightPercent(Instant.parse("2026-12-21T07:04:00Z"), 40, east) in 30..70)
    }

    @Test
    fun nextWindowSkipsWeekendAndPassedTimes() {
        val commute = Commute("a", "Morning", east)
        val friday = ZonedDateTime.of(2027, 1, 1, 12, 0, 0, 0, zone)
        assertEquals(LocalDate.of(2027, 1, 4), nextWindow(commute, friday)!!.date)
        val during = ZonedDateTime.of(2027, 1, 4, 8, 5, 0, 0, zone)
        assertEquals(LocalDate.of(2027, 1, 4), nextWindow(commute, during)!!.date)
        // 8:00 to 9:00 remain
        assertEquals(7, departures(nextWindow(commute, during)!!, during).size)
    }

    @Test
    fun optimalWindowPrefersDryTimes() {
        val start = Instant.parse("2026-10-01T05:00:00Z")
        fun ride(rain: Double) = RideWeather(start, 8.0, 8.0, 8.0, rain, rain, 3.0, -3.0, 0.0, 100)
        val rides = listOf(ride(0.8), ride(0.5), ride(0.2), ride(0.2), ride(0.3), ride(0.9), null)
        assertEquals(2..4, optimalWindow(rides))
        assertNull(optimalWindow(listOf(null)))
    }

    @Test
    fun pairingIsSymmetricAndExclusive() {
        val list = listOf("a", "b", "c").map { Commute(it, it, east) }
        val result = pair(pair(list, "a", "b"), "a", "c")
        assertEquals(listOf("c", null, "a"), result.map { it.pairedId })
    }
}
