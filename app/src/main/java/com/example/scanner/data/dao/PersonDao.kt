package vet.buffalo.scanner.data.dao

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_PERSONS
import vet.buffalo.scanner.data.mapper.putNullable
import vet.buffalo.scanner.data.mapper.toPersonItem
import vet.buffalo.scanner.screens.PersonItem

internal class PersonDao(private val db: SQLiteDatabase) {
    
    fun cachePersons(persons: List<PersonItem>) {
        db.delete(TABLE_PERSONS, null, null)
        val now = System.currentTimeMillis()

        persons.forEach { person ->
            db.insert(
                TABLE_PERSONS,
                null,
                ContentValues().apply {
                    put("id", person.id)
                    put("name", person.name)
                    putNullable("email", person.email)
                    putNullable("phone", person.phone)
                    putNullable("role", person.role)
                    put("cached_at", now)
                }
            )
        }
    }

    fun getCachedPersons(): List<PersonItem> {
        val result = mutableListOf<PersonItem>()
        db.rawQuery("SELECT id, name, email, phone, role FROM $TABLE_PERSONS ORDER BY name ASC", null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toPersonItem()) 
            }
        }
        return result
    }

    fun hasCachedPersons(): Boolean {
        db.rawQuery("SELECT COUNT(*) FROM $TABLE_PERSONS", null).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0) > 0
        }
    }
}