package vet.buffalo.scanner.data.dao

import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_ANIMALS
import vet.buffalo.scanner.data.mapper.toAnimalContentValues
import vet.buffalo.scanner.data.mapper.toAnimalRecord

internal class AnimalDao(
    private val db: SQLiteDatabase
) {
    fun getAllAnimals(): List<AnimalRecord> {
        val result = mutableListOf<AnimalRecord>()

        db.rawQuery(
            "SELECT * FROM $TABLE_ANIMALS ORDER BY last_updated DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toAnimalRecord())
            }
        }

        return result
    }

    fun getAnimalsForFarm(farmId: String): List<AnimalRecord> {
        val result = mutableListOf<AnimalRecord>()

        db.rawQuery(
            "SELECT * FROM $TABLE_ANIMALS WHERE farm_id = ? ORDER BY last_updated DESC",
            arrayOf(farmId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toAnimalRecord())
            }
        }

        return result
    }

    fun findAnimalByRfidTag(tagId: String): AnimalRecord? {
        val digitsOnly = tagId.filter { it.isDigit() }.ifBlank { tagId.trim() }
        val withLeadingZero = if (digitsOnly.length == 15) "0$digitsOnly" else digitsOnly
        val withoutLeadingZero = if (digitsOnly.length == 16 && digitsOnly.startsWith("0")) {
            digitsOnly.drop(1)
        } else {
            digitsOnly
        }

        db.rawQuery(
            """
            SELECT *
            FROM $TABLE_ANIMALS
            WHERE rfid_tag = ?
               OR REPLACE(rfid_tag, ' ', '') = ?
               OR REPLACE(rfid_tag, ' ', '') = ?
               OR REPLACE(rfid_tag, ' ', '') = ?
            ORDER BY last_updated DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(tagId, digitsOnly, withLeadingZero, withoutLeadingZero)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return cursor.toAnimalRecord()
        }
    }

    fun findAnimalByVisualTag(visualTag: String): AnimalRecord? {
        db.rawQuery(
            """
            SELECT *
            FROM $TABLE_ANIMALS
            WHERE visual_tag = ?
            ORDER BY last_updated DESC
            LIMIT 1
            """.trimIndent(),
            arrayOf(visualTag)
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return cursor.toAnimalRecord()
        }
    }

    fun upsertAnimal(animal: AnimalRecord) {
        db.insertWithOnConflict(
            TABLE_ANIMALS,
            null,
            animal.toAnimalContentValues(),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deleteAnimalsForFarm(farmId: String) {
        db.delete(TABLE_ANIMALS, "farm_id = ?", arrayOf(farmId))
    }

    fun replaceAllAnimals(animals: List<AnimalRecord>) {
        db.delete(TABLE_ANIMALS, null, null)

        animals.forEach { animal ->
            db.insertWithOnConflict(
                TABLE_ANIMALS,
                null,
                animal.toAnimalContentValues(),
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }
}
