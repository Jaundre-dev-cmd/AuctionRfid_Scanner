package vet.buffalo.scanner.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import vet.buffalo.scanner.ScannedTag
import java.util.UUID

private const val DB_NAME = "scanner_data.db"
private const val DB_VERSION = 32
private const val TABLE_SESSIONS = "scan_sessions"
private const val TABLE_SCANS = "scans"
private const val TABLE_MEDICINES = "medicines"
private const val TABLE_MEDICINE_TYPES = "medicine_types"
private const val TABLE_RFID_TAGS = "rfid_tags"
private const val TABLE_ANIMALS = "animals"
private const val TABLE_PERSONS = "persons"
private const val TABLE_FARMS = "farms"
private const val TABLE_MARKS = "marks"

/**
 * A previously-seen RFID tag from the master registry.
 * Holds the most-recently saved weight and visual number so they can be
 * shown to the user when the same tag is scanned again in a later session.
 */
data class KnownRfidTag(
    val tagId: String,
    val visualTagNumber: String?,
    val weight: Double?,
    val firstScannedAt: Long,
    val lastScannedAt: Long,
    val userEmail: String? = null,
    val sex: String? = null,
    val dob: String? = null,
    val isPregnant: Boolean? = null
)

/** A pending scan waiting to be retried — holds the serialised API payload. */
data class PendingScan(
    val id: String,
    val cachedPayload: String
)

/** A single row in the combined "My Scans" table — scan data + session context. */
data class ScanTableRow(
    val scan: ScannedTag,
    val sessionDate: Long,
    val vaccineName: String?
)

/**
 * A saved session: one entry per "Save scan" with a list of scans inside.
 */
data class ScanSession(
    val id: String,
    val name: String,
    val createdAt: Long,
    val scanCount: Int,
    val vaccineName: String? = null,
    val userEmail: String? = null,
    val personName: String? = null,
    val farmName: String? = null
)

/**
 * A single animal record — populated from the server API.
 * id stores the server-side animal UUID (uuid field).
 * animalId stores the numeric animal_id from the API.
 * species is the common name from the species object (e.g. "Cattle").
 */
data class AnimalRecord(
    val id: String,                    // server-side animal UUID
    val animalId: Long?,               // numeric animal_id from API
    val rfidTag: String?,              // from animal_tags[0].tag_id
    val visualTag: String?,            // from external_tags[0].animal_external_tag
    val name: String?,                 // animal name / identifier
    val species: String?,              // e.g. "Cattle" from species.common_name
    val breed: String?,                // breed description
    val sex: String?,                  // "M" / "F" (normalised from "male"/"female")
    val dateOfBirth: String?,          // ISO date string yyyy-MM-dd
    val farmId: String?,               // numeric farm_id stored as string
    val status: String?,               // active / inactive / sold / deceased
    val lastUpdated: Long,             // unix ms — when this record was last fetched
    val notes: String? = null,         // free-form notes from the API "notes" field
    val groupName: String? = null      // current group name from the API
)

/**
 * Local SQLite database. Each "Save scan" creates a new session (file); My Scans lists sessions
 * and opening one shows the scans inside.
 */
