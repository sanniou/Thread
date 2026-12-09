package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.ThreadThemeMode
import ai.saniou.thread.domain.model.settings.ThemeMode

/**
 * The four choices the theme control presents: three concrete palettes plus
 * [System], which follows the platform dark preference.
 *
 * This is a Settings-only type. `ThreadThemeMode` deliberately has no "system"
 * value because the theme that is installed must always be a real palette; the
 * resolution happens at the composition root, the one place that can read
 * `isSystemInDarkTheme()`.
 *
 * [persisted] is the domain value the choice round-trips through, so
 * `ThemeMode.SYSTEM` is a genuinely stored state rather than a UI-only flag.
 */
enum class ThemeChoice(val persisted: ThemeMode) {
    System(ThemeMode.SYSTEM),
    Paper(ThemeMode.LIGHT),
    Graphite(ThemeMode.DARK),
    Amoled(ThemeMode.AMOLED),
    ;

    /** The palette this choice paints right now. */
    fun resolve(systemDark: Boolean): ThreadThemeMode = when (this) {
        System -> if (systemDark) ThreadThemeMode.Graphite else ThreadThemeMode.Paper
        Paper -> ThreadThemeMode.Paper
        Graphite -> ThreadThemeMode.Graphite
        Amoled -> ThreadThemeMode.Amoled
    }

    /** True when this choice paints a dark palette for [systemDark]. */
    fun isDark(systemDark: Boolean): Boolean =
        resolve(systemDark) != ThreadThemeMode.Paper

    companion object {
        fun of(mode: ThemeMode): ThemeChoice = when (mode) {
            ThemeMode.SYSTEM -> System
            ThemeMode.LIGHT -> Paper
            ThemeMode.DARK -> Graphite
            ThemeMode.AMOLED -> Amoled
        }
    }
}
