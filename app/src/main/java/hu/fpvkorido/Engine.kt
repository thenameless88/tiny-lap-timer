package hu.fpvkorido

import android.os.SystemClock
import hu.fpvkorido.data.Laps
import hu.fpvkorido.data.Pass
import hu.fpvkorido.data.PassState
import hu.fpvkorido.data.Race
import hu.fpvkorido.data.RaceFormat
import hu.fpvkorido.data.Slot
import hu.fpvkorido.node.NodeInfo
import hu.fpvkorido.node.TimerSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

enum class Phase { IDLE, STAGING, RUNNING, FINISHING }

/** what one race slot is set to before the start */
data class SlotConfig(val pilotId: String, val pilotName: String, val freq: Int, val enterAt: Int, val exitAt: Int)

data class LiveSlot(
    val cfg: SlotConfig,
    val rssi: Int,
    val crossing: Boolean,
    val spark: IntArray,
    val peak: Int,          // highest RSSI of the last ~10 s, for setting the levels
    val laps: Int,
    val lastLap: Long?,
    val bestLap: Long?,
    val finished: Boolean,
    val place: Int,
)

data class LiveState(
    val node: NodeInfo? = null,
    val error: String? = null,
    val phase: Phase = Phase.IDLE,
    val raceMs: Long = 0,
    val slots: List<LiveSlot> = emptyList(),
    val pollHz: Int = 0,
)

/**
 * Polls the timer on its own thread and runs the race: staging, start, laps, time limit,
 * finish. Everything that changes race state runs on that thread (UI calls are queued).
 */
class Engine(private val voice: Voice, private val onRaceDone: (Race) -> Unit) {

    private val _state = MutableStateFlow(LiveState())
    val state: StateFlow<LiveState> = _state

    private val cmds = ConcurrentLinkedQueue<() -> Unit>()
    @Volatile private var alive = true
    private var source: TimerSource? = null
    private var error: String? = null

    // ---- race setup (poll thread) ----
    private var configs: List<SlotConfig> = emptyList()
    private var format = RaceFormat()
    private var raceNumber = 1
    private var raceName = ""

    // ---- per slot runtime ----
    private class Run(val cfg: SlotConfig) {
        var lastLapId = -1
        var rssi = 0
        var crossing = false
        val spark = IntArray(SPARK)       // one point per SPARK_MS, holding the bucket's maximum
        var sparkPos = 0
        var sparkBucket = -1L
        // race recording: one point per HIST_MS, keeping the bucket's maximum and when it happened
        var hBucket = Long.MIN_VALUE
        var hMax = -1
        var hMaxT = 0L
        val passes = ArrayList<Pass>()
        val histT = IntArrayList()
        val histV = IntArrayList()
        var finishedAnnounced = false
    }
    private var runs: List<Run> = emptyList()

    private var phase = Phase.IDLE
    private var startAt = 0L         // elapsedRealtime of the race start
    private var startWall = 0L
    private var finishDeadline = 0L
    private val announcedRemaining = HashSet<Int>()

    private var lastPublish = 0L
    private var pollCount = 0
    private var pollHz = 0
    private var hzWindow = SystemClock.elapsedRealtime()

    private val thread = Thread({ loop() }, "timer-poll").apply { isDaemon = true; start() }

    // ---------------- public API (any thread) ----------------

    fun attach(src: TimerSource) = post {
        source?.close()
        source = src
        error = null
        runs.forEach { it.lastLapId = -1 }
        applyConfig()
    }

    fun detach(msg: String? = null) = post { dropSource(msg) }

    fun configure(slots: List<SlotConfig>, f: RaceFormat) = post {
        val changed = slots.map { it.freq to Pair(it.enterAt, it.exitAt) } != configs.map { it.freq to Pair(it.enterAt, it.exitAt) }
        configs = slots
        format = f
        if (phase == Phase.IDLE) {
            runs = slots.mapIndexed { i, c -> Run(c).also { r -> runs.getOrNull(i)?.let { r.lastLapId = it.lastLapId } } }
            if (changed) applyConfig()
        }
    }

    fun start(number: Int, name: String) = post {
        if (phase != Phase.IDLE || source == null || configs.isEmpty()) return@post
        raceNumber = number
        raceName = name
        runs = configs.mapIndexed { i, c -> Run(c).also { r -> runs.getOrNull(i)?.let { r.lastLapId = it.lastLapId } } }
        announcedRemaining.clear()
        val delay = format.startDelayMinMs + Random.nextInt(maxOf(1, format.startDelayMaxMs - format.startDelayMinMs + 1))
        startAt = SystemClock.elapsedRealtime() + 2000 + delay
        phase = Phase.STAGING
        voice.staging()
    }

