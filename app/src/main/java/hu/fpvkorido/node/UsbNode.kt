package hu.fpvkorido.node

import hu.fpvkorido.t

import android.hardware.usb.UsbDeviceConnection
import android.os.SystemClock
import com.hoho.android.usbserial.driver.UsbSerialPort

/**
 * RotorHazard node serial protocol (as spoken by Widscan58 on the ESP32-C5 and by S32_BPill nodes).
 * A read is one command byte; the node answers with the value bytes plus an 8-bit sum checksum.
 * A write is the command byte, the value bytes and their checksum. Values are big-endian.
 */
object Cmd {
    const val READ_FREQUENCY = 0x03
    const val READ_LAP_STATS = 0x05
    const val READ_LAP_PASS_STATS = 0x0D
    const val READ_LAP_EXTREMUMS = 0x0E
    const val READ_REVISION_CODE = 0x22
    const val READ_ENTER_AT_LEVEL = 0x31
    const val READ_EXIT_AT_LEVEL = 0x32
    const val READ_MULTINODE_COUNT = 0x39
    const val READ_CURNODE_INDEX = 0x3A
    const val READ_FW_VERSION = 0x3D
    const val READ_FW_PROCTYPE = 0x40
    const val WRITE_FREQUENCY = 0x51
    const val WRITE_ENTER_AT_LEVEL = 0x71
    const val WRITE_EXIT_AT_LEVEL = 0x72
    const val WRITE_CURNODE_INDEX = 0x7A

    const val FLAG_CROSSING = 0x01
    const val FLAG_PEAK = 0x02
    const val FW_TEXT_SIZE = 16
    const val FREQ_OFF = 1111   // what RotorHazard writes to power a seat down
}

