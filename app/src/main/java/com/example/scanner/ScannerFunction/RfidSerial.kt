package vet.buffalo.scanner

import android.os.Handler
import android.os.Looper
import android.util.Log
import android_serialport_api.ComBean
import android_serialport_api.SerialHelper
import java.io.File
import java.io.IOException

private const val TAG = "RfidSerial"

/**
 * AnimalRead-style: parse FE 01 12 ... 8F frame; bytes 4..(len-1) = ASCII tag ID.
 * Otherwise treat as UTF-8 string.
 */
fun parseTagFromSerialData(rec: ByteArray, size: Int): String? {
    if (size < 6) return null
    // Frame: FE 01 12 [payload...] 8F
    if ((rec[0].toInt() and 0xFF) == 0xFE && (rec[1].toInt() and 0xFF) == 0x01 &&
        (rec[2].toInt() and 0xFF) == 0x12
    ) {
        val last = size - 1
        if (last > 0 && (rec[last].toInt() and 0xFF) == 0x8F) {
            val payloadLen = last - 3
            if (payloadLen > 0) {
                val raw = String(rec, 3, payloadLen, Charsets.US_ASCII)
                // Strip null bytes and ALL whitespace — the reader sometimes emits spaces
                // inside the tag string (e.g. "900 2470031725623") which are not part of
                // the ISO 11784 tag number and cause server-side validation failures.
                val cleaned = raw
                    .filter { it.isLetterOrDigit() }
                return cleaned.ifBlank { null }
            }
        }
    }
    return try {
        val raw = String(rec, 0, size, Charsets.UTF_8)
        val cleaned = raw.filter { it.isLetterOrDigit() }
        cleaned.ifBlank { null }
    } catch (e: Exception) {
        null
    }
}

/** Common serial port paths used by RFID readers (AnimalRead and similar). Try these so our app can init hardware without opening AnimalRead first. */
private val SERIAL_PORT_CANDIDATES = listOf(
    "/dev/ttyMT0",   // MediaTek
    "/dev/ttyMT1",
    "/dev/ttyS1",
    "/dev/ttyS2",
    "/dev/ttyS3",
    "/dev/ttyAMA0",  // Allwinner
    "/dev/ttyO0",    // OMAP
    "/dev/ttyHSL0",  // Qualcomm
    "/dev/ttyHS0"
)

/**
 * Holds SerialHelper, opens serial port (tries multiple paths like AnimalRead uses),
 * sends Beep+Read on trigger and a wake command at open so the reader works without opening AnimalRead first.
 */
class RfidSerial(
    private val onTag: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var helper: SerialHelper? = null
    private var portPath = "/dev/ttyMT0"
    private var baudRate = 115200

    fun setPort(path: String) { portPath = path }
    fun setBaudRate(rate: Int) { baudRate = rate }

    fun open() {
        if (helper != null) return

        // Power on the RFID module via MediaTek PMIC control files.
        // All three files are rwxrwxrwx (world-writable) so no root is needed.
        // custom_power_control = 1 → supplies power to the RFID module electronics.
        // custom_led_red       = 1 → enables the RF field (the actual "scan" mode).
        // Without both set, the hardware ignores all serial commands completely.
        // AnimalRead (the OEM app) sets these on its startup; we mirror that here
        // so the scanner works from a cold boot without needing AnimalRead to run first.
        val pmicBase = "/sys/bus/platform/drivers/mt-pmic/mt-pmic"
        for ((fileName, value) in listOf("custom_power_control" to "1", "custom_led_red" to "1")) {
            val f = File("$pmicBase/$fileName")
            try {
                if (f.exists()) {
                    f.writeText(value)
                    Log.d(TAG, "RFID PMIC $fileName set to $value")
                } else {
                    Log.w(TAG, "RFID PMIC $fileName not found")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write RFID PMIC $fileName: ${e.message}")
            }
        }
        // Brief delay to let the RF field stabilize after power-on.
        try { Thread.sleep(300) } catch (_: InterruptedException) { }

        val portsToTry = listOf(portPath) + SERIAL_PORT_CANDIDATES.filter { it != portPath }.distinct()
        for (path in portsToTry) {
            try {
                val h = SerialHelper().apply {
                    setPort(path)
                    setBaudRate(baudRate)
                    setOnDataReceivedListener { bean ->
                        val tag = parseTagFromSerialData(bean.rec, bean.size)
                        if (!tag.isNullOrBlank()) {
                            mainHandler.post { onTag(tag.trim()) }
                        }
                    }
                }
                h.openComPort()
                helper = h
                portPath = path
                mainHandler.post { onStatus("Serial open: $portPath") }
                // Attempt 1 — send power-on init immediately, then Beep+Read.
                // This mirrors what AnimalRead does on startup so hardware wakes up
                // without needing AnimalRead to run first.
                mainHandler.postDelayed({
                    try { helper?.sendInit() } catch (e: Exception) {
                        Log.w(TAG, "Init attempt 1 failed", e)
                    }
                }, 300)
                // Attempt 2 — retry after 2 s in case hardware was slow to wake.
                mainHandler.postDelayed({
                    try { helper?.sendInit() } catch (e: Exception) {
                        Log.w(TAG, "Init attempt 2 failed", e)
                    }
                }, 2000)
                // Attempt 3 — final retry after 5 s for very slow hardware boot.
                mainHandler.postDelayed({
                    try { helper?.sendInit() } catch (e: Exception) {
                        Log.w(TAG, "Init attempt 3 failed", e)
                    }
                }, 5000)
                return
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to open $path: ${e.message}")
            }
        }
        Log.e(TAG, "Serial open failed on all ports: $portsToTry")
        mainHandler.post {
            onStatus("Serial failed: no port opened (tried ${portsToTry.size} paths)")
            onError("Could not open RFID port. Try granting the app the same permissions as AnimalRead.")
        }
    }

    fun close() {
        try {
            helper?.closeComPort()
        } catch (e: Exception) {
            Log.w(TAG, "Close", e)
        }
        helper = null
        mainHandler.post { onStatus("Serial closed") }
    }

    fun triggerScan() {
        val h = helper ?: run {
            mainHandler.post { onError("Serial not open") }
            return
        }
        try {
            h.sendBeepThenRead()
        } catch (e: IOException) {
            Log.e(TAG, "Send failed", e)
            mainHandler.post { onError("Send failed: ${e.message}") }
        }
    }

    /** Distinct duplicate feedback: two hardware beeps, no extra RFID read command. */
    fun beepDuplicate() {
        val h = helper ?: return
        Thread({
            try {
                h.sendBeepOnly()
                Thread.sleep(120)
                h.sendBeepOnly()
            } catch (e: Exception) {
                Log.w(TAG, "Duplicate beep failed", e)
            }
        }, "RfidSerial-DuplicateBeep").start()
    }

    fun isOpen(): Boolean = helper != null
}
