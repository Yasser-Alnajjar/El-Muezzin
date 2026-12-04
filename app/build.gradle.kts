plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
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
        // Analytics register endpoint; the REGISTER_URL env var overrides it (set it empty to disable registration)
        buildConfigField("String", "REGISTER_URL", "\"${System.getenv("REGISTER_URL") ?: "https://el-muezzin-dashboard.vercel.app/api/register"}\"")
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
    buildFeatures { compose = true; buildConfig = true }
    bundle { language { enableSplit = false } }
    // The release notes (note-X-Y-Zv.md in the root release-notes/ dir) are bundled as assets so they work offline
    sourceSets.getByName("main").assets.srcDir("../release-notes")
    androidResources { noCompress += listOf("mp3", "ogg", "m4a") }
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
    testImplementation("junit:junit:4.13.2")
}
