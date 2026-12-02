package ai.saniou.forum.workflow.forumdetail

import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Effect
import ai.saniou.forum.workflow.forumdetail.ForumDetailContract.Event
import ai.saniou.thread.domain.model.forum.ForumDetail
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ForumDetailStateHolderTest {

    private val detail = ForumDetail(channelId = "42", forumName = "测试吧")
    private val rules = ForumRuleDetail(channelId = "42", title = "吧规")

    private fun TestScope.createHolder(
        supportsDetail: Boolean = true,
        supportsRules: Boolean = true,
        detailHandler: suspend (String, String) -> Result<ForumDetail> =
            { _, _ -> Result.success(detail) },
        rulesHandler: suspend (String, String) -> ForumRuleDetail = { _, _ -> rules },
        onDetailCall: () -> Unit = {},
        onRulesCall: () -> Unit = {},
    ) = ForumDetailStateHolder(
        dependencies = ForumDetailDependencies(
            sourceId = "tieba",
            channelId = "42",
            forumName = "route-name",
            capabilities = ForumDetailCapabilities(
                supportsForumDetail = supportsDetail,
                supportsForumRules = supportsRules,
            ),
            getForumDetail = { source, channel ->
                onDetailCall()
                detailHandler(source, channel)
            },
            getForumRules = { source, channel ->
                onRulesCall()
                rulesHandler(source, channel)
            },
        ),
        scope = backgroundScope,
    )

    private fun TestScope.collectEffects(
        holder: ForumDetailStateHolder,
    ): List<Effect> {
        val effects = mutableListOf<Effect>()
        backgroundScope.launch { holder.effect.collect { effects += it } }
        runCurrent()
        return effects
    }

    @Test
    fun supportedSourceLoadsDetailOnStartup() = runTest {
        val calls = mutableListOf<Pair<String, String>>()
        val holder = createHolder(
            detailHandler = { source, channel ->
                calls += source to channel
                Result.success(detail)
            },
        )
        runCurrent()

        assertEquals(listOf("tieba" to "42"), calls)
        assertEquals(detail, holder.state.value.detail)
        assertEquals("测试吧", holder.state.value.forumName)
        assertEquals(false, holder.state.value.isLoading)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun unsupportedSourceSkipsTheCallAndFinishesLoading() = runTest {
        var calls = 0
        val holder = createHolder(
            supportsDetail = false,
            onDetailCall = { calls++ },
        )
        runCurrent()

        assertEquals(0, calls)
        assertEquals(false, holder.state.value.isLoading)
        assertNull(holder.state.value.errorMessage)
        assertEquals(false, holder.state.value.isSupported)
    }

    @Test
    fun failureShowsMessageAndRetryRecovers() = runTest {
        var attempt = 0
        val holder = createHolder(
            detailHandler = { _, _ ->
                attempt++
                if (attempt == 1) {
                    Result.failure(IllegalStateException("网络错误"))
                } else {
                    Result.success(detail)
                }
            },
        )
        runCurrent()
        assertEquals("网络错误", holder.state.value.errorMessage)
        assertNull(holder.state.value.detail)

        holder.onEvent(Event.Retry)
        runCurrent()

        assertEquals(2, attempt)
        assertEquals(detail, holder.state.value.detail)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun failureWithoutMessageUsesLocalizedFallback() = runTest {
        val holder = createHolder(
            detailHandler = { _, _ -> Result.failure(IllegalStateException()) },
        )
        runCurrent()

        assertEquals(FORUM_DETAIL_LOAD_FAILED_MESSAGE, holder.state.value.errorMessage)
    }

    @Test
    fun staleLoadResponseDoesNotOverwriteNewerRetry() = runTest {
        val first = CompletableDeferred<Result<ForumDetail>>()
        val second = CompletableDeferred<Result<ForumDetail>>()
        var attempt = 0
        val holder = createHolder(
            detailHandler = { _, _ ->
                attempt++
                if (attempt == 1) first.await() else second.await()
            },
        )
        runCurrent()
        holder.onEvent(Event.Retry)
        runCurrent()

        second.complete(Result.success(detail.copy(forumName = "new")))
        runCurrent()
        assertEquals("new", holder.state.value.detail?.forumName)

        first.complete(Result.success(detail.copy(forumName = "old")))
        runCurrent()
        assertEquals("new", holder.state.value.detail?.forumName)
    }

    @Test
    fun staleFailureDoesNotOverwriteNewerSuccess() = runTest {
        val first = CompletableDeferred<Result<ForumDetail>>()
        val second = CompletableDeferred<Result<ForumDetail>>()
        var attempt = 0
        val holder = createHolder(
            detailHandler = { _, _ ->
                attempt++
                if (attempt == 1) first.await() else second.await()
            },
        )
        runCurrent()
        holder.onEvent(Event.Retry)
        runCurrent()

        second.complete(Result.success(detail))
        runCurrent()
        first.complete(Result.failure(IllegalStateException("old failure")))
        runCurrent()

        assertEquals(detail, holder.state.value.detail)
        assertNull(holder.state.value.errorMessage)
    }

    @Test
    fun rulesAreNotRequestedWhenSourceDoesNotSupportThem() = runTest {
        var calls = 0
        val holder = createHolder(
            supportsRules = false,
            onRulesCall = { calls++ },
        )
        runCurrent()

        holder.onEvent(Event.LoadRules)
        runCurrent()

        assertEquals(0, calls)
        assertEquals(false, holder.state.value.showRules)
    }

    @Test
    fun rulesLoadShowsSheetAndStoresPayload() = runTest {
        val holder = createHolder()
        runCurrent()

        holder.onEvent(Event.LoadRules)
        runCurrent()

        assertEquals(true, holder.state.value.showRules)
        assertEquals(false, holder.state.value.isLoadingRules)
        assertEquals(rules, holder.state.value.rules)
    }

    @Test
    fun secondRulesRequestWhileLoadingIsIgnored() = runTest {
        val gate = CompletableDeferred<ForumRuleDetail>()
        var calls = 0
        val holder = createHolder(
            rulesHandler = { _, _ ->
                calls++
                gate.await()
            },
        )
        runCurrent()

        holder.onEvent(Event.LoadRules)
        runCurrent()
        holder.onEvent(Event.LoadRules)
        runCurrent()

        assertEquals(1, calls)

        gate.complete(rules)
        runCurrent()
        assertEquals(rules, holder.state.value.rules)
    }

    @Test
    fun rulesFailureKeepsPreviouslyLoadedRulesAndSheetOpen() = runTest {
        var shouldFail = false
        val holder = createHolder(
            rulesHandler = { _, _ ->
                if (shouldFail) error("rules unavailable") else rules
            },
        )
        runCurrent()
        holder.onEvent(Event.LoadRules)
        runCurrent()
        assertEquals(rules, holder.state.value.rules)

        shouldFail = true
        holder.onEvent(Event.LoadRules)
        runCurrent()

        assertEquals(rules, holder.state.value.rules)
        assertEquals(false, holder.state.value.isLoadingRules)
        assertEquals(true, holder.state.value.showRules)
    }

    @Test
    fun hideRulesDismissesSheet() = runTest {
        val holder = createHolder()
        runCurrent()
        holder.onEvent(Event.LoadRules)
        runCurrent()

        holder.onEvent(Event.HideRules)

        assertEquals(false, holder.state.value.showRules)
    }

    @Test
    fun openThreadEmitsNavigation() = runTest {
        val holder = createHolder()
        val effects = collectEffects(holder)
        runCurrent()

        holder.onEvent(Event.OpenThread("thread-7"))
        runCurrent()

        assertEquals(listOf(Effect.NavigateToThread("thread-7")), effects)
    }
}
