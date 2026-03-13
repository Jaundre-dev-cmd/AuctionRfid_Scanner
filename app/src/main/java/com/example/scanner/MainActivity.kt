package vet.buffalo.scanner

import android.Manifest
import vet.buffalo.scanner.BuildConfig
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import java.util.function.Consumer
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.ScanExporter
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.screens.AnimalMovementScreen
import vet.buffalo.scanner.screens.LoginScreen
import vet.buffalo.scanner.screens.ProfileScreen
import vet.buffalo.scanner.screens.MyScansScreen
import vet.buffalo.scanner.screens.ScanScreen
import vet.buffalo.scanner.screens.VaccineSelectionScreen
import vet.buffalo.scanner.screens.WeightInScreen
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.ScannerTheme
import java.util.*

private const val TAG_LOCATION = "ScannerLocation"
private const val PREFS_LOCATION = "scanner_location"
private const val KEY_MANUAL_LAT = "manual_lat"
private const val KEY_MANUAL_LNG = "manual_lng"

private enum class AppSection { HOME, VACCINE_SELECTION, VACCINATION, WEIGHT_IN, MOVEMENT, MY_SCANS }

private fun isScannerReady(status: String): Boolean {
    val normalized = status.trim().lowercase(Locale.getDefault())
    // Only treat scanner as ready when serial port is explicitly opened.
    // This avoids false positives from texts like "Opening serial...".
    return normalized.startsWith("serial open:")
}

private fun isScannerArmedAndReady(status: String, isArmed: Boolean): Boolean {
    return isArmed && isScannerReady(status)
}

