package vet.buffalo.scanner

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone

/**
 * Generates a stable unique fingerprint for this physical scanner device.
 * Format mirrors the web app: <id>||mobile||<touch>||<touch>||AndroidApp||Android||<lang>||<WxH>||<timezone>||<api>||1||<manufacturer>
 * Generated once, cached permanently. Forces regeneration if format is outdated.
 */
object DeviceFingerprint {

    private const val PREFS_KEY = "scanner_device_prefs"
    private const val KEY_FINGERPRINT = "device_fingerprint"
    private const val KEY_HASH = "device_fingerprint_hash"
    // Bump this when the fingerprint format changes so old caches regenerate
    private const val FORMAT_VERSION = "v3"
    private const val KEY_FORMAT_VERSION = "fingerprint_format_version"

    /** Returns Pair(fingerprint_b64, fingerprintHash) — stable for this device. */
    fun get(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS_KEY, Context.MODE_PRIVATE)

        val cachedVersion = prefs.getString(KEY_FORMAT_VERSION, null)
        val cached = prefs.getString(KEY_FINGERPRINT, null)
        val cachedHash = prefs.getString(KEY_HASH, null)

        if (cachedVersion == FORMAT_VERSION && cached != null && cachedHash != null) {
            return Pair(cached, cachedHash)
        }

        // Build rich device info string matching web app format:
        // scanner_<androidId>||mobile||true||true||AndroidApp||Android||<lang>||<WxH>||<timezone>||<apiLevel>||1||<manufacturer>
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown"

        val lang = Locale.getDefault().toLanguageTag().replace("_", "-")
        val timezone = TimeZone.getDefault().id
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val apiLevel = Build.VERSION.SDK_INT

        val screenSize = try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getMetrics(metrics)
            "${metrics.widthPixels}x${metrics.heightPixels}"
        } catch (_: Exception) { "0x0" }

        val rawFingerprint = "scanner_$androidId" +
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
            "||$manufacturer"

        val fingerprintB64 = android.util.Base64.encodeToString(
            rawFingerprint.toByteArray(),
            android.util.Base64.NO_WRAP
        )

        val hash = MessageDigest.getInstance("SHA-256")
            .digest(rawFingerprint.toByteArray())
            .joinToString("") { "%02x".format(it) }

        prefs.edit()
            .putString(KEY_FINGERPRINT, fingerprintB64)
            .putString(KEY_HASH, hash)
            .putString(KEY_FORMAT_VERSION, FORMAT_VERSION)
            .apply()

        return Pair(fingerprintB64, hash)
    }
}
