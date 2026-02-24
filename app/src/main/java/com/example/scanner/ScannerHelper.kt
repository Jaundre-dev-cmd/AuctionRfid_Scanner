package com.example.scanner

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

private const val TAG = "EarTagScanner"

object ScannerConfig {
    const val SCANNER_ACTION = "scan.rcv.message"
    const val SCANNER_DATA_KEY = "barcodeData"
}

object ScannerHelper {

    fun createScanReceiver(onScanReceived: (String) -> Unit): BroadcastReceiver {
        return object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.d(TAG, "Broadcast received: action=${intent?.action}")
                intent?.let { scanIntent ->
                    val scannedData = scanIntent.getStringExtra(ScannerConfig.SCANNER_DATA_KEY)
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
            addAction(ScannerConfig.SCANNER_ACTION)
        }
    }

    fun registerReceiver(context: Context, receiver: BroadcastReceiver) {
        Log.d(TAG, "Registering scanner receiver for action: ${ScannerConfig.SCANNER_ACTION}")
        ContextCompat.registerReceiver(
            context,
            receiver,
            createScannerIntentFilter(),
            ContextCompat.RECEIVER_EXPORTED
        )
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
