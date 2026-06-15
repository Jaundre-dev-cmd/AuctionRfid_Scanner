package vet.buffalo.scanner.screens

import android.content.Context
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import vet.buffalo.scanner.BuildConfig
import vet.buffalo.scanner.DeviceFingerprint
import vet.buffalo.scanner.api.RegisterDeviceRequest
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.connection.BleTagPeripheralController
import vet.buffalo.scanner.ui.theme.*
import vet.buffalo.scanner.update.UpdateResult

@Composable
fun SettingsScreen(
    currentTone: Int,
    onToneSelected: (Int) -> Unit,
    onBack: () -> Unit = {},
    updateInfo: UpdateResult.UpdateAvailable? = null,
    blePeripheral: BleTagPeripheralController? = null,
    onOpenBleScreen: () -> Unit = {},
    scaleConnected: Boolean = false,
    scaleWeight: String = "-- kg",
    onOpenScaleScreen: () -> Unit = {},
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val fingerprintHash = remember {
        runCatching { DeviceFingerprint.get(context).second }.getOrDefault("unavailable")
    }
    val fingerprintB64 = remember {
        runCatching { DeviceFingerprint.get(context).first }.getOrDefault("")
    }
    val deviceModel    = remember { "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}" }
    val androidVersion = remember { "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" }
    val appVersion     = remember { "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})" }

    var expanded         by remember { mutableStateOf(false) }
    var showPinDialog    by remember { mutableStateOf(false) }
    var showRegisterPage by remember { mutableStateOf(false) }
    var showFullIdDialog by remember { mutableStateOf(false) }

    if (showPinDialog) {
        AdminPinDialog(
            onSuccess = { showPinDialog = false; showRegisterPage = true },
            onDismiss = { showPinDialog = false }
        )
    }

    // ── Device registration page overlay ─────────────────────────────────────
    if (showRegisterPage) {
        DeviceRegistrationPage(
            deviceModel     = deviceModel,
            androidVersion  = androidVersion,
            appVersion      = appVersion,
            fingerprintHash = fingerprintHash,
            fingerprintB64  = fingerprintB64,
            onClose         = { showRegisterPage = false }
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE9E9E9))
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Device info card (collapsible) ────────────────────────────────────
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0))
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Device",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            if (updateInfo != null) "Update available · v${updateInfo.versionName}"
                            else "App v${BuildConfig.VERSION_NAME} · Up to date",
                            fontSize = 13.sp,
                            color = if (updateInfo != null) Color(0xFFE65100) else TextSecondary
                        )
                    }
                    Icon(
                        Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = Color(0xFF9E9E9E),
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    Column {
                        HorizontalDivider(color = Color(0xFFEEEEEE))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DeviceInfoRow("Device",      deviceModel)
                            DeviceInfoRow("Android",     androidVersion)
                            DeviceInfoRow("App Version", appVersion)
                            DeviceInfoRow(
                                label = "ID (sent to server)",
                                value = if (fingerprintB64.length > 20) fingerprintB64.take(20) + "…" else fingerprintB64,
                                onClick = { showFullIdDialog = true }
                            )
                            DeviceInfoRow(
                                "Hash",
                                if (fingerprintHash.length > 16) fingerprintHash.take(16) + "…"
                                else fingerprintHash
                            )

                            if (showFullIdDialog) {
                                AlertDialog(
                                    onDismissRequest = { showFullIdDialog = false },
                                    title = { Text("Device ID", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
                                    text = {
                                        Text(
                                            text = fingerprintB64,
                                            fontSize = 13.sp,
                                            color = TextPrimary,
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { showFullIdDialog = false }) {
                                            Text("Close")
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            if (updateInfo != null) {
                                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFFFF3E0)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Default.SystemUpdate, null, tint = Color(0xFFE65100), modifier = Modifier.size(20.dp))
                                        Column {
                                            Text("Update Available", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE65100))
                                            Text("Version ${updateInfo.versionName} is ready to install", fontSize = 12.sp, color = Color(0xFFBF360C))
                                        }
                                    }
                                }
                            } else {
                                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFE8F5E9)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF2E7D32), modifier = Modifier.size(20.dp))
                                        Text("App is up to date", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF2E7D32))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── BLE Scanner card ──────────────────────────────────────────────────
        if (blePeripheral != null) {
            BleScannerCard(blePeripheral, onOpenBleScreen)
        }

        // ── Link Scale card ───────────────────────────────────────────────────
        LinkScaleNavCard(
            isConnected = scaleConnected,
            weight      = scaleWeight,
            onClick     = onOpenScaleScreen
        )

        // ── Admin card ────────────────────────────────────────────────────────
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
            onClick = { showPinDialog = true }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    Icons.Default.AdminPanelSettings,
                    contentDescription = null,
                    tint = Color(0xFF757575),
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        "Admin",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        "Device registration & management",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

