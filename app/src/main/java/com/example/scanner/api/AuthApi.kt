package vet.buffalo.scanner.api

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

// ── Firebase Identity Toolkit REST API (no Play Services required) ──────────

data class FirebaseSignInRequest(
    val email: String,
    val password: String,
    val returnSecureToken: Boolean = true
)

data class FirebaseSignInResponse(
    val idToken: String?,
    val email: String?,
    val refreshToken: String?,
    val expiresIn: String?,
    val localId: String?,
    val error: FirebaseErrorWrapper? = null
)

data class FirebaseErrorWrapper(val code: Int?, val message: String?, val errors: List<Any>? = null)

interface FirebaseAuthApi {
    @POST("accounts:signInWithPassword")
    suspend fun signInWithEmailPassword(
        @Query("key") apiKey: String,
        @Body body: FirebaseSignInRequest
    ): Response<FirebaseSignInResponse>
}

/** Request body for POST /auth/login */
data class LoginRequest(
    val email: String,
    val password: String
)

/** Response body on 200 — supports token + optional user object. */
data class LoginResponse(
    val token: String? = null,
    @SerializedName("access_token") val access_token: String? = null,
    @SerializedName("accessToken") val accessToken: String? = null,
    val user: JsonObject? = null
)

/** User info from GET /users/by-email — adjust fields to match your API response. */
data class UserProfile(
    val id: Long? = null,
    val email: String? = null,
    val name: String? = null,
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    @SerializedName("full_name") val fullName: String? = null
) {
    fun displayName(): String = listOfNotNull(fullName, name, "$firstName $lastName".trim().takeIf { !it.isBlank() }, email)
        .firstOrNull()?.takeIf { it.isNotBlank() } ?: "User"
}

/** Request body for POST firebase-oauth — send Firebase ID token to get app JWT. */
data class FirebaseOAuthRequest(
    @SerializedName("id_token") val idToken: String
)

// ── OTA Version ──────────────────────────────────────────────────────────────

