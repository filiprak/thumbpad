plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

import java.util.Properties

kotlin {
    jvmToolchain(21)
}

/**
 * Release signing, first match wins:
 * 1. CI env vars: THUMBPAD_KEYSTORE_FILE, THUMBPAD_KEYSTORE_PASSWORD, THUMBPAD_KEY_ALIAS, THUMBPAD_KEY_PASSWORD
 * 2. A properties file (storeFile, storePassword, keyAlias, keyPassword) at
 *    $THUMBPAD_KEYSTORE_PROPERTIES or ~/.android-keys/thumbpad/keystore.properties
 * 3. Otherwise the debug key, so release builds still work on any machine.
 * Keystores and passwords never live in this repo.
 */
data class ReleaseKey(val file: File, val storePassword: String, val alias: String, val keyPassword: String)

fun env(name: String): String? = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }

val releaseKey: ReleaseKey? = run {
    env("THUMBPAD_KEYSTORE_FILE")?.let { path ->
        return@run ReleaseKey(
            file(path),
            env("THUMBPAD_KEYSTORE_PASSWORD") ?: error("THUMBPAD_KEYSTORE_PASSWORD not set"),
            env("THUMBPAD_KEY_ALIAS") ?: error("THUMBPAD_KEY_ALIAS not set"),
            env("THUMBPAD_KEY_PASSWORD") ?: error("THUMBPAD_KEY_PASSWORD not set"),
        )
    }
    val propsFile = file(
        env("THUMBPAD_KEYSTORE_PROPERTIES")
            ?: "${System.getProperty("user.home")}/.android-keys/thumbpad/keystore.properties"
    )
    if (!propsFile.isFile) return@run null
    val p = Properties().apply { propsFile.inputStream().use(::load) }
    ReleaseKey(file(p.getProperty("storeFile")), p.getProperty("storePassword"), p.getProperty("keyAlias"), p.getProperty("keyPassword"))
}

/**
 * Semver from the VERSION file (see CLAUDE.md, Versioning). The versionCode is derived from it, so
 * a higher version always installs as an update. Keep the formula in step with core's AppVersion.
 */
val appVersion: String = providers.fileContents(rootProject.layout.projectDirectory.file("VERSION")).asText.get().trim()
val appVersionCode: Int = run {
    val parts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersion)?.destructured?.toList()?.map(String::toInt)
        ?: error("VERSION must be MAJOR.MINOR.PATCH, got '$appVersion'")
    require(parts[0] <= 2000 && parts[1] <= 999 && parts[2] <= 999) { "VERSION out of range: $appVersion" }
    parts[0] * 1_000_000 + parts[1] * 1_000 + parts[2]
}

android {
    namespace = "com.thumbpad.android"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.thumbpad.android"
        minSdk = 29
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion
    }

    // Shared design system (theme + components), compiled into both apps
    sourceSets.named("main") { kotlin.directories += rootProject.file("ui-kit/src/main/kotlin").path }

    signingConfigs {
        if (releaseKey != null) {
            create("release") {
                storeFile = releaseKey.file
                storePassword = releaseKey.storePassword
                keyAlias = releaseKey.alias
                keyPassword = releaseKey.keyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the release app; in-app updates are off in debug builds
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKey != null) "release" else "debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":design"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.zxing.core)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)

    testImplementation(libs.junit)
}
