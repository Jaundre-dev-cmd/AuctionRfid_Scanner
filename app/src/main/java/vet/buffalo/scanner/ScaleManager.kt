package vet.buffalo.scanner

import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Timer
import java.util.TimerTask
import java.util.UUID
import kotlin.math.abs

// ── BLE UUIDs ────────────────────────────────────────────────────────────────

val GMT_SERVICE_UUID: UUID = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
val GMT_NOTIFY_UUID:  UUID = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
val GMT_WRITE_UUID:   UUID = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
private val GMT_CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

// ── State ─────────────────────────────────────────────────────────────────────

data class GmtWeightState(
    val weightRaw: Int? = null,
    val weightDisplay: String? = null,
    val isOverflow: Boolean = false,
    val isZero: Boolean = false,
    val isStable: Boolean = false,
    val isNet: Boolean = false,
    val isConnected: Boolean = false,
    val statusText: String = "Disconnected",
    val error: String? = null
) {
    fun formattedWeight(): String = weightDisplay?.let { "$it kg" } ?: "-- kg"
}

// ── BLE manager ───────────────────────────────────────────────────────────────

private const val TAG_GMT = "GmtX1BLE"
private const val MAX_CONNECT_ATTEMPTS = 3
private const val RETRY_CONNECT_DELAY_MS = 1_200L
private const val GMT_SLAVE_ID: Byte = 0x01
private const val OVERFLOW_HIGH = 9_999_999
private const val OVERFLOW_LOW  = -9_999_999

