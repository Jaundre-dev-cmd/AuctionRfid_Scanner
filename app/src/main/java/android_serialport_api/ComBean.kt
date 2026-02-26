package android_serialport_api

/**
 * Data received from serial port (same shape as AnimalRead).
 */
class ComBean(
    val port: String,
    val rec: ByteArray,
    val size: Int
)
