package ai.saniou.forum.workflow.subscription

import ai.saniou.coreui.state.AppError
import ai.saniou.thread.domain.model.forum.Topic
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * The single immutable UI state of the subscription screen.
 *
 * @property feeds pager for the active subscription key
 * @property isPushEnabled kept from the previous contract; the screen still renders the
 * push action with this flag
 */
data class SubscriptionUiState(
    val subscriptionId: String? = null,
    val feeds: Flow<PagingData<Topic>> = emptyFlow(),
    val isShowSubscriptionIdDialog: Boolean = false,
    val isLoading: Boolean = true,
    val error: AppError? = null,
    val isPushEnabled: Boolean = false,
)
