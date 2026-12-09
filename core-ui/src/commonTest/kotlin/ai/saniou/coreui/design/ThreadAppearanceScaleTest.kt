package ai.saniou.coreui.design

import ai.saniou.coreui.design.tokens.MAX_THREAD_FONT_SCALE
import ai.saniou.coreui.design.tokens.MIN_THREAD_FONT_SCALE
import ai.saniou.coreui.design.tokens.ThreadTypography
import ai.saniou.coreui.design.tokens.Thread_READER_LINE_HEIGHT_DEFAULT
import ai.saniou.coreui.design.tokens.threadFontScale
import ai.saniou.coreui.design.tokens.threadReaderLineHeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/**
 * The persisted appearance values must survive the token layer unchanged, in range.
 *
 * These are the pure derivations behind `ThreadTheme(fontScale = …)` and the reader
 * line-height local; a regression here silently discards a Settings row.
 */
class ThreadAppearanceScaleTest {

    @Test
    fun identityScaleKeepsTheDefaultInstance() {
        assertSame(ThreadTypography.Default, ThreadTypography.Default.scaled(1f))
    }

    @Test
    fun scaleMovesSizeAndLeadingTogether() {
        val scaled = ThreadTypography.Default.scaled(1.3f)
        assertEquals(15f * 1.3f, scaled.body.fontSize.value, 0.001f)
        assertEquals(26f * 1.3f, scaled.body.lineHeight.value, 0.001f)
        assertEquals(10f * 1.3f, scaled.railLabel.fontSize.value, 0.001f)
        assertEquals(14f * 1.3f, scaled.railLabel.lineHeight.value, 0.001f)
    }

    @Test
    fun scaleIsClampedAndNaNKeepsTheAuthoredType() {
        assertEquals(MIN_THREAD_FONT_SCALE, threadFontScale(0.1f))
        assertEquals(MAX_THREAD_FONT_SCALE, threadFontScale(9f))
        assertEquals(1f, threadFontScale(Float.NaN))
    }

    @Test
    fun readerLineHeightStaysInsideTheSettingsRange() {
        assertEquals(1.2f, threadReaderLineHeight(0.5f))
        assertEquals(2.2f, threadReaderLineHeight(9f))
        assertEquals(Thread_READER_LINE_HEIGHT_DEFAULT, threadReaderLineHeight(Float.NaN))
    }
}
