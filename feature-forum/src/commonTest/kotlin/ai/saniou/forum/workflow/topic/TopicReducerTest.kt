package ai.saniou.forum.workflow.topic

import ai.saniou.coreui.state.AppError
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.home.testChannel
import ai.saniou.thread.domain.model.forum.ForumRuleDetail
import androidx.paging.PagingData
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TopicReducerTest {

    @Test
    fun channelNameAndDetailTransitions() {
        val channel = testChannel(id = "c1")
        val loaded = TopicReducer.reduce(
            TopicUiState(),
            TopicAction.ChannelNameLoaded("Forum"),
        )
        assertEquals("Forum", loaded.channelName)

        val success = TopicReducer.reduce(
            loaded,
            TopicAction.ChannelDetailLoaded(channel),
        )
        assertEquals(UiStateWrapper.Success(channel), success.channelDetail)

        val failed = TopicReducer.reduce(
            success,
            TopicAction.ChannelDetailFailed(AppError(message = "no detail")),
        )
        val error = assertIs<UiStateWrapper.Error>(failed.channelDetail)
        assertEquals("no detail", error.error.message)
    }

    @Test
    fun topicsReplacementKeepsFlowIdentity() {
        val pager = flowOf(PagingData.empty<ai.saniou.thread.domain.model.forum.Topic>())
        val state = TopicReducer.reduce(TopicUiState(), TopicAction.TopicsReplaced(pager))
        assertSame(pager, state.topics)
    }

    @Test
    fun unrelatedActionsKeepTheTopicsFlow() {
        val pager = flowOf(PagingData.empty<ai.saniou.thread.domain.model.forum.Topic>())
        val state = TopicReducer.reduce(TopicUiState(), TopicAction.TopicsReplaced(pager))

        assertSame(
            pager,
            TopicReducer.reduce(state, TopicAction.InfoDialogToggled(true)).topics,
        )
        assertSame(pager, TopicReducer.reduce(state, TopicAction.PageRequested(2)).topics)
    }

    @Test
    fun pageRequestIsRecorded() {
        val state = TopicReducer.reduce(TopicUiState(), TopicAction.PageRequested(4))
        assertEquals(4, state.page)
    }

    @Test
    fun infoDialogToggles() {
        val open = TopicReducer.reduce(TopicUiState(), TopicAction.InfoDialogToggled(true))
        assertTrue(open.showInfoDialog)

        val closed = TopicReducer.reduce(open, TopicAction.InfoDialogToggled(false))
        assertFalse(closed.showInfoDialog)
    }

    @Test
    fun signingLifecycleRaisesMessageAndClearsFlag() {
        val signing = TopicReducer.reduce(TopicUiState(), TopicAction.SigningChanged(true))
        assertTrue(signing.isSigning)

        val done = TopicReducer.reduce(signing, TopicAction.SigningCompleted("Signed in"))
        assertFalse(done.isSigning)
        assertEquals("Signed in", done.actionMessage)
    }

    @Test
    fun rulesLoadingOpensDialogAndSuccessKeepsItOpen() {
        val rules = ForumRuleDetail(channelId = "c1", title = "Rules")
        val loading = TopicReducer.reduce(TopicUiState(), TopicAction.RulesLoading)
        assertTrue(loading.isLoadingRules)
        assertTrue(loading.showRulesDialog)

        val loaded = TopicReducer.reduce(loading, TopicAction.RulesLoaded(rules))
        assertSame(rules, loaded.forumRules)
        assertFalse(loaded.isLoadingRules)
        assertTrue(loaded.showRulesDialog)
    }

    @Test
    fun rulesFailureClosesDialogAndRaisesMessage() {
        val loading = TopicReducer.reduce(TopicUiState(), TopicAction.RulesLoading)
        val failed = TopicReducer.reduce(loading, TopicAction.RulesFailed("failed:boom"))

        assertEquals("failed:boom", failed.actionMessage)
        assertFalse(failed.isLoadingRules)
        assertFalse(failed.showRulesDialog)
    }

    @Test
    fun actionMessageIsClearedOnShown() {
        val raised = TopicReducer.reduce(
            TopicUiState(),
            TopicAction.ActionMessageRaised("hello"),
        )
        assertEquals("hello", raised.actionMessage)

        val shown = TopicReducer.reduce(raised, TopicAction.ActionMessageShown)
        assertNull(shown.actionMessage)
    }

    @Test
    fun rulesDialogToggleOnlyChangesDialogFlag() {
        val state = TopicReducer.reduce(TopicUiState(), TopicAction.RulesDialogToggled(true))
        assertTrue(state.showRulesDialog)
        assertFalse(state.isLoadingRules)
        assertNull(state.forumRules)
    }
}