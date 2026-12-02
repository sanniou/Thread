package ai.saniou.forum.workflow.search

import ai.saniou.coreui.layout.LocalThreadWindowInfo
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.state.PagingStateLayout
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.BlankLinePolicy
import ai.saniou.coreui.widgets.ModernEmptyState
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.ThreadCard
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.thread.domain.model.forum.Author
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.domain.model.forum.Topic
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.channel_search_empty_desc
import thread.feature_forum.generated.resources.s_0e346065ab
import thread.feature_forum.generated.resources.s_32c18b1aa0
import thread.feature_forum.generated.resources.s_8da9c24c50
import thread.feature_forum.generated.resources.s_cafc844242
import thread.feature_forum.generated.resources.s_e72e76112a
import thread.feature_forum.generated.resources.s_ff666dc5e4
import thread.feature_forum.generated.resources.search_empty_channel_desc
import thread.feature_forum.generated.resources.search_empty_channel_title
import thread.feature_forum.generated.resources.search_empty_user_desc
import thread.feature_forum.generated.resources.search_empty_user_title

/**
 * Idle search hint shown before a query is typed.
 *
 * Kept on [ModernEmptyState]: the per-scope copy
 * (`channel_search_empty_desc` vs the global hint) is not representable through
 * `ThreadEmptyState`, which derives its title from `ThreadEmptyReason`.
 */
@Composable
internal fun SearchIdleState(
    channelScoped: Boolean,
    modifier: Modifier = Modifier,
) {
    ModernEmptyState(
        icon = Icons.Default.Search,
        title = stringResource(Res.string.s_8da9c24c50),
        description = stringResource(
            if (channelScoped) Res.string.channel_search_empty_desc
            else Res.string.s_0e346065ab,
        ),
        modifier = modifier,
    )
}

/** Thread results for the search page. */
@Composable
internal fun SearchThreadResultList(
    threads: LazyPagingItems<Topic>,
    onThreadClick: (String) -> Unit,
    onImageClick: (String, Image) -> Unit,
    onUserClick: (String) -> Unit,
) {
    PagingStateLayout(
        items = threads,
        modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth),
        empty = {
            // Copy preserved verbatim; see SearchIdleState for the ThreadEmptyState note.
            ModernEmptyState(
                icon = Icons.Default.Search,
                title = stringResource(Res.string.s_cafc844242),
                description = stringResource(Res.string.s_32c18b1aa0),
                modifier = Modifier.align(Alignment.Center),
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                vertical = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(threads.itemCount) { index ->
                val thread = threads[index] ?: return@items
                TopicCard(
                    topic = thread,
                    onClick = { onThreadClick(thread.id) },
                    onImageClick = { img -> onImageClick(thread.id, img) },
                    onUserClick = onUserClick,
                    modifier = threadAnimateItem(),
                )
            }
            item { PagingAppendState(threads) }
        }
    }
}

/** Reply results for the search page. */
@Composable
internal fun SearchReplyResultList(
    replies: LazyPagingItems<Comment>,
    onReplyClick: (Comment) -> Unit,
    onImageClick: (String, Image) -> Unit,
) {
    PagingStateLayout(
        items = replies,
        modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth),
        empty = {
            // Copy preserved verbatim; see SearchIdleState for the ThreadEmptyState note.
            ModernEmptyState(
                icon = Icons.Default.Search,
                title = stringResource(Res.string.s_ff666dc5e4),
                description = stringResource(Res.string.s_e72e76112a),
                modifier = Modifier.align(Alignment.Center),
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                vertical = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(replies.itemCount) { index ->
                val reply = replies[index] ?: return@items
                SearchReplyCard(
                    reply = reply,
                    onClick = { onReplyClick(reply) },
                    onImageClick = { img -> onImageClick(reply.topicId, img) },
                    modifier = threadAnimateItem(),
                )
            }
            item { PagingAppendState(replies) }
        }
    }
}

/** Channel results for the search page. */
@Composable
internal fun SearchChannelResultList(
    channels: LazyPagingItems<Channel>,
    onChannelClick: (Channel) -> Unit,
) {
    PagingStateLayout(
        items = channels,
        modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth),
        empty = {
            // Copy preserved verbatim; see SearchIdleState for the ThreadEmptyState note.
            ModernEmptyState(
                icon = Icons.Default.Search,
                title = stringResource(Res.string.search_empty_channel_title),
                description = stringResource(Res.string.search_empty_channel_desc),
                modifier = Modifier.align(Alignment.Center),
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                vertical = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(channels.itemCount) { index ->
                val channel = channels[index] ?: return@items
                SearchChannelCard(
                    channel = channel,
                    onClick = { onChannelClick(channel) },
                    modifier = threadAnimateItem(),
                )
            }
            item { PagingAppendState(channels) }
        }
    }
}

/** User results for the search page. */
@Composable
internal fun SearchUserResultList(
    users: LazyPagingItems<Author>,
    onUserClick: (Author) -> Unit,
) {
    PagingStateLayout(
        items = users,
        modifier = Modifier.fillMaxSize().widthIn(max = Dimens.contentMaxWidth),
        empty = {
            // Copy preserved verbatim; see SearchIdleState for the ThreadEmptyState note.
            ModernEmptyState(
                icon = Icons.Default.Search,
                title = stringResource(Res.string.search_empty_user_title),
                description = stringResource(Res.string.search_empty_user_desc),
                modifier = Modifier.align(Alignment.Center),
            )
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = LocalThreadWindowInfo.current.pageHorizontalPadding,
                vertical = 8.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(users.itemCount) { index ->
                val user = users[index] ?: return@items
                SearchUserCard(
                    author = user,
                    onClick = { onUserClick(user) },
                    modifier = threadAnimateItem(),
                )
            }
            item { PagingAppendState(users) }
        }
    }
}

@Composable
fun SearchReplyCard(
    reply: Comment,
    onClick: () -> Unit,
    onImageClick: (Image) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val authorName = reply.author.name.ifBlank { reply.author.id }
                Text(
                    text = authorName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "主题 ${reply.topicId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (reply.title.isNullOrBlank().not()) {
                Text(
                    text = reply.title!!,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            RichText(
                text = reply.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                blankLinePolicy = BlankLinePolicy.REMOVE
            )
        }
    }
}

@Composable
fun SearchChannelCard(
    channel: Channel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Dimens.padding_small)
        ) {
            Text(
                text = channel.displayName?.takeIf { it.isNotBlank() } ?: channel.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val subtitle = channel.descriptionText
                ?.takeIf { it.isNotBlank() }
                ?: channel.description.replace(Regex("<[^>]*>"), "").trim()
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val metrics = buildList {
                channel.topicCount?.let { add("$it topics") }
                channel.postCount?.let { add("$it posts") }
            }.joinToString(" · ")
            if (metrics.isNotBlank()) {
                Text(
                    text = metrics,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
fun SearchUserCard(
    author: Author,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Dimens.padding_small)
        ) {
            Text(
                text = author.name.ifBlank { author.id },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (author.id.isNotBlank() && author.id != author.name) {
                Text(
                    text = author.id,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
