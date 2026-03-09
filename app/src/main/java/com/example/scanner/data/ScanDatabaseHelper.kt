package vet.buffalo.scanner.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import vet.buffalo.scanner.ScannedTag

private const val DB_NAME = "scanner_data.db"
private const val DB_VERSION = 1
private const val TABLE_SCANS = "scans"

/**
 * Local SQLite database on the device to store scanned tag data.
 * Use "Save scan" to persist the current list; data is loaded on app start.
 */
class ScanDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SCANS (
                id TEXT PRIMARY KEY,
                tag_id TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                latitude REAL,
                longitude REAL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SCANS")
        onCreate(db)
    }

    fun upsertScan(scan: ScannedTag) {
        val values = ContentValues().apply {
            put("id", scan.id)
            put("tag_id", scan.tagId)
            put("timestamp", scan.timestamp)
            if (scan.latitude != null) put("latitude", scan.latitude) else putNull("latitude")
            if (scan.longitude != null) put("longitude", scan.longitude) else putNull("longitude")
        }
        writableDatabase.insertWithOnConflict(TABLE_SCANS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun saveAllScans(scans: List<ScannedTag>) {
        writableDatabase.beginTransaction()
        try {
            for (scan in scans) {
                upsertScan(scan)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun getAllScansNewestFirst(): List<ScannedTag> {
        val result = mutableListOf<ScannedTag>()
        val query = "SELECT id, tag_id, timestamp, latitude, longitude FROM $TABLE_SCANS ORDER BY timestamp DESC"
        readableDatabase.rawQuery(query, null).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val tagIdIdx = cursor.getColumnIndexOrThrow("tag_id")
            val tsIdx = cursor.getColumnIndexOrThrow("timestamp")
            val latIdx = cursor.getColumnIndexOrThrow("latitude")
            val lngIdx = cursor.getColumnIndexOrThrow("longitude")
            while (cursor.moveToNext()) {
                val lat = if (cursor.isNull(latIdx)) null else cursor.getDouble(latIdx)
                val lng = if (cursor.isNull(lngIdx)) null else cursor.getDouble(lngIdx)
                result.add(
                    ScannedTag(
                        id = cursor.getString(idIdx),
                        tagId = cursor.getString(tagIdIdx),
                        timestamp = cursor.getLong(tsIdx),
                        latitude = lat,
                        longitude = lng
                    )
                )
            }
        }
        return result
    }

    fun clearAllScans() {
        writableDatabase.delete(TABLE_SCANS, null, null)
    }
}
