package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.forum.SavedPostDraft
import ai.saniou.thread.domain.model.history.HistoryArticle
import ai.saniou.thread.domain.model.history.HistoryItem
import ai.saniou.thread.feature.library.LibraryItem
import ai.saniou.thread.domain.model.history.HistoryPost
import ai.saniou.thread.domain.model.history.HistoryReply
import ai.saniou.thread.domain.model.readlater.ReadLaterItem
import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.wiring.ListHeading
import ai.saniou.thread.feature.wiring.displayTitle
import ai.saniou.thread.feature.wiring.listHeading
import ai.saniou.thread.feature.wiring.sourceIdOrEmpty
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val thumbWidth = 56.dp
private val thumbHeight = 40.dp

/**
 * One history row: optional 56×40 thumbnail, title, source display name, one-line
 * excerpt, and a right column with the relative time plus the stored position.
 *
 * [sourceLabel] is the host's user-facing name for a source id. The stored
 * `sourceName` on a forum topic is the source id (the mapper writes it that way),
 * so it is never printed; when the host supplies no label the whole source line is
 * omitted rather than exposing an identifier. An article keeps its own reader
 * feed name, which is already a display name.
 */
@Composable
internal fun HistoryLibraryRow(
    item: HistoryItem,
    capabilities: SourceCapabilities,
    sourceLabel: (String) -> String?,
    nowMs: Long,
    onClick: (() -> Unit)?,
) {
    val sourceId = item.sourceIdOrEmpty()
    val article = item as? HistoryArticle
    val sourceName = sourceLabel(sourceId)
        ?: article?.let { entry ->
            entry.sourceName.takeIf {
                it.isNotBlank() && it != entry.article.feedSourceId
            }
        }
    val body = historyBody(item)
    val excerpt = body.plainExcerpt().takeIf { it.isNotBlank() }
    val heading = historyHeading(item, capabilities)
    val thumbnail = when (item) {
        is HistoryPost -> item.post.images.firstOrNull()?.let { image ->
            image.thumbnailUrl.takeIf { it.isNotBlank() } ?: image.originalUrl
        }

        is HistoryArticle -> item.article.imageUrl?.takeIf { it.isNotBlank() }
        is HistoryReply -> null
    }
    val progress = when (item) {
        is HistoryPost -> item.position?.takeIf { it > 0 }?.let { position ->
            val comments = item.post.commentCount
            if (item.post.commentCountKnown && comments > 0) {
                "$position/$comments"
            } else {
                "第 $position 楼"
            }
        }

        is HistoryReply -> item.floor?.takeIf { it > 0 }?.let { floor -> "第 $floor 楼" }
        is HistoryArticle -> null
    }
    LibraryContentRow(
        title = heading?.text.orEmpty(),
        sourceName = sourceName,
        excerpt = if (heading?.fromBody == true) null else excerpt,
        timeLabel = relativeTimeLabel(nowMs, item.accessTime.toEpochMilliseconds()),
        progressLabel = progress,
        thumbnailUrl = thumbnail,
        onClick = onClick,
    )
}

/** Source id a bookmark points at: the quote's `<sourceId>.<Type>` prefix, else null. */
internal val LibraryItem.bookmarkSourceId: String?
    get() = when (val b = bookmark) {
        is ai.saniou.thread.domain.model.bookmark.Bookmark.Quote ->
            b.sourceType.substringBeforeLast('.').takeIf { it.isNotBlank() && it != b.sourceType }
        else -> null
    }

/**
 * One real bookmark row (`BookmarkRepository`): title/snippet, source display name,
 * save time, and any local tag names the row carries. A floor bookmark shows its stored
 * floor so the row says where it points.
 */
@Composable
internal fun BookmarkLibraryRow(
    item: LibraryItem,
    sourceLabel: (String) -> String?,
    nowMs: Long,
    onClick: (() -> Unit)?,
) {
    val progress = item.floor?.takeIf { it > 0 }?.let { "第 $it 楼" }
        ?: item.postLabel?.takeIf { it.isNotBlank() }
    val excerpt = item.snippet.plainExcerpt().takeIf { it.isNotBlank() }
    LibraryContentRow(
        title = item.title,
        sourceName = item.bookmarkSourceId?.let { sourceLabel(it) },
        excerpt = excerpt,
        timeLabel = relativeTimeLabel(nowMs, item.bookmark.createdAt.toEpochMilliseconds()),
        progressLabel = progress,
        thumbnailUrl = null,
        onClick = onClick,
    )
}

/**
 * One read-later row. The stored pointer carries no thumbnail and no reading
 * position, so the row renders only what the row really stores: title, source
 * display name, excerpt and save time.
 */
