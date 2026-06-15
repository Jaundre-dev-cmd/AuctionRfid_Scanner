package vet.buffalo.scanner.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import vet.buffalo.scanner.data.DatabaseConstants.DB_NAME
import vet.buffalo.scanner.data.DatabaseConstants.DB_VERSION
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_ANIMALS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_FARMS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MARKS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINES
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_MEDICINE_TYPES
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_PERSONS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_RFID_TAGS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SCANS
import vet.buffalo.scanner.data.DatabaseConstants.TABLE_SESSIONS

/**
 * Local SQLite database helper.
 * Responsible only for schema creation and migrations.
 * Data access is handled by specialized DAOs and Repositories.
 */
class ScanDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        // 1. Create Tables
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
        db.execSQL(
            """
            CREATE TABLE $TABLE_MARKS (
                mark_number INTEGER PRIMARY KEY,
                name TEXT NOT NULL
            )
            """.trimIndent()
        )

        // 2. Create Indexes (Performance Optimization)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_animals_rfid ON $TABLE_ANIMALS(rfid_tag)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_session ON $TABLE_SCANS(session_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_sync ON $TABLE_SCANS(sync_status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_timestamp ON $TABLE_SCANS(timestamp)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.beginTransaction()
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_SESSIONS (id TEXT PRIMARY KEY, name TEXT NOT NULL, created_at INTEGER NOT NULL)")
                try {
                    db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN session_id TEXT")
                } catch (e: Exception) {
                    if (!e.message.orEmpty().contains("duplicate column")) throw e
                }
                db.execSQL("INSERT OR IGNORE INTO $TABLE_SESSIONS (id, name, created_at) VALUES ('legacy', 'Previous scans', 0)")
                db.execSQL("UPDATE $TABLE_SCANS SET session_id = 'legacy' WHERE session_id IS NULL")
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_MEDICINES (id INTEGER PRIMARY KEY, name TEXT NOT NULL, cached_at INTEGER NOT NULL)")
        }
        if (oldVersion < 4) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN weight REAL") } catch (e: Exception) {}
        }
        if (oldVersion < 5) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN visual_tag_number TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 6) {
            try { db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN vaccine_name TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 7) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_RFID_TAGS (tag_id TEXT PRIMARY KEY, visual_tag_number TEXT, weight REAL, first_scanned_at INTEGER NOT NULL, last_scanned_at INTEGER NOT NULL)")
        }
        if (oldVersion < 8) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN sync_status TEXT NOT NULL DEFAULT 'PENDING'") } catch (e: Exception) {}
        }
        if (oldVersion < 9) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN cached_payload TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 10) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_ANIMALS (id TEXT PRIMARY KEY, rfid_tag TEXT, visual_tag TEXT, name TEXT, breed TEXT, sex TEXT, date_of_birth TEXT, farm_id TEXT, status TEXT, last_updated INTEGER NOT NULL)")
        }
        if (oldVersion < 11) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN vaccine_name TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 12) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN sex TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 13) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dob TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 14) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN is_pregnant INTEGER") } catch (e: Exception) {}
            }
        if (oldVersion < 15) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN is_pregnant INTEGER") } catch (e: Exception) {}
            }
        if (oldVersion < 17) {
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_PERSONS (id INTEGER PRIMARY KEY, name TEXT NOT NULL, email TEXT, phone TEXT, role TEXT, cached_at INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_FARMS (id INTEGER NOT NULL, person_id INTEGER NOT NULL, name TEXT NOT NULL, owner TEXT, province TEXT, farm_name TEXT, farm_number TEXT, cached_at INTEGER NOT NULL, PRIMARY KEY (id, person_id))")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
        }
        if (oldVersion < 18) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN mark_number INTEGER NOT NULL DEFAULT 1") } catch (e: Exception) {}
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_MARKS (mark_number INTEGER PRIMARY KEY, name TEXT NOT NULL)")
        }
        if (oldVersion < 19) {
            try { db.execSQL("ALTER TABLE $TABLE_MEDICINES ADD COLUMN medicine_type_id INTEGER") } catch (e: Exception) {}
            db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE_MEDICINE_TYPES (id INTEGER PRIMARY KEY, name TEXT NOT NULL, type_label TEXT NOT NULL, is_controlled INTEGER NOT NULL DEFAULT 0, is_vaccine INTEGER NOT NULL DEFAULT 0, cached_at INTEGER NOT NULL)")
        }
        if (oldVersion < 20) {
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_FARMS}_old")
            db.execSQL("ALTER TABLE $TABLE_FARMS RENAME TO ${TABLE_FARMS}_old")
            db.execSQL("CREATE TABLE $TABLE_FARMS (id INTEGER NOT NULL, person_id INTEGER NOT NULL, name TEXT NOT NULL, owner TEXT, province TEXT, farm_name TEXT, farm_number TEXT, cached_at INTEGER NOT NULL, PRIMARY KEY (id, person_id))")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_farms_person ON $TABLE_FARMS(person_id)")
            db.execSQL("INSERT OR IGNORE INTO $TABLE_FARMS SELECT id, person_id, name, owner, province, farm_name, farm_number, cached_at FROM ${TABLE_FARMS}_old")
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_FARMS}_old")
        }
        if (oldVersion < 21) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN user_email TEXT")
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN person_name TEXT")
                db.execSQL("ALTER TABLE $TABLE_SESSIONS ADD COLUMN farm_name TEXT")
            } catch (e: Exception) {}
        }
        if (oldVersion < 22) {
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_RFID_TAGS}_old")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS RENAME TO ${TABLE_RFID_TAGS}_old")
            db.execSQL("CREATE TABLE $TABLE_RFID_TAGS (tag_id TEXT NOT NULL, visual_tag_number TEXT, weight REAL, first_scanned_at INTEGER NOT NULL, last_scanned_at INTEGER NOT NULL, user_email TEXT NOT NULL DEFAULT 'unknown', PRIMARY KEY (tag_id, user_email))")
            db.execSQL("INSERT OR IGNORE INTO $TABLE_RFID_TAGS (tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at, user_email) SELECT tag_id, visual_tag_number, weight, first_scanned_at, last_scanned_at, 'unknown' FROM ${TABLE_RFID_TAGS}_old")
            db.execSQL("DROP TABLE IF EXISTS ${TABLE_RFID_TAGS}_old")
        }
        if (oldVersion < 23) {
            try {
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN sex TEXT")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN dob TEXT")
            db.execSQL("ALTER TABLE $TABLE_RFID_TAGS ADD COLUMN is_pregnant INTEGER")
            } catch (e: Exception) {}
        }
        if (oldVersion < 24) {
            try {
                db.execSQL("ALTER TABLE $TABLE_FARMS ADD COLUMN bunr_uuid TEXT")
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN animal_id INTEGER")
                db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN species TEXT")
            } catch (e: Exception) {}
        }
        if (oldVersion < 25) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN notes TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 26) {
            try { db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN notes TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 27) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dosage REAL")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN administered_by TEXT")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN signed_by TEXT")
            } catch (e: Exception) {}
        }
        if (oldVersion < 28) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN dosage_unit TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 29) {
            try {
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN administered_by_person_id INTEGER")
                db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN signed_by_person_id INTEGER")
            } catch (e: Exception) {}
        }
        if (oldVersion < 30) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN animal_uuid TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 31) {
            try { db.execSQL("ALTER TABLE $TABLE_ANIMALS ADD COLUMN group_name TEXT") } catch (e: Exception) {}
        }
        if (oldVersion < 32) {
            try { db.execSQL("ALTER TABLE $TABLE_SCANS ADD COLUMN mark_name TEXT") } catch (e: Exception) {}
        }

        // --- Version 33 Migration: Performance Indexes ---
        if (oldVersion < 33) {
            try {
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_animals_rfid ON $TABLE_ANIMALS(rfid_tag)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_session ON $TABLE_SCANS(session_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_sync ON $TABLE_SCANS(sync_status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS idx_scans_timestamp ON $TABLE_SCANS(timestamp)")
            } catch (e: Exception) {
                android.util.Log.e("ScanDB", "Failed to create performance indexes: ${e.message}")
            }
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        android.util.Log.w("ScanDB", "onDowngrade from $oldVersion → $newVersion — ignoring")
    }
}