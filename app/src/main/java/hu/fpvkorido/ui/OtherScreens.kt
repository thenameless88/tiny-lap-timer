package hu.fpvkorido.ui

import hu.fpvkorido.en
import hu.fpvkorido.t

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.fpvkorido.AppModel
import hu.fpvkorido.DEFAULT_ENTER
import hu.fpvkorido.DEFAULT_EXIT
import hu.fpvkorido.Lang
import hu.fpvkorido.data.Channels
import hu.fpvkorido.data.Event
import hu.fpvkorido.data.Laps
import hu.fpvkorido.data.Pilot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- pilots

@Composable
fun PilotsScreen(m: AppModel) {
    val pilots by m.pilots.collectAsState()
    var editing by remember { mutableStateOf<Pilot?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Pilóták", "Pilots"), fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (pilots.isEmpty()) Text(t("Még nincs pilóta. Vedd fel a résztvevőket, így a futamoknál csak ki kell választani őket.", "No pilots yet. Add the participants, then you only pick them for each race."))
        pilots.forEach { p ->
            Card(Modifier.fillMaxWidth().clickable { editing = p }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(pilotColor(p.color), 22.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(p.name, fontSize = 22.sp, modifier = Modifier.weight(1f))
                    Text(t("Szerkeszt", "Edit"), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        BigButton(t("+ Új pilóta", "+ New pilot"), MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f), { editing = Pilot(name = "", color = pilots.size) }, height = 64.dp)
    }
    editing?.let { p ->
        PilotDialog(p, isNew = pilots.none { it.id == p.id },
            onSave = { m.savePilot(it); editing = null },
            onDelete = { m.deletePilot(p.id); editing = null },
            onDismiss = { editing = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PilotDialog(p0: Pilot, isNew: Boolean, onSave: (Pilot) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(p0.name) }
    var color by remember { mutableStateOf(p0.color) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) t("Új pilóta", "New pilot") else t("Pilóta", "Pilot")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(t("Név (ezt mondja be)", "Name (as announced)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PilotColors.indices.forEach { i ->
                        Column(Modifier.clip(RoundedCornerShape(50)).clickable { color = i }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            ColorDot(pilotColor(i), if (i == color % PilotColors.size) 40.dp else 30.dp)
                        }
                    }
                }
                if (!isNew) TextButton(onClick = onDelete) { Text(t("Pilóta törlése", "Delete pilot"), color = Bad) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(p0.copy(name = name.trim(), color = color)) }, enabled = name.isNotBlank()) { Text(t("Mentés", "Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Mégse", "Cancel")) } },
    )
}

// ---------------------------------------------------------------- results

private data class Standing(val name: String, val pilotId: String, val races: Int, val wins: Int, val laps: Int, val best: Long?, val best3: Long?, val points: Int)

private fun standings(e: Event): List<Standing> {
    val points = intArrayOf(10, 6, 4, 3)
    val map = LinkedHashMap<String, Standing>()
    for (r in e.races) {
        val ranked = Laps.rank(r.slots.map { Laps.evaluate(it, r.format) })
        ranked.forEachIndexed { place, x ->
            val id = x.slot.pilotId
            val o = map[id] ?: Standing(x.slot.pilotName, id, 0, 0, 0, null, null, 0)
            map[id] = o.copy(
                name = x.slot.pilotName, races = o.races + 1,
                wins = o.wins + if (place == 0 && ranked.size > 1 && x.lapCount > 0) 1 else 0,
                laps = o.laps + x.lapCount,
                best = listOfNotNull(o.best, x.bestLap).minOrNull(),
                best3 = listOfNotNull(o.best3, x.best3).minOrNull(),
                points = o.points + if (ranked.size > 1 && x.lapCount > 0) points.getOrElse(place) { 2 } else 0,
            )
        }
    }
    return map.values.sortedWith(compareByDescending<Standing> { it.points }.thenBy { it.best ?: Long.MAX_VALUE })
}

@Composable
fun ResultsScreen(m: AppModel, onOpenRace: (String) -> Unit) {
    val ev by m.event.collectAsState()
    val events by m.events.collectAsState()
    var eventMenu by remember { mutableStateOf(false) }
    var sortBy by remember { mutableStateOf(0) }
    var delRace by remember { mutableStateOf<hu.fpvkorido.data.Race?>(null) }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(m::exportJson) }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(m::exportCsv) }
    val importJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(m::importJson) }
    val safeName = ev.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(Modifier.fillMaxWidth().clickable { eventMenu = true }) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t("Verseny", "Competition"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(ev.name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(t("${ev.races.size} futam", en(ev.races.size, "race", "races")), style = MaterialTheme.typography.bodySmall)
                }
                Text(t("Versenyek ▾", "Competitions ▾"), color = MaterialTheme.colorScheme.primary)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { exportJson.launch("$safeName.json") }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Export") }
            FilledTonalButton(onClick = { exportCsv.launch("$safeName.csv") }, modifier = Modifier.weight(1f).height(52.dp)) { Text("CSV") }
            FilledTonalButton(onClick = { importJson.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Import") }
        }

        val st = standings(ev).let { l -> when (sortBy) { 1 -> l.sortedBy { it.best ?: Long.MAX_VALUE }; 2 -> l.sortedBy { it.best3 ?: Long.MAX_VALUE }; else -> l } }
        Section(t("Összesítés", "Standings")) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(sortBy == 0, { sortBy = 0 }, label = { Text(t("pontok", "points")) })
                FilterChip(sortBy == 1, { sortBy = 1 }, label = { Text(t("legjobb kör", "best lap")) })
                FilterChip(sortBy == 2, { sortBy = 2 }, label = { Text(t("3 egymás után", "best 3 in a row")) })
            }
            Card(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Column(Modifier.padding(12.dp)) {
                    if (st.isEmpty()) Text(t("Még nincs futam ebben a versenyben.", "No races in this competition yet."))
                    st.forEachIndexed { i, s ->
                        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(36.dp))
                            Column(Modifier.weight(1f)) {
                                Text(s.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text(t("${s.races} futam · ${s.wins} győzelem · ${s.laps} kör · ${s.points} pont", "${en(s.races, "race", "races")} · ${en(s.wins, "win", "wins")} · ${en(s.laps, "lap", "laps")} · ${en(s.points, "pt", "pts")}"), style = MaterialTheme.typography.bodySmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Laps.fmt(s.best), fontFamily = FontFamily.Monospace, color = Good)
                                Text("3×: " + Laps.fmt(s.best3), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (i < st.size - 1) HorizontalDivider()
                    }
                }
            }
        }

        Section(t("Futamok", "Races")) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ev.races.sortedByDescending { it.number }.forEach { r ->
                    val ranked = Laps.rank(r.slots.map { Laps.evaluate(it, r.format) })
                    Card(Modifier.fillMaxWidth().clickable { onOpenRace(r.id) }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text(ranked.mapIndexed { i, x -> "${i + 1}. ${x.slot.pilotName} (${x.lapCount})" }.joinToString("  "),
                                    style = MaterialTheme.typography.bodyMedium)
                                Text(SimpleDateFormat("MM.dd. HH:mm", Locale("hu")).format(Date(r.startedAt)), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(t("Átnéz ›", "Review ›"), color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = { delRace = r }) { Text("✕", color = Bad, fontSize = 20.sp) }
                        }
                    }
                }
            }
        }
    }

    if (eventMenu) EventDialog(m, ev, events, onDismiss = { eventMenu = false })
    delRace?.let { r ->
        AlertDialog(
            onDismissRequest = { delRace = null },
            title = { Text(t("Törlöd: ${r.name}?", "Delete ${r.name}?")) },
            text = { Text(t("A futam eredménye és görbéi törlődnek, az összesítés újraszámolódik.", "The race's results and curves are deleted and the standings recalculated.")) },
            confirmButton = { TextButton(onClick = { m.deleteRace(r.id); delRace = null }) { Text(t("Törlés", "Delete"), color = Bad) } },
            dismissButton = { TextButton(onClick = { delRace = null }) { Text(t("Mégse", "Cancel")) } },
        )
    }
}