// ── Admin PIN dialog ──────────────────────────────────────────────────────────

private const val ADMIN_PIN = "9518"

@Composable
private fun AdminPinDialog(onSuccess: () -> Unit, onDismiss: () -> Unit) {
    var entered  by remember { mutableStateOf("") }
    var hasError by remember { mutableStateOf(false) }

    // Auto-validate when 4 digits entered
    LaunchedEffect(entered) {
        if (entered.length == 4) {
            if (entered == ADMIN_PIN) {
                onSuccess()
            } else {
                hasError = true
                kotlinx.coroutines.delay(600)
                entered  = ""
                hasError = false
            }
        }
    }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Lock icon
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(Primary.copy(alpha = 0.10f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Admin Access", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("Enter PIN to continue", fontSize = 13.sp, color = TextSecondary)
                }

                // 4-dot PIN display
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(4) { index ->
                        val filled = index < entered.length
                        val color  = when {
                            hasError -> Color(0xFFC62828)
                            filled   -> Primary
                            else     -> Color(0xFFDDDDDD)
                        }
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .background(color, CircleShape)
                        )
                    }
                }

                if (hasError) {
                    Text("Incorrect PIN", fontSize = 13.sp, color = Color(0xFFC62828), fontWeight = FontWeight.Medium)
                } else {
                    Spacer(Modifier.height(2.dp))
                }

                // Numpad
                val keys = listOf("1","2","3","4","5","6","7","8","9","","0","⌫")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    keys.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { key ->
                                when (key) {
                                    "" -> Spacer(Modifier.size(56.dp, 40.dp))
                                    "⌫" -> Box(
                                        modifier = Modifier
                                            .size(56.dp, 40.dp)
                                            .background(Color(0xFFF5F5F5), RoundedCornerShape(8.dp))
                                            .clickable { if (entered.isNotEmpty()) entered = entered.dropLast(1); hasError = false },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Backspace, contentDescription = "Delete", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    else -> Box(
                                        modifier = Modifier
                                            .size(56.dp, 40.dp)
                                            .border(1.dp, Color(0xFFE8E8E8), RoundedCornerShape(8.dp))
                                            .background(Color.White, RoundedCornerShape(8.dp))
                                            .clickable { if (entered.length < 4) { entered += key; hasError = false } },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(key, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary, fontSize = 14.sp)
                }
            }
        }
    }
}

// ── Device registration page ──────────────────────────────────────────────────

