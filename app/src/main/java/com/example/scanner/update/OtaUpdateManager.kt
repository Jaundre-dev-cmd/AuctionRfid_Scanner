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

            // Compare versions — only update if server version is strictly newer
            if (serverVersion == currentVersion || !isNewerVersion(serverVersion, currentVersion)) {
                return@withContext UpdateResult.UpToDate
            }

            // Build download URL: scanner_version_{version}.apk
            val downloadUrl = "${FILE_HOST}scanner_version_${serverVersion}.apk"

            Log.d(TAG, "Update available → $serverVersion | URL: $downloadUrl")
            UpdateResult.UpdateAvailable(serverVersion, downloadUrl)

        } catch (e: Exception) {
            Log.e(TAG, "checkForUpdate error: ${e.message}", e)
            UpdateResult.Error(e.message ?: "Unknown error")
        }
    }

    /**
     * Downloads the APK from [downloadUrl] and triggers the system installer.
     * Shows a progress callback so the UI can display download %.
     */
    suspend fun downloadAndInstall(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        try {
            Log.d(TAG, "Starting download: $downloadUrl")
            val request = Request.Builder().url(downloadUrl).build()
            val response = downloadHttpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                Log.e(TAG, "Download failed: HTTP ${response.code} — $downloadUrl")
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(context, "Update download failed (HTTP ${response.code})", android.widget.Toast.LENGTH_LONG).show()
                }
                return@withContext
            }

            val body = response.body ?: run {
                Log.e(TAG, "Download body is null")
                return@withContext
            }

            val contentLength = body.contentLength()
            Log.d(TAG, "Download started — content length: $contentLength bytes")

            val downloadDir = context.getExternalFilesDir(null)
                ?: context.filesDir
            val apkFile = File(downloadDir, "update.apk")

            body.byteStream().use { input ->
                apkFile.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var downloaded = 0L
                    var bytes: Int
                    while (input.read(buffer).also { bytes = it } != -1) {
                        output.write(buffer, 0, bytes)
                        downloaded += bytes
                        if (contentLength > 0) {
                            val pct = (downloaded * 100 / contentLength).toInt()
                            withContext(Dispatchers.Main) { onProgress(pct) }
                        }
                    }
                }
            }

            Log.d(TAG, "Download complete — file size: ${apkFile.length()} bytes → launching installer")
            withContext(Dispatchers.Main) {
                onProgress(100)
                installApk(context, apkFile)
            }

        } catch (e: Exception) {
            Log.e(TAG, "downloadAndInstall error: ${e.message}", e)
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(context, "Update failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
            }
        }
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

    private fun installApk(context: Context, apkFile: File) {
        try {
            // Android 8.0+ (API 26) requires the user to have granted "Install unknown apps"
            // for this app at runtime. If not granted, redirect them to the settings screen.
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
                    return
                }
            }

            val intent = Intent(Intent.ACTION_VIEW)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                // Android 7+ requires content:// URI via FileProvider
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    apkFile
                )
                intent.setDataAndType(uri, "application/vnd.android.package-archive")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                // Android 5-6: package installer expects file:// URI and the file
                // must be world-readable
                apkFile.setReadable(true, false)
                intent.setDataAndType(
                    Uri.fromFile(apkFile),
                    "application/vnd.android.package-archive"
                )
            }

            Log.d(TAG, "Launching installer for ${apkFile.absolutePath} (${apkFile.length()} bytes)")
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "installApk failed: ${e.message}", e)
            android.widget.Toast.makeText(
                context,
                "Could not open installer: ${e.message}",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
}