    /** stops a running race (saved) or cancels the countdown (not saved) */
    fun stop() = post {
        when (phase) {
            Phase.STAGING -> { phase = Phase.IDLE; voice.stopSpeaking() }
            Phase.RUNNING, Phase.FINISHING -> finishRace()
            Phase.IDLE -> {}
        }
    }

    fun shutdown() {
        alive = false
        post { source?.close(); source = null }
    }

    // ---------------- poll thread ----------------

    private fun post(c: () -> Unit) { cmds.add(c) }

    private fun dropSource(msg: String?) {
        source?.close()
        source = null
        error = msg
        if (phase == Phase.RUNNING || phase == Phase.FINISHING) finishRace() else phase = Phase.IDLE
    }

    private fun applyConfig() {
        val src = source ?: return
        val n = minOf(configs.size, src.info.seats)
        try {
            for (seat in 0 until src.info.seats.coerceAtMost(8)) {
                if (seat < n) {
                    val c = configs[seat]
                    src.setFrequency(seat, c.freq)
                    src.setEnterAt(seat, c.enterAt)
                    src.setExitAt(seat, c.exitAt)
                } else {
                    src.setFrequency(seat, 0)
                }
            }
        } catch (e: Exception) {
            dropSource(t("Kapcsolat megszakadt: ${e.message}", "Connection lost: ${e.message}"))
        }
    }

    private fun loop() {
        while (alive) {
            while (true) { val c = cmds.poll() ?: break; try { c() } catch (_: Exception) { } }
            val src = source
            if (src == null || runs.isEmpty()) {
                SystemClock.sleep(30)
            } else {
                try {
                    val n = minOf(runs.size, src.info.seats)
                    for (seat in 0 until n) {
                        val r = src.poll(seat) ?: continue
                        handle(runs[seat], r.readTimeMs, r.rssi, r.crossing, r.lapId, r.lapTimeMs, r.extremumRssi, r.extremumTimeMs)
                        pollCount++
                    }
                } catch (e: Exception) {
                    dropSource(t("Kapcsolat megszakadt: ${e.message}", "Connection lost: ${e.message}"))
                }
            }
            tick()
            publish()
        }
    }

    private fun recording() = phase == Phase.STAGING || phase == Phase.RUNNING || phase == Phase.FINISHING

    private fun handle(run: Run, readT: Long, rssi: Int, crossing: Boolean, lapId: Int, lapT: Long, extR: Int, extT: Long) {
        run.rssi = rssi
        run.crossing = crossing
        val b = readT / SPARK_MS
        if (b != run.sparkBucket) {
            run.sparkBucket = b
            run.sparkPos++
            run.spark[run.sparkPos % SPARK] = rssi
        } else if (rssi > run.spark[run.sparkPos % SPARK]) {
            run.spark[run.sparkPos % SPARK] = rssi
        }
        if (recording()) {
            record(run, readT, rssi)
            if (extR > 0) record(run, extT, extR)
        }
        if (run.lastLapId == -1) { run.lastLapId = lapId; return }
        if (lapId == run.lastLapId) return
        run.lastLapId = lapId
        if (phase != Phase.RUNNING && phase != Phase.FINISHING) return
        val t = lapT - startAt
        val peak = maxOf(run.histV.maxSince(run.histT, (t - 400).toInt()), run.hMax)  // + the bucket not yet written
        run.passes.add(Pass(tMs = t, peak = peak))
        announce(run)
    }

    private fun record(run: Run, t: Long, v: Int) {
        val b = t / HIST_MS
        if (b != run.hBucket) {
            flushHist(run)
            run.hBucket = b; run.hMax = v; run.hMaxT = t
        } else if (v > run.hMax) {
            run.hMax = v; run.hMaxT = t
        }
    }

    private fun flushHist(run: Run) {
        if (run.hMax >= 0) { run.histT.add((run.hMaxT - startAt).toInt()); run.histV.add(run.hMax) }
        run.hMax = -1
    }

    private fun slotOf(run: Run) = Slot(run.cfg.pilotId, run.cfg.pilotName, 0, run.cfg.freq, run.cfg.enterAt, run.cfg.exitAt, run.passes.toList())