@Composable
private fun DeviceRegistrationPage(
    deviceModel: String,
    androidVersion: String,
    appVersion: String,
    fingerprintHash: String,
    fingerprintB64: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope   = rememberCoroutineScope()

    var registering by remember { mutableStateOf(false) }
    var resultMsg   by remember { mutableStateOf<String?>(null) }
    var isSuccess   by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ── Top bar ───────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF424242))
                }
                Text(
                    "Device Registration",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = Color(0xFFEEEEEE))

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Device info surface
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFF5F5F5),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Device Info", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Primary)
                        DeviceInfoRow("Device",      deviceModel)
                        DeviceInfoRow("Android",     androidVersion)
                        DeviceInfoRow("App Version", appVersion)
                        DeviceInfoRow(
                            "ID (sent to server)",
                            if (fingerprintB64.length > 20) fingerprintB64.take(20) + "…"
                            else fingerprintB64
                        )
                        DeviceInfoRow(
                            "Hash",
                            if (fingerprintHash.length > 20) fingerprintHash.take(20) + "…"
                            else fingerprintHash
                        )
                    }
                }

                Text(
                    "Use this button to re-register this device with the server. " +
                    "This sends the device fingerprint and model to the API and records it as a known scanner device.",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    lineHeight = 20.sp
                )

                // Result banner
                AnimatedVisibility(visible = resultMsg != null, enter = fadeIn(), exit = fadeOut()) {
                    resultMsg?.let { msg ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSuccess) Color(0xFFE8F5E9) else Color(0xFFFFEBEE),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = if (isSuccess) Color(0xFF2E7D32) else Color(0xFFC62828),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    msg,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isSuccess) Color(0xFF2E7D32) else Color(0xFFC62828)
                                )
                            }
                        }
                    }
                }

                // Register button
                Button(
                    onClick = {
                        scope.launch {
                            registering = true
                            resultMsg   = null
                            try {
                                context.getSharedPreferences("scanner_device_reg", Context.MODE_PRIVATE)
                                    .edit().putBoolean("device_created", false).apply()

                                val tag = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                                val response = authApi.createDevice(
                                    RegisterDeviceRequest(
                                        fingerprint = fingerprintB64,
                                        tag         = tag
                                    )
                                )
                                if (response.isSuccessful) {
                                    context.getSharedPreferences("scanner_device_reg", Context.MODE_PRIVATE)
                                        .edit().putBoolean("device_created", true).apply()
                                    isSuccess = true
                                    resultMsg = "Device registered successfully (HTTP ${response.code()})"
                                } else {
                                    isSuccess = false
                                    resultMsg = "Registration failed — HTTP ${response.code()}"
                                }
                            } catch (e: Exception) {
                                isSuccess = false
                                resultMsg = "Error: ${e.message ?: "Unknown error"}"
                            }
                            registering = false
                        }
                    },
                    enabled = !registering,
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (registering) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Registering…", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    } else {
                        Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Register Device", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ── BLE Scanner card ──────────────────────────────────────────────────────────

@Composable
private fun BleScannerCard(
    blePeripheral: BleTagPeripheralController,
    onOpenBleScreen: () -> Unit
) {
    val advertiserState by blePeripheral.advertiserState.collectAsState()
    val serverState     by blePeripheral.serverState.collectAsState()

    val isActive = advertiserState.isAdvertising || serverState.isActive

    val statusText = when {
        serverState.isConnected -> "Connected — ${serverState.connectedDeviceName ?: "Tablet"}"
        isActive                -> "Looking for tablet…"
        else                    -> "Tap to open BLE scanner"
    }

    val dotColor = when {
        serverState.isConnected -> Color(0xFF4CAF50)
        isActive                -> Color(0xFFFF9800)
        else                    -> Color(0xFFBDBDBD)
    }

    Card(
        onClick = onOpenBleScreen,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = when {
                    serverState.isConnected -> Icons.Default.Bluetooth
                    isActive               -> Icons.Default.BluetoothSearching
                    else                   -> Icons.Default.BluetoothDisabled
                },
                contentDescription = null,
                tint = if (isActive) Primary else Color(0xFF9E9E9E),
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "BLE Scanner",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(dotColor, CircleShape)
                    )
                    Text(statusText, fontSize = 13.sp, color = TextSecondary)
                }
            }
        }
    }
}

// ── Link Scale nav card ───────────────────────────────────────────────────────

@Composable
private fun LinkScaleNavCard(
    isConnected: Boolean,
    weight: String,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                Icons.Default.MonitorWeight,
                contentDescription = null,
                tint = if (isConnected) Primary else Color(0xFF9E9E9E),
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Link Scale",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                if (isConnected) Color(0xFF4CAF50) else Color(0xFFBDBDBD),
                                CircleShape
                            )
                    )
                    Text(
                        text = if (isConnected) "Connected · $weight" else "Tap to link a Bluetooth scale",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}

// ── Shared helpers ────────────────────────────────────────────────────────────

@Composable
private fun DeviceInfoRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = TextSecondary, modifier = Modifier.weight(0.4f))
        Text(
            value,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (onClick != null) Primary else TextPrimary,
            modifier = Modifier.weight(0.6f),
            textAlign = TextAlign.End
        )
    }
}
