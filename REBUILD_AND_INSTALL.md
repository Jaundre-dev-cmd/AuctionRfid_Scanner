# Remove old app and install new build (no Scan button)

The screen with **"Ear Tag Scanner"** and the blue **"Scan"** button is from an **old APK**. The current code has **no on-screen Scan button** and shows **"ANIMAL ID"** instead.

Do this so the device runs the new version:

1. **Uninstall the old app from the device**
   - Settings → Apps → Scanner (or Ear Tag Scanner) → Uninstall  
   - Or: `adb uninstall com.example.scanner`

2. **Clean and build**
   - Android Studio: **Build → Clean Project**, then **Build → Rebuild Project**  
   - Or in terminal (project folder):  
     `.\gradlew clean assembleDebug`

3. **Install the new APK**
   - Run the app from Android Studio (green play button), or  
   - `adb install app\build\outputs\apk\debug\app-debug.apk`

4. **Check**
   - Open the app. You should see **"ANIMAL ID"** at the top and **no Scan button** (only the list and status). Use the **physical scan button** on the device to scan.

Version 1.1 (versionCode 2) = no Scan button, physical button only.
