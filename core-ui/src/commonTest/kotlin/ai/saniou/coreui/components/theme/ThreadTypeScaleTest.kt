package ai.saniou.coreui.components.theme

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Settings stepper persists 85–140 %; the theme used to clamp rendering to
 * 90–115 %, silently discarding most of that range. This test pins the whole range
 * the user can choose.
 */
class ThreadTypeScaleTest {

    @Test
    fun theWholePersistedRangePaintsDistinctly() {
        assertEquals(0.85f, threadTypeScale(0.85f))
        assertEquals(0.90f, threadTypeScale(0.90f))
        assertEquals(1.15f, threadTypeScale(1.15f))
        assertEquals(1.40f, threadTypeScale(1.40f))
        assertEquals(1.40f, MAX_TYPE_SCALE_)
        assertEquals(0.85f, MIN_TYPE_SCALE_)
    }

    @Test
    fun outOfRangeAndNaNValuesClampInsteadOfProducingUnreadableText() {
        assertEquals(0.85f, threadTypeScale(0.2f))
        assertEquals(1.40f, threadTypeScale(9.0f))
        assertEquals(1f, threadTypeScale(Float.NaN))
    }
}
