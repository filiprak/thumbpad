// Shared by both apps: wire protocol, Noise crypto, pairing, the UDP client/server and the
// GitHub-release updater. Pure Kotlin/JVM (no Android or desktop APIs), so it is unit-tested here.
plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.bouncycastle)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Headless PC stand-in for testing the phone app (see DevServer.kt)
tasks.register<JavaExec>("devServer") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.thumbpad.core.DevServerKt")
}
