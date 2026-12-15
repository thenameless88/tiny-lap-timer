package hu.fpvkorido

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hu.fpvkorido.data.Channels
import hu.fpvkorido.data.Event
import hu.fpvkorido.data.Json
import hu.fpvkorido.data.Pilot
import hu.fpvkorido.data.Race
import hu.fpvkorido.data.RaceFormat
import hu.fpvkorido.data.Store
import hu.fpvkorido.node.SimNode
import hu.fpvkorido.node.UsbConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class Settings(
    val voice: Boolean = true,
    val lang: Lang = Lang.EN,   // the app's language, for the screens and the callouts
    val format: RaceFormat = RaceFormat(),
    val pilotCount: Int = 2,
    val slots: List<SlotConfig> = emptyList(),
    val uiScale: Float = 0.9f,
)

const val DEFAULT_ENTER = 110
const val DEFAULT_EXIT = 90

class AppModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    private val store = Store(app)
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val voice = Voice(app)
    private val usb = UsbConnector(app)

    val pilots = MutableStateFlow(store.loadPilots())
    val events = MutableStateFlow(store.listEvents())
    val event = MutableStateFlow(loadCurrentEvent())
    val settings = MutableStateFlow(loadSettings())
    val connecting = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    /** race to open in the review screen */
    val reviewRaceId = MutableStateFlow<String?>(null)

    val engine = Engine(voice) { race -> viewModelScope.launch { onRaceDone(race) } }
    val live: StateFlow<LiveState> = engine.state

    init {
        voice.enabled = settings.value.voice
        voice.lang = settings.value.lang
        renameDefaults(settings.value.lang)  // data saved under the other language
        pushConfig()
    }

    // ---------------- settings ----------------

    private fun loadSettings(): Settings {
        I18n.lang = runCatching { Lang.valueOf(prefs.getString("language", "EN") ?: "EN") }.getOrDefault(Lang.EN)
        val s = Settings(
            voice = prefs.getBoolean("voice", true),
            lang = runCatching { Lang.valueOf(prefs.getString("language", "EN") ?: "EN") }.getOrDefault(Lang.EN),
            format = Json.fmt(prefs.getString("format", null)?.let { JSONObject(it) }),
            pilotCount = prefs.getInt("pilotCount", 2),
            uiScale = prefs.getFloat("uiScale", 0.9f),
            slots = prefs.getString("slots", null)?.let { txt ->
                val a = JSONArray(txt)
                (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    SlotConfig(o.getString("pilotId"), "", o.getInt("freq"), o.getInt("enterAt"), o.getInt("exitAt"))
                }
            } ?: emptyList(),
        )
        return s.copy(slots = normalizeSlots(s.slots, s.pilotCount))
    }

    private fun saveSettings(s: Settings) {
        prefs.edit()
            .putBoolean("voice", s.voice).putString("language", s.lang.name)
            .putString("format", Json.formatToString(s.format))
            .putInt("pilotCount", s.pilotCount).putFloat("uiScale", s.uiScale)
            .putString("slots", JSONArray().apply {
                s.slots.forEach { put(JSONObject().put("pilotId", it.pilotId).put("freq", it.freq).put("enterAt", it.enterAt).put("exitAt", it.exitAt)) }
            }.toString())
            .apply()
    }

    /** always 4 slot configs (the first pilotCount are used), with pilot names filled in */
    private fun normalizeSlots(slots: List<SlotConfig>, count: Int): List<SlotConfig> {
        val ps = pilots.value
        val freqs = Channels.defaultFor(4)
        val first = slots.isEmpty()
        val seen = HashSet<String>()
        return (0 until 4).map { i ->
            val old = slots.getOrNull(i)
            // a pilot may sit in one slot only; only a fresh setup fills the slots with the roster
            val pilot = (ps.firstOrNull { it.id == old?.pilotId } ?: if (first) ps.getOrNull(i) else null)
                ?.takeIf { seen.add(it.id) }
            SlotConfig(
                pilotId = pilot?.id ?: "",
                pilotName = pilot?.name ?: t("Pilóta ${i + 1}", "Pilot ${i + 1}"),
                freq = old?.freq?.takeIf { f -> Channels.all.any { it.second == f } } ?: freqs[i],  // a channel no longer offered falls back
                enterAt = old?.enterAt ?: DEFAULT_ENTER,
                exitAt = old?.exitAt ?: DEFAULT_EXIT,
            )
        }.let { list -> if (slots.isEmpty()) list.mapIndexed { i, c -> c.copy(freq = Channels.defaultFor(count).getOrElse(i) { freqs[i] }) } else list }
    }

    fun updateSettings(f: (Settings) -> Settings) {
        val old = settings.value.lang
        val s = f(settings.value)
        if (s.lang != old) renameDefaults(s.lang)
        val n = s.copy(slots = normalizeSlots(s.slots, s.pilotCount))
        settings.value = n
        voice.enabled = n.voice
        voice.lang = n.lang
        I18n.lang = n.lang
        saveSettings(n)
        pushConfig()
    }

    /** names the app made itself ("Házi verseny", "Futam 3") follow a language change; names typed by hand stay */
    private fun renameDefaults(to: Lang) {
        val home = if (to == Lang.HU) "Házi verseny" else "Home race"
        val race = if (to == Lang.HU) "Futam" else "Race"
        val auto = Regex("^(Futam|Race) (\\d+)$")
        var current: Event? = null
        for (e in store.listEvents()) {
            val n = e.copy(
                name = if (e.name == "Házi verseny" || e.name == "Home race") home else e.name,
                races = e.races.map { r -> auto.find(r.name)?.let { r.copy(name = "$race ${it.groupValues[2]}") } ?: r },
            )
            if (n != e) store.saveEvent(n)
            if (n.id == event.value.id) current = n
        }
        events.value = store.listEvents()
        current?.let { event.value = it }
    }

    fun setPilotCount(n: Int) = updateSettings { s ->
        // spread the channels again for the new count, unless they were chosen by hand already
        val defaults = Channels.defaultFor(n)
        val wasDefault = s.slots.take(s.pilotCount).map { it.freq } == Channels.defaultFor(s.pilotCount)
        s.copy(pilotCount = n, slots = if (wasDefault) s.slots.mapIndexed { i, c -> c.copy(freq = defaults.getOrElse(i) { c.freq }) } else s.slots)
    }

    /** puts a pilot in slot i; if they were in another slot, the two slots swap pilots */
    fun assignPilot(i: Int, pilotId: String) = updateSettings { s ->
        val prev = s.slots[i].pilotId
        s.copy(slots = s.slots.mapIndexed { k, c ->
            when {
                k == i -> c.copy(pilotId = pilotId)
                c.pilotId == pilotId -> c.copy(pilotId = prev)
                else -> c
            }
        })
    }

    fun updateSlot(i: Int, f: (SlotConfig) -> SlotConfig) = updateSettings { s ->
        s.copy(slots = s.slots.mapIndexed { k, c -> if (k == i) f(c) else c })
    }

    private fun pushConfig() {
        val s = settings.value
        engine.configure(s.slots.take(s.pilotCount), s.format)
    }

    // ---------------- pilots ----------------

    fun savePilot(p: Pilot) {
        val list = pilots.value.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) list[i] = p else list.add(p)
        pilots.value = list
        store.savePilots(list)
        updateSettings { it }
    }

    fun deletePilot(id: String) {
        pilots.value = pilots.value.filter { it.id != id }
        store.savePilots(pilots.value)
        updateSettings { s -> s.copy(slots = s.slots.map { if (it.pilotId == id) it.copy(pilotId = "") else it }) }
    }

    // ---------------- events and races ----------------

    private fun loadCurrentEvent(): Event {
        val id = prefs.getString("event", null)
        return events.value.firstOrNull { it.id == id } ?: events.value.firstOrNull()
            ?: Event(name = t("Házi verseny", "Home race")).also { store.saveEvent(it); events.value = listOf(it) }
    }

    private fun saveEvent(e: Event) {
        event.value = e
        store.saveEvent(e)
        events.value = store.listEvents()
        prefs.edit().putString("event", e.id).apply()
    }

    fun newEvent(name: String) = saveEvent(Event(name = name.ifBlank { t("Verseny", "Competition") }))
    fun selectEvent(id: String) { events.value.firstOrNull { it.id == id }?.let { saveEvent(it) } }
    fun renameEvent(name: String) = saveEvent(event.value.copy(name = name))
    fun deleteEvent(id: String) {
        store.deleteEvent(id)
        events.value = store.listEvents()
        if (event.value.id == id) saveEvent(loadCurrentEvent())
    }

    /** every race, event and pilot; with resetLevels also EnterAt/ExitAt back to the defaults */
    fun wipeAll(resetLevels: Boolean) {
        events.value.forEach { store.deleteEvent(it.id) }
        events.value = emptyList()
        pilots.value = emptyList()
        store.savePilots(emptyList())
        saveEvent(Event(name = t("Házi verseny", "Home race")))
        updateSettings { s ->
            s.copy(slots = s.slots.map { c ->
                val x = c.copy(pilotId = "")
                if (resetLevels) x.copy(enterAt = DEFAULT_ENTER, exitAt = DEFAULT_EXIT) else x
            })
        }
        message.value = if (resetLevels) t("Minden törölve, az RSSI-szintek alapértéken", "Everything deleted, RSSI levels at defaults") else t("Minden törölve", "Everything deleted")
    }

    fun nextRaceNumber() = (event.value.races.maxOfOrNull { it.number } ?: 0) + 1

    fun startRace() {
        val s = settings.value
        val missing = s.slots.take(s.pilotCount).any { it.pilotId.isEmpty() }
        if (missing) { message.value = t("Minden helyre válassz pilótát.", "Choose a pilot for every slot."); return }
        val freqs = s.slots.take(s.pilotCount).map { it.freq }
        if (freqs.toSet().size != freqs.size) { message.value = t("Két pilóta ugyanazon a csatornán van.", "Two pilots are on the same channel."); return }
        val n = nextRaceNumber()
        engine.start(n, t("Futam $n", "Race $n"))
    }

    private fun onRaceDone(race: Race) {
        val e = event.value
        saveEvent(e.copy(races = e.races + race))
        reviewRaceId.value = race.id
    }

    fun updateRace(r: Race) {
        val e = event.value
        saveEvent(e.copy(races = e.races.map { if (it.id == r.id) r else it }))
    }

    fun deleteRace(id: String) {
        val e = event.value
        saveEvent(e.copy(races = e.races.filter { it.id != id }))
    }

    /** uses the levels from the review of a race as the levels for the next race */
    fun adoptLevels(race: Race) = updateSettings { s ->
        s.copy(slots = s.slots.map { c ->
            race.slots.firstOrNull { it.pilotId == c.pilotId }?.let { c.copy(enterAt = it.enterAt, exitAt = it.exitAt) } ?: c
        })
    }

    // ---------------- connection ----------------

    fun connectUsb() {
        if (connecting.value) return
        val drv = usb.findDriver()
        if (drv == null) { message.value = t("Nem találok USB időmérőt. OTG kábellel csatlakoztattad?", "No USB timer found. Is it connected with an OTG cable?"); return }
        if (!usb.hasPermission(drv.device)) {
            usb.requestPermission(drv.device) { ok -> if (ok) connectUsb() else message.value = t("USB engedély megtagadva.", "USB permission denied.") }
            return
        }
        connecting.value = true
        viewModelScope.launch {
            try {
                val node = withContext(Dispatchers.IO) { usb.open(drv) }
                engine.attach(node)
                message.value = t("Csatlakozva: ${node.info.name} ${node.info.firmware}, ${node.info.seats} vevő", "Connected: ${node.info.name} ${node.info.firmware}, ${en(node.info.seats, "receiver", "receivers")}")
            } catch (e: Exception) {
                message.value = e.message ?: t("Csatlakozási hiba", "Connection error")
            } finally {
                connecting.value = false
            }
        }
    }

    fun connectDemo() { engine.attach(SimNode()); message.value = t("Demó mód: szimulált időmérő", "Demo mode: simulated timer") }
    fun disconnect() = engine.detach(null)

    // ---------------- export / import ----------------

    fun exportJson(uri: Uri) = io(t("Exportálva", "Exported")) {
        val e = event.value
        val ids = e.races.flatMap { r -> r.slots.map { it.pilotId } }.toSet()
        val ps = pilots.value.filter { it.id in ids || e.races.isEmpty() }
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Json.eventToJson(e, ps).toString(1).toByteArray()) }
    }

    fun exportCsv(uri: Uri) = io(t("CSV exportálva", "CSV exported")) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))  // UTF-8 BOM, so Excel reads the accents
            out.write(Json.resultsCsv(event.value).toByteArray())
        }
    }

    fun importJson(uri: Uri) = io(null) {
        val txt = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val o = JSONObject(txt)
        if (o.optString("format") != Json.FORMAT) throw IllegalArgumentException(t("Ez nem Tiny Lap Timer verseny-fájl.", "This is not a Tiny Lap Timer competition file."))
        val imported = Json.event(o)
        val newPilots = o.optJSONArray("pilots")?.let { Json.pilots(it) } ?: emptyList()
        withContext(Dispatchers.Main) {
            // pilots: match by id, then by name; add the rest
            val list = pilots.value.toMutableList()
            for (p in newPilots) if (list.none { it.id == p.id || it.name.equals(p.name, true) }) list.add(p)
            pilots.value = list
            store.savePilots(list)
            val exists = events.value.any { it.id == imported.id }
            val ev = if (exists) imported.copy(id = hu.fpvkorido.data.newId(), name = imported.name + " (import)") else imported
            saveEvent(ev)
            message.value = t("Importálva: ${ev.name}, ${ev.races.size} futam", "Imported: ${ev.name}, ${en(ev.races.size, "race", "races")}")
        }
    }

    private fun io(okMsg: String?, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                if (okMsg != null) message.value = okMsg
            } catch (e: Exception) {
                message.value = t("Hiba: ${e.message}", "Error: ${e.message}")
            }
        }
    }

    override fun onCleared() {
        engine.shutdown()
        voice.shutdown()
    }
}
