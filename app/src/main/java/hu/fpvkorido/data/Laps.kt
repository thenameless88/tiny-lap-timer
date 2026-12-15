package hu.fpvkorido.data

import kotlin.math.max

/** Why a pass does not count */
enum class PassState { LAP, HOLESHOT, DELETED, TOO_SHORT, BEFORE_START, AFTER_FINISH }

data class PassView(val index: Int, val pass: Pass, val state: PassState, val lapNo: Int, val lapMs: Long)

data class SlotResult(
    val slot: Slot,
    val laps: List<Long>,         // lap times, ms
    val totalMs: Long,            // from race start (or holeshot) to the last counted pass
    val lastPassMs: Long,         // race time of the last counted pass
    val finished: Boolean,
    val passes: List<PassView>,
) {
    val lapCount get() = laps.size
    val bestLap: Long? get() = laps.minOrNull()
    val best3: Long? get() = if (laps.size < 3) null else (0..laps.size - 3).minOf { laps[it] + laps[it + 1] + laps[it + 2] }
}

object Laps {

    /**
     * Turns a slot's passes into laps: drops deleted passes, passes before the start,
     * passes closer than the minimum lap time, and passes after the pilot finished.
     */
    fun evaluate(slot: Slot, f: RaceFormat): SlotResult {
        val sorted = slot.passes.withIndex().sortedBy { it.value.tMs }
        val views = ArrayList<PassView>()
        val laps = ArrayList<Long>()
        var lastT: Long? = if (f.holeshot) null else 0L
        var lastCounted = 0L
        var finished = false
        val limitMs = f.durationSec * 1000L
        for ((i, p) in sorted) {
            val state: PassState
            var lapNo = 0
            var lapMs = 0L
            when {
                p.deleted -> state = PassState.DELETED
                p.tMs < 0 -> state = PassState.BEFORE_START
                finished -> state = PassState.AFTER_FINISH
                lastT == null -> { state = PassState.HOLESHOT; lastT = p.tMs; lastCounted = p.tMs }
                p.tMs - lastT!! < f.minLapMs -> state = PassState.TOO_SHORT
                else -> {
                    state = PassState.LAP
                    lapMs = p.tMs - lastT!!
                    laps.add(lapMs)
                    lapNo = laps.size
                    lastT = p.tMs
                    lastCounted = p.tMs
                    if (f.lapLimit > 0 && laps.size >= f.lapLimit) finished = true
                    if (f.durationSec > 0 && p.tMs >= limitMs) finished = true
                }
            }
            views.add(PassView(i, p, state, lapNo, lapMs))
        }
        return SlotResult(slot, laps, if (laps.isEmpty()) 0 else lastCounted, lastCounted, finished, views)
    }

    /** ranking: more laps first, then whoever completed them sooner */
    fun rank(results: List<SlotResult>): List<SlotResult> =
        results.sortedWith(compareByDescending<SlotResult> { it.lapCount }.thenBy { if (it.lapCount == 0) Long.MAX_VALUE else it.lastPassMs })

    /**
     * Recomputes passes from the recorded RSSI curve with new EnterAt/ExitAt levels:
     * a pass starts when RSSI reaches EnterAt and ends when it drops below ExitAt; its time is
     * the middle of the highest stretch of the curve. Manual passes are kept.
     */
    fun recalc(slot: Slot, enterAt: Int, exitAt: Int): List<Pass> {
        val t = slot.histT
        val v = slot.histV
        val out = ArrayList<Pass>()
        var inCross = false
        var peak = 0
        var peakFirst = 0L
        var peakLast = 0L
        for (i in t.indices) {
            val r = v[i]
            if (!inCross) {
                if (r >= enterAt) {
                    inCross = true; peak = r; peakFirst = t[i].toLong(); peakLast = peakFirst
                }
            } else {
                if (r > peak) { peak = r; peakFirst = t[i].toLong(); peakLast = peakFirst }
                else if (r == peak) peakLast = t[i].toLong()
                if (r < exitAt) {
                    inCross = false
                    out.add(Pass(tMs = (peakFirst + peakLast) / 2, peak = peak))
                }
            }
        }
        out.addAll(slot.passes.filter { it.manual })
        return out.sortedBy { it.tMs }
    }

    /**
     * Suggests EnterAt/ExitAt from a recorded race. The noise floor is the median level; the
     * peaks of the curve are sorted, and if a clear gap separates weak peaks (false spikes) from
     * the strong ones (real passes), EnterAt goes into the middle of that gap; otherwise it sits
     * at 55 % of the way from the floor to the typical pass peak. ExitAt is half way from the
     * floor to EnterAt.
     */
    fun suggest(slot: Slot): Pair<Int, Int>? {
        val v = slot.histV
        if (v.size < 50) return null
        val floor = v.sorted()[v.size / 2]
        val peaks = ArrayList<Int>()
        val win = 8
        var lastPeakIdx = -100
        for (i in win until v.size - win) {
            val r = v[i]
            if (r < floor + 25 || i - lastPeakIdx <= win) continue
            var isMax = true
            for (k in i - win..i + win) if (v[k] > r) { isMax = false; break }
            if (isMax) { peaks.add(r); lastPeakIdx = i }
        }
        if (peaks.size < 2) return null
        peaks.sort()
        val passLevel = peaks[peaks.size * 3 / 4]
        val span = max(passLevel - floor, 20)
        var enter = floor + (span * 0.55).toInt()
        var bestGap = 0
        for (i in 0 until peaks.size - 1) {
            val gap = peaks[i + 1] - peaks[i]
            val above = peaks.size - 1 - i
            if (above >= 2 && gap > bestGap) { bestGap = gap; enter = peaks[i] + gap / 2 }
        }
        if (bestGap < 15) enter = floor + (span * 0.55).toInt()
        enter = enter.coerceIn(floor + (span * 0.3).toInt(), floor + (span * 0.85).toInt()).coerceIn(2, 250)
        val exit = (floor + (enter - floor) / 2).coerceIn(1, enter - 1)
        return enter to exit
    }

    fun fmt(ms: Long?): String {
        if (ms == null) return "–"
        val s = ms / 1000.0
        val loc = hu.fpvkorido.I18n.lang.locale  // 12,34 in Hungarian, 12.34 in English
        return if (s >= 60) "%d:%05.2f".format(loc, (s / 60).toInt(), s % 60) else "%.2f".format(loc, s)
    }
}
