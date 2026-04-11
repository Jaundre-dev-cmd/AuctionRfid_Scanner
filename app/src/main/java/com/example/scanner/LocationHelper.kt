package vet.buffalo.scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Criteria
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.core.content.ContextCompat
import java.util.function.Consumer

private const val TAG = "ScannerLocation"
private const val PREFS_LOCATION = "scanner_location"
private const val KEY_MANUAL_LAT = "manual_lat"
private const val KEY_MANUAL_LNG = "manual_lng"

/**
 * Manages GPS location tracking for the scanner app.
 *
 * Extracted from MainActivity to keep location logic in a single file.
 * Shares [latestLocation] and [manualLocation] state with the caller
 * so that compose UI and tag-ingestion code observe the same values.
 */
class LocationHelper(
    private val context: Context,
    val latestLocation: MutableState<Location?>,
    val manualLocation: MutableState<Pair<Double, Double>?>,
    private val mainHandler: Handler
) {

    private var backgroundLocationListener: LocationListener? = null
    private var locationManager: LocationManager? = null
    private var locationPollRunnable: Runnable? = null
    private val locationPollIntervalMs = 2000L
    private var locationPollCount = 0

    fun loadManualLocationFromPrefs() {
        val prefs = context.getSharedPreferences(PREFS_LOCATION, Context.MODE_PRIVATE)
        val lat = prefs.getString(KEY_MANUAL_LAT, null)?.toDoubleOrNull()
        val lng = prefs.getString(KEY_MANUAL_LNG, null)?.toDoubleOrNull()
        if (lat != null && lng != null) manualLocation.value = Pair(lat, lng)
    }

    fun saveManualLocationToPrefs() {
        context.getSharedPreferences(PREFS_LOCATION, Context.MODE_PRIVATE).edit().apply {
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
    fun getLocationFromAnyProvider(lm: LocationManager, logDetail: Boolean = false): Location? {
        var best: Location? = null
        val providers = try { lm.getProviders(true) } catch (_: SecurityException) { emptyList<String>() }
        if (logDetail) Log.d(TAG, "getLocationFromAnyProvider: enabled providers=$providers")
        for (provider in providers) {
            try {
                val loc = lm.getLastKnownLocation(provider)
                if (loc != null && (best == null || loc.time > best!!.time)) best = loc
            } catch (_: SecurityException) { }
        }
        val criteriaFine = Criteria().apply { accuracy = Criteria.ACCURACY_FINE }
        val bestFine = try { lm.getBestProvider(criteriaFine, true) } catch (_: Exception) { null }
        if (logDetail) Log.d(TAG, "getLocationFromAnyProvider: getBestProvider(FINE)=$bestFine")
        for (p in listOf(bestFine, try { lm.getBestProvider(Criteria().apply { accuracy = Criteria.ACCURACY_COARSE }, true) } catch (_: Exception) { null })) {
            if (p != null) {
                try {
                    val loc = lm.getLastKnownLocation(p)
                    if (loc != null && (best == null || loc.time > best!!.time)) best = loc
                } catch (_: SecurityException) { }
            }
        }
        if (best == null && logDetail) Log.d(TAG, "getLocationFromAnyProvider: no location from any provider (device has no cached fix yet)")
        return best
    }

    /** Start location updates using built-in GPS only (no Play Services). Best effort to get a fix. */
    fun startLocationUpdates() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        if (backgroundLocationListener != null) return

        val lm = locationManager ?: (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager).also { locationManager = it }
        if (lm == null) return

        val last = getLocationFromAnyProvider(lm, logDetail = true)
        if (last != null) {
            latestLocation.value = last
            Log.d(TAG, "startLocationUpdates: lastKnown lat=${last.latitude} lng=${last.longitude} provider=${last.provider}")
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                latestLocation.value = location
                Log.d(TAG, "LocationManager update: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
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
                    Log.d(TAG, "startLocationUpdates: registered provider=$provider (0ms, 0m)")
                } catch (_: Exception) { }
            }
            if (providers.isEmpty()) {
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, listener, Looper.getMainLooper())
                    Log.d(TAG, "startLocationUpdates: GPS registered (0ms, 0m)")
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
                        Log.d(TAG, "location poll: got lastKnown lat=${loc.latitude} lng=${loc.longitude} provider=${loc.provider}")
                    } else {
                        locationPollCount++
                        if (locationPollCount % 5 == 1) Log.d(TAG, "location poll: still no fix (poll #$locationPollCount — first fix can take 1–2 min outdoors)")
                    }
                    mainHandler.postDelayed(this, locationPollIntervalMs)
                }
            }
            mainHandler.post(locationPollRunnable!!)
            Log.d(TAG, "startLocationUpdates: polling all providers now and every ${locationPollIntervalMs}ms")

            if (Build.VERSION.SDK_INT >= 30) {
                val consumer = Consumer<Location> { location ->
                    if (location != null) {
                        latestLocation.value = location
                        Log.d(TAG, "getCurrentLocation callback: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
                    }
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    try {
                        lm.getCurrentLocation(LocationManager.GPS_PROVIDER, null, context.mainExecutor, consumer)
                        Log.d(TAG, "startLocationUpdates: getCurrentLocation(GPS) requested (API 30+)")
                    } catch (e: Exception) {
                        Log.w(TAG, "startLocationUpdates: getCurrentLocation(GPS) failed", e)
                    }
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    try {
                        lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, null, context.mainExecutor, consumer)
                        Log.d(TAG, "startLocationUpdates: getCurrentLocation(NETWORK) requested (API 30+)")
                    } catch (e: Exception) {
                        Log.w(TAG, "startLocationUpdates: getCurrentLocation(NETWORK) failed", e)
                    }
                }
            } else {
                val oneShotListener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        latestLocation.value = location
                        Log.d(TAG, "requestSingleUpdate callback: lat=${location.latitude} lng=${location.longitude} provider=${location.provider}")
                        try { lm.removeUpdates(this) } catch (_: SecurityException) { }
                    }
                    override fun onProviderDisabled(provider: String) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    try {
                        lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, oneShotListener, Looper.getMainLooper())
                        Log.d(TAG, "startLocationUpdates: requestSingleUpdate(GPS) requested (API <30)")
                    } catch (e: Exception) {
                        Log.w(TAG, "startLocationUpdates: requestSingleUpdate(GPS) failed", e)
                    }
                }
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                    try {
                        lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, oneShotListener, Looper.getMainLooper())
                        Log.d(TAG, "startLocationUpdates: requestSingleUpdate(NETWORK) requested (API <30)")
                    } catch (e: Exception) {
                        Log.w(TAG, "startLocationUpdates: requestSingleUpdate(NETWORK) failed", e)
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "startLocationUpdates: SecurityException", e)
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
        Log.d(TAG, "stopLocationUpdates")
    }
}
