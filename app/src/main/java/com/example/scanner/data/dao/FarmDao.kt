package vet.buffalo.scanner.data.dao

import android.database.sqlite.SQLiteDatabase
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_FARMS
import vet.buffalo.scanner.data.mapper.toFarmContentValues
import vet.buffalo.scanner.data.mapper.toFarmItem
import vet.buffalo.scanner.screens.FarmItem

internal class FarmDao(private val db: SQLiteDatabase) {

    fun cacheFarmsForPerson(personId: Long, farms: List<FarmItem>) {
        db.delete(TABLE_FARMS, "person_id = ?", arrayOf(personId.toString()))
        val now = System.currentTimeMillis()
        farms.forEach { farm ->
            db.insertWithOnConflict(TABLE_FARMS, null, farm.toFarmContentValues(personId, now), SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun cacheAllFarms(farmsByPersonId: Map<Long, List<FarmItem>>) {
        db.delete(TABLE_FARMS, null, null)
        val now = System.currentTimeMillis()
        farmsByPersonId.forEach { (personId, farms) ->
            farms.forEach { farm ->
                db.insertWithOnConflict(TABLE_FARMS, null, farm.toFarmContentValues(personId, now), SQLiteDatabase.CONFLICT_REPLACE)
            }
        }
    }

    fun getCachedFarmsForPerson(personId: Long): List<FarmItem> {
        val result = mutableListOf<FarmItem>()
        db.rawQuery("SELECT * FROM $TABLE_FARMS WHERE person_id = ? ORDER BY name ASC", arrayOf(personId.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursor.toFarmItem())
            }
        }
        return result
    }

    fun getAllCachedFarms(): Map<Long, List<FarmItem>> {
        val result = mutableMapOf<Long, MutableList<FarmItem>>()
        db.rawQuery("SELECT * FROM $TABLE_FARMS ORDER BY name ASC", null).use { cursor ->
            val personIdIdx = cursor.getColumnIndexOrThrow("person_id")
            while (cursor.moveToNext()) {
                val personId = cursor.getLong(personIdIdx)
                result.getOrPut(personId) { mutableListOf() }.add(cursor.toFarmItem())
            }
        }
        return result
    }

    fun hasCachedFarmsForPerson(personId: Long): Boolean {
        db.rawQuery("SELECT COUNT(*) FROM $TABLE_FARMS WHERE person_id = ?", arrayOf(personId.toString())).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0) > 0
        }
    }
}