package fi.commuther.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

private class Line(
    val label: String,
    val color: Color,
    val values: List<Double?>,
    val min: Double,
    val max: Double,
    val format: String = "%.0f",
)

private fun List<Double?>.low(default: Double) = filterNotNull().minOrNull() ?: default
private fun List<Double?>.high(default: Double) = filterNotNull().maxOrNull() ?: default

@Composable
fun GraphScreen(vm: MainViewModel) {
    val outlook = vm.outlooks[vm.currentId]
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (outlook != null) {
            val times = outlook.departures.map(::clock)
            val temperature = outlook.rides.map { it?.avgTemp }
            val rain = outlook.rides.map { it?.rainMm }
            val tail = outlook.rides.map { it?.tailwind }
            val light = outlook.rides.map { it?.daylight?.toDouble() }

            // Ranges are chosen so that the four grid steps are round numbers.
            val coldest = floor((temperature.low(0.0) - 1) / 2) * 2
            val warmest = coldest + maxOf(1.0, ceil((temperature.high(5.0) + 1 - coldest) / 4)) * 4
            Chart(
                "Temperature & rain",
                times,
                Line(
                    "Avg. temperature (°C)", TemperatureColor, temperature,
                    coldest, warmest,
                ),
                Line("Rain (mm)", RainColor, rain, 0.0, maxOf(2.0, ceil(rain.high(0.0) / 2) * 2), "%.1f"),
            )
            Spacer(Modifier.height(24.dp))
            val wind = maxOf(4.0, ceil(maxOf(-tail.low(0.0), tail.high(0.0)) / 2) * 2)
            Chart(
                "Tailwind & daylight",
                times,
                Line("Tailwind (m/s)", WindColor, tail, -wind, wind),
                Line("Daylight (%)", SunColor, light, 0.0, 100.0),
            )
        }
        Spacer(Modifier.height(24.dp))
        FilledTonalButton(onClick = { vm.back() }) { Text("Return", fontSize = 24.sp) }
    }
}

@Composable
private fun Chart(title: String, times: List<String>, left: Line, right: Line) {
    Column(Modifier.fillMaxWidth()) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("● ${left.label}", color = left.color, fontSize = 17.sp)
            Text("● ${right.label}", color = right.color, fontSize = 17.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(260.dp)) {
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 16.sp.toPx()
                textAlign = Paint.Align.CENTER
            }
            val side = 36.dp.toPx()
            val top = 24.dp.toPx()
            val bottom = size.height - 34.dp.toPx()
            val width = size.width - 2 * side
            val count = times.size
            val step = if (count > 1) width / (count - 1) else 0f
            // Label only as many points as fit without overlapping at this text size.
            val every = ceil(count / 5.0).toInt().coerceAtLeast(1)
            fun x(i: Int) = if (count > 1) side + i * step else side + width / 2

            for (tick in 0..4) {
                val y = bottom - (bottom - top) * tick / 4
                drawLine(Color.LightGray, Offset(side, y), Offset(size.width - side, y), 1.dp.toPx())
                axisLabel(left, tick, side / 2 - 4.dp.toPx(), y, text)
                axisLabel(right, tick, size.width - side / 2 + 4.dp.toPx(), y, text)
            }

            times.forEachIndexed { i, time ->
                if (i % every == 0) {
                    text.color = Color.Black.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(time, x(i), size.height - 6.dp.toPx(), text)
                }
            }

            listOf(left to -8.dp.toPx(), right to 20.dp.toPx()).forEach { (line, offset) ->
                var previous: Offset? = null
                line.values.forEachIndexed { i, value ->
                    if (value == null) {
                        previous = null
                        return@forEachIndexed
                    }
                    val f = ((value - line.min) / (line.max - line.min)).toFloat().coerceIn(0f, 1f)
                    val point = Offset(x(i), bottom - (bottom - top) * f)
                    previous?.let { drawLine(line.color, it, point, 3.dp.toPx()) }
                    drawCircle(line.color, 4.dp.toPx(), point)
                    if (i % every == 0) {
                        text.color = line.color.toArgb()
                        drawContext.canvas.nativeCanvas.drawText(
                            String.format(Locale.ROOT, line.format, value), point.x,
                            // Labels under the lowest points would run into the time axis.
                            if (point.y + offset > bottom) point.y - 8.dp.toPx() else point.y + offset, text,
                        )
                    }
                    previous = point
                }
            }
        }
    }
}

private fun DrawScope.axisLabel(line: Line, tick: Int, x: Float, y: Float, paint: Paint) {
    val value = line.min + (line.max - line.min) * tick / 4
    val whole = value == floor(value)
    paint.color = line.color.toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        String.format(Locale.ROOT, if (whole) "%.0f" else "%.1f", value), x, y + paint.textSize / 3, paint,
    )
}
