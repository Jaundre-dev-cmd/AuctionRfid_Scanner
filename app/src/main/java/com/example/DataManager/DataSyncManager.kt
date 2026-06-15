package vet.buffalo.scanner.DataManager

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.api.toUserProfile
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.repositories.*
import vet.buffalo.scanner.screens.parseAnimals
import vet.buffalo.scanner.screens.parsePersons

/**
 * Responsible for warming the local SQLite cache at login and on each app startup.
 * All operations run on IO threads and are completely silent — no UI interaction.
 */
class DataSyncManager(
    private val cacheRepository: CacheRepository,
    private val animalRepository: AnimalRepository
) {

    private companion object {
        private const val TAG = "DataSyncManager"
    }

    fun syncAll(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val session = SessionManager(context)
            Log.d(TAG, "Background sync started")

            launch {
                try { syncUserProfile(session) }
                catch (e: Exception) { Log.w(TAG, "User profile sync error: ${e.message}") }
            }
            launch {
                // Persons/farms must complete first so farms table is populated before
                // we iterate it to fetch animals per farm.
                try {
                    syncPersonsAndFarms()
                    syncAnimalsForAllFarms()
                } catch (e: Exception) {
                    Log.w(TAG, "Persons/farms/animals sync error: ${e.message}")
                }
            }
            launch {
                try { syncMedicines() }
                catch (e: Exception) { Log.w(TAG, "Medicines sync error: ${e.message}") }
            }
            launch {
                try { syncMedicineTypes() }
                catch (e: Exception) { Log.w(TAG, "Medicine types sync error: ${e.message}") }
            }

            Log.d(TAG, "Background sync complete")
        }
    }

    private suspend fun syncUserProfile(session: SessionManager) {
        val resp = authApi.getMe()
        if (resp.isSuccessful) {
            val profile = resp.body()?.toUserProfile()
            if (profile != null) {
                session.saveProfile(profile)
                Log.d(TAG, "User profile refreshed: ${profile.displayName()}")
            }
        } else {
            Log.w(TAG, "getMe failed: ${resp.code()}")
        }
    }

    private suspend fun syncPersonsAndFarms() {
        val resp = authApi.getUserPersons()
        if (!resp.isSuccessful) {
            Log.w(TAG, "getUserPersons failed: ${resp.code()}")
            return
        }
        val result = parsePersons(resp.body())
        cacheRepository.cachePersons(result.persons)
        cacheRepository.cacheAllFarms(result.farmsByPersonId)
        cacheRepository.setPersonsSynced(true)
        Log.d(TAG, "Cached ${result.persons.size} persons + farms")
    }

    private suspend fun syncMedicines() {
        val resp = authApi.getMedicinesList()
        if (resp.isSuccessful) {
            val medicines = resp.body()?.data ?: emptyList()
            cacheRepository.cacheMedicines(medicines)
            Log.d(TAG, "Cached ${medicines.size} medicines")
        } else {
            Log.w(TAG, "getMedicinesList failed: ${resp.code()}")
        }
    }

    private suspend fun syncMedicineTypes() {
        val resp = authApi.searchMedicineType()
        if (resp.isSuccessful) {
            val types = resp.body()?.data?.data ?: emptyList()
            cacheRepository.cacheMedicineTypes(types)
            Log.d(TAG, "Cached ${types.size} medicine types")
        } else {
            Log.w(TAG, "searchMedicineType failed: ${resp.code()}")
        }
    }

    private suspend fun syncAnimalsForAllFarms() {
        val allFarmsMap = cacheRepository.getAllCachedFarms()
        var totalAnimals = 0
        for ((_, farms) in allFarmsMap) {
            for (farm in farms) {
                val uuid = farm.bunrUuid ?: continue
                try {
                    val resp = authApi.getAnimalsByBunrUuid(uuid)
                    if (resp.isSuccessful) {
                        val animals = parseAnimals(resp.body())
                        animals.forEach { animalRepository.upsertAnimal(it) }
                        totalAnimals += animals.size
                        Log.d(TAG, "Farm ${farm.name}: cached ${animals.size} animals")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Animals fetch error for farm ${farm.name}: ${e.message}")
                }
            }
        }
        Log.d(TAG, "Animals sync complete — $totalAnimals total animals cached")
    }
}
