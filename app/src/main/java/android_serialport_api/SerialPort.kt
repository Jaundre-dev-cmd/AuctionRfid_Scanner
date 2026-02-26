package android_serialport_api

import android.util.Log
import java.io.FileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Opens serial port via native lib (libserial_port.so).
 * JNI: open(String path, int baudrate, int flags) -> FileDescriptor; close() uses mFd.
 * Compatible with android-serialport-api / AnimalRead-style .so on Android 5.1+.
 */
class SerialPort private constructor(
    private val path: String,
    private val baudrate: Int,
    private val flags: Int
) {
    var mFd: FileDescriptor? = null
        private set

    private var mFileInputStream: FileInputStream? = null
    private var mFileOutputStream: FileOutputStream? = null

    init {
        mFd = openOrNull(path, baudrate, flags)
        if (mFd == null) {
            throw IOException("Could not open serial port $path at $baudrate")
        }
        mFileInputStream = FileInputStream(mFd)
        mFileOutputStream = FileOutputStream(mFd)
        Log.d(TAG, "SerialPort opened: $path")
    }

    fun getInputStream(): FileInputStream = checkNotNull(mFileInputStream) { "Port closed" }
    fun getOutputStream(): FileOutputStream = checkNotNull(mFileOutputStream) { "Port closed" }

    /** Call this to close port (closes streams then native close). .so expects method name "close". */
    fun release() {
        try {
            mFileInputStream?.close()
            mFileOutputStream?.close()
            close()
        } finally {
            mFd = null
            mFileInputStream = null
            mFileOutputStream = null
        }
    }

    /** Implemented by libserial_port.so; reads mFd from this object. */
    private external fun close()

    companion object {
        private const val TAG = "SerialPort"

        init {
            try {
                System.loadLibrary("serial_port")
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "libserial_port.so not found (add to jniLibs/armeabi-v7a)", e)
            }
        }

        /** Opens port; returns null if native lib missing or open fails. */
        @JvmStatic
        fun openOrNull(path: String, baudrate: Int, flags: Int = 0): FileDescriptor? {
            return try {
                open(path, baudrate, flags)
            } catch (e: Throwable) {
                Log.e(TAG, "Open failed", e)
                null
            }
        }

        /** JNI: open(String path, int baudrate, int flags) -> FileDescriptor (libserial_port.so). */
        @JvmStatic
        private external fun open(path: String, baudrate: Int, flags: Int): FileDescriptor?

        /** Open port; returns null if native lib missing or open fails (e.g. permission denied). */
        @JvmStatic
        fun openPort(path: String, baudrate: Int, flags: Int = 0): SerialPort? = try {
            SerialPort(path, baudrate, flags)
        } catch (e: Throwable) {
            Log.e(TAG, "Open failed", e)
            null
        }
    }
}
