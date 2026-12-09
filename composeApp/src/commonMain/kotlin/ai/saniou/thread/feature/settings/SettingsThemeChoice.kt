package ai.saniou.thread.feature.settings

import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.domain.model.settings.ThemeMode

/**
 * The four choices the theme control presents: three concrete palettes plus
 * [System], which follows the platform dark preference.
 *
 * This is a Settings-only type. `ThreadThemeModeV2` deliberately has no "system"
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
    fun resolve(systemDark: Boolean): ThreadThemeModeV2 = when (this) {
        System -> if (systemDark) ThreadThemeModeV2.Graphite else ThreadThemeModeV2.Paper
        Paper -> ThreadThemeModeV2.Paper
        Graphite -> ThreadThemeModeV2.Graphite
        Amoled -> ThreadThemeModeV2.Amoled
    }

    /** True when this choice paints a dark palette for [systemDark]. */
    fun isDark(systemDark: Boolean): Boolean =
        resolve(systemDark) != ThreadThemeModeV2.Paper

    companion object {
        fun of(mode: ThemeMode): ThemeChoice = when (mode) {
            ThemeMode.SYSTEM -> System
            ThemeMode.LIGHT -> Paper
            ThemeMode.DARK -> Graphite
            ThemeMode.AMOLED -> Amoled
        }
    }
}
