package hu.fpvkorido.node

/** One poll of one seat (receiver channel). Times are SystemClock.elapsedRealtime() based, in ms. */
data class SeatReading(
    val lapId: Int,           // node lap counter; changes when the node detects a pass
    val lapTimeMs: Long,      // when the latest detected pass happened (ms, elapsedRealtime base)
    val readTimeMs: Long,     // when this reading was taken
    val rssi: Int,
    val crossing: Boolean,
    val extremumRssi: Int = 0,      // peak/nadir the node reports between polls (0 = none)
    val extremumTimeMs: Long = 0,
)

data class NodeInfo(
    val name: String,
    val firmware: String,
    val seats: Int,
    val apiLevel: Int,
)

/** A lap timer that can be polled seat by seat: the real ESP32-C5 node, or the simulator. */
interface TimerSource {
    val info: NodeInfo
    fun setFrequency(seat: Int, mhz: Int): Boolean   // mhz = 0 switches the seat off
    fun setEnterAt(seat: Int, level: Int): Boolean
    fun setExitAt(seat: Int, level: Int): Boolean
    fun poll(seat: Int): SeatReading?
    fun close()
}

class NodeException(msg: String) : Exception(msg)
