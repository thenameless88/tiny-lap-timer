package hu.fpvkorido.ui

import hu.fpvkorido.en
import hu.fpvkorido.t

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.fpvkorido.AppModel
import hu.fpvkorido.data.Laps
import hu.fpvkorido.data.Pass
import hu.fpvkorido.data.PassState
import hu.fpvkorido.data.Race
import hu.fpvkorido.data.Slot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun ReviewScreen(m: AppModel, raceId: String, onBack: () -> Unit) {
    val ev by m.event.collectAsState()
    val pilots by m.pilots.collectAsState()
    val race = ev.races.firstOrNull { it.id == raceId }
    if (race == null) { LaunchedEffect(raceId) { onBack() }; return }
    var zoom by remember { mutableFloatStateOf(1f) }
    var editFormat by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun save(r: Race) = m.updateRace(r)
    fun saveSlot(i: Int, s: Slot) = save(race.copy(slots = race.slots.mapIndexed { k, x -> if (k == i) s else x }))

    val results = race.slots.map { Laps.evaluate(it, race.format) }
    val ranked = Laps.rank(results)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(t("‹ Vissza", "‹ Back"), fontSize = 18.sp) }
            Column(Modifier.weight(1f)) {
                Text(race.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(SimpleDateFormat("yyyy.MM.dd. HH:mm", Locale("hu")).format(Date(race.startedAt)) + " · " + clock(race.endMs),
                    style = MaterialTheme.typography.bodySmall)
            }
        }

        // podium
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                ranked.forEachIndexed { i, r ->
                    val color = pilotColor(pilots.firstOrNull { it.id == r.slot.pilotId }?.color ?: i)
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}.", fontSize = 22.sp, fontWeight = FontWeight.Black, color = color, modifier = Modifier.width(40.dp))
                        Text(r.slot.pilotName, fontSize = 20.sp, modifier = Modifier.weight(1f))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(t("${r.lapCount} kör · ${Laps.fmt(r.totalMs)}", "${en(r.lapCount, "lap", "laps")} · ${Laps.fmt(r.totalMs)}"), fontFamily = FontFamily.Monospace)
                            Text(t("legjobb ${Laps.fmt(r.bestLap)} · 3 egymás után ${Laps.fmt(r.best3)}", "best ${Laps.fmt(r.bestLap)} · best 3 in a row ${Laps.fmt(r.best3)}"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth().clickable { editFormat = true }) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Kiértékelés", "Scoring"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(formatSummary(race.format))
                }
                Text(t("Módosít", "Edit"), color = MaterialTheme.colorScheme.primary)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(t("Görbe nagyítás", "Curve zoom"), modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { zoom = (zoom / 1.6f).coerceAtLeast(1f) }) { Text("−", fontSize = 20.sp) }
            FilledTonalButton(onClick = { zoom = (zoom * 1.6f).coerceAtMost(12f) }) { Text("+", fontSize = 20.sp) }
        }
        Text(t("Koppintás egy jelölőre: kör törlése / visszaállítása. Hosszú nyomás a görbén: kézi áthaladás.", "Tap a marker: delete / restore the lap. Long-press the curve: add a manual pass."),
            style = MaterialTheme.typography.bodySmall)

        race.slots.forEachIndexed { i, slot ->
            val color = pilotColor(pilots.firstOrNull { it.id == slot.pilotId }?.color ?: i)
            SlotReview(slot, results[i], race, color, zoom, onChange = { saveSlot(i, it) })
        }

        OutlinedButton(onClick = { m.adoptLevels(race) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text(t("Ezek az EnterAt/ExitAt szintek legyenek a következő futamon", "Use these EnterAt/ExitAt levels for the next race"))
        }
        TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Futam törlése", "Delete race"), color = Bad) }
        Spacer(Modifier.height(24.dp))
    }

    if (editFormat) FormatDialog(race.format, onSave = { save(race.copy(format = it)); editFormat = false }, onDismiss = { editFormat = false })
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(t("Törlöd a futamot?", "Delete the race?")) },
        text = { Text(t("${race.name} minden adata törlődik.", "All data of ${race.name} is deleted.")) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; m.deleteRace(race.id); onBack() }) { Text(t("Törlés", "Delete"), color = Bad) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(t("Mégse", "Cancel")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotReview(slot: Slot, res: hu.fpvkorido.data.SlotResult, race: Race, color: Color, zoom: Float, onChange: (Slot) -> Unit) {
    var enter by remember(slot.enterAt) { mutableStateOf(slot.enterAt) }
    var exit by remember(slot.exitAt) { mutableStateOf(slot.exitAt) }
    val dirty = enter != slot.enterAt || exit != slot.exitAt

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(color, 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(slot.pilotName, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(t("${res.lapCount} kör", en(res.lapCount, "lap", "laps")), fontSize = 20.sp)
            }
            RaceChart(slot, res, race.endMs, enter, exit, color, zoom,
                onTapPass = { idx -> onChange(slot.copy(passes = slot.passes.mapIndexed { k, p -> if (k == idx) p.copy(deleted = !p.deleted) else p })) },
                onAddPass = { t -> onChange(slot.copy(passes = (slot.passes + Pass(tMs = t, manual = true)).sortedBy { it.tMs })) },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper("EnterAt", "$enter", { enter = (enter - 2).coerceAtLeast(exit + 1) }, { enter = (enter + 2).coerceAtMost(250) }, color = EnterColor)
                Stepper("ExitAt", "$exit", { exit = (exit - 2).coerceAtLeast(1) }, { exit = (exit + 2).coerceAtMost(enter - 1) }, color = ExitColor)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    onChange(slot.copy(enterAt = enter, exitAt = exit, passes = Laps.recalc(slot, enter, exit)))
                }, enabled = slot.histT.isNotEmpty(), modifier = Modifier.height(52.dp)) {
                    Text(if (dirty) t("Újraszámolás ezekkel", "Recalculate with these") else t("Újraszámolás a görbéből", "Recalculate from the curve"))
                }
                FilledTonalButton(onClick = {
                    Laps.suggest(slot)?.let { (e, x) ->
                        enter = e; exit = x
                        onChange(slot.copy(enterAt = e, exitAt = x, passes = Laps.recalc(slot, e, x)))
                    }
                }, enabled = slot.histT.size > 50, modifier = Modifier.height(52.dp)) { Text(t("Automatikus javaslat", "Suggest automatically")) }
            }

            // lap list
            res.passes.forEach { pv ->
                val p = pv.pass
                val (label, col) = when (pv.state) {
                    PassState.LAP -> t("${pv.lapNo}. kör  ${Laps.fmt(pv.lapMs)}", "lap ${pv.lapNo}  ${Laps.fmt(pv.lapMs)}") to Color.Unspecified
                    PassState.HOLESHOT -> t("rajt-áthaladás", "start pass") to Color.Gray
                    PassState.DELETED -> t("törölve", "deleted") to Bad
                    PassState.TOO_SHORT -> t("túl rövid (szűrve)", "too short (filtered)") to EnterColor
                    PassState.BEFORE_START -> t("rajt előtt", "before start") to Color.Gray
                    PassState.AFTER_FINISH -> t("cél után", "after finish") to Color.Gray
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { onChange(slot.copy(passes = slot.passes.mapIndexed { k, x -> if (k == pv.index) x.copy(deleted = !x.deleted) else x })) }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(clock(p.tMs), fontFamily = FontFamily.Monospace, modifier = Modifier.width(96.dp), color = Color.Gray)
                    Text(label, fontSize = 18.sp, color = col, modifier = Modifier.weight(1f),
                        textDecoration = if (p.deleted) TextDecoration.LineThrough else null,
                        fontWeight = if (pv.state == PassState.LAP && pv.lapMs == res.bestLap) FontWeight.Bold else null)
                    if (p.manual) Text(t("kézi ", "manual "), style = MaterialTheme.typography.labelSmall)
                    if (p.peak > 0) Text("${p.peak}", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                    Text(if (p.deleted) "  ↺" else "  ✕", fontSize = 18.sp, color = if (p.deleted) Good else Bad)
                }
            }
        }
    }
}

