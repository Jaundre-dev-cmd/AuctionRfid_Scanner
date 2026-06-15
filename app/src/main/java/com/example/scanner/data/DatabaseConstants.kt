package vet.buffalo.scanner.data

object DatabaseConstants {
    const val DB_NAME = "scanner_data.db"
    const val DB_VERSION = 33

    const val TABLE_SESSIONS = "scan_sessions"
    const val TABLE_SCANS = "scans"
    const val TABLE_MEDICINES = "medicines"
    const val TABLE_MEDICINE_TYPES = "medicine_types"
    const val TABLE_RFID_TAGS = "rfid_tags"
    const val TABLE_ANIMALS = "animals"
    const val TABLE_PERSONS = "persons"
    const val TABLE_FARMS = "farms"
    const val TABLE_MARKS = "marks"

    const val INDEX_FARMS_PERSON = "idx_farms_person"
}
