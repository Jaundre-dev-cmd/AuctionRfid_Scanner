package vet.buffalo.scanner.connection

import android.content.Context
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.os.Build
import android.util.Log
import vet.buffalo.scanner.BuildConfig
import java.util.UUID

private const val TAG = "ScannerSignalAdvertiser"

data class ScannerSignalState(
    val isAdvertising: Boolean = false,
    val status: String = "Not broadcasting"
)

/**
 * Scanner-side Wi-Fi Direct local-service advertiser.
 *
 * This does not implement the tablet receiver yet. It only makes this scanner
 * discoverable to another device running the app. The tablet side can later
 * discover service type [_buffalo-scanner._tcp] and connect/approve.
 */
class ScannerSignalAdvertiser(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel = manager?.initialize(appContext, appContext.mainLooper, null)
    private val sessionId = UUID.randomUUID().toString()
    private var serviceInfo: WifiP2pDnsSdServiceInfo? = null

    fun start(
        deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        onState: (ScannerSignalState) -> Unit
    ) {
        val mgr = manager
        val ch = channel
        if (mgr == null || ch == null) {
            onState(ScannerSignalState(false, "Wi-Fi Direct is not available on this device"))
            return
        }

        stop {
            onState(ScannerSignalState(false, "Preparing scanner signal..."))
            val record = mapOf(
                "app" to "Buffalo Scanner",
                "role" to "scanner",
                "session" to sessionId,
                "device" to deviceLabel,
                "version" to BuildConfig.VERSION_NAME
            )
            Log.d(TAG, "Advertising _buffalo-scanner._tcp txt=$record")
            val info = WifiP2pDnsSdServiceInfo.newInstance(
                "BuffaloScanner-$sessionId",
                "_buffalo-scanner._tcp",
                record
            )
            serviceInfo = info

            // Clear stale services first. Several Android Wi-Fi Direct stacks keep
            // old DNS-SD records around and discovery becomes unreliable unless the
            // local service table is reset before adding a fresh advertisement.
            mgr.clearLocalServices(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    Log.d(TAG, "Old Wi-Fi Direct local services cleared")
                    addServiceAndBecomeDiscoverable(mgr, ch, info, onState)
                }

                override fun onFailure(reason: Int) {
                    Log.w(TAG, "clearLocalServices failed ($reason), continuing")
                    addServiceAndBecomeDiscoverable(mgr, ch, info, onState)
                }
            })
        }
    }

    private fun addServiceAndBecomeDiscoverable(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        info: WifiP2pDnsSdServiceInfo,
        onState: (ScannerSignalState) -> Unit
    ) {
        mgr.addLocalService(ch, info, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "Scanner DNS-SD local service added: $sessionId")
                onState(ScannerSignalState(true, "Scanner signal added. Starting discovery..."))
                startPeerDiscovery(mgr, ch, onState)
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "Scanner signal advertising failed: $reason")
                onState(ScannerSignalState(false, "Could not start scanner signal (code $reason)"))
            }
        })
    }

    private fun startPeerDiscovery(
        mgr: WifiP2pManager,
        ch: WifiP2pManager.Channel,
        onState: (ScannerSignalState) -> Unit
    ) {
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "Wi-Fi Direct peer discovery started")
                onState(ScannerSignalState(true, "Broadcasting scanner signal — waiting for tablet"))
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "discoverPeers failed: $reason")
                onState(ScannerSignalState(true, "Signal active, but peer discovery failed (code $reason)"))
            }
        })
    }

    fun stop(onStopped: (() -> Unit)? = null) {
        val mgr = manager
        val ch = channel
        val info = serviceInfo
        if (mgr == null || ch == null || info == null) {
            onStopped?.invoke()
            return
        }

        mgr.removeLocalService(ch, info, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                Log.d(TAG, "Scanner signal advertising stopped")
                serviceInfo = null
                onStopped?.invoke()
            }

            override fun onFailure(reason: Int) {
                Log.w(TAG, "Scanner signal stop failed: $reason")
                serviceInfo = null
                onStopped?.invoke()
            }
        })
    }
}
