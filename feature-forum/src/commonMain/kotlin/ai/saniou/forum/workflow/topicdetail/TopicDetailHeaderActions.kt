package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.state.UiStateWrapper
import ai.saniou.forum.workflow.topicdetail.TopicDetailContract.State
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.bookmark_thread
import thread.feature_forum.generated.resources.copy_link
import thread.feature_forum.generated.resources.forum_detail_title
import thread.feature_forum.generated.resources.jump_page
import thread.feature_forum.generated.resources.more_options
import thread.feature_forum.generated.resources.refresh
import thread.feature_forum.generated.resources.subscribe

/**
 * Top-bar actions of the topic detail route: refresh, subscription toggle and the
 * overflow menu.
 *
 * Extracted from [TopicDetailPage] so the route file only owns effects, dialogs and the
 * scaffold wiring; every action is a callback and navigation stays with the route.
 */
@Composable
internal fun TopicDetailHeaderActions(
    state: State,
    showMenu: Boolean,
    onShowMenuChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onToggleSubscription: () -> Unit,
    onJumpPage: () -> Unit,
    onCopyLink: () -> Unit,
    onBookmarkTopic: () -> Unit,
    onOpenForumDetail: (channelId: String, forumName: String) -> Unit,
) {
    if (state.topicWrapper is UiStateWrapper.Success) {
        val metadata = state.topicWrapper.value
        ThreadIconButton(
            icon = Icons.Default.Refresh,
            contentDescription = stringResource(Res.string.refresh),
            onClick = onRefresh,
            variant = ThreadIconButtonVariant.Ghost,
        )
        ThreadIconButton(
            onClick = onToggleSubscription,
            contentDescription = stringResource(Res.string.subscribe),
            variant = ThreadIconButtonVariant.Ghost,
            enabled = !state.isTogglingSubscription,
        ) {
            if (state.isTogglingSubscription) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = if (state.isSubscribed) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Outlined.FavoriteBorder
                    },
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Box {
            ThreadIconButton(
                icon = Icons.Default.MoreVert,
                contentDescription = stringResource(Res.string.more_options),
                onClick = { onShowMenuChange(!showMenu) },
                variant = ThreadIconButtonVariant.Ghost,
            )
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { onShowMenuChange(false) },
            ) {
                if (state.totalPages > 1) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.jump_page)) },
                        onClick = {
                            onJumpPage()
                            onShowMenuChange(false)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.copy_link)) },
                    onClick = {
                        onCopyLink()
                        onShowMenuChange(false)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.bookmark_thread)) },
                    onClick = {
                        onBookmarkTopic()
                        onShowMenuChange(false)
                    },
                )
                if (metadata.capabilities.supportsForumDetail) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.forum_detail_title)) },
                        onClick = {
                            onOpenForumDetail(metadata.channelId, metadata.channelName)
                            onShowMenuChange(false)
                        },
                    )
                }
            }
        }
    }
}
