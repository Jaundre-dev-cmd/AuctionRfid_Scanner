package vet.buffalo.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.content.ContextCompat
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone

private const val TAG = "DeviceFingerprint"

/**
 * Generates the most stable unique fingerprint possible for this physical device.
 *
 * Priority chain (best → fallback):
 *   1. IMEI          — survives factory reset; available on Android ≤ 9 with READ_PHONE_STATE
 *   2. Serial number — survives factory reset; available on Android ≤ 9 with READ_PHONE_STATE
 *   3. ANDROID_ID    — resets on factory reset; always available, no permission needed
 *
 * Whichever ID is used, it is combined with hardware constants (manufacturer, model, screen)
 * and hashed with SHA-256 to produce the final fingerprint.
 *
 * Result is cached permanently in SharedPreferences. FORMAT_VERSION controls cache invalidation
 * when the algorithm changes — bumping it forces a recalculation on next launch.
 */
object DeviceFingerprint {

    private const val PREFS_KEY          = "scanner_device_prefs"
    private const val KEY_FINGERPRINT    = "device_fingerprint"
    private const val KEY_HASH           = "device_fingerprint_hash"
    private const val KEY_FORMAT_VERSION = "fingerprint_format_version"
    private const val KEY_ID_SOURCE      = "fingerprint_id_source"
    // Bump when the fingerprint format changes so stale caches regenerate.
    private const val FORMAT_VERSION     = "v5"

    /** Returns Pair(fingerprint_b64, fingerprintHash) — as stable as the hardware allows. */
    fun get(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_KEY, Context.MODE_PRIVATE)

        val cachedVersion = prefs.getString(KEY_FORMAT_VERSION, null)
        val cached        = prefs.getString(KEY_FINGERPRINT, null)
        val cachedHash    = prefs.getString(KEY_HASH, null)

        if (cachedVersion == FORMAT_VERSION && cached != null && cachedHash != null) {
            return Pair(cached, cachedHash)
        }

        // ── 1. Try hardware IDs (survive factory reset) ──────────────────────
        val (hardwareId, idSource) = resolveHardwareId(context)

        // ── 2. Collect stable device constants ───────────────────────────────
        val lang         = Locale.getDefault().toLanguageTag().replace("_", "-")
        val timezone     = TimeZone.getDefault().id
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model        = Build.MODEL
        val apiLevel     = Build.VERSION.SDK_INT

        val screenSize = try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getMetrics(metrics)
            "${metrics.widthPixels}x${metrics.heightPixels}"
        } catch (_: Exception) { "0x0" }

        // ── 3. Read SIM ICCID (stable per physical SIM card) ─────────────────
        val iccid = SimCardReader.getIccid(context) ?: "unknown"

        // ── 4. Build the raw fingerprint string ───────────────────────────────
        // Format: scanner_<hardwareId>||mobile||true||true||AndroidApp||Android||<lang>||<WxH>||<timezone>||<api>||1||<manufacturer>||<model>||<iccid>
        val rawFingerprint = "scanner_$hardwareId" +
            "||mobile" +
            "||true" +
            "||true" +
            "||AndroidApp" +
            "||Android" +
            "||$lang" +
            "||$screenSize" +
            "||$timezone" +
            "||$apiLevel" +
            "||1" +
            "||$manufacturer" +
            "||$model" +
            "||$iccid"

        val fingerprintB64 = android.util.Base64.encodeToString(
            rawFingerprint.toByteArray(),
            android.util.Base64.NO_WRAP
        )

        val hash = MessageDigest.getInstance("SHA-256")
            .digest(rawFingerprint.toByteArray())
            .joinToString("") { "%02x".format(it) }

        prefs.edit()
            .putString(KEY_FINGERPRINT,    fingerprintB64)
            .putString(KEY_HASH,           hash)
            .putString(KEY_FORMAT_VERSION, FORMAT_VERSION)
            .putString(KEY_ID_SOURCE,      idSource)
            .apply()

        Log.d(TAG, "Fingerprint generated using $idSource — hash=$hash")
        return Pair(fingerprintB64, hash)
    }

    /**
     * Returns the best available unique hardware ID and a human-readable source label.
     * Priority: IMEI → Serial Number → ANDROID_ID
     */
    private fun resolveHardwareId(context: Context): Pair<String, String> {
        val hasPhonePermission = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPhonePermission) {
            // ── Try IMEI (best — survives factory reset) ─────────────────────
            val imei = tryGetImei(context)
            if (!imei.isNullOrBlank() && imei != "unknown") {
                Log.d(TAG, "Using IMEI as device ID")
                return Pair(imei, "IMEI")
            }

            // ── Try Serial Number (good — survives factory reset) ─────────────
            val serial = tryGetSerial()
            if (!serial.isNullOrBlank() && serial != "unknown" && serial != Build.UNKNOWN) {
                Log.d(TAG, "Using Serial as device ID")
                return Pair(serial, "SERIAL")
            }
        } else {
            Log.d(TAG, "READ_PHONE_STATE not granted — falling back to ANDROID_ID")
        }

        // ── Fallback: ANDROID_ID (resets on factory reset) ───────────────────
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown"
        Log.d(TAG, "Using ANDROID_ID as device ID")
        return Pair(androidId, "ANDROID_ID")
    }

    /** Reads IMEI, handling API-level differences. Returns null if unavailable or blocked. */
    private fun tryGetImei(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                tm.imei  // Android 8+ — blocked on 10+ without privileged permission
            } else {
                @Suppress("DEPRECATION")
                tm.deviceId
            }
        } catch (e: SecurityException) {
            Log.d(TAG, "IMEI blocked (SecurityException): ${e.message}")
            null
        } catch (e: Exception) {
            Log.d(TAG, "IMEI unavailable: ${e.message}")
            null
        }
    }

    /** Reads the hardware serial number. Returns null if unavailable or blocked. */
    private fun tryGetSerial(): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Build.getSerial()  // Android 8+ — blocked on 10+ without privileged permission
            } else {
                @Suppress("DEPRECATION")
                Build.SERIAL
            }
        } catch (e: SecurityException) {
            Log.d(TAG, "Serial blocked (SecurityException): ${e.message}")
            null
        } catch (e: Exception) {
            Log.d(TAG, "Serial unavailable: ${e.message}")
            null
        }
    }
}