class ScanDatabaseHelper(private val appContext: Context) : SQLiteOpenHelper(appContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SESSIONS (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                vaccine_name TEXT,
                user_email TEXT,
                person_name TEXT,
                farm_name TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_SCANS (
                id TEXT PRIMARY KEY,
                session_id TEXT NOT NULL,
                tag_id TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                latitude REAL,
                longitude REAL,
                weight REAL,
                visual_tag_number TEXT,
                sync_status TEXT NOT NULL DEFAULT 'PENDING',
                cached_payload TEXT,
                vaccine_name TEXT,
                sex TEXT,
                dob TEXT,
                is_pregnant INTEGER,
                mark_number INTEGER NOT NULL DEFAULT 1,
                mark_name TEXT,
                notes TEXT,
                dosage REAL,
                dosage_unit TEXT,
                administered_by TEXT,
                administered_by_person_id INTEGER,
                signed_by TEXT,
                signed_by_person_id INTEGER,
                animal_uuid TEXT,
                FOREIGN KEY (session_id) REFERENCES $TABLE_SESSIONS(id)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEDICINES (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                medicine_type_id INTEGER,
                cached_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_MEDICINE_TYPES (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                type_label TEXT NOT NULL,
                is_controlled INTEGER NOT NULL DEFAULT 0,
                is_vaccine INTEGER NOT NULL DEFAULT 0,
                cached_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_RFID_TAGS (
                tag_id TEXT NOT NULL,
                visual_tag_number TEXT,
                weight REAL,
                first_scanned_at INTEGER NOT NULL,
                last_scanned_at INTEGER NOT NULL,
                user_email TEXT NOT NULL DEFAULT 'unknown',
                sex TEXT,
                dob TEXT,
                is_pregnant INTEGER,
                PRIMARY KEY (tag_id, user_email)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_ANIMALS (
                id TEXT PRIMARY KEY,
                animal_id INTEGER,
                rfid_tag TEXT,
                visual_tag TEXT,
                name TEXT,
                species TEXT,
                breed TEXT,
                sex TEXT,
                date_of_birth TEXT,
                farm_id TEXT,
                status TEXT,
                last_updated INTEGER NOT NULL,
                notes TEXT,
                group_name TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_PERSONS (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                email TEXT,
                phone TEXT,
                role TEXT,
                cached_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE $TABLE_FARMS (
                id INTEGER NOT NULL,
                person_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                owner TEXT,
                province TEXT,
                farm_name TEXT,
                farm_number TEXT,
                bunr_uuid TEXT,
                cached_at INTEGER NOT NULL,
                PRIMARY KEY (id, person_id)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
        db.execSQL(
            """
            CREATE TABLE $TABLE_MARKS (
                mark_number INTEGER PRIMARY KEY,
                name TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.beginTransaction()
            try {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS $TABLE_SESSIONS (
                        id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                // Only add session_id if upgrading from v1 (scans table exists without it)
                try {
                    db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN session_id TEXT")
                } catch (e: Exception) {
                    // Column may already exist (e.g. fresh v2 install then downgrade/upgrade)
                    if (!e.message.orEmpty().contains("duplicate column")) throw e
                }
                db.execSQL(
                    "INSERT OR IGNORE INTO $TABLE_SESSIONS (id, name, created_at) VALUES ('legacy', 'Previous scans', 0)"
                )
                db.execSQL("UPDATE $TABLE_SCANS SET session_id = 'legacy' WHERE session_id IS NULL")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MEDICINES (
                    id INTEGER PRIMARY KEY,
                    name TEXT NOT NULL,
                    cached_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 4) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN weight REAL")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 5) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN visual_tag_number TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 6) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN vaccine_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 7) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_RFID_TAGS (
                    tag_id TEXT PRIMARY KEY,
                    visual_tag_number TEXT,
                    weight REAL,
                    first_scanned_at INTEGER NOT NULL,
                    last_scanned_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 8) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN sync_status TEXT NOT NULL DEFAULT 'PENDING'")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 9) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN cached_payload TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 10) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_ANIMALS (
                    id TEXT PRIMARY KEY,
                    rfid_tag TEXT,
                    visual_tag TEXT,
                    name TEXT,
                    breed TEXT,
                    sex TEXT,
                    date_of_birth TEXT,
                    farm_id TEXT,
                    status TEXT,
                    last_updated INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 11) {
            // Per-scan vaccine name — allows mid-session vaccination changes to be tracked correctly.
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN vaccine_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 12) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN sex TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 13) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dob TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 14) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN is_pregnant INTEGER")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        // v15: is_pregnant was already added in v14; this step is a safe no-op
        // in case any device had v15 from an earlier build without v14 migration.
        if (oldVersion < 15) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN is_pregnant INTEGER")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        // v16: reserved; no schema change needed
        if (oldVersion < 17) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_PERSONS (
                    id INTEGER PRIMARY KEY,
                    name TEXT NOT NULL,
                    email TEXT,
                    phone TEXT,
                    role TEXT,
                    cached_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_FARMS (
                    id INTEGER NOT NULL,
                    person_id INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    owner TEXT,
                    province TEXT,
                    farm_name TEXT,
                    farm_number TEXT,
                    cached_at INTEGER NOT NULL,
                    PRIMARY KEY (id, person_id)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
        }
        if (oldVersion < 18) {
            // Add mark_number to scans
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN mark_number INTEGER NOT NULL DEFAULT 1")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            // Create marks table
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MARKS (
                    mark_number INTEGER PRIMARY KEY,
                    name TEXT NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 19) {
            // Add medicine_type_id column to medicines
            try {
                db.execSQL("ALTER TABLE $TABLE_MEDICINES ADD COLUMN medicine_type_id INTEGER")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            // Create medicine_types cache table
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS $TABLE_MEDICINE_TYPES (
                    id INTEGER PRIMARY KEY,
                    name TEXT NOT NULL,
                    type_label TEXT NOT NULL,
                    is_controlled INTEGER NOT NULL DEFAULT 0,
                    is_vaccine INTEGER NOT NULL DEFAULT 0,
                    cached_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 20) {
            // Rebuild farms table with composite PRIMARY KEY (id, person_id).
            // The old schema used id alone as the PK, which caused silent transaction
            // rollbacks whenever two persons shared the same farm id — dropping all
            // farms for the second person in the cache.
            // Farms are a pure cache so dropping and recreating is safe; DataSyncManager
            // will re-populate from the API on the next startup sync.
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_FARMS}_old")
            db.execSQL("ALTER TABLE $TABLE_FARMS RENAME TO ${TABLE_FARMS}_old")
            db.execSQL(
                """
                CREATE TABLE $TABLE_FARMS (
                    id INTEGER NOT NULL,
                    person_id INTEGER NOT NULL,
                    name TEXT NOT NULL,
                    owner TEXT,
                    province TEXT,
                    farm_name TEXT,
                    farm_number TEXT,
                    cached_at INTEGER NOT NULL,
                    PRIMARY KEY (id, person_id)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
            // Best-effort copy of data that doesn't violate the new composite key
            db.execSQL(
                """
                INSERT OR IGNORE INTO $TABLE_FARMS (id, person_id, name, owner, province, farm_name, farm_number, cached_at)
                SELECT id, person_id, name, owner, province, farm_name, farm_number, cached_at FROM ${TABLE_FARMS}_old
                """.trimIndent()
            )
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_FARMS}_old")
        }
        if (oldVersion < 21) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN user_email TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            try {
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN person_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            try {
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN farm_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 22) {
            // Rebuild rfid_tags with composite PK (tag_id, user_email) so each user
            // has their own "known tag" registry. Old data is preserved with email='unknown'.
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_RFID_TAGS}_old")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS RENAME TO ${TABLE_RFID_TAGS}_old")
            db.execSQL(
                """
                CREATE TABLE $TABLE_RFID_TAGS (
                    tag_id TEXT NOT NULL,
                    visual_tag_number TEXT,
                    weight REAL,
                    first_scanned_at INTEGER NOT NULL,
                    last_scanned_at INTEGER NOT NULL,
                    user_email TEXT NOT NULL DEFAULT 'unknown',
                    PRIMARY KEY (tag_id, user_email)
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT OR IGNORE INTO $TABLE_RFID_TAGS (tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at, user_email)
                SELECT tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at, 'unknown' FROM ${TABLE_RFID_TAGS}_old
                """.trimIndent()
            )
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_RFID_TAGS}_old")
        }

        if (oldVersion < 23) {
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN sex TEXT")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN dob TEXT")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN is_pregnant INTEGER")
        }
        if (oldVersion < 24) {
            // Add bunr_uuid to farms — needed to call the animals-by-bunr API
            try {
                db.execSQL("ALTER TABLE $TABLE_FARMS ADD COLUMN bunr_uuid TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            // Add animal_id (numeric) and species columns to animals table
            try {
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN animal_id INTEGER")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
            try {
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN species TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 25) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN notes TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 26) {
            try {
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN notes TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 27) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dosage REAL")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN administered_by TEXT")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN signed_by TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 28) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dosage_unit TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 29) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN administered_by_person_id INTEGER")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN signed_by_person_id INTEGER")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 30) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN animal_uuid TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 31) {
            try {
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN group_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
        if (oldVersion < 32) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN mark_name TEXT")
            } catch (e: Exception) {
                if (!e.message.orEmpty().contains("duplicate column")) throw e
            }
        }
    }

    /**
     * Called if the database version on disk is HIGHER than the compiled DB_VERSION.
     * This can happen if the user installs an older APK on top of a newer one.
     * We silently accept the situation — the extra columns/data are harmless.
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        android.util.Log.w("ScanDB", "onDowngrade from $oldVersion → $newVersion — ignoring")
    }

    /**
     * Creates a new session immediately and returns its ID.
     * Used for auto-save: a session is created on the first scan, then scans are inserted one by one.
     */
    fun createSession(
        name: String,
        vaccineName: String? = null,
        userEmail: String? = null,
        personName: String? = null,
        farmName: String? = null
    ): String {
        val sessionId = UUID.randomUUID().toString()
        writableDatabase.insert(TABLE_SESSIONS, null, ContentValues().apply {
            put("id", sessionId)
            put("name", name)
            put("created_at", System.currentTimeMillis())
            if (vaccineName != null) put("vaccine_name", vaccineName) else putNull("vaccine_name")
            if (userEmail != null) put("user_email", userEmail) else putNull("user_email")
            if (personName != null) put("person_name", personName) else putNull("person_name")
            if (farmName != null) put("farm_name", farmName) else putNull("farm_name")
        })
        return sessionId
    }

    /**
     * Inserts (or replaces) a single scan row into an existing session.
     * [vaccineName] captures which vaccine(s) were active at scan time — independent of session-level
     * vaccine_name — so mid-session vaccination changes are tracked per-scan correctly.
     */
    /**
     * Insert (or replace) a single scan. [cachedPayload] should always be supplied so
     * the background retry loop can re-send this scan if the initial upload fails.
     */
    fun insertScan(
        sessionId: String,
        scan: ScannedTag,
        vaccineName: String? = null,
        cachedPayload: String? = null,
        markNumber: Int = 1
    ) {
        writableDatabase.insertWithOnConflict(
            TABLE_SCANS, null,
            ContentValues().apply {
                put("id", scan.id)
                put("session_id", sessionId)
                put("tag_id", scan.tagId)
                put("timestamp", scan.timestamp)
                if (scan.latitude != null) put("latitude", scan.latitude) else putNull("latitude")
                if (scan.longitude != null) put("longitude", scan.longitude) else putNull("longitude")
                if (scan.weight != null) put("weight", scan.weight) else putNull("weight")
                if (scan.visualTagNumber != null) put("visual_tag_number", scan.visualTagNumber) else putNull("visual_tag_number")
                put("sync_status", scan.syncStatus.name)
                if (vaccineName != null) put("vaccine_name", vaccineName) else putNull("vaccine_name")
                if (scan.sex != null) put("sex", scan.sex) else putNull("sex")
                if (scan.dob != null) put("dob", scan.dob) else putNull("dob")
                if (scan.isPregnant != null) put("is_pregnant", if (scan.isPregnant) 1 else 0) else putNull("is_pregnant")
                if (cachedPayload != null) put("cached_payload", cachedPayload) else putNull("cached_payload")
                put("mark_number", markNumber)
                if (scan.markName != null) put("mark_name", scan.markName) else putNull("mark_name")
                if (scan.notes != null) put("notes", scan.notes) else putNull("notes")
                if (scan.dosage != null) put("dosage", scan.dosage) else putNull("dosage")
                if (scan.dosageUnit != null) put("dosage_unit", scan.dosageUnit) else putNull("dosage_unit")
                if (scan.administeredBy != null) put("administered_by", scan.administeredBy) else putNull("administered_by")
                if (scan.administeredByPersonId != null) put("administered_by_person_id", scan.administeredByPersonId) else putNull("administered_by_person_id")
                if (scan.signedBy != null) put("signed_by", scan.signedBy) else putNull("signed_by")
                if (scan.signedByPersonId != null) put("signed_by_person_id", scan.signedByPersonId) else putNull("signed_by_person_id")
                if (scan.animalUuid != null) put("animal_uuid", scan.animalUuid) else putNull("animal_uuid")
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /**
     * Updates only the sync_status column for a single scan row.
     * Called after each API attempt to persist the result (SYNCED / FAILED).
     */
    fun updateSyncStatus(scanId: String, syncStatus: vet.buffalo.scanner.SyncStatus) {
        writableDatabase.update(
            TABLE_SCANS,
            ContentValues().apply { put("sync_status", syncStatus.name) },
            "id = ?",
            arrayOf(scanId)
        )
    }

    /**
     * Stores the serialised BulkScanRequest JSON for a scan so it can be retried offline.
     * Called immediately after the payload is built in syncTagImmediately().
     */
    fun updateCachedPayload(scanId: String, payload: String) {
        writableDatabase.update(
            TABLE_SCANS,
            ContentValues().apply { put("cached_payload", payload) },
            "id = ?",
            arrayOf(scanId)
        )
    }

    /**
     * Returns all scans that have not yet been successfully synced to the server
     * AND have a cached payload ready to re-send.
     * Used by the background retry loop.
     */
    fun getPendingScans(): List<PendingScan> {
        val result = mutableListOf<PendingScan>()
        readableDatabase.rawQuery(
            """
            SELECT id, cached_payload
            FROM $TABLE_SCANS
            WHERE sync_status IN ('PENDING', 'FAILED')
              AND cached_payload IS NOT NULL
            ORDER BY timestamp ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    PendingScan(
                        id            = cursor.getString(0),
                        cachedPayload = cursor.getString(1)
                    )
                )
            }
        }
        return result
    }

    /**
     * Updates weight, visual_tag_number, latitude and longitude for an existing scan row.
     * Used when the user edits a tag after it was already inserted.
     */
    fun updateScan(scan: ScannedTag) {
        writableDatabase.update(
            TABLE_SCANS,
            ContentValues().apply {
                put("timestamp", scan.timestamp)
                if (scan.latitude != null) put("latitude", scan.latitude) else putNull("latitude")
                if (scan.longitude != null) put("longitude", scan.longitude) else putNull("longitude")
                if (scan.weight != null) put("weight", scan.weight) else putNull("weight")
                if (scan.visualTagNumber != null) put("visual_tag_number", scan.visualTagNumber) else putNull("visual_tag_number")
                if (scan.sex != null) put("sex", scan.sex) else putNull("sex")
                if (scan.dob != null) put("dob", scan.dob) else putNull("dob")
                if (scan.isPregnant != null) put("is_pregnant", if (scan.isPregnant) 1 else 0) else putNull("is_pregnant")
                if (scan.notes != null) put("notes", scan.notes) else putNull("notes")
                if (scan.dosage != null) put("dosage", scan.dosage) else putNull("dosage")
                if (scan.dosageUnit != null) put("dosage_unit", scan.dosageUnit) else putNull("dosage_unit")
                if (scan.administeredBy != null) put("administered_by", scan.administeredBy) else putNull("administered_by")
                if (scan.administeredByPersonId != null) put("administered_by_person_id", scan.administeredByPersonId) else putNull("administered_by_person_id")
                if (scan.signedBy != null) put("signed_by", scan.signedBy) else putNull("signed_by")
                if (scan.signedByPersonId != null) put("signed_by_person_id", scan.signedByPersonId) else putNull("signed_by_person_id")
                if (scan.animalUuid != null) put("animal_uuid", scan.animalUuid) else putNull("animal_uuid")
                put("sync_status", scan.syncStatus.name)
            },
            "id = ?",
            arrayOf(scan.id)
        )
    }

    /**
     * Permanently deletes a single scan record by its UUID.
     * Call this from a background thread (IO dispatcher).
     */
    fun deleteScan(scanId: String) {
        writableDatabase.delete(TABLE_SCANS, "id = ?", arrayOf(scanId))
    }

    /**
     * Permanently deletes ALL scan records (for the given user, or all if null).
     * Scans are linked to sessions, so the user filter goes through the sessions table.
     * Call this from a background thread (IO dispatcher).
     */
    fun deleteAllScans(userEmail: String? = null) {
        if (userEmail != null) {
            writableDatabase.execSQL(
                "DELETE FROM $TABLE_SCANS WHERE session_id IN " +
                "(SELECT id FROM $TABLE_SESSIONS WHERE user_email = ?)",
                arrayOf(userEmail)
            )
        } else {
            writableDatabase.delete(TABLE_SCANS, null, null)
        }
    }

    /**
     * Creates a new session (file) and saves the given scans into it.
     * Use this when the user taps "Save scan" – each save is one file.
     */
    fun saveNewSessionWithScans(sessionName: String, scans: List<ScannedTag>, vaccineName: String? = null) {
        if (scans.isEmpty()) return
        val sessionId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        writableDatabase.beginTransaction()
        try {
            writableDatabase.insert(TABLE_SESSIONS, null, ContentValues().apply {
                put("id", sessionId)
                put("name", sessionName)
                put("created_at", createdAt)
                if (vaccineName != null) put("vaccine_name", vaccineName) else putNull("vaccine_name")
            })
            for (scan in scans) {
                val values = ContentValues().apply {
                    put("id", scan.id)
                    put("session_id", sessionId)
                    put("tag_id", scan.tagId)
                    put("timestamp", scan.timestamp)
                    if (scan.latitude != null) put("latitude", scan.latitude) else putNull("latitude")
                    if (scan.longitude != null) put("longitude", scan.longitude) else putNull("longitude")
                    if (scan.weight != null) put("weight", scan.weight) else putNull("weight")
                    if (scan.visualTagNumber != null) put("visual_tag_number", scan.visualTagNumber) else putNull("visual_tag_number")
                    put("sync_status", scan.syncStatus.name)
                }
                writableDatabase.insertWithOnConflict(TABLE_SCANS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /** All sessions, newest first. When [userEmail] is provided, only that user's sessions are returned. */
    fun getAllSessionsNewestFirst(userEmail: String? = null): List<ScanSession> {
        val result = mutableListOf<ScanSession>()
        val whereClause = if (userEmail != null) "WHERE s.user_email = ?" else ""
        val args = if (userEmail != null) arrayOf(userEmail) else null
        readableDatabase.rawQuery(
            """
            SELECT s.id, s.name, s.created_at, s.vaccine_name, s.user_email, s.person_name, s.farm_name, COUNT(c.id) AS cnt
            FROM $TABLE_SESSIONS s
            LEFT JOIN $TABLE_SCANS c ON c.session_id = s.id
            $whereClause
            GROUP BY s.id
            ORDER BY s.created_at DESC
            """.trimIndent(),
            args
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val createdIdx = cursor.getColumnIndexOrThrow("created_at")
            val cntIdx = cursor.getColumnIndexOrThrow("cnt")
            val vaccineIdx = cursor.getColumnIndex("vaccine_name")
            val emailIdx = cursor.getColumnIndex("user_email")
            val personIdx = cursor.getColumnIndex("person_name")
            val farmIdx = cursor.getColumnIndex("farm_name")
            while (cursor.moveToNext()) {
                result.add(
                    ScanSession(
                        id = cursor.getString(idIdx),
                        name = cursor.getString(nameIdx),
                        createdAt = cursor.getLong(createdIdx),
                        scanCount = cursor.getInt(cntIdx),
                        vaccineName = if (vaccineIdx < 0 || cursor.isNull(vaccineIdx)) null else cursor.getString(vaccineIdx),
                        userEmail = if (emailIdx < 0 || cursor.isNull(emailIdx)) null else cursor.getString(emailIdx),
                        personName = if (personIdx < 0 || cursor.isNull(personIdx)) null else cursor.getString(personIdx),
                        farmName = if (farmIdx < 0 || cursor.isNull(farmIdx)) null else cursor.getString(farmIdx)
                    )
                )
            }
        }
        return result
    }

    /** Scans inside a session (file), newest first. */
    fun getScansForSession(sessionId: String): List<ScannedTag> {
        val result = mutableListOf<ScannedTag>()
        readableDatabase.rawQuery(
            """
            SELECT id, tag_id, timestamp, latitude, longitude, weight, visual_tag_number, sync_status, sex, dob, is_pregnant, notes, dosage, dosage_unit, administered_by, administered_by_person_id, signed_by, signed_by_person_id, animal_uuid
            FROM $TABLE_SCANS
            WHERE session_id = ?
            ORDER BY timestamp DESC
            """.trimIndent(),
            arrayOf(sessionId)
        ).use { cursor ->
            val idIdx      = cursor.getColumnIndexOrThrow("id")
            val tagIdIdx   = cursor.getColumnIndexOrThrow("tag_id")
            val tsIdx      = cursor.getColumnIndexOrThrow("timestamp")
            val latIdx     = cursor.getColumnIndexOrThrow("latitude")
            val lngIdx     = cursor.getColumnIndexOrThrow("longitude")
            val weightIdx  = cursor.getColumnIndex("weight")
            val visualIdx  = cursor.getColumnIndex("visual_tag_number")
            val syncIdx    = cursor.getColumnIndex("sync_status")
            val sexIdx     = cursor.getColumnIndex("sex")
            val dobIdx     = cursor.getColumnIndex("dob")
            val pregIdx    = cursor.getColumnIndex("is_pregnant")
            val notesIdx   = cursor.getColumnIndex("notes")
            val dosageIdx        = cursor.getColumnIndex("dosage")
            val unitIdx          = cursor.getColumnIndex("dosage_unit")
            val adminIdx         = cursor.getColumnIndex("administered_by")
            val adminPersonIdIdx = cursor.getColumnIndex("administered_by_person_id")
            val signedIdx        = cursor.getColumnIndex("signed_by")
            val signedPersonIdIdx= cursor.getColumnIndex("signed_by_person_id")
            val animalUuidIdx    = cursor.getColumnIndex("animal_uuid")
            while (cursor.moveToNext()) {
                val lat          = if (cursor.isNull(latIdx)) null else cursor.getDouble(latIdx)
                val lng          = if (cursor.isNull(lngIdx)) null else cursor.getDouble(lngIdx)
                val wt           = if (weightIdx < 0 || cursor.isNull(weightIdx)) null else cursor.getDouble(weightIdx)
                val visual       = if (visualIdx < 0 || cursor.isNull(visualIdx)) null else cursor.getString(visualIdx)
                val status       = if (syncIdx < 0 || cursor.isNull(syncIdx)) vet.buffalo.scanner.SyncStatus.PENDING
                                   else runCatching { vet.buffalo.scanner.SyncStatus.valueOf(cursor.getString(syncIdx)) }
                                       .getOrDefault(vet.buffalo.scanner.SyncStatus.PENDING)
                val sex          = if (sexIdx < 0 || cursor.isNull(sexIdx)) null else cursor.getString(sexIdx)
                val dob          = if (dobIdx < 0 || cursor.isNull(dobIdx)) null else cursor.getString(dobIdx)
                val preg         = if (pregIdx < 0 || cursor.isNull(pregIdx)) null else cursor.getInt(pregIdx) == 1
                val notes        = if (notesIdx < 0 || cursor.isNull(notesIdx)) null else cursor.getString(notesIdx)
                val dosage       = if (dosageIdx < 0 || cursor.isNull(dosageIdx)) null else cursor.getDouble(dosageIdx)
                val unit         = if (unitIdx < 0 || cursor.isNull(unitIdx)) "ml" else cursor.getString(unitIdx)
                val admin        = if (adminIdx < 0 || cursor.isNull(adminIdx)) null else cursor.getString(adminIdx)
                val adminPersonId= if (adminPersonIdIdx < 0 || cursor.isNull(adminPersonIdIdx)) null else cursor.getLong(adminPersonIdIdx)
                val signed       = if (signedIdx < 0 || cursor.isNull(signedIdx)) null else cursor.getString(signedIdx)
                val signedPersonId= if (signedPersonIdIdx < 0 || cursor.isNull(signedPersonIdIdx)) null else cursor.getLong(signedPersonIdIdx)
                val animalUuid   = if (animalUuidIdx < 0 || cursor.isNull(animalUuidIdx)) null else cursor.getString(animalUuidIdx)
                result.add(
                    ScannedTag(
                        id                    = cursor.getString(idIdx),
                        tagId                 = cursor.getString(tagIdIdx),
                        timestamp             = cursor.getLong(tsIdx),
                        latitude              = lat,
                        longitude             = lng,
                        weight                = wt,
                        visualTagNumber       = visual,
                        syncStatus            = status,
                        sex                   = sex,
                        dob                   = dob,
                        isPregnant            = preg,
                        notes                 = notes,
                        dosage                = dosage,
                        dosageUnit            = unit,
                        administeredBy        = admin,
                        administeredByPersonId= adminPersonId,
                        signedBy              = signed,
                        signedByPersonId      = signedPersonId,
                        animalUuid            = animalUuid
                    )
                )
            }
        }
        return result
    }

    /** Legacy: save all scans into the single flat table (v1 style). Kept for any legacy callers; prefer saveNewSessionWithScans. */
    fun saveAllScans(scans: List<ScannedTag>) {
        // No-op for v2: callers should use saveNewSessionWithScans. If we ever need to support
        // a "default" session we could create one here.
    }

    /** Legacy: all scans across all sessions, newest first. Prefer getAllSessionsNewestFirst + getScansForSession. */
    fun getAllScansNewestFirst(): List<ScannedTag> {
        val result = mutableListOf<ScannedTag>()
        if (DB_VERSION >= 2) {
            readableDatabase.rawQuery(
                """
                SELECT id, tag_id, timestamp, latitude, longitude, weight
                FROM $TABLE_SCANS
                ORDER BY timestamp DESC
                """.trimIndent(),
                null
            ).use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow("id")
                val tagIdIdx = cursor.getColumnIndexOrThrow("tag_id")
                val tsIdx = cursor.getColumnIndexOrThrow("timestamp")
                val latIdx = cursor.getColumnIndexOrThrow("latitude")
                val lngIdx = cursor.getColumnIndexOrThrow("longitude")
                val weightIdx = cursor.getColumnIndex("weight")
                while (cursor.moveToNext()) {
                    val lat = if (cursor.isNull(latIdx)) null else cursor.getDouble(latIdx)
                    val lng = if (cursor.isNull(lngIdx)) null else cursor.getDouble(lngIdx)
                    val wt = if (weightIdx < 0 || cursor.isNull(weightIdx)) null else cursor.getDouble(weightIdx)
                    result.add(
                        ScannedTag(
                            id = cursor.getString(idIdx),
                            tagId = cursor.getString(tagIdIdx),
                            timestamp = cursor.getLong(tsIdx),
                            latitude = lat,
                            longitude = lng,
                            weight = wt
                        )
                    )
                }
            }
        }
        return result
    }

    fun clearAllScans() {
        writableDatabase.delete(TABLE_SCANS, null, null)
        writableDatabase.delete(TABLE_SESSIONS, null, null)
    }

    /**
     * All scans across every session, newest first — with session context (date, vaccine).
     * Used by the combined "My Scans" table view.
     */
    fun getAllScansFlat(userEmail: String? = null): List<ScanTableRow> {
        val result = mutableListOf<ScanTableRow>()
        val markNames = getAllMarkNames()
        val whereClause = if (userEmail != null) "WHERE s.user_email = ?" else ""
        val args = if (userEmail != null) arrayOf(userEmail) else null
        readableDatabase.rawQuery(
            """
            SELECT
                c.id, c.tag_id, c.timestamp, c.latitude, c.longitude,
                c.weight, c.visual_tag_number, c.sync_status,
                c.sex, c.dob, c.is_pregnant, c.notes,
                c.dosage, c.dosage_unit, c.administered_by, c.administered_by_person_id, c.signed_by, c.signed_by_person_id,
                c.animal_uuid,
                c.vaccine_name AS scan_vaccine,
                c.mark_number,
                c.mark_name,
                s.created_at  AS sess_created,
                s.vaccine_name AS sess_vaccine
            FROM $TABLE_SCANS c
            JOIN $TABLE_SESSIONS s ON s.id = c.session_id
            $whereClause
            ORDER BY c.timestamp DESC
            """.trimIndent(),
            args
        ).use { cursor ->
            val idIdx          = cursor.getColumnIndexOrThrow("id")
            val tagIdx         = cursor.getColumnIndexOrThrow("tag_id")
            val tsIdx          = cursor.getColumnIndexOrThrow("timestamp")
            val latIdx         = cursor.getColumnIndexOrThrow("latitude")
            val lngIdx         = cursor.getColumnIndexOrThrow("longitude")
            val weightIdx      = cursor.getColumnIndex("weight")
            val visualIdx      = cursor.getColumnIndex("visual_tag_number")
            val syncIdx        = cursor.getColumnIndex("sync_status")
            val sexIdx         = cursor.getColumnIndex("sex")
            val dobIdx         = cursor.getColumnIndex("dob")
            val pregIdx        = cursor.getColumnIndex("is_pregnant")
            val notesIdx       = cursor.getColumnIndex("notes")
            val dosageIdx          = cursor.getColumnIndex("dosage")
            val unitIdx            = cursor.getColumnIndex("dosage_unit")
            val adminIdx           = cursor.getColumnIndex("administered_by")
            val adminPersonIdIdx   = cursor.getColumnIndex("administered_by_person_id")
            val signedIdx          = cursor.getColumnIndex("signed_by")
            val signedPersonIdIdx  = cursor.getColumnIndex("signed_by_person_id")
            val animalUuidIdx      = cursor.getColumnIndex("animal_uuid")
            val markNumIdx         = cursor.getColumnIndex("mark_number")
            val markNameIdx        = cursor.getColumnIndex("mark_name")
            val sessDateIdx    = cursor.getColumnIndexOrThrow("sess_created")
            val scanVaccIdx    = cursor.getColumnIndex("scan_vaccine")
            val sessVaccIdx    = cursor.getColumnIndex("sess_vaccine")
            while (cursor.moveToNext()) {
                val lat    = if (cursor.isNull(latIdx))                              null else cursor.getDouble(latIdx)
                val lng    = if (cursor.isNull(lngIdx))                              null else cursor.getDouble(lngIdx)
                val wt     = if (weightIdx < 0   || cursor.isNull(weightIdx))        null else cursor.getDouble(weightIdx)
                val visual = if (visualIdx < 0   || cursor.isNull(visualIdx))        null else cursor.getString(visualIdx)
                val sex    = if (sexIdx < 0      || cursor.isNull(sexIdx))           null else cursor.getString(sexIdx)
                val dob    = if (dobIdx < 0      || cursor.isNull(dobIdx))           null else cursor.getString(dobIdx)
                val preg   = if (pregIdx < 0     || cursor.isNull(pregIdx))          null else cursor.getInt(pregIdx) == 1
                val notes  = if (notesIdx < 0    || cursor.isNull(notesIdx))         null else cursor.getString(notesIdx)
                val dosage        = if (dosageIdx < 0        || cursor.isNull(dosageIdx))        null else cursor.getDouble(dosageIdx)
                val unit          = if (unitIdx < 0          || cursor.isNull(unitIdx))          "ml" else cursor.getString(unitIdx)
                val admin         = if (adminIdx < 0         || cursor.isNull(adminIdx))         null else cursor.getString(adminIdx)
                val adminPersonId = if (adminPersonIdIdx < 0 || cursor.isNull(adminPersonIdIdx)) null else cursor.getLong(adminPersonIdIdx)
                val signed        = if (signedIdx < 0        || cursor.isNull(signedIdx))        null else cursor.getString(signedIdx)
                val signedPersonId= if (signedPersonIdIdx < 0|| cursor.isNull(signedPersonIdIdx))null else cursor.getLong(signedPersonIdIdx)
                val animalUuid    = if (animalUuidIdx < 0    || cursor.isNull(animalUuidIdx))    null else cursor.getString(animalUuidIdx)
                val markN         = if (markNumIdx < 0       || cursor.isNull(markNumIdx))       1 else cursor.getInt(markNumIdx)
                val savedMarkName = if (markNameIdx < 0     || cursor.isNull(markNameIdx))      null else cursor.getString(markNameIdx)
                val resolvedMarkName = savedMarkName ?: markNames[markN]
                val vacc   = when {
                    scanVaccIdx >= 0 && !cursor.isNull(scanVaccIdx) -> cursor.getString(scanVaccIdx)
                    sessVaccIdx >= 0 && !cursor.isNull(sessVaccIdx) -> cursor.getString(sessVaccIdx)
                    else -> null
                }
                val status = if (syncIdx < 0 || cursor.isNull(syncIdx)) vet.buffalo.scanner.SyncStatus.PENDING
                             else runCatching { vet.buffalo.scanner.SyncStatus.valueOf(cursor.getString(syncIdx)) }
                                 .getOrDefault(vet.buffalo.scanner.SyncStatus.PENDING)
                result.add(
                    ScanTableRow(
                        scan = ScannedTag(
                            id              = cursor.getString(idIdx),
                            tagId           = cursor.getString(tagIdx),
                            timestamp       = cursor.getLong(tsIdx),
                            latitude        = lat,
                            longitude       = lng,
                            weight          = wt,
                            visualTagNumber = visual,
                            syncStatus      = status,
                            sex             = sex,
                            dob             = dob,
                            isPregnant      = preg,
                            notes           = notes,
                            dosage                = dosage,
                            dosageUnit            = unit,
                            administeredBy        = admin,
                            administeredByPersonId= adminPersonId,
                            signedBy              = signed,
                            signedByPersonId      = signedPersonId,
                            animalUuid            = animalUuid,
                            markNumber            = markN,
                            markName              = resolvedMarkName
                        ),
                        sessionDate = cursor.getLong(sessDateIdx),
                        vaccineName = vacc
                    )
                )
            }
        }
        return result
    }

    /**
     * Look up a tag in the master RFID registry by its electronic ID.
     * Returns null if this tag has never been saved before (first-time scan).
     */
    fun findRfidTag(tagId: String, userEmail: String? = null): KnownRfidTag? {
        val whereClause = if (userEmail != null) "WHERE tag_id = ? AND user_email = ?" else "WHERE tag_id = ?"
        val args = if (userEmail != null) arrayOf(tagId, userEmail) else arrayOf(tagId)
        readableDatabase.rawQuery(
            """
            SELECT tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at, user_email, sex, dob, is_pregnant
            FROM $TABLE_RFID_TAGS
            $whereClause
            """.trimIndent(),
            args
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val visualIdx    = cursor.getColumnIndex("visual_tag_number")
            val weightIdx    = cursor.getColumnIndex("weight")
            val emailIdx     = cursor.getColumnIndex("user_email")
            val sexIdx       = cursor.getColumnIndex("sex")
            val dobIdx       = cursor.getColumnIndex("dob")
            val pregnantIdx  = cursor.getColumnIndex("is_pregnant")
            return KnownRfidTag(
                tagId           = cursor.getString(cursor.getColumnIndexOrThrow("tag_id")),
                visualTagNumber = if (visualIdx < 0 || cursor.isNull(visualIdx)) null else cursor.getString(visualIdx),
                weight          = if (weightIdx < 0 || cursor.isNull(weightIdx)) null else cursor.getDouble(weightIdx),
                firstScannedAt  = cursor.getLong(cursor.getColumnIndexOrThrow("first_scanned_at")),
                lastScannedAt   = cursor.getLong(cursor.getColumnIndexOrThrow("last_scanned_at")),
                userEmail       = if (emailIdx < 0 || cursor.isNull(emailIdx)) null else cursor.getString(emailIdx),
                sex             = if (sexIdx < 0 || cursor.isNull(sexIdx)) null else cursor.getString(sexIdx),
                dob             = if (dobIdx < 0 || cursor.isNull(dobIdx)) null else cursor.getString(dobIdx),
                isPregnant      = if (pregnantIdx < 0 || cursor.isNull(pregnantIdx)) null else cursor.getInt(pregnantIdx) == 1
            )
        }
    }

    /**
     * Insert or update the master RFID tag record.
     * - [first_scanned_at] is preserved from the original insert; never overwritten.
     * - [visual_tag_number] and [weight] are only updated when a non-null value is provided.
     *   This is intentional: if a scan mode (e.g. Vaccinate-only) does not capture weight or
     *   a visual tag number, we must NOT erase data that was set by a previous scan mode
     *   (e.g. Add Tag + Weight In). Null means "not captured this time", not "clear the value".
     * The buffer [scans] table is handled separately and may contain many rows per tag_id.
     */
    fun upsertRfidTag(
        tagId: String,
        visualTagNumber: String?,
        weight: Double?,
        timestamp: Long,
        userEmail: String = "unknown",
        sex: String? = null,
        dob: String? = null,
        isPregnant: Boolean? = null
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val insertValues = ContentValues().apply {
                put("tag_id", tagId)
                if (visualTagNumber != null) put("visual_tag_number", visualTagNumber) else putNull("visual_tag_number")
                if (weight != null) put("weight", weight) else putNull("weight")
                put("first_scanned_at", timestamp)
                put("last_scanned_at", timestamp)
                put("user_email", userEmail)
                if (sex != null) put("sex", sex) else putNull("sex")
                if (dob != null) put("dob", dob) else putNull("dob")
                if (isPregnant != null) put("is_pregnant", if (isPregnant) 1 else 0) else putNull("is_pregnant")
            }
            db.insertWithOnConflict(TABLE_RFID_TAGS, null, insertValues, SQLiteDatabase.CONFLICT_IGNORE)

            val updateValues = ContentValues().apply {
                if (visualTagNumber != null) put("visual_tag_number", visualTagNumber)
                if (weight != null) put("weight", weight)
                if (sex != null) put("sex", sex)
                if (dob != null) put("dob", dob)
                if (isPregnant != null) put("is_pregnant", if (isPregnant) 1 else 0)
                put("last_scanned_at", timestamp)
            }
            db.update(TABLE_RFID_TAGS, updateValues, "tag_id = ? AND user_email = ?", arrayOf(tagId, userEmail))

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Cache medicines into the local database.
     * Clears old cache and replaces with new list. Used after fetching from API.
     */
    fun cacheMedicines(medicines: List<vet.buffalo.scanner.api.Medicine>) {
        if (medicines.isEmpty()) return
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_MEDICINES, null, null)
            val now = System.currentTimeMillis()
            for (medicine in medicines) {
                writableDatabase.insert(TABLE_MEDICINES, null, ContentValues().apply {
                    put("id", medicine.id)
                    put("name", medicine.name)
                    if (medicine.medicineTypeId != null) put("medicine_type_id", medicine.medicineTypeId) else putNull("medicine_type_id")
                    put("cached_at", now)
                })
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /**
     * Get cached medicines, optionally filtered by medicine type.
     * Returns the cached list even if device has no internet.
     */
    fun getCachedMedicines(medicineTypeId: Long? = null): List<vet.buffalo.scanner.api.Medicine> {
        val result = mutableListOf<vet.buffalo.scanner.api.Medicine>()
        val (query, args) = if (medicineTypeId != null) {
            "SELECT id, name, medicine_type_id FROM $TABLE_MEDICINES WHERE medicine_type_id = ? ORDER BY name ASC" to arrayOf(medicineTypeId.toString())
        } else {
            "SELECT id, name, medicine_type_id FROM $TABLE_MEDICINES ORDER BY name ASC" to null
        }
        readableDatabase.rawQuery(query, args).use { cursor ->
            val idIdx   = cursor.getColumnIndexOrThrow("id")
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            val typeIdx = cursor.getColumnIndex("medicine_type_id")
            while (cursor.moveToNext()) {
                result.add(
                    vet.buffalo.scanner.api.Medicine(
                        id             = cursor.getLong(idIdx),
                        name           = cursor.getString(nameIdx),
                        medicineTypeId = if (typeIdx >= 0 && !cursor.isNull(typeIdx)) cursor.getLong(typeIdx) else null
                    )
                )
            }
        }
        return result
    }

    fun cacheMedicineTypes(types: List<vet.buffalo.scanner.api.MedicineType>) {
        if (types.isEmpty()) return
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_MEDICINE_TYPES, null, null)
            val now = System.currentTimeMillis()
            for (type in types) {
                writableDatabase.insert(TABLE_MEDICINE_TYPES, null, ContentValues().apply {
                    put("id", type.id)
                    put("name", type.name)
                    put("type_label", type.type)
                    put("is_controlled", if (type.isControlled) 1 else 0)
                    put("is_vaccine", if (type.isVaccine) 1 else 0)
                    put("cached_at", now)
                })
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun getCachedMedicineTypes(): List<vet.buffalo.scanner.api.MedicineType> {
        val result = mutableListOf<vet.buffalo.scanner.api.MedicineType>()
        readableDatabase.rawQuery(
            "SELECT id, name, type_label, is_controlled, is_vaccine FROM $TABLE_MEDICINE_TYPES ORDER BY name ASC",
            null
        ).use { cursor ->
            val idIdx           = cursor.getColumnIndexOrThrow("id")
            val nameIdx         = cursor.getColumnIndexOrThrow("name")
            val labelIdx        = cursor.getColumnIndexOrThrow("type_label")
            val controlledIdx   = cursor.getColumnIndexOrThrow("is_controlled")
            val vaccineIdx      = cursor.getColumnIndexOrThrow("is_vaccine")
            while (cursor.moveToNext()) {
                result.add(
                    vet.buffalo.scanner.api.MedicineType(
                        id           = cursor.getLong(idIdx),
                        name         = cursor.getString(nameIdx),
                        type         = cursor.getString(labelIdx),
                        isControlled = cursor.getInt(controlledIdx) == 1,
                        isVaccine    = cursor.getInt(vaccineIdx) == 1
                    )
                )
            }
        }
        return result
    }

    /**
     * Check if medicines cache has any data.
     * Returns false if cache is empty (first launch or cleared).
     */
    fun hasCachedMedicines(): Boolean {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) as cnt FROM $TABLE_MEDICINES",
            null
        ).use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0) > 0
        }
    }

    // ── Animals table ─────────────────────────────────────────────────────────

    /**
     * Returns all animals stored locally, ordered by last_updated descending.
     * The table is populated by the future API sync; it starts empty.
     */
    fun getAllAnimals(): List<AnimalRecord> {
        val result = mutableListOf<AnimalRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_ANIMALS ORDER BY last_updated DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursorToAnimalRecord(cursor))
            }
        }
        return result
    }

    /**
     * Returns all animals cached for a specific farm, identified by the numeric farm_id.
     */
    fun getAnimalsForFarm(farmId: String): List<AnimalRecord> {
        val result = mutableListOf<AnimalRecord>()
        readableDatabase.rawQuery(
            "SELECT * FROM $TABLE_ANIMALS WHERE farm_id = ? ORDER BY last_updated DESC",
            arrayOf(farmId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(cursorToAnimalRecord(cursor))
            }
        }
        return result
    }

    /**
     * Finds a cached API animal by RFID tag across all farms available to the user.
     *
     * Handles three common formats:
     *  - Exact match (raw tagId as scanned)
     *  - Space-stripped (API may include spaces between digit groups)
     *  - 16→15 digit FDX-B: if the API stored a 16-digit tag starting with '0' and the
     *    scanner produced a 15-digit tag (leading zero dropped), both directions are tried.
     */
    fun findAnimalByRfidTag(tagId: String): AnimalRecord? {
        val digitsOnly = tagId.filter { it.isDigit() }.ifBlank { tagId.trim() }
        // FDX-B: scanner strips leading zero → 15 digits; API may keep it → 16 digits
        val withLeadingZero = if (digitsOnly.length == 15) "0$digitsOnly" else digitsOnly
        val withoutLeadingZero = if (digitsOnly.length == 16 && digitsOnly.startsWith("0"))
            digitsOnly.drop(1) else digitsOnly
        readableDatabase.rawQuery(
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
            return cursorToAnimalRecord(cursor)
        }
    }

    private fun cursorToAnimalRecord(cursor: android.database.Cursor): AnimalRecord {
        val animalIdIdx = cursor.getColumnIndex("animal_id")
        val speciesIdx  = cursor.getColumnIndex("species")
        val notesIdx    = cursor.getColumnIndex("notes")
        val groupIdx    = cursor.getColumnIndex("group_name")
        return AnimalRecord(
            id          = cursor.getString(cursor.getColumnIndexOrThrow("id")),
            animalId    = if (animalIdIdx >= 0 && !cursor.isNull(animalIdIdx)) cursor.getLong(animalIdIdx) else null,
            rfidTag     = cursor.getString(cursor.getColumnIndexOrThrow("rfid_tag")),
            visualTag   = cursor.getString(cursor.getColumnIndexOrThrow("visual_tag")),
            name        = cursor.getString(cursor.getColumnIndexOrThrow("name")),
            species     = if (speciesIdx >= 0 && !cursor.isNull(speciesIdx)) cursor.getString(speciesIdx) else null,
            breed       = cursor.getString(cursor.getColumnIndexOrThrow("breed")),
            sex         = cursor.getString(cursor.getColumnIndexOrThrow("sex")),
            dateOfBirth = cursor.getString(cursor.getColumnIndexOrThrow("date_of_birth")),
            farmId      = cursor.getString(cursor.getColumnIndexOrThrow("farm_id")),
            status      = cursor.getString(cursor.getColumnIndexOrThrow("status")),
            lastUpdated = cursor.getLong(cursor.getColumnIndexOrThrow("last_updated")),
            notes       = if (notesIdx >= 0 && !cursor.isNull(notesIdx)) cursor.getString(notesIdx) else null,
            groupName   = if (groupIdx >= 0 && !cursor.isNull(groupIdx)) cursor.getString(groupIdx) else null
        )
    }

    /**
     * Inserts or replaces a single animal record (upsert by server id).
     * Call this when syncing data from the animals API endpoint.
     */
    fun upsertAnimal(animal: AnimalRecord) {
        writableDatabase.insertWithOnConflict(
            TABLE_ANIMALS, null,
            ContentValues().apply {
                put("id", animal.id)
                if (animal.animalId != null) put("animal_id", animal.animalId) else putNull("animal_id")
                if (animal.rfidTag != null) put("rfid_tag", animal.rfidTag) else putNull("rfid_tag")
                if (animal.visualTag != null) put("visual_tag", animal.visualTag) else putNull("visual_tag")
                if (animal.name != null) put("name", animal.name) else putNull("name")
                if (animal.species != null) put("species", animal.species) else putNull("species")
                if (animal.breed != null) put("breed", animal.breed) else putNull("breed")
                if (animal.sex != null) put("sex", animal.sex) else putNull("sex")
                if (animal.dateOfBirth != null) put("date_of_birth", animal.dateOfBirth) else putNull("date_of_birth")
                if (animal.farmId != null) put("farm_id", animal.farmId) else putNull("farm_id")
                if (animal.status != null) put("status", animal.status) else putNull("status")
                put("last_updated", animal.lastUpdated)
                if (animal.notes != null) put("notes", animal.notes) else putNull("notes")
                if (animal.groupName != null) put("group_name", animal.groupName) else putNull("group_name")
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /**
     * Deletes all cached animals belonging to a single farm.
     * Call this before inserting a fresh API response so deleted animals
     * on the server are also removed from the local cache.
     */
    fun deleteAnimalsForFarm(farmId: String) {
        writableDatabase.delete(TABLE_ANIMALS, "farm_id = ?", arrayOf(farmId))
    }

    /**
     * Replaces the entire animals table with data from the API.
     * Use this after a full sync — clears stale records first.
     */
    fun replaceAllAnimals(animals: List<AnimalRecord>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_ANIMALS, null, null)
            animals.forEach { upsertAnimal(it) }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    // ── Persons cache ────────────────────────────────────────────────────────

    fun cachePersons(persons: List<vet.buffalo.scanner.screens.PersonItem>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_PERSONS, null, null)
            val now = System.currentTimeMillis()
            for (p in persons) {
                writableDatabase.insert(TABLE_PERSONS, null, ContentValues().apply {
                    put("id", p.id)
                    put("name", p.name)
                    if (p.email != null) put("email", p.email) else putNull("email")
                    if (p.phone != null) put("phone", p.phone) else putNull("phone")
                    if (p.role != null) put("role", p.role) else putNull("role")
                    put("cached_at", now)
                })
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun getCachedPersons(): List<vet.buffalo.scanner.screens.PersonItem> {
        val result = mutableListOf<vet.buffalo.scanner.screens.PersonItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, email, phone, role FROM $TABLE_PERSONS ORDER BY name ASC",
            null
        ).use { cursor ->
            val idIdx    = cursor.getColumnIndexOrThrow("id")
            val nameIdx  = cursor.getColumnIndexOrThrow("name")
            val emailIdx = cursor.getColumnIndexOrThrow("email")
            val phoneIdx = cursor.getColumnIndexOrThrow("phone")
            val roleIdx  = cursor.getColumnIndexOrThrow("role")
            while (cursor.moveToNext()) {
                result.add(
                    vet.buffalo.scanner.screens.PersonItem(
                        id    = cursor.getLong(idIdx),
                        name  = cursor.getString(nameIdx),
                        email = if (cursor.isNull(emailIdx)) null else cursor.getString(emailIdx),
                        phone = if (cursor.isNull(phoneIdx)) null else cursor.getString(phoneIdx),
                        role  = if (cursor.isNull(roleIdx)) null else cursor.getString(roleIdx)
                    )
                )
            }
        }
        return result
    }

    fun hasCachedPersons(): Boolean {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $TABLE_PERSONS", null).use { c ->
            c.moveToFirst()
            return c.getInt(0) > 0
        }
    }

    // ── Farms cache ──────────────────────────────────────────────────────────

    fun cacheFarmsForPerson(personId: Long, farms: List<vet.buffalo.scanner.screens.FarmItem>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_FARMS, "person_id = ?", arrayOf(personId.toString()))
            val now = System.currentTimeMillis()
            for (f in farms) {
                writableDatabase.insertWithOnConflict(TABLE_FARMS, null, ContentValues().apply {
                    put("id", f.id)
                    put("person_id", personId)
                    put("name", f.name)
                    if (f.owner != null) put("owner", f.owner) else putNull("owner")
                    if (f.province != null) put("province", f.province) else putNull("province")
                    if (f.farmName != null) put("farm_name", f.farmName) else putNull("farm_name")
                    if (f.farmNumber != null) put("farm_number", f.farmNumber) else putNull("farm_number")
                    if (f.bunrUuid != null) put("bunr_uuid", f.bunrUuid) else putNull("bunr_uuid")
                    put("cached_at", now)
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    /**
     * Writes ALL farms for ALL persons in a single SQLite transaction.
     * Far more efficient than calling [cacheFarmsForPerson] in a loop (1 fsync vs N fsyncs).
     */
    fun cacheAllFarms(farmsByPersonId: Map<Long, List<vet.buffalo.scanner.screens.FarmItem>>) {
        writableDatabase.beginTransaction()
        try {
            writableDatabase.delete(TABLE_FARMS, null, null)
            val now = System.currentTimeMillis()
            for ((personId, farms) in farmsByPersonId) {
                for (f in farms) {
                    writableDatabase.insertWithOnConflict(TABLE_FARMS, null, ContentValues().apply {
                        put("id", f.id)
                        put("person_id", personId)
                        put("name", f.name)
                        if (f.owner != null) put("owner", f.owner) else putNull("owner")
                        if (f.province != null) put("province", f.province) else putNull("province")
                        if (f.farmName != null) put("farm_name", f.farmName) else putNull("farm_name")
                        if (f.farmNumber != null) put("farm_number", f.farmNumber) else putNull("farm_number")
                        if (f.bunrUuid != null) put("bunr_uuid", f.bunrUuid) else putNull("bunr_uuid")
                        put("cached_at", now)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
            }
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    fun getCachedFarmsForPerson(personId: Long): List<vet.buffalo.scanner.screens.FarmItem> {
        val result = mutableListOf<vet.buffalo.scanner.screens.FarmItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, owner, province, farm_name, farm_number, bunr_uuid FROM $TABLE_FARMS WHERE person_id = ? ORDER BY name ASC",
            arrayOf(personId.toString())
        ).use { cursor ->
            val idIdx      = cursor.getColumnIndexOrThrow("id")
            val nameIdx    = cursor.getColumnIndexOrThrow("name")
            val ownerIdx   = cursor.getColumnIndexOrThrow("owner")
            val provIdx    = cursor.getColumnIndexOrThrow("province")
            val fnameIdx   = cursor.getColumnIndexOrThrow("farm_name")
            val fnumIdx    = cursor.getColumnIndexOrThrow("farm_number")
            val uuidIdx    = cursor.getColumnIndex("bunr_uuid")
            while (cursor.moveToNext()) {
                result.add(
                    vet.buffalo.scanner.screens.FarmItem(
                        id         = cursor.getLong(idIdx),
                        name       = cursor.getString(nameIdx),
                        owner      = if (cursor.isNull(ownerIdx)) null else cursor.getString(ownerIdx),
                        province   = if (cursor.isNull(provIdx)) null else cursor.getString(provIdx),
                        farmName   = if (cursor.isNull(fnameIdx)) null else cursor.getString(fnameIdx),
                        farmNumber = if (cursor.isNull(fnumIdx)) null else cursor.getString(fnumIdx),
                        bunrUuid   = if (uuidIdx < 0 || cursor.isNull(uuidIdx)) null else cursor.getString(uuidIdx)
                    )
                )
            }
        }
        return result
    }

    /**
     * Loads ALL farms grouped by person_id in a single SQL query.
     * Returns a map of personId → list of FarmItem, far more efficient than
     * calling [getCachedFarmsForPerson] in a loop (1 query vs N queries).
     */
    fun getAllCachedFarms(): Map<Long, List<vet.buffalo.scanner.screens.FarmItem>> {
        val result = mutableMapOf<Long, MutableList<vet.buffalo.scanner.screens.FarmItem>>()
        readableDatabase.rawQuery(
            "SELECT id, person_id, name, owner, province, farm_name, farm_number, bunr_uuid FROM $TABLE_FARMS ORDER BY name ASC",
            null
        ).use { cursor ->
            val idIdx      = cursor.getColumnIndexOrThrow("id")
            val pidIdx     = cursor.getColumnIndexOrThrow("person_id")
            val nameIdx    = cursor.getColumnIndexOrThrow("name")
            val ownerIdx   = cursor.getColumnIndexOrThrow("owner")
            val provIdx    = cursor.getColumnIndexOrThrow("province")
            val fnameIdx   = cursor.getColumnIndexOrThrow("farm_name")
            val fnumIdx    = cursor.getColumnIndexOrThrow("farm_number")
            val uuidIdx    = cursor.getColumnIndex("bunr_uuid")
            while (cursor.moveToNext()) {
                val personId = cursor.getLong(pidIdx)
                val farm = vet.buffalo.scanner.screens.FarmItem(
                    id         = cursor.getLong(idIdx),
                    name       = cursor.getString(nameIdx),
                    owner      = if (cursor.isNull(ownerIdx)) null else cursor.getString(ownerIdx),
                    province   = if (cursor.isNull(provIdx)) null else cursor.getString(provIdx),
                    farmName   = if (cursor.isNull(fnameIdx)) null else cursor.getString(fnameIdx),
                    farmNumber = if (cursor.isNull(fnumIdx)) null else cursor.getString(fnumIdx),
                    bunrUuid   = if (uuidIdx < 0 || cursor.isNull(uuidIdx)) null else cursor.getString(uuidIdx)
                )
                result.getOrPut(personId) { mutableListOf() }.add(farm)
            }
        }
        return result
    }

    fun hasCachedFarmsForPerson(personId: Long): Boolean {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_FARMS WHERE person_id = ?",
            arrayOf(personId.toString())
        ).use { c ->
            c.moveToFirst()
            return c.getInt(0) > 0
        }
    }

    // ── Marks ─────────────────────────────────────────────────────────────────

    /** Returns the custom name for a mark number, or "Mark N" if not renamed. */
    fun getMarkName(markNumber: Int): String {
        readableDatabase.rawQuery(
            "SELECT name FROM $TABLE_MARKS WHERE mark_number = ?",
            arrayOf(markNumber.toString())
        ).use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return "Group $markNumber"
    }

    /** Stores a custom name for a mark number (upsert). */
    fun setMarkName(markNumber: Int, name: String) {
        writableDatabase.insertWithOnConflict(
            TABLE_MARKS, null,
            ContentValues().apply {
                put("mark_number", markNumber)
                put("name", name.trim().ifBlank { "Group $markNumber" })
            },
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Returns all stored mark names as a map of markNumber → name. */
    fun getAllMarkNames(): Map<Int, String> {
        val result = mutableMapOf<Int, String>()
        readableDatabase.rawQuery(
            "SELECT mark_number, name FROM $TABLE_MARKS",
            null
        ).use { c ->
            while (c.moveToNext()) {
                result[c.getInt(0)] = c.getString(1)
            }
        }
        return result
    }

    // ── Logout cache wipe ────────────────────────────────────────────────────

    /**
     * Clears all user-specific cached data: persons, farms, and medicines.
     * Call this on logout so a newly logged-in user always sees their own fresh data.
     * Scan history (scans table) is intentionally left intact.
     */
    fun clearUserCache() {
        writableDatabase.beginTransaction()
        try {
            // All of these are per-account — wipe them whenever a different user logs in
            writableDatabase.delete(TABLE_ANIMALS, null, null)
            writableDatabase.delete(TABLE_PERSONS, null, null)
            writableDatabase.delete(TABLE_FARMS, null, null)
            writableDatabase.delete(TABLE_MEDICINES, null, null)
            writableDatabase.delete(TABLE_MEDICINE_TYPES, null, null)
            writableDatabase.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    // ── Sync flag (per-user) ───────────────────────────────────────────────────
    // Tracks whether persons/farms were successfully fetched from the API at
    // least once for a specific user.  Keyed by email so the flag persists
    // across logout/login cycles.  Allows the UI to distinguish
    // "empty because the account has no farms" from "empty because we never
    // had internet to sync".

    private val prefs by lazy {
        appContext.getSharedPreferences("scan_db_flags", android.content.Context.MODE_PRIVATE)
    }

    private fun currentEmail(): String =
        vet.buffalo.scanner.auth.SessionManager(appContext).getEmail()
            ?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "unknown"

    fun setPersonsSynced(synced: Boolean) {
        prefs.edit().putBoolean("persons_synced_${currentEmail()}", synced).apply()
    }

    fun isPersonsSynced(): Boolean =
        prefs.getBoolean("persons_synced_${currentEmail()}", false)
}
