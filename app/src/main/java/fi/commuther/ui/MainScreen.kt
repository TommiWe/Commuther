package fi.commuther.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import fi.commuther.core.Commute
import fi.commuther.core.RideWeather
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val timeFormat = DateTimeFormatter.ofPattern("H:mm")
private val dayFormat = DateTimeFormatter.ofPattern("EEE d.M.", Locale.ENGLISH)

fun clock(time: Instant): String = timeFormat.format(time.atZone(ZoneId.systemDefault()))

@Composable
fun MainScreen(vm: MainViewModel) {
    val current = vm.commute(vm.currentId)
    if (current == null) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("No commutes yet", fontSize = 28.sp)
            Spacer(Modifier.height(24.dp))
            Button(onClick = { vm.open(Screen.AddCommute) }) { Text("Add new commute", fontSize = 22.sp) }
        }
        return
    }

    // A pair keeps the order of the list, so swiping does not reshuffle the pages.
    val pages = vm.commutes.filter { it.id == current.id || it.id == current.pairedId }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().weight(0.36f)) {
            RouteMap(current.points, Modifier.fillMaxSize(), headroom = 0.8)
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FilledTonalButton(onClick = { vm.open(Screen.Routes) }) { Text("My routes", fontSize = 18.sp) }
                FilledTonalButton(onClick = { vm.open(Screen.Options(current.id)) }) {
                    Text("Route options", fontSize = 18.sp)
                }
            }
        }

        key(pages.map { it.id }) {
            val pager = rememberPagerState(
                initialPage = pages.indexOfFirst { it.id == current.id }.coerceAtLeast(0),
            ) { pages.size }
            val scope = rememberCoroutineScope()
            LaunchedEffect(pager.settledPage) { vm.currentId = pages[pager.settledPage].id }

            HorizontalPager(pager, Modifier.fillMaxWidth().weight(0.64f)) { page ->
                Box(Modifier.fillMaxSize()) {
                    CommutePanel(vm, pages[page])
                    if (pages.size > 1) {
                        val other = 1 - page
                        Box(
                            Modifier
                                .align(if (page == 0) Alignment.CenterEnd else Alignment.CenterStart)
                                .size(22.dp, 120.dp)
                                .background(Color.Gray, RoundedCornerShape(6.dp))
                                .clickable { scope.launch { pager.animateScrollToPage(other) } },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (page == 0) "›" else "‹", color = Color.White, fontSize = 28.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommutePanel(vm: MainViewModel, commute: Commute) {
    // Also runs when the app returns to the foreground, so times and forecasts stay current.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh(commute.id) }

    val outlook = vm.outlooks[commute.id] ?: return
    var help by remember { mutableStateOf<Pair<String, String>?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val window = outlook.window
        if (window == null) {
            Text(commute.name, fontSize = 22.sp)
            Text(
                "No upcoming commute. Add days or dates in Route options.",
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
            )
            return@Column
        }

        Text("${commute.name} · ${dayFormat.format(window.date)}", fontSize = 18.sp, color = Color.DarkGray)
        Text("Time of departure", fontSize = 26.sp)

        val times = outlook.departures
        val index = (vm.selected[commute.id] ?: 0).coerceIn(0, times.lastIndex)
        if (times.size > 1) {
            Slider(
                value = index.toFloat(),
                onValueChange = { vm.selected[commute.id] = it.roundToInt() },
                valueRange = 0f..times.lastIndex.toFloat(),
                steps = (times.size - 2).coerceAtLeast(0),
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(clock(times.first()), fontSize = 16.sp)
            Text(clock(times[index]), Modifier.weight(1f), fontSize = 30.sp, textAlign = TextAlign.Center)
            Text(clock(times.last()), fontSize = 16.sp)
        }

        val best = outlook.best
        val bestText = when {
            outlook.loading -> "…"
            outlook.tooEarly -> "Available later"
            best == null -> "Not available"
            best.first == best.last -> clock(times[best.first])
            else -> "${clock(times[best.first])}–${clock(times[best.last])}"
        }
        Text("Optimal window: $bestText", fontSize = 20.sp)

        val error = outlook.error
        val ride = outlook.rides.getOrNull(index)
        when {
            error != null -> {
                Text(error, fontSize = 18.sp, color = HeadwindColor, textAlign = TextAlign.Center)
                Button(onClick = { vm.refresh(commute.id) }) { Text("Try again", fontSize = 20.sp) }
            }
            ride != null -> WeatherRows(ride, onHelp = { help = it }, onGraphs = { vm.open(Screen.Graphs) })
            outlook.loading -> CircularProgressIndicator(Modifier.padding(24.dp))
            else -> Text(
                "FMI has no forecast for this time yet.",
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
            )
        }
    }

    help?.let { (title, text) ->
        AlertDialog(
            onDismissRequest = { help = null },
            confirmButton = { TextButton(onClick = { help = null }) { Text("OK", fontSize = 20.sp) } },
            title = { Text(title) },
            text = { Text(text, fontSize = 20.sp) },
        )
    }
}

private fun degrees(min: Double, max: Double): String {
    val low = min.roundToInt()
    val high = max.roundToInt()
    return when {
        low == high -> "$low °C"
        low < 0 -> "$low to $high °C"
        else -> "$low–$high °C"
    }
}

@Composable
private fun WeatherRows(ride: RideWeather, onHelp: (Pair<String, String>) -> Unit, onGraphs: () -> Unit) {
    val icon = Modifier.size(56.dp)

    @Composable
    fun row(
        title: String,
        explanation: String,
        symbol: @Composable () -> Unit,
        value: String,
        color: Color,
        extra: @Composable () -> Unit = {},
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { onHelp(title to explanation) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            symbol()
            Spacer(Modifier.width(28.dp))
            Text(value, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = color)
            Spacer(Modifier.width(16.dp))
            extra()
        }
    }

    Spacer(Modifier.height(8.dp))
    row(
        "Temperature",
        "Lowest and highest temperature along your route during the ride.",
        { ThermometerIcon(icon) },
        degrees(ride.minTemp, ride.maxTemp),
        TemperatureColor,
    )
    row(
        "Rain",
        "Water expected to fall on you during the ride. The drops show how hard it rains at its heaviest.",
        { RainIcon(ride.rainDrops, icon) },
        String.format(Locale.ROOT, "%.1f mm", ride.rainMm),
        RainColor,
    )
    val windColor = when {
        ride.tailwind > 1 -> TailwindColor
        ride.tailwind < -1 -> HeadwindColor
        else -> Color.DarkGray
    }
    row(
        "Wind",
        "Average wind speed. The arrow shows where it pushes you when you head to the right: " +
            "green helps, red is against you.",
        { WindIcon(icon) },
        "${ride.windSpeed.roundToInt()} m/s",
        WindColor,
    ) {
        if (abs(ride.windSpeed) >= 0.5) WindArrow(ride.windAngle.toFloat(), windColor, Modifier.size(44.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            row(
                "Daylight",
                "Share of the ride between sunrise and sunset. Under 100 % means you need lights.",
                { SunIcon(icon) },
                "${ride.daylight} %",
                SunColor,
            )
        }
        FilledTonalButton(onClick = onGraphs, shape = RoundedCornerShape(10.dp)) {
            Text("📈", fontSize = 28.sp)
        }
    }
}
