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
    // Common alternatives on Android 5.1 / vendor scanners
    val SCANNER_ACTIONS = listOf(
        SCANNER_ACTION,
        "android.intent.ACTION_DECODE_DATA",
        "com.scanner.broadcast",
        "com.android.server.scannerservice.broadcast"
    )
}

object ScannerHelper {

    fun createScanReceiver(onScanReceived: (String) -> Unit): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.d(TAG, "Broadcast received: action=${intent?.action}")
                intent?.let { scanIntent ->
                    var scannedData = scanIntent.getStringExtra(ScannerConfig.SCANNER_DATA_KEY)
                    if (scannedData.isNullOrEmpty()) {
                        scannedData = scanIntent.getStringExtra("data")
                            ?: scanIntent.getStringExtra("value")
                            ?: scanIntent.getStringExtra("barcode")
                    }
                    if (scannedData.isNullOrEmpty()) {
                        Log.w(TAG, "Received empty or null scan data")
                        return
                    }

                    val trimmed = scannedData.trim()
                    Log.d(TAG, "Scanned: $trimmed")
                    onScanReceived(trimmed)
                }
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
