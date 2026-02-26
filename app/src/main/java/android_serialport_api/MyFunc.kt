package android_serialport_api

object MyFunc {
    @JvmStatic
    fun ByteArrayToHexString(arr: ByteArray, length: Int): String {
        if (length <= 0 || length > arr.size) return ""
        val sb = StringBuilder(length * 3)
        for (i in 0 until length) {
            sb.append(String.format("%02X ", arr[i].toInt() and 0xFF))
        }
        return sb.toString().trim()
    }
}
