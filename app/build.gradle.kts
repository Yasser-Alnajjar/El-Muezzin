plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.muezzin.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.yasseralnajjar.muezzin"
        minSdk = 26
        targetSdk = 36
        // Set by the GitHub workflow from the release tag (vX.Y.Z); local builds use these defaults
        versionCode = (System.getenv("VERSION_CODE") ?: "28").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.0.28"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Signing uses a fixed key from GitHub Secrets (environment variables); without them the build is signed with the debug key.
    val ksPath = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        if (ksPath != null) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    // Two distributions of the same app: "github" (APK on GitHub Releases, updates itself from GitHub) and
    // "play" (AAB for Google Play, updates only through Google Play). Everything else is shared in src/main.
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store"; isDefault = true }
        create("play") { dimension = "store" }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (ksPath != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    bundle { language { enableSplit = false } }
    // The release notes (note-X-Y-Zv.md in the root release-notes/ dir) are bundled as assets so they work offline
    sourceSets.getByName("main").assets.srcDir("../release-notes")
    // Exported Room schemas: every released database version is kept so MigrationTestHelper can test upgrades from it
    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    androidResources { noCompress += listOf("mp3", "ogg", "m4a") }
}

ksp {
    // One JSON file per database version, committed with the code; a schema change without a Migration fails the migration tests
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("com.batoulapps.adhan:adhan:1.2.1")
    // Quran audio downloads: background work with network constraint, retry/backoff and restart after process death
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // Offline Tafsir: Room storage (explicit migrations only) and a streaming JSON reader for the large Quranpedia dumps
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("com.google.code.gson:gson:2.11.0")
    // Quran recitation in the background: a MediaSessionService gives the media notification, lock-screen and headset
    // controls; it wraps the app's own player (no second audio engine)
    implementation("androidx.media3:media3-session:1.8.0")
    // Google Play In-App Updates: Play build only
    "playImplementation"("com.google.android.play:app-update:2.1.0")
    testImplementation("junit:junit:4.13.2")
    // Android's org.json is a stub in local unit tests; the real one lets the API-response parsing be tested
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.room:room-testing:2.6.1")
}
