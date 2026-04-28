package android_serialport_api

import android.util.Log
import java.io.IOException

private const val TAG = "SerialPort"

/**
 * Opens serial port, reads in background thread, dispatches to listener.
 * AnimalRead-style: Beep (FE 04 02...) then Read (FE 01 02...) to scan RFID.
 */
class SerialHelper {

    private var mSerialPort: SerialPort? = null
    private var mPort: String = "/dev/ttyMT0"
    private var mBaudRate: Int = 115200
    private var mReadThread: Thread? = null
    private var mRunning = false

    var onDataReceived: ((ComBean) -> Unit)? = null

    fun setPort(port: String) { mPort = port }
    fun setBaudRate(rate: Int) { mBaudRate = rate }
    fun setOnDataReceivedListener(listener: (ComBean) -> Unit) { onDataReceived = listener }

    @Throws(IOException::class)
    fun openComPort() {
        if (mSerialPort != null) return
        mSerialPort = SerialPort.openPort(mPort, mBaudRate, 0)
            ?: throw IOException("Could not open $mPort (permission denied or no libserial_port.so?)")
        mRunning = true
        mReadThread = Thread(ReadThread(), "SerialHelper-Read").apply { start() }
        Log.i(TAG, "Opened $mPort @ $mBaudRate")
    }

    fun closeComPort() {
        mRunning = false
        mReadThread = null
        try {
            mSerialPort?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Close port", e)
        }
        mSerialPort = null
        Log.i(TAG, "Closed $mPort")
    }

    @Throws(IOException::class)
    fun send(data: ByteArray) {
        mSerialPort?.getOutputStream()?.write(data)
        mSerialPort?.getOutputStream()?.flush()
        Log.d(TAG, "Sent ${data.size}B: ${MyFunc.ByteArrayToHexString(data, data.size)}")
    }

    /**
     * Sends the hardware "open/power-on" sequence — equivalent to what AnimalRead sends
     * on startup to wake the RFID module from sleep. Follows it with a Beep+Read so the
     * reader is fully active. Call this on app start so we don't need AnimalRead.
     */
    @Throws(IOException::class)
    fun sendInit() {
        send(OPEN_CMD)
        try { Thread.sleep(150) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
        send(BEEP_CMD)
        try { Thread.sleep(100) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
        send(READ_CMD)
    }

    /** AnimalRead Beep command then Read command (once per scan). */
    @Throws(IOException::class)
    fun sendBeepThenRead() {
        send(BEEP_CMD)
        try { Thread.sleep(100) } catch (e: InterruptedException) { Thread.currentThread().interrupt() }
        send(READ_CMD)
    }

    /** Sends only the hardware beep command without starting another RFID read. */
    @Throws(IOException::class)
    fun sendBeepOnly() {
        send(BEEP_CMD)
    }

    private inner class ReadThread : Runnable {
        override fun run() {
            val buffer = ByteArray(256)
            val ins = mSerialPort?.getInputStream() ?: return
            Log.d(TAG, "ReadThread started")
            while (mRunning) {
                try {
                    val n = ins.read(buffer)
                    if (n > 0) {
                        val bean = ComBean(mPort, buffer.copyOf(n), n)
                        Log.d(TAG, "Recv ${n}B: ${MyFunc.ByteArrayToHexString(buffer, n)}")
                        onDataReceived?.invoke(bean)
                    }
                } catch (e: IOException) {
                    if (mRunning) Log.w(TAG, "Read error", e)
                    break
                }
            }
            Log.d(TAG, "ReadThread ended")
        }
    }

    companion object {
        /**
         * Open/Init: FE 01 00 00 00 01 8F
         * Device=01 (RFID), Cmd=00 (power-on/open), checksum=01+00=01.
         * AnimalRead sends this on startup to wake the RFID module from sleep.
         */
        private val OPEN_CMD = byteArrayOf(
            0xFE.toByte(), 0x01, 0x00, 0x00, 0x00, 0x01, 0x8F.toByte()
        )
        /** Beep: FE 04 02 00 00 06 8F */
        private val BEEP_CMD = byteArrayOf(
            0xFE.toByte(), 0x04, 0x02, 0x00, 0x00, 0x06, 0x8F.toByte()
        )
        /** Read: FE 01 02 00 00 03 8F */
        private val READ_CMD = byteArrayOf(
            0xFE.toByte(), 0x01, 0x02, 0x00, 0x00, 0x03, 0x8F.toByte()
        )
    }
}
