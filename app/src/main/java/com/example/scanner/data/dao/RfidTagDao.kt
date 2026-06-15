package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_RFID_TAGS
import vet.buffalo.scanner.data.KnownRfidTag
import vet.buffalo.scanner.data.mapper.putNullable
import vet.buffalo.scanner.data.mapper.putNullableBool

internal class RfidTagDao(
    private val db: SQLiteDatabase
) {
    fun findRfidTag(tagId: String, userEmail: String? = null): KnownRfidTag? {
        val whereClause = if (userEmail != null) {
            "WHERE tag_id = ? AND user_email = ?"
        } else {
            "WHERE tag_id = ?"
        }
        val args = if (userEmail != null) arrayOf(tagId, userEmail) else arrayOf(tagId)

        db.rawQuery(
            """
            SELECT tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at,
                   user_email, sex, dob, is_pregnant
            FROM $TABLE_RFID_TAGS
            $whereClause
            """.trimIndent(),
            args
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null

            val visualIdx = cursor.getColumnIndex("visual_tag_number")
            val weightIdx = cursor.getColumnIndex("weight")
            val emailIdx = cursor.getColumnIndex("user_email")
            val sexIdx = cursor.getColumnIndex("sex")
            val dobIdx = cursor.getColumnIndex("dob")
            val pregnantIdx = cursor.getColumnIndex("is_pregnant")

            return KnownRfidTag(
                tagId = cursor.getString(cursor.getColumnIndexOrThrow("tag_id")),
                visualTagNumber = if (visualIdx < 0 || cursor.isNull(visualIdx)) null else cursor.getString(visualIdx),
                weight = if (weightIdx < 0 || cursor.isNull(weightIdx)) null else cursor.getDouble(weightIdx),
                firstScannedAt = cursor.getLong(cursor.getColumnIndexOrThrow("first_scanned_at")),
                lastScannedAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_scanned_at")),
                userEmail = if (emailIdx < 0 || cursor.isNull(emailIdx)) null else cursor.getString(emailIdx),
                sex = if (sexIdx < 0 || cursor.isNull(sexIdx)) null else cursor.getString(sexIdx),
                dob = if (dobIdx < 0 || cursor.isNull(dobIdx)) null else cursor.getString(dobIdx),
                isPregnant = if (pregnantIdx < 0 || cursor.isNull(pregnantIdx)) null else cursor.getInt(pregnantIdx) == 1
            )
        }
    }

    fun upsertRfidTag(
        tagId: String,
        visualTagNumber: String?,
        weight: Double?,
        timestamp: Long,
        userEmail: String = "unknown",
        sex: String? = null,
        dob: String? = null,
        isPregnant: Boolean? = null
    ) {
        val insertValues = ContentValues().apply {
            put("tag_id", tagId)
            putNullable("visual_tag_number", visualTagNumber)
            putNullable("weight", weight)
            put("first_scanned_at", timestamp)
            put("last_scanned_at", timestamp)
            put("user_email", userEmail)
            putNullable("sex", sex)
            putNullable("dob", dob)
            putNullableBool("is_pregnant", isPregnant)
        }

        db.insertWithOnConflict(
            TABLE_RFID_TAGS,
            null,
            insertValues,
            SQLiteDatabase.CONFLICT_IGNORE
        )

        val updateValues = ContentValues().apply {
            if (visualTagNumber != null) put("visual_tag_number", visualTagNumber)
            if (weight != null) put("weight", weight)
            if (sex != null) put("sex", sex)
            if (dob != null) put("dob", dob)
            if (isPregnant != null) put("is_pregnant", if (isPregnant) 1 else 0)
            put("last_scanned_at", timestamp)
        }

        db.update(
            TABLE_RFID_TAGS,
            updateValues,
            "tag_id = ? AND user_email = ?",
            arrayOf(tagId, userEmail)
        )
    }
}
