import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // AGP 9 compiles Kotlin itself ("built-in Kotlin"), so there is no separate
    // org.jetbrains.kotlin.android plugin; these add the Compose and
    // serialization compiler plugins on top.
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Room generates its database code at compile time with KSP.
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    // JVM screenshots of Compose screens (`pixi run previews`), no emulator needed.
    alias(libs.plugins.roborazzi)
}

// ---------------------------------------------------------------------------
// Versioning from git: versionCode = commit count, versionName = 0.1.<count>.
// CI checks out full history (fetch-depth: 0) so the count matches main.
// ---------------------------------------------------------------------------
fun git(vararg args: String): Provider<String> =
    providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }.standardOutput.asText.map { it.trim() }

val buildNumber: Int = git("rev-list", "--count", "HEAD").get().toIntOrNull() ?: 1
val gitShortSha: String = git("rev-parse", "--short=7", "HEAD").get().ifEmpty { "unknown" }

// ---------------------------------------------------------------------------
// Release signing: read keystore.properties from $SIGNING_PROPERTIES or
// ~/.config/paperlad/keystore.properties. Without it, release builds are
// signed with the debug key (fine locally, not installable over CI builds).
// ---------------------------------------------------------------------------
val signingPropertiesFile: File = providers.environmentVariable("SIGNING_PROPERTIES").orNull
    ?.let(::File)
    ?: File(System.getProperty("user.home"), ".config/paperlad/keystore.properties")

val signingProperties: Properties? = signingPropertiesFile.takeIf { it.isFile }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "io.github.matthuska.paperlad"
    // compileSdk only decides which Android APIs the code can *see*; current
    // AndroidX libraries require 37.1+. Runtime behaviour follows targetSdk.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.matthuska.paperlad"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        buildConfigField("String", "GIT_SHA", "\"$gitShortSha\"")
    }

    signingConfigs {
        if (signingProperties != null) {
            create("release") {
                // A relative storeFile is resolved next to the properties file.
                val store = File(signingProperties.getProperty("storeFile"))
                storeFile = if (store.isAbsolute) store else File(signingPropertiesFile.parentFile, store.path)
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Lets the dev build sit next to the Obtainium-installed release.
            // The "paperlad dev" label comes from src/debug/res/values/strings.xml.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (signingProperties != null) {
                signingConfigs.getByName("release")
            } else {
                logger.warn(
                    "WARNING: no keystore at $signingPropertiesFile (set SIGNING_PROPERTIES); " +
                        "signing the release build with the DEBUG key.",
                )
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric (used for screenshot tests) needs the merged resources.
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(17)
}

room {
    // Exported schemas are committed, so future migrations can be tested against them.
    schemaDirectory("$projectDir/schemas")
}

// The Robolectric migration test reads the exported schemas through the app's
// assets, so they're added to debug builds only (a few KB; never in release).
android.sourceSets.getByName("debug").assets.directories.add("schemas")

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.okhttp.coroutines)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.mlkit.document.scanner)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Robolectric test JVMs are forked from Gradle; keep them small on low-RAM boxes.
tasks.withType<Test>().configureEach {
    maxHeapSize = "768m"
}
