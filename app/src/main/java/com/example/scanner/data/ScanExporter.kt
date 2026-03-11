package vet.buffalo.scanner.data

import android.content.Context
import android.os.Environment
import android.util.Log
import vet.buffalo.scanner.ScannedTag
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ScanExporter {
    private const val TAG = "ScanExporter"

    /**
     * Exports a session (file) with its scans to JSON on external storage.
     * Returns the path to the exported file, or null if export failed.
     */
    fun exportSessionToJson(
        context: Context,
        session: ScanSession,
        scans: List<ScannedTag>
    ): String? {
        return try {
            val exportDir = getExportDirectory(context)
            if (!exportDir.exists()) {
                exportDir.mkdirs()
            }

            // Safe filename: remove special characters, replace with underscore
            val safeName = session.name
                .replace(Regex("[^a-zA-Z0-9 ._-]"), "_")
                .trim()
                .take(100)

            val fileName = "${safeName}.json"
            val file = File(exportDir, fileName)

            // If file exists, append timestamp to avoid overwriting
            val finalFile = if (file.exists()) {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                File(exportDir, "${safeName}_${timestamp}.json")
            } else {
                file
            }

            // Build JSON
            val jsonObject = JSONObject().apply {
                put("sessionName", session.name)
                put("sessionId", session.id)
                put("createdAt", session.createdAt)
                put("exportedAt", System.currentTimeMillis())
                put("scanCount", scans.size)

                val scansArray = JSONArray()
                for (scan in scans) {
                    scansArray.put(JSONObject().apply {
                        put("id", scan.id)
                        put("tagId", scan.tagId)
                        put("timestamp", scan.timestamp)
                        put("formattedTime", SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(scan.timestamp)))
                        if (scan.latitude != null) put("latitude", scan.latitude) else putOpt("latitude", null)
                        if (scan.longitude != null) put("longitude", scan.longitude) else putOpt("longitude", null)
                    })
                }
                put("scans", scansArray)
            }

            finalFile.writeText(jsonObject.toString(2))
            Log.d(TAG, "Exported session to: ${finalFile.absolutePath}")
            
            // Also create autorun files for Windows autoplay
            createAutorunFiles(exportDir)
            
            finalFile.absolutePath
        } catch (e: Exception) {
            Log.e(TAG, "Export failed", e)
            null
        }
    }

    /**
     * Gets the export directory on external storage.
     * Path: /storage/emulated/0/Documents/BuffaloScanner/ (or similar)
     */
    private fun getExportDirectory(context: Context): File {
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "BuffaloScanner"
        )
    }

    /**
     * Gets the user-friendly path for display (e.g. "Documents/BuffaloScanner").
     */
    fun getExportDirectoryDisplayPath(): String {
        return "Documents/BuffaloScanner"
    }

    /**
     * Creates autorun.inf and extract_files.bat for Windows Autoplay
     * Optimized for USB Storage mode (not MTP)
     */
    private fun createAutorunFiles(exportDir: File) {
        try {
            // Create autorun.inf for Windows Autoplay detection
            // This file tells Windows what to do when the drive is connected
            val autorunContent = """[autorun]
label=Buffalo Scanner
icon=extract_files.bat,0
open=extract_files.bat
action=Extract Scan Files to Downloads
useAutoPlay=1
"""
            val autorunFile = File(exportDir, "autorun.inf")
            autorunFile.writeText(autorunContent)
            Log.d(TAG, "Created autorun.inf for Windows AutoPlay")

            // Create batch file that copies files to Downloads
            // This runs when farmer clicks "Extract" in the AutoPlay dialog
            val batchContent = """@echo off
REM Buffalo Scanner - Extract Files to Downloads
REM Automatically launched when USB Storage device is connected

setlocal enabledelayedexpansion
cls

REM Display header
echo.
echo ============================================
echo   Buffalo Scanner - File Extraction
echo ============================================
echo.

REM Get Downloads folder path from Windows registry
for /F "tokens=3" %%A in ('reg query "HKEY_CURRENT_USER\Software\Microsoft\Windows\CurrentVersion\Explorer\Shell Folders" /v "{374DE290-123F-4565-9164-39C4925E467B}" 2^>nul') do set "DOWNLOADS=%%A"

REM If registry fails, use default
if "!DOWNLOADS!"=="" (
    set "DOWNLOADS=%USERPROFILE%\Downloads"
)

REM Create destination folder
set "DEST_FOLDER=!DOWNLOADS!\BuffaloScanner"
if not exist "!DEST_FOLDER!" (
    mkdir "!DEST_FOLDER!"
    echo Created folder: !DEST_FOLDER!
)

echo.
echo Extracting scan files...
echo.

REM Copy all JSON files to Downloads
set "COPY_COUNT=0"
set "CURRENT_DIR=%~dp0"

for %%F in ("%CURRENT_DIR%*.json") do (
    copy "%%F" "!DEST_FOLDER!\%%~nF" >nul 2>&1
    if !ERRORLEVEL! EQU 0 (
        set /A COPY_COUNT+=1
        echo ✓ %%~nF
    )
)

echo.

REM Show result to user
if !COPY_COUNT! GTR 0 (
    echo ============================================
    echo SUCCESS! Extracted !COPY_COUNT! file^(s^)
    echo ============================================
    echo.
    echo Location:
    echo !DEST_FOLDER!
    echo.
    echo You can now safely disconnect your phone.
    echo.
) else (
    echo ============================================
    echo WARNING: No scan files found
    echo ============================================
    echo.
    echo Make sure you exported files from the app first.
    echo.
)

pause
exit /b 0
"""
            val batchFile = File(exportDir, "extract_files.bat")
            batchFile.writeText(batchContent)
            Log.d(TAG, "Created extract_files.bat for extraction")
            
            // Create a README file with instructions
            val readmeContent = """Buffalo Scanner - Scan File Extraction

IMPORTANT: Use USB Storage Mode
For AutoPlay to work, your phone MUST be in USB Storage mode:
- Go to Settings → Storage → USB Mode → Select "USB Storage"

How to Extract Files:
1. Plug your phone into your Windows laptop
2. Windows will ask: "What do you want to do?"
3. Select: "Extract Scan Files to Downloads"
4. Click OK
5. Files will automatically copy to your Downloads folder
6. You can now safely disconnect your phone

Files Location:
All extracted scan files are saved to: Downloads\BuffaloScanner

For more information, contact Buffalo Scanner support.
"""
            val readmeFile = File(exportDir, "README.txt")
            readmeFile.writeText(readmeContent)
            Log.d(TAG, "Created README.txt with instructions")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create autorun files", e)
        }
    }
}
