package fi.commuther.core

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.InputStream
import java.time.Duration
import java.time.OffsetDateTime
import javax.xml.parsers.SAXParserFactory

/** [durationMin] is null when the file has no timestamps, as with planned routes. */
data class GpxTrack(val points: List<GeoPoint>, val durationMin: Int?)

fun parseGpx(input: InputStream): GpxTrack {
    val track = mutableListOf<GeoPoint>()
    val route = mutableListOf<GeoPoint>()
    val times = mutableListOf<OffsetDateTime>()

    val handler = object : DefaultHandler() {
        val text = StringBuilder()
        var inTrackPoint = false

        override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
            text.setLength(0)
            val tag = qName.substringAfter(':')
            if (tag != "trkpt" && tag != "rtept") return
            val lat = attributes.getValue("lat")?.toDoubleOrNull() ?: return
            val lon = attributes.getValue("lon")?.toDoubleOrNull() ?: return
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return
            if (tag == "trkpt") {
                track += GeoPoint(lat, lon)
                inTrackPoint = true
            } else {
                route += GeoPoint(lat, lon)
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            text.append(ch, start, length)
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName.substringAfter(':')) {
                "trkpt" -> inTrackPoint = false
                "time" -> if (inTrackPoint) {
                    runCatching { OffsetDateTime.parse(text.toString().trim()) }.onSuccess { times += it }
                }
            }
        }
    }

    SAXParserFactory.newInstance().newSAXParser().parse(input, handler)

    val points = if (track.size >= 2) track else route
    require(points.size >= 2) { "The file has no track or route" }
    val minutes = if (times.size >= 2) {
        Duration.between(times.first(), times.last()).toMinutes().toInt().takeIf { it in 1..600 }
    } else {
        null
    }
    return GpxTrack(points.toList(), minutes)
}

/** Drops points closer than [minStepM] to the previous kept one, to keep storage and drawing light. */
fun thin(points: List<GeoPoint>, minStepM: Double = 20.0): List<GeoPoint> {
    if (points.size <= 2) return points
    val kept = mutableListOf(points.first())
    for (p in points.subList(1, points.size - 1)) {
        if (distanceM(kept.last(), p) >= minStepM) kept += p
    }
    kept += points.last()
    return kept
}
