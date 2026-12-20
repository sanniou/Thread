package ai.saniou.thread.ui.pages.home

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadImagePhase
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.wiring.displayTitle
import ai.saniou.thread.feature.wiring.listHeading
import ai.saniou.thread.feature.wiring.sourceIdOrEmpty
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock

/**
 * The board's four-up 继续阅读 grid.
 *
 * Only history rows that really carry a thumbnail/cover are drawn — `HistoryReply` and a
 * post/article without an image are skipped instead of receiving placeholder art. Rows are
 * chunked into four equal 4:3 tiles, and a row of fewer than four keeps its natural width
 * instead of stretching three pictures across the column.
 */
@Composable
internal fun ContinueReadingGrid(
    items: List<HistoryItem>,
    capabilitiesOf: (String) -> SourceCapabilities = { SourceCapabilities.Default },
    onOpen: (HistoryItem) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val nowMs = remember(items) { Clock.System.now().toEpochMilliseconds() }
    val covered = remember(items) { items.filter { it.coverUrl() != null } }
    if (covered.isEmpty()) {
        BasicText(
            text = "最近的阅读记录还没有带图的内容。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s16)) {
        covered.chunked(4).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.s12)) {
                rowItems.forEach { item ->
                    ContinueTile(
                        item = item,
                        capabilities = capabilitiesOf(item.sourceIdOrEmpty()),
                        nowMs = nowMs,
                        onClick = { onOpen(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
                // Keep a short row left-aligned to the grid's own column width.
                repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One 4:3 cover with the item's title and access time beneath it. */
@Composable
private fun ContinueTile(
    item: HistoryItem,
    capabilities: SourceCapabilities,
    nowMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val url = item.coverUrl()
    // A URL the loader cannot paint is not a cover: after the loader reports Failed the tile
    // becomes a title-only row instead of leaving a 4:3 lavender box with nothing in it.
    var coverFailed by remember(url) { mutableStateOf(false) }
    if (coverFailed) {
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(ThreadTheme.radius.md))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = spacing.s4),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            val title = item.homeTitle(capabilities)
            if (title.isNotBlank()) {
                BasicText(
                    text = title,
                    style = typography.bodyStrong.copy(color = colors.ink),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicText(
                text = relativeTimeLabel(nowMs, item.accessTime.toEpochMilliseconds()),
                style = typography.meta.copy(color = colors.inkMuted),
                maxLines = 1,
            )
        }
        return
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        ThreadRemoteImage(
            url = url,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(ThreadTheme.radius.md))
                .background(colors.surfaceSunken),
            contentScale = ContentScale.Crop,
            onLoadState = { phase ->
                if (phase == ThreadImagePhase.Failed) coverFailed = true
            },
        )
        val title = item.homeTitle(capabilities)
        if (title.isNotBlank()) {
            BasicText(
                text = title,
                style = typography.bodyStrong.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicText(
            text = relativeTimeLabel(nowMs, item.accessTime.toEpochMilliseconds()),
            style = typography.meta.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}

/** The cover a history row really stores; null means there is no art to show. */
internal fun HistoryItem.coverUrl(): String? = when (this) {
    is HistoryPost -> post.images.firstOrNull()?.let { image ->
        image.thumbnailUrl.takeIf { it.isNotBlank() } ?: image.originalUrl.takeIf { it.isNotBlank() }
    }

    is HistoryArticle -> article.imageUrl?.takeIf { it.isNotBlank() }
    is HistoryReply -> null
}

/** A one-line home title; replies fall back to their topic title. */
internal fun HistoryItem.homeTitle(
    capabilities: SourceCapabilities = SourceCapabilities.Default,
): String {
    val body = when (this) {
        is HistoryPost -> post.summary?.takeIf { it.isNotBlank() } ?: post.content
        is HistoryReply -> excerpt
        is HistoryArticle -> article.description
    }
    return listHeading(displayTitle(capabilities), body, capabilities)?.text.orEmpty()
}

/**
 * Right rail at ≥1180dp: real recommended topics, then 推荐关注 only when a source really
 * declares `SourceCapabilities.supportsChannelFollow` and its catalog yields a channel the
 * reader does not follow yet.
 *
 * The 推荐关注 section is omitted — not emptied — when no such source/channel exists. Rows are
 * real channels with their own topic counts; nothing here invents a suggestion or a follower
 * number, and following still happens on the Channels page (the real write surface).
 */
@Composable
internal fun HomeRail(
    topics: List<HomeTopic>,
    suggestions: List<Channel>,
    onOpenTopic: ((Topic) -> Unit)?,
    onOpenChannel: ((Channel) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(
            start = spacing.s20,
            end = spacing.s20,
            top = spacing.s24,
            bottom = spacing.s24,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        item {
            BasicText("推荐话题", style = typography.heading.copy(color = colors.ink))
        }
        if (topics.isEmpty()) {
            item {
                BasicText(
                    text = "来源没有返回推荐话题。",
                    style = typography.meta.copy(color = colors.inkMuted),
                )
            }
        } else {
            items(
                count = topics.size,
                key = { index ->
                    val topic = topics[index].topic
                    "rail:${topic.sourceId}:${topic.id}"
                },
            ) { index ->
                val row = topics[index]
                val topic = row.topic
                ThreadRow(
                    title = row.title,
                    meta = buildString {
                        // No portrait → the hash is the only place this row can name its author.
                        if (!row.showAuthorAvatar && row.authorName.isNotBlank()) {
                            append(row.authorName).append(" · ")
                        }
                        append(topic.sourceName)
                        if (topic.commentCountKnown) append(" · ${topic.commentCount} 回复")
                    },
                    leading = {
                        if (row.showAuthorAvatar) {
                            ThreadAvatar(
                                name = row.authorName,
                                size = 28.dp,
                                url = row.authorAvatarUrl,
                            )
                        } else {
                            // No portrait from this source; keep the title's left edge stable.
                            Spacer(Modifier.size(28.dp))
                        }
                    },
                    onClick = onOpenTopic?.let { open -> { open(topic) } },
                )
            }
        }
        if (suggestions.isNotEmpty()) {
            item {
                BasicText(
                    "推荐关注",
                    style = typography.heading.copy(color = colors.ink),
                    modifier = Modifier.padding(top = spacing.s20),
                )
            }
            items(
                count = suggestions.size,
                key = { index ->
                    val channel = suggestions[index]
                    "suggestion:${channel.sourceId}:${channel.id}"
                },
            ) { index ->
                val channel = suggestions[index]
                ThreadRow(
                    title = channel.displayName?.takeIf { it.isNotBlank() } ?: channel.name,
                    meta = buildString {
                        append(channel.sourceName)
                        channel.topicCount?.let { append(" · $it 主题") }
                    },
                    leading = {
                        ThreadAvatar(
                            name = channel.name,
                            size = 28.dp,
                            // `Channel` has no avatar; its own artwork is `logoUrl`.
                            url = channel.logoUrl,
                        )
                    },
                    onClick = onOpenChannel?.let { open -> { open(channel) } },
                )
            }
        }
    }
}