data class DeviceVersionFile(
    @SerializedName("id")         val id: Long? = null,
    @SerializedName("file_name")  val fileName: String? = null,
    @SerializedName("file_type")  val fileType: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

data class DeviceVersionInfo(
    @SerializedName("id")               val id: Long? = null,
    @SerializedName("scanner_version")  val scannerVersion: String? = null,
    @SerializedName("is_active")        val isActive: Int? = null,
    @SerializedName("file_id")          val fileId: Long? = null,
    @SerializedName("file")             val file: DeviceVersionFile? = null,
    @SerializedName("created_at")       val createdAt: String? = null,
    @SerializedName("updated_at")       val updatedAt: String? = null
)

data class DeviceUpdateData(
    @SerializedName("id")           val id: Long? = null,
    @SerializedName("uuid")         val uuid: String? = null,
    @SerializedName("fingerprint")  val fingerprint: String? = null,
    @SerializedName("tag")          val tag: String? = null,
    @SerializedName("version_id")   val versionId: Long? = null,
    @SerializedName("version")      val version: DeviceVersionInfo? = null,
    @SerializedName("created_at")   val createdAt: String? = null,
    @SerializedName("updated_at")   val updatedAt: String? = null
)

data class DeviceUpdateResponse(
    @SerializedName("message") val message: String? = null,
    @SerializedName("data")    val data: DeviceUpdateData? = null,
    @SerializedName("status")  val status: Int? = null
)

/** A single weight/measurement entry inside the scan's json data. */
data class MeasurementEntry(
    @SerializedName("measurement_type_id") val measurementTypeId: Int = 1,
    @SerializedName("measurement_label")   val measurementLabel: String = "Weight",
    @SerializedName("measurement_date")    val measurementDate: String,
    @SerializedName("value")               val value: Double,
    @SerializedName("unit")                val unit: String = "kg",
    @SerializedName("value_type")          val valueType: String = "decimal"
)

/** A single vaccine/medicine entry inside the scan's json data. */
data class VaccineEntry(
    @SerializedName("medicine_id")                  val medicineId: Long,
    @SerializedName("medicine_name")                val medicineName: String,
    @SerializedName("medicine_package_uuid_b64")    val medicinePackageUuidB64: String,
    @SerializedName("is_single_dose")               val isSingleDose: Boolean = true,
    @SerializedName("date_of_dose")                 val dateOfDose: String,
    @SerializedName("amount")                       val amount: Double? = null,
    @SerializedName("amount_unit")                  val amountUnit: String? = null,
    @SerializedName("administered_by_person_id")    val administeredByPersonId: Long? = null,
    @SerializedName("administered_by_person_label") val administeredByPersonLabel: String? = null,
    @SerializedName("signed_by_person_id")          val signedByPersonId: Long? = null,
    @SerializedName("signed_by_person_label")       val signedByPersonLabel: String? = null
)

/**
 * Extra data stored in the server's `json` column on the scan-tags buffer table.
 * Sent as the `"json"` field in each bulk-scan tag entry.
 * Each of the three fields is only included when the corresponding data was recorded:
 *   - visual_tag_number → only when a printed tag number was entered
 *   - measurements      → only when a weight was recorded
 *   - vaccines          → only when a medicine/vaccine session is active
 *
 * person_id / bunr_id: duplicated here and on [BulkScanTag] so backends that only persist from
 * the decoded `json` column still receive the same IDs as Postman/tests (top-level + inner string).
 */
data class TagJsonData(
    @SerializedName("animal_uuid")       val animalUuid: String? = null,
    @SerializedName("visual_tag_number") val visualTagNumber: String? = null,
    @SerializedName("sex")               val sex: String? = null,
    @SerializedName("pregnant")          val pregnant: Boolean? = null,
    @SerializedName("date_of_birth")     val dateOfBirth: String? = null,
    @SerializedName("measurements")      val measurements: List<MeasurementEntry>? = null,
    @SerializedName("vaccines")          val vaccines: List<VaccineEntry>? = null,
    @SerializedName("person_id")         val personId: Long? = null,
    @SerializedName("bunr_id")           val bunrId: Long? = null,
    @SerializedName("mark")              val mark: String? = null,
    @SerializedName("notes")             val notes: String? = null
)

/**
 * A single tag entry for POST /scan-tags/bulk-scan.
 * Field order and JSON names align with `scanning_animals_buffer` rows.
 */
data class BulkScanTag(
    @SerializedName("user_id")                   val userId: Long?,
    @SerializedName("tag_number")                val tagNumber: String,
    @SerializedName("scanned_at")                val scannedAt: String,
    @SerializedName("synced")                    val synced: Boolean = false,
    @SerializedName("latitude")                  val latitude: Double?,
    @SerializedName("longitude")                 val longitude: Double?,
    @SerializedName("fingerprint")               val fingerprint: String,
    @SerializedName("fingerprint_hash")          val fingerprintHash: String,
    @SerializedName(value = "package_uuid_b64", alternate = ["medicine_package_uuid_b64"])
    val medicinePackageUuidB64: String? = null,
    /**
     * Serialised as a JSON string (not a nested object) so the server stores it in its json column as-is.
     */
    @SerializedName("json")                      val json: String? = null,
    @SerializedName("person_id")                 val personId: Long? = null,
    @SerializedName("bunr_id")                   val bunrId: Long? = null,
    @SerializedName("mark")                      val mark: String? = null
)

/** Request body for POST /scan-tags/bulk-scan */
data class BulkScanRequest(
    val tags: List<BulkScanTag>
)

/** Response from POST /scan-tags/bulk-scan */
data class BulkScanResponse(
    val message: String?,
    val status: Int?
)

/** A single medicine from GET /medicine/get-medicines-list */
data class Medicine(
    val id: Long,
    val name: String,
    @SerializedName("medicine_type_id") val medicineTypeId: Long? = null
)

/** Response wrapper for GET /medicine/get-medicines-list */
data class MedicinesListResponse(
    val data: List<Medicine>?,
    val message: String?,
    val status: Int?
)

/** A single medicine type from GET /medicine/search-medicine-type */
data class MedicineType(
    @SerializedName("id")            val id: Long,
    @SerializedName("name")          val name: String,
    @SerializedName("type")          val type: String,
    @SerializedName("is_controlled") val isControlled: Boolean = false,
    @SerializedName("is_vaccine")    val isVaccine: Boolean = false
)

/** Paginated page of medicine types */
data class MedicineTypesPage(
    @SerializedName("data") val data: List<MedicineType>? = null
)

/** Response wrapper for GET /medicine/search-medicine-type */
data class MedicineTypesResponse(
    @SerializedName("message") val message: String? = null,
    @SerializedName("data")    val data: MedicineTypesPage? = null,
    @SerializedName("status")  val status: Int? = null
)

interface AuthApi {
    @POST("scan-tags/bulk-scan")
    suspend fun bulkScan(@Body body: BulkScanRequest): Response<BulkScanResponse>

    @GET("medicine/get-medicines-list")
    suspend fun getMedicinesList(): Response<MedicinesListResponse>

    @GET("medicine/search-medicine-type")
    suspend fun searchMedicineType(): Response<MedicineTypesResponse>
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): Response<LoginResponse>

    /**
     * Exchange Firebase ID token (from Google Sign-In) for app JWT.
     * POST https://api.buffalo.vet/api/firebase-oauth
     */
    @POST("firebase-oauth")
    suspend fun firebaseOAuth(@Body body: FirebaseOAuthRequest): Response<LoginResponse>

    /** Get current user from token (no email needed). */
    @GET("auth/me")
    suspend fun getMe(): Response<JsonObject>

    /** GET https://api.buffalo.vet/api/users/by-email?email=... */
    @GET("users/by-email")
    suspend fun getUserByEmail(@Query("email") email: String): Response<JsonObject>

    /** POST https://api.buffalo.vet/api/scanner-devices/assign-version */
    @POST("scanner-devices/assign-version")
    suspend fun assignVersion(@Body body: AssignVersionRequest): Response<JsonObject>

    /** POST https://api.buffalo.vet/api/scanner-devices/register */
    @POST("scanner-devices/register")
    suspend fun createDevice(@Body body: RegisterDeviceRequest): Response<JsonObject>

    /** GET https://api.buffalo.vet/api/scanner-devices/{fingerprint} */
    @GET("scanner-devices/{fingerprint}")
    suspend fun getDevice(
        @Path(value = "fingerprint", encoded = true) fingerprint: String
    ): Response<DeviceUpdateResponse>

    // ResponseBody return type — Retrofit delivers the raw stream without running it
    // through the Gson converter. This prevents OOM on large person/farm responses
    // (400+ records) because the converter would otherwise buffer the entire JSON tree
    // into memory as a JsonObject before parsing.
    @GET("persons/get-user-persons")
    suspend fun getUserPersons(): Response<ResponseBody>

    /**
     * GET /animals/get-animals-by-isolation-id-and-bunr-uuid?uuid={bunrUuid}
     * Returns all animals registered to a specific farm (bunr) identified by its UUID.
     * Uses raw ResponseBody to allow streaming JSON parsing without buffering the full response.
     */
    @GET("animals/get-animals-by-isolation-id-and-bunr-uuid")
    suspend fun getAnimalsByBunrUuid(
        @Query("uuid") bunrUuid: String
    ): Response<ResponseBody>

    @POST("qr-auth/initiate")
    suspend fun qrAuthInitiate(): Response<QrAuthInitiateResponse>

    @GET("qr-auth/status")
    suspend fun qrAuthStatus(@Query("qr_token") qrToken: String): Response<QrAuthStatusResponse>

    @GET("qr-auth/approve/{token}")
    suspend fun qrAuthApprove(@Path("token") token: String): Response<JsonObject>

    /** POST https://api.buffalo.vet/api/icc-device */
    @POST("icc-device")
    suspend fun createIccDevice(@Body body: IccDeviceRequest): Response<JsonObject>
}

