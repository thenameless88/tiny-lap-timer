package hu.fpvkorido.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val PilotColors = listOf(
    Color(0xFFFFC400), Color(0xFF00B8D4), Color(0xFFFF4081), Color(0xFF76FF03),
    Color(0xFFFF6D00), Color(0xFFB388FF), Color(0xFFFFFFFF), Color(0xFF1DE9B6),
)
fun pilotColor(i: Int) = PilotColors[((i % PilotColors.size) + PilotColors.size) % PilotColors.size]

val Good = Color(0xFF43A047)
val Bad = Color(0xFFE53935)
val EnterColor = Color(0xFFFFA000)
val ExitColor = Color(0xFF29B6F6)

private val Scheme = darkColorScheme(
    primary = Color(0xFFFFC400), onPrimary = Color.Black,
    secondary = Color(0xFF00B8D4), onSecondary = Color.Black,
    background = Color(0xFF101418), surface = Color(0xFF101418),
    surfaceVariant = Color(0xFF1D252D), surfaceContainer = Color(0xFF182028),
    surfaceContainerHigh = Color(0xFF1D252D), surfaceContainerHighest = Color(0xFF243039),
)

@Composable
fun AppTheme(scale: Float = 1f, content: @Composable () -> Unit) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density * scale, d.fontScale),
    ) { MaterialTheme(colorScheme = Scheme, content = content) }
}

/** live RSSI as a bar, with the EnterAt / ExitAt marks */
@Composable
fun RssiMeter(rssi: Int, enter: Int, exit: Int, crossing: Boolean, modifier: Modifier = Modifier) {
    val bar = if (crossing) Good else MaterialTheme.colorScheme.secondary
    Canvas(modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF2A343D))) {
        val w = size.width
        drawRect(bar, size = size.copy(width = w * rssi.coerceIn(0, 255) / 255f))
        drawLine(EnterColor, Offset(w * enter / 255f, 0f), Offset(w * enter / 255f, size.height), 4f)
        drawLine(ExitColor, Offset(w * exit / 255f, 0f), Offset(w * exit / 255f, size.height), 4f)
    }
}

/** the last few seconds of RSSI with the threshold lines */
@Composable
fun Sparkline(values: IntArray, enter: Int, exit: Int, color: Color, modifier: Modifier = Modifier, height: Dp = 56.dp) {
    Canvas(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(6.dp)).background(Color(0xFF151C22))) {
        if (values.isEmpty()) return@Canvas
        val lo = 0f
        val hi = 255f
        fun y(v: Int) = size.height - (v - lo) / (hi - lo) * size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        drawLine(EnterColor, Offset(0f, y(enter)), Offset(size.width, y(enter)), 2f, pathEffect = dash)
        drawLine(ExitColor, Offset(0f, y(exit)), Offset(size.width, y(exit)), 2f, pathEffect = dash)
        val p = Path()
        val dx = size.width / (values.size - 1).coerceAtLeast(1)
        values.forEachIndexed { i, v -> if (i == 0) p.moveTo(0f, y(v)) else p.lineTo(i * dx, y(v)) }
        drawPath(p, color, style = Stroke(width = 3f))
    }
}

val CompactPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp)

/** label  −  value  +  in one short row */
@Composable
fun MiniStepper(label: String, value: Int, color: Color, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = color, modifier = Modifier.width(36.dp))
        FilledTonalButton(onClick = onMinus, modifier = Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("−", fontSize = 20.sp) }
        Text("$value", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        FilledTonalButton(onClick = onPlus, modifier = Modifier.size(40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("+", fontSize = 20.sp) }
    }
}

/** a −  value  + control with big touch targets */
@Composable
fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.width(72.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = color)
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        FilledTonalButton(onClick = onMinus, modifier = Modifier.size(52.dp), contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("−", fontSize = 24.sp) }
        FilledTonalButton(onClick = onPlus, modifier = Modifier.size(52.dp), contentPadding = ButtonDefaults.TextButtonContentPadding) { Text("+", fontSize = 24.sp) }
    }
}

@Composable
fun BigButton(text: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, height: Dp = 72.dp) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().height(height),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        shape = RoundedCornerShape(16.dp),
    ) { Text(text, fontSize = 26.sp, fontWeight = FontWeight.Black) }
}

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 6.dp))
        content()
    }
}

@Composable
fun ColorDot(color: Color, size: Dp = 14.dp) = Box(Modifier.size(size).clip(RoundedCornerShape(50)).background(color))

fun clock(ms: Long): String {
    val t = kotlin.math.abs(ms)
    val s = t / 1000
    return (if (ms < 0) "−" else "") + "%d:%02d.%d".format(s / 60, s % 60, (t % 1000) / 100)
}
