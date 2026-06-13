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
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.ScanExporter
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.animalInfo.AddTagDialog
import vet.buffalo.scanner.screens.LoginScreen
import vet.buffalo.scanner.screens.ProfileScreen
import vet.buffalo.scanner.screens.MyScansScreen
import vet.buffalo.scanner.screens.MyAnimalsScreen
import vet.buffalo.scanner.screens.ScanScreen
import vet.buffalo.scanner.screens.VaccineSelectionScreen
import vet.buffalo.scanner.screens.AdministeredByScreen
import vet.buffalo.scanner.screens.MedicineTypeSelectionScreen
import vet.buffalo.scanner.screens.QrAuthScreen
import vet.buffalo.scanner.screens.SettingsScreen
import vet.buffalo.scanner.screens.WeightInScreen
import vet.buffalo.scanner.screens.FarmSelectionScreen
import vet.buffalo.scanner.screens.FarmSelection
import vet.buffalo.scanner.screens.HomeMenuScreen
import vet.buffalo.scanner.screens.TopBarStatusPill
import vet.buffalo.scanner.screens.LoadingScreen
import vet.buffalo.scanner.screens.SyncStep
import vet.buffalo.scanner.screens.SyncStepStatus
import vet.buffalo.scanner.api.toUserProfile
import vet.buffalo.scanner.DataManager.DataSyncManager
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.ScannerTheme
import vet.buffalo.scanner.update.OtaUpdateManager
import vet.buffalo.scanner.update.UpdateResult
import vet.buffalo.scanner.connection.BleTagPeripheralController
import vet.buffalo.scanner.screens.BleScreen
import vet.buffalo.scanner.screens.WeightScreen
import androidx.activity.viewModels
import java.util.*

private const val TAG_LOCATION = "ScannerLocation"

internal fun isScannerReady(status: String): Boolean {
    val normalized = status.trim().lowercase(Locale.getDefault())
    // Only treat scanner as ready when serial port is explicitly opened.
    // This avoids false positives from texts like "Opening serial...".
    return normalized.startsWith("serial open:")
}

