package ai.saniou.thread.v2.miniapp

import ai.saniou.thread.domain.source.MiniAppSort
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 端口适配器的行为测试：能力位缺失时不发请求、分页令牌被原样回传、详情失败
 * 时保留服务端原文。
 *
 * 这些测试用假端口，所以它们证明的是"页面这一侧"的契约；路由形状本身由
 * `core-data` 的 `DiscourseMiniAppContractTest` 用 MockEngine 钉住。
 */
class MiniAppDependenciesV2Test {

    @Test
    fun theUnavailablePortRefusesEveryReadAndHasNoEntry() = runTest {
        val port = MiniAppDependenciesV2.Unavailable

        assertEquals(false, port.available("forum"))
        val directory = port.directory("forum", MiniAppSort.Hot, "", false, null)
        assertTrue(directory.isFailure)
        assertTrue(directory.exceptionOrNull() is MiniAppUnsupportedExceptionV2)
        assertTrue(port.detail("forum", "clock").isFailure)
        assertNull(port.pageUrl("forum", "clock"))
        assertNull(port.runtimeUrl("forum", "clock"))
    }

    @Test
    fun theStoreNeverLoadsWhenTheSourceHasNoPlaza() = runTest {
        val port = RecordingPort(available = false)
        val store = MiniAppDirectoryStoreV2(
            dependencies = port,
            scope = this,
            initialState = MiniAppDirectoryStateV2(sourceId = "forum"),
        )

        store.start()
        // `runTest`'s scheduler is lazy: a launched load only runs when the test advances it.
        runCurrent()

        assertEquals(MiniAppDirectoryPhaseV2.Unsupported, store.state.value.phase)
        // The point: no request left the device for a source without a connector.
        assertTrue(port.calls.isEmpty())
    }

    @Test
    fun theStoreForwardsTheTokenItReceivedBack() = runTest {
        val port = RecordingPort(
            available = true,
            pages = listOf(
                MiniAppDirectoryPageV2(
                    rows = listOf(MiniAppRowV2("clock", "时钟")),
                    nextToken = "server-token-2",
                    totalCount = 2,
                ),
                MiniAppDirectoryPageV2(
                    rows = listOf(MiniAppRowV2("timer", "番茄钟")),
                    nextToken = null,
                    totalCount = 2,
                ),
            ),
        )
        val store = MiniAppDirectoryStoreV2(
            dependencies = port,
            scope = this,
            initialState = MiniAppDirectoryStateV2(sourceId = "forum"),
        )

        store.start()
        runCurrent()
        store.dispatch(MiniAppDirectoryEventV2.LoadMore)
        runCurrent()

        assertEquals(listOf(null, "server-token-2"), port.calls.map { it.token })
        assertEquals(
            listOf("clock", "timer"),
            store.state.value.rows.map { it.appId },
        )
        assertNull(store.state.value.nextToken)
    }

    @Test
    fun anUnsupportedFailureDuringLoadBecomesTheUnsupportedPhase() = runTest {
        val port = RecordingPort(
            available = true,
            failure = MiniAppUnsupportedExceptionV2("该来源没有应用广场"),
        )
        val store = MiniAppDirectoryStoreV2(
            dependencies = port,
            scope = this,
            initialState = MiniAppDirectoryStateV2(sourceId = "forum"),
        )

        store.start()
        // `runTest`'s scheduler is lazy: a launched load only runs when the test advances it.
        runCurrent()

        assertEquals(MiniAppDirectoryPhaseV2.Unsupported, store.state.value.phase)
    }

    @Test
    fun theRuntimeStateIsExternalOnlyWhenThePlatformCannotSandbox() = runTest {
        val port = RecordingPort(
            available = true,
            detail = MiniAppDetailV2(
                row = MiniAppRowV2("clock", "时钟"),
                discussionTopicId = "9",
            ),
            runtimeUrl = null,
            pageUrl = "https://forum.example/apps/clock",
        )

        val state = loadRuntimeState("forum", "clock", port)

        assertEquals(MiniAppRuntimePhaseV2.ExternalOnly, state.phase)
        assertEquals("时钟", state.title)
        // A reason must be present: "no container" without an explanation is exactly the
        // silent failure this row is not allowed to ship.
        assertTrue(state.reason?.isNotBlank() == true)
        assertEquals("https://forum.example/apps/clock", state.browserUrl)
        assertEquals("9", state.discussionTopicId)
    }

    @Test
    fun theRuntimeStateIsEmbeddedOnlyWhenARealRuntimeUrlExists() = runTest {
        val port = RecordingPort(
            available = true,
            detail = MiniAppDetailV2(row = MiniAppRowV2("clock", "时钟")),
            runtimeUrl = "https://forum.example/apps/clock?embed_mode=true",
            pageUrl = "https://forum.example/apps/clock",
        )

        val state = loadRuntimeState("forum", "clock", port)

        assertEquals(MiniAppRuntimePhaseV2.Embedded, state.phase)
        assertEquals("https://forum.example/apps/clock?embed_mode=true", state.runtimeUrl)
        assertNull(state.discussionTopicId)
    }

    @Test
    fun aFailedDetailReadIsUnavailableWithTheServerMessage() = runTest {
        val port = RecordingPort(
            available = true,
            failure = IllegalStateException("应用不存在或已下架（clock）"),
        )

        val state = loadRuntimeState("forum", "clock", port)

        assertEquals(MiniAppRuntimePhaseV2.Unavailable, state.phase)
        assertEquals("应用不存在或已下架（clock）", state.reason)
    }

    @Test
    fun anAppWithoutADiscussionTopicOffersNoDiscussionEntry() = runTest {
        val port = RecordingPort(
            available = true,
            detail = MiniAppDetailV2(row = MiniAppRowV2("clock", "时钟"), discussionTopicId = null),
            pageUrl = "https://forum.example/apps/clock",
        )

        val state = loadRuntimeState("forum", "clock", port)

        assertNull(state.discussionTopicId)
    }

    private class RecordingPort(
        private val available: Boolean,
        private val pages: List<MiniAppDirectoryPageV2> = emptyList(),
        private val detail: MiniAppDetailV2? = null,
        private val failure: Throwable? = null,
        private val runtimeUrl: String? = null,
        private val pageUrl: String? = null,
    ) : MiniAppDependenciesV2 {
        data class Call(
            val sort: MiniAppSort,
            val query: String,
            val favoriteOnly: Boolean,
            val token: String?,
        )

        val calls = mutableListOf<Call>()
        private var served = 0

        override fun available(sourceId: String): Boolean = available

        override suspend fun directory(
            sourceId: String,
            sort: MiniAppSort,
            query: String,
            favoriteOnly: Boolean,
            token: String?,
        ): Result<MiniAppDirectoryPageV2> {
            calls += Call(sort, query, favoriteOnly, token)
            failure?.let { return Result.failure(it) }
            val page = pages.getOrNull(served) ?: MiniAppDirectoryPageV2(emptyList())
            served += 1
            return Result.success(page)
        }

        override suspend fun detail(sourceId: String, appId: String): Result<MiniAppDetailV2> {
            failure?.let { return Result.failure(it) }
            return detail?.let { Result.success(it) }
                ?: Result.failure(MiniAppUnsupportedExceptionV2())
        }

        override fun pageUrl(sourceId: String, appId: String): String? = pageUrl

        override fun runtimeUrl(sourceId: String, appId: String): String? = runtimeUrl
    }
}
