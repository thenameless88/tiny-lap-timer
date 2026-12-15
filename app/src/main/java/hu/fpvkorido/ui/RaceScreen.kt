package hu.fpvkorido.ui

import hu.fpvkorido.en
import hu.fpvkorido.t

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.fpvkorido.AppModel
import hu.fpvkorido.LiveSlot
import hu.fpvkorido.LiveState
import hu.fpvkorido.Phase
import hu.fpvkorido.data.Channels
import hu.fpvkorido.data.Laps
import hu.fpvkorido.data.Pilot
import hu.fpvkorido.data.RaceFormat

@Composable
fun RaceScreen(m: AppModel) {
    val live by m.live.collectAsState()
    if (live.phase == Phase.IDLE) SetupView(m, live) else RunningView(m, live)
}

// ---------------------------------------------------------------- connection bar

@Composable
fun ConnectionBar(m: AppModel, live: LiveState) {
    val connecting by m.connecting.collectAsState()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ColorDot(if (live.node != null) Good else if (connecting) EnterColor else Bad, 10.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                val n = live.node
                Text(
                    when {
                        n != null -> "${n.name} ${n.firmware}"
                        connecting -> t("Csatlakozás…", "Connecting…")
                        else -> t("Nincs időmérő", "No timer")
                    }, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        n != null -> t("${n.seats} vevő · ${live.pollHz} mérés/s", "${n.seats} receivers · ${live.pollHz} reads/s")
                        live.error != null -> live.error
                        else -> t("ESP32-C5 USB-OTG-n, vagy demó", "ESP32-C5 over USB-OTG, or demo")
                    }, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (live.node == null) {
                TextButton(onClick = { m.connectDemo() }, contentPadding = CompactPadding) { Text(t("Demó", "Demo")) }
                OutlinedButton(onClick = { m.connectUsb() }, enabled = !connecting, contentPadding = CompactPadding,
                    modifier = Modifier.height(36.dp)) { Text("USB") }
            } else {
                TextButton(onClick = { m.disconnect() }, contentPadding = CompactPadding) { Text(t("Bontás", "Disconnect")) }
            }
        }
    }
}

// ---------------------------------------------------------------- setup

/** EnterAt/ExitAt from what the live curve showed: floor = typical level, peak = highest of the last seconds */
private fun autoLevels(ls: LiveSlot): Pair<Int, Int>? {
    val floor = ls.spark.sorted()[ls.spark.size / 2]
    val span = ls.peak - floor
    if (span < 20) return null
    val enter = (floor + span * 0.55).toInt().coerceIn(2, 250)
    val exit = (floor + span * 0.3).toInt().coerceIn(floor + 5, enter - 1)
    return enter to exit
}

