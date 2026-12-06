package ai.saniou.thread.v2.settings

import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.OperationsSnapshot
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.network.NetworkRequestLogEntry
import ai.saniou.thread.network.doh.DohCacheEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Diagnostics state is only ever a snapshot of something real. These tests pin that the reducer
 * copies the transport log/cache verbatim, that copy renders the redacted text, and that a
 * repair waits for the repository instead of marking itself done.
 */
class SettingsNetworkDiagnosticsReducerV2Test {

    private fun reduce(state: SettingsStateV2, event: SettingsEventV2): SettingsReductionV2 =
        SettingsReducerV2.reduce(state, event)

    private val entry = NetworkRequestLogEntry(
        method = "GET",
        host = "linux.do",
        path = "latest.json",
        status = 200,
        durationMillis = 12,
        atEpochMillis = 1,
    )

    @Test
    fun theTransportLogIsAdoptedAsIs() {
        val reduction = reduce(
            loadedSettingsState(),
            DiagnosticsEventV2.NetworkLogChanged(listOf(entry)),
        )

        assertEquals(listOf(entry), reduction.state.diagnostics.log)
        assertTrue(reduction.effects.isEmpty())
    }

    @Test
    fun copyingRendersTheRedactedTextNotTheRawEntries() {
        val state = loadedSettingsState().copy(
            diagnostics = NetworkDiagnosticsV2(log = listOf(entry)),
        )

        val reduction = reduce(state, DiagnosticsEventV2.CopyNetworkLogRequested)

        val effect = assertIs<SettingsEffectV2.CopyText>(reduction.effects.single())
        assertTrue(effect.text.contains("GET linux.do/latest.json 200"))
        assertTrue(effect.text.contains("已去除查询参数"))
    }

    @Test
    fun clearingTheLogIsAnEffectOnTheSharedBuffer() {
        val state = loadedSettingsState().copy(
            diagnostics = NetworkDiagnosticsV2(log = listOf(entry)),
        )

        val reduction = reduce(state, DiagnosticsEventV2.ClearNetworkLogRequested)

        assertIs<SettingsEffectV2.ClearRequestLog>(reduction.effects.single())
    }

    @Test
    fun theDnsCacheIsAdoptedAndClearingRefreshesIt() {
        val cacheEntry = DohCacheEntry(
            hostname = "linux.do",
            recordType = "A",
            remainingTtlMillis = 30_000,
            addresses = listOf("104.21.1.1"),
        )
        val loaded = reduce(
            loadedSettingsState().copy(diagnostics = NetworkDiagnosticsV2(cacheLoading = true)),
            DiagnosticsEventV2.DohCacheLoaded(listOf(cacheEntry)),
        )
        assertEquals(listOf(cacheEntry), loaded.state.diagnostics.cache)
        assertTrue(!loaded.state.diagnostics.cacheLoading)

        val cleared = reduce(loaded.state, DiagnosticsEventV2.ClearDohCacheRequested)
        assertIs<SettingsEffectV2.ClearDohCache>(cleared.effects.single())
        assertTrue(cleared.state.diagnostics.cacheLoading)
    }

    @Test
    fun retryingASourceMarksItBusyAndWaitsForTheRepository() {
        val health = SourceHealth(
            id = "discourse",
            name = "Linux.do",
            kind = ContentSourceKind.FORUM,
            state = SourceOperationalState.OFFLINE,
            enabled = true,
            primaryItemCount = 10,
        )
        val state = loadedSettingsState().copy(
            diagnostics = NetworkDiagnosticsV2(
                operations = OperationsSnapshot(sources = listOf(health)),
            ),
        )

        val retried = reduce(state, DiagnosticsEventV2.RetrySourceRequested(health))

        val effect = assertIs<SettingsEffectV2.RefreshSource>(retried.effects.single())
        assertEquals("discourse", effect.sourceId)
        assertEquals(ContentSourceKind.FORUM, effect.kind)
        assertEquals("discourse", retried.state.diagnostics.busySourceId)

        // The health row still says OFFLINE until the repository emits something new.
        assertEquals(
            SourceOperationalState.OFFLINE,
            retried.state.diagnostics.operations.sources.single().state,
        )

        val noticed = reduce(retried.state, DiagnosticsEventV2.DiagnosticsNotice("已请求刷新 discourse"))
        assertNull(noticed.state.diagnostics.busySourceId)
        assertEquals("已请求刷新 discourse", noticed.state.diagnostics.notice)
    }

    @Test
    fun clearingASourceDiagnosticUsesTheSameExecutorPath() {
        val health = SourceHealth(
            id = "nmb",
            name = "NMB",
            kind = ContentSourceKind.FORUM,
            state = SourceOperationalState.DEGRADED,
            enabled = true,
            primaryItemCount = 1,
        )

        val reduction = reduce(
            loadedSettingsState(),
            DiagnosticsEventV2.ClearSourceDiagnosticRequested(health),
        )

        val effect = assertIs<SettingsEffectV2.ClearSourceDiagnostic>(reduction.effects.single())
        assertEquals("nmb", effect.sourceId)
    }

    @Test
    fun theOperationsSnapshotKeepsTheSourceStateVerbatim() {
        val snapshot = OperationsSnapshot(
            sources = listOf(
                SourceHealth(
                    id = "tieba",
                    name = "贴吧",
                    kind = ContentSourceKind.FORUM,
                    state = SourceOperationalState.RATE_LIMITED,
                    enabled = true,
                    primaryItemCount = 0,
                ),
            ),
            failedRefreshCount = 1,
        )

        val reduction = reduce(loadedSettingsState(), DiagnosticsEventV2.OperationsChanged(snapshot))

        assertEquals(snapshot, reduction.state.diagnostics.operations)
        assertEquals(1, reduction.state.diagnostics.operations.failedRefreshCount)
    }
}
