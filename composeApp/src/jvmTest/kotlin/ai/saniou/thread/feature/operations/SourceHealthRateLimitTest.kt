package ai.saniou.thread.feature.operations

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Pure rate-limit window check used by [SourceHealthCard]; the card itself never reads a clock. */
class SourceHealthRateLimitTest {

    @Test
    fun windowInTheFutureIsActive() {
        assertTrue(isRateLimitActive(untilEpochMillis = 1_001, nowEpochMillis = 1_000))
    }

    @Test
    fun expiredWindowIsInactive() {
        assertFalse(isRateLimitActive(untilEpochMillis = 999, nowEpochMillis = 1_000))
    }

    @Test
    fun boundaryInstantIsInactive() {
        assertFalse(isRateLimitActive(untilEpochMillis = 1_000, nowEpochMillis = 1_000))
    }
}
