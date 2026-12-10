package ai.saniou.thread.feature.settings

import ai.saniou.thread.domain.model.settings.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * ⌘T (切换主题) walks Paper → Graphite → AMOLED → Paper.
 *
 * The cycle is a pure function so the chord's behaviour can be pinned without a window: the
 * board asked for a *cycle*, and the three properties that make it one are that it never
 * stops, that it never lands on a palette it just left, and that 跟随系统 resolves to what is
 * actually on screen before it steps.
 */
class ThemeCycleTest {

    @Test
    fun theOrderIsTheBoardsThreePalettesAndItWraps() {
        assertEquals(
            listOf(ThemeChoice.Paper, ThemeChoice.Graphite, ThemeChoice.Amoled),
            ThemeCycleOrder,
        )
        assertEquals(ThemeMode.DARK, nextThemeMode(ThemeMode.LIGHT, systemDark = false))
        assertEquals(ThemeMode.AMOLED, nextThemeMode(ThemeMode.DARK, systemDark = false))
        assertEquals(ThemeMode.LIGHT, nextThemeMode(ThemeMode.AMOLED, systemDark = false))
    }

    @Test
    fun everyStepChangesThePalette() {
        // A cycle that can return its own input would be a dead chord.
        ThemeMode.entries.forEach { mode ->
            listOf(false, true).forEach { dark ->
                assertNotEquals(mode, nextThemeMode(mode, dark), "$mode did not move (dark=$dark)")
            }
        }
    }

    @Test
    fun followingTheSystemStepsFromWhatIsOnScreen() {
        // 跟随系统 is not a stop in the cycle, but it is a starting point: a dark platform
        // paints Graphite, so ⌘T must move on to AMOLED rather than back to Paper.
        assertEquals(ThemeMode.AMOLED, nextThemeMode(ThemeMode.SYSTEM, systemDark = true))
        assertEquals(ThemeMode.DARK, nextThemeMode(ThemeMode.SYSTEM, systemDark = false))
    }

    @Test
    fun fourPressesReturnToTheStartingPalette() {
        var mode = ThemeMode.LIGHT
        repeat(ThemeCycleOrder.size) { mode = nextThemeMode(mode, systemDark = false) }
        assertEquals(ThemeMode.LIGHT, mode)
    }
}
