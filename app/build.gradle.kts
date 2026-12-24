import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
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

// The open-source software in the app, for the list under Settings > About
apply(from = "licenses.gradle.kts")
androidComponents {
    onVariants { variant ->
        val task = tasks.named("listOpenSource" + variant.name.replaceFirstChar { it.uppercase() })
        variant.sources.res?.addGeneratedSourceDirectory(task) { it.property("output") as DirectoryProperty }
    }
}

// Where users reach the maker of the app. Empty in gradle.properties until it is known
fun contactValue(name: String): String = "\"" + providers.gradleProperty("app.$name").getOrElse("").trim() + "\""

android {
    namespace = "com.youssefsolh.personalwallet"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.youssefsolh.personalwallet"
        minSdk = 24
        // The rules of Android 17 come with tests of their own
        //noinspection OldTargetApi
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.1.2"

        testInstrumentationRunner = "com.youssefsolh.personalwallet.HiltTestRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "SUPPORT_EMAIL", contactValue("supportEmail"))
        buildConfigField("String", "WEBSITE", contactValue("website"))
        buildConfigField("String", "SOURCE_URL", contactValue("sourceUrl"))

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
    bundle {
        // Play would leave out the languages the phone is not set to, and with them most of
        // the choices in Settings
        language { enableSplit = false }
    }
    sourceSets {
        // Room schema JSON files, used by MigrationTestHelper
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
    }
    lint {
        baseline = file("lint-baseline.xml")
        abortOnError = true
        checkReleaseBuilds = false
        // Warnings that are not in the baseline also show in the build log
        printTextReport = true
    }
    packaging {
        resources {
            // Licence files of libraries lie where nobody finds them. The app shows their texts
            // itself, see licenses.gradle.kts, which reads them before they are left out here
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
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
    implementation(libs.androidx.material.icons.extended)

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

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore
    implementation(libs.androidx.datastore.preferences)

    // Automatic backups
    implementation(libs.androidx.work.runtime)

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

// Only for a look at the finished app, not part of the project
tasks.register("resolvedVersions") {
    val target = layout.buildDirectory.file("finished/resolved.txt")
    val wanted = listOf(
        "releaseRuntimeClasspath", "releaseUnitTestRuntimeClasspath", "debugUnitTestRuntimeClasspath",
        "debugAndroidTestRuntimeClasspath", "kspReleaseKotlinProcessorClasspath", "kotlinCompilerPluginClasspathRelease"
    )
    doLast {
        val text = StringBuilder()
        for (name in wanted) {
            val configuration = configurations.findByName(name) ?: continue
            text.append("== ").append(name).append('\n')
            configuration.incoming.resolutionResult.allComponents.map { it.id.displayName }.sorted().forEach { text.append(it).append('\n') }
        }
        text.append("== buildscript root\n")
        rootProject.buildscript.configurations.getByName("classpath").incoming.resolutionResult.allComponents
            .map { it.id.displayName }.sorted().forEach { text.append(it).append('\n') }
        text.append("== buildscript app\n")
        buildscript.configurations.getByName("classpath").incoming.resolutionResult.allComponents
            .map { it.id.displayName }.sorted().forEach { text.append(it).append('\n') }
        target.get().asFile.apply { parentFile.mkdirs() }.writeText(text.toString())
    }
}
tasks.register<Zip>("finishedApp") {
    dependsOn("assembleRelease", "resolvedVersions")
    archiveFileName.set("finished_actual.png")
    destinationDirectory.set(layout.buildDirectory.dir("outputs/roborazzi"))
    from(layout.buildDirectory.dir("outputs/apk/release")) { into("apk") }
    from(layout.buildDirectory.dir("outputs/mapping/release")) { into("mapping") }
    from(layout.buildDirectory.dir("outputs/logs")) { into("logs") }
    from(layout.buildDirectory.dir("finished")) { into("finished") }
}