data class RegisterDeviceRequest(
    @SerializedName("fingerprint") val fingerprint: String,
    @SerializedName("tag")         val tag: String
)

data class AssignVersionRequest(
    @SerializedName("fingerprint") val fingerprint: String,
    @SerializedName("version_id")  val versionId: Long
)

data class IccDeviceRequest(
    @SerializedName("user_id")     val userId: Long,
    @SerializedName("icc_id")      val iccId: String,
    @SerializedName("fingerprint") val fingerprint: String
)

// ── QR Auth ──────────────────────────────────────────────────────────────────

data class QrAuthInitiateResponse(
    @SerializedName("qr_token") val qrToken: String
)

data class QrAuthStatusUser(
    val id: Long? = null,
    val email: String? = null,
    val name: String? = null
)

data class QrAuthStatusResponse(
    val status: String,
    @SerializedName("bearer_token") val bearerToken: String? = null,
    val user: QrAuthStatusUser? = null
)

/** Try to get string from JSON object with any of the given keys (e.g. "name", "userName"). */
private fun JsonObject.stringOrNull(vararg keys: String): String? {
    for (k in keys) {
        if (!has(k)) continue
        try {
            val s = get(k).getAsString()
            if (s.isNotBlank()) return s
        } catch (_: Exception) { }
    }
    return null
}

/** Try to get long from JSON (handles number or numeric string). */
private fun JsonObject.longOrNull(key: String): Long? {
    if (!has(key)) return null
    return try {
        val el = get(key)
        when {
            el.isJsonPrimitive && el.asJsonPrimitive.isNumber -> el.getAsLong()
            el.isJsonPrimitive && el.asJsonPrimitive.isString -> el.getAsString().toLongOrNull()
            else -> null
        }
    } catch (_: Exception) { null }
}

/**
 * Parse user from GET /users/by-email response.
 * Handles: flat object, or wrapped in "data"/"user"; and multiple field names (snake_case, camelCase).
 */
fun JsonObject.toUserProfile(): UserProfile? {
    val obj = when {
        has("data") && get("data").isJsonObject -> getAsJsonObject("data")
        has("user") && get("user").isJsonObject -> getAsJsonObject("user")
        else -> this
    }
    val id = obj.longOrNull("id")
    val email = obj.stringOrNull("email")
    val firstName = obj.stringOrNull("first_name", "firstName")
    val lastName = obj.stringOrNull("last_name", "lastName")
    val fullName = obj.stringOrNull("full_name", "fullName")
    val name = obj.stringOrNull("name", "userName", "displayName")
        ?: fullName
        ?: listOfNotNull(firstName, lastName).joinToString(" ").takeIf { it.isNotBlank() }
    if (id == null && email.isNullOrBlank() && name.isNullOrBlank()) return null
    return UserProfile(
        id = id,
        email = email,
        name = name,
        firstName = firstName,
        lastName = lastName,
        fullName = fullName
    )
}
