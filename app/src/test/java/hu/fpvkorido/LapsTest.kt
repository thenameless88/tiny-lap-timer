package hu.fpvkorido

import hu.fpvkorido.data.Laps
import hu.fpvkorido.data.Pass
import hu.fpvkorido.data.PassState
import hu.fpvkorido.data.RaceFormat
import hu.fpvkorido.data.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LapsTest {
    private fun slot(vararg t: Long, deleted: Set<Long> = emptySet()) =
        Slot("p", "P", 0, 5658, 110, 90, t.map { Pass(it, deleted = it in deleted) })

    @Test fun holeshotThenLaps() {
        val r = Laps.evaluate(slot(2000, 12000, 22500), RaceFormat(durationSec = 0, holeshot = true))
        assertEquals(listOf(10000L, 10500L), r.laps)
        assertEquals(PassState.HOLESHOT, r.passes[0].state)
    }

    @Test fun fromStartSignal() {
        val r = Laps.evaluate(slot(9000, 19000), RaceFormat(durationSec = 0, holeshot = false))
        assertEquals(listOf(9000L, 10000L), r.laps)
    }

    @Test fun tooShortAndDeletedAreFiltered() {
        val r = Laps.evaluate(slot(1000, 11000, 12000, 21000, 25000, deleted = setOf(25000)),
            RaceFormat(durationSec = 0, minLapMs = 3000))
        assertEquals(listOf(10000L, 10000L), r.laps)
        assertEquals(PassState.TOO_SHORT, r.passes[2].state)
        assertEquals(PassState.DELETED, r.passes[4].state)
    }

    @Test fun beforeStartIgnored() {
        val r = Laps.evaluate(slot(-500, 1000, 11000), RaceFormat(durationSec = 0))
        assertEquals(PassState.BEFORE_START, r.passes[0].state)
        assertEquals(listOf(10000L), r.laps)
    }

    @Test fun timeLimitFinishesOnFirstPassAfterExpiry() {
        val r = Laps.evaluate(slot(1000, 11000, 21000, 31000, 41000), RaceFormat(durationSec = 25))
        assertEquals(3, r.lapCount)          // the 31 s pass completes the lap that ran over time
        assertTrue(r.finished)
        assertEquals(PassState.AFTER_FINISH, r.passes[4].state)
    }

    @Test fun lapLimit() {
        val r = Laps.evaluate(slot(1000, 11000, 21000, 31000), RaceFormat(durationSec = 0, lapLimit = 2))
        assertEquals(2, r.lapCount)
        assertTrue(r.finished)
    }

    @Test fun rankByLapsThenTime() {
        val f = RaceFormat(durationSec = 0)
        val a = Laps.evaluate(slot(1000, 11000, 21000).copy(pilotName = "A"), f)
        val b = Laps.evaluate(slot(1000, 10000, 20000).copy(pilotName = "B"), f)
        val c = Laps.evaluate(slot(1000, 9000).copy(pilotName = "C"), f)
        assertEquals(listOf("B", "A", "C"), Laps.rank(listOf(a, c, b)).map { it.slot.pilotName })
    }

    @Test fun recalcFromCurve() {
        // floor 40, two passes peaking at 150 (t=1000 and t=5000), one small spike 100 at t=3000
        val t = (0..6000 step 20).toList()
        val v = t.map { x ->
            when {
                x in 900..1100 -> 150 - kotlin.math.abs(x - 1000) / 2
                x in 4900..5100 -> 150 - kotlin.math.abs(x - 5000) / 2
                x in 2980..3020 -> 100
                else -> 40
            }
        }
        val s = Slot("p", "P", 0, 5658, 110, 90, emptyList(), t.toIntArray(), v.toIntArray())
        assertEquals(listOf(1000L, 5000L), Laps.recalc(s, 110, 90).map { it.tMs })
        assertEquals(3, Laps.recalc(s, 95, 60).size)
        val (enter, exit) = Laps.suggest(s)!!
        assertTrue("enter $enter", enter in 101..149)
        assertTrue("exit $exit", exit in 41 until enter)
    }
}
