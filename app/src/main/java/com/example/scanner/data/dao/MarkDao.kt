package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MARKS

internal class MarkDao(
    private val db: SQLiteDatabase
) {
    fun getMarkName(markNumber: Int): String {
        db.rawQuery(
            "SELECT name FROM $TABLE_MARKS WHERE mark_number = ?",
            arrayOf(markNumber.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }

        return "Group $markNumber"
    }

    fun setMarkName(markNumber: Int, name: String) {
        db.insertWithOnConflict(
            TABLE_MARKS,
            null,
            ContentValues().apply {
                put("mark_number", markNumber)
                put("name", name.trim().ifBlank { "Group $markNumber" })
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getAllMarkNames(): Map<Int, String> {
        val result = mutableMapOf<Int, String>()

        db.rawQuery(
            "SELECT mark_number, name FROM $TABLE_MARKS",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getInt(0)] = cursor.getString(1)
            }
        }

        return result
    }
}
