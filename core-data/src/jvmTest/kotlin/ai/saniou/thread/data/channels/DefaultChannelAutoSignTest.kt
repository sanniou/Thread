package ai.saniou.thread.data.channels

import ai.saniou.thread.domain.channels.ChannelAutoSignSettings
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The daily gate and the honest report of [DefaultChannelAutoSign].
 *
 * The useful promises are: a disabled toggle costs zero requests, the pass runs at most
 * once per epoch day, and a server refusal is counted as a failure instead of becoming a
 * fake success.
 */
class DefaultChannelAutoSignTest {

    @Test
    fun aDisabledToggleNeverCallsASource() = runTest {
        val settings = InMemorySettings()
        var calls = 0
        val worker = DefaultChannelAutoSign(
            settings = settings,
            signingSourceIds = { listOf("tieba") },
            signAll = {
                calls++
                Result.success(ChannelSignBatchResult(signed = 1, failed = 0, total = 1))
            },
            nowMs = { 0L },
        )

        val report = worker.runIfDue()

        assertFalse(report.ran)
        assertEquals(0, calls)
        assertEquals("自动签到未开启", report.reason)
    }

    @Test
    fun anEnabledPassRunsOncePerDayAndReportsTheServerCounts() = runTest {
        val settings = InMemorySettings()
        settings.saveValue(ChannelAutoSignSettings.ENABLED_KEY, true)
        var calls = 0
        val worker = DefaultChannelAutoSign(
            settings = settings,
            signingSourceIds = { listOf("tieba") },
            signAll = {
                calls++
                Result.success(ChannelSignBatchResult(signed = 3, failed = 1, total = 4))
            },
            nowMs = { DAY_ONE },
        )

        val first = worker.runIfDue()
        assertTrue(first.ran)
        assertEquals(3, first.signed)
        assertEquals(1, first.failed)
        assertEquals(1, calls)

        val second = worker.runIfDue()
        assertFalse(second.ran)
        assertEquals("今日已自动签到", second.reason)
        assertEquals(1, calls, "the second tick of the same day must not POST again")
    }

    @Test
    fun aThrowingSourceIsCountedAsFailureAndStillMarksTheDay() = runTest {
        val settings = InMemorySettings()
        settings.saveValue(ChannelAutoSignSettings.ENABLED_KEY, true)
        var calls = 0
        val worker = DefaultChannelAutoSign(
            settings = settings,
            signingSourceIds = { listOf("tieba") },
            signAll = {
                calls++
                Result.failure(IllegalStateException("未登录"))
            },
            nowMs = { DAY_ONE },
        )

        val report = worker.runIfDue()

        assertTrue(report.ran)
        assertEquals(0, report.signed)
        assertEquals(1, report.failed)
        assertFalse(report.isSuccess)
        assertTrue(report.reason.orEmpty().contains("未登录"), report.reason.orEmpty())

        // The attempt day was stored before the call, so the next tick stays quiet.
        assertFalse(worker.runIfDue().ran)
        assertEquals(1, calls)
    }

    @Test
    fun aNewDayRunsAgain() = runTest {
        val settings = InMemorySettings()
        settings.saveValue(ChannelAutoSignSettings.ENABLED_KEY, true)
        var now = DAY_ONE
        var calls = 0
        val worker = DefaultChannelAutoSign(
            settings = settings,
            signingSourceIds = { listOf("tieba") },
            signAll = {
                calls++
                Result.success(ChannelSignBatchResult(signed = 1, failed = 0, total = 1))
            },
            nowMs = { now },
        )

        assertTrue(worker.runIfDue().ran)
        now += 86_400_000L
        assertTrue(worker.runIfDue().ran)
        assertEquals(2, calls)
    }

    private companion object {
        const val DAY_ONE = 86_400_000L * 10
    }
}

/** Typed key/value store mirroring the real settings repository. */
private class InMemorySettings : SettingsRepository {
    private val values = MutableStateFlow<Map<String, Any>>(emptyMap())

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> saveValue(key: String, value: T?, type: kotlin.reflect.KType) {
        values.value = if (value == null) values.value - key else values.value + (key to value)
    }

    @Suppress("UNCHECKED_CAST")
    override suspend fun <T : Any> getValue(key: String, type: kotlin.reflect.KType): T? =
        values.value[key] as? T

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> observeValue(key: String, type: kotlin.reflect.KType): Flow<T?> =
        values.map { it[key] as? T }
}
