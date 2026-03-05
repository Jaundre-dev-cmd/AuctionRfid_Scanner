package vet.buffalo.scanner.screens

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.Surface
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

@SuppressLint("MissingPermission")
@Composable
fun WeightInScreen() {
    val context = LocalContext.current
    val bluetoothAdapter: BluetoothAdapter? = remember { BluetoothAdapter.getDefaultAdapter() }

    val permissions = buildList {
        add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(Manifest.permission.BLUETOOTH_SCAN)
    }.toTypedArray()

    val hasBtPermission = permissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    val btEnabled = bluetoothAdapter?.isEnabled == true

    var discoveredDevices by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (!results.values.all { it }) scanError = "Bluetooth permission denied. Tap \"Open app settings\" to grant."
    }

    val receiver = remember {
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        if (device != null) {
                            val name = device.name ?: "(unknown)"
                            val address = device.address
                            discoveredDevices = discoveredDevices + (name to address)
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        isScanning = false
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        discoveredDevices = emptyList()
                        isScanning = true
                        scanError = null
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: Exception) { }
            bluetoothAdapter?.takeIf { it.isDiscovering }?.cancelDiscovery()
        }
    }

    fun startScan() {
        scanError = null
        if (bluetoothAdapter == null) {
            scanError = "No Bluetooth adapter on this device"
            return
        }
        if (!bluetoothAdapter.isEnabled) {
            scanError = "Bluetooth is off. Open Bluetooth settings and turn it on."
            return
        }
        if (!hasBtPermission) {
            permissionLauncher.launch(permissions)
            return
        }
        bluetoothAdapter.cancelDiscovery()
        discoveredDevices = emptyList()
        isScanning = true
        val started = bluetoothAdapter.startDiscovery()
        if (!started) scanError = "Could not start discovery. Try again."
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Surface)
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        Text(
            "Weight In",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "Connect a scale (e.g. Gallagher TW-1) via Bluetooth. Check settings below first.",
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Start
        )
        Spacer(modifier = Modifier.height(16.dp))

        // ---------- SETTINGS / STATUS CARD ----------
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null, tint = Primary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Settings & status",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                Text("Bluetooth adapter:", fontSize = 12.sp, color = TextSecondary)
                Text(
                    if (bluetoothAdapter == null) "Not available" else "Available",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (bluetoothAdapter != null) TextPrimary else MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(8.dp))

                Text("Bluetooth:", fontSize = 12.sp, color = TextSecondary)
                Text(
                    if (btEnabled) "On" else "Off",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (btEnabled) TextPrimary else MaterialTheme.colorScheme.error
                )
                if (!btEnabled) {
                    TextButton(
                        onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                    ) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Bluetooth settings")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                Text("Bluetooth permission:", fontSize = 12.sp, color = TextSecondary)
                Text(
                    if (hasBtPermission) "Granted" else "Not granted",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (hasBtPermission) TextPrimary else MaterialTheme.colorScheme.error
                )
                if (!hasBtPermission) {
                    TextButton(onClick = { permissionLauncher.launch(permissions) }) {
                        Text("Grant permission")
                    }
                    TextButton(
                        onClick = {
                            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                            i.data = android.net.Uri.parse("package:${context.packageName}")
                            context.startActivity(i)
                        }
                    ) {
                        Text("Open app settings")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ---------- SCAN CARD ----------
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "Find scale (Gallagher TW-1)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "1. Turn on the scale and put it in pairing mode. 2. Ensure Bluetooth is On above. 3. Tap Scan.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { startScan() },
                    enabled = !isScanning && bluetoothAdapter != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    } else {
                        Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(if (isScanning) "Scanning…" else "Scan for Bluetooth devices")
                }
                scanError?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "Nearby devices (name • address):",
            fontSize = 12.sp,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            val list = discoveredDevices.distinctBy { it.second }
            if (list.isEmpty() && !isScanning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No devices yet. Fix any issues in Settings above, then tap Scan.",
                        fontSize = 13.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    list.forEach { (name, address) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary
                                )
                                Text(
                                    address,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}
