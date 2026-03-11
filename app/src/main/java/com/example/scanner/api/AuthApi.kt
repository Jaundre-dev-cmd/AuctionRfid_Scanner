package vet.buffalo.scanner.api

import com.google.gson.JsonObject
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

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

/** Response from GET /scanner-version/get-last-version */
data class ScannerVersionFile(
    @SerializedName("file_id") val fileId: Long? = null,
    @SerializedName("file_type") val fileType: String? = null,
    @SerializedName("file_name") val fileName: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

data class ScannerVersionData(
    val id: Long? = null,
    @SerializedName("scanner_version") val scannerVersion: String? = null,
    @SerializedName("is_active") val isActive: Int? = null,
    @SerializedName("file_id") val fileId: Long? = null,
    val file: ScannerVersionFile? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

/** Wrapper matching the actual API envelope: { "data": {...}, "message": "...", "status": 200 } */
data class ScannerVersionResponse(
    val data: ScannerVersionData? = null,
    val message: String? = null,
    val status: Int? = null
) {
    val scannerVersion: String? get() = data?.scannerVersion
    val file: ScannerVersionFile? get() = data?.file
}

interface AuthApi {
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

    /** GET https://api.buffalo.vet/api/scanner-version/get-last-version */
    @GET("scanner-version/get-last-version")
    suspend fun getLastScannerVersion(): Response<ScannerVersionResponse>
}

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
