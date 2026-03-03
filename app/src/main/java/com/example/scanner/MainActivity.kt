package com.example.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.scanner.auth.SessionManager
import com.example.scanner.screens.AnimalMovementScreen
import com.example.scanner.screens.LoginScreen
import com.example.scanner.screens.ProfileScreen
import com.example.scanner.screens.ScanScreen
import com.example.scanner.screens.WeightInScreen
import com.example.scanner.ui.theme.Primary
import com.example.scanner.ui.theme.ScannerTheme
import java.util.*

private const val TAG_LOCATION = "ScannerLocation"
private const val PREFS_LOCATION = "scanner_location"
private const val KEY_MANUAL_LAT = "manual_lat"
private const val KEY_MANUAL_LNG = "manual_lng"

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
    /** Current tab index so we can restart location when returning from Settings (e.g. Scan = 0). */
    var currentTabForLocation: Int = 0

    private var lastScanKeyTime = 0L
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
        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        rfidSerial.open()

        setContent {
            ScannerTheme {
                val context = LocalContext.current
                val sessionManager = remember(context) { SessionManager(context.applicationContext) }
                var selectedTab by remember { mutableStateOf(0) }
                var showLoginScreen by remember { mutableStateOf(false) }
                val locationPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    Log.d(TAG_LOCATION, "Permission result: ACCESS_FINE_LOCATION granted=$granted")
                }
                LaunchedEffect(selectedTab) {
                    if (selectedTab == 0) {
                        val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        Log.d(TAG_LOCATION, "Scan tab visible: ACCESS_FINE_LOCATION=$hasLoc")
                        if (!hasLoc) {
                            Log.d(TAG_LOCATION, "Requesting ACCESS_FINE_LOCATION...")
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    }
                }
                ScannerEffect(onScanReceived = { addTag(it) })

                Box(modifier = Modifier.fillMaxSize()) {
                    // Column instead of Scaffold so bottom nav is last and sits at true bottom.
                    Column(modifier = Modifier.fillMaxSize()) {
                        Surface(
                            color = Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp, max = 56.dp)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "ANIMAL ID",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = Color.White
                                )
                                IconButton(
                                    onClick = { showLoginScreen = true },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Person,
                                        contentDescription = "User",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                        LaunchedEffect(selectedTab) {
                            val activity = context as? MainActivity
                            activity?.currentTabForLocation = selectedTab
                            if (selectedTab == 0 && ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                activity?.startLocationUpdates()
                            } else {
                                activity?.stopLocationUpdates()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (selectedTab) {
                                0 -> ScanScreen(
                                    scannedTags = scannedTags,
                                    onClearTags = { scannedTags.clear() },
                                    locationState = latestLocation,
                                    manualLocationState = manualLocation,
                                    onSetManualLocation = { lat, lng ->
                                        manualLocation.value = Pair(lat, lng)
                                        saveManualLocationToPrefs()
                                    },
                                    onClearManualLocation = {
                                        manualLocation.value = null
                                        saveManualLocationToPrefs()
                                    }
                                )
                                1 -> WeightInScreen()
                                2 -> AnimalMovementScreen()
                            }
                        }
                        NavigationBar(modifier = Modifier.fillMaxWidth()) {
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null) },
                            label = { Text("Vaccination") },
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 }
                        )
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.MonitorWeight, contentDescription = null) },
                            label = { Text("Weight In") },
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 }
                        )
                        NavigationBarItem(
                            icon = { Icon(Icons.Default.DirectionsWalk, contentDescription = null) },
                            label = { Text("Movement") },
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 }
                        )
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
        if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN) return super.onKeyDown(keyCode, event)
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
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true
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
    }

    override fun onResume() {
        super.onResume()
        if (currentTabForLocation == 0 && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates()
        }
    }

    override fun onDestroy() {
        stopContinuousScan()
        stopLocationUpdates()
        rfidSerial.close()
        super.onDestroy()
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
