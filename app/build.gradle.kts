import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val firebaseWebClientId = providers.gradleProperty("FIREBASE_WEB_CLIENT_ID").orElse("").get()
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

// Only apply Google Services when google-services.json is present (download from Firebase after adding Android app)
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "vet.buffalo.scanner"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "vet.buffalo.scanner"
        minSdk = 22
        targetSdk = 36
        versionCode = 137
        versionName = "1.1.32"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Force 32-bit mode so libserial_port.so (armeabi-v7a only) is found on 64-bit devices.
        // Android runs the app in 32-bit compatibility mode when the APK contains no arm64 libs.
        ndk {
            abiFilters += "armeabi-v7a"
        }

        // Optional override via gradle.properties: FIREBASE_WEB_CLIENT_ID=123...apps.googleusercontent.com
        buildConfigField("String", "FIREBASE_WEB_CLIENT_ID", "\"$firebaseWebClientId\"")
    }

    signingConfigs {
        create("release") {
            val storeFilePath = localProperties.getProperty("RELEASE_STORE_FILE")
            val storePasswordValue = localProperties.getProperty("RELEASE_STORE_PASSWORD")
            val keyAliasValue = localProperties.getProperty("RELEASE_KEY_ALIAS")
            val keyPasswordValue = localProperties.getProperty("RELEASE_KEY_PASSWORD")
            if (!storeFilePath.isNullOrBlank() &&
                !storePasswordValue.isNullOrBlank() &&
                !keyAliasValue.isNullOrBlank() &&
                !keyPasswordValue.isNullOrBlank()
            ) {
                storeFile = rootProject.file(storeFilePath)
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Strip all arm64/x86_64 native libs from the APK so Android installs the app
    // in 32-bit mode and finds libserial_port.so in lib/armeabi-v7a.
    packaging {
        jniLibs {
            excludes += setOf("**/arm64-v8a/**", "**/x86_64/**", "**/x86/**")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended:1.6.0")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    // QR code generation (ZXing core — pure Java, no camera/barcode scanner UI)
    implementation("com.google.zxing:core:3.5.3")
    // Firebase Auth + Google Sign-In (no domain required for Android)
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}