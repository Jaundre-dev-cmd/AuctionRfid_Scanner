package vet.buffalo.scanner

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.api.IccDeviceRequest
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.auth.SessionManager

/**
 * Registers the device's SIM card (ICCID) with the server exactly once per device lifetime.
 *
 * Flow:
 *  - On every login/startup, call [ensureRegistered].
 *  - If the ICC device has already been successfully registered (flag saved in SharedPreferences),
 *    the call returns immediately — no network request is made.
 *  - If no SIM card is present (ICCID is null), the call is silently skipped.
 *  - If the user profile ID is not yet available, the call is skipped and retried next session.
 *  - If the API call fails for any reason, the flag is NOT saved, so the next
 *    login/startup will try again automatically until it succeeds.
 */
object IccDeviceRegistrationManager {

    private const val TAG         = "IccDeviceReg"
    private const val PREFS_KEY   = "icc_device_reg"
    private const val KEY_CREATED = "icc_registered"

    fun ensureRegistered(context: Context, scope: CoroutineScope) {
        val prefs = context.getSharedPreferences(PREFS_KEY, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_CREATED, false)) {
            Log.d(TAG, "ICC device already registered — skipping")
            return
        }

        scope.launch {
            try {
                val iccId = SimCardReader.getIccid(context)
                if (iccId.isNullOrBlank()) {
                    Log.d(TAG, "No SIM card present — skipping ICC device registration")
                    return@launch
                }

                val userId = SessionManager(context).getProfile()?.id
                if (userId == null) {
                    Log.d(TAG, "User profile ID not available — will retry next session")
                    return@launch
                }

                val (fingerprint, _) = DeviceFingerprint.get(context)

                val response = withContext(Dispatchers.IO) {
                    authApi.createIccDevice(
                        IccDeviceRequest(
                            userId      = userId,
                            iccId       = iccId,
                            fingerprint = fingerprint
                        )
                    )
                }

                if (response.isSuccessful || response.code() == 201) {
                    prefs.edit().putBoolean(KEY_CREATED, true).apply()
                    Log.d(TAG, "ICC device registered successfully (HTTP ${response.code()})")
                } else {
                    Log.w(TAG, "ICC device registration failed: HTTP ${response.code()} — will retry next session")
                }
            } catch (e: Exception) {
                Log.e(TAG, "ICC device registration error — will retry next session: ${e.message}")
            }
        }
    }
}
