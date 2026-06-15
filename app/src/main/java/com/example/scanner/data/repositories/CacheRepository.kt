package vet.buffalo.scanner.data.repositories

import android.content.Context
import vet.buffalo.scanner.api.Medicine
import vet.buffalo.scanner.api.MedicineType
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_ANIMALS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_FARMS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINES
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINE_TYPES
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_PERSONS
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.data.dao.FarmDao
import vet.buffalo.scanner.data.dao.MedicineDao
import vet.buffalo.scanner.data.dao.PersonDao
import vet.buffalo.scanner.screens.FarmItem
import vet.buffalo.scanner.screens.PersonItem

/**
 * Repository for app cache data: persons, farms, medicines and account-level cache flags.
 */
class CacheRepository(
    private val context: Context,
    private val dbHelper: ScanDatabaseHelper
) {
    private val prefs by lazy {
        context.getSharedPreferences("scan_db_flags", Context.MODE_PRIVATE)
    }

    private fun currentEmail(): String {
        return SessionManager(context).getEmail()
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotBlank() }
            ?: "unknown"
    }

    fun cachePersons(persons: List<PersonItem>) {
        dbHelper.writableDatabase.inTransaction {
            PersonDao(it).cachePersons(persons)
        }
    }

    fun getCachedPersons(): List<PersonItem> {
        return PersonDao(dbHelper.readableDatabase).getCachedPersons()
    }

    fun hasCachedPersons(): Boolean {
        return PersonDao(dbHelper.readableDatabase).hasCachedPersons()
    }

    fun setPersonsSynced(synced: Boolean) {
        prefs.edit().putBoolean("persons_synced_${currentEmail()}", synced).apply()
    }

    fun isPersonsSynced(): Boolean {
        return prefs.getBoolean("persons_synced_${currentEmail()}", false)
    }

    fun cacheFarmsForPerson(personId: Long, farms: List<FarmItem>) {
        dbHelper.writableDatabase.inTransaction {
            FarmDao(it).cacheFarmsForPerson(personId, farms)
        }
    }

    fun cacheAllFarms(farmsByPersonId: Map<Long, List<FarmItem>>) {
        dbHelper.writableDatabase.inTransaction {
            FarmDao(it).cacheAllFarms(farmsByPersonId)
        }
    }

    fun getCachedFarmsForPerson(personId: Long): List<FarmItem> {
        return FarmDao(dbHelper.readableDatabase).getCachedFarmsForPerson(personId)
    }

    fun getAllCachedFarms(): Map<Long, List<FarmItem>> {
        return FarmDao(dbHelper.readableDatabase).getAllCachedFarms()
    }

    fun hasCachedFarmsForPerson(personId: Long): Boolean {
        return FarmDao(dbHelper.readableDatabase).hasCachedFarmsForPerson(personId)
    }

    fun cacheMedicines(medicines: List<Medicine>) {
        dbHelper.writableDatabase.inTransaction {
            MedicineDao(it).cacheMedicines(medicines)
        }
    }

    fun getCachedMedicines(medicineTypeId: Long? = null): List<Medicine> {
        return MedicineDao(dbHelper.readableDatabase).getCachedMedicines(medicineTypeId)
    }

    fun cacheMedicineTypes(types: List<MedicineType>) {
        dbHelper.writableDatabase.inTransaction {
            MedicineDao(it).cacheMedicineTypes(types)
        }
    }

    fun getCachedMedicineTypes(): List<MedicineType> {
        return MedicineDao(dbHelper.readableDatabase).getCachedMedicineTypes()
    }

    fun hasCachedMedicines(): Boolean {
        return MedicineDao(dbHelper.readableDatabase).hasCachedMedicines()
    }

    /**
     * Clears account-specific cached data on logout or account switch.
     * Scan history is intentionally not cleared here.
     */
    fun clearUserCache() {
        dbHelper.writableDatabase.inTransaction { db ->
            db.delete(TABLE_ANIMALS, null, null)
            db.delete(TABLE_PERSONS, null, null)
            db.delete(TABLE_FARMS, null, null)
            db.delete(TABLE_MEDICINES, null, null)
            db.delete(TABLE_MEDICINE_TYPES, null, null)
        }
    }
}
