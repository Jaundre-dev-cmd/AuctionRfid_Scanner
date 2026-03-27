package vet.buffalo.scanner

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.screens.parseFarms
import vet.buffalo.scanner.screens.parsePersons

/**
 * Responsible for warming the local SQLite cache at login and on each app startup.
 * All operations run on IO threads and are completely silent — no UI interaction.
 *
 * Call [syncAll] once after the user is confirmed logged in.
 * Persons → farms (parallel per person) → medicines are fetched and cached.
 * Screens then load instantly from the local DB without waiting for the network.
 */
object DataSyncManager {

    private const val TAG = "DataSyncManager"

    /**
     * Fire-and-forget: launches a background coroutine in [scope] that fetches and
     * caches all persons, their farms, and medicines. Safe to call multiple times.
     */
    fun syncAll(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val db = ScanDatabaseHelper(context)
            Log.d(TAG, "Background sync started")

            // Run persons+farms and medicines concurrently
            coroutineScope {
                launch {
                    try {
                        syncPersonsAndFarms(db)
                    } catch (e: Exception) {
                        Log.w(TAG, "Persons/farms sync error: ${e.message}")
                    }
                }
                launch {
                    try {
                        syncMedicines(db)
                    } catch (e: Exception) {
                        Log.w(TAG, "Medicines sync error: ${e.message}")
                    }
                }
                launch {
                    try {
                        syncMedicineTypes(db)
                    } catch (e: Exception) {
                        Log.w(TAG, "Medicine types sync error: ${e.message}")
                    }
                }
            }

            Log.d(TAG, "Background sync complete")
        }
    }

    // ── Persons + Farms ───────────────────────────────────────────────────────

    private suspend fun syncPersonsAndFarms(db: ScanDatabaseHelper) {
        val personsResp = authApi.getUserPersons()
        if (!personsResp.isSuccessful) {
            Log.w(TAG, "getUserPersons failed: ${personsResp.code()}")
            return
        }

        val persons = parsePersons(personsResp.body())
        if (persons.isEmpty()) {
            Log.d(TAG, "No persons returned from API")
            return
        }

        db.cachePersons(persons)
        Log.d(TAG, "Cached ${persons.size} persons")

        // Fetch every person's farms in parallel so the total time equals the
        // slowest single request, not the sum of all requests.
        coroutineScope {
            persons.map { person ->
                async {
                    try {
                        val farmsResp = authApi.getPersonFarms(person.id)
                        if (farmsResp.isSuccessful) {
                            val farms = parseFarms(farmsResp.body())
                            db.cacheFarmsForPerson(person.id, farms)
                            Log.d(TAG, "Cached ${farms.size} farms for person ${person.id}")
                        } else {
                            Log.w(TAG, "getPersonFarms(${person.id}) failed: ${farmsResp.code()}")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "getPersonFarms(${person.id}) error: ${e.message}")
                    }
                }
            }.awaitAll()
        }
    }

    // ── Medicines ─────────────────────────────────────────────────────────────

    private suspend fun syncMedicines(db: ScanDatabaseHelper) {
        val resp = authApi.getMedicinesList()
        if (resp.isSuccessful) {
            val medicines = resp.body()?.data ?: emptyList()
            db.cacheMedicines(medicines)
            Log.d(TAG, "Cached ${medicines.size} medicines")
        } else {
            Log.w(TAG, "getMedicinesList failed: ${resp.code()}")
        }
    }

    private suspend fun syncMedicineTypes(db: ScanDatabaseHelper) {
        val resp = authApi.searchMedicineType()
        if (resp.isSuccessful) {
            val types = resp.body()?.data?.data ?: emptyList()
            db.cacheMedicineTypes(types)
            Log.d(TAG, "Cached ${types.size} medicine types")
        } else {
            Log.w(TAG, "searchMedicineType failed: ${resp.code()}")
        }
    }
}
