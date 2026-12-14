plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.zustuser.yomerune"
    compileSdk = 34

    // F-Droid: no encrypted dependency block in the APK (it is a blob of the Google build tools); the build for Google Play keeps it
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    defaultConfig {
        // the application id and the namespace (the package of the code) are the same, without LINE in it (docs/PLAY_STORE.md section 7). Versions up to 0.18.4 had other ids:
        // they are other apps, and the data is moved with a backup file (settings > backup). Permanent once the app is on Google Play.
        applicationId = "io.github.zustuser.yomerune"
        minSdk = 31
        // Play needs API 36 (docs/PLAY_STORE.md section 3). compileSdk stays 34: this machine's aapt2 cannot read a newer android.jar. Edge-to-edge:
        // every screen already pads for the system bars (systemBarsPadding).
        targetSdk = 36
        versionCode = 86
        versionName = "0.21.4-kt"
    }

    // The signing key is not in the repository: YOMERUNE_STORE_FILE, YOMERUNE_STORE_PASSWORD, YOMERUNE_KEY_ALIAS and YOMERUNE_KEY_PASSWORD come from
    // ~/.gradle/gradle.properties or the environment. Without them the debug key of the SDK signs (a build that works but is not the upload key).
    fun secret(name: String): String? = (project.findProperty(name) as String?) ?: System.getenv(name)
    val storePath = secret("YOMERUNE_STORE_FILE")
    signingConfigs {
        if (storePath != null) {
            create("personal") {
                storeFile = file(storePath)
                storePassword = secret("YOMERUNE_STORE_PASSWORD")
                keyAlias = secret("YOMERUNE_KEY_ALIAS") ?: "yomerune"
                keyPassword = secret("YOMERUNE_KEY_PASSWORD") ?: secret("YOMERUNE_STORE_PASSWORD")
            }
        }
    }
    val signing = if (storePath != null) signingConfigs.getByName("personal") else signingConfigs.getByName("debug")
    buildTypes {
        debug { signingConfig = signing }
        release {
            // R8 drops the unused part of Compose and the other libraries and compresses the dex files
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
    }

    // the Java app's layout stays as it is (tools/build.sh still builds it); Java and Kotlin files live side by side in src/
    sourceSets["main"].apply {
        manifest.srcFile("../AndroidManifest.xml")
        java.srcDirs("../src")
        res.srcDirs("../res")
        assets.srcDirs("../assets")
    }
    // the screens that have to be tried with real touches (Compose on the JVM through Robolectric), e.g. the wheels of the start time
    sourceSets["test"].java.srcDirs("../tools/uitest")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
    buildFeatures { compose = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // the store screenshots need Robolectric's native graphics (x86_64 only): they run when YOMERUNE_SCREENSHOTS names a folder (GitHub Actions)
        unitTests.all {
            if (System.getenv("YOMERUNE_SCREENSHOTS").isNullOrBlank()) it.exclude("**/ScreenshotTest*") else it.testLogging.showStandardStreams = true
        }
    }
    lint { abortOnError = false }
    packaging {
        // the two kuromoji jars both carry these notes; the dictionary files themselves are kept
        resources.excludes += setOf("META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/CONTRIBUTORS.md", "META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }
}

dependencies {
    implementation("com.atilika.kuromoji:kuromoji-ipadic:0.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    testImplementation("junit:junit:4.13.2")
    testImplementation(files("../lib/sqlite-jdbc-3.46.1.3.jar", "../lib/slf4j-api-1.7.36.jar")) // the UI tests keep the saved words in memory
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
