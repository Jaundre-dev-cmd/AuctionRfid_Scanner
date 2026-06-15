package vet.buffalo.scanner.data.mapper

import android.content.ContentValues
import android.database.Cursor
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus

/**
 * Converts a database Cursor row into a ScannedTag object.
 */
internal fun Cursor.toScannedTag(
    markNumberOverride: Int? = null,
    markNameOverride: String? = null
): ScannedTag {
    // Helper functions to safely get values from the cursor
    fun str(col: String): String? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getString(idx)
    }

    fun dbl(col: String): Double? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getDouble(idx)
    }

    fun lng(col: String): Long? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getLong(idx)
    }

    fun int(col: String): Int? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getInt(idx)
    }

    // Parse the SyncStatus enum safely
    val statusStr = str("sync_status")
    val status = if (statusStr != null) {
        runCatching { SyncStatus.valueOf(statusStr) }.getOrDefault(SyncStatus.PENDING)
    } else {
        SyncStatus.PENDING
    }

    return ScannedTag(
        id = getString(getColumnIndexOrThrow("id")),
        tagId = getString(getColumnIndexOrThrow("tag_id")),
        timestamp = getLong(getColumnIndexOrThrow("timestamp")),
        latitude = dbl("latitude"),
        longitude = dbl("longitude"),
        weight = dbl("weight"),
        visualTagNumber = str("visual_tag_number"),
        syncStatus = status,
        sex = str("sex"),
        dob = str("dob"),
        isPregnant = int("is_pregnant")?.let { it == 1 },
        notes = str("notes"),
        dosage = dbl("dosage"),
        dosageUnit = str("dosage_unit") ?: "ml",
        administeredBy = str("administered_by"),
        administeredByPersonId = lng("administered_by_person_id"),
        signedBy = str("signed_by"),
        signedByPersonId = lng("signed_by_person_id"),
        animalUuid = str("animal_uuid"),
        markNumber = markNumberOverride ?: int("mark_number") ?: 1,
        markName = markNameOverride ?: str("mark_name")
    )
}

/**
 * Converts a ScannedTag into ContentValues for an INSERT operation.
 */
internal fun ScannedTag.toScanInsertValues(
    sessionId: String,
    vaccineName: String? = null,
    cachedPayload: String? = null,
    markNumber: Int = 1
): ContentValues {
    return ContentValues().apply {
        put("id", id)
        put("session_id", sessionId)
        put("tag_id", tagId)
        put("timestamp", timestamp)
        putNullable("latitude", latitude)
        putNullable("longitude", longitude)
        putNullable("weight", weight)
        putNullable("visual_tag_number", visualTagNumber)
        put("sync_status", syncStatus.name)
        putNullable("vaccine_name", vaccineName)
        putNullable("sex", sex)
        putNullable("dob", dob)
        putNullableBool("is_pregnant", isPregnant)
        putNullable("cached_payload", cachedPayload)
        put("mark_number", markNumber)
        putNullable("mark_name", markName)
        putNullable("notes", notes)
        putNullable("dosage", dosage)
        putNullable("dosage_unit", dosageUnit)
        putNullable("administered_by", administeredBy)
        putNullable("administered_by_person_id", administeredByPersonId)
        putNullable("signed_by", signedBy)
        putNullable("signed_by_person_id", signedByPersonId)
        putNullable("animal_uuid", animalUuid)
    }
}

/**
 * Converts a ScannedTag into ContentValues for an UPDATE operation.
 */
internal fun ScannedTag.toScanUpdateValues(): ContentValues {
    return ContentValues().apply {
        put("timestamp", timestamp)
        putNullable("latitude", latitude)
        putNullable("longitude", longitude)
        putNullable("weight", weight)
        putNullable("visual_tag_number", visualTagNumber)
        putNullable("sex", sex)
        putNullable("dob", dob)
        putNullableBool("is_pregnant", isPregnant)
        putNullable("notes", notes)
        putNullable("dosage", dosage)
        putNullable("dosage_unit", dosageUnit)
        putNullable("administered_by", administeredBy)
        putNullable("administered_by_person_id", administeredByPersonId)
        putNullable("signed_by", signedBy)
        putNullable("signed_by_person_id", signedByPersonId)
        putNullable("animal_uuid", animalUuid)
        put("mark_number", markNumber)
        putNullable("mark_name", markName)
        put("sync_status", syncStatus.name)
    }
}