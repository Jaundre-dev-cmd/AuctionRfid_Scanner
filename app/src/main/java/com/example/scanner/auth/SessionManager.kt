package vet.buffalo.scanner.auth

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import vet.buffalo.scanner.api.FirebaseAuthApi
import vet.buffalo.scanner.api.FirebaseOAuthRequest
import vet.buffalo.scanner.api.FirebaseSignInRequest
import vet.buffalo.scanner.api.LoginRequest
import vet.buffalo.scanner.api.LoginResponse
import vet.buffalo.scanner.api.TokenHolder
import vet.buffalo.scanner.api.UserProfile
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.api.firebaseAuthApi
import vet.buffalo.scanner.api.toUserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.io.IOException
import javax.net.ssl.SSLException

private const val PREFS_NAME = "buffalo_auth"
private const val KEY_TOKEN = "auth_token"
private const val KEY_EMAIL = "user_email"
private const val KEY_PROFILE = "user_profile"

private val gson = Gson()

/** Strip leading "Bearer " so we always send exactly "Bearer <token>" in the header. */
private fun normalizeBearerToken(value: String): String =
    value.trim().removePrefix("Bearer ").removePrefix("bearer ").trim()

class SessionManager(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        TokenHolder.token = prefs.getString(KEY_TOKEN, null)
    }

    fun isLoggedIn(): Boolean = getToken() != null

    fun getToken(): String? = prefs.getString(KEY_TOKEN, null)

    fun getEmail(): String? = prefs.getString(KEY_EMAIL, null)

    fun saveToken(token: String?) {
        prefs.edit().putString(KEY_TOKEN, token).apply()
        TokenHolder.token = token
    }

    fun saveEmail(email: String?) {
        prefs.edit().putString(KEY_EMAIL, email).apply()
    }

    fun saveProfile(profile: UserProfile?) {
        prefs.edit().putString(KEY_PROFILE, profile?.let { gson.toJson(it) }).apply()
    }

    fun getProfile(): UserProfile? {
        val json = prefs.getString(KEY_PROFILE, null) ?: return null
        return try { gson.fromJson(json, UserProfile::class.java) } catch (_: Exception) { null }
    }

    fun logout() {
        saveToken(null)
        prefs.edit().putString(KEY_EMAIL, null).apply()
        saveProfile(null)
        // DB cleanup is handled by the caller on an IO coroutine to avoid main-thread SQLite
    }

    sealed class ProfileResult {
        data class Success(val profile: UserProfile) : ProfileResult()
        data object NotFound : ProfileResult()
        data object NoEmail : ProfileResult()
        data class Error(val message: String) : ProfileResult()
    }

    /** Fetches user: saved from login, then GET auth/me, then GET users/by-email. Never shows "user not found" when logged in. */
    suspend fun fetchProfile(): ProfileResult = withContext(Dispatchers.IO) {
        val email = getEmail()?.trim()?.takeIf { it.isNotBlank() }
        if (getToken().isNullOrBlank()) return@withContext ProfileResult.Error("Not logged in")
        if (email == null) return@withContext ProfileResult.NoEmail

        getProfile()?.let { return@withContext ProfileResult.Success(it) }

        try {
            val meResponse = authApi.getMe()
            if (meResponse.isSuccessful) {
                val profile = meResponse.body()?.toUserProfile() ?: UserProfile(email = email)
                saveProfile(profile)
                return@withContext ProfileResult.Success(profile)
            }
        } catch (_: Exception) { }

        try {
            Log.d("SessionManager", "Trying by-email with: $email")
            val response = authApi.getUserByEmail(email)
            when (response.code()) {
                200 -> {
                    val body = response.body()
                    val profile = body?.toUserProfile() ?: UserProfile(email = email)
                    saveProfile(profile)
                    ProfileResult.Success(profile)
                }
                404 -> {
                    saveProfile(UserProfile(email = email))
                    ProfileResult.Success(UserProfile(email = email))
                }
                401 -> ProfileResult.Error("Session expired. Please log in again.")
                else -> {
                    saveProfile(UserProfile(email = email))
                    ProfileResult.Success(UserProfile(email = email))
                }
            }
        } catch (e: Exception) {
            Log.e("SessionManager", "fetchProfile failed", e)
            saveProfile(UserProfile(email = email))
            ProfileResult.Success(UserProfile(email = email))
        }
    }

    /**
     * Exchange Firebase ID token (from Google Sign-In) for app JWT via api.buffalo.vet/api/firebase-oauth.
     * Call this after signing in with Firebase Auth using Google credential and getting the ID token.
     */
    suspend fun loginWithGoogle(firebaseIdToken: String, email: String?): LoginResult = withContext(Dispatchers.IO) {
        if (firebaseIdToken.isBlank()) return@withContext LoginResult.Error("No ID token")
        try {
            val response = authApi.firebaseOAuth(FirebaseOAuthRequest(idToken = firebaseIdToken))
            when (response.code()) {
                200 -> {
                    val body = response.body()
                    val raw = body?.token?.takeIf { it.isNotBlank() }
                        ?: body?.access_token?.takeIf { it.isNotBlank() }
                        ?: body?.accessToken?.takeIf { it.isNotBlank() }
                    if (!raw.isNullOrBlank()) {
                        saveToken(normalizeBearerToken(raw))
                        saveEmail(email?.trim() ?: "")
                        body?.user?.toUserProfile()?.let { saveProfile(it) }
                        return@withContext LoginResult.Success
                    }
                    LoginResult.Error("No token in response")
                }
                401 -> LoginResult.InvalidCredentials
                500 -> LoginResult.Error("Server error. Please try again later.")
                else -> LoginResult.Error("Login failed (${response.code()})")
            }
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> LoginResult.InvalidCredentials
                500 -> LoginResult.Error("Server error. Please try again later.")
                else -> LoginResult.Error(e.message() ?: "Request failed")
            }
        } catch (e: UnknownHostException) {
            LoginResult.Error("Cannot reach server. Check Wi‑Fi or try again later.")
        } catch (e: SocketTimeoutException) {
            LoginResult.Error("Request timed out. Try again.")
        } catch (e: ConnectException) {
            LoginResult.Error("Connection failed. Server may be unavailable.")
        } catch (e: SSLException) {
            LoginResult.Error("Secure connection failed: ${e.message ?: "SSL error"}")
        } catch (e: IOException) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "Network error"
            LoginResult.Error(msg)
        } catch (e: Exception) {
            LoginResult.Error(e.message ?: "Something went wrong")
        }
    }

    sealed class LoginResult {
        data object Success : LoginResult()
        data object InvalidCredentials : LoginResult()
        data class Error(val message: String) : LoginResult()
    }

    fun loginWithQrToken(bearerToken: String, email: String?, name: String?, userId: Long?) {
        saveToken(normalizeBearerToken(bearerToken))
        saveEmail(email ?: "")
        saveProfile(UserProfile(id = userId, email = email, name = name))
    }

    /**
     * Login via Firebase REST API (no Google Play Services required).
     * Calls Firebase Identity Toolkit directly over HTTPS to get a Firebase ID token,
     * then exchanges it with the Buffalo Analytics backend via /api/firebase-oauth.
     * Works on any Android device including custom ROMs without Play Services.
     */
    suspend fun loginWithFirebaseEmail(email: String, password: String, apiKey: String): LoginResult = withContext(Dispatchers.IO) {
        if (email.isBlank() || password.isBlank()) {
            return@withContext LoginResult.Error("Email and password are required")
        }
        try {
            val firebaseResponse = firebaseAuthApi.signInWithEmailPassword(
                apiKey = apiKey,
                body = FirebaseSignInRequest(email = email.trim(), password = password)
            )
            val firebaseIdToken = when {
                !firebaseResponse.isSuccessful -> {
                    val errorMsg = firebaseResponse.body()?.error?.message
                        ?: "Firebase sign-in failed (${firebaseResponse.code()})"
                    val friendly = when {
                        errorMsg.contains("INVALID_PASSWORD", ignoreCase = true) ||
                        errorMsg.contains("EMAIL_NOT_FOUND", ignoreCase = true) ||
                        errorMsg.contains("INVALID_LOGIN_CREDENTIALS", ignoreCase = true) -> return@withContext LoginResult.InvalidCredentials
                        errorMsg.contains("TOO_MANY_ATTEMPTS", ignoreCase = true) -> return@withContext LoginResult.Error("Too many attempts. Try again later.")
                        else -> return@withContext LoginResult.Error(errorMsg)
                    }
                    friendly
                }
                firebaseResponse.body()?.idToken.isNullOrBlank() -> {
                    return@withContext LoginResult.Error("No token returned from Firebase")
                }
                else -> firebaseResponse.body()!!.idToken!!
            }

            // Exchange Firebase ID token for Buffalo Analytics app JWT
            val oauthResponse = authApi.firebaseOAuth(FirebaseOAuthRequest(idToken = firebaseIdToken))
            when (oauthResponse.code()) {
                200 -> {
                    val body = oauthResponse.body()
                    val raw = body?.token?.takeIf { it.isNotBlank() }
                        ?: body?.access_token?.takeIf { it.isNotBlank() }
                        ?: body?.accessToken?.takeIf { it.isNotBlank() }
                    if (!raw.isNullOrBlank()) {
                        saveToken(normalizeBearerToken(raw))
                        saveEmail(email.trim())
                        body?.user?.toUserProfile()?.let { saveProfile(it) }
                        LoginResult.Success
                    } else {
                        LoginResult.Error("No app token in response")
                    }
                }
                401 -> LoginResult.InvalidCredentials
                else -> LoginResult.Error("Server error (${oauthResponse.code()})")
            }
        } catch (e: UnknownHostException) {
            LoginResult.Error("Cannot reach server. Check internet connection.")
        } catch (e: SocketTimeoutException) {
            LoginResult.Error("Request timed out. Try again.")
        } catch (e: IOException) {
            LoginResult.Error(e.message?.takeIf { it.isNotBlank() } ?: "Network error")
        } catch (e: Exception) {
            LoginResult.Error(e.message ?: "Something went wrong")
        }
    }

    suspend fun login(email: String, password: String): LoginResult = withContext(Dispatchers.IO) {
        if (email.isBlank() || password.isBlank()) {
            return@withContext LoginResult.Error("Email and password are required")
        }
        try {
            val response = authApi.login(LoginRequest(email = email.trim(), password = password))
            when (response.code()) {
                200 -> {
                    val body = response.body()
                    val raw = body?.token?.takeIf { it.isNotBlank() }
                        ?: body?.access_token?.takeIf { it.isNotBlank() }
                        ?: body?.accessToken?.takeIf { it.isNotBlank() }
                    if (!raw.isNullOrBlank()) {
                        saveToken(normalizeBearerToken(raw))
                        saveEmail(email.trim())
                        body?.user?.toUserProfile()?.let { saveProfile(it) }
                    }
                    LoginResult.Success
                }
                401 -> LoginResult.InvalidCredentials
                500 -> LoginResult.Error("Server error. Please try again later.")
                else -> LoginResult.Error("Login failed (${response.code()})")
            }
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> LoginResult.InvalidCredentials
                500 -> LoginResult.Error("Server error. Please try again later.")
                else -> LoginResult.Error(e.message() ?: "Request failed")
            }
        } catch (e: UnknownHostException) {
            LoginResult.Error("Cannot reach server. Check Wi‑Fi or try again later.")
        } catch (e: SocketTimeoutException) {
            LoginResult.Error("Request timed out. Try again.")
        } catch (e: ConnectException) {
            LoginResult.Error("Connection failed. Server may be unavailable.")
        } catch (e: SSLException) {
            LoginResult.Error("Secure connection failed: ${e.message ?: "SSL error"}")
        } catch (e: IOException) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: "Network error"
            LoginResult.Error(msg)
        } catch (e: Exception) {
            LoginResult.Error(e.message ?: "Something went wrong")
        }
    }
}
