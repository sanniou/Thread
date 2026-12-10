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

/**
 * The order ⌘T (切换主题) walks: Paper → Graphite → AMOLED → Paper.
 *
 * 跟随系统 is deliberately not a stop. The chord is a cycle, and a "follow the platform"
 * step would make the next press depend on the OS rather than on the previous press; the
 * reader who wants it picks it in Settings. Every stop is a real palette, so the chord
 * always repaints something.
 */
val ThemeCycleOrder: List<ThemeChoice> = listOf(
    ThemeChoice.Paper,
    ThemeChoice.Graphite,
    ThemeChoice.Amoled,
)

/**
 * One step of 切换主题 from the persisted [mode].
 *
 * A stored 跟随系统 resolves to the palette it currently paints ([systemDark]), so the
 * first press moves on from what the reader is looking at instead of jumping backwards.
 */
fun nextThemeMode(mode: ThemeMode, systemDark: Boolean): ThemeMode {
    val current = ThemeChoice.of(mode).let { choice ->
        if (choice == ThemeChoice.System) {
            if (systemDark) ThemeChoice.Graphite else ThemeChoice.Paper
        } else {
            choice
        }
    }
    val index = ThemeCycleOrder.indexOf(current)
    return ThemeCycleOrder[(index + 1) % ThemeCycleOrder.size].persisted
}
