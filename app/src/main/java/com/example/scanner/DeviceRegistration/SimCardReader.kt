package vet.buffalo.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat

private const val TAG = "SimCardReader"

/**
 * Utility object for reading SIM card identifiers from the device.
 *
 * Requires READ_PHONE_STATE permission. All methods return null gracefully
 * if the permission is not granted, no SIM is present, or any error occurs.
 */
object SimCardReader {

    /**
     * Returns the ICCID (Integrated Circuit Card Identifier) of the primary SIM card.
     * The ICCID is a unique 19-20 digit number printed on the physical SIM card.
     *
     * Returns null if:
     *   - READ_PHONE_STATE permission is not granted
     *   - No SIM card is present in the device
     *   - The device uses an eSIM that does not expose an ICCID
     *   - Any SecurityException or other error occurs
     */
    fun getIccid(context: Context): String? {
        return try {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasPermission) {
                Log.d(TAG, "READ_PHONE_STATE not granted — ICCID unavailable")
                return null
            }

            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: run {
                    Log.d(TAG, "TelephonyManager unavailable")
                    return null
                }

            val iccid = tm.simSerialNumber
            if (iccid.isNullOrBlank()) {
                Log.d(TAG, "ICCID is null or blank (no SIM or eSIM)")
                return null
            }

            Log.d(TAG, "ICCID read successfully (${iccid.length} digits)")
            iccid
        } catch (e: SecurityException) {
            Log.d(TAG, "ICCID blocked (SecurityException): ${e.message}")
            null
        } catch (e: Exception) {
            Log.d(TAG, "ICCID unavailable: ${e.message}")
            null
        }
    }

    /**
     * Returns the name of the mobile carrier the device is currently registered on.
     * Useful for diagnostics and logging alongside the ICCID.
     *
     * Returns null if no SIM is present or any error occurs.
     */
    fun getCarrierName(context: Context): String? {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkOperatorName?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.d(TAG, "Carrier name unavailable: ${e.message}")
            null
        }
    }
}
