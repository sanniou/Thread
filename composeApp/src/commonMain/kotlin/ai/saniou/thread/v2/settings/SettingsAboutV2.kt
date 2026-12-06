package ai.saniou.thread.v2.settings

import androidx.compose.runtime.Immutable

/**
 * Release metadata mirrored from the root `gradle.properties`
 * (`thread.version` / `thread.versionCode`).
 *
 * The Kotlin Multiplatform module has no generated `BuildConfig`, and adding one
 * would touch the build for this page alone. A JVM test
 * (`SettingsBuildInfoV2Test`) reads the real properties file and fails if these
 * constants drift, so this stays a copy of a real source rather than a made-up
 * version string.
 */
object ThreadBuildInfoV2 {
    const val VERSION: String = "0.56.0"
    const val BUILD: String = "56"
}

/** About rows and the two links that actually exist for this repository. */
@Immutable
data class SettingsAboutV2(
    val version: String = ThreadBuildInfoV2.VERSION,
    val build: String = ThreadBuildInfoV2.BUILD,
    val sourceUrl: String = "https://github.com/sanniou/Thread",
    val issuesUrl: String = "https://github.com/sanniou/Thread/issues",
    val releasesUrl: String = "https://github.com/sanniou/Thread/releases",
) {
    companion object {
        val Default: SettingsAboutV2 = SettingsAboutV2()
    }
}
