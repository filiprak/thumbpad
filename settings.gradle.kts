pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Thumbpad"

include(":design")   // design tokens shared by both apps (pure Kotlin)
include(":core")     // protocol, crypto, pairing, networking, updates (pure Kotlin/JVM)
include(":android")  // Android touchpad app
include(":desktop")  // Linux / Windows receiver app (Compose Desktop)
