package vet.buffalo.scanner.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import vet.buffalo.scanner.BuildConfig
import vet.buffalo.scanner.DeviceFingerprint
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.api.downloadHttpClient
import java.io.File

private const val TAG = "OtaUpdateManager"
private const val FILE_HOST = "https://www.buffalo.vet/storage/scanner_versions/"
private const val PREFS_NAME = "ota_update_prefs"
private const val KEY_PENDING_VERSION = "pending_version"
private const val KEY_PENDING_URL = "pending_url"
private const val KEY_APK_DOWNLOADED = "apk_downloaded"

sealed class UpdateResult {
    object UpToDate : UpdateResult()
    data class UpdateAvailable(val versionName: String, val downloadUrl: String) : UpdateResult()
    data class Error(val message: String) : UpdateResult()
}

object OtaUpdateManager {

    /**
     * Calls GET /scanner-devices/{fingerprint}.
     * The server returns the version assigned to this device.
     * If it differs from the running build, returns [UpdateResult.UpdateAvailable].
     */
    suspend fun checkForUpdate(context: Context): UpdateResult = withContext(Dispatchers.IO) {
        try {
            val (fingerprint, _) = DeviceFingerprint.get(context)
            val response = authApi.getDevice(fingerprint)

            if (!response.isSuccessful) {
                val code = response.code()
                Log.w(TAG, "GET scanner-devices returned HTTP $code")
                return@withContext UpdateResult.Error("Server returned HTTP $code")
            }

            val body = response.body()
            val versionInfo = body?.data?.version
                ?: return@withContext UpdateResult.Error("Empty version info in response")

            val serverVersion = versionInfo.scannerVersion?.trimStart('v', 'V')
                ?: return@withContext UpdateResult.Error("No scanner_version in response")

            val currentVersion = BuildConfig.VERSION_NAME

            Log.d(TAG, "Server version: $serverVersion | App version: $currentVersion")

            if (serverVersion == currentVersion || !isNewerVersion(serverVersion, currentVersion)) {
                clearPendingUpdate(context)
                return@withContext UpdateResult.UpToDate
            }

            val downloadUrl = "${FILE_HOST}scanner_version_${serverVersion}.apk"

            Log.d(TAG, "Update available → $serverVersion | URL: $downloadUrl")
            savePendingUpdate(context, serverVersion, downloadUrl)
            UpdateResult.UpdateAvailable(serverVersion, downloadUrl)

        } catch (e: Exception) {
            Log.e(TAG, "checkForUpdate error: ${e.message}", e)
            UpdateResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Downloads the APK from [downloadUrl] and triggers the system installer.
     * Shows a progress callback so the UI can display download %.
     * Returns true if the installer was successfully launched.
     */
    suspend fun downloadAndInstall(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Starting download: $downloadUrl")
            val request = Request.Builder().url(downloadUrl).build()
            val response = downloadHttpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                Log.e(TAG, "Download failed: HTTP ${response.code} — $downloadUrl")
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Update download failed (HTTP ${response.code})", android.widget.Toast.LENGTH_LONG).show()
                }
                return@withContext false
            }

            val body = response.body ?: run {
                Log.e(TAG, "Download body is null")
                return@withContext false
            }

            val contentLength = body.contentLength()
            Log.d(TAG, "Download started — content length: $contentLength bytes")

            val apkFile = getApkFile(context)

            body.byteStream().use { input ->
                apkFile.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var downloaded = 0L
                    var lastReportedPct = -1
                    var bytes: Int
                    while (input.read(buffer).also { bytes = it } != -1) {
                        output.write(buffer, 0, bytes)
                        downloaded += bytes
                        val pct = if (contentLength > 0) {
                            (downloaded * 100 / contentLength).toInt()
                        } else {
                            // Content-Length unknown — emit -1 so the UI can show
                            // an indeterminate indicator instead of a stale 0%.
                            -1
                        }
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            withContext(Dispatchers.Main) { onProgress(pct) }
                        }
                    }
                }
            }

            Log.d(TAG, "Download complete — file size: ${apkFile.length()} bytes → launching installer")
            setApkDownloaded(context, true)
            val installerLaunched = withContext(Dispatchers.Main) {
                onProgress(100)
                installApk(context, apkFile)
            }
            installerLaunched

        } catch (e: Exception) {
            Log.e(TAG, "downloadAndInstall error: ${e.message}", e)
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "Update failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
            false
        }
    }

    /**
     * Called from onResume. If a downloaded APK is still pending (user dismissed
     * the installer or came back without installing), re-launch the installer.
     * If an update was known but the APK wasn't downloaded yet, return the
     * pending update info so the caller can restart the download.
     */
    fun retryPendingInstall(context: Context): UpdateResult? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val version = prefs.getString(KEY_PENDING_VERSION, null) ?: return null
        val url = prefs.getString(KEY_PENDING_URL, null) ?: return null

        if (!isNewerVersion(version, BuildConfig.VERSION_NAME)) {
            Log.d(TAG, "retryPendingInstall: version $version is no longer newer — clearing")
            clearPendingUpdate(context)
            return null
        }

        val apkFile = getApkFile(context)
        val downloaded = prefs.getBoolean(KEY_APK_DOWNLOADED, false)

        if (downloaded && apkFile.exists() && apkFile.length() > 0) {
            Log.d(TAG, "retryPendingInstall: APK already downloaded — re-launching installer")
            installApk(context, apkFile)
            return null
        }

        Log.d(TAG, "retryPendingInstall: APK not yet downloaded — returning UpdateAvailable")
        return UpdateResult.UpdateAvailable(version, url)
    }

    /**
     * Clear the persisted pending-update state. Call after the user has
     * successfully installed the update (detected by version change) or
     * when the server reports the app is up-to-date.
     */
    fun clearPendingUpdate(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_PENDING_VERSION)
            .remove(KEY_PENDING_URL)
            .remove(KEY_APK_DOWNLOADED)
            .apply()
        val apkFile = getApkFile(context)
        if (apkFile.exists()) apkFile.delete()
        Log.d(TAG, "clearPendingUpdate: cleared prefs and deleted APK")
    }

    /**
     * Returns true if [server] is strictly newer than [current].
     * Compares dot-separated numeric segments (e.g. "1.1.25" > "1.1.24").
     */
    private fun isNewerVersion(server: String, current: String): Boolean {
        val s = server.split(".").mapNotNull { it.toIntOrNull() }
        val c = current.split(".").mapNotNull { it.toIntOrNull() }
        val len = maxOf(s.size, c.size)
        for (i in 0 until len) {
            val sv = s.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (sv > cv) return true
            if (sv < cv) return false
        }
        return false
    }

    private fun getApkFile(context: Context): File {
        val downloadDir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(downloadDir, "update.apk")
    }

    private fun savePendingUpdate(context: Context, version: String, url: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PENDING_VERSION, version)
            .putString(KEY_PENDING_URL, url)
            .putBoolean(KEY_APK_DOWNLOADED, false)
            .apply()
    }

    private fun setApkDownloaded(context: Context, downloaded: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_APK_DOWNLOADED, downloaded)
            .apply()
    }

    /**
     * Returns true if the system installer intent was successfully launched,
     * false if the permission was missing (user sent to settings) or an error occurred.
     */
    private fun installApk(context: Context, apkFile: File): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    Log.w(TAG, "REQUEST_INSTALL_PACKAGES not granted — opening settings")
                    android.widget.Toast.makeText(
                        context,
                        "Please enable 'Install unknown apps' for Buffalo Scanner in Settings, then the update will retry automatically.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(settingsIntent)
                    return false
                }
            }

            val intent = Intent(Intent.ACTION_VIEW)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    apkFile
                )
                intent.setDataAndType(uri, "application/vnd.android.package-archive")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                apkFile.setReadable(true, false)
                intent.setDataAndType(
                    Uri.fromFile(apkFile),
                    "application/vnd.android.package-archive"
                )
            }

            Log.d(TAG, "Launching installer for ${apkFile.absolutePath} (${apkFile.length()} bytes)")
            context.startActivity(intent)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "installApk failed: ${e.message}", e)
            android.widget.Toast.makeText(
                context,
                "Could not open installer: ${e.message}",
                android.widget.Toast.LENGTH_LONG
            ).show()
            return false
        }
    }
}