@Composable
internal fun ReadLaterLibraryRow(
    item: ReadLaterItem,
    sourceLabel: (String) -> String?,
    nowMs: Long,
    onClick: (() -> Unit)? = null,
) {
    val heading = listHeading(
        title = item.title,
        body = item.excerpt,
        usesPlaceholderSentinels = item.sourceId == SourceType.NMB.value,
    )
    LibraryContentRow(
        // Rows saved before the projection fix can still carry NMB's 无标题 sentinel.
        title = heading?.text.orEmpty(),
        sourceName = sourceLabel(item.sourceId),
        excerpt = if (heading?.fromBody == true) {
            null
        } else {
            item.excerpt?.plainExcerpt()?.takeIf { it.isNotBlank() }
        },
        timeLabel = relativeTimeLabel(nowMs, item.createdAt.toEpochMilliseconds()),
        progressLabel = null,
        thumbnailUrl = null,
        onClick = onClick,
    )
}

/**
 * One saved draft: title/excerpt, the last edit time, and the two real actions the
 * host chose to supply — resume and delete. Each action is hidden when its callback
 * is absent, so the row never offers a button that cannot write.
 */
@Composable
internal fun DraftLibraryRow(
    draft: SavedPostDraft,
    nowMs: Long,
    onResume: ((SavedPostDraft) -> Unit)?,
    onRequestDelete: ((SavedPostDraft) -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val title = draft.draft.title?.takeIf { it.isNotBlank() }
        ?: draft.draft.content.lineSequence().firstOrNull()?.take(40)?.takeIf { it.isNotBlank() }
        ?: "未命名草稿"
    val excerpt = draft.draft.content.plainExcerpt().takeIf { it.isNotBlank() }
    val time = relativeTimeLabel(nowMs, draft.updatedAtEpochMillis)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = density.rowPaddingHorizontal,
                vertical = spacing.s8,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = title,
                style = typography.listTitle.copy(color = colors.ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (excerpt != null) {
                BasicText(
                    text = excerpt,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(spacing.s4),
        ) {
            BasicText(
                text = time,
                style = typography.label.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            if (onResume != null || onRequestDelete != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.s4)) {
                    if (onResume != null) {
                        ThreadButton(
                            text = "继续编辑",
                            onClick = { onResume(draft) },
                            variant = ThreadButtonVariant.Secondary,
                            size = ThreadButtonSize.Small,
                        )
                    }
                    if (onRequestDelete != null) {
                        ThreadButton(
                            text = "删除",
                            onClick = { onRequestDelete(draft) },
                            variant = ThreadButtonVariant.Ghost,
                            size = ThreadButtonSize.Small,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared geometry for history and read-later rows.
 *
 * The whole row is the hit target only when an [onClick] exists; otherwise it is a
 * static row (hover is disabled too) instead of a button that does nothing.
 */
@Composable
private fun LibraryContentRow(
    title: String,
    sourceName: String?,
    excerpt: String?,
    timeLabel: String,
    progressLabel: String?,
    thumbnailUrl: String?,
    onClick: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered(enabled = onClick != null)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(if (hovered) colors.surfaceSunken else colors.surface.copy(alpha = 0f))
            .hoverable(interactionSource = interaction, enabled = onClick != null)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(
                horizontal = density.rowPaddingHorizontal,
                vertical = spacing.s8,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (thumbnailUrl != null) {
            ThreadRemoteImage(
                url = thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(width = thumbWidth, height = thumbHeight)
                    .clip(RoundedCornerShape(ThreadTheme.radius.sm)),
                contentScale = ContentScale.Crop,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            if (title.isNotBlank()) {
                BasicText(
                    text = title,
                    style = typography.listTitle.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (sourceName != null) {
                BasicText(
                    text = sourceName,
                    style = typography.label.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (excerpt != null) {
                BasicText(
                    text = excerpt,
                    style = typography.meta.copy(color = colors.inkSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = timeLabel,
                style = typography.label.copy(color = colors.inkMuted),
                maxLines = 1,
            )
            if (progressLabel != null) {
                BasicText(
                    text = progressLabel,
                    style = typography.tabular(typography.label).copy(color = colors.inkMuted),
                    maxLines = 1,
                )
            }
        }
    }
}

private fun historyBody(item: HistoryItem): String = when (item) {
    is HistoryPost -> item.post.summary?.takeIf { it.isNotBlank() } ?: item.post.content
    is HistoryArticle -> item.article.description
    is HistoryReply -> item.excerpt
}

private fun historyHeading(
    item: HistoryItem,
    capabilities: SourceCapabilities,
): ListHeading? {
    val normalized = item.displayTitle(capabilities)
    // Replies keep their own honest （回复） copy for a genuinely blank legacy title; an
    // NMB sentinel is handled by listHeading, which prints the reply body instead.
    if (item is HistoryReply && normalized.isBlank() && !capabilities.usesPlaceholderSentinels) {
        return ListHeading("（回复）", fromBody = false)
    }
    return listHeading(normalized, historyBody(item), capabilities)
}

/** Markup payloads are reduced to one readable line, never rendered as tags. */
private fun String.plainExcerpt(limit: Int = 160): String {
    val text = replace(Regex("<[^>]*>"), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("\\s+"), " ")
        .trim()
    return if (text.length <= limit) text else text.take(limit).trimEnd() + "…"
}
