package fi.commuther.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.commuther.core.Commute
import fi.commuther.core.GeoPoint
import fi.commuther.core.parseGpx
import fi.commuther.core.routeLengthM
import fi.commuther.core.thin
import fi.commuther.data.fetchBikeRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

private fun newId() = UUID.randomUUID().toString()

/** Used when a GPX file carries no timestamps. */
private const val DEFAULT_SPEED_M_PER_MIN = 17_000.0 / 60

@Composable
fun AddCommuteScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf<Commute?>(null) }

    fun named() = name.trim().ifEmpty { "Commute ${vm.commutes.size + 1}" }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val commute = withContext(Dispatchers.IO) {
                    val track = context.contentResolver.openInputStream(uri)!!.use(::parseGpx)
                    val points = thin(track.points)
                    val duration = track.durationMin
                        ?: (routeLengthM(points) / DEFAULT_SPEED_M_PER_MIN).roundToInt().coerceIn(1, 600)
                    Commute(newId(), named(), points, duration)
                }
                vm.add(commute)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Could not read the GPX file: ${e.message}"
            }
        }
    }

    Page("Add new commute") {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        // GPX files have no reliable MIME type, so any file can be chosen.
        WideButton("Upload GPX file") { openFile.launch(arrayOf("*/*")) }
        WideButton("Choose start and finish") {
            vm.open(Screen.PickOnMap)
        }
        if (vm.commutes.isNotEmpty()) WideButton("Use existing route") { choosing = true }
        message?.let { Text(it, color = HeadwindColor, fontSize = 18.sp) }
        WideButton("Return") { vm.back() }
    }

    if (choosing) {
        ChoiceDialog("Existing route", vm.commutes.map { it.name }, { choosing = false }) { index ->
            source = vm.commutes[index]
            choosing = false
        }
    }
    source?.let { original ->
        ChoiceDialog("Direction", listOf("Return trip (reversed)", "Same direction"), { source = null }) { index ->
            source = null
            val reversed = index == 0
            val commute = Commute(
                id = newId(),
                name = name.trim().ifEmpty { if (reversed) "${original.name} return" else "${original.name} copy" },
                points = if (reversed) original.points.reversed() else original.points,
                durationMin = original.durationMin,
                days = original.days,
                windowStart = if (reversed) 16 * 60 else original.windowStart,
                windowEnd = if (reversed) 18 * 60 else original.windowEnd,
            )
            // A new return trip is paired at once, unless the original already has a partner.
            vm.add(commute, pairWith = original.id.takeIf { reversed && original.pairedId == null })
        }
    }
}

@Composable
fun PickOnMapScreen(vm: MainViewModel) {
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(emptyList<GeoPoint>()) }
    var route by remember { mutableStateOf(emptyList<GeoPoint>()) }
    var minutes by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }

    fun search(from: GeoPoint, to: GeoPoint) {
        busy = true
        message = null
        scope.launch {
            try {
                val found = fetchBikeRoute(from, to)
                route = thin(found.points)
                minutes = found.durationMin
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "No route found: ${e.message}"
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val hint = message ?: when {
            busy -> "Finding a cycling route…"
            picked.isEmpty() -> "Tap your start"
            picked.size == 1 -> "Tap your finish"
            else -> "About $minutes min by bike"
        }
        Text(hint, Modifier.padding(12.dp), fontSize = 22.sp, textAlign = TextAlign.Center)
        RouteMap(
            route,
            Modifier.fillMaxWidth().weight(1f),
            markers = picked,
            onTap = { point ->
                if (picked.size < 2 && !busy) {
                    picked = picked + point
                    if (picked.size == 2) search(picked[0], picked[1])
                }
            },
        )
        OutlinedTextField(
            name,
            { name = it },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            label = { Text("Name") },
            singleLine = true,
        )
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FilledTonalButton(onClick = { vm.back() }) { Text("Return", fontSize = 18.sp) }
            FilledTonalButton(onClick = { picked = emptyList(); route = emptyList(); message = null }, enabled = !busy) {
                Text("Clear", fontSize = 18.sp)
            }
            Button(
                onClick = {
                    val title = name.trim().ifEmpty { "Commute ${vm.commutes.size + 1}" }
                    vm.add(Commute(newId(), title, route, minutes))
                },
                enabled = route.size >= 2 && !busy,
            ) { Text("Save", fontSize = 18.sp) }
        }
    }
}
