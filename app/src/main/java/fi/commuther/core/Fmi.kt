package fi.commuther.core

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.time.Instant
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.xml.parsers.SAXParserFactory

/** Values by time, in ascending time order. Missing forecasts are left out. */
class Series(private val times: LongArray, private val values: DoubleArray) {
    val size get() = times.size
    val end: Instant? get() = times.lastOrNull()?.let(Instant::ofEpochSecond)

    /** Linear interpolation; null outside the forecast or across a gap of more than 90 minutes. */
    fun at(time: Instant): Double? {
        val t = time.epochSecond
        val i = times.binarySearch(t)
        if (i >= 0) return values[i]
        val next = -i - 1
        if (next == 0 || next == times.size) return null
        val span = times[next] - times[next - 1]
        if (span > 5400) return null
        val f = (t - times[next - 1]).toDouble() / span
        return values[next - 1] + (values[next] - values[next - 1]) * f
    }

    /** Like [at], for compass directions, so that 350° and 10° average to 0°. */
    fun directionAt(time: Instant): Double? {
        val t = time.epochSecond
        val i = times.binarySearch(t)
        if (i >= 0) return values[i]
        val next = -i - 1
        if (next == 0 || next == times.size) return null
        val span = times[next] - times[next - 1]
        if (span > 5400) return null
        val f = (t - times[next - 1]).toDouble() / span
        val turn = ((values[next] - values[next - 1]) % 360 + 540) % 360 - 180
        return (values[next - 1] + turn * f + 360) % 360
    }
}

/** Forecast for one place. Rain is millimetres per hour; wind direction is where it blows from. */
data class PointForecast(
    val temperature: Series,
    val rain: Series,
    val windSpeed: Series,
    val windFrom: Series,
)

private const val PARAMETERS = "Temperature,Precipitation1h,WindSpeedMS,WindDirection"

fun fmiUrl(point: GeoPoint, from: Instant, to: Instant): String =
    "https://opendata.fmi.fi/wfs?service=WFS&version=2.0.0&request=getFeature" +
        "&storedquery_id=fmi::forecast::harmonie::surface::point::timevaluepair" +
        "&latlon=" + String.format(Locale.ROOT, "%.4f,%.4f", point.lat, point.lon) +
        "&parameters=" + PARAMETERS +
        "&starttime=" + from.truncatedTo(ChronoUnit.HOURS) +
        "&endtime=" + to.truncatedTo(ChronoUnit.HOURS).plusSeconds(3600) +
        "&timestep=60"

fun parseFmi(input: InputStream): PointForecast {
    val data = mutableMapOf<String, MutableList<Pair<Long, Double>>>()

    val handler = object : DefaultHandler() {
        val text = StringBuilder()
        var parameter: String? = null
        var time: Long? = null

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            text.setLength(0)
            if (qName.substringAfter(':') == "MeasurementTimeseries") {
                // gml:id looks like "mts-1-1-Temperature"
                parameter = attributes.getValue("gml:id")?.substringAfterLast('-')
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName.substringAfter(':')) {
                "time" -> time = runCatching { OffsetDateTime.parse(text.toString().trim()).toEpochSecond() }.getOrNull()
                "value" -> {
                    val value = text.toString().trim().toDoubleOrNull()
                    val t = time
                    val p = parameter
                    if (value != null && !value.isNaN() && t != null && p != null) {
                        data.getOrPut(p) { mutableListOf() }.add(t to value)
                    }
                }
                "MeasurementTimeseries" -> parameter = null
            }
        }
    }

    SAXParserFactory.newInstance().newSAXParser().parse(input, handler)

    fun series(name: String): Series {
        val rows = data[name].orEmpty().sortedBy { it.first }
        return Series(
            LongArray(rows.size) { rows[it].first },
            DoubleArray(rows.size) { rows[it].second },
        )
    }

    val result = PointForecast(
        series("Temperature"),
        series("Precipitation1h"),
        series("WindSpeedMS"),
        series("WindDirection"),
    )
    require(result.temperature.size > 0) { "FMI has no forecast for this place" }
    return result
}
