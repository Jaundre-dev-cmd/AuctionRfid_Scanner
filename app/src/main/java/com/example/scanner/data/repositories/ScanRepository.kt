package vet.buffalo.scanner.data.repositories

import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.KnownRfidTag
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.data.ScanTableRow
import vet.buffalo.scanner.data.dao.MarkDao
import vet.buffalo.scanner.data.dao.RfidTagDao
import vet.buffalo.scanner.data.dao.ScanDao
import vet.buffalo.scanner.data.dao.SessionDao

/**
 * Business-facing scan repository.
 *
 * Screens/ViewModels should use this class instead of calling the DAOs directly.
 * The DAOs remain small raw-SQL classes; this repository decides which DAOs must
 * be used together and keeps multi-table writes inside one transaction.
 */
class ScanRepository(
    private val dbHelper: ScanDatabaseHelper
) {
    fun createSession(
        name: String,
        vaccineName: String? = null,
        userEmail: String? = null,
        personName: String? = null,
        farmName: String? = null
    ): String {
        val db = dbHelper.writableDatabase
        return db.inTransaction {
            SessionDao(it).createSession(
                name = name,
                vaccineName = vaccineName,
                userEmail = userEmail,
                personName = personName,
                farmName = farmName
            )
        }
    }

    fun saveScan(
        sessionId: String,
        scan: ScannedTag,
        userEmail: String = "unknown",
        vaccineName: String? = null,
        cachedPayload: String? = null,
        markNumber: Int = scan.markNumber ?: 1,
        updateKnownRfidTag: Boolean = true
    ) {
        val db = dbHelper.writableDatabase
        db.inTransaction {
            ScanDao(it).insertScan(
                sessionId = sessionId,
                scan = scan,
                vaccineName = vaccineName,
                cachedPayload = cachedPayload,
                markNumber = markNumber
            )

            if (updateKnownRfidTag) {
                RfidTagDao(it).upsertRfidTag(
                    tagId = scan.tagId,
                    visualTagNumber = scan.visualTagNumber,
                    weight = scan.weight,
                    timestamp = scan.timestamp,
                    userEmail = userEmail,
                    sex = scan.sex,
                    dob = scan.dob,
                    isPregnant = scan.isPregnant
                )
            }
        }
    }

    fun updateScan(scan: ScannedTag) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).updateScan(scan)
        }
    }

    fun deleteScan(scanId: String) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).deleteScan(scanId)
        }
    }

    fun deleteAllScans(userEmail: String? = null) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).deleteAllScans(userEmail)
        }
    }

    fun clearAllScansAndSessions() {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).clearAllScansAndSessions()
        }
    }

    fun updateSyncStatus(scanId: String, syncStatus: SyncStatus) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).updateSyncStatus(scanId, syncStatus)
        }
    }

    fun updateCachedPayload(scanId: String, payload: String) {
        dbHelper.writableDatabase.inTransaction {
            ScanDao(it).updateCachedPayload(scanId, payload)
        }
    }

    fun findKnownRfidTag(tagId: String, userEmail: String? = null): KnownRfidTag? {
        return RfidTagDao(dbHelper.readableDatabase).findRfidTag(tagId, userEmail)
    }

    fun upsertKnownRfidTag(
        tagId: String,
        visualTagNumber: String?,
        weight: Double?,
        timestamp: Long,
        userEmail: String = "unknown",
        sex: String? = null,
        dob: String? = null,
        isPregnant: Boolean? = null
    ) {
        dbHelper.writableDatabase.inTransaction {
            RfidTagDao(it).upsertRfidTag(
                tagId = tagId,
                visualTagNumber = visualTagNumber,
                weight = weight,
                timestamp = timestamp,
                userEmail = userEmail,
                sex = sex,
                dob = dob,
                isPregnant = isPregnant
            )
        }
    }

    fun getAllSessionsNewestFirst(userEmail: String? = null): List<ScanSession> {
        return SessionDao(dbHelper.readableDatabase).getAllSessionsNewestFirst(userEmail)
    }

    fun getScansForSession(sessionId: String): List<ScannedTag> {
        return ScanDao(dbHelper.readableDatabase).getScansForSession(sessionId)
    }

    fun getAllScansNewestFirst(): List<ScannedTag> {
        return ScanDao(dbHelper.readableDatabase).getAllScansNewestFirst()
    }

    fun getAllScansFlat(userEmail: String? = null): List<ScanTableRow> {
        val db = dbHelper.readableDatabase
        val markNames = MarkDao(db).getAllMarkNames()
        return ScanDao(db).getAllScansFlat(userEmail = userEmail, markNames = markNames)
    }

    fun saveNewSessionWithScans(
        sessionName: String,
        scans: List<ScannedTag>,
        vaccineName: String? = null
    ): String? {
        val db = dbHelper.writableDatabase
        return db.inTransaction {
            SessionDao(it).saveNewSessionWithScans(
                sessionName = sessionName,
                scans = scans,
                vaccineName = vaccineName
            )
        }
    }

    fun getMarkName(markNumber: Int): String {
        return MarkDao(dbHelper.readableDatabase).getMarkName(markNumber)
    }

    fun setMarkName(markNumber: Int, name: String) {
        dbHelper.writableDatabase.inTransaction {
            MarkDao(it).setMarkName(markNumber, name)
        }
    }

    fun getAllMarkNames(): Map<Int, String> {
        return MarkDao(dbHelper.readableDatabase).getAllMarkNames()
    }
}
