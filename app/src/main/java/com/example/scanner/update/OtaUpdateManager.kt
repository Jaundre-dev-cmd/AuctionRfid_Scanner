package vet.buffalo.scanner.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.api.downloadHttpClient
import java.io.File
import java.io.FileOutputStream

private const val TAG = "OtaUpdateManager"
private const val APK_BASE_URL = "https://www.buffalo.vet/storage/scanner_versions/"
private const val APK_SITE_BASE_URL = "https://www.buffalo.vet/"
private const val NOTIF_CHANNEL_ID = "ota_update"
private const val NOTIF_ID = 1001

data class UpdateInfo(
    val latestVersion: String,
    val fileName: String,
    val downloadUrl: String,
    val isUpdateAvailable: Boolean
)

object OtaUpdateManager {

    suspend fun checkForUpdate(currentVersionName: String): UpdateInfo? {
        return withContext(Dispatchers.IO) {
            try {
                val response = authApi.getLastScannerVersion()
                if (response.isSuccessful) {
                    val body = response.body()
                    val latestVersion = body?.scannerVersion ?: return@withContext null
                    val rawFileName = body.file?.fileName?.trim().orEmpty()
                    val fileName = when {
                        rawFileName.isNotBlank() -> rawFileName.substringAfterLast("/")
                        else -> "scanner_version_${latestVersion}.apk"
                    }
                    val downloadUrl = resolveDownloadUrl(rawFileName.ifBlank { fileName })
                    val isUpdateAvailable = isServerVersionNewer(latestVersion, currentVersionName)
                    Log.d(TAG, "Server version: $latestVersion, Current: $currentVersionName, Update needed: $isUpdateAvailable")
                    UpdateInfo(
                        latestVersion = latestVersion,
                        fileName = fileName,
                        downloadUrl = downloadUrl,
                        isUpdateAvailable = isUpdateAvailable
                    )
                } else {
                    Log.w(TAG, "Version check failed: HTTP ${response.code()}")
                    null
                }
            } catch (e: Exception) {
                Log.e(TAG, "Version check error", e)
                null
            }
        }
    }

    fun downloadAndInstall(context: Context, updateInfo: UpdateInfo) {
        MainScope().launch {
            withContext(Dispatchers.IO) {
                try {
                    val fileName = updateInfo.fileName

                    // Android < 7 needs the APK in a publicly readable location
                    // because the package installer cannot read from app private storage via file://
                    val updateDir = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                        val extDir = context.getExternalFilesDir(null)
                            ?: File(context.filesDir, "updates")
                        extDir.also { it.mkdirs() }
                    } else {
                        File(context.filesDir, "updates").also { it.mkdirs() }
                    }

                    val apkFile = File(updateDir, fileName)

                    if (apkFile.exists()) {
                        apkFile.delete()
                        Log.d(TAG, "Deleted old APK: ${apkFile.absolutePath}")
                    }

                    Log.d(TAG, "Starting OkHttp download from: ${updateInfo.downloadUrl}")
                    showDownloadingNotification(context, updateInfo.latestVersion)

                    val request = Request.Builder()
                        .url(updateInfo.downloadUrl)
                        .build()

                    val response = downloadHttpClient.newCall(request).execute()
                    Log.d(TAG, "Download HTTP response: ${response.code}")

                    if (!response.isSuccessful) {
                        Log.e(TAG, "Download failed: HTTP ${response.code}")
                        showErrorNotification(context, "Server returned ${response.code}")
                        return@withContext
                    }

                    val responseBody = response.body
                    if (responseBody == null) {
                        Log.e(TAG, "Download response body is null")
                        showErrorNotification(context, "Empty response from server")
                        return@withContext
                    }

                    FileOutputStream(apkFile).use { out ->
                        responseBody.byteStream().copyTo(out)
                    }

                    val sizeKb = apkFile.length() / 1024
                    Log.d(TAG, "Download complete: ${apkFile.absolutePath} (${sizeKb}KB)")

                    if (apkFile.length() < 1024) {
                        Log.e(TAG, "Downloaded file is too small (${apkFile.length()} bytes), likely an error page")
                        showErrorNotification(context, "Downloaded file is invalid")
                        apkFile.delete()
                        return@withContext
                    }

                    dismissNotification(context)

                    withContext(Dispatchers.Main) {
                        installApk(context, apkFile)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Download/install failed", e)
                    showErrorNotification(context, e.message ?: "Unknown error")
                }
            }
        }
    }

    /**
     * Returns true ONLY if the server version is strictly newer than the installed version.
     * Compares each numeric segment so 1.0.35 (device) > 1.0.34 (server) → false (no update needed).
     */
    private fun isServerVersionNewer(serverVersion: String, currentVersion: String): Boolean {
        val server = serverVersion.trim().split(".").map { it.toIntOrNull() ?: 0 }
        val current = currentVersion.trim().split(".").map { it.toIntOrNull() ?: 0 }
        val len = maxOf(server.size, current.size)
        for (i in 0 until len) {
            val s = server.getOrElse(i) { 0 }
            val c = current.getOrElse(i) { 0 }
            if (s > c) return true
            if (s < c) return false
        }
        return false // equal — no update needed
    }

    private fun resolveDownloadUrl(fileNameOrUrl: String): String {
        val value = fileNameOrUrl.trim()
        return when {
            value.startsWith("http://", ignoreCase = true) ||
                value.startsWith("https://", ignoreCase = true) -> value
            value.startsWith("storage/", ignoreCase = true) -> "$APK_SITE_BASE_URL${value.trimStart('/')}"
            value.startsWith("/storage/", ignoreCase = true) -> "$APK_SITE_BASE_URL${value.trimStart('/')}"
            else -> "$APK_BASE_URL${value.substringAfterLast("/")}"
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        try {
            // On Android 8+, the app must be granted "Install unknown apps" permission
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    Log.w(TAG, "Install unknown apps permission not granted — opening settings")
                    showErrorNotification(context, "Enable 'Install unknown apps' for Scanner in Settings, then try again")
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    return
                }
            }

            Log.d(TAG, "Launching installer for: ${apkFile.absolutePath} (${apkFile.length()} bytes)")

            val intent = Intent(Intent.ACTION_VIEW)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                // Android 7+ requires FileProvider content:// URI
                val apkUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.provider",
                    apkFile
                )
                intent.setDataAndType(apkUri, "application/vnd.android.package-archive")
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                Log.d(TAG, "Using content:// URI for Android 7+: $apkUri")
            } else {
                // Android 5/6 only supports file:// URI for package installer
                intent.setDataAndType(Uri.fromFile(apkFile), "application/vnd.android.package-archive")
                Log.d(TAG, "Using file:// URI for Android 5/6: ${apkFile.absolutePath}")
            }

            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Log.d(TAG, "Install intent launched successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Install intent failed: ${e.message}", e)
            showErrorNotification(context, "Install failed: ${e.message}")
        }
    }

    private fun showDownloadingNotification(context: Context, version: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(NOTIF_CHANNEL_ID, "Scanner Updates", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notif = NotificationCompat.Builder(context, NOTIF_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Buffalo Scanner Update")
            .setContentText("Downloading v$version...")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    private fun showErrorNotification(context: Context, reason: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(NOTIF_CHANNEL_ID, "Scanner Updates", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notif = NotificationCompat.Builder(context, NOTIF_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Scanner Update Failed")
            .setContentText(reason)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notif)
    }

    private fun dismissNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_ID)
    }
}
