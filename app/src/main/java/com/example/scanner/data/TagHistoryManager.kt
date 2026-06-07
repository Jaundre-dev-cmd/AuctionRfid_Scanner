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
     * Looks for the scanned RFID tag in the API-loaded animals cache first.
     * This cache contains animals for all farms the user has access to.
     */
    fun findInFarmAnimals(
        scanDb: ScanDatabaseHelper,
        scanId: String,
        tagId: String,
        latitude: Double?,
        longitude: Double?,
        markNumber: Int,
        markName: String?,
        vaccineName: String?,
        dosage: Double? = null,
        dosageUnit: String? = "ml",
        administeredBy: String? = null,
        administeredByPersonId: Long? = null,
        signedBy: String? = null,
        signedByPersonId: Long? = null
    ): ScannedTag? {
        val animal = try {
            scanDb.findAnimalByRfidTag(tagId)
        } catch (e: Exception) {
            Log.e(TAG, "animals lookup failed for $tagId — falling back to scan history", e)
            null
        } ?: return null

        Log.d(
            TAG,
            "tag=$tagId found in farm animals — pre-filling: visual=${animal.visualTag}, " +
                    "sex=${animal.sex}, dob=${animal.dateOfBirth}, farmId=${animal.farmId}"
        )

        return ScannedTag(
            id = scanId,
            tagId = tagId,
            latitude = latitude,
            longitude = longitude,
            visualTagNumber = animal.visualTag,
            sex = animal.sex,
            dob = animal.dateOfBirth,
            notes = animal.notes,
            animalUuid = animal.id,
            markNumber = markNumber,
            markName = markName ?: animal.groupName,
            vaccineName = vaccineName,
            dosage = dosage,
            dosageUnit = dosageUnit,
            administeredBy = administeredBy,
            administeredByPersonId = administeredByPersonId,
            signedBy = signedBy,
            signedByPersonId = signedByPersonId
        )
    }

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
        vaccineName: String?,
        dosage: Double? = null,
        dosageUnit: String? = "ml",
        administeredBy: String? = null,
        administeredByPersonId: Long? = null,
        signedBy: String? = null,
        signedByPersonId: Long? = null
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
                vaccineName = vaccineName,
                dosage = dosage,
                administeredBy = administeredBy,
                administeredByPersonId = administeredByPersonId,
                signedBy = signedBy,
                signedByPersonId = signedByPersonId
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
            vaccineName = vaccineName,
            dosage = dosage,
            dosageUnit = dosageUnit,
            administeredBy = administeredBy,
            administeredByPersonId = administeredByPersonId,
            signedBy = signedBy,
            signedByPersonId = signedByPersonId
        )
    }
}
