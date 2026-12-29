package fi.commuther.core

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.URL
import java.time.Instant

/** Calls the real FMI service. Runs only when LIVE_TESTS is set, so ordinary builds stay offline. */
class LiveServiceTest {
    @Test
    fun fmiAnswersInTheExpectedShape() {
        assumeTrue(System.getenv("LIVE_TESTS") != null)
        val now = Instant.now()
        val url = fmiUrl(GeoPoint(60.18, 24.89), now.plusSeconds(3600), now.plusSeconds(6 * 3600))
        val forecast = URL(url).openStream().use(::parseFmi)
        println("FMI forecast until ${forecast.temperature.end}")
        val time = now.plusSeconds(3 * 3600)
        assertTrue("temperature", forecast.temperature.at(time) != null)
        assertTrue("rain", forecast.rain.at(time) != null)
        assertTrue("wind speed", forecast.windSpeed.at(time) != null)
        assertTrue("wind direction", forecast.windFrom.directionAt(time) != null)
    }
}
