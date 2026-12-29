package fi.commuther.data

import fi.commuther.core.GeoPoint
import fi.commuther.core.PointForecast
import fi.commuther.core.parseFmi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val USER_AGENT = "Commuther/0.1 (https://github.com/TommiWe/Commuther)"

data class BikeRoute(val points: List<GeoPoint>, val durationMin: Int)

private suspend fun <T> get(url: String, read: (InputStream) -> T): T = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        if (connection.responseCode != 200) {
            throw IOException("${connection.url.host} answered ${connection.responseCode}")
        }
        connection.inputStream.use(read)
    } finally {
        connection.disconnect()
    }
}

suspend fun fetchForecast(url: String): PointForecast = get(url, ::parseFmi)

/** Cycling route from the FOSSGIS OpenStreetMap routing server. */
suspend fun fetchBikeRoute(from: GeoPoint, to: GeoPoint): BikeRoute {
    val url = String.format(
        Locale.ROOT,
        "https://routing.openstreetmap.de/routed-bike/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
        from.lon, from.lat, to.lon, to.lat,
    )
    return get(url) { input ->
        val route = JSONObject(input.readBytes().decodeToString()).getJSONArray("routes").getJSONObject(0)
        val line = route.getJSONObject("geometry").getJSONArray("coordinates")
        BikeRoute(
            points = List(line.length()) {
                val c = line.getJSONArray(it)
                GeoPoint(c.getDouble(1), c.getDouble(0))
            },
            durationMin = Math.round(route.getDouble("duration") / 60).toInt().coerceAtLeast(1),
        )
    }
}
