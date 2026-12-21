import java.time.Duration
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "app.seatcue"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.seatcue"
        minSdk = 30
        targetSdk = 37
        versionCode = 3
        versionName = "0.3.0"
        manifestPlaceholders["appLabel"] = "SeatCue"
    }

    // Signing config comes from android/keystore.properties (git-ignored); without it the release build is unsigned.
    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release app (app.seatcue); the namespace stays app.seatcue.
            applicationIdSuffix = ".debug"
            manifestPlaceholders["appLabel"] = "SeatCue dev"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        // Release-like (R8, not debuggable) build for smoothness measurements; signed with the debug key, installs next to the others.
        create("bench") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".bench"
            manifestPlaceholders["appLabel"] = "SeatCue bench"
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(17)
}

// The baseline-profile tooling builds its own release-like variants (nonMinified*, benchmark*) and installs them on the owner's phone.
// They must never share the release applicationId (app.seatcue): a signature mismatch would uninstall the real app and its alerts.
androidComponents.finalizeDsl { ext ->
    ext.buildTypes.forEach { if (it.name.startsWith("nonMinified") || it.name.startsWith("benchmark")) it.applicationIdSuffix = ".baseline" }
}
androidComponents.onVariants { variant ->
    if (variant.buildType.orEmpty().let { it.startsWith("nonMinified") || it.startsWith("benchmark") }) {
        val id = variant.applicationId.get()
        check(id.endsWith(".baseline")) { "Profile variant ${variant.name} would install as $id; it must end in .baseline so it can never replace app.seatcue" }
    }
}

baselineProfile {
    // Generated on the connected phone against app.seatcue.baseline; lands in src/main/generated/baselineProfiles.
    saveInSrc = true
    mergeIntoMain = true   // src/main, not src/release, so bench ships it too
}

// ~470 tests with Robolectric exhaust the default test JVM heap.
tasks.withType<Test>().configureEach {
    maxHeapSize = "1g"
    timeout.set(Duration.ofMinutes(5))   // a hung test fails the run instead of waiting forever
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.materialkolor)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.profileinstaller)
    "baselineProfile"(project(":baselineprofile"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
