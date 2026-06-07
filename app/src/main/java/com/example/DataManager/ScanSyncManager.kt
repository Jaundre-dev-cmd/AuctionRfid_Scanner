package vet.buffalo.scanner

import android.content.Context
import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.lifecycle.LifecycleCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper

private const val TAG = "ScannerLocation"

/**
 * Manages uploading scans to the backend API and retrying failed uploads.
 *
 * Extracted from MainActivity to keep sync logic in a single, testable unit.
 * Receives all required state references via the constructor so it can read
 * and update the same compose state the UI observes.
 */
class ScanSyncManager(
    private val context: Context,
    private val lifecycleScope: LifecycleCoroutineScope,
    private val scannedTags: SnapshotStateList<ScannedTag>,
    private val scanDb: () -> ScanDatabaseHelper?,
    private val vaccinateActive: MutableState<Boolean>,
    private val selectedVaccine: MutableState<String>,
    private val selectedMedicines: MutableState<List<vet.buffalo.scanner.api.Medicine>>,
    private val selectedMedicineDosages: MutableState<List<Double>>,
    private val selectedPersonId: MutableState<Long?>,
    private val selectedBunrId: MutableState<Long?>,
    private val groupsActive: MutableState<Boolean>,
    private val activeSessionId: MutableState<String?>,
    private val isNetworkConnected: MutableState<Boolean>,
    private val onSessionsChanged: () -> Unit,
    private val selectedPersonName: MutableState<String?>,
    private val selectedFarmName: MutableState<String?>,
    private val getUserEmail: () -> String?
) {

    private val retryGson = com.google.gson.GsonBuilder()
        .serializeNulls()
        .serializeSpecialFloatingPointValues()
        .create()

    var syncRetryJob: Job? = null
        private set

    /**
     * Saves [tag] to the local DB (creating a session if needed) and immediately
     * uploads it to the buffer table via the bulk-scan API.
     * Safe to call multiple times for the same tag (DB uses REPLACE, API is idempotent per run).
     */
    fun syncTagImmediately(tag: ScannedTag) {
        lifecycleScope.launch {
            fun updateStatus(newStatus: SyncStatus) {
                val idx = scannedTags.indexOfFirst { it.id == tag.id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                Log.d(TAG, "syncTagImmediately: status=$newStatus tag=${tag.tagId}")
            }
            try {
                val (fingerprint, fingerprintHash) = DeviceFingerprint.get(context)
                val userId = SessionManager(context).getProfile()?.id
                val deviceTz = java.util.TimeZone.getDefault()
                val isoFmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).apply {
                    timeZone = deviceTz
                }
                val dateFmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).apply {
                    timeZone = deviceTz
                }
                val scannedAtStr = isoFmt.format(java.util.Date(tag.timestamp))

                val measurements: List<vet.buffalo.scanner.api.MeasurementEntry>? =
                    tag.weight?.let { w ->
                        listOf(
                            vet.buffalo.scanner.api.MeasurementEntry(
                                measurementDate = dateFmt.format(java.util.Date(tag.timestamp)),
                                value           = w
                            )
                        )
                    }

                val isVaccinateOn = vaccinateActive.value
                val activeMedicines = if (isVaccinateOn) selectedMedicines.value else emptyList()

                val firstMedicineId = activeMedicines.firstOrNull()?.id
                val packageUuidB64: String? = firstMedicineId?.let {
                    android.util.Base64.encodeToString(it.toString().toByteArray(), android.util.Base64.NO_WRAP)
                }

                val medicineDosages = selectedMedicineDosages.value
                val vaccines: List<vet.buffalo.scanner.api.VaccineEntry>? =
                    activeMedicines.takeIf { it.isNotEmpty() }?.mapIndexed { index, medicine ->
                        vet.buffalo.scanner.api.VaccineEntry(
                            medicineId                = medicine.id,
                            medicineName              = medicine.name,
                            medicinePackageUuidB64    = android.util.Base64.encodeToString(
                                medicine.id.toString().toByteArray(), android.util.Base64.NO_WRAP
                            ),
                            isSingleDose              = true,
                            dateOfDose                = scannedAtStr,
                            amount                    = medicineDosages.getOrNull(index) ?: tag.dosage,
                            amountUnit                = tag.dosageUnit ?: "ml",
                            administeredByPersonId    = tag.administeredByPersonId,
                            administeredByPersonLabel = tag.administeredBy,
                            signedByPersonId          = tag.signedByPersonId,
                            signedByPersonLabel       = tag.signedBy
                        )
                    }

                val visualTagNumber = tag.visualTagNumber?.ifBlank { null }
                val sessionPersonId = selectedPersonId.value
                val sessionBunrId = selectedBunrId.value
                val tagMark: String? = if (groupsActive.value) {
                    tag.markName?.ifBlank { null } ?: "Group ${tag.markNumber}"
                } else {
                    tag.markName // Use pre-filled group from animal data if any
                }

                val tagJsonString: String? =
                    if (measurements != null || vaccines != null || visualTagNumber != null || tag.sex != null || tag.dob != null
                        || tag.isPregnant != null || sessionPersonId != null || sessionBunrId != null || tagMark != null
                        || tag.notes != null || tag.animalUuid != null) {
                        com.google.gson.GsonBuilder()
                            .serializeNulls()
                            .create()
                            .toJson(
                                vet.buffalo.scanner.api.TagJsonData(
                                    animalUuid      = tag.animalUuid,
                                    visualTagNumber = visualTagNumber,
                                    sex             = when (tag.sex) { "M" -> "male"; "F" -> "female"; else -> tag.sex },
                                    pregnant        = tag.isPregnant,
                                    dateOfBirth     = tag.dob,
                                    measurements    = measurements,
                                    vaccines        = vaccines,
                                    personId        = sessionPersonId,
                                    bunrId          = sessionBunrId,
                                    mark            = tagMark,
                                    notes           = tag.notes
                                )
                            )
                    } else null

                val bulkTag = vet.buffalo.scanner.api.BulkScanTag(
                    userId                   = userId,
                    tagNumber                = normalizeTagNumber(tag.tagId),
                    scannedAt                = scannedAtStr,
                    synced                   = false,
                    latitude                 = tag.latitude ?: 0.0,
                    longitude                = tag.longitude ?: 0.0,
                    fingerprint              = fingerprint,
                    fingerprintHash          = fingerprintHash,
                    medicinePackageUuidB64   = packageUuidB64,
                    json                     = tagJsonString,
                    personId                 = sessionPersonId,
                    bunrId                   = sessionBunrId,
                    mark                     = tagMark
                )

                val cachedPayload = retryGson.toJson(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )

                val db = scanDb()
                if (db != null) {
                    val sessId = activeSessionId.value ?: run {
                        val name = java.text.SimpleDateFormat("'Session' d MMM yyyy, h:mm a", java.util.Locale.getDefault())
                            .format(java.util.Date())
                        val email = getUserEmail()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "unknown"
                        withContext(Dispatchers.IO) {
                            db.createSession(
                                name = name,
                                vaccineName = if (isVaccinateOn) selectedVaccine.value.ifBlank { null } else null,
                                userEmail = email,
                                personName = selectedPersonName.value,
                                farmName = selectedFarmName.value
                            )
                        }.also { activeSessionId.value = it }
                    }
                    withContext(Dispatchers.IO) {
                        try {
                            db.insertScan(
                                sessionId     = sessId,
                                scan          = tag,
                                vaccineName   = if (isVaccinateOn) selectedVaccine.value.ifBlank { null } else null,
                                cachedPayload = cachedPayload,
                                markNumber    = tag.markNumber
                            )
                            db.upsertRfidTag(
                                tagId           = tag.tagId,
                                visualTagNumber = tag.visualTagNumber,
                                weight          = tag.weight,
                                timestamp       = tag.timestamp,
                                userEmail       = getUserEmail()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "unknown",
                                sex             = tag.sex,
                                dob             = tag.dob,
                                isPregnant      = tag.isPregnant
                            )
                        } catch (e: Exception) {
                            Log.e(TAG, "syncTagImmediately: DB write failed for tag=${tag.tagId}", e)
                        }
                    }
                    onSessionsChanged()
                }

                Log.d(
                    TAG,
                    "bulkScan tag=${bulkTag.tagNumber} person_id=${bulkTag.personId} bunr_id=${bulkTag.bunrId} jsonChars=${bulkTag.json?.length ?: 0}"
                )
                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )
                if (resp.isSuccessful) {
                    Log.d(TAG, "syncTagImmediately: ✓ ${resp.code()} for tag=${tag.tagId}")
                    updateStatus(SyncStatus.SYNCED)
                    val db2 = scanDb()
                    if (db2 != null) {
                        withContext(Dispatchers.IO) {
                            db2.updateSyncStatus(tag.id, SyncStatus.SYNCED)
                        }
                    }
                } else {
                    val errorBody = try { resp.errorBody()?.string() } catch (_: Exception) { null } ?: "(empty)"
                    Log.e(TAG, "syncTagImmediately: ✗ HTTP ${resp.code()} for tag=${tag.tagId} body=$errorBody")
                    updateStatus(SyncStatus.FAILED)
                    val db2 = scanDb()
                    if (db2 != null) {
                        withContext(Dispatchers.IO) {
                            db2.updateSyncStatus(tag.id, SyncStatus.FAILED)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "syncTagImmediately: exception for tag=${tag.tagId}", e)
                fun updateStatus(newStatus: SyncStatus) {
                    val idx = scannedTags.indexOfFirst { it.id == tag.id }
                    if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                }
                updateStatus(SyncStatus.FAILED)
                val db = scanDb()
                if (db != null) {
                    withContext(Dispatchers.IO) {
                        db.updateSyncStatus(tag.id, SyncStatus.FAILED)
                    }
                }
            }
        }
    }

    /**
     * Re-sends a single scan by its scan ID using its cached payload.
     * Called when the user taps a pending row in the My Scans table.
     */
    fun retrySingleScan(scanId: String) {
        lifecycleScope.launch {
            val db = scanDb() ?: return@launch
            val pending = withContext(Dispatchers.IO) {
                db.getPendingScans().firstOrNull { it.id == scanId }
            } ?: return@launch
            try {
                val raw = retryGson.fromJson(pending.cachedPayload, vet.buffalo.scanner.api.BulkScanRequest::class.java)
                val tag = raw.tags.firstOrNull()?.copy(
                    tagNumber = normalizeTagNumber(raw.tags.first().tagNumber),
                    latitude  = raw.tags.first().latitude  ?: 0.0,
                    longitude = raw.tags.first().longitude ?: 0.0
                ) ?: return@launch
                val resp = authApi.bulkScan(vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(tag)))
                val newStatus = if (resp.isSuccessful) SyncStatus.SYNCED else SyncStatus.FAILED
                withContext(Dispatchers.IO) { db.updateSyncStatus(scanId, newStatus) }
                val idx = scannedTags.indexOfFirst { it.id == scanId }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                if (newStatus == SyncStatus.SYNCED) onSessionsChanged()
                Log.d(TAG, "retrySingleScan: ${if (resp.isSuccessful) "✓" else "✗"} scan=$scanId HTTP=${resp.code()}")
            } catch (e: Exception) {
                Log.e(TAG, "retrySingleScan: exception for scan=$scanId", e)
            }
        }
    }

    /**
     * Starts a coroutine that retries all PENDING/FAILED scans every 30 seconds.
     * Safe to call multiple times — cancels the old job first.
     */
    var startupCompleted: Boolean = false

    fun startSyncRetryLoop() {
        syncRetryJob?.cancel()
        syncRetryJob = lifecycleScope.launch {
            while (true) {
                delay(30_000L)
                if (startupCompleted && isNetworkConnected.value) {
                    retrySyncPendingTags()
                }
            }
        }
    }

    fun cancelSyncRetryLoop() {
        syncRetryJob?.cancel()
        syncRetryJob = null
    }

    /**
     * Reads every PENDING or FAILED scan from the local DB that has a cached payload
     * and re-sends them all in a single bulk request.
     *
     * Each cached payload is a BulkScanRequest with one tag. We unwrap all of them,
     * merge into one BulkScanRequest with N tags, and fire a single API call.
     * This is far more efficient than N individual requests when recovering from offline.
     *
     * Chunked at 30 tags per request to stay within server/memory limits.
     */
    suspend fun retrySyncPendingTags() {
        val db = scanDb() ?: return
        val pending = withContext(Dispatchers.IO) {
            db.getPendingScans()
        }
        if (pending.isEmpty()) return
        Log.d(TAG, "retrySyncPendingTags: ${pending.size} pending scan(s) — sending as bulk")

        data class TagWithId(val scanId: String, val tag: vet.buffalo.scanner.api.BulkScanTag)
        val allTags = mutableListOf<TagWithId>()
        for (p in pending) {
            try {
                val raw = retryGson.fromJson(p.cachedPayload, vet.buffalo.scanner.api.BulkScanRequest::class.java)
                raw.tags.forEach { t ->
                    allTags.add(TagWithId(
                        scanId = p.id,
                        tag    = t.copy(
                            tagNumber = normalizeTagNumber(t.tagNumber),
                            latitude  = t.latitude  ?: 0.0,
                            longitude = t.longitude ?: 0.0
                        )
                    ))
                }
            } catch (e: Exception) {
                Log.e(TAG, "retrySyncPendingTags: failed to parse payload for scan=${p.id} — skipping", e)
            }
        }
        if (allTags.isEmpty()) return

        var anySucceeded = false
        val chunkSize = 30

        suspend fun markSynced(ids: List<String>) {
            withContext(Dispatchers.IO) {
                ids.forEach { id -> db.updateSyncStatus(id, SyncStatus.SYNCED) }
            }
            ids.forEach { id ->
                val idx = scannedTags.indexOfFirst { it.id == id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = SyncStatus.SYNCED)
            }
            anySucceeded = true
        }

        suspend fun markFailed(ids: List<String>) {
            withContext(Dispatchers.IO) {
                ids.forEach { id -> db.updateSyncStatus(id, SyncStatus.FAILED) }
            }
        }

        suspend fun sendOne(item: TagWithId): Boolean {
            return try {
                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(item.tag))
                )
                if (resp.isSuccessful) {
                    markSynced(listOf(item.scanId))
                    Log.d(TAG, "retrySyncPendingTags: ✓ individual tag=${item.tag.tagNumber}")
                    true
                } else {
                    markFailed(listOf(item.scanId))
                    Log.w(TAG, "retrySyncPendingTags: ✗ HTTP ${resp.code()} individual tag=${item.tag.tagNumber}")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "retrySyncPendingTags: exception for individual tag=${item.tag.tagNumber}", e)
                false
            }
        }

        allTags.chunked(chunkSize).forEach { chunk ->
            val ids  = chunk.map { it.scanId }
            val tags = chunk.map { it.tag }
            try {
                Log.d(TAG, "retrySyncPendingTags: sending chunk of ${tags.size} tag(s)")
                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = tags)
                )
                when {
                    resp.isSuccessful -> {
                        Log.d(TAG, "retrySyncPendingTags: ✓ chunk of ${tags.size} synced")
                        markSynced(ids)
                    }
                    resp.code() in 500..599 -> {
                        Log.w(TAG, "retrySyncPendingTags: ✗ HTTP ${resp.code()} chunk of ${tags.size} — retrying one-by-one")
                        chunk.forEach { item -> sendOne(item) }
                    }
                    else -> {
                        Log.w(TAG, "retrySyncPendingTags: ✗ HTTP ${resp.code()} for chunk of ${tags.size}")
                        markFailed(ids)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "retrySyncPendingTags: exception sending chunk of ${tags.size}", e)
            }
        }
        if (anySucceeded) onSessionsChanged()
    }

    companion object {
        /**
         * Normalises a raw tag string from any scanner source into a clean, server-safe tag number.
         *
         * FDX-B (ISO 11785) tags are always 15 decimal digits: 3-digit country code + 12-digit
         * individual number. Some readers append a letter (e.g. 'B', 'C', 'G') as a format/check
         * indicator, and some output 16 digits. This function handles all observed variants.
         */
        fun normalizeTagNumber(raw: String): String {
            val digitsOnly = raw.filter { it.isDigit() }
            return when (digitsOnly.length) {
                15   -> digitsOnly
                16   -> {
                    val fixed = if (digitsOnly.startsWith("0")) digitsOnly.drop(1) else digitsOnly.dropLast(1)
                    Log.d("Scanner", "normalizeTagNumber: 16→15 '$digitsOnly' → '$fixed'")
                    fixed
                }
                else -> {
                    if (digitsOnly.isNotEmpty()) {
                        Log.d("Scanner", "normalizeTagNumber: non-standard digit count (${digitsOnly.length}) → '$digitsOnly'")
                        digitsOnly
                    } else {
                        raw.filter { it.isLetterOrDigit() || it == '-' }
                    }
                }
            }
        }
    }
}
