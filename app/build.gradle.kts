import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.baselineprofile)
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

// The open-source software in the app, for the list under Settings > About
apply(from = "licenses.gradle.kts")
androidComponents {
    onVariants { variant ->
        val task = tasks.named("listOpenSource" + if (variant.debuggable) "Debug" else "Release")
        variant.sources.res?.addGeneratedSourceDirectory(task) { it.property("output") as DirectoryProperty }
    }
}

// The module baselineprofile measures two copies of the release build that its plugin makes, one of them
// without the shrinker. They can fill themselves with the data of ten years. Neither is ever released
androidComponents {
    onVariants { variant ->
        if (variant.buildType != "benchmarkRelease" && variant.buildType != "nonMinifiedRelease") return@onVariants
        variant.sources.kotlin?.addStaticSourceDirectory("src/measured/java")
        variant.sources.kotlin?.addStaticSourceDirectory("src/testShared/java")
        variant.sources.manifests.addStaticManifestFile("src/measured/AndroidManifest.xml")
    }
}

baselineProfile {
    // What the app needs at its start lies together in the first dex file, see startup-prof.txt
    dexLayoutOptimization = true
}

// What the app is called and where users reach its maker, from gradle.properties. The addresses are empty until they are known
fun appValue(name: String): String = providers.gradleProperty("app.$name").getOrElse("").trim()
val readsReceipts = appValue("readsReceipts").toBoolean()
val readsPrintedReceipts = readsReceipts && appValue("readsPrintedReceipts").toBoolean()
fun quoted(name: String): String = "\"" + appValue(name) + "\""

android {
    // Where the code lies, which nobody sees. It stays when the app gets another application id
    namespace = "com.youssefsolh.personalwallet"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = appValue("applicationId")
        minSdk = 24
        // The rules of Android 17 come with tests of their own
        //noinspection OldTargetApi
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.8.0"

        testInstrumentationRunner = "com.youssefsolh.personalwallet.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "PLAIN_NAME", quoted("plainName"))
        buildConfigField("String", "SUPPORT_EMAIL", quoted("supportEmail"))
        buildConfigField("String", "WEBSITE", quoted("website"))
        buildConfigField("String", "SOURCE_URL", quoted("sourceUrl"))
        buildConfigField("boolean", "READS_RECEIPTS", readsReceipts.toString())
        manifestPlaceholders["readsReceipts"] = readsReceipts.toString()
        buildConfigField("boolean", "READS_PRINTED_RECEIPTS", readsPrintedReceipts.toString())

        ndk {
            // The processors of phones and of emulators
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

                // LongUseTest: through how many lives it goes, each with how many steps, and which is the first
                //   -PlongUse=300x150 -PlongUse.first=1
                for (name in listOf("longUse", "longUse.first")) {
                    providers.gradleProperty(name).orNull?.let { value -> it.systemProperty(name, value) }
                }
            }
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
    androidResources {
        // The languages of the app, as in locales_config.xml. The libraries speak about eighty more, which nobody sees
        localeFilters += listOf("en", "ar", "zh", "fr", "hi", "in", "bn", "pt", "ru", "es")
    }
    bundle {
        // Play would leave out the languages the phone is not set to, and with them most of
        // the choices in Settings
        language { enableSplit = false }
    }
    sourceSets {
        if (readsPrintedReceipts) getByName("main").assets.directories.add("src/receipts/assets")
        // Room schema JSON files, used by MigrationTestHelper
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        // Locked backups that have to open on every version of Android
        getByName("androidTest").assets.directories.add("$projectDir/src/test/resources/locked")
        // The data of ten years, for all kinds of tests
        getByName("test").kotlin.directories.add("src/testShared/java")
        getByName("androidTest").kotlin.directories.add("src/testShared/java")
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = false
        // Warnings show in the build log, too. lint.xml says which are meant that way, and why
        printTextReport = true
    }
    packaging {
        resources {
            // Licence files of libraries lie where nobody finds them. The app shows their texts
            // itself, see licenses.gradle.kts, which reads them before they are left out here
            excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/androidx/**/LICENSE.txt")
            // Only tools for developers read these, and the reflection library, which the app does without
            excludes += listOf("/META-INF/*.version", "/kotlin/**/*.kotlin_builtins", "/DebugProbesKt.bin")
        }
        jniLibs {
            // Keep native libraries uncompressed for better compatibility
            useLegacyPackaging = false
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// The Android systems that Robolectric needs: the one it runs the tests on, and the newest one it
// knows, with which it reads the app's resources. It would download them by itself during the tests,
// past Gradle's cache and without a second try when the server is busy.
// They are two versions of one library, so each has a configuration of its own.
val robolectricAndroids = listOf(libs.robolectric.android.tests, libs.robolectric.android.resources).map {
    configurations.detachedConfiguration(dependencies.create(it.get())).apply { isTransitive = false }
}

val prepareRobolectric = tasks.register<Copy>("prepareRobolectric") {
    from(robolectricAndroids)
    into(layout.buildDirectory.dir("robolectric"))
}

tasks.withType<Test>().configureEach {
    dependsOn(prepareRobolectric)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", prepareRobolectric.get().destinationDir.path)
    // Several at a time, each in a process of its own: one after the other they take a quarter of an hour
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
    // Says in the log why a test has failed, for when the report can't be opened
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
}

dependencies {

    implementation(libs.androidx.core)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.material3)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    // Hilt reads the app's compiled Kotlin classes with it, so it may not be older than Kotlin itself
    ksp(libs.kotlin.metadata.jvm)

    // Room
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    // SQLCipher for database encryption
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.sqlite)

    // QR codes on receipts
    implementation(libs.zxing.core)

    // Lifecycle & ViewModel
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    // Navigation
    implementation(libs.navigation.compose)

    // Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)

    // Google Drive: Play services give the permission, the requests are the app's own (DriveClient)
    implementation(libs.playservices.auth)

    // Security & Biometric
    implementation(libs.androidx.biometric)
    // The app theme extends Theme.AppCompat and MainActivity is an AppCompatActivity (for BiometricPrompt and the language setting)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.security)
    // Encrypts backups that are locked with a password
    implementation(libs.tink.android)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Automatic backups
    implementation(libs.androidx.work.runtime)

    // Lets Android compile what the baseline profile lists, also when the app does not come from a store
    implementation(libs.androidx.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Testing
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)

    // Screenshot tests: the screens are drawn on the JVM and compared with reference images
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.ui.test.junit4)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.truth)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    kspAndroidTest(libs.kotlin.metadata.jvm)

    debugImplementation(libs.androidx.ui.test.manifest)
}
