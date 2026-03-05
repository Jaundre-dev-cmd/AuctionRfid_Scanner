package vet.buffalo.scanner.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Log
import vet.buffalo.scanner.BuildConfig
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "GoogleSignInHelper"

/**
 * Returns the Web client ID for Google Sign-In.
 * Priority:
 * 1) FIREBASE_WEB_CLIENT_ID gradle property (BuildConfig field)
 * 2) default_web_client_id generated from google-services.json
 */
fun getGoogleWebClientId(context: Context): String {
    BuildConfig.FIREBASE_WEB_CLIENT_ID.takeIf { it.isNotBlank() }?.let { return it }

    val generatedId = try {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    } catch (_: Exception) {
        null
    }
    return generatedId ?: ""
}

/**
 * Builds the Google Sign-In intent. Launch with ActivityResultLauncher; then pass the result intent to [getFirebaseIdTokenFromResult].
 */
fun getGoogleSignInIntent(activity: Activity): Intent? {
    val webClientId = getGoogleWebClientId(activity)
    if (webClientId.isBlank()) {
        Log.e(TAG, "Web client ID not found. Add app/google-services.json and/or set FIREBASE_WEB_CLIENT_ID in gradle.properties.")
        return null
    }
    val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
        .requestIdToken(webClientId)
        .requestEmail()
        .build()
    val client = GoogleSignIn.getClient(activity, options)
    return client.signInIntent
}

/**
 * From the Activity result intent (resultCode == Activity.RESULT_OK), get Google ID token, sign in to Firebase, and return the Firebase ID token.
 * Call [SessionManager.loginWithGoogle] with that token and the user's email.
 */
suspend fun getFirebaseIdTokenFromResult(activity: Activity, data: Intent?): Result<Pair<String, String?>> = suspendCancellableCoroutine { cont ->
    if (data == null) {
        cont.resume(Result.failure(Exception("No result data")))
        return@suspendCancellableCoroutine
    }
    val task = GoogleSignIn.getSignedInAccountFromIntent(data)
    try {
        val account = task.getResult(ApiException::class.java)
        val googleIdToken = account?.idToken
        if (googleIdToken.isNullOrBlank()) {
            cont.resume(Result.failure(Exception("No Google ID token")))
            return@suspendCancellableCoroutine
        }
        val email = account.email
        val auth = FirebaseAuth.getInstance()
        auth.signInWithCredential(GoogleAuthProvider.getCredential(googleIdToken, null))
            .addOnCompleteListener(activity) { signInTask ->
                if (!signInTask.isSuccessful) {
                    cont.resume(Result.failure(signInTask.exception ?: Exception("Firebase sign-in failed")))
                    return@addOnCompleteListener
                }
                val user = auth.currentUser ?: run {
                    cont.resume(Result.failure(Exception("No Firebase user")))
                    return@addOnCompleteListener
                }
                user.getIdToken(false).addOnCompleteListener { tokenTask ->
                    if (!tokenTask.isSuccessful) {
                        cont.resume(Result.failure(tokenTask.exception ?: Exception("Failed to get Firebase ID token")))
                        return@addOnCompleteListener
                    }
                    val firebaseIdToken = tokenTask.result?.token
                    if (firebaseIdToken.isNullOrBlank()) {
                        cont.resume(Result.failure(Exception("Firebase ID token is empty")))
                    } else {
                        cont.resume(Result.success(firebaseIdToken to email))
                    }
                }
            }
    } catch (e: ApiException) {
        cont.resume(Result.failure(e))
    }
}
