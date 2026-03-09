package vet.buffalo.scanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

private const val TAG = "EarTagScanner"

object ScannerConfig {
    const val SCANNER_ACTION = "scan.rcv.message"
    const val SCANNER_DATA_KEY = "barcodeData"

    /** All known vendor broadcast actions so the app receives scans from any supported device. */
    val SCANNER_ACTIONS = listOf(
        SCANNER_ACTION,
        "android.intent.ACTION_DECODE_DATA",
        "com.scanner.broadcast",
        "com.android.server.scannerservice.broadcast",
        "com.symbol.datawedge.api.RESULT_ACTION",
        "com.symbol.datawedge.api.RESULT_ACTION_INTENT",
        "com.zebra.datawedge.api.RESULT_ACTION",
        "com.honeywell.scan.broadcast",
        "com.honeywell.decode.intent.ACTION",
        "com.newland.scanservice.broadcast",
        "com.scan.broadcast",
        "com.zk.scanner.broadcast",
        "com.urovo.scanner.broadcast",
        "com.sunmi.scanner.ACTION_DATA_CODE_RECEIVED",
        "com.datalogic.action.SCAN_RESULT",
        "com.animalread.scan",
        "com.animalread.RESULT",
        "com.rfid.scan.result"
    ).distinct()

    /** All known intent extra keys for scanned data (vendor-specific). */
    val SCANNER_DATA_KEYS = listOf(
        SCANNER_DATA_KEY,
        "data",
        "value",
        "barcode",
        "barcode_string",
        "com.symbol.datawedge.data_string",
        "scanner_result",
        "scan_result",
        "decode_data",
        "ScanResult",
        "SCAN_BARCODE1",
        "EXTRA_BARCODE_STRING"
    )
}

object ScannerHelper {

    fun createScanReceiver(onScanReceived: (String) -> Unit): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.d(TAG, "Broadcast received: action=${intent?.action}")
                intent ?: return
                var scannedData: String? = null
                for (key in ScannerConfig.SCANNER_DATA_KEYS) {
                    scannedData = intent.getStringExtra(key)
                    if (!scannedData.isNullOrBlank()) break
                }
                if (scannedData.isNullOrBlank()) {
                    @Suppress("UNCHECKED_CAST", "DEPRECATION")
                    val list = intent.getSerializableExtra("com.symbol.datawedge.decode_data") as? ArrayList<ByteArray>
                    if (!list.isNullOrEmpty() && list[0].isNotEmpty()) {
                        scannedData = String(list[0], Charsets.UTF_8)
                    }
                }
                if (scannedData.isNullOrBlank()) {
                    Log.w(TAG, "Received empty scan data (extras: ${intent.extras?.keySet()})")
                    return
                }
                val trimmed = scannedData.trim()
                Log.d(TAG, "Scanned: $trimmed")
                onScanReceived(trimmed)
            }
        }
    }

    fun createScannerIntentFilter(): IntentFilter {
        return IntentFilter().apply {
            ScannerConfig.SCANNER_ACTIONS.forEach { addAction(it) }
        }
    }

    fun registerReceiver(context: Context, receiver: BroadcastReceiver) {
        Log.d(TAG, "Registering scanner receiver (Android ${Build.VERSION.SDK_INT})")
        val filter = createScannerIntentFilter()
        if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        Log.i(TAG, "Scanner receiver registered successfully")
    }

    fun unregisterReceiver(context: Context, receiver: BroadcastReceiver) {
        try {
            context.unregisterReceiver(receiver)
            Log.d(TAG, "Scanner receiver unregistered")
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Receiver was not registered, ignoring unregister")
        }
    }
}

@Composable
fun ScannerEffect(onScanReceived: (String) -> Unit) {
    val context = LocalContext.current

    DisposableEffect(Unit) {
        val receiver = ScannerHelper.createScanReceiver(onScanReceived)
        ScannerHelper.registerReceiver(context, receiver)

        onDispose {
            ScannerHelper.unregisterReceiver(context, receiver)
        }
    }
}
