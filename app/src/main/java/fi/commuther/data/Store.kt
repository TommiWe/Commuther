package fi.commuther.data

import android.content.Context
import android.util.AtomicFile
import fi.commuther.core.Commute
import fi.commuther.core.DatedWindow
import fi.commuther.core.GeoPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Commutes live in one JSON file in the app's private storage. */
class Store(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "commutes.json"))

    fun load(): List<Commute> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(file.readFully().decodeToString())
            List(array.length()) { fromJson(array.getJSONObject(it)) }
        }.getOrElse {
            // Keep the unreadable file for inspection instead of overwriting it on the next save.
            file.baseFile.copyTo(File(file.baseFile.path + ".broken"), overwrite = true)
            emptyList()
        }
    }

    fun save(commutes: List<Commute>) {
        val bytes = JSONArray(commutes.map(::toJson)).toString().toByteArray()
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private fun toJson(c: Commute) = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .put("points", JSONArray(c.points.map { JSONArray().put(it.lat).put(it.lon) }))
        .put("duration", c.durationMin)
        .put("recurring", c.recurring)
        .put("days", JSONArray(c.days.sorted()))
        .put("start", c.windowStart)
        .put("end", c.windowEnd)
        .put(
            "dates",
            JSONArray(c.dates.map { JSONObject().put("date", it.date.toString()).put("start", it.start).put("end", it.end) }),
        )
        .put("paired", c.pairedId ?: JSONObject.NULL)

    private fun fromJson(o: JSONObject): Commute {
        val points = o.getJSONArray("points")
        val days = o.getJSONArray("days")
        val dates = o.getJSONArray("dates")
        return Commute(
            id = o.getString("id"),
            name = o.getString("name"),
            points = List(points.length()) {
                val p = points.getJSONArray(it)
                GeoPoint(p.getDouble(0), p.getDouble(1))
            },
            durationMin = o.getInt("duration"),
            recurring = o.getBoolean("recurring"),
            days = List(days.length()) { days.getInt(it) }.toSet(),
            windowStart = o.getInt("start"),
            windowEnd = o.getInt("end"),
            dates = List(dates.length()) {
                val d = dates.getJSONObject(it)
                DatedWindow(LocalDate.parse(d.getString("date")), d.getInt("start"), d.getInt("end"))
            },
            pairedId = if (o.isNull("paired")) null else o.getString("paired"),
        )
    }
}
