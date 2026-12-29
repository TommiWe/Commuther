package fi.commuther.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.commuther.core.Commute
import fi.commuther.core.DatedWindow
import fi.commuther.core.PointForecast
import fi.commuther.core.RideWeather
import fi.commuther.core.departures
import fi.commuther.core.fmiUrl
import fi.commuther.core.nextWindow
import fi.commuther.core.optimalWindow
import fi.commuther.core.pair
import fi.commuther.core.pointAt
import fi.commuther.core.rideWeather
import fi.commuther.core.sampleFractions
import fi.commuther.core.toInstant
import fi.commuther.data.Store
import fi.commuther.data.fetchForecast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

sealed interface Screen {
    data object Main : Screen
    data object Graphs : Screen
    data object Routes : Screen
    data object AddCommute : Screen
    data object PickOnMap : Screen
    data class Options(val id: String) : Screen
}

data class Outlook(
    val window: DatedWindow? = null,
    val departures: List<Instant> = emptyList(),
    val rides: List<RideWeather?> = emptyList(),
    val best: IntRange? = null,
    /** The window is so far off that naming a best time would be guesswork. */
    val tooEarly: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var commutes by mutableStateOf(store.load())
        private set
    var currentId by mutableStateOf(commutes.firstOrNull()?.id)
    val stack = mutableStateListOf<Screen>(Screen.Main)
    val screen get() = stack.last()

    val outlooks = mutableStateMapOf<String, Outlook>()
    val selected = mutableStateMapOf<String, Int>()

    private val jobs = mutableMapOf<String, Job>()
    private val cache = mutableMapOf<String, Pair<Instant, PointForecast>>()

    fun open(screen: Screen) {
        stack.add(screen)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun home() {
        while (stack.size > 1) back()
    }

    fun commute(id: String?) = commutes.firstOrNull { it.id == id }

    private fun persist(list: List<Commute>) {
        commutes = list
        store.save(list)
    }

    fun add(commute: Commute, pairWith: String? = null) {
        var list = commutes + commute
        if (pairWith != null) list = pair(list, commute.id, pairWith)
        persist(list)
        currentId = commute.id
        home()
        open(Screen.Options(commute.id))
    }

    fun update(commute: Commute) {
        persist(commutes.map { if (it.id == commute.id) commute else it })
        refresh(commute.id)
    }

    fun setPair(id: String, otherId: String?) = persist(pair(commutes, id, otherId))

    fun delete(id: String) {
        persist(pair(commutes, id, null).filter { it.id != id })
        jobs.remove(id)?.cancel()
        outlooks.remove(id)
        selected.remove(id)
        if (currentId == id) currentId = commutes.firstOrNull()?.id
        home()
    }

    /** Recomputes one commute. Downloaded forecasts are reused for 15 minutes. */
    fun refresh(id: String) {
        val commute = commute(id) ?: return
        jobs.remove(id)?.cancel()
        val now = ZonedDateTime.now()
        val window = nextWindow(commute, now)
        if (window == null) {
            outlooks[id] = Outlook()
            return
        }
        val times = departures(window, now)
        val previous = outlooks[id]?.takeIf { it.window == window && it.departures == times }
        if (previous == null) selected.remove(id)
        outlooks[id] = previous?.copy(loading = true, error = null)
            ?: Outlook(window = window, departures = times, rides = times.map { null }, loading = true)

        jobs[id] = viewModelScope.launch {
            outlooks[id] = try {
                val from = toInstant(window.date, window.start, now.zone)
                val to = toInstant(window.date, window.end, now.zone)
                    .plusSeconds(commute.durationMin * 60L)
                val fractions = sampleFractions(commute.points)
                val forecasts = coroutineScope {
                    fractions.map { async { forecast(fmiUrl(pointAt(commute.points, it), from, to)) } }.awaitAll()
                }
                val rides = rideWeather(commute.points, commute.durationMin, times, fractions, forecasts)
                Outlook(
                    window = window,
                    departures = times,
                    rides = rides,
                    best = optimalWindow(rides),
                    tooEarly = Duration.between(now.toInstant(), from).toHours() >= 6,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Outlook(
                    window = window,
                    departures = times,
                    rides = times.map { null },
                    error = e.message ?: "Could not get the forecast",
                )
            }
        }
    }

    private suspend fun forecast(url: String): PointForecast {
        cache[url]?.let { (at, value) ->
            if (Duration.between(at, Instant.now()).toMinutes() < 15) return value
        }
        return fetchForecast(url).also { cache[url] = Instant.now() to it }
    }
}
