import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.pharaohghost.browser"
    compileSdk = 36
    buildToolsVersion = "36.0.0" // preserved local SDK build-tools

    defaultConfig {
        applicationId = "com.pharaohghost.browser"
        minSdk = 26 // Android 8+ (owner decision: old = Android 8 and newer)
        targetSdk = 36
        versionCode = 23
        versionName = "0.1.0-phase16.2-download-fixes"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Phase 16.03 production-signing path (P0). The production
    // keystore and its passwords live OUTSIDE the source tree and are
    // supplied only through environment variables, or through a local
    // properties file outside the project:
    //   ~/.config/pharaoh-ghost/release-signing.properties
    // with keys storeFile/storePassword/keyAlias/keyPassword.
    // Environment variables win over the file:
    //   PHARAOH_GHOST_RELEASE_STORE_FILE
    //   PHARAOH_GHOST_RELEASE_STORE_PASSWORD
    //   PHARAOH_GHOST_RELEASE_KEY_ALIAS
    //   PHARAOH_GHOST_RELEASE_KEY_PASSWORD
    // If none are set, the release build is UNSIGNED by Gradle and
    // must not be described as production-signed; the private trial
    // APK is signed separately with the existing trial key so it
    // installs over 16.02. Creating the production key, choosing its
    // password and keeping an encrypted backup are the owner's final
    // pre-publication steps (see SIGNING.md). A partial configuration
    // fails the build instead of silently falling back.
    val releaseSigningProperties = Properties().apply {
        val localFile = File(
            System.getProperty("user.home"),
            ".config/pharaoh-ghost/release-signing.properties",
        )
        if (localFile.isFile) {
            localFile.inputStream().use { load(it) }
        }
    }
    fun releaseSigningValue(envName: String, propertyName: String): String? =
        System.getenv(envName)?.takeIf { it.isNotBlank() }
            ?: releaseSigningProperties.getProperty(propertyName)
                ?.takeIf { it.isNotBlank() }
    val releaseStoreFile = releaseSigningValue(
        "PHARAOH_GHOST_RELEASE_STORE_FILE", "storeFile",
    )
    val releaseStorePassword = releaseSigningValue(
        "PHARAOH_GHOST_RELEASE_STORE_PASSWORD", "storePassword",
    )
    val releaseKeyAlias = releaseSigningValue(
        "PHARAOH_GHOST_RELEASE_KEY_ALIAS", "keyAlias",
    )
    val releaseKeyPassword = releaseSigningValue(
        "PHARAOH_GHOST_RELEASE_KEY_PASSWORD", "keyPassword",
    )
    val releaseSigningValues = listOf(
        releaseStoreFile, releaseStorePassword,
        releaseKeyAlias, releaseKeyPassword,
    )
    val hasProductionSigning = releaseSigningValues.all { it != null }
    if (!hasProductionSigning && releaseSigningValues.any { it != null }) {
        throw GradleException(
            "Partial production signing configuration: set all of " +
                "PHARAOH_GHOST_RELEASE_STORE_FILE, " +
                "PHARAOH_GHOST_RELEASE_STORE_PASSWORD, " +
                "PHARAOH_GHOST_RELEASE_KEY_ALIAS and " +
                "PHARAOH_GHOST_RELEASE_KEY_PASSWORD (or the matching " +
                "properties file outside the source tree), or none.",
        )
    }
    if (hasProductionSigning &&
        !File(releaseStoreFile!!).isFile
    ) {
        throw GradleException(
            "Production signing keystore file does not exist at the " +
                "configured path outside the source tree.",
        )
    }

    signingConfigs {
        if (hasProductionSigning) {
            create("production") {
                storeFile = File(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasProductionSigning) {
                signingConfig = signingConfigs.getByName("production")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            // Robolectric Compose UI tests on the JVM (no emulator/KVM here).
            isIncludeAndroidResources = true
        }
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

tasks.withType<Test>().configureEach {
    // Robolectric android-all jar is preserved in local-maven; Java
    // proxy auth cannot fetch it at test runtime in this sandbox.
    val androidAll = File(
        System.getProperty("user.home"),
        "workspace/tools/local-maven/org/robolectric/android-all-instrumented/15-robolectric-13954326-i7",
    )
    if (androidAll.isDirectory) {
        systemProperty("robolectric.offline", "true")
        systemProperty("robolectric.dependency.dir", androidAll.absolutePath)
    }
    maxHeapSize = "2g"
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.webkit:webkit:1.13.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.16.1")
    // Roborazzi golden screenshot tests (owner-approved QA package,
    // 2026-12-25): TEST ONLY, never in the APK. No Gradle plugin:
    // this project's test gate runs JUnitCore directly (Gradle's
    // test executor cannot connect in the sandbox), so run-tests.sh
    // passes the same roborazzi.test.record/verify system
    // properties the plugin would pass. Version 1.44.0 matches
    // this stack (Kotlin 2.1.21 / Compose BOM 2025.05.01 /
    // Robolectric 4.16.1); newer Roborazzi is compiled with
    // Kotlin 2.3 metadata this compiler cannot read, so bump it
    // together with the Kotlin upgrade, not alone. Goldens live in
    // src/test/screenshots and verify on every test run; re-record
    // only for an intentional, owner-approved design change
    // (ROBORAZZI_RECORD=1 ./run-tests.sh).
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.44.0") {
        // Espresso is already on the test classpath via Compose UI
        // test (3.5.0, preserved locally); Roborazzi's 3.5.1 pin
        // would only re-download the same library. Compose-node
        // capture does not need the newer Espresso.
        exclude(group = "androidx.test.espresso", module = "espresso-core")
    }
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.44.0") {
        exclude(group = "androidx.test.espresso", module = "espresso-core")
    }
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
