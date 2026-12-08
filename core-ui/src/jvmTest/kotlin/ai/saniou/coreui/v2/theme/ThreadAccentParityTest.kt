package ai.saniou.coreui.v2.theme

import kotlin.test.Test

/**
 * Every accent hue × every polarity must keep the contrast contract.
 *
 * `withAccent` derives hover/pressed/soft/selection from a seed; a seed that looks fine on
 * Paper can fail on Amoled (or the reverse), and the derived `onAccentSoft` can drift away
 * from `accentSoft`. The palette tests only covered the authored default, so a new hue could
 * ship unreadable.
 */
class ThreadAccentParityTest {

    @Test
    fun everyAccentKeepsTextContrastOnEveryPalette() {
        ThreadThemeModeV2.entries.forEach { mode ->
            ThreadAccentV2.entries.forEach { accent ->
                val c = ThreadColorsV2.of(mode).withAccent(accent)
                val label = "$mode/$accent"
                assertContrastAtLeast("$label accent/canvas", c.accent, c.canvas, 4.5)
                assertContrastAtLeast("$label onAccent/accent", c.onAccent, c.accent, 4.5)
                assertContrastAtLeast("$label onAccentSoft/accentSoft", c.onAccentSoft, c.accentSoft, 4.5)
                assertContrastAtLeast("$label unread/canvas", c.unread, c.canvas, 4.5)
                assertContrastAtLeast("$label ink/selection", c.ink, c.selection, 4.5)
            }
        }
    }

    @Test
    fun everyAccentKeepsTheFocusRingVisibleOnItsSurfaces() {
        ThreadThemeModeV2.entries.forEach { mode ->
            ThreadAccentV2.entries.forEach { accent ->
                val c = ThreadColorsV2.of(mode).withAccent(accent)
                val label = "$mode/$accent"
                assertContrastAtLeast("$label focusRing/surface", c.focusRing, c.surface, 3.0)
                assertContrastAtLeast("$label focusRing/canvas", c.focusRing, c.canvas, 3.0)
            }
        }
    }
}
