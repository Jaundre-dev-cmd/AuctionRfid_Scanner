package vet.buffalo.scanner

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.api.RegisterDeviceRequest
import vet.buffalo.scanner.api.authApi


/**
 * Registers this physical device with the server exactly once per device lifetime.
 *
 * Flow:
 *  - On every login/startup, call [ensureRegistered].
 *  - If the device has already been successfully registered (flag saved in SharedPreferences),
 *    the call returns immediately — no network request is made.
 *  - If the API call fails for any reason, the flag is NOT saved, so the next
 *    login/startup will try again automatically until it succeeds.
 */
object DeviceRegistrationManager {

    private const val TAG          = "DeviceReg"
    private const val PREFS_KEY    = "scanner_device_reg"
    private const val KEY_CREATED  = "device_created"

    fun ensureRegistered(context: Context, scope: CoroutineScope) {
        val prefs = context.getSharedPreferences(PREFS_KEY, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_CREATED, false)) {
            Log.d(TAG, "Device already registered — skipping")
            return
        }

        scope.launch {
            try {
                val (fingerprint, _) = DeviceFingerprint.get(context)
                val tag = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

                val response = withContext(Dispatchers.IO) {
                    authApi.createDevice(
                        RegisterDeviceRequest(
                            fingerprint = fingerprint,
                            tag         = tag
                            // version_name intentionally null — server manages versioning
                        )
                    )
                }

                if (response.isSuccessful) {
                    prefs.edit().putBoolean(KEY_CREATED, true).apply()
                    Log.d(TAG, "Device registered successfully (HTTP ${response.code()})")
                } else {
                    Log.w(TAG, "Device registration failed: HTTP ${response.code()} — will retry next session")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Device registration error — will retry next session: ${e.message}")
            }
        }
    }
}
