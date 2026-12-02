package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadErrorState
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.patterns.ThreadStateLoading
import ai.saniou.coreui.patterns.ThreadUiError
import ai.saniou.coreui.patterns.ThreadUiState
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.coreui.state.localizedMessage
import ai.saniou.coreui.theme.Dimens
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.State
import ai.saniou.thread.domain.model.content.RelatedContent
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.TopicMetadata
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.paging.compose.LazyPagingItems

/**
 * State gate for the topic page.
 *
 * Only the metadata surface owns Loading/Error; the hero and reply pager are
 * rendered together inside [ThreadUiState.Content], which is what keeps the hero
 * mounted while replies load or fail.
 */
@Composable
internal fun TopicDetailContent(
    state: State,
    lazyListState: LazyListState,
    onRefresh: () -> Unit,
    onTogglePoOnly: () -> Unit,
    onToggleReverse: () -> Unit,
    onJumpPage: () -> Unit,
    onRefClick: (Long) -> Unit,
    onImageClick: (Int, List<Image>) -> Unit,
    onUpdateLastReadId: (String) -> Unit,
    onCopy: (String) -> Unit,
    onBookmark: (Comment) -> Unit,
    onBookmarkImage: (Image) -> Unit,
    onUpvote: () -> Unit,
    onDownvote: () -> Unit,
    onUserClick: (String) -> Unit,
    onReplyClicked: (String) -> Unit,
    onComposeReply: (Comment) -> Unit,
    onReport: ((Comment) -> Unit)?,
    highlightedReplyId: String?,
    related: LazyPagingItems<RelatedContent>,
    onOpenRelated: (RelatedContent) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val topicState: ThreadUiState<TopicMetadata> = when (val wrapper = state.topicWrapper) {
        is UiStateWrapper.Loading -> ThreadUiState.Loading
        is UiStateWrapper.Error -> ThreadUiState.Error(
            error = ThreadUiError(message = wrapper.error.localizedMessage()),
            onRetry = onRefresh,
        )

        is UiStateWrapper.Success -> ThreadUiState.Content(wrapper.value)
    }

    ThreadStateHost(
        state = topicState,
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = Dimens.readingMaxWidth)
            .background(MaterialTheme.colorScheme.surface),
        loading = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = spacing.md,
                        vertical = spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(spacing.listGap),
            ) {
                TopicHeroSkeleton()
                ThreadStateLoading()
            }
        },
        error = { errorState ->
            ThreadErrorState(state = errorState, modifier = Modifier.fillMaxSize())
        },
    ) { metadata, _ ->
        TopicReplyList(
            state = state,
            metadata = metadata,
            lazyListState = lazyListState,
            onRefresh = onRefresh,
            onReplyClicked = onReplyClicked,
            onComposeReply = onComposeReply,
            onReport = onReport,
            onTogglePoOnly = onTogglePoOnly,
            onToggleReverse = onToggleReverse,
            onJumpPage = onJumpPage,
            onRefClick = onRefClick,
            onImageClick = onImageClick,
            onUpdateLastReadId = onUpdateLastReadId,
            onCopy = onCopy,
            onBookmark = onBookmark,
            onBookmarkImage = onBookmarkImage,
            onUpvote = onUpvote,
            onDownvote = onDownvote,
            onUserClick = onUserClick,
            highlightedReplyId = highlightedReplyId,
            related = related,
            onOpenRelated = onOpenRelated,
        )
    }
}
