package vet.buffalo.scanner.data.repositories

import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.PendingScan
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.dao.ScanDao

/**
 * Repository for local offline retry state.
 *
 * The actual API call should still live in your sync manager/service. This class only manages
 * the local SQLite rows that say whether a scan is PENDING, FAILED, or SYNCED.
 */
class SyncRepository(
    private val dbHelper: ScanDatabaseHelper
) {
    fun getPendingScans(): List<PendingScan> {
        return ScanDao(dbHelper.readableDatabase).getPendingScans()
    }

    fun storeCachedPayload(scanId: String, payload: String) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).updateCachedPayload(scanId, payload)
        }
    }

    fun markPending(scanId: String) {
        updateSyncStatus(scanId, SyncStatus.PENDING)
    }

    fun markFailed(scanId: String) {
        updateSyncStatus(scanId, SyncStatus.FAILED)
    }

    fun markSynced(scanId: String) {
        updateSyncStatus(scanId, SyncStatus.SYNCED)
    }

    fun updateSyncStatus(scanId: String, syncStatus: SyncStatus) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).updateSyncStatus(scanId, syncStatus)
        }
    }
}
