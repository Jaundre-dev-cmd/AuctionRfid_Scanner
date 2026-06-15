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
import vet.buffalo.scanner.data.repositories.ScanRepository
import vet.buffalo.scanner.data.repositories.SyncRepository
import java.util.UUID

private const val TAG = "ScannerLocation"

/**
 * Manages uploading scans to the backend API and retrying failed uploads.
 */
class ScanSyncManager(
    private val context: Context,
    private val lifecycleScope: LifecycleCoroutineScope,
    private val scannedTags: SnapshotStateList<ScannedTag>,
    private val scanRepository: ScanRepository,
    private val syncRepository: SyncRepository,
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

    fun syncTagImmediately(tag: ScannedTag) {
        lifecycleScope.launch {
            fun updateStatus(newStatus: SyncStatus) {
                val idx = scannedTags.indexOfFirst { it.id == tag.id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                Log.d(TAG, "syncTagImmediately: status=$newStatus tag=${tag.tagId}")
            }
            try {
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
                val medicineDosages = selectedMedicineDosages.value
                val vaccines: List<vet.buffalo.scanner.api.VaccineEntry>? =
                    activeMedicines.takeIf { it.isNotEmpty() }?.mapIndexed { index, medicine ->
                        vet.buffalo.scanner.api.VaccineEntry(
                            medicineId                = medicine.id,
                            dosage                    = medicineDosages.getOrNull(index) ?: 0.0,
                            administeredAt            = scannedAtStr,
                            administeredByPersonId    = tag.administeredByPersonId,
                            signedByPersonId          = tag.signedByPersonId
                        )
                    }

                val sessionPersonId = selectedPersonId.value
                val sessionBunrId   = selectedBunrId.value
                val tagMark = if (groupsActive.value) tag.markNumber else null

                val bulkTag = vet.buffalo.scanner.api.BulkScanTag(
                    tagNumber                = tag.tagId,
                    visualTagNumber          = tag.visualTagNumber,
                    scannedAt                = scannedAtStr,
                    latitude                 = tag.latitude,
                    longitude                = tag.longitude,
                    measurements             = measurements,
                    vaccines                 = vaccines,
                    personId                 = sessionPersonId,
                    bunrId                   = sessionBunrId,
                    mark                     = tagMark
                )

                val cachedPayload = retryGson.toJson(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )

                val sessId = activeSessionId.value ?: run {
                    val name = java.text.SimpleDateFormat("'Session' d MMM yyyy, h:mm a", java.util.Locale.getDefault())
                        .format(java.util.Date())
                    val email = getUserEmail()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "unknown"
                    scanRepository.createSession(
                        name = name,
                        vaccineName = if (isVaccinateOn) selectedVaccine.value.ifBlank { null } else null,
                        userEmail = email,
                        personName = selectedPersonName.value,
                        farmName = selectedFarmName.value
                    ).also { activeSessionId.value = it }
                }

                try {
                    scanRepository.saveScan(
                        sessionId     = sessId,
                        scan          = tag,
                        userEmail     = getUserEmail()?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "unknown",
                        vaccineName   = if (isVaccinateOn) selectedVaccine.value.ifBlank { null } else null,
                        cachedPayload = cachedPayload,
                        markNumber    = tag.markNumber ?: 1
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "syncTagImmediately: DB write failed for tag=${tag.tagId}", e)
                }
                onSessionsChanged()

                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(bulkTag))
                )
                if (resp.isSuccessful) {
                    updateStatus(SyncStatus.SYNCED)
                    syncRepository.markSynced(tag.id)
                } else {
                    updateStatus(SyncStatus.FAILED)
                    syncRepository.markFailed(tag.id)
                }
            } catch (e: Exception) {
                Log.e(TAG, "syncTagImmediately: exception for tag=${tag.tagId}", e)
                updateStatus(SyncStatus.FAILED)
                syncRepository.markFailed(tag.id)
            }
        }
    }

    fun retrySingleScan(scanId: String) {
        lifecycleScope.launch {
            val pending = syncRepository.getPendingScans().firstOrNull { it.id == scanId } ?: return@launch
            try {
                val raw = retryGson.fromJson(pending.cachedPayload, vet.buffalo.scanner.api.BulkScanRequest::class.java)
                val tag = raw.tags.firstOrNull()?.copy(
                    tagNumber = normalizeTagNumber(raw.tags.first().tagNumber),
                    latitude  = raw.tags.first().latitude  ?: 0.0,
                    longitude = raw.tags.first().longitude ?: 0.0
                ) ?: return@launch
                val resp = authApi.bulkScan(vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(tag)))
                val newStatus = if (resp.isSuccessful) SyncStatus.SYNCED else SyncStatus.FAILED
                syncRepository.updateSyncStatus(scanId, newStatus)
                val idx = scannedTags.indexOfFirst { it.id == scanId }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = newStatus)
                if (newStatus == SyncStatus.SYNCED) onSessionsChanged()
            } catch (e: Exception) {
                Log.e(TAG, "retrySingleScan: exception for scan=$scanId", e)
            }
        }
    }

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

    suspend fun retrySyncPendingTags() {
        val pending = syncRepository.getPendingScans()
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
            ids.forEach { id -> syncRepository.markSynced(id) }
            ids.forEach { id ->
                val idx = scannedTags.indexOfFirst { it.id == id }
                if (idx >= 0) scannedTags[idx] = scannedTags[idx].copy(syncStatus = SyncStatus.SYNCED)
            }
            anySucceeded = true
        }

        suspend fun markFailed(ids: List<String>) {
            ids.forEach { id -> syncRepository.markFailed(id) }
        }

        suspend fun sendOne(item: TagWithId): Boolean {
            return try {
                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = listOf(item.tag))
                )
                if (resp.isSuccessful) {
                    markSynced(listOf(item.scanId))
                    true
                } else {
                    markFailed(listOf(item.scanId))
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
                val resp = authApi.bulkScan(
                    vet.buffalo.scanner.api.BulkScanRequest(tags = tags)
                )
                when {
                    resp.isSuccessful -> markSynced(ids)
                    resp.code() in 500..599 -> chunk.forEach { item -> sendOne(item) }
                    else -> markFailed(ids)
                }
            } catch (e: Exception) {
                Log.e(TAG, "retrySyncPendingTags: exception sending chunk of ${tags.size}", e)
            }
        }
        if (anySucceeded) onSessionsChanged()
    }

    companion object {
        fun normalizeTagNumber(raw: String): String {
            val digitsOnly = raw.filter { it.isDigit() }
            return when (digitsOnly.length) {
                15   -> digitsOnly
                16   -> if (digitsOnly.startsWith("0")) digitsOnly.drop(1) else digitsOnly.dropLast(1)
                else -> digitsOnly.ifEmpty { raw.filter { it.isLetterOrDigit() || it == '-' } }
            }
        }
    }
}