@Composable
private fun RaceChart(
    slot: Slot, res: hu.fpvkorido.data.SlotResult, endMs: Long, enter: Int, exit: Int, color: Color, zoom: Float,
    onTapPass: (Int) -> Unit, onAddPass: (Long) -> Unit,
) {
    val density = LocalDensity.current
    val t0 = minOf(-2000L, slot.histT.firstOrNull()?.toLong() ?: 0L)
    val t1 = maxOf(endMs, slot.histT.lastOrNull()?.toLong() ?: endMs, 1000L)
    val span = (t1 - t0).toFloat()
    val scroll = rememberScrollState()
    val baseWidth = 340.dp * zoom
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
        Canvas(
            Modifier.width(baseWidth).height(170.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF151C22))
                .pointerInput(slot, zoom, t0, t1) {
                    fun tAt(x: Float) = (t0 + x / size.width * span).toLong()
                    detectTapGestures(
                        onTap = { o ->
                            // nearest pass marker within 24 dp
                            val tol = with(density) { 24.dp.toPx() } / size.width * span
                            val t = tAt(o.x)
                            slot.passes.withIndex().minByOrNull { abs(it.value.tMs - t) }
                                ?.takeIf { abs(it.value.tMs - t) <= tol }?.let { onTapPass(it.index) }
                        },
                        onLongPress = { o -> onAddPass(tAt(o.x)) },
                    )
                },
        ) {
            fun x(t: Long) = (t - t0) / span * size.width
            fun y(v: Int) = size.height - v / 255f * size.height
            // race start and end
            drawLine(Color.White.copy(alpha = 0.5f), Offset(x(0), 0f), Offset(x(0), size.height), 2f)
            drawLine(Color.White.copy(alpha = 0.3f), Offset(x(endMs), 0f), Offset(x(endMs), size.height), 2f)
            if (slot.histT.isNotEmpty()) {
                val p = Path()
                slot.histT.forEachIndexed { i, t -> if (i == 0) p.moveTo(x(t.toLong()), y(slot.histV[i])) else p.lineTo(x(t.toLong()), y(slot.histV[i])) }
                drawPath(p, color, style = Stroke(width = 2f))
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            drawLine(EnterColor, Offset(0f, y(enter)), Offset(size.width, y(enter)), 2f, pathEffect = dash)
            drawLine(ExitColor, Offset(0f, y(exit)), Offset(size.width, y(exit)), 2f, pathEffect = dash)
            for (pv in res.passes) {
                val c = when (pv.state) {
                    PassState.LAP -> Good
                    PassState.HOLESHOT -> Color.White
                    PassState.DELETED -> Bad
                    PassState.TOO_SHORT -> EnterColor
                    else -> Color.Gray
                }
                val px = x(pv.pass.tMs)
                drawLine(c, Offset(px, 0f), Offset(px, size.height), if (pv.state == PassState.LAP) 3f else 2f)
                drawCircle(c, 9f, Offset(px, 12f))
            }
        }
    }
}
