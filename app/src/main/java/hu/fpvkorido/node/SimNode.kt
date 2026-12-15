package hu.fpvkorido.node

import hu.fpvkorido.t

import android.os.SystemClock
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Demo timer: pretends to be an 8-seat node. Each active seat gets a pilot that passes the gate
 * every 8-15 s, with now and then a short false spike (to try the post-race filters on).
 */
class SimNode : TimerSource {
    override val info = NodeInfo(name = t("Demó (szimulált)", "Demo (simulated)"), firmware = "sim", seats = 8, apiLevel = 0)

    private class Blip(val t: Long, val height: Double, val widthMs: Double)

    private inner class Seat(val index: Int) {
        var freq = 0
        var enter = 110
        var exit = 90
        val rnd = Random(index * 7919 + SystemClock.elapsedRealtime())
        val meanLap = 9000 + rnd.nextInt(4000)
        val blips = ArrayDeque<Blip>()
        var nextPass = SystemClock.elapsedRealtime() + 2000 + rnd.nextInt(6000)
        var lapId = 0
        var lastLapTime = 0L
        var crossing = false
        var crossPeak = 0
        var crossPeakT = 0L

        fun schedule(now: Long) {
            while (nextPass < now + 3000) {
                blips.addLast(Blip(nextPass, 95.0 + rnd.nextInt(60), 180.0 + rnd.nextInt(140)))
                if (rnd.nextInt(100) < 18) {  // false spike: reflection, other quad, etc.
                    val t = nextPass + 1500 + rnd.nextInt(3000)
                    blips.addLast(Blip(t, 70.0 + rnd.nextInt(30), 40.0 + rnd.nextInt(40)))
                }
                nextPass += (meanLap + rnd.nextInt(-1800, 1800)).toLong()
            }
            while (blips.isNotEmpty() && blips.first().t < now - 2000) blips.removeFirst()
        }

        fun rssiAt(t: Long): Int {
            var v = 40.0 + rnd.nextDouble(-4.0, 4.0)
            for (b in blips) {
                val dt = (t - b.t) / b.widthMs
                if (dt > -4 && dt < 4) v += b.height * exp(-dt * dt)
            }
            return v.roundToInt().coerceIn(1, 254)
        }
    }

    private val seats = Array(8) { Seat(it) }

    override fun setFrequency(seat: Int, mhz: Int): Boolean { seats[seat].freq = mhz; return true }
    override fun setEnterAt(seat: Int, level: Int): Boolean { seats[seat].enter = level; return true }
    override fun setExitAt(seat: Int, level: Int): Boolean { seats[seat].exit = level; return true }

    override fun poll(seat: Int): SeatReading? {
        SystemClock.sleep(4)  // roughly the USB round trip of a real node
        val s = seats[seat]
        val now = SystemClock.elapsedRealtime()
        if (s.freq == 0) return SeatReading(s.lapId, s.lastLapTime, now, 30, false)
        s.schedule(now)
        val r = s.rssiAt(now)
        // the node's own pass detection: EnterAt/ExitAt hysteresis, pass time at the peak
        if (!s.crossing && r >= s.enter) {
            s.crossing = true; s.crossPeak = r; s.crossPeakT = now
        } else if (s.crossing) {
            if (r > s.crossPeak) { s.crossPeak = r; s.crossPeakT = now }
            if (r < s.exit) {
                s.crossing = false
                s.lapId = (s.lapId + 1) and 0xFF
                s.lastLapTime = s.crossPeakT
            }
        }
        return SeatReading(s.lapId, s.lastLapTime, now, r, s.crossing)
    }

    override fun close() {}
}