@Composable
private fun EventDialog(m: AppModel, current: Event, events: List<Event>, onDismiss: () -> Unit) {
    var newName by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf(current.name) }
    var confirmDel by remember { mutableStateOf<Event?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Versenyek", "Competitions")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                events.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { m.selectEvent(e.id); onDismiss() }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (e.id == current.id) "● " else "○ ") + e.name, fontSize = 18.sp, modifier = Modifier.weight(1f))
                        Text("${e.races.size}", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { confirmDel = e }) { Text("✕", color = Bad) }
                    }
                }
                HorizontalDivider()
                OutlinedTextField(rename, { rename = it }, label = { Text(t("A mostani verseny neve", "Name of this competition")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { m.renameEvent(rename.trim()); onDismiss() }, enabled = rename.isNotBlank()) { Text(t("Átnevez", "Rename")) }
                HorizontalDivider()
                OutlinedTextField(newName, { newName = it }, label = { Text(t("Új verseny neve", "New competition's name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { m.newEvent(newName.trim()); onDismiss() }, enabled = newName.isNotBlank()) { Text(t("Új verseny indítása", "Start new competition")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("Bezár", "Close")) } },
    )
    confirmDel?.let { e ->
        AlertDialog(
            onDismissRequest = { confirmDel = null },
            title = { Text(t("Törlöd: ${e.name}?", "Delete ${e.name}?")) },
            text = { Text(t("${e.races.size} futam eredménye törlődik. Előtte érdemes exportálni.", "The results of ${en(e.races.size, "race", "races")} are deleted. Consider exporting first.") +
                if (e.id == current.id) t(" Utána egy másik versenyre váltok.", " The app then switches to another competition.") else "") },
            confirmButton = { TextButton(onClick = { m.deleteEvent(e.id); confirmDel = null }) { Text(t("Törlés", "Delete"), color = Bad) } },
            dismissButton = { TextButton(onClick = { confirmDel = null }) { Text(t("Mégse", "Cancel")) } },
        )
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(m: AppModel) {
    val s by m.settings.collectAsState()
    val live by m.live.collectAsState()
    val pilots by m.pilots.collectAsState()
    var editFormat by remember { mutableStateOf(false) }
    var pickPilotFor by remember { mutableIntStateOf(-1) }
    var wipe by remember { mutableStateOf(false) }
    var pickChannelFor by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(t("Beállítások", "Settings"), fontSize = 26.sp, fontWeight = FontWeight.Bold)

        Section(t("Időmérő", "Timer")) { ConnectionBar(m, live) }

        Section(t("Futam résztvevői", "Race participants")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(t("Pilóták száma", "Number of pilots"), modifier = Modifier.weight(1f))
                        for (n in 1..4) FilterChip(s.pilotCount == n, { m.setPilotCount(n) },
                            label = { Text("$n", fontSize = 18.sp, fontWeight = FontWeight.Bold) }, modifier = Modifier.height(44.dp))
                    }
                    for (i in 0 until s.pilotCount) {
                        val c = s.slots[i]
                        val p = pilots.firstOrNull { it.id == c.pilotId }
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(pilotColor(p?.color ?: i), 14.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(p?.name ?: t("Válassz pilótát", "Choose a pilot"), fontSize = 18.sp, fontWeight = FontWeight.Bold,
                                color = if (p == null) Bad else androidx.compose.ui.graphics.Color.Unspecified,
                                modifier = Modifier.weight(1f).clickable { pickPilotFor = i }.padding(vertical = 10.dp))
                            OutlinedButton(onClick = { pickChannelFor = i }, modifier = Modifier.height(44.dp)) { Text(Channels.label(c.freq)) }
                        }
                    }
                }
            }
        }

        Section(t("Megjelenítés", "Display")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Méret", "Size"), modifier = Modifier.weight(1f))
                        Text("${(s.uiScale * 100).toInt()} %", fontWeight = FontWeight.Bold)
                    }
                    Slider(s.uiScale, { v -> m.updateSettings { it.copy(uiScale = (Math.round(v * 20) / 20f)) } }, valueRange = 0.7f..1.3f, steps = 11)
                }
            }
        }

        Section(t("Bemondás", "Announcements")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Eredmények bemondása", "Announce results"), fontSize = 18.sp, modifier = Modifier.weight(1f))
                        Switch(s.voice, { v -> m.updateSettings { it.copy(voice = v) } })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(t("A bemondás nyelve az alkalmazás nyelve.", "Callouts use the app's language."),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f).align(Alignment.CenterVertically))
                        OutlinedButton(onClick = { m.voice.test() }, modifier = Modifier.height(48.dp)) { Text(t("Próba", "Test")) }
                    }
                    if (m.voice.langMissing) Text(t("A kiválasztott nyelvhez nincs letöltött hang. Android beállítások → Szövegfelolvasás → hangadatok telepítése.", "No voice is installed for this language. Android settings → Text-to-speech → install voice data."),
                        style = MaterialTheme.typography.bodySmall, color = EnterColor)
                    Text(t("Bemondja: köridők, hátralévő idő (60/30/10 s), az idő lejártát, ki ért célba és a győztest.", "Announces lap times, time left (60/30/10 s), time's up, who finished and the winner."),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Section(t("Futam formátum", "Race format")) {
            Card(Modifier.fillMaxWidth().clickable { editFormat = true }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatSummary(s.format), modifier = Modifier.weight(1f), fontSize = 17.sp)
                    Text(t("Módosít", "Edit"), color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Section(t("Tippek", "Tips")) {
            Text(
                t("• Az ESP32-C5-öt OTG adapterrel dugd a telefonra; a telefon táplálja.\n", "• Plug the ESP32-C5 into the phone with an OTG adapter; the phone powers it.\n") +
                t("• Rajt előtt repülj át a kapun: az RSSI-sávon a narancs vonal (EnterAt) legyen a csúcs alatt, a kék (ExitAt) az alapzaj fölött.\n", "• Before the start, fly through the gate: the orange line (EnterAt) should sit below the peak, the blue one (ExitAt) above the noise floor.\n") +
                t("• Futam után az Átnézésnél a görbéből újraszámolhatod a köröket más szintekkel, és törölheted a hamis áthaladásokat.", "• After a race, Review recalculates the laps from the curve with other levels and lets you delete false passes."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Section("Nyelv · Language") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.lang == Lang.EN, { m.updateSettings { it.copy(lang = Lang.EN) } }, label = { Text("English", fontSize = 18.sp) }, modifier = Modifier.height(48.dp))
                FilterChip(s.lang == Lang.HU, { m.updateSettings { it.copy(lang = Lang.HU) } }, label = { Text("Magyar", fontSize = 18.sp) }, modifier = Modifier.height(48.dp))
            }
        }

        Spacer(Modifier.size(12.dp))
        OutlinedButton(onClick = { wipe = true }, modifier = Modifier.fillMaxWidth().height(52.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Bad)) { Text(t("Minden törlése", "Delete everything"), color = Bad, fontSize = 17.sp) }
        Spacer(Modifier.size(24.dp))
    }
    if (wipe) {
        var resetLevels by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { wipe = false },
            title = { Text(t("Minden törlése?", "Delete everything?")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t("Törlődik minden verseny, futam és pilóta. Ez nem vonható vissza; előtte érdemes exportálni.", "Every competition, race and pilot is deleted. This cannot be undone; consider exporting first."))
                    Row(Modifier.fillMaxWidth().clickable { resetLevels = !resetLevels }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(resetLevels, { resetLevels = it })
                        Text(t("Az RSSI-beállításokat is (EnterAt $DEFAULT_ENTER / ExitAt $DEFAULT_EXIT alapérték)", "The RSSI settings too (default EnterAt $DEFAULT_ENTER / ExitAt $DEFAULT_EXIT)"))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { m.wipeAll(resetLevels); wipe = false }) { Text(t("Törlés", "Delete"), color = Bad) } },
            dismissButton = { TextButton(onClick = { wipe = false }) { Text(t("Mégse", "Cancel")) } },
        )
    }
    if (editFormat) FormatDialog(s.format, onSave = { f -> m.updateSettings { it.copy(format = f) }; editFormat = false }, onDismiss = { editFormat = false })
    if (pickPilotFor >= 0) PilotPicker(pilots, s.slots.take(s.pilotCount).map { it.pilotId }, onPick = { p ->
        m.assignPilot(pickPilotFor, p.id); pickPilotFor = -1
    }, onAdd = { name -> val p = Pilot(name = name, color = pilots.size); m.savePilot(p); m.assignPilot(pickPilotFor, p.id); pickPilotFor = -1 },
        onDismiss = { pickPilotFor = -1 })
    if (pickChannelFor >= 0) {
        val i = pickChannelFor
        ChannelPicker(s.slots[i].freq, s.slots.take(s.pilotCount).filterIndexed { k, _ -> k != i }.map { it.freq },
            onPick = { f -> m.updateSlot(i) { it.copy(freq = f) }; pickChannelFor = -1 }, onDismiss = { pickChannelFor = -1 })
    }
}
