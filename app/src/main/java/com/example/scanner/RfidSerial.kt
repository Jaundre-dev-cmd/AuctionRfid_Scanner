package vet.buffalo.scanner

import android.os.Handler
import android.os.Looper
import android.util.Log
import android_serialport_api.ComBean
import android_serialport_api.SerialHelper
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
                return String(rec, 3, payloadLen, Charsets.US_ASCII)
            }
        }
    }
    return try {
        String(rec, 0, size, Charsets.UTF_8).takeIf { it.isNotBlank() }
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
                // Wake the reader with one Beep+Read so it initializes (avoids needing AnimalRead.apk opened first).
                mainHandler.postDelayed({
                    try {
                        helper?.sendBeepThenRead()
                    } catch (e: Exception) {
                        Log.w(TAG, "Wake send failed", e)
                    }
                }, 300)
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

    fun isOpen(): Boolean = helper != null
}
