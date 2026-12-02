package ai.saniou.forum.workflow.subscription

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubscriptionReducerTest {

    private val feeds: Flow<PagingData<Topic>> = flowOf(PagingData.empty())
    private val error = AppError(message = "boom")

    @Test
    fun loadStartedKeepsPreviousPagerUntilResult() {
        val previous: Flow<PagingData<Topic>> = emptyFlow()

        val next = SubscriptionReducer.reduce(
            SubscriptionUiState(subscriptionId = "old", feeds = previous, error = error),
            SubscriptionAction.LoadStarted("new"),
        )

        assertEquals("new", next.subscriptionId)
        assertEquals(previous, next.feeds)
        assertEquals(error, next.error)
        assertEquals(true, next.isLoading)
    }

    @Test
    fun loadSuccessReplacesPagerAndClearsError() {
        val next = SubscriptionReducer.reduce(
            SubscriptionUiState(subscriptionId = "sub", isLoading = true, error = error),
            SubscriptionAction.Loaded(feeds),
        )

        assertEquals(feeds, next.feeds)
        assertEquals(false, next.isLoading)
        assertNull(next.error)
    }

    @Test
    fun loadFailureKeepsPagerAndRaisesError() {
        val previous: Flow<PagingData<Topic>> = emptyFlow()

        val next = SubscriptionReducer.reduce(
            SubscriptionUiState(feeds = previous, isLoading = true),
            SubscriptionAction.LoadFailed(error),
        )

        assertEquals(previous, next.feeds)
        assertEquals(error, next.error)
        assertEquals(false, next.isLoading)
    }

    @Test
    fun missingKeyOpensDialogWithError() {
        val next = SubscriptionReducer.reduce(
            SubscriptionUiState(isLoading = true),
            SubscriptionAction.KeyMissing(error),
        )

        assertEquals(true, next.isShowSubscriptionIdDialog)
        assertEquals(error, next.error)
        assertEquals(false, next.isLoading)
    }

    @Test
    fun dialogVisibilityIsReduced() {
        val shown = SubscriptionReducer.reduce(
            SubscriptionUiState(),
            SubscriptionAction.IdDialogShown,
        )
        assertEquals(true, shown.isShowSubscriptionIdDialog)

        val hidden = SubscriptionReducer.reduce(shown, SubscriptionAction.IdDialogHidden)
        assertEquals(false, hidden.isShowSubscriptionIdDialog)
    }
}
