package ai.saniou.coreui.theme

import ai.saniou.coreui.v2.theme.MAX_TYPE_SCALE_V2
import ai.saniou.coreui.v2.theme.MIN_TYPE_SCALE_V2
import ai.saniou.coreui.v2.theme.threadTypeScaleV2
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The Settings stepper persists 85–140 %; the theme used to clamp rendering to
 * 90–115 %, silently discarding most of that range. This test pins the whole range
 * the user can choose.
 */
class ThreadTypeScaleV2Test {

    @Test
    fun theWholePersistedRangePaintsDistinctly() {
        assertEquals(0.85f, threadTypeScaleV2(0.85f))
        assertEquals(0.90f, threadTypeScaleV2(0.90f))
        assertEquals(1.15f, threadTypeScaleV2(1.15f))
        assertEquals(1.40f, threadTypeScaleV2(1.40f))
        assertEquals(1.40f, MAX_TYPE_SCALE_V2)
        assertEquals(0.85f, MIN_TYPE_SCALE_V2)
    }

    @Test
    fun outOfRangeAndNaNValuesClampInsteadOfProducingUnreadableText() {
        assertEquals(0.85f, threadTypeScaleV2(0.2f))
        assertEquals(1.40f, threadTypeScaleV2(9.0f))
        assertEquals(1f, threadTypeScaleV2(Float.NaN))
    }
}
