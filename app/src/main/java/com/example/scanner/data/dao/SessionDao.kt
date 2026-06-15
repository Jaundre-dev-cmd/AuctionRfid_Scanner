package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SCANS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SESSIONS
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.data.mapper.putNullable
import vet.buffalo.scanner.data.mapper.toScanInsertValues
import java.util.UUID

internal class SessionDao(
    private val db: SQLiteDatabase
) {
    fun createSession(
        name: String,
        vaccineName: String? = null,
        userEmail: String? = null,
        personName: String? = null,
        farmName: String? = null
    ): String {
        val sessionId = UUID.randomUUID().toString()

        db.insert(
            TABLE_SESSIONS,
            null,
            ContentValues().apply {
                put("id", sessionId)
                put("name", name)
                put("created_at", System.currentTimeMillis())
                putNullable("vaccine_name", vaccineName)
                putNullable("user_email", userEmail)
                putNullable("person_name", personName)
                putNullable("farm_name", farmName)
            }
        )

        return sessionId
    }

    fun saveNewSessionWithScans(
        sessionName: String,
        scans: List<ScannedTag>,
        vaccineName: String? = null
    ): String? {
        if (scans.isEmpty()) return null

        val sessionId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()

        db.insert(
            TABLE_SESSIONS,
            null,
            ContentValues().apply {
                put("id", sessionId)
                put("name", sessionName)
                put("created_at", createdAt)
                putNullable("vaccine_name", vaccineName)
            }
        )

        scans.forEach { scan ->
            db.insertWithOnConflict(
                TABLE_SCANS,
                null,
                scan.toScanInsertValues(
                    sessionId = sessionId,
                    vaccineName = vaccineName,
                    cachedPayload = null,
                    markNumber = scan.markNumber ?: 1
                ),
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }

        return sessionId
    }

    fun getAllSessionsNewestFirst(userEmail: String? = null): List<ScanSession> {
        val result = mutableListOf<ScanSession>()
        val whereClause = if (userEmail != null) "WHERE s.user_email = ?" else ""
        val args = if (userEmail != null) arrayOf(userEmail) else null

        db.rawQuery(
            """
            SELECT s.id, s.name, s.created_at, s.vaccine_name, s.user_email,
                   s.person_name, s.farm_name, COUNT(c.id) AS cnt
            FROM $TABLE_SESSIONS s
            LEFT JOIN $TABLE_SCANS c ON c.session_id = s.id
            $whereClause
            GROUP BY s.id
            ORDER BY s.created_at DESC
            """.trimIndent(),
            args
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val createdIdx = cursor.getColumnIndexOrThrow("created_at")
            val cntIdx = cursor.getColumnIndexOrThrow("cnt")
            val vaccineIdx = cursor.getColumnIndex("vaccine_name")
            val emailIdx = cursor.getColumnIndex("user_email")
            val personIdx = cursor.getColumnIndex("person_name")
            val farmIdx = cursor.getColumnIndex("farm_name")

            while (cursor.moveToNext()) {
                result.add(
                    ScanSession(
                        id = cursor.getString(idIdx),
                        name = cursor.getString(nameIdx),
                        createdAt = cursor.getLong(createdIdx),
                        scanCount = cursor.getInt(cntIdx),
                        vaccineName = if (vaccineIdx < 0 || cursor.isNull(vaccineIdx)) null else cursor.getString(vaccineIdx),
                        userEmail = if (emailIdx < 0 || cursor.isNull(emailIdx)) null else cursor.getString(emailIdx),
                        personName = if (personIdx < 0 || cursor.isNull(personIdx)) null else cursor.getString(personIdx),
                        farmName = if (farmIdx < 0 || cursor.isNull(farmIdx)) null else cursor.getString(farmIdx)
                    )
                )
            }
        }

        return result
    }
}
