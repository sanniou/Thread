package ai.saniou.thread.feature.thread

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 阅读字号 is a reading-scoped preference, not a second global setting.
 *
 * These pin the three promises the control makes: it clamps (never wraps), it disables at a
 * bound instead of silently doing nothing, and its value survives a restart without touching
 * 设置→外观→字号.
 */
class ThreadReadingTypeScaleTest {

    private class MemoryFile : ThreadReadingTypeScaleFile {
        var text: String? = null
        var writes = 0

        override fun read(): String? = text

        override fun write(text: String) {
            this.text = text
            writes += 1
        }
    }

    @Test
    fun stepsClampAtBothBoundsWithoutWrapping() {
        var scale = ThreadReadingTypeScale()
        repeat(20) { scale = scale.step(1) }
        assertEquals(READING_TYPE_MAX_PERCENT, scale.percent)
        assertFalse(scale.canIncrease)
        assertEquals(scale, scale.step(1), "a step at the upper bound must be inert")

        repeat(30) { scale = scale.step(-1) }
        assertEquals(READING_TYPE_MIN_PERCENT, scale.percent)
        assertFalse(scale.canDecrease)
        assertEquals(scale, scale.step(-1), "a step at the lower bound must be inert")
    }

    @Test
    fun resetReturnsToTheDefaultAndIsUnavailableThere() {
        val raised = ThreadReadingTypeScale(120)
        assertTrue(raised.canReset)
        assertEquals(READING_TYPE_DEFAULT_PERCENT, raised.reset().percent)
        assertFalse(ThreadReadingTypeScale().canReset)
    }

    @Test
    fun scalingChangesOnlyTheBodyMetrics() {
        val base = TextStyle(fontSize = 15.sp, lineHeight = 24.sp, letterSpacing = 0.5.sp)
        val scaled = scaleReadingBodyStyle(base, ThreadReadingTypeScale(120))
        assertEquals(18f, scaled.fontSize.value, 0.001f)
        assertEquals(28.8f, scaled.lineHeight.value, 0.001f)
        assertEquals(base.letterSpacing, scaled.letterSpacing)
        assertEquals(base, scaleReadingBodyStyle(base, ThreadReadingTypeScale()))
    }

    @Test
    fun storeRoundTripsAndClampsGarbage() {
        val file = MemoryFile()
        val store = FileThreadReadingTypeScaleStore(file)
        assertEquals(100, store.load().percent)

        store.save(ThreadReadingTypeScale(125))
        assertEquals("125", file.text)
        assertEquals(125, store.load().percent)

        file.text = "999"
        assertEquals(140, store.load().percent)
        file.text = "nonsense"
        assertEquals(100, store.load().percent)
    }

    @Test
    fun aFailingFileKeepsTheSessionValueInsteadOfCrashing() {
        val failing = object : ThreadReadingTypeScaleFile {
            override fun read(): String? = error("disk gone")
            override fun write(text: String) = error("disk gone")
        }
        val store = FileThreadReadingTypeScaleStore(failing)
        assertEquals(100, store.load().percent)
        store.save(ThreadReadingTypeScale(110))
    }
}
