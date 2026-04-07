package vet.buffalo.scanner.api

import android.util.Log
import com.google.gson.GsonBuilder
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

// Profile endpoint: https://api.buffalo.vet/api/users/by-email?email=...
private const val BASE_URL = "https://api.buffalo.vet/api/"

private val urlLoggingInterceptor = Interceptor { chain ->
    val request = chain.request()
    Log.d("API", "URL: ${request.url}")
    chain.proceed(request)
}

/** Bearer token for API requests; set by SessionManager on login, cleared on logout. */
object TokenHolder {
    @Volatile var token: String? = null
}

private val authInterceptor = Interceptor { chain ->
    val token = TokenHolder.token?.takeIf { it.isNotBlank() }
    val request = if (token != null) {
        val bearer = "Bearer $token"
        Log.d("API", "Adding Authorization: Bearer <token> (${token.length} chars)")
        chain.request().newBuilder()
            .header("Authorization", bearer)
            .build()
    } else {
        Log.d("API", "No token — request without Authorization header")
        chain.request()
    }
    chain.proceed(request)
}

private val loggingInterceptor = HttpLoggingInterceptor().apply {
    level = HttpLoggingInterceptor.Level.BASIC
}

/**
 * Workaround for "Trust anchor for certification path not found":
 * the server (api.buffalo.vet) may use a self-signed cert or incomplete chain.
 * This trusts the server for API calls only. Prefer fixing the server's SSL in production.
 */
private fun createUnsafeOkHttpClient(): OkHttpClient {
    val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    })
    val sslContext = SSLContext.getInstance("TLS").apply {
        init(null, trustAllCerts, SecureRandom())
    }
    return OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(urlLoggingInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
        .hostnameVerifier { _, _ -> true }
        // Limit idle connections kept alive in the pool.
        // Default is 5 connections × 5 min keep-alive; each idle socket holds
        // ~64 KB of read buffer.  3 connections / 30 s is more than enough for
        // the API calls this app makes and reduces background memory pressure.
        .connectionPool(ConnectionPool(3, 30, TimeUnit.SECONDS))
        .build()
}

private val okHttpClient = createUnsafeOkHttpClient()

private val gson = GsonBuilder()
    .serializeSpecialFloatingPointValues()
    .serializeNulls()   // send null fields explicitly so the server receives them (e.g. latitude, longitude)
    .create()

private val retrofit = Retrofit.Builder()
    .baseUrl(BASE_URL)
    .client(okHttpClient)
    .addConverterFactory(GsonConverterFactory.create(gson))
    .build()

val authApi: AuthApi = retrofit.create(AuthApi::class.java)

/**
 * OkHttp client for downloading APK files (no auth, longer timeouts, same SSL trust
 * workaround as the API client so downloads from www.buffalo.vet don't fail on devices
 * that reject the server's certificate chain).
 */
val downloadHttpClient: OkHttpClient by lazy {
    val trustAllCerts = arrayOf<TrustManager>(object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    })
    val sslContext = SSLContext.getInstance("TLS").apply {
        init(null, trustAllCerts, SecureRandom())
    }
    OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .sslSocketFactory(sslContext.socketFactory, trustAllCerts[0] as X509TrustManager)
        .hostnameVerifier { _, _ -> true }
        .build()
}


// Firebase Identity Toolkit REST API — works without Google Play Services
private val firebaseHttpClient = OkHttpClient.Builder()
    .connectTimeout(30, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

private val firebaseRetrofit = Retrofit.Builder()
    .baseUrl("https://identitytoolkit.googleapis.com/v1/")
    .client(firebaseHttpClient)
    .addConverterFactory(GsonConverterFactory.create(gson))
    .build()

val firebaseAuthApi: FirebaseAuthApi = firebaseRetrofit.create(FirebaseAuthApi::class.java)
