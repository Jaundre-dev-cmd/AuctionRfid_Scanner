package vet.buffalo.scanner.data

import android.content.Context
import android.util.Log
import vet.buffalo.scanner.ScannedTag

private const val TAG = "TagHistoryManager"

/**
 * Looks up previously scanned data for a tag and merges it into a new [ScannedTag].
 *
 * All stored fields (visualTagNumber, weight, sex, dob, isPregnant) are always
 * carried forward regardless of which session functions are currently active.
 * This ensures the user always sees the full history when rescanning a tag.
 */
object TagHistoryManager {

    /**
     * Attempts to find a previously scanned tag in the local registry and returns
     * a [ScannedTag] pre-filled with all stored data.  If no history exists,
     * returns a blank [ScannedTag] with only the scan-time fields populated.
     */
    fun buildTagFromHistory(
        context: Context,
        scanDb: ScanDatabaseHelper,
        scanId: String,
        tagId: String,
        latitude: Double?,
        longitude: Double?,
        markNumber: Int,
        markName: String?,
        vaccineName: String?
    ): ScannedTag {
        val email = UserScanFilter.currentUserEmail(context)
        val knownTag = try {
            scanDb.findRfidTag(tagId, email)
        } catch (e: Exception) {
            Log.e(TAG, "rfid_tags lookup failed for $tagId — treating as new tag", e)
            null
        }

        if (knownTag == null) {
            return ScannedTag(
                id = scanId,
                tagId = tagId,
                latitude = latitude,
                longitude = longitude,
                markNumber = markNumber,
                markName = markName,
                vaccineName = vaccineName
            )
        }

        Log.d(TAG, "tag=$tagId found — pre-filling: visual=${knownTag.visualTagNumber}, " +
                "weight=${knownTag.weight}, sex=${knownTag.sex}, dob=${knownTag.dob}, " +
                "pregnant=${knownTag.isPregnant}")

        return ScannedTag(
            id = scanId,
            tagId = tagId,
            latitude = latitude,
            longitude = longitude,
            weight = knownTag.weight,
            visualTagNumber = knownTag.visualTagNumber,
            sex = knownTag.sex,
            dob = knownTag.dob,
            isPregnant = knownTag.isPregnant,
            markNumber = markNumber,
            markName = markName,
            vaccineName = vaccineName
        )
    }
}
