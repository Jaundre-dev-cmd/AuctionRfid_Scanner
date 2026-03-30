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
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.KnownRfidTag
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.ScanExporter
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.screens.LoginScreen
import vet.buffalo.scanner.screens.ProfileScreen
import vet.buffalo.scanner.screens.MyScansScreen
import vet.buffalo.scanner.screens.MyPersonsScreen
import vet.buffalo.scanner.screens.ScanScreen
import vet.buffalo.scanner.screens.VaccineSelectionScreen
import vet.buffalo.scanner.screens.MedicineTypeSelectionScreen
import vet.buffalo.scanner.screens.AddTagDialog
import vet.buffalo.scanner.screens.QrAuthScreen
import vet.buffalo.scanner.screens.SettingsScreen
import vet.buffalo.scanner.screens.WeightInScreen
import vet.buffalo.scanner.screens.FarmSelectionScreen
import vet.buffalo.scanner.screens.FarmSelection
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.ScannerTheme
import vet.buffalo.scanner.update.OtaUpdateManager
import vet.buffalo.scanner.update.UpdateResult
import java.util.*

private const val TAG_LOCATION = "ScannerLocation"
private const val PREFS_LOCATION = "scanner_location"
private const val KEY_MANUAL_LAT = "manual_lat"
private const val KEY_MANUAL_LNG = "manual_lng"

private enum class AppSection { HOME, FARM_SELECTION, MEDICINE_TYPE_SELECTION, VACCINE_SELECTION, VACCINATION, WEIGHT_IN, MY_SCANS, MY_PERSONS, ADD_TAG, DOB, GROUPS, SETTINGS }

private fun isScannerReady(status: String): Boolean {
    val normalized = status.trim().lowercase(Locale.getDefault())
    // Only treat scanner as ready when serial port is explicitly opened.
    // This avoids false positives from texts like "Opening serial...".
    return normalized.startsWith("serial open:")
}

private fun isScannerArmedAndReady(status: String, isArmed: Boolean): Boolean {
    return isArmed && isScannerReady(status)
}

enum class SyncStatus { PENDING, SYNCED, FAILED }

