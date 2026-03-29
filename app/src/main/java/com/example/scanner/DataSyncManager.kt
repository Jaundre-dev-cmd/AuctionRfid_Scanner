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
import vet.buffalo.scanner.api.toUserProfile
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.screens.parseFarms
import vet.buffalo.scanner.screens.parsePersons

/**
 * Responsible for warming the local SQLite cache at login and on each app startup.
 * All operations run on IO threads and are completely silent — no UI interaction.
 *
 * Call [syncAll] once after the user is confirmed logged in.
 * User profile, persons → farms (batched parallel per person), medicines, and
 * medicine types are all fetched and cached so screens load instantly from the DB.
 */
object DataSyncManager {

    private const val TAG = "DataSyncManager"

    /**
     * Maximum number of person-farm requests to run concurrently.
     * Keeps the server from being hit with hundreds of simultaneous requests when
     * an account has many persons (400+).
     */
    private const val FARM_FETCH_CONCURRENCY = 10

    /**
     * Fire-and-forget: launches a background coroutine in [scope] that fetches and
     * caches user profile, all persons, their farms, medicines, and medicine types.
     * Safe to call multiple times.
     */
    fun syncAll(context: Context, scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val db = ScanDatabaseHelper(context)
            val session = SessionManager(context)
            Log.d(TAG, "Background sync started")

            // Run all top-level sync tasks concurrently
            coroutineScope {
                launch {
                    try {
                        syncUserProfile(session)
                    } catch (e: Exception) {
                        Log.w(TAG, "User profile sync error: ${e.message}")
                    }
                }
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
        Log.d(TAG, "Cached ${persons.size} persons — fetching farms in batches of $FARM_FETCH_CONCURRENCY")

        // Process in chunks to avoid firing hundreds of simultaneous HTTP requests.
        // Each chunk runs its requests in parallel; chunks themselves are sequential.
        persons.chunked(FARM_FETCH_CONCURRENCY).forEach { chunk ->
            coroutineScope {
                chunk.map { person ->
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
