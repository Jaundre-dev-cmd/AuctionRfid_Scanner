package vet.buffalo.scanner.data.mapper

import android.content.ContentValues
import android.database.Cursor
import vet.buffalo.scanner.data.AnimalRecord

/**
 * Converts a database Cursor row into an AnimalRecord object.
 */
internal fun Cursor.toAnimalRecord(): AnimalRecord {
    val animalIdIdx = getColumnIndex("animal_id")
    val speciesIdx = getColumnIndex("species")
    val notesIdx = getColumnIndex("notes")
    val groupIdx = getColumnIndex("group_name")

    fun str(col: String): String? {
        val idx = getColumnIndex(col)
        return if (idx < 0 || isNull(idx)) null else getString(idx)
    }

    return AnimalRecord(
        id = getString(getColumnIndexOrThrow("id")),
        animalId = if (animalIdIdx >= 0 && !isNull(animalIdIdx)) getLong(animalIdIdx) else null,
        rfidTag = str("rfid_tag"),
        visualTag = str("visual_tag"),
        name = str("name"),
        species = if (speciesIdx >= 0 && !isNull(speciesIdx)) getString(speciesIdx) else null,
        breed = str("breed"),
        sex = str("sex"),
        dateOfBirth = str("date_of_birth"),
        farmId = str("farm_id"),
        status = str("status"),
        lastUpdated = getLong(getColumnIndexOrThrow("last_updated")),
        notes = if (notesIdx >= 0 && !isNull(notesIdx)) getString(notesIdx) else null,
        groupName = if (groupIdx >= 0 && !isNull(groupIdx)) getString(groupIdx) else null
    )
}

/**
 * Converts an AnimalRecord into ContentValues for database operations.
 */
internal fun AnimalRecord.toAnimalContentValues(): ContentValues {
    return ContentValues().apply {
        put("id", id)
        putNullable("animal_id", animalId)
        putNullable("rfid_tag", rfidTag)
        putNullable("visual_tag", visualTag)
        putNullable("name", name)
        putNullable("species", species)
        putNullable("breed", breed)
        putNullable("sex", sex)
        putNullable("date_of_birth", dateOfBirth)
        putNullable("farm_id", farmId)
        putNullable("status", status)
        put("last_updated", lastUpdated)
        putNullable("notes", notes)
        putNullable("group_name", groupName)
    }
}