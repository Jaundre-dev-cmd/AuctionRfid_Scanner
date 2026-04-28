package vet.buffalo.scanner.connection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONObject
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private const val REMOTE_LINK_TAG = "RemoteScannerLink"
private const val REMOTE_TAG_PORT = 8988

data class RemoteScannerLinkState(
    val isActive: Boolean = false,
    val isConnected: Boolean = false,
    val status: String = "Not connected",
    val sentCount: Int = 0
)

/**
 * Scanner-side tag transport over an already-approved Wi-Fi Direct connection.
 *
 * The scanner advertises via [ScannerSignalAdvertiser]. Once Android reports a
 * P2P group, this class opens a tiny newline-delimited JSON socket channel:
 * - if this scanner is group owner, it waits for the tablet to connect here;
 * - if the tablet is group owner, the scanner connects to the tablet's group IP.
 */
class RemoteScannerLink(context: Context) {
    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val channel = manager?.initialize(appContext, appContext.mainLooper, null)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var state: RemoteScannerLinkState = RemoteScannerLinkState()
    private var stateCallback: ((RemoteScannerLinkState) -> Unit)? = null
    private var receiver: BroadcastReceiver? = null
    private var serverSocket: ServerSocket? = null
    private var socket: Socket? = null
    private var writer: BufferedWriter? = null
    private val writerLock = Any()

    fun start(onState: (RemoteScannerLinkState) -> Unit) {
        stateCallback = onState
        if (manager == null || channel == null) {
            emit(RemoteScannerLinkState(false, false, "Wi-Fi Direct is not available"))
            return
        }

        emit(state.copy(isActive = true, status = "Waiting for tablet connection..."))
        startServer()
        registerConnectionReceiver()
        requestConnectionInfo()
    }

    fun stop() {
        receiver?.let {
            runCatching { appContext.unregisterReceiver(it) }
            receiver = null
        }
        closeSockets()
        emit(RemoteScannerLinkState(false, false, "Not connected", state.sentCount))
    }

    fun sendTag(tagId: String, onResult: (Boolean, String) -> Unit) {
        val cleanTag = tagId.trim()
        if (cleanTag.isBlank()) {
            onResult(false, "Empty tag")
            return
        }

        scope.launch {
            val payload = JSONObject()
                .put("type", "tag")
                .put("tagId", cleanTag)
                .put("timestamp", System.currentTimeMillis())
                .put("messageId", UUID.randomUUID().toString())
                .toString()

            val result = runCatching {
                synchronized(writerLock) {
                    val activeWriter = writer ?: error("Tablet data channel is not connected yet")
                    activeWriter.write(payload)
                    activeWriter.newLine()
                    activeWriter.flush()
                }
            }

            mainHandler.post {
                if (result.isSuccess) {
                    emit(state.copy(isConnected = true, status = "Sent tag $cleanTag", sentCount = state.sentCount + 1))
                    onResult(true, "Sent to tablet")
                } else {
                    val message = result.exceptionOrNull()?.message ?: "Could not send tag"
                    emit(state.copy(isConnected = false, status = message))
                    onResult(false, message)
                }
            }
        }
    }

    private fun registerConnectionReceiver() {
        if (receiver != null) return
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                        val networkInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(WifiP2pManager.EXTRA_NETWORK_INFO)
                        }
                        if (networkInfo?.isConnected == true) {
                            requestConnectionInfo()
                        } else {
                            clearSocket()
                            emit(state.copy(isConnected = false, status = "Tablet disconnected"))
                        }
                    }
                }
            }
        }

        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter)
        }
    }

    private fun requestConnectionInfo() {
        val mgr = manager ?: return
        val ch = channel ?: return
        mgr.requestConnectionInfo(ch) { info ->
            if (info?.groupFormed != true) {
                emit(state.copy(isConnected = false, status = "Waiting for tablet connection..."))
                return@requestConnectionInfo
            }

            if (info.isGroupOwner) {
                Log.d(REMOTE_LINK_TAG, "Scanner is group owner; waiting on port $REMOTE_TAG_PORT")
                emit(state.copy(isConnected = false, status = "Connected. Waiting for tablet data channel..."))
            } else {
                val host = info.groupOwnerAddress?.hostAddress
                if (host.isNullOrBlank()) {
                    emit(state.copy(isConnected = false, status = "Connected, but tablet IP is unavailable"))
                } else {
                    connectToGroupOwner(host)
                }
            }
        }
    }

    private fun startServer() {
        if (serverSocket != null) return
        scope.launch {
            runCatching {
                serverSocket = ServerSocket(REMOTE_TAG_PORT)
                while (true) {
                    val client = serverSocket?.accept() ?: break
                    Log.d(REMOTE_LINK_TAG, "Tablet connected to scanner socket: ${client.inetAddress}")
                    setSocket(client, "Tablet data channel connected")
                }
            }.onFailure { e ->
                if (state.isActive) {
                    Log.w(REMOTE_LINK_TAG, "Server socket stopped", e)
                }
            }
        }
    }

    private fun connectToGroupOwner(host: String) {
        if (socket?.isConnected == true) return
        scope.launch {
            emit(state.copy(status = "Opening tablet data channel..."))
            val result = runCatching {
                val client = Socket()
                client.connect(InetSocketAddress(host, REMOTE_TAG_PORT), 5000)
                setSocket(client, "Tablet data channel connected")
            }
            result.onFailure { e ->
                Log.w(REMOTE_LINK_TAG, "Could not connect to tablet data channel", e)
                emit(state.copy(isConnected = false, status = "Connected, waiting for tablet app channel"))
            }
        }
    }

    private fun setSocket(newSocket: Socket, message: String) {
        synchronized(writerLock) {
            clearSocket()
            socket = newSocket
            writer = BufferedWriter(OutputStreamWriter(newSocket.getOutputStream()))
        }
        emit(state.copy(isConnected = true, status = message))
    }

    private fun closeSockets() {
        synchronized(writerLock) {
            clearSocket()
            runCatching { serverSocket?.close() }
            serverSocket = null
        }
    }

    private fun clearSocket() {
        runCatching { writer?.close() }
        runCatching { socket?.close() }
        writer = null
        socket = null
    }

    private fun emit(newState: RemoteScannerLinkState) {
        state = newState
        mainHandler.post { stateCallback?.invoke(newState) }
    }

    fun release() {
        stop()
        scope.cancel()
    }
}