data class ScannedTag(
    val id: String,
    val tagId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val weight: Double? = null,
    /** The short number printed/laser-etched on the physical ear tag (e.g. "5"). Separate from the RFID electronic number. */
    val visualTagNumber: String? = null,
    /** Whether this tag has been successfully uploaded to the server buffer table. */
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    /** Animal sex — "M" for Male, "F" for Female, null if not recorded. */
    val sex: String? = null,
    /** Date of birth in ISO format "yyyy-MM-dd", null if not recorded. */
    val dob: String? = null,
    /** Pregnancy status — true = pregnant, false = not pregnant, null = not recorded. */
    val isPregnant: Boolean? = null,
    /** Ear tag location setting at time of scan. */
    val earTagLocation: String? = null,
    /** The mark (group) number this tag was scanned under. */
    val markNumber: Int = 1,
    /** The display name of the mark at time of scan. */
    val markName: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val scannedTags = mutableStateListOf<ScannedTag>()
    /** Saved sessions for the export list. */
    private val savedSessionsForDisplay = mutableStateListOf<ScanSession>()
    /** Scans inside a specific session (kept for compat). */
    private val savedScansForDisplay = mutableStateListOf<ScannedTag>()
    /** Which session is open (kept for compat). */
    private val selectedSessionId = mutableStateOf<String?>(null)
    /** All scans across all sessions — used by the combined table view. */
    private val allScansFlat = mutableStateListOf<vet.buffalo.scanner.data.ScanTableRow>()
    /** Animals loaded from the local DB (populated via future API sync). */
    private val animalsForDisplay = mutableStateListOf<vet.buffalo.scanner.data.AnimalRecord>()
    private lateinit var scanDb: ScanDatabaseHelper

    private val PREFS_SETTINGS = "scanner_settings"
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
    /** Mutable state for the current section — allows dispatchKeyEvent to navigate. */
    private val currentSection = mutableStateOf(AppSection.HOME)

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
    private var lastUpdateCheckWasOffline = false
    private var syncRetryJob: kotlinx.coroutines.Job? = null
    private val retryGson = com.google.gson.GsonBuilder()
        .serializeNulls()
        .serializeSpecialFloatingPointValues()
        .create()
    /** True when Weight In is active — set from setContent so addTag can check it. */
    private val weightInActive = mutableStateOf(false)
    /** Non-null (tag id) when an Add Tag dialog should be shown for a freshly scanned tag. */
    private val pendingAddTagId = mutableStateOf<String?>(null)
    /** True when Add Tag mode is active. */
    private val addTagModeActive = mutableStateOf(false)
    /** True when DOB mode is active — shows the DOB field in the tag entry dialog. */
    private val dobActive = mutableStateOf(false)
    /** True when Groups mode is active — shows the group navigation bar on the scan screen. */
    private val groupsActive = mutableStateOf(false)

    /** The currently selected vaccine name (class-level so syncTagImmediately can read it). */
    private val selectedVaccine = mutableStateOf("")
    /** The currently selected medicine id (class-level so syncTagImmediately can read it). */
    private val selectedMedicines = mutableStateOf<List<vet.buffalo.scanner.api.Medicine>>(emptyList())
    /** The currently selected medicine type (set on the type-selection screen). */
    private val selectedMedicineTypeId   = mutableStateOf<Long>(0L)
    private val selectedMedicineTypeName = mutableStateOf<String>("")
    /** ID of the active local DB session. Null = no session yet; reset when user closes the session. */
    private val activeSessionId = mutableStateOf<String?>(null)
    /** Person/farm selected at session start — sent with every scan payload. */
    private val selectedPersonId = mutableStateOf<Long?>(null)
    private val selectedBunrId   = mutableStateOf<Long?>(null)
    private val selectedPersonName = mutableStateOf<String?>(null)
    private val selectedFarmName   = mutableStateOf<String?>(null)

    /** Active mark (group) — 1-100, persists across the session. */
    val currentMarkNumber = mutableStateOf(1)
    val currentMarkName   = mutableStateOf("Group 1")

    /** Non-null when an OTA update is available — holds the download URL. */
    val updateInfo = mutableStateOf<UpdateResult.UpdateAvailable?>(null)
    /** True while the APK is being downloaded (shows progress in banner). */
    val updateDownloading = mutableStateOf(false)
    val updateDownloadProgress = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Full-screen: layout and draw in whole screen including where system nav bar was
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        reApplySystemBarVisibility()

        // Re-hide bars any time the system-UI flags change (e.g. when the keyboard opens).
        @Suppress("DEPRECATION")
        window.decorView.setOnSystemUiVisibilityChangeListener {
            window.decorView.post { reApplySystemBarVisibility() }
        }

        // Re-hide bars when the keyboard CLOSES: the global-layout listener fires on every
        // layout change (keyboard in AND out). We check whether our required flags are still
        // set and only call reApply when they've been cleared, avoiding any infinite loop.
        window.decorView.viewTreeObserver.addOnGlobalLayoutListener {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                @Suppress("DEPRECATION")
                val required = (
                    android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
                @Suppress("DEPRECATION")
                if (window.decorView.systemUiVisibility and required != required) {
                    reApplySystemBarVisibility()
                }
            }
            // API 30+ is handled by BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE which auto-hides
            // transient bars; the setOnSystemUiVisibilityChangeListener covers the open event.
        }

        // Force layout to use full height after system bars are hidden (so nav bar can sit at bottom)
        window.decorView.post {
            window.decorView.requestLayout()
        }

        loadManualLocationFromPrefs()
        updateNetworkState()
        startSyncRetryLoop()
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

        SessionManager(this)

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
                // Sync with class-level so dispatchKeyEvent can navigate
                var selectedSection by currentSection
                // selectedVaccine / selectedMedicineId are class-level mutableStateOf — read below with .value
                var activeFunctions by remember { mutableStateOf(setOf<AppSection>()) }
                var addingFunctionToSession by remember { mutableStateOf(false) }
                val homeSelectedFunctions = remember { mutableStateOf(setOf<AppSection>()) }
                // Functions pending farm selection — set when user taps Start, consumed after farm is picked
                var pendingFunctions by remember { mutableStateOf(setOf<AppSection>()) }
                // Sync Weight In / Add Tag / DOB active states so addTag() can check them
                SideEffect {
                    val inScanScreen = selectedSection == AppSection.VACCINATION
                    weightInActive.value = AppSection.WEIGHT_IN in activeFunctions && inScanScreen
                    addTagModeActive.value = AppSection.ADD_TAG in activeFunctions && inScanScreen
                    dobActive.value = AppSection.DOB in activeFunctions && inScanScreen
                    groupsActive.value = AppSection.GROUPS in activeFunctions && inScanScreen
                }
                // Declared here so they're accessible from both the ScanScreen call and the dialogs below
                var showManualAddDialog by remember { mutableStateOf(false) }
                var editingTag by remember { mutableStateOf<ScannedTag?>(null) }
                // Show login screen on startup if the user is not yet logged in
                var userLoggedIn by remember { mutableStateOf(sessionManager.isLoggedIn()) }
                var showLoginScreen by remember { mutableStateOf(!userLoggedIn) }
                val mainScope = androidx.compose.runtime.rememberCoroutineScope()
                // Warm the local cache whenever the user becomes (or is already) logged in.
                // Fires on first composition if already logged in, and again after each login.
                androidx.compose.runtime.LaunchedEffect(userLoggedIn) {
                    if (userLoggedIn) {
                        DataSyncManager.syncAll(context, mainScope)
                        DeviceRegistrationManager.ensureRegistered(context, mainScope)
                        // Check if server has assigned a newer version and auto-download it.
                        mainScope.launch {
                            val result = OtaUpdateManager.checkForUpdate(context)
                            if (result is UpdateResult.UpdateAvailable) {
                                updateInfo.value = result
                                if (!result.alreadyAttempted) {
                                    // First detection of this version — auto-download.
                                    updateDownloading.value = true
                                    OtaUpdateManager.downloadAndInstall(
                                        context     = context,
                                        downloadUrl = result.downloadUrl,
                                        onProgress  = { pct -> updateDownloadProgress.value = pct }
                                    )
                                    // Clear banner once installer is launched (or failed with a Toast).
                                    updateDownloading.value = false
                                    updateInfo.value = null
                                }
                                // If alreadyAttempted the banner stays visible so the
                                // user can tap "Retry" — no auto-download (stops the loop).
                            }
                        }
                    }
                }
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: ACCESS_FINE_LOCATION granted=$granted")
                }
                val phoneStatePermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: READ_PHONE_STATE granted=$granted")
                    // Regenerate fingerprint now that we may have IMEI/Serial access.
                    // Clear cached version so DeviceFingerprint.get() recalculates on next call.
                    if (granted) {
                        context.getSharedPreferences("scanner_device_prefs", Context.MODE_PRIVATE)
                            .edit().remove("fingerprint_format_version").apply()
                    }
                }
                // Request READ_PHONE_STATE once on launch so IMEI/Serial can be used for fingerprint.
                LaunchedEffect(Unit) {
                    val hasPhone = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.READ_PHONE_STATE
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasPhone) {
                        phoneStatePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                    }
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
                                            if (selectedSection != AppSection.HOME || addingFunctionToSession) {
                                                IconButton(
                                    onClick = {
                                        if (addingFunctionToSession) {
                                            addingFunctionToSession = false
                                            selectedSection = AppSection.VACCINATION
                                        } else when (selectedSection) {
                                            AppSection.VACCINE_SELECTION -> selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                            else -> selectedSection = AppSection.HOME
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
                                                    AppSection.FARM_SELECTION -> "Assign Farm"
                                                    AppSection.MEDICINE_TYPE_SELECTION -> ""
                                                    AppSection.VACCINE_SELECTION -> ""
                                                    AppSection.VACCINATION -> ""
                                                    AppSection.WEIGHT_IN -> "Weight In"
                                                    AppSection.MY_SCANS -> "My Scans"
                                                    AppSection.MY_PERSONS -> "My Persons"
                                                    AppSection.ADD_TAG -> "Add Tag"
                                                    AppSection.DOB -> "DOB"
                                                    AppSection.GROUPS -> "Groups"
                                                    AppSection.SETTINGS -> "Settings"
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 18.sp,
                                                color = Primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            // WiFi/scanner status icon — shown next to GPS/SIG
                                            if (selectedSection == AppSection.VACCINATION) {
                                                val scannerActive = isScannerArmedAndReady(
                                                    status = serialStatusState.value,
                                                    isArmed = continuousScanState.value
                                                )
                                                Icon(
                                                    imageVector = if (scannerActive) Icons.Default.Wifi else Icons.Default.WifiOff,
                                                    contentDescription = if (scannerActive) "Scanning Active" else "Scanner Standby",
                                                    modifier = Modifier.size(26.dp).padding(end = 8.dp),
                                                    tint = if (scannerActive) Color(0xFF2E7D32) else Color(0xFFC62828)
                                                )
                                            }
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
                                                onClick = { selectedSection = AppSection.SETTINGS },
                                                modifier = Modifier.size(40.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Settings,
                                                    contentDescription = "Settings",
                                                    tint = Color(0xFF424242),
                                                    modifier = Modifier.size(24.dp)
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
                        }

                        // ── OTA Update Banner ──────────────────────────────────────────────────
                        val pendingUpdate = updateInfo.value
                        if (pendingUpdate != null) {
                            val downloading = updateDownloading.value
                            val progress = updateDownloadProgress.value
                            Surface(
                                color = Color(0xFF1565C0),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Update available — v${pendingUpdate.versionName}",
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = when {
                                                downloading -> "Downloading… $progress%"
                                                pendingUpdate.alreadyAttempted -> "Previous install did not complete"
                                                else -> "Preparing download…"
                                            },
                                            color = Color(0xFFBBDEFB),
                                            fontSize = 12.sp
                                        )
                                    }           // Column

                                    // Show a Retry button when the previous install attempt
                                    // failed (alreadyAttempted) and we are not currently
                                    // downloading — tapping it starts the download manually.
                                    if (pendingUpdate.alreadyAttempted && !downloading) {
                                        androidx.compose.material3.TextButton(
                                            onClick = {
                                                mainScope.launch {
                                                    updateDownloading.value = true
                                                    OtaUpdateManager.downloadAndInstall(
                                                        context     = context,
                                                        downloadUrl = pendingUpdate.downloadUrl,
                                                        onProgress  = { pct -> updateDownloadProgress.value = pct }
                                                    )
                                                    updateDownloading.value = false
                                                    updateInfo.value = null
                                                }
                                            }
                                        ) {
                                            Text(
                                                text = "Retry",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }               // Row
                            }                   // Surface
                        }                       // if (pendingUpdate != null)
                        // ── End OTA Update Banner ──────────────────────────────────────────────

                        // Scanner must ONLY be active when:
                        //   1. The user is on the scan screen (VACCINATION), AND
                        //   2. No tag-entry dialog is open (pendingAddTagId == null), AND
                        //   3. No edit dialog is open (editingTag == null), AND
                        //   4. No manual-add dialog is open
                        val dialogOpen = pendingAddTagId.value != null || editingTag != null || showManualAddDialog
                        LaunchedEffect(selectedSection, dialogOpen) {
                            val activity = context as? MainActivity
                            activity?.currentSectionForLocation = selectedSection
                            if (selectedSection == AppSection.VACCINATION && !dialogOpen) {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                    activity?.startLocationUpdates()
                                }
                                activity?.startContinuousScan()
                            } else {
                                // Stop scanning on every other screen AND whenever any dialog is open
                                if (selectedSection != AppSection.VACCINATION) {
                                    activity?.stopLocationUpdates()
                                }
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
                                    onOpenMyPersons = { selectedSection = AppSection.MY_PERSONS },
                                    onStart = { functions ->
                                        pendingFunctions = functions
                                        addingFunctionToSession = false
                                        selectedSection = AppSection.FARM_SELECTION
                                    },
                                    onOpenMyScans = { selectedSection = AppSection.MY_SCANS },
                                    isAddingToSession = addingFunctionToSession,
                                    currentActiveFunctions = activeFunctions,
                                    onAddToExistingSession = { newFunctions ->
                                        if (AppSection.VACCINATION in newFunctions && AppSection.VACCINATION !in activeFunctions) {
                                            activeFunctions = activeFunctions + newFunctions
                                            addingFunctionToSession = false
                                            selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                        } else {
                                            activeFunctions = activeFunctions + newFunctions
                                            addingFunctionToSession = false
                                            selectedSection = AppSection.VACCINATION
                                        }
                                    },
                                    onSelectionChanged = { homeSelectedFunctions.value = it }
                                )
                                AppSection.FARM_SELECTION -> FarmSelectionScreen(
                                    onConfirm = { farmSelection ->
                                        selectedPersonId.value   = farmSelection.personId
                                        selectedBunrId.value     = farmSelection.bunrId
                                        selectedPersonName.value = farmSelection.personName
                                        selectedFarmName.value   = farmSelection.farmName ?: farmSelection.bunrName
                                        android.util.Log.d(
                                            "ScannerBulkScan",
                                            "Farm assignment: person_id=${farmSelection.personId} bunr_id=${farmSelection.bunrId} (${farmSelection.personName} / ${farmSelection.bunrName})"
                                        )
                                        activeFunctions = pendingFunctions
                                        if (AppSection.VACCINATION in pendingFunctions) {
                                            selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                        } else {
                                            selectedSection = AppSection.VACCINATION
                                        }
                                    },
                                    onSkip = {
                                        selectedPersonId.value   = null
                                        selectedBunrId.value     = null
                                        selectedPersonName.value = null
                                        selectedFarmName.value   = null
                                        activeFunctions = pendingFunctions
                                        if (AppSection.VACCINATION in pendingFunctions) {
                                            selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                        } else {
                                            selectedSection = AppSection.VACCINATION
                                        }
                                    }
                                )
                                AppSection.MEDICINE_TYPE_SELECTION -> MedicineTypeSelectionScreen(
                                    onTypeSelected = { type ->
                                        selectedMedicineTypeId.value   = type.id
                                        selectedMedicineTypeName.value = type.name
                                        selectedSection = AppSection.VACCINE_SELECTION
                                    }
                                )
                                AppSection.VACCINE_SELECTION -> VaccineSelectionScreen(
                                    medicineTypeId   = selectedMedicineTypeId.value,
                                    medicineTypeName = selectedMedicineTypeName.value,
                                    onNext = { medicines ->
                                        selectedMedicines.value = medicines
                                        selectedVaccine.value = medicines.joinToString(", ") { it.name }
                                        selectedSection = AppSection.VACCINATION
                                    }
                                )
                                AppSection.VACCINATION -> ScanScreen(
                                    selectedVaccine = selectedVaccine.value,
                                    activeModes = activeFunctions
                                        .filter { it != AppSection.VACCINATION }
                                        .mapNotNull { section ->
                                            when (section) {
                                                AppSection.WEIGHT_IN -> "Weight In"
                                                AppSection.ADD_TAG -> "Add Tag"
                                                AppSection.DOB -> "DOB"
                                                AppSection.GROUPS -> "Groups"
                                                else -> null
                                            }
                                        },
                                    scannedTags = scannedTags,
                                    onDeleteTag = { tagId ->
                                        scannedTags.removeAll { it.id == tagId }
                                    },
                                    onEditTag = { tag -> editingTag = tag },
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
                                    onTriggerScan = { rfidSerial.triggerScan() },
                                    onRemoveFunction = { label ->
                                        val vaccLabel = selectedVaccine.value
                                        if (label == vaccLabel) {
                                            selectedVaccine.value = ""
                                            selectedMedicines.value = emptyList()
                                            activeFunctions = activeFunctions - AppSection.VACCINATION
                                        } else when (label) {
                                            "Weight In" -> activeFunctions = activeFunctions - AppSection.WEIGHT_IN
                                            "Add Tag"   -> activeFunctions = activeFunctions - AppSection.ADD_TAG
                                            "DOB"       -> activeFunctions = activeFunctions - AppSection.DOB
                                            "Groups"    -> activeFunctions = activeFunctions - AppSection.GROUPS
                                        }
                                        if (activeFunctions.isEmpty()) {
                                            selectedSection = AppSection.HOME
                                            selectedPersonId.value   = null
                                            selectedBunrId.value     = null
                                            selectedPersonName.value = null
                                            selectedFarmName.value   = null
                                        }
                                    },
                                    onAddFunction = {
                                        addingFunctionToSession = true
                                        selectedSection = AppSection.HOME
                                    },
                                    showMarkBar = AppSection.GROUPS in activeFunctions,
                                    currentMarkNumber = currentMarkNumber.value,
                                    currentMarkName = currentMarkName.value,
                                    onPreviousMark = {
                                        val n = (currentMarkNumber.value - 1).coerceAtLeast(1)
                                        currentMarkNumber.value = n
                                        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            currentMarkName.value = scanDb.getMarkName(n)
                                        }
                                    },
                                    onNextMark = {
                                        val n = currentMarkNumber.value + 1
                                        currentMarkNumber.value = n
                                        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            currentMarkName.value = scanDb.getMarkName(n)
                                        }
                                    },
                                    onRenameMark = { newName ->
                                        currentMarkName.value = newName
                                        val n = currentMarkNumber.value
                                        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                            scanDb.setMarkName(n, newName)
                                        }
                                    }
                                )
                                AppSection.WEIGHT_IN -> WeightInScreen()
                                AppSection.ADD_TAG -> { /* routes through VACCINATION */ }
                                AppSection.DOB -> { /* routes through VACCINATION */ }
                                AppSection.GROUPS -> { /* routes through VACCINATION */ }
                                AppSection.MY_SCANS -> MyScansScreen(
                                    allScans = allScansFlat,
                                    animals = animalsForDisplay,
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
                                AppSection.MY_PERSONS -> MyPersonsScreen()
                                AppSection.SETTINGS -> SettingsScreen(
                                    currentTone = -1,
                                    onToneSelected = {},
                                    updateInfo = updateInfo.value
                                )
                            }
                        }
                    }

                    // Edit tag dialog — always shows both fields for editing
                    editingTag?.let { tagToEdit ->
                        AddTagDialog(
                            prefillVisualNumber = tagToEdit.visualTagNumber ?: "",
                            prefillWeight = tagToEdit.weight,
                            prefillSex = tagToEdit.sex,
                            prefillDob = tagToEdit.dob,
                            prefillPregnant = tagToEdit.isPregnant,
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant ->
                                // Stamp a new timestamp so the buffer table entry reflects
                                // when the data was updated, not when it was first scanned.
                                val editedAt = System.currentTimeMillis()
                                val idx = scannedTags.indexOfFirst { it.id == tagToEdit.id }
                                val updatedTag = if (idx >= 0) {
                                    val t = scannedTags[idx].copy(
                                        timestamp = editedAt,
                                        visualTagNumber = visualTagNumber,
                                        weight = weight,
                                        sex = sex,
                                        dob = dob,
                                        isPregnant = isPregnant,
                                        syncStatus = SyncStatus.PENDING
                                    )
                                    scannedTags[idx] = t
                                    t
                                } else tagToEdit.copy(
                                    timestamp = editedAt,
                                    visualTagNumber = visualTagNumber,
                                    weight = weight,
                                    sex = sex,
                                    dob = dob,
                                    isPregnant = isPregnant,
                                    syncStatus = SyncStatus.PENDING
                                )
                                if (::scanDb.isInitialized) {
                                    scanDb.updateScan(updatedTag)
                                    refreshSavedSessions()
                                }
                                syncTagImmediately(updatedTag)
                                editingTag = null
                            },
                            onDismiss = { editingTag = null }
                        )
                    }

                    // Add Tag / Weight dialog — shown after scan when either mode is active
                    val pendingAddId = pendingAddTagId.value
                    val pendingAddTag = if (pendingAddId != null) scannedTags.find { it.id == pendingAddId } else null

                    if (pendingAddTag != null) {
                        AddTagDialog(
                            prefillVisualNumber = pendingAddTag.visualTagNumber ?: "",
                            prefillWeight       = pendingAddTag.weight,
                            prefillSex          = pendingAddTag.sex,
                            prefillDob          = pendingAddTag.dob,
                            prefillPregnant     = pendingAddTag.isPregnant,
                            activeWeight = AppSection.WEIGHT_IN in activeFunctions,
                            activeDob    = AppSection.DOB in activeFunctions,
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant ->
                                val idx = scannedTags.indexOfFirst { it.id == pendingAddId }
                                val finalTag = if (idx >= 0) {
                                    val t = scannedTags[idx].copy(visualTagNumber = visualTagNumber, weight = weight, sex = sex, dob = dob, isPregnant = isPregnant)
                                    scannedTags[idx] = t
                                    t
                                } else pendingAddTag.copy(visualTagNumber = visualTagNumber, weight = weight, sex = sex, dob = dob, isPregnant = isPregnant)
                                syncTagImmediately(finalTag)
                                pendingAddTagId.value = null
                            },
                            onDismiss = {
                                scannedTags.removeAll { it.id == pendingAddId }
                                pendingAddTagId.value = null
                            }
                        )
                    }

                    if (showManualAddDialog) {
                        val curLat = latestLocation.value?.latitude ?: manualLocation.value?.first
                        val curLng = latestLocation.value?.longitude ?: manualLocation.value?.second
                        AddTagDialog(
                            activeWeight = AppSection.WEIGHT_IN in activeFunctions,
                            activeDob    = AppSection.DOB in activeFunctions,
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant ->
                                val tagId = visualTagNumber ?: UUID.randomUUID().toString()
                                val newId = UUID.randomUUID().toString()
                                val newTag = ScannedTag(
                                    id = newId,
                                    tagId = tagId,
                                    latitude = curLat,
                                    longitude = curLng,
                                    weight = weight,
                                    visualTagNumber = visualTagNumber,
                                    sex = sex,
                                    dob = dob,
                                    isPregnant = isPregnant,
                                    markNumber = currentMarkNumber.value,
                                    markName = if (groupsActive.value) currentMarkName.value else null
                                )
                                scannedTags.add(0, newTag)
                                syncTagImmediately(newTag)
                                showManualAddDialog = false
                            },
                            onDismiss = { showManualAddDialog = false }
                        )
                    }

                    var showQrAuthScreen by remember { mutableStateOf(false) }

                    if (showLoginScreen) {
                        if (showQrAuthScreen) {
                            QrAuthScreen(
                                sessionManager = sessionManager,
                                onLoginSuccess = {
                                    showQrAuthScreen = false
                                    userLoggedIn = true
                                    showLoginScreen = false
                                },
                                onBack = { showQrAuthScreen = false },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        } else if (userLoggedIn) {
                            ProfileScreen(
                                sessionManager = sessionManager,
                                onDismiss = {
                                    val stillLoggedIn = sessionManager.isLoggedIn()
                                    userLoggedIn = stillLoggedIn
                                    showLoginScreen = !stillLoggedIn
                                },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        } else {
                            LoginScreen(
                                sessionManager = sessionManager,
                                onDismiss = {
                                    if (sessionManager.isLoggedIn()) {
                                        userLoggedIn = true
                                        showLoginScreen = false
                                    }
                                },
                                onKeepBarsHidden = { reApplySystemBarVisibility() },
                                onQrLogin = { showQrAuthScreen = true }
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
        // If on home screen with an active session, snap back to scan screen first
        if (currentSection.value == AppSection.HOME && scannedTags.isNotEmpty()) {
            currentSection.value = AppSection.VACCINATION
            startContinuousScan()
            return
        }
        // Hardware trigger is a no-op on any screen other than the scan screen
        if (currentSection.value != AppSection.VACCINATION) return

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

    /** Loads all sessions, the combined flat scan list, and the animals list for My Scans. */
    fun refreshSavedSessions() {
        if (::scanDb.isInitialized) {
            savedSessionsForDisplay.clear()
            savedSessionsForDisplay.addAll(scanDb.getAllSessionsNewestFirst())
            allScansFlat.clear()
            allScansFlat.addAll(scanDb.getAllScansFlat())
            animalsForDisplay.clear()
            animalsForDisplay.addAll(scanDb.getAllAnimals())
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
        // Only restart scanning if on the scan screen AND no dialog is waiting for user input
        if (currentSectionForLocation == AppSection.VACCINATION && pendingAddTagId.value == null) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates()
            }
            startContinuousScan()
        }
    }

    override fun onDestroy() {
        syncRetryJob?.cancel()
        syncRetryJob = null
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
        if (vibrator != null && vibrator.hasVibrator()) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(150)
                }
            } catch (_: Exception) { }
        }
        playScanTone()
    }

    private fun playScanTone() { /* sound removed */ }

    private fun updateNetworkState() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val connected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = cm.activeNetwork ?: run {
                isNetworkConnected.value = false
                lastUpdateCheckWasOffline = true
                return
            }
            val caps = cm.getNetworkCapabilities(network) ?: run {
                isNetworkConnected.value = false
                lastUpdateCheckWasOffline = true
                return
            }
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } else {
            @Suppress("DEPRECATION")
            (cm.activeNetworkInfo?.isConnected == true)
        }
        val wasOffline = !isNetworkConnected.value
        isNetworkConnected.value = connected
        // Retry pending scans when coming back online
        if (connected && (wasOffline || lastUpdateCheckWasOffline)) {
            lastUpdateCheckWasOffline = false
            lifecycleScope.launch { retrySyncPendingTags() }
        }
        if (!connected) lastUpdateCheckWasOffline = true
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

    /**
     * Saves [tag] to the local DB (creating a session if needed) and immediately
     * uploads it to the buffer table via the bulk-scan API.
     * Safe to call multiple times for the same tag (DB uses REPLACE, API is idempotent per run).
     */
    private fun syncTagImmediately(tag: ScannedTag) {
        // Everything runs inside a single lifecycleScope coroutine so the payload is built
        // BEFORE the DB insert — guaranteeing the retry loop always has something to re-send.
        lifecycleScope.launch {
            fun updateStatus(newStatus: SyncStatus) {
                val idx = scannedTags.indexOfFirst { it.id == tag.id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                Log.d(TAG_LOCATION, "syncTagImmediately: status=$newStatus tag=${tag.tagId}")
            }
            try {
                val (fingerprint, fingerprintHash) = DeviceFingerprint.get(this@MainActivity)
                val userId = vet.buffalo.scanner.auth.SessionManager(this@MainActivity).getProfile()?.id
                val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val scannedAtStr = isoFmt.format(java.util.Date(tag.timestamp))

                val measurements: List<vet.buffalo.scanner.api.MeasurementEntry>? =
                    tag.weight?.let { w ->
                        listOf(
                            vet.buffalo.scanner.api.MeasurementEntry(
                                measurementDate = dateFmt.format(java.util.Date(tag.timestamp)),
                                value           = w
                            )
                        )
                    }

                val firstMedicineId = selectedMedicines.value.firstOrNull()?.id
                val packageUuidB64: String? = firstMedicineId?.let {
                    android.util.Base64.encodeToString(it.toString().toByteArray(), android.util.Base64.NO_WRAP)
                }

                val vaccines: List<vet.buffalo.scanner.api.VaccineEntry>? =
                    selectedMedicines.value.takeIf { it.isNotEmpty() }?.map { medicine ->
                        vet.buffalo.scanner.api.VaccineEntry(
                            medicineId             = medicine.id,
                            medicineName           = medicine.name,
                            medicinePackageUuidB64 = android.util.Base64.encodeToString(
                                medicine.id.toString().toByteArray(), android.util.Base64.NO_WRAP
                            ),
                            administeredByPersonId = userId,
                            dateOfDose             = scannedAtStr
                        )
                    }

                val visualTagNumber = tag.visualTagNumber?.ifBlank { null }
                val sessionPersonId = selectedPersonId.value
                val sessionBunrId = selectedBunrId.value
                // Only include the group/mark when the Groups function is explicitly active.
                // When groups are off, send null so the server knows no group was assigned.
                val tagMark: String? = if (groupsActive.value) (tag.markName ?: "Group ${tag.markNumber}") else null

                val tagJsonString: String? =
                    if (measurements != null || vaccines != null || visualTagNumber != null || tag.sex != null || tag.dob != null
                        || sessionPersonId != null || sessionBunrId != null || groupsActive.value) {
                        com.google.gson.GsonBuilder()
                            .serializeNulls()
                            .create()
                            .toJson(
                                vet.buffalo.scanner.api.TagJsonData(
                                    visualTagNumber = visualTagNumber,
                                    sex             = tag.sex,
                                    dateOfBirth     = tag.dob,
                                    measurements    = measurements,
                                    vaccines        = vaccines,
                                    personId        = sessionPersonId,
                                    bunrId          = sessionBunrId,
                                    mark            = tagMark
                                )
                            )
                    } else null

                val bulkTag = vet.buffalo.scanner.api.BulkScanTag(
                    userId                   = userId,
                    tagNumber                = normalizeTagNumber(tag.tagId),
                    scannedAt                = scannedAtStr,
                    synced                   = false,
                    // Server requires float (not null) — fall back to 0.0 when GPS has no fix
                    latitude                 = tag.latitude ?: 0.0,
                    longitude                = tag.longitude ?: 0.0,
                    fingerprint              = fingerprint,
                    fingerprintHash          = fingerprintHash,
                    medicinePackageUuidB64   = packageUuidB64,
                    json                     = tagJsonString,
                    personId                 = sessionPersonId,
                    bunrId                   = sessionBunrId
                )

                // Build payload before DB write — this way it is ALWAYS stored alongside the scan
                // row so the retry loop can re-send the tag even if the first upload fails.
                val cachedPayload = retryGson.toJson(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )

                // ── 1. Local DB — insert scan WITH payload in one IO block ─────────────
                if (::scanDb.isInitialized) {
                    // Resolve (or create) session on the Main thread so state update is safe
                    val sessId = activeSessionId.value ?: run {
                        val name = java.text.SimpleDateFormat("'Session' d MMM yyyy, h:mm a", java.util.Locale.getDefault())
                            .format(java.util.Date())
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            scanDb.createSession(name, vaccineName = selectedVaccine.value.ifBlank { null })
                        }.also { activeSessionId.value = it }
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        try {
                            // insertScan now stores cachedPayload atomically — retry loop can
                            // re-send this tag immediately if this upload attempt fails.
                            scanDb.insertScan(
                                sessionId     = sessId,
                                scan          = tag,
                                vaccineName   = selectedVaccine.value.ifBlank { null },
                                cachedPayload = cachedPayload,
                                markNumber    = tag.markNumber
                            )
                            scanDb.upsertRfidTag(
                                tagId           = tag.tagId,
                                visualTagNumber = tag.visualTagNumber,
                                weight          = tag.weight,
                                timestamp       = tag.timestamp
                            )
                        } catch (e: Exception) {
                            Log.e(TAG_LOCATION, "syncTagImmediately: DB write failed for tag=${tag.tagId}", e)
                        }
                    }
                    refreshSavedSessions()
                }

                // ── 2. Upload to API ──────────────────────────────────────────────────
                Log.d(
                    TAG_LOCATION,
                    "bulkScan tag=${bulkTag.tagNumber} person_id=${bulkTag.personId} bunr_id=${bulkTag.bunrId} jsonChars=${bulkTag.json?.length ?: 0}"
                )
                val resp = vet.buffalo.scanner.api.authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )
                if (resp.isSuccessful) {
                    Log.d(TAG_LOCATION, "syncTagImmediately: ✓ ${resp.code()} for tag=${tag.tagId}")
                    updateStatus(SyncStatus.SYNCED)
                    if (::scanDb.isInitialized) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            scanDb.updateSyncStatus(tag.id, SyncStatus.SYNCED)
                        }
                    }
                } else {
                    val errorBody = try { resp.errorBody()?.string() } catch (_: Exception) { null } ?: "(empty)"
                    Log.e(TAG_LOCATION, "syncTagImmediately: ✗ HTTP ${resp.code()} for tag=${tag.tagId} body=$errorBody")
                    updateStatus(SyncStatus.FAILED)
                    if (::scanDb.isInitialized) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            scanDb.updateSyncStatus(tag.id, SyncStatus.FAILED)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG_LOCATION, "syncTagImmediately: exception for tag=${tag.tagId}", e)
                updateStatus(SyncStatus.FAILED)
                if (::scanDb.isInitialized) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        scanDb.updateSyncStatus(tag.id, SyncStatus.FAILED)
                    }
                }
            }
        }
    }

    // ── Background sync retry loop ────────────────────────────────────────────

    /**
     * Starts a coroutine that retries all PENDING/FAILED scans every 30 seconds.
     * Cancelled in onDestroy(). Safe to call multiple times — cancels the old job first.
     */
    fun startSyncRetryLoop() {
        syncRetryJob?.cancel()
        syncRetryJob = lifecycleScope.launch {
            while (true) {
                kotlinx.coroutines.delay(30_000L)
                if (isNetworkConnected.value) {
                    retrySyncPendingTags()
                }
            }
        }
    }

    /**
     * Reads every PENDING or FAILED scan from the local DB that has a cached payload
     * and re-sends them all in a single bulk request.
     *
     * Each cached payload is a BulkScanRequest with one tag. We unwrap all of them,
     * merge into one BulkScanRequest with N tags, and fire a single API call.
     * This is far more efficient than N individual requests when recovering from offline.
     *
     * Chunked at 200 tags per request to stay within server/memory limits.
     */
    private suspend fun retrySyncPendingTags() {
        if (!::scanDb.isInitialized) return
        val pending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            scanDb.getPendingScans()
        }
        if (pending.isEmpty()) return
        Log.d(TAG_LOCATION, "retrySyncPendingTags: ${pending.size} pending scan(s) — sending as bulk")

        // Unwrap each cached payload (each is a single-tag BulkScanRequest) into a flat list.
        // Skip any that fail to deserialise — corrupted rows should not block the rest.
        data class TagWithId(val scanId: String, val tag: vet.buffalo.scanner.api.BulkScanTag)
        val allTags = mutableListOf<TagWithId>()
        for (p in pending) {
            try {
                val raw = retryGson.fromJson(p.cachedPayload, vet.buffalo.scanner.api.BulkScanRequest::class.java)
                raw.tags.forEach { t ->
                    allTags.add(TagWithId(
                        scanId = p.id,
                        tag    = t.copy(
                            tagNumber = normalizeTagNumber(t.tagNumber),
                            latitude  = t.latitude  ?: 0.0,
                            longitude = t.longitude ?: 0.0
                        )
                    ))
                }
            } catch (e: Exception) {
                Log.e(TAG_LOCATION, "retrySyncPendingTags: failed to parse payload for scan=${p.id} — skipping", e)
            }
        }
        if (allTags.isEmpty()) return

        // Send in small chunks. On a server error (5xx) fall back to one-at-a-time so a single
        // bad tag cannot block all the good ones from syncing.
        var anySucceeded = false
        val chunkSize = 30

        suspend fun markSynced(ids: List<String>) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ids.forEach { id -> scanDb.updateSyncStatus(id, SyncStatus.SYNCED) }
            }
            ids.forEach { id ->
                val idx = scannedTags.indexOfFirst { it.id == id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = SyncStatus.SYNCED)
            }
            anySucceeded = true
        }

        suspend fun markFailed(ids: List<String>) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ids.forEach { id -> scanDb.updateSyncStatus(id, SyncStatus.FAILED) }
            }
        }

        // Sends a single TagWithId to the server, returns true on success.
        suspend fun sendOne(item: TagWithId): Boolean {
            return try {
                val resp = vet.buffalo.scanner.api.authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(item.tag))
                )
                if (resp.isSuccessful) {
                    markSynced(listOf(item.scanId))
                    Log.d(TAG_LOCATION, "retrySyncPendingTags: ✓ individual tag=${item.tag.tagNumber}")
                    true
                } else {
                    markFailed(listOf(item.scanId))
                    Log.w(TAG_LOCATION, "retrySyncPendingTags: ✗ HTTP ${resp.code()} individual tag=${item.tag.tagNumber}")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG_LOCATION, "retrySyncPendingTags: exception for individual tag=${item.tag.tagNumber}", e)
                false
            }
        }

        allTags.chunked(chunkSize).forEach { chunk ->
            val ids  = chunk.map { it.scanId }
            val tags = chunk.map { it.tag }
            try {
                Log.d(TAG_LOCATION, "retrySyncPendingTags: sending chunk of ${tags.size} tag(s)")
                val resp = vet.buffalo.scanner.api.authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = tags)
                )
                when {
                    resp.isSuccessful -> {
                        Log.d(TAG_LOCATION, "retrySyncPendingTags: ✓ chunk of ${tags.size} synced")
                        markSynced(ids)
                    }
                    resp.code() in 500..599 -> {
                        // Server error — one bad tag may be crashing the batch.
                        // Fall back to individual sends so good tags still sync.
                        Log.w(TAG_LOCATION, "retrySyncPendingTags: ✗ HTTP ${resp.code()} chunk of ${tags.size} — retrying one-by-one")
                        chunk.forEach { item -> sendOne(item) }
                    }
                    else -> {
                        Log.w(TAG_LOCATION, "retrySyncPendingTags: ✗ HTTP ${resp.code()} for chunk of ${tags.size}")
                        markFailed(ids)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG_LOCATION, "retrySyncPendingTags: exception sending chunk of ${tags.size}", e)
            }
        }
        if (anySucceeded) refreshSavedSessions()
    }

    /**
     * Normalises a raw tag string from any scanner source into a clean, server-safe tag number.
     *
     * FDX-B (ISO 11785) tags are always 15 decimal digits: 3-digit country code + 12-digit
     * individual number. Some readers append a letter (e.g. 'B', 'C', 'G') as a format/check
     * indicator, and some output 16 digits (an extra leading zero on the individual number or a
     * trailing check digit). This function handles all observed variants:
     *
     *  - Strips all non-digit characters first (removes letter suffixes / spaces).
     *  - 15 digits → returned as-is (correct FDX-B format).
     *  - 16 digits → drop the trailing digit when the number doesn't start with 0;
     *                drop the leading digit when it starts with 0 (extra leading zero).
     *  - Other lengths → return the digits-only string (best effort). Falls back to
     *    alphanumeric (no spaces) only when the raw input contains zero digit characters
     *    (e.g. a purely manual/visual tag ID).
     */
    private fun normalizeTagNumber(raw: String): String {
        val digitsOnly = raw.filter { it.isDigit() }
        return when (digitsOnly.length) {
            15   -> digitsOnly
            16   -> {
                val fixed = if (digitsOnly.startsWith("0")) digitsOnly.drop(1) else digitsOnly.dropLast(1)
                Log.d("Scanner", "normalizeTagNumber: 16→15 '$digitsOnly' → '$fixed'")
                fixed
            }
            else -> {
                if (digitsOnly.isNotEmpty()) {
                    Log.d("Scanner", "normalizeTagNumber: non-standard digit count (${digitsOnly.length}) → '$digitsOnly'")
                    digitsOnly
                } else {
                    raw.filter { it.isLetterOrDigit() || it == '-' }
                }
            }
        }
    }

    private fun addTag(tagId: String) {
        if (currentSection.value != AppSection.VACCINATION) return

        var t: String = normalizeTagNumber(tagId)
        if (t.isBlank()) return
        if (t.length < 6) {
            Log.w("Scanner", "addTag: dropped noise tag '$t' (len=${t.length})")
            return
        }

        if (pendingAddTagId.value != null) {
            Toast.makeText(this, "Finish the current entry first", Toast.LENGTH_SHORT).show()
            return
        }

        // Re-scan: if tag already in this session, move it to the top for review
        val existingIdx = scannedTags.indexOfFirst { it.tagId == t }
        if (existingIdx >= 0) {
            val existing = scannedTags.removeAt(existingIdx)
            scannedTags.add(0, existing)
            vibrateOnScan()
            if ((addTagModeActive.value || weightInActive.value) && pendingAddTagId.value == null) {
                pendingAddTagId.value = existing.id
            }
            Toast.makeText(this, "Re-scanned — tap to update", Toast.LENGTH_SHORT).show()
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
        if (!hasPermission) {
            Log.w(TAG_LOCATION, "addTag: skipping location — permission denied")
        }

        // ── 2. Look up previous data for this tag (cross-session) ────────────
        // Wrapped in try-catch: if the rfid_tags table doesn't exist or throws for any
        // reason, we fall back to treating it as a brand-new tag and continue normally.
        val knownTag = if (::scanDb.isInitialized) {
            try { scanDb.findRfidTag(t) } catch (e: Exception) {
                Log.e(TAG_LOCATION, "addTag: rfid_tags lookup failed — treating as new tag", e)
                null
            }
        } else null

        val newTag = if (knownTag != null) {
            Log.d(TAG_LOCATION, "addTag: tag=$t found in master registry — pre-filling previous data and syncing immediately")
            // Only carry weight / visual tag into the new scan when the matching capture mode
            // is active. In vaccinate-only mode those fields are irrelevant for this scan;
            // sending stale data to the API (or letting it overwrite the registry) would be wrong.
            ScannedTag(
                id = id,
                tagId = t,
                latitude = lat,
                longitude = lng,
                weight = if (weightInActive.value) knownTag.weight else null,
                visualTagNumber = if (addTagModeActive.value) knownTag.visualTagNumber else null,
                markNumber = currentMarkNumber.value,
                markName = if (groupsActive.value) currentMarkName.value else null
            )
        } else {
            ScannedTag(
                id = id,
                tagId = t,
                latitude = lat,
                longitude = lng,
                markNumber = currentMarkNumber.value,
                markName = if (groupsActive.value) currentMarkName.value else null
            )
        }

        scannedTags.add(0, newTag)

        // Every scan — whether new or previously seen — goes through the same flow.
        // WeightIn/AddTag dialogs still trigger normally; regular scans sync immediately.
        when {
            (addTagModeActive.value || weightInActive.value) && pendingAddTagId.value == null -> {
                pendingAddTagId.value = newTag.id
            }
            else -> {
                syncTagImmediately(newTag)
            }
        }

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
                        val refreshed = scannedTags[idx].copy(latitude = location.latitude, longitude = location.longitude)
                        scannedTags[idx] = refreshed
                        // Update local DB with better GPS — no extra API call
                        if (::scanDb.isInitialized && activeSessionId.value != null) {
                            scanDb.updateScan(refreshed)
                            refreshSavedSessions()
                        }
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
    onOpenMyPersons: () -> Unit = {},
    isAddingToSession: Boolean = false,
    currentActiveFunctions: Set<AppSection> = emptySet(),
    onAddToExistingSession: (Set<AppSection>) -> Unit = {},
    onSelectionChanged: (Set<AppSection>) -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var selected by remember { mutableStateOf(setOf<AppSection>()) }

    LaunchedEffect(isAddingToSession) { selected = setOf(); onSelectionChanged(setOf()) }
    LaunchedEffect(selected) { onSelectionChanged(selected) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE9E9E9))
    ) {
      Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {

        if (isAddingToSession) {
            Text(
                "Select a function to add",
                color = Color(0xFF424242),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val vaccDisabled = isAddingToSession && AppSection.VACCINATION in currentActiveFunctions
            HomeFunctionCard(
                title = "Vaccinate",
                icon = Icons.Default.Vaccines,
                selected = AppSection.VACCINATION in selected,
                onToggle = {
                    if (!vaccDisabled) selected = if (AppSection.VACCINATION in selected)
                        selected - AppSection.VACCINATION else selected + AppSection.VACCINATION
                },
                enabled = !vaccDisabled,
                modifier = Modifier.weight(1f)
            )
            val weightDisabled = isAddingToSession && AppSection.WEIGHT_IN in currentActiveFunctions
            HomeFunctionCard(
                title = "Weight In",
                icon = Icons.Default.MonitorWeight,
                selected = AppSection.WEIGHT_IN in selected,
                onToggle = {
                    if (!weightDisabled) selected = if (AppSection.WEIGHT_IN in selected)
                        selected - AppSection.WEIGHT_IN else selected + AppSection.WEIGHT_IN
                },
                enabled = !weightDisabled,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val addTagDisabled = isAddingToSession && AppSection.ADD_TAG in currentActiveFunctions
            HomeFunctionCard(
                title = "Add Tag",
                icon = Icons.Default.NoteAdd,
                selected = AppSection.ADD_TAG in selected,
                onToggle = {
                    if (!addTagDisabled) selected = if (AppSection.ADD_TAG in selected)
                        selected - AppSection.ADD_TAG else selected + AppSection.ADD_TAG
                },
                enabled = !addTagDisabled,
                modifier = Modifier.weight(1f)
            )
            val dobDisabled = isAddingToSession && AppSection.DOB in currentActiveFunctions
            HomeFunctionCard(
                title = "DOB",
                icon = Icons.Default.AccessTime,
                selected = AppSection.DOB in selected,
                onToggle = {
                    if (!dobDisabled) selected = if (AppSection.DOB in selected)
                        selected - AppSection.DOB else selected + AppSection.DOB
                },
                enabled = !dobDisabled,
                modifier = Modifier.weight(1f)
            )
        }

        // Row: Groups | My Scans
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val groupsDisabled = isAddingToSession && AppSection.GROUPS in currentActiveFunctions
            HomeFunctionCard(
                title = "Groups",
                icon = Icons.Default.Category,
                selected = AppSection.GROUPS in selected,
                onToggle = {
                    if (!groupsDisabled) selected = if (AppSection.GROUPS in selected)
                        selected - AppSection.GROUPS else selected + AppSection.GROUPS
                },
                enabled = !groupsDisabled,
                modifier = Modifier.weight(1f)
            )
            if (!isAddingToSession) {
                Card(
                    onClick = onOpenMyScans,
                    modifier = Modifier.weight(1f).height(140.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, Primary.copy(alpha = 0.3f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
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
                                .background(Color(0xFFF3F3F3), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.List,
                                contentDescription = null,
                                tint = Primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            "My Scans",
                            color = Color.Black,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        // Row: My Persons | (empty)
        if (!isAddingToSession) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                onClick = onOpenMyPersons,
                modifier = Modifier.weight(1f).height(140.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, Primary.copy(alpha = 0.3f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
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
                            .background(Color(0xFFF3F3F3), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        "My Persons",
                        color = Color.Black,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
        }

        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = Color(0xFF9E9E9E),
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
      }

      if (isAddingToSession) {
          if (selected.isNotEmpty()) {
              Button(
                  onClick = { onAddToExistingSession(selected) },
                  modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 16.dp, vertical = 12.dp)
                      .height(52.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = Primary),
                  shape = RoundedCornerShape(10.dp)
              ) {
                  Text(
                      "Add to Session (${selected.size})",
                      color = Color.White,
                      fontWeight = FontWeight.Bold,
                      fontSize = 15.sp
                  )
              }
          }
      } else if (selected.isNotEmpty()) {
          Button(
              onClick = { onStart(selected) },
              modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 12.dp)
                  .height(52.dp),
              colors = ButtonDefaults.buttonColors(containerColor = Primary),
              shape = RoundedCornerShape(10.dp)
          ) {
              Text(
                  "Start Session",
                  color = Color.White,
                  fontWeight = FontWeight.Bold,
                  fontSize = 15.sp
              )
          }
      }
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
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onToggle,
        modifier = modifier.height(140.dp).alpha(if (enabled) 1f else 0.38f),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) Primary else Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        border = if (selected) null else BorderStroke(1.dp, Color(0xFFEEEEEE)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 6.dp else 2.dp)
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
                            if (selected) Color.White.copy(alpha = 0.20f) else Color(0xFFF3F3F3),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) Color.White else Primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = title,
                    color = if (selected) Color.White else Color.Black,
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
                        .background(Color.White.copy(alpha = 0.30f), CircleShape),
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
