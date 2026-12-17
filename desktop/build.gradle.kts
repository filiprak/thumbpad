import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Linux / Windows receiver: Compose Desktop. Packaged with jpackage (bundled JRE) as .deb / .msi.
plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

val appVersion = rootProject.file("VERSION").readText().trim()

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    // Shared design system (theme + components), compiled into both apps
    sourceSets.named("main") { kotlin.srcDir(rootProject.file("ui-kit/src/main/kotlin")) }
}

// The version is read at runtime from this generated resource
val generateVersion by tasks.registering {
    val out = layout.buildDirectory.dir("generated/version")
    val version = appVersion
    inputs.property("version", version)
    outputs.dir(out)
    doLast { out.get().file("thumbpad-version.txt").asFile.apply { parentFile.mkdirs(); writeText(version) } }
}
sourceSets.named("main") { resources.srcDir(generateVersion) }

dependencies {
    implementation(project(":core"))
    implementation(project(":design"))
    implementation(compose.desktop.currentOs)
    implementation(libs.multiplatform.material3)
    implementation(libs.multiplatform.material.icons.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jmdns)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    implementation(libs.zxing.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

compose.desktop {
    application {
        mainClass = "com.thumbpad.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi)
            packageName = "Thumbpad"
            packageVersion = appVersion
            description = "Use your phone as a touchpad for this computer"
            vendor = "Thumbpad"
            copyright = "GPL-3.0"
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.instrument", "java.naming", "java.sql", "jdk.unsupported")
            linux {
                packageName = "thumbpad"
                debMaintainer = "thumbpad@users.noreply.github.com"
                menuGroup = "Utility"
                appCategory = "utils"
                iconFile.set(project.file("icons/thumbpad.png"))
                shortcut = true
            }
            windows {
                // Per-user install: no admin rights, so in-app updates install silently
                perUserInstall = true
                dirChooser = false
                menu = true
                menuGroup = "Thumbpad"
                shortcut = true
                // Never change: it ties every future MSI to installed copies (upgrade in place)
                upgradeUuid = "6f0c7c55-8b8e-4a3e-9d0c-2f4b7f3c9a11"
                iconFile.set(project.file("icons/thumbpad.ico"))
            }
        }
    }
}

tasks.test {
    // Screenshots are rendered offscreen
    systemProperty("java.awt.headless", "true")
}
