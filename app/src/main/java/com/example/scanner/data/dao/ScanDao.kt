package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SCANS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SESSIONS
import vet.buffalo.scanner.data.PendingScan
import vet.buffalo.scanner.data.ScanTableRow
import vet.buffalo.scanner.data.mapper.toScannedTag
import vet.buffalo.scanner.data.mapper.toScanInsertValues
import vet.buffalo.scanner.data.mapper.toScanUpdateValues

internal class ScanDao(
    private val db: SQLiteDatabase
) {
    fun insertScan(
        sessionId: String,
        scan: ScannedTag,
        vaccineName: String? = null,
        cachedPayload: String? = null,
        markNumber: Int = 1
    ) {
        db.insertWithOnConflict(
            TABLE_SCANS,
            null,
            scan.toScanInsertValues(
                sessionId = sessionId,
                vaccineName = vaccineName,
                cachedPayload = cachedPayload,
                markNumber = markNumber
            ),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun updateScan(scan: ScannedTag) {
        db.update(
            TABLE_SCANS,
            scan.toScanUpdateValues(),
            "id = ?",
            arrayOf(scan.id)
        )
    }

    fun updateSyncStatus(scanId: String, syncStatus: SyncStatus) {
        db.update(
            TABLE_SCANS,
            ContentValues().apply { put("sync_status", syncStatus.name) },
            "id = ?",
            arrayOf(scanId)
        )
    }

    fun updateCachedPayload(scanId: String, payload: String) {
        db.update(
            TABLE_SCANS,
            ContentValues().apply { put("cached_payload", payload) },
            "id = ?",
            arrayOf(scanId)
        )
    }

    fun getPendingScans(): List<PendingScan> {
        val result = mutableListOf<PendingScan>()

        db.rawQuery(
            """
            SELECT id, cached_payload
            FROM $TABLE_SCANS
            WHERE sync_status IN ('PENDING', 'FAILED')
              AND cached_payload IS NOT NULL
            ORDER BY timestamp ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    PendingScan(
                        id = cursor.getString(0),
                        cachedPayload = cursor.getString(1)
                    )
                )
            }
        }

        return result
    }

    fun deleteScan(scanId: String) {
        db.delete(TABLE_SCANS, "id = ?", arrayOf(scanId))
    }

    fun deleteAllScans(userEmail: String? = null) {
        if (userEmail != null) {
            db.execSQL(
                "DELETE FROM $TABLE_SCANS WHERE session_id IN " +
                    "(SELECT id FROM $TABLE_SESSIONS WHERE user_email = ?)",
                arrayOf(userEmail)
            )
        } else {
            db.delete(TABLE_SCANS, null, null)
        }
    }

    fun clearAllScansAndSessions() {
        db.delete(TABLE_SCANS, null, null)
        db.delete(TABLE_SESSIONS, null, null)
    }

    fun getScansForSession(sessionId: String): List<ScannedTag> {
        val result = mutableListOf<ScannedTag>()

        db.rawQuery(
            """
            SELECT id, tag_id, timestamp, latitude, longitude, weight, visual_tag_number, sync_status,
                   sex, dob, is_pregnant, notes, dosage, dosage_unit,
                   administered_by, administered_by_person_id, signed_by, signed_by_person_id,
                   animal_uuid, mark_number, mark_name
            FROM $TABLE_SCANS
            WHERE session_id = ?
            ORDER BY timestamp DESC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toScannedTag())
            }
        }

        return result
    }

    fun getAllScansNewestFirst(): List<ScannedTag> {
        val result = mutableListOf<ScannedTag>()

        db.rawQuery(
            """
            SELECT id, tag_id, timestamp, latitude, longitude, weight, visual_tag_number, sync_status,
                   sex, dob, is_pregnant, notes, dosage, dosage_unit,
                   administered_by, administered_by_person_id, signed_by, signed_by_person_id,
                   animal_uuid, mark_number, mark_name
            FROM $TABLE_SCANS
            ORDER BY timestamp DESC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toScannedTag())
            }
        }

        return result
    }

    fun getAllScansFlat(
        userEmail: String? = null,
        markNames: Map<Int, String> = emptyMap()
    ): List<ScanTableRow> {
        val result = mutableListOf<ScanTableRow>()
        val whereClause = if (userEmail != null) "WHERE s.user_email = ?" else ""
        val args = if (userEmail != null) arrayOf(userEmail) else null

        db.rawQuery(
            """
            SELECT
                c.id, c.tag_id, c.timestamp, c.latitude, c.longitude,
                c.weight, c.visual_tag_number, c.sync_status,
                c.sex, c.dob, c.is_pregnant, c.notes,
                c.dosage, c.dosage_unit, c.administered_by, c.administered_by_person_id,
                c.signed_by, c.signed_by_person_id,
                c.animal_uuid,
                c.vaccine_name AS scan_vaccine,
                c.mark_number,
                c.mark_name,
                s.created_at AS sess_created,
                s.vaccine_name AS sess_vaccine
            FROM $TABLE_SCANS c
            JOIN $TABLE_SESSIONS s ON s.id = c.session_id
            $whereClause
            ORDER BY c.timestamp DESC
            """.trimIndent(),
            args
        ).use { cursor ->
            val sessDateIdx = cursor.getColumnIndexOrThrow("sess_created")
            val scanVaccIdx = cursor.getColumnIndex("scan_vaccine")
            val sessVaccIdx = cursor.getColumnIndex("sess_vaccine")
            val markNumIdx = cursor.getColumnIndex("mark_number")
            val markNameIdx = cursor.getColumnIndex("mark_name")

            while (cursor.moveToNext()) {
                val markNumber = if (markNumIdx < 0 || cursor.isNull(markNumIdx)) 1 else cursor.getInt(markNumIdx)
                val savedMarkName = if (markNameIdx < 0 || cursor.isNull(markNameIdx)) null else cursor.getString(markNameIdx)
                val resolvedMarkName = savedMarkName ?: markNames[markNumber]

                val vaccineName = when {
                    scanVaccIdx >= 0 && !cursor.isNull(scanVaccIdx) -> cursor.getString(scanVaccIdx)
                    sessVaccIdx >= 0 && !cursor.isNull(sessVaccIdx) -> cursor.getString(sessVaccIdx)
                    else -> null
                }

                result.add(
                    ScanTableRow(
                        scan = cursor.toScannedTag(
                            markNumberOverride = markNumber,
                            markNameOverride = resolvedMarkName
                        ),
                        sessionDate = cursor.getLong(sessDateIdx),
                        vaccineName = vaccineName
                    )
                )
            }
        }

        return result
    }
}