internal fun isScannerArmedAndReady(status: String, isArmed: Boolean): Boolean {
    return isArmed && isScannerReady(status)
}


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
    /** Trigger for scrolling ScanScreen to top. */
    private val lastScanEvent = mutableStateOf(0L)
    /** Animals loaded from the local DB (populated via future API sync). */
    private val animalsForDisplay = mutableStateListOf<vet.buffalo.scanner.data.AnimalRecord>()
    private lateinit var scanDb: ScanDatabaseHelper

    private val PREFS_SETTINGS = "scanner_settings"
    private val serialStatusState = mutableStateOf("Opening serial…")
    private val continuousScanState = mutableStateOf(false)
    private lateinit var rfidSerial: RfidSerial

    /** Live location from built-in GPS (LocationManager); used when scanning. */
    val latestLocation = mutableStateOf<Location?>(null)
    private lateinit var locationHelper: LocationHelper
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
    private var scanButtonDownKeyCode: Int? = null
    private var lastUpdateCheckWasOffline = false
    /** Guards against retrySyncPendingTags firing during the initial startup burst.
     *  Also mirrored on scanSyncManager.startupCompleted so the retry loop respects it. */
    private var startupCompleted = false
    /**
     * Scan UUIDs that were detected as re-scans (duplicate within the same session).
     * The background enrichment coroutine checks this set before opening the AnimalInfo
     * dialog — if the ID is present the dialog is skipped and the set entry is cleared.
     * This prevents the dialog from appearing when the user scans the same tag twice
     * quickly (second scan is caught as a duplicate before the coroutine finishes).
     */
    private val skipDialogScanIds = mutableSetOf<String>()
    private lateinit var scanSyncManager: ScanSyncManager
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
    /** True when Count mode is active — scan tags only count animals for the selected farm. */
    private val countModeActive = mutableStateOf(false)
    private val selectedCountFarmId = mutableStateOf<String?>(null)
    private val countFarmAnimals = mutableStateListOf<AnimalRecord>()
    private val countedAnimalTagIds = mutableStateOf(setOf<String>())
    /** Animals for the currently selected farm — used for RFID linking in AddTagDialog. */
    private val sessionFarmAnimals = mutableStateListOf<AnimalRecord>()
    /** The AnimalRecord resolved from the last RFID scan — passed directly as linkedAnimal to
     *  AddTagDialog so auto-fill works even when sessionFarmAnimals is not yet loaded. */
    private val pendingLinkedAnimal = mutableStateOf<AnimalRecord?>(null)
    private val countScannedTags = mutableStateListOf<ScannedTag>()

    /** True only when the Vaccinate function is active in the current scanning session. */
    private val vaccinateActive = mutableStateOf(false)
    private val selectedVaccine = mutableStateOf("")
    private val selectedDosage = mutableStateOf(1.0)
    private val selectedDosageUnit = mutableStateOf("ml")
    private val selectedMedicineDosages = mutableStateOf<List<Double>>(emptyList())
    private val administeredBy = mutableStateOf("")
    private val administeredByPersonId = mutableStateOf<Long?>(null)
    private val signedBy = mutableStateOf("")
    private val signedByPersonId = mutableStateOf<Long?>(null)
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

    /** BLE peripheral controller — broadcasts scanned tags to a connected tablet. */
    private lateinit var blePeripheral: BleTagPeripheralController
    /** Tags scanned while the BLE Scanner screen is open, shown in the list. */
    private val bleScannedTags = mutableStateListOf<String>()
    /** ViewModel that owns the Bluetooth scale (GMT-X1) connection. */
    private val weightViewModel: WeightViewModel by viewModels()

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

        locationHelper = LocationHelper(this, latestLocation, mainHandler)
        blePeripheral = BleTagPeripheralController(this)
        // Start GPS warming up on app startup (before user enters Scan screen)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            locationHelper.startLocationUpdates()
        }
        scanSyncManager = ScanSyncManager(
            context                  = this,
            lifecycleScope           = lifecycleScope,
            scannedTags              = scannedTags,
            scanDb                   = { if (::scanDb.isInitialized) scanDb else null },
            vaccinateActive          = vaccinateActive,
            selectedVaccine          = selectedVaccine,
            selectedMedicines        = selectedMedicines,
            selectedMedicineDosages  = selectedMedicineDosages,
            selectedPersonId         = selectedPersonId,
            selectedBunrId           = selectedBunrId,
            groupsActive             = groupsActive,
            activeSessionId          = activeSessionId,
            isNetworkConnected       = isNetworkConnected,
            onSessionsChanged        = { refreshSavedSessions() },
            selectedPersonName       = selectedPersonName,
            selectedFarmName         = selectedFarmName,
            getUserEmail             = { SessionManager(this).getEmail() }
        )
        scanSyncManager.startSyncRetryLoop()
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
        SessionManager(this)

        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        // Open the serial port on a background thread — `open()` writes to system
        // files and contains a Thread.sleep(300) for hardware settle time. Doing it
        // on the main thread blocked the app from drawing for ~300 ms on every
        // launch. The hardware doesn't need to be ready until the user actually
        // triggers a scan, which always happens long after this finishes.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            rfidSerial.open()
        }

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
                val weightState by weightViewModel.weightState.collectAsState()
                // Sync with class-level so dispatchKeyEvent can navigate
                var selectedSection by currentSection

                // ── Auto-navigate to Settings once scale connects ──────────
                // When the user taps a device on the WeightScreen and the GATT
                // connection is established, take them back to Settings so they
                // can see the "Scale Connected" status and live weight.
                LaunchedEffect(weightState.isConnected) {
                    if (weightState.isConnected && selectedSection == AppSection.WEIGHT_SCALE) {
                        selectedSection = AppSection.SETTINGS
                    }
                }
                // selectedVaccine / selectedMedicineId are class-level mutableStateOf — read below with .value
                var activeFunctions by remember { mutableStateOf(setOf<AppSection>()) }
                var addingFunctionToSession by remember { mutableStateOf(false) }
                val homeSelectedFunctions = remember { mutableStateOf(setOf<AppSection>()) }
                // Functions pending farm selection — set when user taps Start, consumed after farm is picked
                var pendingFunctions by remember { mutableStateOf(setOf<AppSection>()) }
                // Sync Weight In / Add Tag / DOB active states so addTag() can check them.
                // SideEffect runs every recomposition — keeps class-level flags in lockstep.
                SideEffect {
                    val inScanScreen = selectedSection == AppSection.VACCINATION
                    weightInActive.value = AppSection.WEIGHT_IN in activeFunctions && inScanScreen
                    addTagModeActive.value = AppSection.ADD_TAG in activeFunctions && inScanScreen
                    dobActive.value = AppSection.DOB in activeFunctions && inScanScreen
                    groupsActive.value = AppSection.GROUPS in activeFunctions && inScanScreen
                    vaccinateActive.value = AppSection.VACCINATION in activeFunctions && inScanScreen
                    countModeActive.value = AppSection.COUNT in activeFunctions && inScanScreen
                }
                // Declared here so they're accessible from both the ScanScreen call and the dialogs below
                var showManualAddDialog by remember { mutableStateOf(false) }
                var editingTag by remember { mutableStateOf<ScannedTag?>(null) }
                // Show login screen on startup if the user is not yet logged in
                var userLoggedIn by remember { mutableStateOf(sessionManager.isLoggedIn()) }
                var showLoginScreen by remember { mutableStateOf(!userLoggedIn) }
                var showQrAuthScreen by remember { mutableStateOf(false) }
                // Loading / sync screen — shown after login while data is being fetched
                var showLoadingScreen by remember { mutableStateOf(userLoggedIn) }
                var syncSteps by remember {
                    mutableStateOf(
                        listOf(
                            SyncStep("User Profile",       status = SyncStepStatus.PENDING),
                            SyncStep("Persons & Farms",    status = SyncStepStatus.PENDING),
                            SyncStep("Animals",            status = SyncStepStatus.PENDING),
                            SyncStep("Medicines",          status = SyncStepStatus.PENDING),
                            SyncStep("Medicine Types",     status = SyncStepStatus.PENDING)
                        )
                    )
                }
                var syncAllDone by remember { mutableStateOf(false) }

                fun updateStep(index: Int, status: SyncStepStatus, detail: String = "") {
                    syncSteps = syncSteps.toMutableList().also {
                        it[index] = it[index].copy(status = status, detail = detail)
                    }
                }

                val mainScope = androidx.compose.runtime.rememberCoroutineScope()

                // Sequenced startup: OTA check runs first (alone on the wire), then
                // data sync with visible per-step progress, then pending-scan retries unlocked.
                androidx.compose.runtime.LaunchedEffect(userLoggedIn) {
                    if (userLoggedIn) {
                        showLoadingScreen = true
                        syncAllDone = false
                        syncSteps = syncSteps.map { it.copy(status = SyncStepStatus.PENDING, detail = "") }

                        // Phase 1 — OTA version check (single lightweight GET, no competition)
                        var otaResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            OtaUpdateManager.checkForUpdate(context)
                        }

                        if (otaResult is UpdateResult.Error) {
                            Log.w("OtaUpdate", "First OTA check failed: ${(otaResult as UpdateResult.Error).message} — retrying in 5s")
                            kotlinx.coroutines.delay(5000L)
                            otaResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                OtaUpdateManager.checkForUpdate(context)
                            }
                        }

                        // Phase 2 — data sync with step-by-step progress reporting
                        val db = vet.buffalo.scanner.data.ScanDatabaseHelper(context)
                        val session = vet.buffalo.scanner.auth.SessionManager(context)

                        // Step 0 — User profile
                        updateStep(0, SyncStepStatus.IN_PROGRESS, "Fetching profile…")
                        val profileOk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.getMe()
                                if (resp.isSuccessful) {
                                    val profile = resp.body()?.toUserProfile()
                                    if (profile != null) session.saveProfile(profile)
                                    true
                                } else false
                            } catch (e: Exception) { false }
                        }
                        updateStep(0, if (profileOk) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (profileOk) "Profile loaded" else "Could not load profile")

                        // Step 1 — Persons & Farms
                        updateStep(1, SyncStepStatus.IN_PROGRESS, "Fetching persons & farms…")
                        val personCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.getUserPersons()
                                if (resp.isSuccessful) {
                                    val result = vet.buffalo.scanner.screens.parsePersons(resp.body())
                                    db.cachePersons(result.persons)
                                    db.cacheAllFarms(result.farmsByPersonId)
                                    db.setPersonsSynced(true)
                                    result.persons.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(1,
                            if (personCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (personCount >= 0) "$personCount persons synced" else "Could not load persons")

                        // Step 2 — Animals (requires farms to be cached first)
                        updateStep(2, SyncStepStatus.IN_PROGRESS, "Fetching animals…")
                        val animalCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val allFarmsMap = db.getAllCachedFarms()
                                var total = 0
                                for ((_, farms) in allFarmsMap) {
                                    for (farm in farms) {
                                        val uuid = farm.bunrUuid ?: continue
                                        try {
                                            val resp = vet.buffalo.scanner.api.authApi.getAnimalsByBunrUuid(uuid)
                                            if (resp.isSuccessful) {
                                                val animals = vet.buffalo.scanner.screens.parseAnimals(resp.body())
                                                animals.forEach { db.upsertAnimal(it) }
                                                total += animals.size
                                            }
                                        } catch (_: Exception) {}
                                    }
                                }
                                total
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(2,
                            if (animalCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (animalCount >= 0) "$animalCount animals synced" else "Could not load animals")

                        // Step 3 — Medicines
                        updateStep(3, SyncStepStatus.IN_PROGRESS, "Fetching medicines…")
                        val medicineCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.getMedicinesList()
                                if (resp.isSuccessful) {
                                    val medicines = resp.body()?.data ?: emptyList()
                                    db.cacheMedicines(medicines)
                                    medicines.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(3,
                            if (medicineCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (medicineCount >= 0) "$medicineCount medicines synced" else "Could not load medicines")

                        // Step 4 — Medicine types
                        updateStep(4, SyncStepStatus.IN_PROGRESS, "Fetching medicine types…")
                        val typeCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.searchMedicineType()
                                if (resp.isSuccessful) {
                                    val types = resp.body()?.data?.data ?: emptyList()
                                    db.cacheMedicineTypes(types)
                                    types.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(4,
                            if (typeCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (typeCount >= 0) "$typeCount types synced" else "Could not load types")

                        // OTA download runs alongside transition to home
                        if (otaResult is UpdateResult.UpdateAvailable) {
                            mainScope.launch {
                                updateInfo.value = otaResult as UpdateResult.UpdateAvailable
                                updateDownloading.value = true
                                val success = OtaUpdateManager.downloadAndInstall(
                                    context     = context,
                                    downloadUrl = (otaResult as UpdateResult.UpdateAvailable).downloadUrl,
                                    onProgress  = { pct -> updateDownloadProgress.value = pct }
                                )
                                updateDownloading.value = false
                                if (!success) {
                                    Log.w("OtaUpdate", "Download/install failed — banner stays visible for retry")
                                }
                            }
                        }

                        DeviceRegistrationManager.ensureRegistered(context, mainScope)
                        IccDeviceRegistrationManager.ensureRegistered(context, mainScope)

                        // All steps done — show success then navigate to home
                        syncAllDone = true
                        kotlinx.coroutines.delay(1800L)
                        showLoadingScreen = false

                        // Phase 3 — allow pending-scan retries now that critical calls are done
                        startupCompleted = true
                        scanSyncManager.startupCompleted = true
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
                                            if (selectedSection.showBackButton || addingFunctionToSession) {
                                                IconButton(
                                    onClick = {
                                        val (dest, stillAdding) = navigateBack(selectedSection, addingFunctionToSession)
                                        addingFunctionToSession = stillAdding
                                        selectedSection = dest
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
                                                selectedSection.title,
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
                                                    isActive = latestLocation.value != null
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
                                                    !downloading -> "Preparing download…"
                                                    progress < 0 -> "Downloading…"
                                                    else -> "Downloading… $progress%"
                                                },
                                                color = Color(0xFFBBDEFB),
                                                fontSize = 12.sp
                                            )
                                        }           // Column
                                    }               // Row
                                }                   // Surface
                            }                       // if (pendingUpdate != null)
                            // ── End OTA Update Banner ──────────────────────────────────────────────

                        // Scanner must ONLY be active when:
                        //   1. The user is on a scanning screen, AND
                        //   2. No tag-entry dialog is open (pendingAddTagId == null), AND
                        //   3. No edit dialog is open (editingTag == null), AND
                        //   4. No manual-add dialog is open
                        val dialogOpen = pendingAddTagId.value != null || editingTag != null || showManualAddDialog
                        LaunchedEffect(selectedSection, dialogOpen) {
                            val activity = context as? MainActivity
                            activity?.currentSectionForLocation = selectedSection
                            val scannerPageOpen = selectedSection == AppSection.VACCINATION
                            if (scannerPageOpen && !dialogOpen) {
                                activity?.startContinuousScan()
                            } else {
                                // Stop scanning on every other screen AND whenever any dialog is open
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
                                        // Clear stale vaccine state when starting a new session
                                        // that doesn't include Vaccinate
                                        if (AppSection.VACCINATION !in functions) {
                                            selectedVaccine.value = ""
                                            selectedMedicines.value = emptyList()
                                            selectedMedicineTypeId.value = 0L
                                            selectedMedicineTypeName.value = ""
                                        }
                                        if (AppSection.COUNT !in functions) {
                                            selectedCountFarmId.value = null
                                            countFarmAnimals.clear()
                                            countedAnimalTagIds.value = emptySet()
                                            countScannedTags.clear()
                                        }
                                        activeSessionId.value = null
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
                                        // Load farm animals for RFID linking in AddTagDialog (all session types)
                                        lifecycleScope.launch {
                                            val animals = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                scanDb.getAnimalsForFarm(farmSelection.bunrId.toString())
                                            }
                                            sessionFarmAnimals.clear()
                                            sessionFarmAnimals.addAll(animals)
                                        }
                                        activeFunctions = pendingFunctions
                                        if (AppSection.COUNT in pendingFunctions) {
                                            selectedCountFarmId.value = farmSelection.bunrId.toString()
                                            countFarmAnimals.clear()
                                            countedAnimalTagIds.value = emptySet()
                                            countScannedTags.clear()
                                            lifecycleScope.launch {
                                                val animals = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    scanDb.getAnimalsForFarm(farmSelection.bunrId.toString())
                                                }
                                                countFarmAnimals.clear()
                                                countFarmAnimals.addAll(animals)
                                                selectedSection = AppSection.VACCINATION
                                            }
                                        } else if (AppSection.VACCINATION in pendingFunctions) {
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
                                        sessionFarmAnimals.clear()
                                        if (AppSection.COUNT in pendingFunctions) {
                                            Toast.makeText(this@MainActivity, "Please select a farm to count animals", Toast.LENGTH_SHORT).show()
                                        } else if (AppSection.VACCINATION in pendingFunctions) {
                                            activeFunctions = pendingFunctions
                                            selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                        } else {
                                            activeFunctions = pendingFunctions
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
                                        selectedSection = AppSection.ADMINISTERED_BY
                                    }
                                )
                                AppSection.ADMINISTERED_BY -> AdministeredByScreen(
                                    medicines = selectedMedicines.value,
                                    initialDosages = selectedMedicineDosages.value,
                                    initialDosage = selectedDosage.value,
                                    initialAdministeredBy = administeredBy.value,
                                    initialAdministeredByPersonId = administeredByPersonId.value,
                                    initialSignedBy = signedBy.value,
                                    initialSignedByPersonId = signedByPersonId.value,
                                    onEditMedicine = {
                                        selectedSection = AppSection.VACCINE_SELECTION
                                    },
                                    onDeleteMedicine = { index ->
                                        val current = selectedMedicines.value.toMutableList()
                                        if (index in current.indices) {
                                            current.removeAt(index)
                                            selectedMedicines.value = current
                                            selectedVaccine.value = current.joinToString(", ") { it.name }
                                        }
                                    },
                                    onAllDeleted = {
                                        selectedMedicines.value = emptyList()
                                        selectedVaccine.value = ""
                                        activeFunctions = activeFunctions - AppSection.VACCINATION
                                        selectedSection = AppSection.VACCINE_SELECTION
                                    },
                                    onNext = { dosages, unit, adminId, admin, signedId, signed ->
                                        selectedMedicineDosages.value = dosages
                                        selectedDosage.value = dosages.firstOrNull() ?: 0.0
                                        selectedDosageUnit.value = unit
                                        administeredByPersonId.value = adminId
                                        administeredBy.value = admin
                                        signedByPersonId.value = signedId
                                        signedBy.value = signed
                                        selectedSection = AppSection.VACCINATION
                                    }
                                )
                                AppSection.VACCINATION -> ScanScreen(
                                    selectedVaccine = if (AppSection.VACCINATION in activeFunctions) selectedVaccine.value else "",
                                    selectedDosage = selectedDosage.value,
                                    selectedDosageUnit = selectedDosageUnit.value,
                                    administeredBy = administeredBy.value,
                                    signedBy = signedBy.value,
                                    onEditVaccine = {
                                        addingFunctionToSession = true
                                        selectedSection = AppSection.ADMINISTERED_BY
                                    },
                                    lastScanEvent = lastScanEvent.value,
                                    activeModes = activeFunctions
                                        .filter { it != AppSection.VACCINATION }
                                        .mapNotNull { section ->
                                            when (section) {
                                                AppSection.WEIGHT_IN -> "Weight In"
                                                AppSection.ADD_TAG -> "Add Tag"
                                                AppSection.DOB -> "DOB"
                                                AppSection.GROUPS -> "Groups"
                                                AppSection.COUNT -> "Count"
                                                else -> null
                                            }
                                        },
                                    countTotal = if (AppSection.COUNT in activeFunctions) countFarmAnimals.size else null,
                                    countScanned = countedAnimalTagIds.value.size,
                                    countRemaining = (countFarmAnimals.size - countedAnimalTagIds.value.size).coerceAtLeast(0),
                                    countFarmName = selectedFarmName.value,
                                    countRemainingTags = if (AppSection.COUNT in activeFunctions) {
                                        countFarmAnimals
                                            .filter { normalizeForCount(it.rfidTag) !in countedAnimalTagIds.value }
                                            .map { it.visualTag ?: it.rfidTag ?: it.name ?: "Unknown tag" }
                                    } else emptyList(),
                                    scannedTags = if (AppSection.COUNT in activeFunctions) countScannedTags else scannedTags,
                                    onDeleteTag = { tagId ->
                                        if (AppSection.COUNT in activeFunctions) {
                                            countScannedTags.removeAll { it.id == tagId }
                                        } else {
                                            scannedTags.removeAll { it.id == tagId }
                                        }
                                    },
                                    onEditTag = { tag -> editingTag = tag },
                                    locationState = latestLocation,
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
                                            "Count"     -> {
                                                activeFunctions = activeFunctions - AppSection.COUNT
                                                selectedCountFarmId.value = null
                                                countFarmAnimals.clear()
                                                countedAnimalTagIds.value = emptySet()
                                                countScannedTags.clear()
                                            }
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
                                        if (AppSection.COUNT in activeFunctions) {
                                            Toast.makeText(this@MainActivity, "Count is a standalone mode", Toast.LENGTH_SHORT).show()
                                        } else {
                                            addingFunctionToSession = true
                                            selectedSection = AppSection.HOME
                                        }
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
                                AppSection.COUNT -> { /* routes through VACCINATION */ }
                                AppSection.REMOTE_SCANNER -> BleScreen(
                                    controller  = blePeripheral,
                                    scannedTags = bleScannedTags
                                )
                                AppSection.MY_SCANS -> MyScansScreen(
                                    allScans = allScansFlat,
                                    animals = animalsForDisplay,
                                    sessions = savedSessionsForDisplay,
                                    selectedSessionId = selectedSessionId.value,
                                    scansInSelected = savedScansForDisplay,
                                    onSessionClick = { id ->
                                        selectedSessionId.value = id
                                        // Use the helper that already runs the DB read on IO.
                                        loadScansForSession(id)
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
                                    },
                                    onRetrySync = { row ->
                                        scanSyncManager.retrySingleScan(row.scan.id)
                                    },
                                    onDeleteScan = { scanId ->
                                        lifecycleScope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                scanDb.deleteScan(scanId)
                                            }
                                            refreshSavedSessions()
                                        }
                                    },
                                    onDeleteAllScans = {
                                        val email = vet.buffalo.scanner.data.UserScanFilter.currentUserEmail(this@MainActivity)
                                        lifecycleScope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                scanDb.deleteAllScans(email)
                                            }
                                            refreshSavedSessions()
                                        }
                                    }
                                )
                                AppSection.MY_PERSONS -> MyAnimalsScreen(
                                    onBack = { selectedSection = AppSection.HOME }
                                )
                                AppSection.SETTINGS -> SettingsScreen(
                                    currentTone = -1,
                                    onToneSelected = {},
                                    updateInfo = updateInfo.value,
                                    blePeripheral = blePeripheral,
                                    onOpenBleScreen = { selectedSection = AppSection.REMOTE_SCANNER },
                                    scaleConnected = weightState.isConnected,
                                    scaleWeight    = weightState.formattedWeight(),
                                    onOpenScaleScreen = { selectedSection = AppSection.WEIGHT_SCALE }
                                )
                                AppSection.WEIGHT_SCALE -> WeightScreen(
                                    scaleConnected  = weightState.isConnected,
                                    scaleWeight     = weightState.formattedWeight(),
                                    scaleStatusText = weightState.statusText,
                                    scaleIsStable   = weightState.isStable,
                                    scaleIsZero     = weightState.isZero,
                                    scaleIsNet      = weightState.isNet,
                                    scaleIsOverflow = weightState.isOverflow,
                                    scaleError      = weightState.error,
                                    onConnect       = { device -> weightViewModel.connect(device) },
                                    onDisconnect    = { weightViewModel.disconnect() }
                                )
                            }
                        }
                    }

                    // Edit tag dialog — always shows both fields for editing
                    editingTag?.let { tagToEdit ->
                        // Resolve the previously linked animal so the dropdown shows it as
                        // connected and the UUID is preserved when the user saves.
                        val editLinkedAnimal = remember(tagToEdit.animalUuid, sessionFarmAnimals.size) {
                            tagToEdit.animalUuid?.let { uuid ->
                                sessionFarmAnimals.firstOrNull { it.id == uuid }
                            }
                        }
                        AddTagDialog(
                            prefillVisualNumber = tagToEdit.visualTagNumber ?: "",
                            prefillWeight   = tagToEdit.weight,
                            prefillSex      = tagToEdit.sex,
                            prefillDob      = tagToEdit.dob,
                            prefillPregnant = tagToEdit.isPregnant,
                            prefillNotes    = tagToEdit.notes,
                            scannedRfidTag  = tagToEdit.tagId,
                            linkedAnimal    = editLinkedAnimal,
                            linkableAnimals = sessionFarmAnimals,
                            activeWeight    = true,
                            scaleConnected  = weightState.isConnected,
                            liveScaleWeight = weightState.weightDisplay?.toDoubleOrNull(),
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant, notes, animalUuid ->
                                // Prefer the UUID selected in the dialog; fall back to the one
                                // already stored on the tag so the link is never accidentally lost.
                                val resolvedUuid = animalUuid ?: tagToEdit.animalUuid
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
                                        notes = notes,
                                        animalUuid = resolvedUuid,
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
                                    notes = notes,
                                    animalUuid = resolvedUuid,
                                    syncStatus = SyncStatus.PENDING
                                )
                                if (::scanDb.isInitialized) {
                                    scanDb.updateScan(updatedTag)
                                    refreshSavedSessions()
                                }
                                scanSyncManager.syncTagImmediately(updatedTag)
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
                            prefillNotes        = pendingAddTag.notes,
                            scannedRfidTag  = pendingAddTag.tagId,
                            linkedAnimal    = pendingLinkedAnimal.value,
                            linkableAnimals = sessionFarmAnimals,
                            activeAddTag    = AppSection.ADD_TAG in activeFunctions,
                            activeWeight    = AppSection.WEIGHT_IN in activeFunctions || weightState.isConnected,
                            activeDob       = AppSection.DOB in activeFunctions,
                            scaleConnected  = weightState.isConnected,
                            liveScaleWeight = weightState.weightDisplay?.toDoubleOrNull(),
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant, notes, animalUuid ->
                                // Prefer the UUID selected in the dialog; fall back to the UUID
                                // that was already resolved by findInFarmAnimals so it is never lost.
                                val resolvedUuid = animalUuid ?: pendingAddTag.animalUuid
                                val idx = scannedTags.indexOfFirst { it.id == pendingAddId }
                                val finalTag = if (idx >= 0) {
                                    val t = scannedTags[idx].copy(
                                        visualTagNumber = visualTagNumber,
                                        weight = weight,
                                        sex = sex,
                                        dob = dob,
                                        isPregnant = isPregnant,
                                        notes = notes,
                                        animalUuid = resolvedUuid
                                    )
                                    scannedTags[idx] = t
                                    t
                                } else pendingAddTag.copy(
                                    visualTagNumber = visualTagNumber,
                                    weight = weight,
                                    sex = sex,
                                    dob = dob,
                                    isPregnant = isPregnant,
                                    notes = notes,
                                    animalUuid = resolvedUuid
                                )
                                scanSyncManager.syncTagImmediately(finalTag)
                                pendingAddTagId.value = null
                                pendingLinkedAnimal.value = null
                            },
                            onDismiss = {
                                scannedTags.removeAll { it.id == pendingAddId }
                                pendingAddTagId.value = null
                                pendingLinkedAnimal.value = null
                            }
                        )
                    }

                    if (showManualAddDialog) {
                        val curLat = latestLocation.value?.latitude
                        val curLng = latestLocation.value?.longitude
                        AddTagDialog(
                            activeWeight    = AppSection.WEIGHT_IN in activeFunctions || weightState.isConnected,
                            activeDob       = AppSection.DOB in activeFunctions,
                            scaleConnected  = weightState.isConnected,
                            liveScaleWeight = weightState.weightDisplay?.toDoubleOrNull(),
                            onSave = { visualTagNumber, weight, sex, dob, isPregnant, notes, animalUuid ->
                                val tagId = visualTagNumber ?: UUID.randomUUID().toString()
                                val newId = UUID.randomUUID().toString()
                                val groupsOn = AppSection.GROUPS in activeFunctions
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
                                    notes = notes,
                                    animalUuid = animalUuid,
                                    markNumber = if (groupsOn) currentMarkNumber.value else 1,
                                    markName = if (groupsOn) currentMarkName.value else null,
                                    vaccineName = if (vaccinateActive.value) selectedVaccine.value.ifBlank { null } else null,
                                    dosage = if (vaccinateActive.value) selectedDosage.value else null,
                                    dosageUnit = if (vaccinateActive.value) selectedDosageUnit.value else null,
                                    administeredBy = if (vaccinateActive.value) administeredBy.value.ifBlank { null } else null,
                                    administeredByPersonId = if (vaccinateActive.value) administeredByPersonId.value else null,
                                    signedBy = if (vaccinateActive.value) signedBy.value.ifBlank { null } else null,
                                    signedByPersonId = if (vaccinateActive.value) signedByPersonId.value else null
                                )
                                scannedTags.add(0, newTag)
                                lastScanEvent.value = System.currentTimeMillis()
                                scanSyncManager.syncTagImmediately(newTag)
                                showManualAddDialog = false
                            },
                            onDismiss = { showManualAddDialog = false }
                        )
                    }

                    if (showLoadingScreen) {
                        LoadingScreen(
                            steps   = syncSteps,
                            allDone = syncAllDone,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (showLoginScreen) {
                        if (showQrAuthScreen) {
                            QrAuthScreen(
                                sessionManager = sessionManager,
                                onLoginSuccess = {
                                    showLoginScreen = false
                                    showQrAuthScreen = false
                                    // Clear stale animals from any previous user
                                    sessionFarmAnimals.clear()
                                    pendingLinkedAnimal.value = null
                                    lifecycleScope.launch {
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            scanDb.clearUserCache()
                                        }
                                    }
                                    syncSteps = syncSteps.map {
                                        it.copy(status = SyncStepStatus.PENDING, detail = "")
                                    }
                                    syncAllDone = false
                                    userLoggedIn = true
                                    selectedSection = AppSection.HOME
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
                                    if (!stillLoggedIn) {
                                        showLoginScreen = true
                                        scannedTags.clear()
                                        activeSessionId.value = null
                                        // Wipe in-memory animal cache so the next user starts clean
                                        sessionFarmAnimals.clear()
                                        pendingLinkedAnimal.value = null
                                    } else {
                                        showLoginScreen = false
                                    }
                                    selectedSection = AppSection.HOME
                                },
                                onKeepBarsHidden = { reApplySystemBarVisibility() }
                            )
                        } else {
                            LoginScreen(
                                sessionManager = sessionManager,
                                onDismiss = {
                                    if (sessionManager.isLoggedIn()) {
                                        showLoginScreen = false
                                        // Clear stale animals from any previous user before the
                                        // fresh sync populates the list for the new account
                                        sessionFarmAnimals.clear()
                                        pendingLinkedAnimal.value = null
                                        lifecycleScope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                scanDb.clearUserCache()
                                            }
                                        }
                                        // Reset sync steps for fresh login
                                        syncSteps = syncSteps.map {
                                            it.copy(status = SyncStepStatus.PENDING, detail = "")
                                        }
                                        syncAllDone = false
                                        userLoggedIn = true
                                        selectedSection = AppSection.HOME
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
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0 && scanButtonDownKeyCode == null) {
                        Log.d("EarTagScanner", "dispatchKeyEvent: keyCode=${event.keyCode} — scan button down")
                        scanButtonDownKeyCode = event.keyCode
                    }
                }
                KeyEvent.ACTION_UP -> {
                    if (scanButtonDownKeyCode == event.keyCode) {
                        Log.d("EarTagScanner", "dispatchKeyEvent: keyCode=${event.keyCode} — scan toggle")
                        toggleContinuousScan()
                    }
                    scanButtonDownKeyCode = null
                }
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
        // Hardware trigger is a no-op on any screen other than the scan screen or BLE screen
        if (currentSection.value != AppSection.VACCINATION &&
            currentSection.value != AppSection.REMOTE_SCANNER) return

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

    /** Loads all sessions, the combined flat scan list, and the animals list for My Scans.
     *  Heavy SQLite reads run on Dispatchers.IO; the UI list updates happen back on the
     *  main thread once the data is loaded, so the UI thread is never blocked. */
    fun refreshSavedSessions() {
        if (!::scanDb.isInitialized) return
        val email = vet.buffalo.scanner.data.UserScanFilter.currentUserEmail(this)
        lifecycleScope.launch {
            val sessions = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanDb.getAllSessionsNewestFirst(email)
            }
            val flat = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanDb.getAllScansFlat(email)
            }
            val animals = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanDb.getAllAnimals()
            }
            savedSessionsForDisplay.apply { clear(); addAll(sessions) }
            allScansFlat.apply { clear(); addAll(flat) }
            animalsForDisplay.apply { clear(); addAll(animals) }
        }
    }

    /** Loads scans for the given session into [savedScansForDisplay].
     *  Runs the SQLite read on Dispatchers.IO so the UI thread stays free. */
    fun loadScansForSession(sessionId: String) {
        if (!::scanDb.isInitialized) return
        lifecycleScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanDb.getScansForSession(sessionId)
            }
            savedScansForDisplay.apply { clear(); addAll(list) }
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
        locationHelper.stopLocationUpdates()
        stopContinuousScan()
    }

    override fun onResume() {
        super.onResume()
        updateNetworkState()
        if (currentSectionForLocation == AppSection.VACCINATION &&
            pendingAddTagId.value == null
        ) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                locationHelper.startLocationUpdates()
            }
            startContinuousScan()
        }
        retryOtaOnResume()
    }

    override fun onDestroy() {
        scanSyncManager.cancelSyncRetryLoop()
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
        locationHelper.stopLocationUpdates()
        if (::blePeripheral.isInitialized) blePeripheral.stop()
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

    private fun duplicateScanFeedback() {
        rfidSerial.beepDuplicate()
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
                    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 80, 80), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(longArrayOf(0, 80, 80, 80), -1)
                }
            } catch (_: Exception) { }
        }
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
        if (connected && (wasOffline || lastUpdateCheckWasOffline) && startupCompleted) {
            lastUpdateCheckWasOffline = false
            if (::scanSyncManager.isInitialized) {
                lifecycleScope.launch { scanSyncManager.retrySyncPendingTags() }
            }
        }
        if (!connected) lastUpdateCheckWasOffline = true
    }

    /**
     * Called from onResume. Handles three scenarios:
     * 1. APK already downloaded → re-launch installer
     * 2. Update detected but not yet downloaded → re-start download
     * 3. No pending update in prefs → re-check the API (covers the case where
     *    the initial startup check failed with an error)
     */
    private fun retryOtaOnResume() {
        if (!startupCompleted) return
        val pending = OtaUpdateManager.retryPendingInstall(this)
        if (pending is UpdateResult.UpdateAvailable) {
            updateInfo.value = pending
            updateDownloading.value = true
            lifecycleScope.launch {
                val success = OtaUpdateManager.downloadAndInstall(
                    context     = this@MainActivity,
                    downloadUrl = pending.downloadUrl,
                    onProgress  = { pct -> updateDownloadProgress.value = pct }
                )
                updateDownloading.value = false
                if (!success) {
                    Log.w("OtaUpdate", "Retry download/install failed on resume")
                }
            }
        } else if (updateInfo.value == null) {
            lifecycleScope.launch {
                val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    OtaUpdateManager.checkForUpdate(this@MainActivity)
                }
                if (result is UpdateResult.UpdateAvailable) {
                    updateInfo.value = result
                    updateDownloading.value = true
                    val success = OtaUpdateManager.downloadAndInstall(
                        context     = this@MainActivity,
                        downloadUrl = result.downloadUrl,
                        onProgress  = { pct -> updateDownloadProgress.value = pct }
                    )
                    updateDownloading.value = false
                    if (!success) {
                        Log.w("OtaUpdate", "OTA download/install failed on resume re-check")
                    }
                }
            }
        }
    }

    private fun addTag(tagId: String) {
        var t: String = ScanSyncManager.normalizeTagNumber(tagId)
        if (t.isBlank()) return
        if (t.length < 6) {
            Log.w("Scanner", "addTag: dropped noise tag '$t' (len=${t.length})")
            return
        }

        // BLE scanner screen — send tag to tablet and show in list
        if (currentSection.value == AppSection.REMOTE_SCANNER) {
            bleScannedTags.add(0, t)
            blePeripheral.sendTag(t)
            vibrateOnScan()
            return
        }

        if (currentSection.value != AppSection.VACCINATION) return

        if (countModeActive.value) {
            handleCountScan(t)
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
            lastScanEvent.value = System.currentTimeMillis()
            duplicateScanFeedback()
            // Mark this scan UUID so the background enrichment coroutine (which may still
            // be running from the previous scan of this tag) does NOT open the dialog.
            skipDialogScanIds.add(existing.id)
            Toast.makeText(this, "Re-scanned — moved to top", Toast.LENGTH_SHORT).show()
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
                val last = locationHelper.getLocationFromAnyProvider(lm, logDetail = true)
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
            }
        }
        if (!hasPermission) {
            Log.w(TAG_LOCATION, "addTag: skipping location — permission denied")
        }

        // ── 2. Insert a placeholder tag immediately so the UI feels instant. ──
        // The real history lookup (which hits SQLite) runs on a background thread
        // below and updates this row when it finishes.
        val groupsOn = groupsActive.value
        val tagVaccineName = if (vaccinateActive.value) selectedVaccine.value.ifBlank { null } else null
        val tagDosage = if (vaccinateActive.value) selectedDosage.value else null
        val tagDosageUnit = if (vaccinateActive.value) selectedDosageUnit.value else null
        val tagAdminBy = if (vaccinateActive.value) administeredBy.value.ifBlank { null } else null
        val tagAdminByPersonId = if (vaccinateActive.value) administeredByPersonId.value else null
        val tagSignedBy = if (vaccinateActive.value) signedBy.value.ifBlank { null } else null
        val tagSignedByPersonId = if (vaccinateActive.value) signedByPersonId.value else null

        val placeholderTag = ScannedTag(
            id = id,
            tagId = t,
            latitude = lat,
            longitude = lng,
            markNumber = if (groupsOn) currentMarkNumber.value else 1,
            markName = if (groupsOn) currentMarkName.value else null,
            vaccineName = tagVaccineName,
            dosage = tagDosage,
            dosageUnit = tagDosageUnit,
            administeredBy = tagAdminBy,
            administeredByPersonId = tagAdminByPersonId,
            signedBy = tagSignedBy,
            signedByPersonId = tagSignedByPersonId
        )
        scannedTags.add(0, placeholderTag)
        lastScanEvent.value = System.currentTimeMillis()
        vibrateOnScan()

        // Decide whether to show the AnimalInfo entry dialog:
        //  - If Add Tag, Weight, or DOB are active → open the dialog so the user can fill them in.
        //  - Otherwise (e.g. vaccinate-only) → sync immediately, no dialog.
        val needsDialog = addTagModeActive.value || weightInActive.value || dobActive.value
        // Enrich from the API-loaded farm animals first, then fall back to local
        // scan history. Keep this on a background thread so the DB read never
        // blocks the UI.
        if (::scanDb.isInitialized) {
            lifecycleScope.launch {
                // Also fetch the full AnimalRecord so we can ensure it's in sessionFarmAnimals
                // before the dialog opens. This guarantees the RFID-based auto-link in
                // AddTagDialog works even when sessionFarmAnimals was loaded before the
                // background animals sync completed.
                val enrichResult: Pair<ScannedTag, vet.buffalo.scanner.data.AnimalRecord?> =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val foundAnimal = try { scanDb.findAnimalByRfidTag(t) } catch (e: Exception) { null }

                        // Always build history tag so we can recover weight (and isPregnant)
                        // stored from a previous scan — AnimalRecord has no weight field.
                        val historyTag = vet.buffalo.scanner.data.TagHistoryManager.buildTagFromHistory(
                            context = this@MainActivity,
                            scanDb = scanDb,
                            scanId = id,
                            tagId = t,
                            latitude = lat,
                            longitude = lng,
                            markNumber = if (groupsOn) currentMarkNumber.value else 1,
                            markName = if (groupsOn) currentMarkName.value else null,
                            vaccineName = tagVaccineName,
                            dosage = tagDosage,
                            dosageUnit = tagDosageUnit,
                            administeredBy = tagAdminBy,
                            administeredByPersonId = tagAdminByPersonId,
                            signedBy = tagSignedBy,
                            signedByPersonId = tagSignedByPersonId
                        )

                        val farmTag = vet.buffalo.scanner.data.TagHistoryManager.findInFarmAnimals(
                            scanDb = scanDb,
                            scanId = id,
                            tagId = t,
                            latitude = lat,
                            longitude = lng,
                            markNumber = if (groupsOn) currentMarkNumber.value else 1,
                            markName = if (groupsOn) currentMarkName.value else null,
                            vaccineName = tagVaccineName,
                            dosage = tagDosage,
                            dosageUnit = tagDosageUnit,
                            administeredBy = tagAdminBy,
                            administeredByPersonId = tagAdminByPersonId,
                            signedBy = tagSignedBy,
                            signedByPersonId = tagSignedByPersonId
                        )

                        // If the tag matched a farm animal, use that as the primary source
                        // (UUID, sex, DOB, notes, visual tag) but fill weight/pregnant from
                        // scan history since AnimalRecord does not store a weight value.
                        val tag = if (farmTag != null) {
                            farmTag.copy(
                                weight    = historyTag.weight ?: farmTag.weight,
                                isPregnant = historyTag.isPregnant ?: farmTag.isPregnant
                            )
                        } else {
                            historyTag
                        }

                        Pair(tag, foundAnimal)
                    }
                val enriched = enrichResult.first
                val foundAnimal = enrichResult.second
                // Keep sessionFarmAnimals up to date so the dropdown list is complete.
                if (foundAnimal != null && sessionFarmAnimals.none { it.id == foundAnimal.id }) {
                    sessionFarmAnimals.add(foundAnimal)
                }
                // Pass the animal directly as linkedAnimal so auto-fill works regardless
                // of RFID normalization differences between the scanner and the API.
                pendingLinkedAnimal.value = foundAnimal

                val idx = scannedTags.indexOfFirst { it.id == id }
                val finalTag = if (idx >= 0) {
                    val current = scannedTags[idx]
                    enriched.copy(
                        latitude = current.latitude ?: enriched.latitude,
                        longitude = current.longitude ?: enriched.longitude
                    ).also { scannedTags[idx] = it }
                } else {
                    enriched
                }

                // Check whether this scan was detected as a re-scan while the coroutine
                // was running. If so, skip the dialog and sync the enriched data directly.
                val wasRescanned = skipDialogScanIds.remove(id)

                when {
                    // Open the dialog only after enrichment so farm/API data is
                    // already visible when AnimalInfo is shown.
                    needsDialog && !wasRescanned && pendingAddTagId.value == null -> {
                        pendingAddTagId.value = finalTag.id
                    }
                    // Sync immediately for vaccinate-only, extra scans, or re-scans.
                    !needsDialog || wasRescanned || pendingAddTagId.value != finalTag.id -> {
                        pendingLinkedAnimal.value = null
                        scanSyncManager.syncTagImmediately(finalTag)
                    }
                }
            }
        } else {
            // No DB available — sync the placeholder if no dialog is needed.
            val wasRescannedNoDB = skipDialogScanIds.remove(id)
            if (needsDialog && !wasRescannedNoDB && pendingAddTagId.value == null) {
                pendingAddTagId.value = placeholderTag.id
            } else if (!needsDialog || wasRescannedNoDB || pendingAddTagId.value != placeholderTag.id) {
                scanSyncManager.syncTagImmediately(placeholderTag)
            }
        }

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
                        // Persist the better GPS to local DB on a background thread.
                        // We DO NOT call refreshSavedSessions() here — the user isn't
                        // looking at My Scans during a scan, and it was the biggest
                        // source of UI jank. The list will refresh next time the user
                        // navigates to My Scans.
                        if (::scanDb.isInitialized && activeSessionId.value != null) {
                            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                scanDb.updateScan(refreshed)
                            }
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


    private fun handleCountScan(tagId: String) {
        val normalizedTag = normalizeForCount(tagId) ?: return
        val animal = countFarmAnimals.firstOrNull { animal ->
            normalizeForCount(animal.rfidTag) == normalizedTag
        }

        if (animal == null) {
            Toast.makeText(this, "Tag not found on selected farm", Toast.LENGTH_SHORT).show()
            return
        }

        if (normalizedTag in countedAnimalTagIds.value) {
            val existingIdx = countScannedTags.indexOfFirst { normalizeForCount(it.tagId) == normalizedTag }
            if (existingIdx >= 0) {
                val existing = countScannedTags.removeAt(existingIdx)
                countScannedTags.add(0, existing)
                lastScanEvent.value = System.currentTimeMillis()
                duplicateScanFeedback()
                Toast.makeText(this, "Already counted — moved to top", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Already counted", Toast.LENGTH_SHORT).show()
            }
            return
        }

        countedAnimalTagIds.value = countedAnimalTagIds.value + normalizedTag
        val countedTag = ScannedTag(
            id = UUID.randomUUID().toString(),
            tagId = tagId,
            visualTagNumber = animal.visualTag,
            syncStatus = SyncStatus.SYNCED,
            sex = animal.sex,
            dob = animal.dateOfBirth
        )
        countScannedTags.add(0, countedTag)
        lastScanEvent.value = System.currentTimeMillis()
        vibrateOnScan()

        val remaining = (countFarmAnimals.size - countedAnimalTagIds.value.size).coerceAtLeast(0)
        Toast.makeText(this, "Counted ${countedAnimalTagIds.value.size} / ${countFarmAnimals.size} — $remaining left", Toast.LENGTH_SHORT).show()
    }

    private fun normalizeForCount(tag: String?): String? {
        return tag?.filter { it.isDigit() }?.takeIf { it.isNotBlank() }
    }
}

