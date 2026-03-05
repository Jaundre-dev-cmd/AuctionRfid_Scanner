# Firebase “Continue with Google” – No Domain Needed (Android)

For an **Android app**, Firebase does **not** require a domain. Domains are only for **web** apps. You approve your app using the **Android package name** and **SHA-1 fingerprint**.

---

## Step 1: Create or open your Firebase project

1. Go to [Firebase Console](https://console.firebase.google.com/).
2. Create a new project or select an existing one.

---

## Step 2: Add your Android app (no domain)

1. In the project overview, click **“Add app”** → **Android**.
2. **Android package name:** `vet.buffalo.scanner` (must match your app’s `applicationId`).
3. (Optional) App nickname, e.g. “Scanner”.
4. (Optional) Debug signing certificate SHA-1 – you can add it in Step 4.
5. Click **Register app**.

---

## Step 3: Download `google-services.json`

1. Download **google-services.json** from the Firebase setup wizard.
2. Put it in your app module:  
   `app/google-services.json`  
   (same folder as `app/build.gradle.kts`).

---

## Step 4: Add your SHA-1 (this is how Firebase “approves” your Android app)

Firebase uses the **SHA-1** (and optionally SHA-256) of your signing key to trust your app. No domain is involved.

1. **Get your SHA-1 and SHA-256:**
   - In project root, run:
     - **Windows (PowerShell/CMD):**  
       `gradlew signingReport`
     - **Mac/Linux:**  
       `./gradlew signingReport`
   - In the report, find **Variant: debug** and copy:
     - **SHA-1**
     - **SHA-256** (optional but recommended)

2. **Add them in Firebase:**
   - Firebase Console → **Project settings** (gear) → **Your apps**.
   - Select your Android app (`vet.buffalo.scanner`).
   - Click **“Add fingerprint”**.
   - Paste **SHA-1**, save.
   - Add **SHA-256** the same way if you have it.

3. For **release** builds later, run `signingReport` with your release keystore and add that SHA-1/SHA-256 too.

---

## Step 5: Enable Google Sign-In in Firebase

1. In Firebase Console go to **Build** → **Authentication**.
2. Open the **Sign-in method** tab.
3. Click **Google** → **Enable** → choose support email → **Save**.

No domain configuration is needed for the Android app.

---

## Step 6: Web client ID (needed for “Continue with Google” on Android)

The Android app needs the **Web client ID** (OAuth 2.0 client for the Web) to run Google Sign-In. You do **not** need a real website or domain.

1. In Firebase Console go to **Project settings** (gear) → **Your apps**.
2. If you don’t see a **Web** app, click **Add app** → **Web** (</>).  
   - You can use a placeholder like `https://localhost` or any URL; no real domain is required.
3. After adding the Web app, copy the **Web client ID** (looks like `123456789-xxxx.apps.googleusercontent.com`).
4. In your project, open **`app/build.gradle.kts`** and set it in `defaultConfig`:
   ```kotlin
   buildConfigField("String", "FIREBASE_WEB_CLIENT_ID", "\"YOUR_WEB_CLIENT_ID.apps.googleusercontent.com\"")
   ```
   Replace `YOUR_WEB_CLIENT_ID.apps.googleusercontent.com` with the value you copied.
5. Sync Gradle and rebuild. The app will use this for “Continue with Google” and then send the Firebase ID token to `https://api.buffalo.vet/api/firebase-oauth`.

---

## Step 7: (Optional) If you ever add a real web app

Only if you add a **web** app that runs in a browser:

- Under **Authentication** → **Settings** → **Authorized domains**, add your real domain when you have one.
- For local testing you can use `localhost` (usually already allowed).

---

## Summary

| What              | For Android app      |
|-------------------|----------------------|
| Domain required?  | **No**               |
| How to “approve”  | Add **package name** + **SHA-1** (and SHA-256) in Firebase Console |
| Where             | Project settings → Your apps → Android app → Add fingerprint |

Once the Android app is added, `google-services.json` is in place, and Google sign-in is enabled, “Continue with Google” in the app will work without any domain.
