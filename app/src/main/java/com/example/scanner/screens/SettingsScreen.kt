package vet.buffalo.scanner.screens

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.WifiTethering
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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import vet.buffalo.scanner.BuildConfig
import vet.buffalo.scanner.DeviceFingerprint
import vet.buffalo.scanner.api.RegisterDeviceRequest
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.connection.ScannerSignalState
import vet.buffalo.scanner.ui.theme.*
import vet.buffalo.scanner.update.UpdateResult

@Composable
fun SettingsScreen(
    currentTone: Int,
    onToneSelected: (Int) -> Unit,
    updateInfo: UpdateResult.UpdateAvailable? = null,
    scannerSignalState: ScannerSignalState = ScannerSignalState(),
    onStartScannerSignal: () -> Unit = {},
    onStopScannerSignal: () -> Unit = {}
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
    var showRegisterPage by remember { mutableStateOf(false) }
    var showFullIdDialog by remember { mutableStateOf(false) }
    val scannerSignalPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val nearbyOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            grants[Manifest.permission.NEARBY_WIFI_DEVICES] == true
        } else true
        val locationOk = grants[Manifest.permission.ACCESS_FINE_LOCATION] != false
        if (nearbyOk && locationOk) {
            onStartScannerSignal()
        }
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

        // ── Scanner connection card (scanner-side only) ────────────────────────
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        Icons.Default.WifiTethering,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Scanner Connection",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            scannerSignalState.status,
                            fontSize = 13.sp,
                            color = if (scannerSignalState.isAdvertising) Color(0xFF2E7D32) else TextSecondary
                        )
                    }
                }

                Button(
                    onClick = {
                        if (scannerSignalState.isAdvertising) {
                            onStopScannerSignal()
                        } else {
                            val permissions = buildList {
                                add(Manifest.permission.ACCESS_FINE_LOCATION)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.NEARBY_WIFI_DEVICES)
                                }
                            }
                            val missing = permissions.filter {
                                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missing.isEmpty()) {
                                onStartScannerSignal()
                            } else {
                                scannerSignalPermissionLauncher.launch(missing.toTypedArray())
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (scannerSignalState.isAdvertising) Color(0xFFC62828) else Primary
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(
                        if (scannerSignalState.isAdvertising) "Stop Scanner Signal" else "Send Scanner Signal",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // ── Admin card ────────────────────────────────────────────────────────
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = RoundedCornerShape(12.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
            onClick = { showRegisterPage = true }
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
