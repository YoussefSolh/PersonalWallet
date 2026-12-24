import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.kotlin.kapt)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing is read from keystore.properties (not committed) or from environment
// variables in CI. Without either, release builds fall back to the debug key so that
// CI can still produce a minified build for R8 checks.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)

android {
    namespace = "com.youssefsolh.personalwallet"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.youssefsolh.personalwallet"
        minSdk = 24
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.1.1"

        testInstrumentationRunner = "com.youssefsolh.personalwallet.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        ndk {
            // Support 16KB page sizes for Android 15+
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
    }

    signingConfigs {
        val storeFilePath = signingValue("storeFile", "RELEASE_STORE_FILE")
        if (storeFilePath != null) {
            create("release") {
                storeFile = rootProject.file(storeFilePath)
                storePassword = signingValue("storePassword", "RELEASE_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "RELEASE_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.jvmArgs("-Xmx2048m")

                // Screenshot tests (app/src/test/screenshots). They compare by default, which
                // never fails a test: new or changed images are written to build/outputs/roborazzi.
                //   -Proborazzi.test.record=true   overwrite the reference images
                //   -Proborazzi.test.verify=true   fail the test when an image differs
                val screenshotMode = listOf("record", "verify", "compare")
                    .firstOrNull { mode -> providers.gradleProperty("roborazzi.test.$mode").orNull == "true" }
                    ?: "compare"
                it.systemProperty("roborazzi.test.$screenshotMode", "true")
                // Draw with the real Android renderer, so shadows look as they do on a device
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    bundle {
        // Play would leave out the languages the phone is not set to, and with them most of
        // the choices in Settings
        language { enableSplit = false }
    }
    sourceSets {
        // Room schema JSON files, used by MigrationTestHelper
        getByName("androidTest").assets.srcDir("$projectDir/schemas")
    }
    lint {
        baseline = file("lint-baseline.xml")
        abortOnError = true
        checkReleaseBuilds = false
        xmlReport = true
        htmlReport = true
        // Warnings that are not in the baseline also show in the build log
        textReport = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/INDEX.LIST"
            excludes += "META-INF/DEPENDENCIES"
        }
        jniLibs {
            // Keep native libraries uncompressed for better compatibility
            useLegacyPackaging = false
        }
    }
}

kapt {
    arguments {
        arg("room.schemaLocation", "$projectDir/schemas")
        arg("room.incremental", "true")
    }
}

// The Android systems that Robolectric needs: the one it runs the tests on, and the newest one it
// knows, with which it reads the app's resources. It would download them by itself during the tests,
// past Gradle's cache and without a second try when the server is busy.
// They are two versions of one library, so each has a configuration of its own.
val robolectricAndroids = listOf(libs.robolectric.android.tests, libs.robolectric.android.resources).map {
    configurations.detachedConfiguration(dependencies.create(it.get())).apply { isTransitive = false }
}

val prepareRobolectric by tasks.registering(Copy::class) {
    from(robolectricAndroids)
    into(layout.buildDirectory.dir("robolectric"))
}

tasks.withType<Test>().configureEach {
    dependsOn(prepareRobolectric)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", prepareRobolectric.get().destinationDir.path)
    // Says in the log why a test has failed, for when the report can't be opened
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    kapt(libs.hilt.compiler)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.room.compiler)

    // SQLCipher for database encryption
    // Using sqlcipher-android 4.6.1+ with native 16KB page size support
    implementation("net.zetetic:sqlcipher-android:4.22.0@aar")
    implementation("androidx.sqlite:sqlite-ktx:2.4.0")

    // Lifecycle & ViewModel
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    // Navigation
    implementation(libs.navigation.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")

    // Google Sign-In
    implementation(libs.playservices.auth)

    // Google Drive
    implementation(libs.google.drive)
    implementation(libs.google.api.client)
    implementation(libs.google.api.client.android)

    // Security & Biometric
    implementation(libs.androidx.biometric)
    // The app theme extends Theme.AppCompat and MainActivity is an AppCompatActivity (for BiometricPrompt and the language setting)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.security)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Automatic backups
    implementation(libs.androidx.work.runtime)

    // Testing
    testImplementation(libs.junit)
    testImplementation("org.mockito:mockito-core:5.25.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.1.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("app.cash.turbine:turbine:1.2.1")
    testImplementation("androidx.arch.core:core-testing:2.2.0")
    testImplementation("com.google.truth:truth:1.4.5")
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation("io.mockk:mockk-android:1.14.13")

    // Screenshot tests: the screens are drawn on the JVM and compared with reference images
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.espresso.core)
    testImplementation(libs.androidx.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.room:room-testing:2.8.5")
    androidTestImplementation("com.google.truth:truth:1.4.5")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation("com.google.dagger:hilt-android-testing:2.61")
    kaptAndroidTest("com.google.dagger:hilt-android-compiler:2.61")

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}