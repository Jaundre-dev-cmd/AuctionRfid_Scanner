package vet.buffalo.scanner.DataManager

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.api.toUserProfile
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.screens.parseAnimals
import vet.buffalo.scanner.screens.parsePersons

/**
 * Responsible for warming the local SQLite cache at login and on each app startup.
 * All operations run on IO threads and are completely silent — no UI interaction.
 *
 * Call [syncAll] once after the user is confirmed logged in.
 * Syncs: user profile, persons + farms (from one API call), medicines, medicine types.
 *
 * Persons and farms are both extracted from GET /persons/get-user-persons in a single
 * streaming parse.  The bunrs[] array embedded in each person object contains all farm
 * data, so no separate per-person farm requests are ever made.  This eliminates the
 * OOM crash that occurred when 400+ farm requests were fired simultaneously.
 */
object DataSyncManager {

    private const val TAG = "DataSyncManager"

    /**
     * Fire-and-forget: launches a background coroutine in [scope] that fetches and
     * caches user profile, all persons + their farms, medicines, and medicine types.
     * Safe to call multiple times.
     */
    fun syncAll(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val db = ScanDatabaseHelper(context)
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
                    syncPersonsAndFarms(db)
                    syncAnimalsForAllFarms(db)
                } catch (e: Exception) {
                    Log.w(TAG, "Persons/farms/animals sync error: ${e.message}")
                }
            }
            launch {
                try { syncMedicines(db) }
                catch (e: Exception) { Log.w(TAG, "Medicines sync error: ${e.message}") }
            }
            launch {
                try { syncMedicineTypes(db) }
                catch (e: Exception) { Log.w(TAG, "Medicine types sync error: ${e.message}") }
            }

            Log.d(TAG, "Background sync complete")
        }
    }

    // ── User profile ──────────────────────────────────────────────────────────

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

    // ── Persons + Farms (single API call) ────────────────────────────────────
    // The GET /persons/get-user-persons response embeds each person's bunrs[]
    // (farms) directly.  parsePersons() extracts both in one streaming pass so
    // no extra HTTP requests are needed — peak RAM is one 64 KB HTTP buffer.

    private suspend fun syncPersonsAndFarms(db: ScanDatabaseHelper) {
        val resp = authApi.getUserPersons()
        if (!resp.isSuccessful) {
            Log.w(TAG, "getUserPersons failed: ${resp.code()}")
            return
        }
        val result = parsePersons(resp.body())
        db.cachePersons(result.persons)
        db.cacheAllFarms(result.farmsByPersonId)
        db.setPersonsSynced(true)
        Log.d(TAG, "Cached ${result.persons.size} persons + farms for ${result.farmsByPersonId.size} persons")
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

    // ── Animals (per farm, using bunr UUID) ──────────────────────────────────
    // Called after syncPersonsAndFarms so the farms table is already populated.
    // Iterates every cached farm that has a bunr UUID and fetches its animals.
    // Calls are sequential to avoid hammering the server.

    private suspend fun syncAnimalsForAllFarms(db: ScanDatabaseHelper) {
        val allFarmsMap = db.getAllCachedFarms()
        var totalAnimals = 0
        for ((_, farms) in allFarmsMap) {
            for (farm in farms) {
                val uuid = farm.bunrUuid ?: continue
                try {
                    val resp = authApi.getAnimalsByBunrUuid(uuid)
                    if (resp.isSuccessful) {
                        val animals = parseAnimals(resp.body())
                        animals.forEach { db.upsertAnimal(it) }
                        totalAnimals += animals.size
                        Log.d(TAG, "Farm ${farm.name} (uuid=$uuid): cached ${animals.size} animals")
                    } else {
                        Log.w(TAG, "getAnimalsByBunrUuid failed for $uuid: ${resp.code()}")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Animals fetch error for farm ${farm.name}: ${e.message}")
                }
            }
        }
        Log.d(TAG, "Animals sync complete — $totalAnimals total animals cached")
    }
}
