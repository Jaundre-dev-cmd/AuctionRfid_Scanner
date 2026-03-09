package vet.buffalo.scanner

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.screens.AnimalMovementScreen
import vet.buffalo.scanner.screens.LoginScreen
import vet.buffalo.scanner.screens.ProfileScreen
import vet.buffalo.scanner.screens.ScanScreen
import vet.buffalo.scanner.screens.WeightInScreen
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.ScannerTheme
import java.util.*

private const val TAG_LOCATION = "ScannerLocation"
private const val PREFS_LOCATION = "scanner_location"
private const val KEY_MANUAL_LAT = "manual_lat"
private const val KEY_MANUAL_LNG = "manual_lng"

private enum class AppSection { HOME, VACCINATION, WEIGHT_IN, MOVEMENT }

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

    private var lastScanKeyTime = 0L
    private val scannerTriggerKeyCodes = setOf(
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_F4,
        KeyEvent.KEYCODE_F5,
        KeyEvent.KEYCODE_VOLUME_DOWN
    )
    private val doublePressWindowMs = 450L
    private val continuousScanIntervalMs = 900L
    private val mainHandler = Handler(Looper.getMainLooper())
    private var continuousRunnable: Runnable? = null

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
        scannedTags.addAll(scanDb.getAllScansNewestFirst())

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

        setContent {
            ScannerTheme {
                val context = LocalContext.current
                val sessionManager = remember(context) { SessionManager(context.applicationContext) }
                var selectedSection by remember { mutableStateOf(AppSection.HOME) }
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
                                            IconButton(onClick = { selectedSection = AppSection.HOME }) {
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
                                                AppSection.VACCINATION -> ""
                                                AppSection.WEIGHT_IN -> "Weight In"
                                                AppSection.MOVEMENT -> "Animal Movement"
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 18.sp,
                                            color = Primary
                                        )
                                    }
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
                        }
                        LaunchedEffect(selectedSection) {
                            val activity = context as? MainActivity
                            activity?.currentSectionForLocation = selectedSection
                            if (selectedSection == AppSection.VACCINATION) {
                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                    activity?.startLocationUpdates()
                                }
                                activity?.startContinuousScan()
                            } else {
                                activity?.stopLocationUpdates()
                                activity?.stopContinuousScan()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (selectedSection) {
                                AppSection.HOME -> HomeMenuScreen(
                                    onOpenVaccination = { selectedSection = AppSection.VACCINATION },
                                    onOpenWeightIn = { selectedSection = AppSection.WEIGHT_IN },
                                    onOpenMovement = { selectedSection = AppSection.MOVEMENT }
                                )
                                AppSection.VACCINATION -> ScanScreen(
                                    scannedTags = scannedTags,
                                    onClearTags = { scannedTags.clear() },
                                    onSaveScan = {
                                        scanDb.saveAllScans(scannedTags.toList())
                                        Toast.makeText(this@MainActivity, "Scans saved", Toast.LENGTH_SHORT).show()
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
                                    )
                                )
                                AppSection.WEIGHT_IN -> WeightInScreen()
                                AppSection.MOVEMENT -> AnimalMovementScreen()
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

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode !in scannerTriggerKeyCodes) return super.onKeyDown(keyCode, event)
        if ((event?.repeatCount ?: 0) != 0) return true

        val now = System.currentTimeMillis()
        val isDoublePress = (now - lastScanKeyTime) < doublePressWindowMs
        lastScanKeyTime = now

        if (isDoublePress) {
            toggleContinuousScan()
            return true
        }
        if (continuousScanState.value) return true
        rfidSerial.triggerScan()
        return true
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
    onOpenVaccination: () -> Unit,
    onOpenWeightIn: () -> Unit,
    onOpenMovement: () -> Unit
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFE9E9E9))
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HomeFunctionCard(
                title = "Vaccination",
                icon = Icons.Default.Vaccines,
                onClick = onOpenVaccination,
                modifier = Modifier.weight(1f)
            )
            HomeFunctionCard(
                title = "Weight In",
                icon = Icons.Default.MonitorWeight,
                onClick = onOpenWeightIn,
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
                onClick = onOpenMovement,
                modifier = Modifier.weight(1f)
            )
            HomePlaceholderCard(modifier = Modifier.weight(1f))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HomePlaceholderCard(modifier = Modifier.weight(1f))
            Spacer(modifier = Modifier.weight(1f))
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(140.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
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
                    imageVector = icon,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = title,
                color = Color.Black,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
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
