package com.thumbpad.core.update

/**
 * Semantic version from the repo's VERSION file. Gradle derives the same [code] (Android
 * versionCode); keep [code] in step with `android/build.gradle.kts`.
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<AppVersion> {
    val code: Int get() = major * 1_000_000 + minor * 1_000 + patch

    override fun compareTo(other: AppVersion): Int = code.compareTo(other.code)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val SEMVER = Regex("""^v?(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

        fun parse(text: String): AppVersion? {
            val m = SEMVER.matchEntire(text.trim()) ?: return null
            val (a, b, c) = m.destructured
            return AppVersion(a.toInt(), b.toInt(), c.toInt())
        }
    }
}
