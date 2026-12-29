package fi.commuther.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.commuther.core.Commute
import fi.commuther.core.DatedWindow
import fi.commuther.core.formatMinutes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun Page(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 30.sp)
        HorizontalDivider()
        content()
    }
}

@Composable
fun WideButton(text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(text, fontSize = 20.sp)
    }
}

@Composable
fun RoutesScreen(vm: MainViewModel) = Page("My routes") {
    vm.commutes.forEach { commute ->
        WideButton("${commute.name}  ›") {
            vm.currentId = commute.id
            vm.home()
        }
    }
    WideButton("Add new commute  +") { vm.open(Screen.AddCommute) }
    WideButton("Return") { vm.back() }
}

/** A list to choose from; [onPick] gets the index. */
@Composable
fun ChoiceDialog(title: String, options: List<String>, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEachIndexed { index, option ->
                    Text(option, Modifier.fillMaxWidth().clickable { onPick(index) }.padding(vertical = 14.dp), fontSize = 20.sp)
                }
            }
        },
    )
}

@Composable
private fun TextDialog(title: String, initial: String, numeric: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onDone(value.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value,
                { value = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
            )
        },
    )
}

private fun pickTime(context: Context, title: String, initial: Int, onPick: (Int) -> Unit) {
    TimePickerDialog(context, { _, hour, minute -> onPick(hour * 60 + minute) }, initial / 60, initial % 60, true)
        .apply { setTitle(title) }
        .show()
}

/** Asks for the earliest and then the latest departure. An end before the start is moved after it. */
private fun pickWindow(context: Context, start: Int, end: Int, onPick: (Int, Int) -> Unit) {
    pickTime(context, "Earliest departure", start) { from ->
        pickTime(context, "Latest departure", maxOf(end, from)) { to ->
            onPick(from, if (to >= from) to else minOf(from + 60, 23 * 60 + 59))
        }
    }
}

private val dateFormat = DateTimeFormatter.ofPattern("EEE d.M.yyyy", Locale.ENGLISH)

private fun dayName(day: Int) = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

private fun daysText(days: Set<Int>) = when (days) {
    emptySet<Int>() -> "None"
    setOf(1, 2, 3, 4, 5) -> "Mon–Fri"
    (1..7).toSet() -> "Every day"
    else -> days.sorted().joinToString(" ", transform = ::dayName)
}

@Composable
private fun Setting(label: String, value: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 20.sp)
        FilledTonalButton(onClick = onClick) {
            Text("${value.take(14)}${if (value.length > 14) "…" else ""}  ›", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private enum class Dialog { Days, Duration, Rename, Pair, Delete }

@Composable
fun OptionsScreen(vm: MainViewModel, id: String) {
    val commute: Commute = vm.commute(id) ?: return
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var dateToRemove by remember { mutableStateOf<DatedWindow?>(null) }
    val partner = vm.commute(commute.pairedId)

    Page("Route options") {
        Text(commute.name, fontSize = 22.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Recurring", Modifier.weight(1f), fontSize = 20.sp)
            Switch(commute.recurring, { vm.update(commute.copy(recurring = it)) })
        }
        if (commute.recurring) {
            Setting("Days", daysText(commute.days)) { dialog = Dialog.Days }
            Setting("Time window", "${formatMinutes(commute.windowStart)}–${formatMinutes(commute.windowEnd)}") {
                pickWindow(context, commute.windowStart, commute.windowEnd) { from, to ->
                    vm.update(commute.copy(windowStart = from, windowEnd = to))
                }
            }
        } else {
            Text("Upcoming commutes", fontSize = 22.sp)
            val today = LocalDate.now()
            commute.dates.filter { it.date >= today }.forEach { dated ->
                WideButton("${dateFormat.format(dated.date)} ${formatMinutes(dated.start)}–${formatMinutes(dated.end)}") {
                    dateToRemove = dated
                }
            }
            WideButton("Add new commute  +") {
                DatePickerDialog(context, { _, year, month, day ->
                    val date = LocalDate.of(year, month + 1, day)
                    pickWindow(context, commute.windowStart, commute.windowEnd) { from, to ->
                        val dates = (commute.dates.filter { it.date >= LocalDate.now() } + DatedWindow(date, from, to))
                            .sortedWith(compareBy<DatedWindow> { it.date }.thenBy { it.start })
                        vm.update(commute.copy(dates = dates))
                    }
                }, today.year, today.monthValue - 1, today.dayOfMonth).apply {
                    datePicker.minDate = System.currentTimeMillis() - 1000
                }.show()
            }
        }
        Setting("Commute duration", "${commute.durationMin} min") { dialog = Dialog.Duration }
        Setting("Rename", commute.name) { dialog = Dialog.Rename }
        Setting("Paired route", partner?.name ?: "None") { dialog = Dialog.Pair }
        Spacer(Modifier.height(8.dp))
        WideButton("Return") { vm.back() }
        TextButton(onClick = { dialog = Dialog.Delete }) { Text("Delete commute", color = HeadwindColor, fontSize = 18.sp) }
    }

    val close = { dialog = null }
    when (dialog) {
        Dialog.Days -> AlertDialog(
            onDismissRequest = close,
            confirmButton = { TextButton(onClick = close) { Text("Done") } },
            title = { Text("Days") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    (1..7).forEach { day ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(day in commute.days, { on ->
                                vm.update(commute.copy(days = if (on) commute.days + day else commute.days - day))
                            })
                            Text(dayName(day), fontSize = 20.sp)
                        }
                    }
                }
            },
        )
        Dialog.Duration -> TextDialog("Commute duration (min)", commute.durationMin.toString(), true, close) { text ->
            text.toIntOrNull()?.takeIf { it in 1..600 }?.let { vm.update(commute.copy(durationMin = it)) }
            close()
        }
        Dialog.Rename -> TextDialog("Rename", commute.name, false, close) { text ->
            if (text.isNotEmpty()) vm.update(commute.copy(name = text))
            close()
        }
        Dialog.Pair -> {
            val others = vm.commutes.filter { it.id != id }
            ChoiceDialog("Paired route", listOf("None") + others.map { it.name }, close) { index ->
                vm.setPair(id, if (index == 0) null else others[index - 1].id)
                close()
            }
        }
        Dialog.Delete -> AlertDialog(
            onDismissRequest = close,
            confirmButton = { TextButton(onClick = { close(); vm.delete(id) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            title = { Text("Delete ${commute.name}?") },
        )
        null -> Unit
    }

    dateToRemove?.let { dated ->
        AlertDialog(
            onDismissRequest = { dateToRemove = null },
            confirmButton = {
                TextButton(onClick = {
                    vm.update(commute.copy(dates = commute.dates - dated))
                    dateToRemove = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { dateToRemove = null }) { Text("Cancel") } },
            title = { Text("Remove ${dateFormat.format(dated.date)}?") },
        )
    }
}
