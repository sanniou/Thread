package ai.saniou.thread.domain.model.settings

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

@Serializable
enum class InterfaceDensity { COMPACT, COMFORTABLE, SPACIOUS }

@Serializable
enum class MotionMode { SYSTEM, REDUCED }

/**
 * Text family for the v2 token set. `SYSTEM` keeps the stock stacks untouched;
 * `SERIF` / `MONO` re-face every role except code/numeric tabular figures.
 *
 * A user-imported font file is not modelled: loading one needs an `expect/actual`
 * font loader and a persisted file reference, which is a separate capability.
 */
@Serializable
enum class InterfaceFont { SYSTEM, SERIF, MONO }

/** Accent hue for the v2 palette; the desktop stand-in for a dynamic-color seed. */
@Serializable
enum class AccentScheme { INDIGO, TEAL, GREEN, AMBER, ROSE, VIOLET }

@Serializable
data class AppearancePreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val density: InterfaceDensity = InterfaceDensity.COMFORTABLE,
    val fontScale: Float = 1f,
    val motionMode: MotionMode = MotionMode.SYSTEM,
    val readerLineHeight: Float = 1.65f,
    val readerWidthDp: Int = 760,
    val fontFamily: InterfaceFont = InterfaceFont.SYSTEM,
    val accent: AccentScheme = AccentScheme.INDIGO,
) {
    init {
        require(fontScale in 0.85f..1.4f)
        require(readerLineHeight in 1.2f..2.2f)
        require(readerWidthDp in 520..1_080)
    }

    companion object {
        const val SETTINGS_KEY = "appearance_preferences_v1"
    }
}