class UsbNode(
    private val port: UsbSerialPort,
    private val connection: UsbDeviceConnection,
) : TimerSource {

    private val rx = ByteArray(1024)
    private var curSeat = -1
    private var apiLevel = 0
    override lateinit var info: NodeInfo
        private set

    // ---- framing ----

    private fun drain() {
        try {
            while (port.read(rx, 2) > 0) { /* discard stale bytes */ }
        } catch (_: Exception) { }
    }

    private fun readExact(n: Int, timeoutMs: Long): ByteArray? {
        val out = ByteArray(n)
        var got = 0
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (got < n) {
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0) return null
            val r = port.read(rx, left.toInt().coerceAtLeast(1))
            if (r > 0) {
                val take = minOf(r, n - got)
                System.arraycopy(rx, 0, out, got, take)
                got += take
            }
        }
        return out
    }

    /** returns the value bytes (without checksum), or null after retries */
    @Synchronized
    fun readBlock(cmd: Int, size: Int, retries: Int = 3): ByteArray? {
        repeat(retries + 1) { attempt ->
            try {
                if (attempt > 0) drain()  // only after a failed exchange: draining costs a USB timeout
                port.write(byteArrayOf(cmd.toByte()), 100)
                val d = readExact(size + 1, 120) ?: return@repeat
                var sum = 0
                for (i in 0 until size) sum += d[i].toInt() and 0xFF
                if ((sum and 0xFF) == (d[size].toInt() and 0xFF)) return d.copyOf(size)
            } catch (e: java.io.IOException) {
                throw NodeException("USB: ${e.message}")
            }
        }
        return null
    }

    @Synchronized
    fun writeBlock(cmd: Int, data: ByteArray) {
        val buf = ByteArray(data.size + 2)
        buf[0] = cmd.toByte()
        var sum = 0
        data.forEachIndexed { i, b -> buf[i + 1] = b; sum += b.toInt() and 0xFF }
        buf[buf.size - 1] = (sum and 0xFF).toByte()
        try {
            port.write(buf, 100)
        } catch (e: java.io.IOException) {
            throw NodeException("USB: ${e.message}")
        }
    }

    private fun u8(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
    private fun u16(d: ByteArray, i: Int) = (u8(d, i) shl 8) or u8(d, i + 1)

    private fun readText(cmd: Int): String? =
        readBlock(cmd, Cmd.FW_TEXT_SIZE)?.let { b ->
            String(b, Charsets.US_ASCII).trim { it <= ' ' || it == '\u0000' }.ifEmpty { null }
        }

    // ---- setup ----

    fun handshake(): NodeInfo {
        // the ESP32 may still be booting right after the port is opened
        SystemClock.sleep(1200)
        drain()
        var rev: ByteArray? = null
        for (i in 0 until 6) {
            rev = readBlock(Cmd.READ_REVISION_CODE, 2, 1)
            if (rev != null) break
            SystemClock.sleep(300)
        }
        if (rev == null || u8(rev, 0) != 0x25)
            throw NodeException(t("Az eszköz nem válaszol időmérő-node-ként. Fut rajta a Widscan58 firmware?", "The device does not answer as a timer node. Is the Widscan58 firmware on it?"))
        apiLevel = u8(rev, 1)
        if (apiLevel < 21) throw NodeException(t("Túl régi node API ($apiLevel); legalább 21 kell.", "Node API too old ($apiLevel); 21 or newer needed."))
        val seats = if (apiLevel >= 32) (readBlock(Cmd.READ_MULTINODE_COUNT, 1)?.let { u8(it, 0) } ?: 1) else 1
        if (seats < 1) throw NodeException(t("A node nem jelez vevőt (0 ülés).", "The node reports no receivers (0 seats)."))
        val fw = if (apiLevel >= 34) readText(Cmd.READ_FW_VERSION) ?: "?" else "API $apiLevel"
        val type = if (apiLevel >= 35) readText(Cmd.READ_FW_PROCTYPE) ?: "" else ""
        info = NodeInfo(name = type.ifEmpty { "RotorHazard node" }, firmware = fw, seats = seats, apiLevel = apiLevel)
        return info
    }

    private fun selectSeat(seat: Int): Boolean {
        if (info.seats <= 1 || seat == curSeat) return true
        repeat(6) {
            writeBlock(Cmd.WRITE_CURNODE_INDEX, byteArrayOf(seat.toByte()))
            val r = readBlock(Cmd.READ_CURNODE_INDEX, 1, 0)
            if (r != null && u8(r, 0) == seat) { curSeat = seat; return true }
            SystemClock.sleep(20)
        }
        curSeat = -1
        return false
    }

    @Synchronized
    override fun setFrequency(seat: Int, mhz: Int): Boolean {
        if (!selectSeat(seat)) return false
        val v = if (mhz > 0) mhz else Cmd.FREQ_OFF
        repeat(5) {
            writeBlock(Cmd.WRITE_FREQUENCY, byteArrayOf((v shr 8).toByte(), v.toByte()))
            val r = readBlock(Cmd.READ_FREQUENCY, 2)
            if (r != null && u16(r, 0) == v) return true
        }
        return false
    }

    private fun setLevel(seat: Int, wr: Int, rd: Int, level: Int): Boolean {
        if (!selectSeat(seat)) return false
        val v = level.coerceIn(1, 254)
        repeat(5) {
            writeBlock(wr, byteArrayOf(v.toByte()))
            val r = readBlock(rd, 1)
            if (r != null && u8(r, 0) == v) return true
        }
        return false
    }

    @Synchronized
    override fun setEnterAt(seat: Int, level: Int) =
        setLevel(seat, Cmd.WRITE_ENTER_AT_LEVEL, Cmd.READ_ENTER_AT_LEVEL, level)

    @Synchronized
    override fun setExitAt(seat: Int, level: Int) =
        setLevel(seat, Cmd.WRITE_EXIT_AT_LEVEL, Cmd.READ_EXIT_AT_LEVEL, level)

    @Synchronized
    override fun poll(seat: Int): SeatReading? {
        if (!selectSeat(seat)) return null
        val t0 = SystemClock.elapsedRealtime()
        val first = readBlock(if (apiLevel >= 32) Cmd.READ_LAP_PASS_STATS else Cmd.READ_LAP_STATS,
                              if (apiLevel >= 32) 8 else 16) ?: return null
        val t1 = SystemClock.elapsedRealtime()
        val d = if (apiLevel >= 32) first + (readBlock(Cmd.READ_LAP_EXTREMUMS, 8) ?: return null) else first
        // the node stamped its values half-way through the first exchange (as RotorHazard assumes)
        val readTime = (t0 + t1) / 2
        val lapId = u8(d, 0)
        val msSinceLap = u16(d, 1)
        val rssi = u8(d, 3)
        val flags = u8(d, 8)
        var extR = 0
        var extT = 0L
        if (flags and Cmd.FLAG_PEAK != 0) {
            val r = u8(d, 11)
            if (r in 1..254) {
                extR = r
                extT = readTime - u16(d, 12)
            }
        }
        return SeatReading(
            lapId = lapId,
            lapTimeMs = readTime - msSinceLap,
            readTimeMs = readTime,
            rssi = rssi,
            crossing = flags and Cmd.FLAG_CROSSING != 0,
            extremumRssi = extR,
            extremumTimeMs = extT,
        )
    }

    override fun close() {
        try { port.close() } catch (_: Exception) { }
        try { connection.close() } catch (_: Exception) { }
    }
}
