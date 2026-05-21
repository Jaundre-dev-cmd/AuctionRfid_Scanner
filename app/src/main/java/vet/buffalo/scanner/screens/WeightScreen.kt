package vet.buffalo.scanner.screens

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

@SuppressLint("MissingPermission")
@Composable
fun WeightScreen(
    scaleConnected: Boolean,
    scaleWeight: String,
    scaleStatusText: String,
    scaleIsStable: Boolean,
    scaleIsZero: Boolean,
    scaleIsNet: Boolean,
    scaleIsOverflow: Boolean,
    scaleError: String?,
    onConnect: (BluetoothDevice) -> Unit,
    onDisconnect: () -> Unit,
) {
    val context = LocalContext.current
    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val btAdapter = btManager.adapter
    val bleScanner = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        btAdapter?.bluetoothLeScanner
    } else {
        null
    }

    val isLegacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.M

    Log.d("WeightScreen", "=== WeightScreen INIT ===")
    Log.d("WeightScreen", "[1] BT adapter: ${if (btAdapter == null) "NULL ❌" else "OK ✓"}")
    Log.d("WeightScreen", "[1] BT enabled: ${btAdapter?.isEnabled}")
    Log.d("WeightScreen", "[1] Android API: ${Build.VERSION.SDK_INT} legacy=$isLegacy")

    val hasBle = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    Log.d("WeightScreen", "[2] BLE hardware supported: $hasBle")
    Log.d("WeightScreen", "[2] BluetoothLeScanner: ${if (bleScanner == null) "NULL ❌" else "OK ✓"}")

    val discovered = remember { mutableStateListOf<BluetoothDevice>() }
    val seenAddresses = remember { java.util.Collections.synchronizedSet(HashSet<String>()) }

    var isScanning by remember { mutableStateOf(false) }
    var scanStopped by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT
                )
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }

            else -> {
                emptyArray()
            }
        }
    }

    fun hasPermissions(): Boolean {
        val result = requiredPermissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

        Log.d(
            "WeightScreen",
            "[3] Permissions check: ${if (result) "ALL GRANTED ✓" else "SOME DENIED ❌"}"
        )

        requiredPermissions.forEach { permission ->
            val granted = ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED

            Log.d(
                "WeightScreen",
                "[3] $permission → ${if (granted) "granted ✓" else "DENIED ❌"}"
            )
        }

        return result
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            scanError = null
        } else {
            scanError = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                "Bluetooth permissions denied. Go to Settings → Apps → Scanner → Permissions and grant Nearby Devices."
            } else {
                "Location permission denied. It is required for BLE scanning on this Android version."
            }
        }
    }

    fun addDevice(device: BluetoothDevice) {
        val name = try {
            device.name
        } catch (_: Exception) {
            null
        }

        mainHandler.post {
            val isNew = seenAddresses.add(device.address)

            if (isNew) {
                discovered.add(device)
                Log.d(
                    "WeightScreen",
                    "[6] NEW device → name='$name' addr=${device.address} total=${discovered.size}"
                )
            } else {
                Log.v(
                    "WeightScreen",
                    "[7] duplicate skipped → ${device.address} name='$name'"
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        try {
            btAdapter?.bondedDevices?.forEach { device ->
                if (seenAddresses.add(device.address)) {
                    discovered.add(device)
                }
            }
        } catch (_: Exception) {
        }
    }

    val modernCallback = remember {
        object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val raw = result.device

                val rawName = try {
                    raw.name
                } catch (_: Exception) {
                    null
                }

                Log.v(
                    "WeightScreen",
                    "[6-raw] OS reported → name='${rawName ?: result.scanRecord?.deviceName}' addr=${raw.address} rssi=${result.rssi}"
                )

                addDevice(raw)
            }

            override fun onScanFailed(errorCode: Int) {
                val reason = when (errorCode) {
                    ScanCallback.SCAN_FAILED_ALREADY_STARTED -> "ALREADY_STARTED"
                    ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED -> "APP_REGISTRATION_FAILED"
                    ScanCallback.SCAN_FAILED_INTERNAL_ERROR -> "INTERNAL_ERROR"
                    ScanCallback.SCAN_FAILED_FEATURE_UNSUPPORTED -> "FEATURE_UNSUPPORTED"
                    else -> "UNKNOWN($errorCode)"
                }

                Log.e("WeightScreen", "[9] ❌ onScanFailed: $reason")

                mainHandler.post {
                    isScanning = false
                    scanStopped = true
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    val legacyCallback = remember {
        BluetoothAdapter.LeScanCallback { device, rssi, _ ->
            val rawName = try {
                device?.name
            } catch (_: Exception) {
                null
            }

            Log.v(
                "WeightScreen",
                "[6-raw] Legacy OS reported → name='$rawName' addr=${device?.address} rssi=$rssi"
            )

            device?.let { addDevice(it) }
        }
    }

    fun stopScan() {
        Log.d(
            "WeightScreen",
            "[10] stopScan() called — total unique devices found: ${discovered.size}"
        )

        if (isLegacy) {
            @Suppress("DEPRECATION")
            try {
                btAdapter?.stopLeScan(legacyCallback)
            } catch (_: Exception) {
            }
        } else {
            try {
                bleScanner?.stopScan(modernCallback)
            } catch (_: Exception) {
            }
        }

        isScanning = false
    }

    fun startScan() {
        scanError = null

        Log.d("WeightScreen", "=== startScan() ===")
        Log.d(
            "WeightScreen",
            "[1] BT adapter at scan: ${if (btAdapter == null) "NULL ❌" else "OK ✓"} enabled=${btAdapter?.isEnabled}"
        )

        if (btAdapter == null || !btAdapter.isEnabled) {
            Log.e("WeightScreen", "[1] ❌ Bluetooth is off — aborting scan")
            scanError = "Bluetooth is off. Please turn it on and try again."
            return
        }

        if (!hasPermissions()) {
            Log.e("WeightScreen", "[3] ❌ Permissions not granted — launching dialog")

            if (requiredPermissions.isNotEmpty()) {
                permissionLauncher.launch(requiredPermissions)
            }

            return
        }

        Log.d(
            "WeightScreen",
            "[4] bleScanner: ${if (bleScanner == null) "NULL ❌ legacy path will be used" else "OK ✓"} isLegacy=$isLegacy"
        )

        stopScan()

        val bonded = try {
            btAdapter.bondedDevices?.map { it.address }?.toSet() ?: emptySet()
        } catch (_: Exception) {
            emptySet<String>()
        }

        Log.d("WeightScreen", "[8] Bonded devices pre-loaded: ${bonded.size}")

        discovered.removeAll { it.address !in bonded }

        seenAddresses.clear()
        seenAddresses.addAll(bonded)

        scanStopped = false
        isScanning = true

        if (isLegacy) {
            @Suppress("DEPRECATION")
            val started = btAdapter.startLeScan(legacyCallback)

            Log.d(
                "WeightScreen",
                "[5] Legacy startLeScan() returned: $started ${if (started == true) "✓" else "❌"}"
            )
        } else {
            val settingsBuilder = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setReportDelay(0)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settingsBuilder.setLegacy(false)
            }

            Log.d(
                "WeightScreen",
                "[5] Modern startScan() scanMode=LOW_LATENCY matchMode=AGGRESSIVE"
            )

            bleScanner?.startScan(
                null,
                settingsBuilder.build(),
                modernCallback
            )
        }

        Log.d(
            "WeightScreen",
            "[8] Device list size after scan start: ${discovered.size}"
        )
    }

    LaunchedEffect(isScanning) {
        if (isScanning && isLegacy) {
            while (isScanning) {
                kotlinx.coroutines.delay(10_000)

                if (isScanning && isLegacy) {
                    try {
                        @Suppress("DEPRECATION")
                        btAdapter?.stopLeScan(legacyCallback)

                        kotlinx.coroutines.delay(300)

                        @Suppress("DEPRECATION")
                        btAdapter?.startLeScan(legacyCallback)
                    } catch (_: Exception) {
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (requiredPermissions.isNotEmpty() && !hasPermissions()) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    LaunchedEffect(scaleConnected) {
        if (!scaleConnected) {
            startScan()

            kotlinx.coroutines.delay(90_000)

            if (isScanning) {
                stopScan()
                scanStopped = true
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopScan()
        }
    }

    LaunchedEffect(scaleConnected) {
        if (scaleConnected) {
            stopScan()
        }
    }

    val pulseAlpha by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFEEEEEE))
    ) {
        if (scaleConnected) {
            Surface(
                color = Primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(Color(0xFF69F0AE), CircleShape)
                        )

                        Text(
                            text = "Scale Connected",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }

                    AnimatedContent(
                        targetState = scaleWeight,
                        label = "weight"
                    ) { weight ->
                        Text(
                            text = weight,
                            fontSize = 52.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (scaleIsStable) {
                            ScalePill(
                                label = "Stable",
                                bgColor = Color(0xFFB9F6CA),
                                textColor = Color(0xFF1B5E20)
                            )
                        }

                        if (scaleIsZero) {
                            ScalePill(
                                label = "Zero",
                                bgColor = Color(0xFFBBDEFB),
                                textColor = Color(0xFF0D47A1)
                            )
                        }

                        if (scaleIsNet) {
                            ScalePill(
                                label = "Net",
                                bgColor = Color(0xFFE1BEE7),
                                textColor = Color(0xFF4A148C)
                            )
                        }

                        if (scaleIsOverflow) {
                            ScalePill(
                                label = "Overflow",
                                bgColor = Color(0xFFFFCDD2),
                                textColor = Color(0xFFB71C1C)
                            )
                        }

                        if (!scaleIsStable && !scaleIsZero && !scaleIsNet && !scaleIsOverflow) {
                            Text(
                                text = "Reading…",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }

                    if (scaleError != null) {
                        Text(
                            text = scaleError,
                            fontSize = 11.sp,
                            color = Color(0xFFFFCDD2)
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    OutlinedButton(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.6f)
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )

                        Spacer(Modifier.width(6.dp))

                        Text(
                            text = "Disconnect Scale",
                            fontSize = 13.sp
                        )
                    }
                }
            }
        } else {
            Surface(
                color = Color(0xFF37474F),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MonitorWeight,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(32.dp)
                    )

                    Column {
                        Text(
                            text = "Link Scale",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        Text(
                            text = if (scaleStatusText != "Disconnected") {
                                scaleStatusText
                            } else {
                                "Tap a device below to connect"
                            },
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }

        if (scanError != null) {
            Surface(
                color = Color(0xFFFFEBEE),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFB71C1C),
                            modifier = Modifier.size(20.dp)
                        )

                        Text(
                            text = scanError ?: "",
                            fontSize = 13.sp,
                            color = Color(0xFFB71C1C),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (requiredPermissions.isNotEmpty() && !hasPermissions()) {
                            TextButton(
                                onClick = {
                                    permissionLauncher.launch(requiredPermissions)
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )

                                Spacer(Modifier.width(4.dp))

                                Text(
                                    text = "Grant Permission",
                                    color = Color(0xFFB71C1C),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        TextButton(
                            onClick = {
                                startScan()
                            }
                        ) {
                            Text(
                                text = "Retry",
                                color = Color(0xFFB71C1C),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFFFCDD2))
        }

        if (!scaleConnected && scanError == null && !isScanning && scanStopped) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        startScan()
                    },
                    contentPadding = PaddingValues(
                        horizontal = 10.dp,
                        vertical = 4.dp
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.BluetoothSearching,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(15.dp)
                    )

                    Spacer(Modifier.width(5.dp))

                    Text(
                        text = "Scan Again",
                        fontSize = 12.sp,
                        color = Primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!scaleConnected) {
            if (discovered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.BluetoothSearching,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier
                                .size(48.dp)
                                .alpha(pulseAlpha)
                        )

                        Text(
                            text = "Looking for nearby devices…",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextSecondary
                        )

                        Text(
                            text = "Make sure your scale is powered on\nand Bluetooth is enabled.",
                            fontSize = 13.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = 12.dp,
                        vertical = 8.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        items = discovered,
                        key = { it.address }
                    ) { device ->
                        DeviceRow(
                            device = device,
                            onClick = {
                                onConnect(device)
                            }
                        )
                    }
                }
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
private fun DeviceRow(
    device: BluetoothDevice,
    onClick: () -> Unit
) {
    val name = try {
        device.name
    } catch (_: Exception) {
        null
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        elevation = CardDefaults.cardElevation(
            defaultElevation = 1.dp
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(0xFFF5F5F5), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Bluetooth,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = name ?: "Unknown device",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                Text(
                    text = device.address,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }

            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Primary.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ScalePill(
    label: String,
    bgColor: Color,
    textColor: Color
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}