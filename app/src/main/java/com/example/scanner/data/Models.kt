package vet.buffalo.scanner.data

import vet.buffalo.scanner.ScannedTag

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
