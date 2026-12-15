package hu.fpvkorido.node

import hu.fpvkorido.t

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

/** Finds the timer on USB, asks for permission and opens it at the node baud rate. */
class UsbConnector(private val ctx: Context) {
    private val usb = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private val action = ctx.packageName + ".USB_PERMISSION"

    private val prober: UsbSerialProber by lazy {
        val table = UsbSerialProber.getDefaultProbeTable()
        table.addProduct(0x303A, 0x1001, CdcAcmSerialDriver::class.java) // Espressif USB JTAG/serial
        UsbSerialProber(table)
    }

    fun findDriver(): UsbSerialDriver? {
        val drivers = prober.findAllDrivers(usb)
        return drivers.firstOrNull { it.device.vendorId == 0x303A } ?: drivers.firstOrNull()
    }

    fun hasPermission(d: UsbDevice) = usb.hasPermission(d)

    fun requestPermission(d: UsbDevice, onResult: (Boolean) -> Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action != action) return
                try { ctx.unregisterReceiver(this) } catch (_: Exception) { }
                onResult(i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
            }
        }
        ContextCompat.registerReceiver(ctx, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(action).setPackage(ctx.packageName), flags)
        usb.requestPermission(d, pi)
    }

    /** opens the port; blocking (runs the handshake), call off the main thread */
    fun open(driver: UsbSerialDriver): UsbNode {
        val conn = usb.openDevice(driver.device) ?: throw NodeException(t("Nem sikerült megnyitni az USB eszközt.", "Could not open the USB device."))
        val port = driver.ports[0]
        try {
            port.open(conn)
            port.setParameters(921600, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
            // DTR/RTS low: on ESP32 boards these lines drive reset/boot, so leave the chip running
            try { port.dtr = false; port.rts = false } catch (_: Exception) { }
        } catch (e: Exception) {
            try { port.close() } catch (_: Exception) { }
            conn.close()
            throw NodeException(t("USB port hiba: ${e.message}", "USB port error: ${e.message}"))
        }
        val node = UsbNode(port, conn)
        try {
            node.handshake()
        } catch (e: Exception) {
            node.close()
            throw e
        }
        return node
    }
}