@SuppressLint("MissingPermission")
class ScaleBLEManager(
    private val context: Context,
    private val onState: (GmtWeightState) -> Unit
) {
    private val mainHandler  = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var pollTimer: Timer? = null
    private var rxBuffer = ByteArray(0)
    private var pollIndex = 0
    private var state = GmtWeightState()
    private var pendingDevice: BluetoothDevice? = null
    private var connectedDevice: BluetoothDevice? = null
    private var connectAttempt = 0

    private val weightFrame = buildReadHolding(0x0000, 2)
    private val statusFrame = buildReadHolding(0x0004, 1)
    private val polls = listOf(weightFrame, statusFrame)

    fun connect(device: BluetoothDevice) {
        mainHandler.removeCallbacksAndMessages(null)
        connectedDevice = null
        closeGatt()
        pendingDevice = device
        connectAttempt = 0
        connectInternal(device)
    }

    fun disconnect() {
        connectedDevice = null
        pendingDevice = null
        connectAttempt = 0
        mainHandler.removeCallbacksAndMessages(null)
        closeGatt()
        postState(GmtWeightState(statusText = "Disconnected"))
    }

    fun isConnected(): Boolean = state.isConnected

    private fun connectInternal(device: BluetoothDevice) {
        connectAttempt += 1
        val label = device.name ?: device.address
        val statusText = when {
            connectAttempt == 1      -> "Connecting to $label..."
            connectedDevice != null  -> "Reconnecting to $label…"
            else -> "Retrying ($connectAttempt/$MAX_CONNECT_ATTEMPTS)..."
        }
        postState(GmtWeightState(statusText = statusText, isConnected = false))
        gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } else {
            @Suppress("DEPRECATION")
            device.connectGatt(context, false, gattCallback)
        }
    }

    private fun closeGatt() {
        stopPolling()
        writeChar = null
        try { gatt?.disconnect(); gatt?.close() } catch (e: Exception) { Log.w(TAG_GMT, e.message ?: "close error") }
        gatt = null
        rxBuffer = ByteArray(0)
    }

    private fun scheduleRetry(status: Int): Boolean {
        val device = pendingDevice ?: return false
        if (connectAttempt >= MAX_CONNECT_ATTEMPTS) return false
        postState(GmtWeightState(statusText = "Retrying…", error = "GATT error $status"))
        mainHandler.postDelayed({ closeGatt(); connectInternal(device) }, RETRY_CONNECT_DELAY_MS)
        return true
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    connectAttempt = 0
                    postState(state.copy(statusText = "Discovering services…"))
                    g.discoverServices()
                }
                else -> {
                    stopPolling(); writeChar = null
                    val wasConnected = state.isConnected
                    val lastDevice   = connectedDevice
                    g.close(); gatt = null
                    if (wasConnected && lastDevice != null) {
                        Log.w(TAG_GMT, "Drop — reconnecting to ${lastDevice.address}")
                        postState(GmtWeightState(statusText = "Reconnecting…", isConnected = false))
                        mainHandler.postDelayed({ connectInternal(lastDevice) }, RETRY_CONNECT_DELAY_MS)
                        return
                    }
                    if (status != BluetoothGatt.GATT_SUCCESS && scheduleRetry(status)) return
                    postState(GmtWeightState(
                        statusText = "Disconnected",
                        error = if (status != BluetoothGatt.GATT_SUCCESS) "GATT error $status" else null
                    ))
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                postState(state.copy(error = "Service discovery failed ($status)")); return
            }
            val svc = g.getService(GMT_SERVICE_UUID)
            if (svc == null) {
                val found = g.services.map { it.uuid.toString().take(8) }
                postState(state.copy(error = "GMT service not found. Found: $found")); return
            }
            writeChar = svc.getCharacteristic(GMT_WRITE_UUID)
            val notifyChar = svc.getCharacteristic(GMT_NOTIFY_UUID)
            if (notifyChar == null) { postState(state.copy(error = "Notify char not found")); return }
            g.setCharacteristicNotification(notifyChar, true)
            val desc = notifyChar.getDescriptor(GMT_CCCD_UUID)
            if (desc != null) enableNotify(g, desc)
            else { connectedDevice = pendingDevice; pendingDevice = null
                   postState(state.copy(isConnected = true, statusText = "Connected", error = null))
                   startPolling() }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            connectedDevice = pendingDevice; pendingDevice = null
            postState(state.copy(isConnected = true, statusText = "Connected", error = null))
            startPolling()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            rxBuffer += value; parseBuffer()
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                val v = c.value ?: return; rxBuffer += v; parseBuffer()
            }
        }
    }

    private fun parseBuffer() {
        if (rxBuffer.size < 5) return
        if (rxBuffer[0] != GMT_SLAVE_ID) { rxBuffer = ByteArray(0); return }
        val func = rxBuffer[1].toInt() and 0xFF
        when {
            func == 0x03 || func == 0x04 -> {
                val byteCount = rxBuffer[2].toInt() and 0xFF
                val totalLen  = 3 + byteCount + 2
                if (rxBuffer.size < totalLen) return
                val frame = rxBuffer.copyOfRange(0, totalLen)
                val crcRecv = (frame[totalLen - 2].toInt() and 0xFF) or ((frame[totalLen - 1].toInt() and 0xFF) shl 8)
                val crcCalc = crc16(frame.copyOfRange(0, totalLen - 2))
                if (crcRecv == crcCalc) handleResponse(byteCount, frame.copyOfRange(3, 3 + byteCount))
                else Log.w(TAG_GMT, "CRC mismatch")
                rxBuffer = if (rxBuffer.size > totalLen) rxBuffer.copyOfRange(totalLen, rxBuffer.size) else ByteArray(0)
            }
            else -> rxBuffer = ByteArray(0)
        }
    }

    private fun handleResponse(byteCount: Int, data: ByteArray) {
        when (byteCount) {
            4 -> {
                val weight = ((data[0].toInt() and 0xFF) shl 24) or ((data[1].toInt() and 0xFF) shl 16) or
                             ((data[2].toInt() and 0xFF) shl 8)  or (data[3].toInt() and 0xFF)
                val overflow = weight == OVERFLOW_HIGH || weight == OVERFLOW_LOW
                val display  = formatWeight(weight)
                if (weight != state.weightRaw || display != state.weightDisplay || overflow != state.isOverflow)
                    postState(state.copy(weightRaw = weight, weightDisplay = display, isOverflow = overflow))
            }
            2 -> {
                val s       = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
                val isZero  = s and 0x0001 != 0
                val isStbl  = s and 0x0100 != 0
                val isNet   = s and 0x0200 != 0
                if (isZero != state.isZero || isStbl != state.isStable || isNet != state.isNet)
                    postState(state.copy(isZero = isZero, isStable = isStbl, isNet = isNet))
            }
        }
    }

    private fun formatWeight(raw: Int): String {
        val neg   = raw < 0; val v = abs(raw)
        val whole = v / 1000; val dec = v % 1000
        val d1 = dec / 100; val d2 = (dec / 10) % 10; val d3 = dec % 10
        var two = whole * 100 + d1 * 10 + d2
        if (d3 >= 5) two += 1
        val fw = two / 100; val fd = two % 100
        return "${if (neg) "-" else ""}$fw.${fd.toString().padStart(2, '0')}"
    }

    private fun startPolling() {
        stopPolling()
        pollTimer = Timer("GmtX1Poll", true).apply {
            scheduleAtFixedRate(object : TimerTask() { override fun run() { doPoll() } }, 0L, 750L)
        }
    }

    private fun stopPolling() { pollTimer?.cancel(); pollTimer = null }

    private fun doPoll() {
        val wc = writeChar ?: return; val g = gatt ?: return
        val frame = polls[pollIndex]; pollIndex = (pollIndex + 1) % polls.size
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeCharacteristic(wc, frame, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            } else {
                @Suppress("DEPRECATION") wc.value = frame
                @Suppress("DEPRECATION") wc.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION") g.writeCharacteristic(wc)
            }
        } catch (e: Exception) { Log.e(TAG_GMT, "Poll: ${e.message}") }
    }

    private fun enableNotify(g: BluetoothGatt, desc: BluetoothGattDescriptor) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(desc, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            @Suppress("DEPRECATION") desc.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION") g.writeDescriptor(desc)
        }
    }

    private fun postState(s: GmtWeightState) { state = s; mainHandler.post { onState(s) } }

    private fun buildReadHolding(addr: Int, qty: Int): ByteArray {
        val buf = ByteArray(8)
        buf[0] = GMT_SLAVE_ID; buf[1] = 0x03
        buf[2] = ((addr shr 8) and 0xFF).toByte(); buf[3] = (addr and 0xFF).toByte()
        buf[4] = ((qty  shr 8) and 0xFF).toByte(); buf[5] = (qty  and 0xFF).toByte()
        val crc = crc16(buf.copyOfRange(0, 6))
        buf[6] = (crc and 0xFF).toByte(); buf[7] = ((crc shr 8) and 0xFF).toByte()
        return buf
    }

    private fun crc16(buf: ByteArray): Int {
        var crc = 0xFFFF
        for (b in buf) { crc = crc xor (b.toInt() and 0xFF); repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1 } }
        return crc
    }
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

class WeightViewModel(application: Application) : AndroidViewModel(application) {

    private val _weightState = MutableStateFlow(GmtWeightState())
    val weightState: StateFlow<GmtWeightState> = _weightState.asStateFlow()

    private val bleManager = ScaleBLEManager(application) { _weightState.value = it }

    fun connect(device: BluetoothDevice) { bleManager.connect(device) }
    fun disconnect() { bleManager.disconnect() }
}
