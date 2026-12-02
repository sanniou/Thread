package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.home.testChannel
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TopicActionStateHolderTest {

    private val route = TopicRoute(
        sourceId = "tieba",
        channelId = "c1",
        channelCategoryId = "g1",
    )

    @Test
    fun signChannelUsesLoadedDetailAndRaisesMessage() = runTest {
        val detail = testChannel(id = "c1")
        val deps = FakeActionDependencies()
        val (holder, store) = createHolder(
            dependencies = deps,
            initial = TopicUiState(channelDetail = UiStateWrapper.Success(detail)),
        )

        holder.signChannel()
        runCurrent()

        assertEquals(listOf<Channel>(detail), deps.signedChannels)
        assertEquals("signed", store.state.value.actionMessage)
        assertFalse(store.state.value.isSigning)
    }

    @Test
    fun signChannelBuildsFallbackChannelWhenDetailIsUnavailable() = runTest {
        val deps = FakeActionDependencies()
        val (holder, _) = createHolder(
            dependencies = deps,
            initial = TopicUiState(channelName = ""),
        )

        holder.signChannel()
        runCurrent()

        val channel = deps.signedChannels.single()
        assertEquals("c1", channel.id)
        assertEquals("c1", channel.name)
        assertEquals("c1", channel.displayName)
        assertEquals("g1", channel.groupId)
        assertEquals("tieba", channel.sourceId)
    }

    @Test
    fun signChannelKeepsLoadedNameForFallbackChannel() = runTest {
        val deps = FakeActionDependencies()
        val (holder, _) = createHolder(
            dependencies = deps,
            initial = TopicUiState(channelName = "Forum name"),
        )

        holder.signChannel()
        runCurrent()

        assertEquals("Forum name", deps.signedChannels.single().name)
    }

    @Test
    fun signChannelIsIgnoredWhenUnsupported() = runTest {
        val deps = FakeActionDependencies()
        val (holder, store) = createHolder(dependencies = deps, capabilities = SourceCapabilities())

        holder.signChannel()
        runCurrent()

        assertTrue(deps.signedChannels.isEmpty())
        assertNull(store.state.value.actionMessage)
    }

    @Test
    fun signChannelIsIgnoredWhileSigningIsInFlight() = runTest {
        val gate = CompletableDeferred<String>()
        val deps = FakeActionDependencies().apply { signHandler = { gate.await() } }
        val (holder, store) = createHolder(dependencies = deps)

        holder.signChannel()
        runCurrent()
        assertTrue(store.state.value.isSigning)

        holder.signChannel()
        runCurrent()
        assertEquals(1, deps.signedChannels.size)

        gate.complete("signed")
        runCurrent()
        assertFalse(store.state.value.isSigning)
        assertEquals("signed", store.state.value.actionMessage)
    }

    @Test
    fun signChannelFailureRaisesLocalizedMessage() = runTest {
        val deps = FakeActionDependencies().apply {
            signHandler = { throw IllegalStateException("no session") }
        }
        val (holder, store) = createHolder(dependencies = deps)

        holder.signChannel()
        runCurrent()

        assertEquals("failed:no session", store.state.value.actionMessage)
        assertFalse(store.state.value.isSigning)
    }

    @Test
    fun forumRulesLoadShowsDialogAndStoresRules() = runTest {
        val rules = ForumRuleDetail(channelId = "c1", title = "Rules")
        val deps = FakeActionDependencies().apply { rulesResult = Result.success(rules) }
        val (holder, store) = createHolder(dependencies = deps)

        holder.loadForumRules()
        runCurrent()

        assertSame(rules, store.state.value.forumRules)
        assertFalse(store.state.value.isLoadingRules)
        assertTrue(store.state.value.showRulesDialog)
        assertEquals(1, deps.rulesCalls)
    }

    @Test
    fun forumRulesFailureClosesDialogAndRaisesMessage() = runTest {
        val deps = FakeActionDependencies().apply {
            rulesResult = Result.failure(IllegalStateException("rules boom"))
        }
        val (holder, store) = createHolder(dependencies = deps)

        holder.loadForumRules()
        runCurrent()

        assertEquals("failed:rules boom", store.state.value.actionMessage)
        assertFalse(store.state.value.isLoadingRules)
        assertFalse(store.state.value.showRulesDialog)
    }

    @Test
    fun forumRulesAreIgnoredWhenUnsupportedOrLoading() = runTest {
        val deps = FakeActionDependencies()
        val (holder, _) = createHolder(dependencies = deps, capabilities = SourceCapabilities())
        holder.loadForumRules()
        runCurrent()
        assertEquals(0, deps.rulesCalls)

        val gate = CompletableDeferred<ForumRuleDetail>()
        val supported = FakeActionDependencies().apply { rulesHandler = { gate.await() } }
        val (loadingHolder, store) = createHolder(
            dependencies = supported,
            capabilities = SourceCapabilities(supportsForumRules = true),
        )
        loadingHolder.loadForumRules()
        runCurrent()
        loadingHolder.loadForumRules()
        runCurrent()
        assertEquals(1, supported.rulesCalls)

        gate.complete(ForumRuleDetail(channelId = "c1", title = "Rules"))
        runCurrent()
        assertFalse(store.state.value.isLoadingRules)
    }

    @Test
    fun showCacheEnablesFallbackMode() = runTest {
        val deps = FakeActionDependencies()
        val (holder, _) = createHolder(dependencies = deps)

        holder.showCache()
        runCurrent()

        assertEquals(1, deps.fallbackCalls)
    }

    @Test
    fun rulesDialogAndMessageEventsUpdateState() = runTest {
        val (holder, store) = createHolder()

        holder.toggleRulesDialog(true)
        assertTrue(store.state.value.showRulesDialog)

        holder.actionMessageShown()
        assertNull(store.state.value.actionMessage)

        holder.toggleRulesDialog(false)
        assertFalse(store.state.value.showRulesDialog)
    }

    private class FakeActionDependencies {
        val signedChannels = mutableListOf<Channel>()
        var signHandler: suspend (Channel) -> String = { "signed" }
        var rulesResult: Result<ForumRuleDetail> = Result.success(
            ForumRuleDetail(channelId = "c1", title = "Rules"),
        )
        var rulesHandler: suspend () -> ForumRuleDetail = { rulesResult.getOrThrow() }
        var rulesCalls = 0
        var fallbackCalls = 0
    }

    private fun TestScope.createHolder(
        dependencies: FakeActionDependencies = FakeActionDependencies(),
        capabilities: SourceCapabilities = SourceCapabilities(supportsChannelSign = true, supportsForumRules = true),
        initial: TopicUiState = TopicUiState(),
    ): Pair<TopicActionStateHolder, TopicStateStore> {
        val store = TopicStateStore(initial)
        val holder = TopicActionStateHolder(
            dependencies = TopicActionDependencies(
                route = route,
                signChannel = { channel ->
                    dependencies.signedChannels += channel
                    dependencies.signHandler(channel)
                },
                forumRules = {
                    dependencies.rulesCalls++
                    dependencies.rulesHandler()
                },
                setFallbackMode = { dependencies.fallbackCalls++ },
                text = FakeTopicText(),
            ),
            capabilities = capabilities,
            store = store,
            scope = backgroundScope,
        )
        return holder to store
    }
}