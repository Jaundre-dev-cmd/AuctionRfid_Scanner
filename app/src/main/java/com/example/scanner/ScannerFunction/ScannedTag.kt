package vet.buffalo.scanner

enum class SyncStatus { PENDING, SYNCED, FAILED }

data class ScannedTag(
    val id: String,
    val tagId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val weight: Double? = null,
    /** The short number printed/laser-etched on the physical ear tag (e.g. "5"). Separate from the RFID electronic number. */
    val visualTagNumber: String? = null,
    /** Whether this tag has been successfully uploaded to the server buffer table. */
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    /** Animal sex — "M" for Male, "F" for Female, null if not recorded. */
    val sex: String? = null,
    /** Date of birth in ISO format "yyyy-MM-dd", null if not recorded. */
    val dob: String? = null,
    /** Pregnancy status — true = pregnant, false = not pregnant, null = not recorded. */
    val isPregnant: Boolean? = null,
    /** Ear tag location setting at time of scan. */
    val earTagLocation: String? = null,
    /** The mark (group) number this tag was scanned under. */
    val markNumber: Int = 1,
    /** The display name of the mark at time of scan. */
    val markName: String? = null,
    /** The vaccine/medicine name active at scan time — null if Vaccinate was not selected. */
    val vaccineName: String? = null,
    /** Dosage in ml. */
    val dosage: Double? = null,
    /** Unit for dosage (e.g. "ml", "l"). */
    val dosageUnit: String? = "ml",
    /** Person ID of the person who administered the vaccine. */
    val administeredByPersonId: Long? = null,
    /** Display label of the person who administered the vaccine. */
    val administeredBy: String? = null,
    /** Person ID of the person who signed off on the administration. */
    val signedByPersonId: Long? = null,
    /** Display label of the person who signed off on the administration. */
    val signedBy: String? = null,
    /** Free-form notes entered by the operator at scan time. */
    val notes: String? = null,
    /** Server-side animal UUID if this tag is linked to an existing animal record. */
    val animalUuid: String? = null
)
