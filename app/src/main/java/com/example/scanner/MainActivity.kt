package vet.buffalo.scanner

import android.Manifest
import vet.buffalo.scanner.BuildConfig
import android.content.BroadcastReceiver
import vet.buffalo.scanner.data.state.ScanSessionState
import vet.buffalo.scanner.data.state.ScanSessionEvent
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
import vet.buffalo.scanner.data.state.ScanSessionStateMachine
import vet.buffalo.scanner.data.TagHistoryManager
import vet.buffalo.scanner.data.repositories.*
import vet.buffalo.scanner.data.models.LinkingParentsViewModel
import vet.buffalo.scanner.screens.LinkingParentsScreen

private const val TAG_LOCATION = "ScannerLocation"

internal fun isScannerReady(status: String): Boolean {
    val normalized = status.trim().lowercase(Locale.getDefault())
    return normalized.startsWith("serial open:")
}

internal fun isScannerArmedAndReady(status: String, isArmed: Boolean): Boolean {
    return isArmed && isScannerReady(status)
}

@Composable
private fun CenteredError(
    message: String,
    onRetry: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, color = Color.Red, modifier = Modifier.padding(16.dp))
            Button(onClick = onRetry) {
                Text("Retry")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {

    private val scannedTags = mutableStateListOf<ScannedTag>()
    private val savedSessionsForDisplay = mutableStateListOf<ScanSession>()
    private val savedScansForDisplay = mutableStateListOf<ScannedTag>()
    private val selectedSessionId = mutableStateOf<String?>(null)
    private val allScansFlat = mutableStateListOf<vet.buffalo.scanner.data.ScanTableRow>()
    private val lastScanEvent = mutableStateOf(0L)
    private val animalsForDisplay = mutableStateListOf<vet.buffalo.scanner.data.AnimalRecord>()
    private val PREFS_SETTINGS = "scanner_settings"
    private val serialStatusState = mutableStateOf("Opening serial…")
    private val continuousScanState = mutableStateOf(false)
    private val currentTone = mutableStateOf(0)
    private lateinit var rfidSerial: RfidSerial

    val latestLocation = mutableStateOf<Location?>(null)
    private lateinit var locationHelper: LocationHelper
    private var currentSectionForLocation: AppSection = AppSection.HOME
    private val currentSection = mutableStateOf(AppSection.HOME)

    val isNetworkConnected = mutableStateOf(false)
    private var connectivityReceiver: BroadcastReceiver? = null
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null

    private var scanBroadcastReceiver: BroadcastReceiver? = null
    private var usbBroadcastReceiver: BroadcastReceiver? = null
    private lateinit var linkingParentsViewModel: LinkingParentsViewModel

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
    private var startupCompleted = false
    private val skipDialogScanIds = mutableSetOf<String>()
    private lateinit var scanSyncManager: ScanSyncManager
    private val weightInActive = mutableStateOf(false)
    private val pendingAddTagId = mutableStateOf<String?>(null)
    private val addTagModeActive = mutableStateOf(false)
    private val dobActive = mutableStateOf(false)
    private val groupsActive = mutableStateOf(false)
    private val countModeActive = mutableStateOf(false)
    private val selectedCountFarmId = mutableStateOf<String?>(null)
    private val countFarmAnimals = mutableStateListOf<AnimalRecord>()
    private val countedAnimalTagIds = mutableStateOf(setOf<String>())
    private val sessionFarmAnimals = mutableStateListOf<AnimalRecord>()
    private val pendingLinkedAnimal = mutableStateOf<AnimalRecord?>(null)
    private val countScannedTags = mutableStateListOf<ScannedTag>()
    private var addingFunctionToSession by mutableStateOf(false)
    private var activeFunctions by mutableStateOf(setOf<AppSection>())
    private var pendingFunctions by mutableStateOf(setOf<AppSection>())
    private val homeSelectedFunctions = mutableStateOf(setOf<AppSection>())
    
    private lateinit var scanRepository: ScanRepository
    private lateinit var cacheRepository: CacheRepository
    private lateinit var animalRepository: AnimalRepository
    private lateinit var syncRepository: SyncRepository
    private lateinit var stateMachine: ScanSessionStateMachine
    private lateinit var tagHistoryManager: TagHistoryManager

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
    private val selectedMedicineTypeId   = mutableStateOf<Long>(0L)
    private val selectedMedicineTypeName = mutableStateOf<String>("")
    private val activeSessionId = mutableStateOf<String?>(null)
    private val selectedPersonId = mutableStateOf<Long?>(null)
    private val selectedBunrId   = mutableStateOf<Long?>(null)
    private val selectedPersonName = mutableStateOf<String?>(null)
    private val selectedFarmName   = mutableStateOf<String?>(null)

    val currentMarkNumber = mutableStateOf(1)
    val currentMarkName   = mutableStateOf("Group 1")

    val updateInfo = mutableStateOf<UpdateResult.UpdateAvailable?>(null)
    val updateDownloading = mutableStateOf(false)
    val updateDownloadProgress = mutableStateOf(0)

    private lateinit var blePeripheral: BleTagPeripheralController
    private val bleScannedTags = mutableStateListOf<String>()
    private val weightViewModel: WeightViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val dbHelper = ScanDatabaseHelper(this)
        scanRepository = ScanRepository(dbHelper)
        cacheRepository = CacheRepository(this, dbHelper)
        animalRepository = AnimalRepository(dbHelper)
        syncRepository = SyncRepository(dbHelper)
        
        stateMachine = ScanSessionStateMachine(scanRepository)
        tagHistoryManager = TagHistoryManager(animalRepository, scanRepository)
        // Inside MainActivity.onCreate
        linkingParentsViewModel = LinkingParentsViewModel(animalRepository, scanRepository)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        reApplySystemBarVisibility()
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
        }

        window.decorView.post {
            window.decorView.requestLayout()
        }

        locationHelper = LocationHelper(this, latestLocation, mainHandler)
        blePeripheral = BleTagPeripheralController(this)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            locationHelper.startLocationUpdates()
        }
        scanSyncManager = ScanSyncManager(
            context                  = this,
            lifecycleScope           = lifecycleScope,
            scannedTags              = scannedTags,
            scanRepository           = scanRepository,
            syncRepository           = syncRepository,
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
        SessionManager(this)

        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            rfidSerial.open()
        }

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

                var selectedSection by currentSection
                var currentFarmSelection by remember { mutableStateOf<FarmSelection?>(null) }

                LaunchedEffect(weightState.isConnected) {
                    if (weightState.isConnected && selectedSection == AppSection.WEIGHT_SCALE) {
                        selectedSection = AppSection.SETTINGS
                    }
                }

                var showManualAddDialog by remember { mutableStateOf(false) }
                var editingTag by remember { mutableStateOf<ScannedTag?>(null) }
                var userLoggedIn by remember { mutableStateOf(sessionManager.isLoggedIn()) }
                var showLoginScreen by remember { mutableStateOf(!userLoggedIn) }
                var showQrAuthScreen by remember { mutableStateOf(false) }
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

                androidx.compose.runtime.LaunchedEffect(userLoggedIn) {
                    if (userLoggedIn) {
                        showLoadingScreen = true
                        syncAllDone = false
                        syncSteps = syncSteps.map { it.copy(status = SyncStepStatus.PENDING, detail = "") }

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

                        val session = vet.buffalo.scanner.auth.SessionManager(context)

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

                        updateStep(1, SyncStepStatus.IN_PROGRESS, "Fetching persons & farms…")
                        val personCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.getUserPersons()
                                if (resp.isSuccessful) {
                                    val result = vet.buffalo.scanner.screens.parsePersons(resp.body())
                                    cacheRepository.cachePersons(result.persons)
                                    cacheRepository.cacheAllFarms(result.farmsByPersonId)
                                    cacheRepository.setPersonsSynced(true)
                                    result.persons.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(1, if (personCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (personCount >= 0) "$personCount persons synced" else "Could not load persons")

                        updateStep(2, SyncStepStatus.IN_PROGRESS, "Fetching animals…")
                        val animalCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val allFarmsMap = cacheRepository.getAllCachedFarms()
                                var total = 0
                                for ((_, farms) in allFarmsMap) {
                                    for (farm in farms) {
                                        val uuid = farm.bunrUuid ?: continue
                                        try {
                                            val resp = vet.buffalo.scanner.api.authApi.getAnimalsByBunrUuid(uuid)
                                            if (resp.isSuccessful) {
                                                val animals = vet.buffalo.scanner.screens.parseAnimals(resp.body())
                                                animals.forEach { animalRepository.upsertAnimal(it) }
                                                total += animals.size
                                            }
                                        } catch (_: Exception) {}
                                    }
                                }
                                total
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(2, if (animalCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (animalCount >= 0) "$animalCount animals synced" else "Could not load animals")

                        updateStep(3, SyncStepStatus.IN_PROGRESS, "Fetching medicines…")
                        val medicineCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.getMedicinesList()
                                if (resp.isSuccessful) {
                                    val medicines = resp.body()?.data ?: emptyList()
                                    cacheRepository.cacheMedicines(medicines)
                                    medicines.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(3, if (medicineCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (medicineCount >= 0) "$medicineCount medicines synced" else "Could not load medicines")

                        updateStep(4, SyncStepStatus.IN_PROGRESS, "Fetching medicine types…")
                        val typeCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val resp = vet.buffalo.scanner.api.authApi.searchMedicineType()
                                val body = resp.body()
                                if (resp.isSuccessful && body != null) {
                                    val types: List<vet.buffalo.scanner.api.MedicineType> = body.data?.data ?: emptyList()
                                    cacheRepository.cacheMedicineTypes(types)
                                    types.size
                                } else -1
                            } catch (e: Exception) { -1 }
                        }
                        updateStep(4, if (typeCount >= 0) SyncStepStatus.DONE else SyncStepStatus.ERROR,
                            if (typeCount >= 0) "$typeCount types synced" else "Could not load types")

                        syncAllDone = true
                        kotlinx.coroutines.delay(800L)
                        showLoadingScreen = false
                        startupCompleted = true
                        scanSyncManager.startupCompleted = true
                    }
                }

                DeviceRegistrationManager.ensureRegistered(context, mainScope)
                IccDeviceRegistrationManager.ensureRegistered(context, mainScope)

                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: ACCESS_FINE_LOCATION granted=$granted")
                }
                val phoneStatePermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: READ_PHONE_STATE granted=$granted")
                    if (granted) {
                        context.getSharedPreferences("scanner_device_prefs", Context.MODE_PRIVATE)
                            .edit().remove("fingerprint_format_version").apply()
                    }
                }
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
                                        }
                                    }
                                }
                            }

                        val dialogOpen = pendingAddTagId.value != null || editingTag != null || showManualAddDialog
                        LaunchedEffect(selectedSection, dialogOpen) {
                            val activity = context as? MainActivity
                            activity?.currentSectionForLocation = selectedSection
                            val scannerPageOpen = selectedSection == AppSection.VACCINATION
                            if (scannerPageOpen && !dialogOpen) {
                                activity?.startContinuousScan()
                            } else {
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
                                        activeFunctions = activeFunctions + newFunctions
                                    },
                                    onSelectionChanged = { homeSelectedFunctions.value = it }
                                )

                                AppSection.FARM_SELECTION -> FarmSelectionScreen(
                                    cacheRepository = cacheRepository,
                                    onConfirm = { selection ->
                                        currentFarmSelection = selection
                                        
                                        // Load animals for the selected farm immediately
                                        lifecycleScope.launch {
                                           val animals = animalRepository.getAnimalsForFarm(selection.bunrId.toString())
                                           sessionFarmAnimals.clear()
                                           sessionFarmAnimals.addAll(animals)
                                        }

                                        when {
                                            AppSection.LINK_PARENTS in pendingFunctions -> {
                                                // 1. Create a session for the linking flow
                                                val sessionId = scanRepository.createSession(
                                                    name = "Link Parents - ${selection.farmName ?: selection.bunrName}",
                                                    personName = selection.personName,
                                                    farmName = selection.farmName ?: selection.bunrName
                                                )
                                                
                                                // 2. Set state in the linking ViewModel
                                                linkingParentsViewModel.selectedFarm = selection
                                                linkingParentsViewModel.setSessionId(sessionId)
                                                activeSessionId.value = sessionId

                                                // 3. Navigate directly to the linking screen
                                                selectedSection = AppSection.LINK_PARENTS
                                                pendingFunctions = emptySet()
                                            }
                                            AppSection.VACCINATION in pendingFunctions -> {
                                                // Go to medicine selection flow
                                                selectedSection = AppSection.MEDICINE_TYPE_SELECTION
                                            }
                                            else -> {
                                                // Standard session flow for other functions (Weight In, Count, etc.)
                                                val functionNames = pendingFunctions.joinToString(", ") { it.name }
                                                val sessionId = scanRepository.createSession(
                                                    name = "$functionNames - ${selection.farmName ?: selection.bunrName}",
                                                    personName = selection.personName,
                                                    farmName = selection.farmName ?: selection.bunrName
                                                )
                                                activeSessionId.value = sessionId
                                                scannedTags.clear()
                                                selectedSection = AppSection.VACCINATION
                                            }
                                        }
                                    },
                                    onSkip = { selectedSection = AppSection.HOME }
                                )

                                AppSection.MEDICINE_TYPE_SELECTION -> MedicineTypeSelectionScreen(
                                    cacheRepository = cacheRepository,
                                    onTypeSelected = { type ->
                                        selectedMedicineTypeId.value = type.id
                                        selectedMedicineTypeName.value = type.name
                                        selectedSection = AppSection.VACCINE_SELECTION
                                    }
                                )

                                AppSection.VACCINE_SELECTION -> VaccineSelectionScreen(
                                    cacheRepository = cacheRepository,
                                    medicineTypeId = selectedMedicineTypeId.value,
                                    medicineTypeName = selectedMedicineTypeName.value,
                                    onNext = { medicines ->
                                        val selection = currentFarmSelection
                                        val vaccineNames = medicines.joinToString(", ") { it.name }
                                        selectedVaccine.value = vaccineNames
                                        
                                        val sessionId = scanRepository.createSession(
                                            name = "$vaccineNames - ${selection?.farmName ?: selection?.bunrName ?: "Manual"}",
                                            personName = selection?.personName ?: "Manual",
                                            farmName = selection?.farmName ?: selection?.bunrName ?: "Manual"
                                        )
                                        activeSessionId.value = sessionId
                                        scannedTags.clear()
                                        
                                        // Load animals for the selected farm if not already loaded
                                        if (selection != null) {
                                            lifecycleScope.launch {
                                                val animals = animalRepository.getAnimalsForFarm(selection.bunrId.toString())
                                                sessionFarmAnimals.clear()
                                                sessionFarmAnimals.addAll(animals)
                                            }
                                        }
                                        
                                        selectedSection = AppSection.VACCINATION
                                    }
                                )

                                AppSection.VACCINATION -> ScanScreen(
                                    scannedTags = scannedTags,
                                    onDeleteTag = { id -> 
                                        scannedTags.removeAll { it.id == id }
                                        scanRepository.deleteScan(id)
                                    },
                                    onEditTag = { editingTag = it },
                                    locationState = latestLocation,
                                    showMarkBar = groupsActive.value,
                                    currentMarkNumber = currentMarkNumber.value,
                                    currentMarkName = currentMarkName.value,
                                    onPreviousMark = { if (currentMarkNumber.value > 1) currentMarkNumber.value-- },
                                    onNextMark = { currentMarkNumber.value++ },
                                    onRenameMark = { currentMarkName.value = it },
                                    scannerReady = isScannerReady(serialStatusState.value),
                                    selectedVaccine = selectedVaccine.value,
                                    selectedDosage = selectedDosage.value,
                                    selectedDosageUnit = selectedDosageUnit.value,
                                    administeredBy = administeredBy.value,
                                    signedBy = signedBy.value,
                                    activeModes = activeFunctions.map { it.title },
                                    onAddFunction = { addingFunctionToSession = true },
                                    onRemoveFunction = { title -> 
                                        activeFunctions = activeFunctions.filter { it.title != title }.toSet()
                                    },
                                    lastScanEvent = lastScanEvent.value
                                )

                                AppSection.MY_SCANS -> MyScansScreen(
                                    allScans = allScansFlat,
                                    animals = animalsForDisplay,
                                    sessions = savedSessionsForDisplay,
                                    selectedSessionId = selectedSessionId.value,
                                    scansInSelected = savedScansForDisplay,
                                    onSessionClick = { id -> 
                                        selectedSessionId.value = id
                                        loadScansForSession(id)
                                    },
                                    onBackFromSession = { selectedSessionId.value = null },
                                    onNavigateBack = { selectedSection = AppSection.HOME }
                                )

                                AppSection.LINK_PARENTS -> LinkingParentsScreen(
                                    viewModel = linkingParentsViewModel,
                                    linkableAnimals = sessionFarmAnimals,
                                    onBack = {
                                        selectedSection = AppSection.HOME
                                        linkingParentsViewModel.resetSession()
                                    }
                                )

                                AppSection.SETTINGS -> SettingsScreen(
                                    currentTone = currentTone.value,
                                    onToneSelected = { tone -> 
                                        currentTone.value = tone
                                        getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                                            .edit().putInt("scan_tone", tone).apply()
                                    },
                                    onBack = { selectedSection = AppSection.HOME },
                                    updateInfo = updateInfo.value,
                                    blePeripheral = blePeripheral,
                                    onOpenBleScreen = { selectedSection = AppSection.REMOTE_SCANNER },
                                    scaleConnected = weightState.isConnected,
                                    scaleWeight = weightState.formattedWeight(),
                                    onOpenScaleScreen = { selectedSection = AppSection.WEIGHT_SCALE }
                                )

                                AppSection.MY_PERSONS -> MyAnimalsScreen(
                                    cacheRepository = cacheRepository,
                                    animalRepository = animalRepository,
                                    onBack = { selectedSection = AppSection.HOME }
                                )

                                AppSection.WEIGHT_SCALE -> WeightScreen(
                                    scaleConnected = weightState.isConnected,
                                    scaleWeight = weightState.formattedWeight(),
                                    scaleStatusText = weightState.statusText,
                                    scaleIsStable = weightState.isStable,
                                    scaleIsZero = weightState.isZero,
                                    scaleIsNet = weightState.isNet,
                                    scaleIsOverflow = weightState.isOverflow,
                                    scaleError = weightState.error,
                                    onConnect = { device -> weightViewModel.connect(device) },
                                    onDisconnect = { weightViewModel.disconnect() }
                                )

                                AppSection.REMOTE_SCANNER -> BleScreen(
                                    controller = blePeripheral,
                                    scannedTags = bleScannedTags
                                )
                                
                                else -> {
                                    selectedSection = AppSection.HOME
                                }
                            }
                        }
                    }

                    editingTag?.let { tagToEdit ->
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
                                val resolvedUuid = animalUuid ?: tagToEdit.animalUuid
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
                                if (::scanRepository.isInitialized) {
                                    scanRepository.updateScan(updatedTag)
                                    refreshSavedSessions()
                                }
                                scanSyncManager.syncTagImmediately(updatedTag)
                                editingTag = null
                            },
                            onDismiss = { editingTag = null }
                        )
                    }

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
                                    sessionFarmAnimals.clear()
                                    pendingLinkedAnimal.value = null
                                    lifecycleScope.launch {
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            cacheRepository.clearUserCache()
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
                                cacheRepository = cacheRepository,
                                onDismiss = {
                                    val stillLoggedIn = sessionManager.isLoggedIn()
                                    userLoggedIn = stillLoggedIn
                                    if (!stillLoggedIn) {
                                        showLoginScreen = true
                                        scannedTags.clear()
                                        activeSessionId.value = null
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
                                        sessionFarmAnimals.clear()
                                        pendingLinkedAnimal.value = null
                                        lifecycleScope.launch {
                                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            cacheRepository.clearUserCache()
                                        }
                                        }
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
        if (currentSection.value == AppSection.HOME && scannedTags.isNotEmpty()) {
            currentSection.value = AppSection.VACCINATION
            startContinuousScan()
            return
        }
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

    fun refreshSavedSessions() {
        if (!::scanRepository.isInitialized) return
        val email = vet.buffalo.scanner.data.UserScanFilter.currentUserEmail(this)
        lifecycleScope.launch {
            val sessions = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanRepository.getAllSessionsNewestFirst(email)
            }
            val flat = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanRepository.getAllScansFlat(email)
            }
            val animals = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                animalRepository.getAllAnimals()
            }
            savedSessionsForDisplay.apply { clear(); addAll(sessions) }
            allScansFlat.apply { clear(); addAll(flat) }
            animalsForDisplay.apply { clear(); addAll(animals) }
        }
    }

    fun loadScansForSession(sessionId: String) {
        if (!::scanRepository.isInitialized) return
        lifecycleScope.launch {
            val list = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                scanRepository.getScansForSession(sessionId)
            }
            savedScansForDisplay.apply { clear(); addAll(list) }
        }
    }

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
        val normalizedTag = ScanSyncManager.normalizeTagNumber(tagId)
        if (normalizedTag.isBlank()) return
        
        // Route to Linking Parents if active
        if (currentSection.value == AppSection.LINK_PARENTS && linkingParentsViewModel.selectedFarm != null) {
            linkingParentsViewModel.handleTagScanned(normalizedTag)
            vibrateOnScan()
            return
        }

        // Standard session logic
        val sessionId = activeSessionId.value
        if (sessionId != null) {
            lifecycleScope.launch {
                val animal = animalRepository.findAnimalByRfidTag(normalizedTag)
                val scan = ScannedTag(
                    id = java.util.UUID.randomUUID().toString(),
                    tagId = normalizedTag,
                    visualTagNumber = animal?.visualTag,
                    animalUuid = animal?.id,
                    timestamp = System.currentTimeMillis(),
                    syncStatus = SyncStatus.PENDING
                )
                scanRepository.saveScan(sessionId, scan)
                
                // Update local list if we are on the scan screen
                if (currentSection.value == AppSection.VACCINATION) {
                    scannedTags.add(0, scan)
                }
                
                vibrateOnScan()
                lastScanEvent.value = System.currentTimeMillis()
            }
        } else {
            vibrateOnScan()
        }
    }
}