@Composable
private fun SetupView(m: AppModel, live: LiveState) {
    val s by m.settings.collectAsState()
    val pilots by m.pilots.collectAsState()
    var editFormat by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ConnectionBar(m, live)

        if (s.slots.take(s.pilotCount).any { it.pilotId.isEmpty() })
            Text(t("Pilóták és csatornák: Beállítások fül", "Pilots and channels: Settings tab"), color = Bad, fontSize = 14.sp)
        for (i in 0 until s.pilotCount) {
            val c = s.slots[i]
            val pilot = pilots.firstOrNull { it.id == c.pilotId }
            val ls = live.slots.getOrNull(i)
            val color = pilotColor(pilot?.color ?: i)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(color, 12.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(pilot?.name ?: t("Válassz pilótát", "Choose a pilot"), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                            color = if (pilot == null) Bad else Color.Unspecified)
                        if (ls != null && live.node != null) {
                            Text("${ls.rssi}", fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                                color = if (ls.crossing) Good else Color.Unspecified)
                            Text(" ↑${ls.peak}  ", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = EnterColor)
                        }
                        Text(Channels.label(c.freq), fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    if (ls != null && live.node != null) {
                        Sparkline(ls.spark, c.enterAt, c.exitAt, color, height = 51.dp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MiniStepper("Enter", c.enterAt, EnterColor,
                            { m.updateSlot(i) { it.copy(enterAt = (it.enterAt - 2).coerceAtLeast(it.exitAt + 1)) } },
                            { m.updateSlot(i) { it.copy(enterAt = (it.enterAt + 2).coerceAtMost(250)) } })
                        Spacer(Modifier.weight(1f))
                        MiniStepper("Exit", c.exitAt, ExitColor,
                            { m.updateSlot(i) { it.copy(exitAt = (it.exitAt - 2).coerceAtLeast(1)) } },
                            { m.updateSlot(i) { it.copy(exitAt = (it.exitAt + 2).coerceAtMost(it.enterAt - 1)) } })
                        if (ls != null && live.node != null) {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                val lv = autoLevels(ls)
                                if (lv == null) m.message.value = t("Előbb vidd el a drónt a modul előtt, hogy legyen csúcs a görbén.", "First fly the quad past the timer so the curve has a peak.")
                                else m.updateSlot(i) { it.copy(enterAt = lv.first, exitAt = lv.second) }
                            }, contentPadding = CompactPadding, modifier = Modifier.height(36.dp)) { Text("Auto") }
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth().clickable { editFormat = true }) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(formatSummary(s.format), fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(t("Módosít", "Edit"), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            }
        }

        val ev by m.event.collectAsState()
        BigButton(t("RAJT · Futam ${m.nextRaceNumber()}", "START · Race ${m.nextRaceNumber()}"), Good, { m.startRace() }, enabled = live.node != null, height = 60.dp)
        Text(ev.name, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }

    if (editFormat) FormatDialog(s.format, onSave = { f -> m.updateSettings { it.copy(format = f) }; editFormat = false }, onDismiss = { editFormat = false })
}

fun formatSummary(f: RaceFormat): String = buildList {
    add(if (f.durationSec > 0) t("%d:%02d időre", "%d:%02d time limit").format(f.durationSec / 60, f.durationSec % 60) else t("nincs időkorlát", "no time limit"))
    if (f.lapLimit > 0) add(t("${f.lapLimit} kör", en(f.lapLimit, "lap", "laps")))
    add(if (f.holeshot) "holeshot" else t("rajttól mér", "timed from start"))
    add(t("min. kör ${f.minLapMs / 1000.0} s", "min. lap ${f.minLapMs / 1000.0} s"))
}.joinToString(" · ")

@Composable
fun PilotPicker(pilots: List<Pilot>, taken: List<String>, onPick: (Pilot) -> Unit, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Pilóta", "Pilot")) },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(pilots) { p ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(p) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(pilotColor(p.color), 18.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(p.name, fontSize = 20.sp, modifier = Modifier.weight(1f))
                            if (p.id in taken) Text(t("már futamban", "already in race"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                androidx.compose.material3.OutlinedTextField(newName, { newName = it }, label = { Text(t("Új pilóta neve", "New pilot's name")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = { if (newName.isNotBlank()) onAdd(newName.trim()) }, enabled = newName.isNotBlank()) { Text(t("Hozzáad", "Add")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Mégse", "Cancel")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChannelPicker(current: Int, used: List<Int>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Csatorna", "Channel")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((band, freqs) in Channels.bands) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                        freqs.forEachIndexed { i, f ->
                            FilterChip(
                                selected = f == current, onClick = { onPick(f) },
                                label = { Text("$band${i + 1}\n$f", fontSize = 12.sp, lineHeight = 14.sp,
                                    color = if (f in used && f != current) EnterColor else Color.Unspecified) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Bezár", "Close")) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatDialog(f0: RaceFormat, onSave: (RaceFormat) -> Unit, onDismiss: () -> Unit) {
    var f by remember { mutableStateOf(f0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Futam formátum", "Race format")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Időkorlát", "Time limit"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (d in listOf(0, 60, 90, 120, 180, 240, 300))
                        FilterChip(f.durationSec == d, { f = f.copy(durationSec = d) }, label = { Text(if (d == 0) "nincs" else "%d:%02d".format(d / 60, d % 60)) })
                }
                Text(t("Körszám-korlát", "Lap limit"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (l in listOf(0, 3, 5, 10, 15, 20))
                        FilterChip(f.lapLimit == l, { f = f.copy(lapLimit = l) }, label = { Text(if (l == 0) "nincs" else "$l") })
                }
                Text(t("Első kör kezdete", "First lap starts at"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(f.holeshot, { f = f.copy(holeshot = true) }, label = { Text(t("első kapu-áthaladás", "first gate pass")) })
                    FilterChip(!f.holeshot, { f = f.copy(holeshot = false) }, label = { Text("rajtjel") })
                }
                Stepper(t("Min. kör", "Min. lap"), "${f.minLapMs / 1000.0} s", { f = f.copy(minLapMs = (f.minLapMs - 500).coerceAtLeast(0)) },
                    { f = f.copy(minLapMs = (f.minLapMs + 500).coerceAtMost(60000)) })
                Stepper(t("Ráhagyás", "Grace period"), "${f.graceSec} s", { f = f.copy(graceSec = (f.graceSec - 5).coerceAtLeast(0)) },
                    { f = f.copy(graceSec = (f.graceSec + 5).coerceAtMost(120)) })
                Text(t("Rajt véletlen késleltetése: ${f.startDelayMinMs / 1000}–${f.startDelayMaxMs / 1000} s", "Random start delay: ${f.startDelayMinMs / 1000}–${f.startDelayMaxMs / 1000} s"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((a, b) in listOf(0 to 0, 1000 to 3000, 2000 to 5000))
                        FilterChip(f.startDelayMinMs == a && f.startDelayMaxMs == b, { f = f.copy(startDelayMinMs = a, startDelayMaxMs = b) },
                            label = { Text(if (b == 0) "nincs" else "${a / 1000}–${b / 1000} s") })
                }
                if (f.durationSec == 0 && f.lapLimit == 0) Text(t("Időkorlát és körszám nélkül a futam a STOP gombbal ér véget.", "With no time or lap limit, the race ends with the STOP button."), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(f) }) { Text(t("Mentés", "Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Mégse", "Cancel")) } },
    )
}

// ---------------------------------------------------------------- running

@Composable
private fun RunningView(m: AppModel, live: LiveState) {
    val s by m.settings.collectAsState()
    val pilots by m.pilots.collectAsState()
    val f = s.format
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val (big, small) = when (live.phase) {
            Phase.STAGING -> t("KÉSZ…", "READY…") to t("a rajtjel bármikor jöhet", "start signal any moment")
            Phase.FINISHING -> t("UTOLSÓ KÖR", "LAST LAP") to t("lejárt az idő · ${clock(live.raceMs)}", "time's up · ${clock(live.raceMs)}")
            else -> if (f.durationSec > 0) clock(maxOf(0L, f.durationSec * 1000L - live.raceMs)) to t("hátralévő idő", "time left") else clock(live.raceMs) to t("eltelt idő", "elapsed")
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor =
            when (live.phase) { Phase.STAGING -> Color(0xFF5D4037); Phase.FINISHING -> Color(0xFF8E2424); else -> MaterialTheme.colorScheme.surfaceContainerHigh })) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(big, fontSize = 44.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                Text(small, fontSize = 12.sp, textAlign = TextAlign.End, modifier = Modifier.width(110.dp))
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val cols = if (maxWidth > 560.dp && live.slots.size > 1) 2 else 1
            // the cards share the whole height, so the curves grow with the free space
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                live.slots.chunked(cols).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { ls ->
                            val color = pilotColor(pilots.firstOrNull { it.id == ls.cfg.pilotId }?.color ?: 0)
                            LiveCard(ls, color, live.phase != Phase.STAGING, Modifier.weight(1f).fillMaxHeight())
                        }
                        if (row.size < cols) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        BigButton(if (live.phase == Phase.STAGING) t("MÉGSE", "CANCEL") else "STOP", Bad, { m.engine.stop() }, height = 60.dp)
    }
}

@Composable
private fun LiveCard(ls: LiveSlot, color: Color, showPlace: Boolean, modifier: Modifier) {
    Card(modifier, border = if (ls.crossing) BorderStroke(3.dp, Good) else null) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showPlace) Text("${ls.place}.", fontSize = 24.sp, fontWeight = FontWeight.Black, color = color, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(ls.cfg.pilotName, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(Channels.label(ls.cfg.freq) + if (ls.finished) t(" · célba ért", " · finished") else "", fontSize = 11.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(t("utolsó", "last"), fontSize = 10.sp)
                    Text(Laps.fmt(ls.lastLap), fontSize = 20.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(t("legjobb", "best"), fontSize = 10.sp)
                    Text(Laps.fmt(ls.bestLap), fontSize = 20.sp, fontFamily = FontFamily.Monospace, color = Good)
                }
                Spacer(Modifier.width(10.dp))
                Text("${ls.laps}", fontSize = 34.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                Sparkline(ls.spark, ls.cfg.enterAt, ls.cfg.exitAt, color, height = maxOf(45.dp, maxHeight))
            }
        }
    }
}