data class ScannedTag(
    val id: String,
    val tagId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null
)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val scannedTags = mutableStateListOf<ScannedTag>()
    /** OTA update info — non-null when an update is available. */
    private val updateInfo = mutableStateOf<vet.buffalo.scanner.update.UpdateInfo?>(null)
    /** Saved sessions (files) for the "My Scans" list. */
    private val savedSessionsForDisplay = mutableStateListOf<ScanSession>()
    /** Scans inside the currently opened session (file). */
    private val savedScansForDisplay = mutableStateListOf<ScannedTag>()
    /** Which session is open in My Scans (null = showing session list). */
    private val selectedSessionId = mutableStateOf<String?>(null)
    private lateinit var scanDb: ScanDatabaseHelper
    private val serialStatusState = mutableStateOf("Opening serial…")
    private val continuousScanState = mutableStateOf(false)
    private lateinit var rfidSerial: RfidSerial

    /** Live location from built-in GPS (LocationManager); used when scanning. */
    val latestLocation = mutableStateOf<Location?>(null)
    /** Manual fallback when GPS never delivers a fix. Pair(lat, lng). Persisted. */
    val manualLocation = mutableStateOf<Pair<Double, Double>?>(null)
    private var backgroundLocationListener: LocationListener? = null
    private var locationManager: LocationManager? = null
    private var locationPollRunnable: Runnable? = null
    private val locationPollIntervalMs = 2000L
    private var locationPollCount = 0
    /** Remember active section so location can restart after resume when needed. */
    private var currentSectionForLocation: AppSection = AppSection.HOME

    /** True when device has network connectivity (WiFi or mobile data). */
    val isNetworkConnected = mutableStateOf(false)
    private var connectivityReceiver: BroadcastReceiver? = null
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

    /** Vendor scanner broadcast receiver – registered in onCreate so scans work as soon as app opens. */
    private var scanBroadcastReceiver: BroadcastReceiver? = null
    private var usbBroadcastReceiver: BroadcastReceiver? = null

    private val scannerTriggerKeyCodes = setOf(
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_F4,
        KeyEvent.KEYCODE_F5,
        KeyEvent.KEYCODE_VOLUME_DOWN
    )
    private val continuousScanIntervalMs = 900L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var continuousRunnable: Runnable? = null
    private var hasTriggeredAutoUpdate = false
    private val manualUpdateStatus = mutableStateOf<String?>(null)
    private val manualUpdateInProgress = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Full-screen: layout and draw in whole screen including where system nav bar was
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        reApplySystemBarVisibility()

        // Force layout to use full height after system bars are hidden (so nav bar can sit at bottom)
        window.decorView.post {
            window.decorView.requestLayout()
        }

        loadManualLocationFromPrefs()
        updateNetworkState()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            connectivityCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    mainHandler.post { updateNetworkState() }
                }
                override fun onLost(network: Network) {
                    mainHandler.post { updateNetworkState() }
                }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    mainHandler.post { updateNetworkState() }
                }
            }
            cm.registerDefaultNetworkCallback(connectivityCallback!!)
        } else {
            connectivityReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    updateNetworkState()
                }
            }
            val filter = IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(connectivityReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(connectivityReceiver, filter)
            }
        }
        scanDb = ScanDatabaseHelper(this)

        // Load stored token into TokenHolder BEFORE the OTA check so the request is authenticated
        SessionManager(this)

        // Check for OTA update in background on startup
        val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        kotlinx.coroutines.MainScope().launch {
            val info = vet.buffalo.scanner.update.OtaUpdateManager.checkForUpdate(currentVersion)
            if (info?.isUpdateAvailable == true) {
                updateInfo.value = info
                Log.d(TAG_LOCATION, "Update available: ${info.latestVersion}")
                // Only auto-download if we haven't already tried this version.
                // This prevents an infinite install loop when the APK on the server
                // has the wrong versionCode and Android keeps "installing" the same version.
                val prefs = getSharedPreferences("ota_prefs", Context.MODE_PRIVATE)
                val lastAttempted = prefs.getString("last_attempted_version", "")
                if (!hasTriggeredAutoUpdate && lastAttempted != info.latestVersion) {
                    hasTriggeredAutoUpdate = true
                    prefs.edit().putString("last_attempted_version", info.latestVersion).apply()
                    vet.buffalo.scanner.update.OtaUpdateManager.downloadAndInstall(this@MainActivity, info)
                }
            } else {
                // Successfully on latest version — clear the attempted flag
                val prefs = getSharedPreferences("ota_prefs", Context.MODE_PRIVATE)
                prefs.edit().remove("last_attempted_version").apply()
            }
        }

        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        rfidSerial.open()

        // Register for vendor scanner broadcasts immediately so scanning works from this app.
        scanBroadcastReceiver = ScannerHelper.createScanReceiver { tag -> addTag(tag) }
        val scanFilter = ScannerHelper.createScannerIntentFilter()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(scanBroadcastReceiver, scanFilter, Context.RECEIVER_EXPORTED)
        } else if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(scanBroadcastReceiver, scanFilter, ContextCompat.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(scanBroadcastReceiver, scanFilter)
        }
        Log.d("EarTagScanner", "Scanner broadcast receiver registered")

        registerUsbDetection()

        setContent {
            ScannerTheme {
                val context = LocalContext.current
                val sessionManager = remember(context) { SessionManager(context.applicationContext) }
                var selectedSection by remember { mutableStateOf(AppSection.HOME) }
                var selectedVaccine by remember { mutableStateOf("") }
                var selectedMedicineId by remember { mutableStateOf<Long?>(null) }
                var activeFunctions by remember { mutableStateOf(setOf<AppSection>()) }
                var showLoginScreen by remember { mutableStateOf(false) }
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: ACCESS_FINE_LOCATION granted=$granted")
                }
                LaunchedEffect(selectedSection) {
                    if (selectedSection == AppSection.VACCINATION) {
                        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        Log.d(TAG_LOCATION, "Vaccination screen visible: ACCESS_FINE_LOCATION=$hasLoc")
                        if (!hasLoc) {
                            Log.d(TAG_LOCATION, "Requesting ACCESS_FINE_LOCATION...")
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    // Column instead of Scaffold so bottom nav is last and sits at true bottom.
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = Color.White,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 52.dp, max = 56.dp)
                                            .padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (selectedSection != AppSection.HOME) {
                                                IconButton(
                                                    onClick = {
                                                        selectedSection = when (selectedSection) {
                                                            AppSection.VACCINATION -> AppSection.VACCINE_SELECTION
                                                            else -> AppSection.HOME
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .offset(x = (-8).dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.ArrowBack,
                                                        contentDescription = "Back",
                                                        tint = Primary
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text(
                                                when (selectedSection) {
                                                    AppSection.HOME -> ""
                                                    AppSection.VACCINE_SELECTION -> "Vaccine"
                                                    AppSection.VACCINATION -> ""
                                                    AppSection.WEIGHT_IN -> "Weight In"
                                                    AppSection.MOVEMENT -> "Animal Movement"
                                                    AppSection.MY_SCANS -> "My Scans"
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 18.sp,
                                                color = Primary
                                            )
                                        }
                                        Text(
                                            text = if (selectedSection == AppSection.VACCINATION) "Scanning now" else "",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isScannerArmedAndReady(
                                                status = serialStatusState.value,
                                                isArmed = continuousScanState.value
                                            )) Color(0xFF2E7D32) else Color(0xFFC62828),
                                            modifier = Modifier.weight(1f),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(1.dp),
                                                horizontalAlignment = Alignment.Start
                                            ) {
                                                TopBarStatusPill(
                                                    label = "GPS",
                                                    isActive = latestLocation.value != null || manualLocation.value != null
                                                )
                                                TopBarStatusPill(
                                                    label = "SIG",
                                                    isActive = isNetworkConnected.value
                                                )
                                            }
                                            IconButton(
                                                onClick = { showLoginScreen = true },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Person,
                                                    contentDescription = "Profile",
                                                    tint = Color(0xFF424242),
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                            }
                            HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
                            // OTA Update banner
                            val currentUpdateInfo = updateInfo.value
                            if (currentUpdateInfo != null) {
                                androidx.compose.foundation.layout.Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF1565C0))
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Update available: v${currentUpdateInfo.latestVersion}",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            vet.buffalo.scanner.update.OtaUpdateManager.downloadAndInstall(
                                                context,
                                                currentUpdateInfo
                                            )
                                        }
                                    ) {
                                        Text(
                                            text = "Update Now",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                        LaunchedEffect(selectedSection) {
                            val activity = context as? MainActivity
                            activity?.currentSectionForLocation = selectedSection
                            if (selectedSection == AppSection.VACCINATION) {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                    activity?.startLocationUpdates()
                                }
                                activity?.startContinuousScan()
                            } else if (selectedSection != AppSection.VACCINE_SELECTION) {
                                activity?.stopLocationUpdates()
                                activity?.stopContinuousScan()
                            }
                            if (selectedSection == AppSection.MY_SCANS) {
                                activity?.refreshSavedSessions()
                                activity?.clearSelectedSession()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (selectedSection) {
                                AppSection.HOME -> HomeMenuScreen(
                                    onStart = { functions ->
                                        activeFunctions = functions
                                        if (AppSection.VACCINATION in functions) {
                                            selectedSection = AppSection.VACCINE_SELECTION
                                        } else {
                                            selectedSection = AppSection.VACCINATION
                                        }
                                    },
                                    onOpenMyScans = { selectedSection = AppSection.MY_SCANS },
                                    onUpdateScanner = { triggerManualUpdateCheck() },
                                    updateStatus = manualUpdateStatus.value,
                                    isUpdating = manualUpdateInProgress.value
                                )
                                AppSection.VACCINE_SELECTION -> VaccineSelectionScreen(
                                    onNext = { medicine ->
                                        selectedVaccine = medicine.name
                                        selectedMedicineId = medicine.id
                                        selectedSection = AppSection.VACCINATION
                                    }
                                )
                                AppSection.VACCINATION -> ScanScreen(
                                    selectedVaccine = selectedVaccine,
                                    activeModes = activeFunctions
                                        .filter { it != AppSection.VACCINATION }
                                        .mapNotNull { section ->
                                            when (section) {
                                                AppSection.WEIGHT_IN -> "Weight In"
                                                AppSection.MOVEMENT -> "Movement"
                                                else -> null
                                            }
                                        },
                                    scannedTags = scannedTags,
                                    onClearTags = { scannedTags.clear() },
                                    onSaveScan = {
                                        val list = scannedTags.toList()
                                        if (list.isEmpty()) {
                                            Toast.makeText(this@MainActivity, "No tags to save", Toast.LENGTH_SHORT).show()
                                            return@ScanScreen
                                        }
                                        // Save locally first
                                        try {
                                            if (!::scanDb.isInitialized) {
                                                Toast.makeText(this@MainActivity, "Database not ready", Toast.LENGTH_SHORT).show()
                                                return@ScanScreen
                                            }
                                            val name = java.text.SimpleDateFormat("'Scan' d MMM yyyy, h:mm a", java.util.Locale.getDefault()).format(Date())
                                            scanDb.saveNewSessionWithScans(name, list)
                                            Toast.makeText(this@MainActivity, "Saved locally — uploading...", Toast.LENGTH_SHORT).show()
                                            scannedTags.clear()
                                        } catch (e: Exception) {
                                            Log.e(TAG_LOCATION, "Local save failed", e)
                                            Toast.makeText(this@MainActivity, "Save failed: ${e.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                                            return@ScanScreen
                                        }
                                        // Upload to buffer table via bulk-scan API
                                        val tagsSnapshot = list
                                        val medicineIdSnapshot = selectedMedicineId
                                        kotlinx.coroutines.MainScope().launch {
                                            try {
                                                val (fingerprint, fingerprintHash) = DeviceFingerprint.get(this@MainActivity)
                                                val userId = sessionManager.getProfile()?.id
                                                val isoFormat = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).apply {
                                                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                                                }
                                                val bulkTags = tagsSnapshot.map { tag ->
                                                    vet.buffalo.scanner.api.BulkScanTag(
                                                        userId = userId,
                                                        tagNumber = tag.tagId.replace(" ", ""),
                                                        latitude = tag.latitude?.let { "%.12f".format(it).toDouble() },
                                                        longitude = tag.longitude?.let { "%.12f".format(it).toDouble() },
                                                        synced = false,
                                                        scannedAt = isoFormat.format(java.util.Date(tag.timestamp)),
                                                        fingerprint = fingerprint,
                                                        fingerprintHash = fingerprintHash,
                                                        packageUuidB64 = medicineIdSnapshot?.let {
                                                            android.util.Base64.encodeToString(
                                                                it.toString().toByteArray(),
                                                                android.util.Base64.NO_WRAP
                                                            )
                                                        }
                                                    )
                                                }
                                                val response = vet.buffalo.scanner.api.authApi.bulkScan(
                                                    vet.buffalo.scanner.api.BulkScanRequest(tags = bulkTags)
                                                )
                                                if (response.isSuccessful) {
                                                    Log.d(TAG_LOCATION, "Bulk scan uploaded: ${bulkTags.size} tags")
                                                    Toast.makeText(this@MainActivity, "✓ ${bulkTags.size} tags uploaded to server", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Log.w(TAG_LOCATION, "Bulk scan failed: ${response.code()} ${response.message()}")
                                                    Toast.makeText(this@MainActivity, "Upload failed (${response.code()}) — saved locally", Toast.LENGTH_LONG).show()
                                                }
                                            } catch (e: Exception) {
                                                Log.e(TAG_LOCATION, "Bulk scan exception", e)
                                                Toast.makeText(this@MainActivity, "No connection — saved locally only", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    },
                                    locationState = latestLocation,
                                    manualLocationState = manualLocation,
                                    onSetManualLocation = { lat, lng ->
                                        manualLocation.value = Pair(lat, lng)
                                        saveManualLocationToPrefs()
                                    },
                                    onClearManualLocation = {
                                        manualLocation.value = null
                                        saveManualLocationToPrefs()
                                    },
                                    scannerReady = isScannerArmedAndReady(
                                        status = serialStatusState.value,
                                        isArmed = continuousScanState.value
                                    ),
                                    onTriggerScan = { rfidSerial.triggerScan() }
                                )
                                AppSection.WEIGHT_IN -> WeightInScreen()
                                AppSection.MOVEMENT -> AnimalMovementScreen()
                                AppSection.MY_SCANS -> MyScansScreen(
                                    sessions = savedSessionsForDisplay,
                                    selectedSessionId = selectedSessionId.value,
                                    scansInSelected = savedScansForDisplay,
                                    onSessionClick = { id ->
                                        selectedSessionId.value = id
                                        scanDb.getScansForSession(id).let { list ->
                                            savedScansForDisplay.clear()
                                            savedScansForDisplay.addAll(list)
                                        }
                                    },
                                    onBackFromSession = {
                                        selectedSessionId.value = null
                                    },
                                    onExportSession = { sessionId ->
                                        val session = savedSessionsForDisplay.find { it.id == sessionId }
                                        if (session != null) {
                                            val scans = scanDb.getScansForSession(sessionId)
                                            val path = ScanExporter.exportSessionToJson(this@MainActivity, session, scans)
                                            if (path != null) {
                                                Toast.makeText(
                                                    this@MainActivity,
                                                    "Exported to ${ScanExporter.getExportDirectoryDisplayPath()}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            } else {
                                                Toast.makeText(this@MainActivity, "Export failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onExtractAllFiles = {
                                        try {
                                            val exportDir = java.io.File(
                                                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                                                "BuffaloScanner"
                                            )
                                            val batchFile = java.io.File(exportDir, "extract_files.bat")
                                            
                                            if (batchFile.exists()) {
                                                batchFile.setExecutable(true)
                                                Log.d(TAG_LOCATION, "Attempting to execute batch file: ${batchFile.absolutePath}")
                                                Toast.makeText(this@MainActivity, "Extraction started on your laptop...", Toast.LENGTH_LONG).show()
                                            } else {
                                                Toast.makeText(this@MainActivity, "Export files first by clicking Download", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            Log.e(TAG_LOCATION, "Error executing extract", e)
                                            Toast.makeText(this@MainActivity, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (showLoginScreen) {
                        if (sessionManager.isLoggedIn()) {
                            ProfileScreen(
                                sessionManager = sessionManager,
                                onDismiss = { showLoginScreen = false },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        } else {
                            LoginScreen(
                                sessionManager = sessionManager,
                                onDismiss = { showLoginScreen = false },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Intercept scan button BEFORE Compose sees it — Compose consumes DPAD_DOWN for
        // list scrolling inside onKeyDown, so we must grab it here at dispatch time.
        if (event.keyCode in scannerTriggerKeyCodes) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                Log.d("EarTagScanner", "dispatchKeyEvent: keyCode=${event.keyCode} — toggling scan")
                toggleContinuousScan()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode in scannerTriggerKeyCodes) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun toggleContinuousScan() {
        if (continuousScanState.value) {
            stopContinuousScan()
        } else {
            startContinuousScan()
        }
    }

    private fun startContinuousScan() {
        continuousRunnable?.let { mainHandler.removeCallbacks(it) }
        continuousScanState.value = true
        continuousRunnable = object : Runnable {
            override fun run() {
                if (!continuousScanState.value) return
                rfidSerial.triggerScan()
                mainHandler.postDelayed(this, continuousScanIntervalMs)
            }
        }
        mainHandler.post(continuousRunnable!!)
    }

    private fun stopContinuousScan() {
        continuousRunnable?.let { mainHandler.removeCallbacks(it) }
        continuousRunnable = null
        continuousScanState.value = false
    }

    /** Loads all saved sessions (files) into [savedSessionsForDisplay]. */
    fun refreshSavedSessions() {
        if (::scanDb.isInitialized) {
            savedSessionsForDisplay.clear()
            savedSessionsForDisplay.addAll(scanDb.getAllSessionsNewestFirst())
        }
    }

    /** Loads scans for the given session into [savedScansForDisplay]. */
    fun loadScansForSession(sessionId: String) {
        if (::scanDb.isInitialized) {
            savedScansForDisplay.clear()
            savedScansForDisplay.addAll(scanDb.getScansForSession(sessionId))
        }
    }

    /** Clears the opened session so My Scans shows the file list again. */
    fun clearSelectedSession() {
        selectedSessionId.value = null
    }

    private fun registerUsbDetection() {
        usbBroadcastReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                        Log.d(TAG_LOCATION, "USB device attached")
                        copyBatchFileToExternalStorage()
                    }
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                        Log.d(TAG_LOCATION, "USB device detached")
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbBroadcastReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbBroadcastReceiver, filter)
        }
    }

    private fun copyBatchFileToExternalStorage() {
        try {
            val exportDir = java.io.File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
                "BuffaloScanner"
            )
            if (!exportDir.exists()) {
                exportDir.mkdirs()
            }

            Log.d(TAG_LOCATION, "USB device connected - batch files created")
            Toast.makeText(this, "✓ Phone connected! Scan files are ready to extract on your laptop.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Log.e(TAG_LOCATION, "Error in USB detection", e)
        }
    }

    private fun triggerManualUpdateCheck() {
        if (manualUpdateInProgress.value) return
        manualUpdateInProgress.value = true
        manualUpdateStatus.value = "Checking for update..."

        val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0"
        kotlinx.coroutines.MainScope().launch {
            val info = vet.buffalo.scanner.update.OtaUpdateManager.checkForUpdate(currentVersion)
            when {
                info == null -> {
                    manualUpdateStatus.value = "Update check failed. Check internet or login token."
                }
                !info.isUpdateAvailable -> {
                    manualUpdateStatus.value = "No update found. You are already on v$currentVersion."
                }
                else -> {
                    updateInfo.value = info
                    manualUpdateStatus.value = "Update found: v${info.latestVersion}. Starting download..."
                    val prefs = getSharedPreferences("ota_prefs", Context.MODE_PRIVATE)
                    prefs.edit().putString("last_attempted_version", info.latestVersion).apply()
                    vet.buffalo.scanner.update.OtaUpdateManager.downloadAndInstall(this@MainActivity, info)
                }
            }
            manualUpdateInProgress.value = false
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode in scannerTriggerKeyCodes) return true
        return super.onKeyUp(keyCode, event)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) reApplySystemBarVisibility()
    }

    private fun reApplySystemBarVisibility() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        }
    }

    override fun onPause() {
        super.onPause()
        stopLocationUpdates()
        stopContinuousScan()
    }

    override fun onResume() {
        super.onResume()
        updateNetworkState()
        // After OTA install, user may press "Done" returning to old app instance.
        // Clear the update banner if the installed version now matches the latest.
        try {
            val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName?.trim() ?: ""
            val latestFromBanner = updateInfo.value?.latestVersion?.trim()
            if (latestFromBanner != null && latestFromBanner == currentVersion) {
                updateInfo.value = null
                manualUpdateStatus.value = null
            }
        } catch (_: Exception) { }
        if (currentSectionForLocation == AppSection.VACCINATION) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates()
            }
            startContinuousScan()
        }
    }

    override fun onDestroy() {
        (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.let { cm ->
            connectivityCallback?.let { try { cm.unregisterNetworkCallback(it) } catch (_: Exception) { } }
        }
        connectivityCallback = null
        connectivityReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        connectivityReceiver = null
        scanBroadcastReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        scanBroadcastReceiver = null
        usbBroadcastReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        usbBroadcastReceiver = null
        stopContinuousScan()
        stopLocationUpdates()
        rfidSerial.close()
        super.onDestroy()
    }

    private fun vibrateOnScan() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(150)
            }
        } catch (_: Exception) { }
    }

    private fun updateNetworkState() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val connected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = cm.activeNetwork ?: run {
                isNetworkConnected.value = false
                return
            }
            val caps = cm.getNetworkCapabilities(network) ?: run {
                isNetworkConnected.value = false
                return
            }
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } else {
            @Suppress("DEPRECATION")
            (cm.activeNetworkInfo?.isConnected == true)
        }
        isNetworkConnected.value = connected
    }

    private fun loadManualLocationFromPrefs() {
        val prefs = getSharedPreferences(PREFS_LOCATION, Context.MODE_PRIVATE)
        val lat = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull()
        val lng = prefs.getString(KEY_MANUAL_LNG, null)?.toDoubleOrNull()
        if (lat != null && lng != null) manualLocation.value = Pair(lat, lng)
    }

    private fun saveManualLocationToPrefs() {
        getSharedPreferences(PREFS_LOCATION, Context.MODE_PRIVATE).edit().apply {
            manualLocation.value?.let { (lat, lng) ->
                putString(KEY_MANUAL_LAT, lat.toString())
                putString(KEY_MANUAL_LNG, lng.toString())
            } ?: run {
                remove(KEY_MANUAL_LAT)
                remove(KEY_MANUAL_LNG)
            }
            apply()
        }
    }

    /** Try to get a location from any enabled provider or getBestProvider (Criteria). Also tries ACCURACY_COARSE. */
    private fun getLocationFromAnyProvider(lm: LocationManager, logDetail: Boolean = false): Location? {
        var best: Location? = null
        val providers = try { lm.getProviders(true) } catch (_: SecurityException) { emptyList<String>() }
        if (logDetail) Log.d(TAG_LOCATION, "getLocationFromAnyProvider: enabled providers=$providers")
        for (provider in providers) {
            try {
                val loc = lm.getLastKnownLocation(provider)
                if (loc != null && (best == null || loc.time > best!!.time)) best = loc
            } catch (_: SecurityException) { }
        }
        val criteriaFine = Criteria().apply { accuracy = Criteria.ACCURACY_FINE }
        val bestFine = try { lm.getBestProvider(criteriaFine, true) } catch (_: Exception) { null }
        if (logDetail) Log.d(TAG_LOCATION, "getLocationFromAnyProvider: getBestProvider(FINE)=$bestFine")
        for (p in listOf(bestFine, try { lm.getBestProvider(Criteria().apply { accuracy = Criteria.ACCURACY_COARSE }, true) } catch (_: Exception) { null })) {
            if (p != null) {
                try {
                    val loc = lm.getLastKnownLocation(p)
                    if (loc != null && (best == null || loc.time > best!!.time)) best = loc
                } catch (_: SecurityException) { }
            }
        }
        if (best == null && logDetail) Log.d(TAG_LOCATION, "getLocationFromAnyProvider: no location from any provider (device has no cached fix yet)")
        return best
    }

    /** Start location updates using built-in GPS only (no Play Services). Best effort to get a fix. */
    fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        if (backgroundLocationListener != null) return

        val lm = locationManager ?: (getSystemService(Context.LOCATION_SERVICE) as? LocationManager).also { locationManager = it }
        if (lm == null) return

        val last = getLocationFromAnyProvider(lm, logDetail = true)
        if (last != null) {
            latestLocation.value = last
            Log.d(TAG_LOCATION, "startLocationUpdates: lastKnown lat=${last.latitude} lng=${last.longitude} provider=${last.provider}")
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                latestLocation.value = location
                Log.d(TAG_LOCATION, "LocationManager update: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
            }
            override fun onProviderDisabled(provider: String) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        }
        backgroundLocationListener = listener
        try {
            val providers = try { lm.getProviders(true) } catch (_: SecurityException) { emptyList() }
            for (provider in providers) {
                try {
                    lm.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                    Log.d(TAG_LOCATION, "startLocationUpdates: registered provider=$provider (0ms, 0m)")
                } catch (_: Exception) { }
            }
            if (providers.isEmpty()) {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
                    Log.d(TAG_LOCATION, "startLocationUpdates: GPS registered (0ms, 0m)")
                }
                try {
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
                    lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
                } catch (_: Exception) { }
            }

            locationPollCount = 0
            locationPollRunnable = object : Runnable {
                override fun run() {
                    if (backgroundLocationListener == null) return
                    val loc = getLocationFromAnyProvider(lm)
                    if (loc != null) {
                        latestLocation.value = loc
                        Log.d(TAG_LOCATION, "location poll: got lastKnown lat=${loc.latitude} lng=${loc.longitude} provider=${loc.provider}")
                    } else {
                        locationPollCount++
                        if (locationPollCount % 5 == 1) Log.d(TAG_LOCATION, "location poll: still no fix (poll #$locationPollCount — first fix can take 1–2 min outdoors)")
                    }
                    mainHandler.postDelayed(this, locationPollIntervalMs)
                }
            }
            mainHandler.post(locationPollRunnable!!)
            Log.d(TAG_LOCATION, "startLocationUpdates: polling all providers now and every ${locationPollIntervalMs}ms")

            if (Build.VERSION.SDK_INT >= 30) {
                val consumer = Consumer<Location> { location ->
                    if (location != null) {
                        latestLocation.value = location
                        Log.d(TAG_LOCATION, "getCurrentLocation callback: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
                    }
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    try {
                        lm.getCurrentLocation(LocationManager.GPS_PROVIDER, null, mainExecutor, consumer)
                        Log.d(TAG_LOCATION, "startLocationUpdates: getCurrentLocation(GPS) requested (API 30+)")
                    } catch (e: Exception) {
                        Log.w(TAG_LOCATION, "startLocationUpdates: getCurrentLocation(GPS) failed", e)
                    }
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    try {
                        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, mainExecutor, consumer)
                        Log.d(TAG_LOCATION, "startLocationUpdates: getCurrentLocation(NETWORK) requested (API 30+)")
                    } catch (e: Exception) {
                        Log.w(TAG_LOCATION, "startLocationUpdates: getCurrentLocation(NETWORK) failed", e)
                    }
                }
            } else {
                val oneShotListener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        latestLocation.value = location
                        Log.d(TAG_LOCATION, "requestSingleUpdate callback: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
                        try { lm.removeUpdates(this) } catch (_: SecurityException) { }
                    }
                    override fun onProviderDisabled(provider: String) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    try {
                        lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, oneShotListener, Looper.getMainLooper())
                        Log.d(TAG_LOCATION, "startLocationUpdates: requestSingleUpdate(GPS) requested (API <30)")
                    } catch (e: Exception) {
                        Log.w(TAG_LOCATION, "startLocationUpdates: requestSingleUpdate(GPS) failed", e)
                    }
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    try {
                        lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, oneShotListener, Looper.getMainLooper())
                        Log.d(TAG_LOCATION, "startLocationUpdates: requestSingleUpdate(NETWORK) requested (API <30)")
                    } catch (e: Exception) {
                        Log.w(TAG_LOCATION, "startLocationUpdates: requestSingleUpdate(NETWORK) failed", e)
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG_LOCATION, "startLocationUpdates: SecurityException", e)
        }
    }

    /** Stop location updates. */
    fun stopLocationUpdates() {
        locationPollRunnable?.let { mainHandler.removeCallbacks(it) }
        locationPollRunnable = null
        val listener = backgroundLocationListener
        if (listener != null) {
            backgroundLocationListener = null
            locationManager?.removeUpdates(listener)
        }
        Log.d(TAG_LOCATION, "stopLocationUpdates")
    }

    private fun addTag(tagId: String) {
        val t = tagId.trim()
        if (t.isBlank()) return
        if (scannedTags.any { tag -> tag.tagId == t }) {
            Toast.makeText(this, "Tag already scanned", Toast.LENGTH_SHORT).show()
            return
        }
        val id = UUID.randomUUID().toString()
        Log.d(TAG_LOCATION, "addTag: scanId=$id tagId=$t")

        val hasPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        Log.d(TAG_LOCATION, "addTag: ACCESS_FINE_LOCATION granted=$hasPermission")

        var lat: Double? = null
        var lng: Double? = null
        if (hasPermission) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm != null) {
                val last = getLocationFromAnyProvider(lm, logDetail = true)
                if (last != null) {
                    lat = last.latitude
                    lng = last.longitude
                    Log.d(TAG_LOCATION, "addTag: using lastKnownLocation lat=$lat lng=$lng provider=${last.provider}")
                } else {
                    Log.d(TAG_LOCATION, "addTag: no lastKnownLocation from any provider")
                }
                if (lat == null && lng == null) {
                    latestLocation.value?.let { live ->
                        lat = live.latitude
                        lng = live.longitude
                        Log.d(TAG_LOCATION, "addTag: using live location from background updates")
                    }
                }
                if (lat == null && lng == null) {
                    manualLocation.value?.let { (mlat, mlng) ->
                        lat = mlat
                        lng = mlng
                        Log.d(TAG_LOCATION, "addTag: using manual location lat=$lat lng=$lng")
                    }
                }
            }
        }
        if (hasPermission == false) {
            Log.w(TAG_LOCATION, "addTag: skipping location — permission denied")
        }

        val newTag = ScannedTag(id = id, tagId = t, latitude = lat, longitude = lng)
        scannedTags.add(0, newTag)
        Toast.makeText(this, "Tag scanned: $t", Toast.LENGTH_SHORT).show()

        vibrateOnScan()

        if (!hasPermission) return
        val locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            Log.e(TAG_LOCATION, "addTag: LocationManager is null")
            return
        }
        val gpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        val networkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        Log.d(TAG_LOCATION, "addTag: GPS enabled=$gpsEnabled, NETWORK enabled=$networkEnabled")

        var updated = false
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (updated) return
                updated = true
                Log.d(TAG_LOCATION, "onLocationChanged: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
                locationManager.removeUpdates(this)
                runOnUiThread {
                    val idx = scannedTags.indexOfFirst { it.id == id }
                    if (idx >= 0) {
                        val tag = scannedTags[idx]
                        scannedTags[idx] = tag.copy(latitude = location.latitude, longitude = location.longitude)
                        Log.d(TAG_LOCATION, "addTag: updated scanId=$id with fresh location")
                    } else {
                        Log.w(TAG_LOCATION, "addTag: scanId=$id not found in list (already cleared?)")
                    }
                }
            }
            override fun onProviderDisabled(provider: String) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        }
        try {
            if (gpsEnabled) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
                Log.d(TAG_LOCATION, "addTag: registered for GPS updates")
            }
            try {
                locationManager.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    0L,
                    0f,
                    listener,
                    Looper.getMainLooper()
                )
                Log.d(TAG_LOCATION, "addTag: registered for NETWORK updates")
            } catch (e: Exception) {
                Log.d(TAG_LOCATION, "addTag: NETWORK updates not available: ${e.message}")
            }
            mainHandler.postDelayed({
                if (!updated) {
                    updated = true
                    locationManager.removeUpdates(listener)
                    Log.w(TAG_LOCATION, "addTag: timeout 15s — no fresh location for scanId=$id (lastKnown may already be shown)")
                }
            }, 15000)
        } catch (e: SecurityException) {
            Log.e(TAG_LOCATION, "addTag: SecurityException", e)
        } catch (e: Exception) {
            Log.e(TAG_LOCATION, "addTag: unexpected error", e)
        }
    }
}

@Composable
private fun HomeMenuScreen(
    onStart: (functions: Set<AppSection>) -> Unit,
    onOpenMyScans: () -> Unit,
    onUpdateScanner: () -> Unit,
    updateStatus: String?,
    isUpdating: Boolean
) {
    val scrollState = rememberScrollState()
    var selected by remember { mutableStateOf(setOf<AppSection>()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE9E9E9))
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = if (selected.isEmpty()) "Select one or more functions to start a session"
                   else "${selected.size} ${if (selected.size == 1) "function" else "functions"} selected — tap Start Session",
            fontSize = 13.sp,
            color = if (selected.isEmpty()) Color(0xFF9E9E9E) else Primary,
            fontWeight = if (selected.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HomeFunctionCard(
                title = "Vaccinate",
                icon = Icons.Default.Vaccines,
                selected = AppSection.VACCINATION in selected,
                onToggle = {
                    selected = if (AppSection.VACCINATION in selected)
                        selected - AppSection.VACCINATION else selected + AppSection.VACCINATION
                },
                modifier = Modifier.weight(1f)
            )
            HomeFunctionCard(
                title = "Weight In",
                icon = Icons.Default.MonitorWeight,
                selected = AppSection.WEIGHT_IN in selected,
                onToggle = {
                    selected = if (AppSection.WEIGHT_IN in selected)
                        selected - AppSection.WEIGHT_IN else selected + AppSection.WEIGHT_IN
                },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HomeFunctionCard(
                title = "Movement",
                icon = Icons.Default.LocalShipping,
                selected = AppSection.MOVEMENT in selected,
                onToggle = {
                    selected = if (AppSection.MOVEMENT in selected)
                        selected - AppSection.MOVEMENT else selected + AppSection.MOVEMENT
                },
                modifier = Modifier.weight(1f)
            )
            Card(
                onClick = onOpenMyScans,
                modifier = Modifier.weight(1f).height(140.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier.size(58.dp).background(Color(0xFFF3F3F3), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.List, contentDescription = null, tint = Primary, modifier = Modifier.size(32.dp))
                    }
                    Text("My Scans", color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (selected.isNotEmpty()) {
            Button(
                onClick = { onStart(selected) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Primary),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "Start Session (${selected.size} ${if (selected.size == 1) "function" else "functions"})",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }

        Button(
            onClick = onUpdateScanner,
            enabled = !isUpdating,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (selected.isEmpty()) Primary else Color(0xFF757575)
            )
        ) {
            if (isUpdating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Checking...", color = Color.White, fontWeight = FontWeight.SemiBold)
            } else {
                Text("Update Scanner", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }

        updateStatus?.let {
            Text(
                text = it,
                color = Color(0xFF424242),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }

        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = Color(0xFF9E9E9E),
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
    }
}

@Composable
private fun TopBarStatusPill(label: String, isActive: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    color = if (isActive) Color(0xFF2E7D32) else Color(0xFFC62828),
                    shape = CircleShape
                )
        )
        Text(
            text = label,
            color = Color(0xFF616161),
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HomeFunctionCard(
    title: String,
    icon: ImageVector,
    onToggle: () -> Unit,
    selected: Boolean = false,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onToggle,
        modifier = modifier.height(140.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Color(0xFFE8F0FE) else Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        border = if (selected) BorderStroke(2.dp, Primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 4.dp else 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(
                            if (selected) Color(0xFFD0E4FF) else Color(0xFFF3F3F3),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = title,
                    color = if (selected) Primary else Color.Black,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .background(Primary, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomePlaceholderCard(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(140.dp)
            .background(Color(0xFFF8F8F8), RoundedCornerShape(12.dp))
            .border(width = 1.dp, color = Color(0xFFD8D8D8), shape = RoundedCornerShape(12.dp))
    )
}

@Composable
private fun StatusBar(hasGps: Boolean, hasSignal: Boolean, scanCount: Int) {
    val activeGreen = Color(0xFF2E7D32)
    val activeGreenBg = Color(0xFFE8F5E9)
    val countBlue = Primary
    val countBlueBg = Color(0xFFE3F2FD)
    val labelGray = Color(0xFF9E9E9E)
    Surface(
        color = Color.White,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusItem(
                    icon = Icons.Default.LocationOn,
                    iconTint = if (hasGps) activeGreen else labelGray,
                    iconBg = if (hasGps) activeGreenBg else Color(0xFFF5F5F5),
                    label = "GPS",
                    value = if (hasGps) "ACTIVE" else "ACQUIRING",
                    valueColor = if (hasGps) activeGreen else labelGray
                )
                Spacer(modifier = Modifier.width(20.dp))
                StatusItem(
                    icon = Icons.Default.Wifi,
                    iconTint = if (hasSignal) activeGreen else labelGray,
                    iconBg = if (hasSignal) activeGreenBg else Color(0xFFF5F5F5),
                    label = "SIGNAL",
                    value = if (hasSignal) "ONLINE" else "OFFLINE",
                    valueColor = if (hasSignal) activeGreen else labelGray
                )
                Spacer(modifier = Modifier.width(20.dp))
                StatusItem(
                    iconContent = { Text("#", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = countBlue) },
                    iconBg = countBlueBg,
                    label = "COUNT",
                    value = scanCount.toString(),
                    valueColor = Color(0xFF212121)
                )
            }
            HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        }
    }
}

@Composable
private fun StatusItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconContent: @Composable (() -> Unit)? = null,
    iconTint: Color = Color.Unspecified,
    iconBg: Color,
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(iconBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (iconContent != null) {
                iconContent()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = iconTint
                )
            }
        }
        Column {
            Text(
                text = label,
                fontSize = 8.sp,
                color = Color(0xFF9E9E9E),
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                fontSize = 11.sp,
                color = valueColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
