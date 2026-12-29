package fi.commuther.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

val TemperatureColor = Color(0xFFE31B1B)
val RainColor = Color(0xFF3A00E6)
val WindColor = Color(0xFF5B7A99)
val SunColor = Color(0xFF8A6200)
val TailwindColor = Color(0xFF1B7F2A)
val HeadwindColor = Color(0xFFA5140A)

/** All icons are drawn on a 100 × 100 grid. */
@Composable
private fun Icon(modifier: Modifier, draw: DrawScope.(u: Float) -> Unit) {
    Canvas(modifier) { draw(size.minDimension / 100f) }
}

private fun stroke(u: Float) = Stroke(width = 8 * u, cap = StrokeCap.Round)

private fun DrawScope.line(u: Float, color: Color, x1: Int, y1: Int, x2: Int, y2: Int) =
    drawLine(color, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), 8 * u, StrokeCap.Round)

@Composable
fun ThermometerIcon(modifier: Modifier) = Icon(modifier) { u ->
    drawRoundRect(TemperatureColor, Offset(38 * u, 6 * u), Size(24 * u, 66 * u), CornerRadius(12 * u), style = stroke(u))
    drawCircle(TemperatureColor, 21 * u, Offset(50 * u, 74 * u), style = stroke(u))
    drawCircle(TemperatureColor, 10 * u, Offset(50 * u, 74 * u))
    line(u, TemperatureColor, 50, 34, 50, 72)
}

/** A cloud with [drops] (0–4) raindrops. */
@Composable
fun RainIcon(drops: Int, modifier: Modifier) = Icon(modifier) { u ->
    val cloud = Path().apply {
        moveTo(28 * u, 62 * u)
        arcTo(Rect(8 * u, 30 * u, 40 * u, 62 * u), 90f, 165f, false)
        arcTo(Rect(24 * u, 8 * u, 70 * u, 54 * u), 190f, 150f, false)
        arcTo(Rect(58 * u, 28 * u, 92 * u, 62 * u), 265f, 185f, false)
        close()
    }
    drawPath(cloud, RainColor, style = stroke(u))
    repeat(drops.coerceIn(0, 4)) { i ->
        val x = 50 + (i - (drops - 1) / 2f) * 19
        drawLine(RainColor, Offset((x + 4) * u, 73 * u), Offset((x - 4) * u, 93 * u), 8 * u, StrokeCap.Round)
    }
}

@Composable
fun WindIcon(modifier: Modifier) = Icon(modifier) { u ->
    fun gust(y: Int, end: Int, up: Boolean) {
        val path = Path().apply {
            moveTo(8 * u, y * u)
            lineTo(end * u, y * u)
            val top = if (up) y - 22 else y
            arcTo(Rect((end - 11) * u, top * u, (end + 11) * u, (top + 22) * u), if (up) 90f else 270f, if (up) -250f else 250f, false)
        }
        drawPath(path, WindColor, style = stroke(u))
    }
    gust(38, 56, true)
    gust(52, 78, true)
    gust(66, 60, false)
}

@Composable
fun SunIcon(modifier: Modifier) = Icon(modifier) { u ->
    drawArc(Color(0xFFFFE600), 180f, 180f, true, Offset(28 * u, 40 * u), Size(44 * u, 44 * u))
    drawArc(Color.Black, 180f, 180f, false, Offset(28 * u, 40 * u), Size(44 * u, 44 * u), style = stroke(u))
    line(u, Color.Black, 8, 62, 92, 62)
    line(u, Color.Black, 22, 78, 78, 78)
    line(u, Color.Black, 50, 14, 50, 26)
    line(u, Color.Black, 20, 30, 29, 39)
    line(u, Color.Black, 80, 30, 71, 39)
}

/** Which way the wind blows as seen by a rider heading to the right of the screen. */
@Composable
fun WindArrow(angle: Float, color: Color, modifier: Modifier) = Icon(modifier) { u ->
    rotate(angle) {
        line(u, color, 12, 50, 86, 50)
        line(u, color, 62, 26, 86, 50)
        line(u, color, 62, 74, 86, 50)
    }
}
