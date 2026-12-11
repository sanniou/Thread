package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.bookmark.BookmarkEntry
import ai.saniou.thread.domain.model.bookmark.BookmarkableType
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.UserActionItem
import ai.saniou.thread.feature.format.compactCountLabel
import ai.saniou.thread.feature.format.relativeTimeLabel
import ai.saniou.thread.feature.wiring.ListHeading
import ai.saniou.thread.feature.wiring.displayTitle
import ai.saniou.thread.feature.wiring.listHeading
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow

/** Title, one-line excerpt, meta — the same three-line rhythm as the search rows. */
@Composable
internal fun ProfileRow(
    title: String,
    excerpt: String?,
    meta: String,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(if (hovered) colors.surfaceSunken else colors.surface.copy(alpha = 0f))
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = density.rowPaddingHorizontal, vertical = spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (title.isNotBlank()) {
            BasicText(
                text = title,
                style = typography.bodyStrong.copy(color = colors.ink),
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
        BasicText(
            text = meta,
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun topicMeta(topic: Topic, sourceName: String, nowMs: Long): String = metaLine(
    sourceName,
    if (topic.commentCountKnown) "${compactCountLabel(topic.commentCount)} 回复" else null,
    relativeTimeLabel(nowMs, topic.createdAt.toEpochMilliseconds()),
)

internal fun replyMeta(reply: Comment, sourceName: String, nowMs: Long): String = metaLine(
    sourceName,
    "回复",
    relativeTimeLabel(nowMs, reply.createdAt.toEpochMilliseconds()),
)

internal fun replyTitle(reply: Comment): String =
    if (reply.floor > 0) "回复 #${reply.floor}" else "（回复）"

/**
 * A profile topic's title line.
 *
 * An NMB 无标题 sentinel prints one plain body line instead; when both title and body are
 * blank the row omits the line. A genuinely blank non-sentinel title keeps （无标题）.
 */
internal fun profileTopicHeading(
    topic: Topic,
    capabilities: SourceCapabilities,
): ListHeading? = listHeading(
    topic.title,
    topic.summary?.takeIf { it.isNotBlank() } ?: topic.content,
    capabilities,
)

internal fun profileTopicTitle(topic: Topic, capabilities: SourceCapabilities): String =
    profileTopicHeading(topic, capabilities)?.text.orEmpty()

/**
 * A profile reply's title: a sentinel title falls through to the floor's own reference.
 *
 * A岛 replies carry no ordinal floor, so [replyTitle] keeps its （回复） fallback instead
 * of inventing `#0`.
 */
internal fun profileReplyTitle(reply: Comment, capabilities: SourceCapabilities): String =
    reply.title.displayTitle(capabilities).ifBlank { replyTitle(reply) }

internal fun bookmarkTitle(entry: BookmarkEntry): String =
    entry.title?.takeIf { it.isNotBlank() }
        ?: entry.name?.takeIf { it.isNotBlank() }
        ?: "（收藏）"

internal fun bookmarkMeta(entry: BookmarkEntry, sourceName: String, nowMs: Long): String {
    val kind = when (entry.type) {
        BookmarkableType.TOPIC -> "主题"
        BookmarkableType.POST -> "回复"
        BookmarkableType.CHAT_MESSAGE -> "聊天"
    }
    val time = entry.createdAt?.let {
        relativeTimeLabel(nowMs, it.toEpochMilliseconds())
    }
    return metaLine(sourceName, kind, time)
}

/**
 * One activity-stream row (`/user_actions.json`).
 *
 * [UserActionItem.actionLabel] is the server's own word for the action and is printed as-is;
 * the connector's opaque `kind` id is never used, because it would need a translation table
 * that could drift from the payload.
 */
internal fun actionTitle(action: UserActionItem): String =
    action.title.takeIf { it.isNotBlank() }
        ?: if (action.postNumber > 0) "回复 #${action.postNumber}" else "（动态）"

internal fun actionMeta(action: UserActionItem, sourceName: String, nowMs: Long): String = metaLine(
    sourceName,
    action.actionLabel?.takeIf { it.isNotBlank() },
    relativeTimeLabel(nowMs, action.createdAt.toEpochMilliseconds()),
)

internal fun metaLine(vararg parts: String?): String =
    parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" · ")

/** Server payloads are markup; a list excerpt is plain text with tags collapsed. */
internal fun String.plainExcerpt(limit: Int = 160): String {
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
