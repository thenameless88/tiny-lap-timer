package hu.fpvkorido.data

import hu.fpvkorido.t

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** JSON files in the app's private storage; the same JSON is used for export and import. */
class Store(ctx: Context) {
    private val dir = ctx.filesDir
    private val eventsDir = File(dir, "events").apply { mkdirs() }
    private val pilotsFile = File(dir, "pilots.json")

    fun loadPilots(): List<Pilot> = try {
        if (!pilotsFile.exists()) emptyList()
        else Json.pilots(JSONArray(pilotsFile.readText()))
    } catch (_: Exception) { emptyList() }

    fun savePilots(p: List<Pilot>) = writeAtomic(pilotsFile, Json.pilotsToJson(p).toString())

    fun listEvents(): List<Event> = eventsDir.listFiles { f -> f.name.endsWith(".json") }
        ?.mapNotNull { f -> try { Json.event(JSONObject(f.readText())) } catch (_: Exception) { null } }
        ?.sortedByDescending { it.createdAt } ?: emptyList()

    fun saveEvent(e: Event) = writeAtomic(File(eventsDir, "${e.id}.json"), Json.eventToJson(e, null).toString())

    fun deleteEvent(id: String) { File(eventsDir, "$id.json").delete() }

    private fun writeAtomic(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }
}

object Json {
    const val FORMAT = "fpv-korido-event"

    fun pilotsToJson(p: List<Pilot>) = JSONArray().apply {
        p.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) }
    }

    fun pilots(a: JSONArray): List<Pilot> = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Pilot(o.getString("id"), o.getString("name"), o.optInt("color", 0))
    }

    private fun fmtToJson(f: RaceFormat) = JSONObject()
        .put("durationSec", f.durationSec).put("lapLimit", f.lapLimit).put("holeshot", f.holeshot)
        .put("minLapMs", f.minLapMs).put("graceSec", f.graceSec)
        .put("startDelayMinMs", f.startDelayMinMs).put("startDelayMaxMs", f.startDelayMaxMs)

    fun fmt(o: JSONObject?): RaceFormat {
        val d = RaceFormat()
        if (o == null) return d
        return RaceFormat(
            o.optInt("durationSec", d.durationSec), o.optInt("lapLimit", d.lapLimit),
            o.optBoolean("holeshot", d.holeshot), o.optInt("minLapMs", d.minLapMs),
            o.optInt("graceSec", d.graceSec), o.optInt("startDelayMinMs", d.startDelayMinMs),
            o.optInt("startDelayMaxMs", d.startDelayMaxMs),
        )
    }

    fun formatToString(f: RaceFormat): String = fmtToJson(f).toString()

    private fun ints(a: IntArray) = JSONArray().apply { a.forEach { put(it) } }
    private fun ints(a: JSONArray?): IntArray = if (a == null) IntArray(0) else IntArray(a.length()) { a.getInt(it) }

    fun eventToJson(e: Event, pilots: List<Pilot>?): JSONObject = JSONObject().apply {
        put("format", FORMAT)
        put("version", 1)
        put("id", e.id)
        put("name", e.name)
        put("createdAt", e.createdAt)
        if (pilots != null) put("pilots", pilotsToJson(pilots))
        put("races", JSONArray().apply {
            e.races.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id); put("number", r.number); put("name", r.name)
                    put("startedAt", r.startedAt); put("endMs", r.endMs)
                    put("raceFormat", fmtToJson(r.format))
                    put("slots", JSONArray().apply {
                        r.slots.forEach { s ->
                            put(JSONObject().apply {
                                put("pilotId", s.pilotId); put("pilotName", s.pilotName)
                                put("seat", s.seat); put("freq", s.freq)
                                put("enterAt", s.enterAt); put("exitAt", s.exitAt)
                                put("passes", JSONArray().apply {
                                    s.passes.forEach { p ->
                                        put(JSONObject().put("t", p.tMs).put("peak", p.peak)
                                            .put("manual", p.manual).put("deleted", p.deleted))
                                    }
                                })
                                put("histT", ints(s.histT)); put("histV", ints(s.histV))
                            })
                        }
                    })
                })
            }
        })
    }

    fun event(o: JSONObject): Event {
        val races = o.optJSONArray("races") ?: JSONArray()
        return Event(
            id = o.optString("id", newId()),
            name = o.optString("name", t("Esemény", "Competition")),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            races = (0 until races.length()).map { i ->
                val r = races.getJSONObject(i)
                val slots = r.getJSONArray("slots")
                Race(
                    id = r.optString("id", newId()), number = r.optInt("number", i + 1),
                    name = r.optString("name", t("Futam ${i + 1}", "Race ${i + 1}")), startedAt = r.optLong("startedAt"),
                    format = fmt(r.optJSONObject("raceFormat")), endMs = r.optLong("endMs"),
                    slots = (0 until slots.length()).map { k ->
                        val s = slots.getJSONObject(k)
                        val ps = s.optJSONArray("passes") ?: JSONArray()
                        Slot(
                            pilotId = s.getString("pilotId"), pilotName = s.optString("pilotName", "?"),
                            seat = s.optInt("seat"), freq = s.optInt("freq"),
                            enterAt = s.optInt("enterAt"), exitAt = s.optInt("exitAt"),
                            passes = (0 until ps.length()).map { j ->
                                val p = ps.getJSONObject(j)
                                Pass(p.getLong("t"), p.optInt("peak"), p.optBoolean("manual"), p.optBoolean("deleted"))
                            },
                            histT = ints(s.optJSONArray("histT")), histV = ints(s.optJSONArray("histV")),
                        )
                    },
                )
            },
        )
    }

    /** results table, one row per pilot per race */
    fun resultsCsv(e: Event): String {
        val sb = StringBuilder("event;race;place;pilot;channel;laps;total_s;best_lap_s;best_3_consecutive_s;lap_times_s\n")
        fun s(ms: Long?) = ms?.let { "%.3f".format(java.util.Locale.ROOT, it / 1000.0) } ?: ""
        for (r in e.races.sortedBy { it.number }) {
            val res = Laps.rank(r.slots.map { Laps.evaluate(it, r.format) })
            res.forEachIndexed { i, x ->
                sb.append(listOf(e.name, r.name, i + 1, x.slot.pilotName, Channels.label(x.slot.freq),
                    x.lapCount, s(x.totalMs), s(x.bestLap), s(x.best3),
                    x.laps.joinToString(" ") { s(it) }).joinToString(";") { it.toString().replace(";", ",") })
                sb.append('\n')
            }
        }
        return sb.toString()
    }
}
