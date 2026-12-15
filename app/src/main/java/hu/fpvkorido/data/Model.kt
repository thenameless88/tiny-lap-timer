package hu.fpvkorido.data

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().substring(0, 8)

data class Pilot(val id: String = newId(), val name: String, val color: Int = 0)

/** 5.8 GHz video channels */
object Channels {
    /** only RaceBand: its 37 MHz spacing keeps up to 4 pilots apart */
    val bands: List<Pair<String, List<Int>>> = listOf(
        "R" to listOf(5658, 5695, 5732, 5769, 5806, 5843, 5880, 5917),
    )
    val all: List<Pair<String, Int>> = bands.flatMap { (b, f) -> f.mapIndexed { i, mhz -> "$b${i + 1}" to mhz } }

    fun label(mhz: Int): String = all.firstOrNull { it.second == mhz }?.let { "${it.first} · $mhz" } ?: "$mhz MHz"

    /** RaceBand R1, R3, R6, R8 spacing works best for 4 pilots */
    fun defaultFor(count: Int): List<Int> = when (count) {
        1 -> listOf(5658)
        2 -> listOf(5695, 5880)
        3 -> listOf(5658, 5769, 5917)
        else -> listOf(5658, 5732, 5843, 5917)
    }
}

data class RaceFormat(
    val durationSec: Int = 120,     // 0 = no time limit
    val lapLimit: Int = 0,          // 0 = no lap limit
    val holeshot: Boolean = true,   // first pass of the gate starts the first lap
    val minLapMs: Int = 3000,       // passes closer than this to the previous one are filtered out
    val graceSec: Int = 30,         // after the time is up, how long a pilot may still finish the lap
    val startDelayMinMs: Int = 1000,
    val startDelayMaxMs: Int = 3000,
)

/** A gate pass. tMs is relative to the race start. */
data class Pass(
    val tMs: Long,
    val peak: Int = 0,
    val manual: Boolean = false,
    val deleted: Boolean = false,
)

data class Slot(
    val pilotId: String,
    val pilotName: String,
    val seat: Int,
    val freq: Int,
    val enterAt: Int,
    val exitAt: Int,
    val passes: List<Pass> = emptyList(),
    val histT: IntArray = IntArray(0),   // ms from race start (may be negative: just before the start)
    val histV: IntArray = IntArray(0),   // RSSI
)

data class Race(
    val id: String = newId(),
    val number: Int,
    val name: String,
    val startedAt: Long,          // wall clock, for display
    val format: RaceFormat,
    val slots: List<Slot>,
    val endMs: Long,              // when the race was stopped, ms from start
)

data class Event(
    val id: String = newId(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val races: List<Race> = emptyList(),
)