    private fun announce(run: Run) {
        val res = Laps.evaluate(slotOf(run), format)
        val last = res.passes.maxByOrNull { it.pass.tMs } ?: return
        if (last.state == PassState.LAP) {
            voice.lap(run.cfg.pilotName, last.lapNo, last.lapMs)
        }
        if (res.finished && !run.finishedAnnounced) {
            run.finishedAnnounced = true
            voice.finished(run.cfg.pilotName)
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        when (phase) {
            Phase.STAGING -> if (now >= startAt) {
                phase = Phase.RUNNING
                startWall = System.currentTimeMillis()
                voice.beepStart()
            }
            Phase.RUNNING -> {
                val ms = now - startAt
                if (format.durationSec > 0) {
                    val left = format.durationSec - (ms / 1000).toInt()
                    for (mark in intArrayOf(60, 30, 10)) {
                        if (format.durationSec > mark && left == mark && announcedRemaining.add(mark)) voice.remaining(mark)
                    }
                    if (ms >= format.durationSec * 1000L) {
                        phase = Phase.FINISHING
                        finishDeadline = now + format.graceSec * 1000L
                        voice.beepEnd()
                        voice.timeUp()
                    }
                }
                if (format.lapLimit > 0 && allFinished()) finishRace()
            }
            Phase.FINISHING -> if (now >= finishDeadline || allFinished()) finishRace()
            Phase.IDLE -> {}
        }
    }

    private fun allFinished() = runs.isNotEmpty() && runs.all { Laps.evaluate(slotOf(it), format).finished }

    private fun finishRace() {
        val endMs = SystemClock.elapsedRealtime() - startAt
        phase = Phase.IDLE
        runs.forEach { flushHist(it) }
        val slots = runs.mapIndexed { i, r ->
            // sort history by time (extremum points arrive out of order)
            val idx = (0 until r.histT.size).sortedBy { r.histT[it] }
            Slot(r.cfg.pilotId, r.cfg.pilotName, i, r.cfg.freq, r.cfg.enterAt, r.cfg.exitAt, r.passes.toList(),
                IntArray(idx.size) { r.histT[idx[it]] }, IntArray(idx.size) { r.histV[idx[it]] })
        }
        val race = Race(number = raceNumber, name = raceName, startedAt = startWall, format = format, slots = slots, endMs = endMs)
        val ranked = Laps.rank(slots.map { Laps.evaluate(it, format) })
        voice.raceOver()
        ranked.firstOrNull()?.takeIf { it.lapCount > 0 && slots.size > 1 }?.let { voice.winner(it.slot.pilotName) }
        runs = configs.mapIndexed { i, c -> Run(c).also { n -> runs.getOrNull(i)?.let { n.lastLapId = it.lastLapId } } }
        onRaceDone(race)
    }

    private fun publish() {
        val now = SystemClock.elapsedRealtime()
        if (now - hzWindow >= 1000) {
            pollHz = (pollCount * 1000 / (now - hzWindow)).toInt() / maxOf(1, runs.size)
            pollCount = 0; hzWindow = now
        }
        if (now - lastPublish < 50) return
        lastPublish = now
        val results = runs.map { Laps.evaluate(slotOf(it), format) }
        val order = Laps.rank(results)
        _state.value = LiveState(
            node = source?.info,
            error = error,
            phase = phase,
            raceMs = when (phase) {
                Phase.IDLE -> 0
                else -> now - startAt
            },
            slots = runs.mapIndexed { i, r ->
                val res = results[i]
                val spark = IntArray(SPARK) { k -> r.spark[(r.sparkPos + 1 + k) % SPARK] }
                LiveSlot(r.cfg, r.rssi, r.crossing, spark, spark.max(), res.lapCount, res.laps.lastOrNull(), res.bestLap,
                    res.finished, order.indexOf(res) + 1)
            },
            pollHz = pollHz,
        )
    }

    companion object {
        const val SPARK = 160       // points in the live curve
        const val SPARK_MS = 40L    // 160 x 40 ms = 6.4 s
        const val HIST_MS = 20L     // race recording resolution
    }
}

/** growable int list without boxing */
class IntArrayList {
    private var a = IntArray(1024)
    var size = 0
        private set
    fun add(v: Int) { if (size == a.size) a = a.copyOf(a.size * 2); a[size++] = v }
    operator fun get(i: Int) = a[i]
    fun maxSince(times: IntArrayList, t: Int): Int {
        var m = 0
        var i = size - 1
        while (i >= 0 && times[i] >= t) { if (a[i] > m) m = a[i]; i-- }
        return m
    }
}
