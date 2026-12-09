package ai.saniou.thread.feature.social

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp


const val SOCIAL_DETAIL_REPLIES_TAG = "thread-social-detail-replies"

/** Retry affordance of a failed conversation read. */
const val SOCIAL_REPLIES_RETRY_TAG = "thread-social-replies-retry"

/** Test tag of one reply row. */
fun socialReplyRowTag(id: String): String = "thread-social-reply-$id"

/** Test tag of the "this list is shorter than the server count" row. */
const val SOCIAL_REPLIES_TRUNCATED_TAG = "thread-social-replies-truncated"

/** Test tag of the 打开原帖 action inside that row. */
const val SOCIAL_REPLIES_OPEN_ORIGINAL_TAG = "thread-social-replies-open-original"

@Composable
internal fun SocialDetailReplies(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val post = state.post ?: return
    val error = state.repliesError

    Column(
        modifier = Modifier.fillMaxWidth().testTag(SOCIAL_DETAIL_REPLIES_TAG),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Text(text = "回复", style = typography.label, color = colors.ink)
            if (state.isLoadingReplies) ThreadSpinner(size = 12.dp)
            Spacer(Modifier.weight(1f))
            // The server's reply count is a metric, never the length of this list.
            if (post.replyCount > 0) {
                Text(
                    text = "原站计 ${compactCountLabel(post.replyCount)}",
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
        }
        if (error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = error,
                    style = typography.meta,
                    color = colors.warn,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.RetryReplies) },
                    text = "重试",
                    modifier = Modifier.testTag(SOCIAL_REPLIES_RETRY_TAG),
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    contentDescription = "重试加载回复",
                )
            }
        }
        when {
            state.replies.isNotEmpty() -> state.replies.forEach { reply ->
                SocialReplyRow(
                    reply = reply,
                    onEvent = onEvent,
                    replySupported = state.replySupported,
                )
            }

            state.isLoadingReplies && error == null -> Text(
                text = "正在读取回复…",
                style = typography.meta,
                color = colors.inkMuted,
            )

            error == null -> Text(
                text = "这条动态还没有回复。",
                style = typography.meta,
                color = colors.inkMuted,
            )
        }
        // The server's count can exceed what this pane lists: ActivityPub has no
        // descendant paging endpoint, so the only honest answer is to say so and
        // offer the original post. The section never looks complete when it is not.
        if (state.repliesAreTruncated) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(SOCIAL_REPLIES_TRUNCATED_TAG)
                    .clip(RoundedCornerShape(ThreadTheme.radii.sm))
                    .background(colors.surfaceSunken)
                    .padding(spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Text(
                    text = "这里只列出 ${state.replies.size} 条，原站还有 " +
                        "${compactCountLabel(state.missingReplyCount)} 条回复未显示",
                    style = typography.meta,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                if (state.canOpenOriginal) {
                    ThreadButton(
                        onClick = { onEvent(SocialDetailEvent.OpenOriginal) },
                        text = "打开原帖",
                        modifier = Modifier.testTag(SOCIAL_REPLIES_OPEN_ORIGINAL_TAG),
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        contentDescription = "打开原帖查看全部回复",
                    )
                }
            }
        }
        // When the list is truncated the row above already offers 打开原帖; a second
        // identical action would only be noise.
        if (state.canOpenOriginal && !state.repliesAreTruncated) {
            ThreadButton(
                onClick = { onEvent(SocialDetailEvent.OpenOriginal) },
                text = "在原站查看回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

/**
 * One reply row: author, time, body and media from the real conversation read.
 * The row is the route to that reply's own social post, and a content warning
 * keeps the body and media hidden until the reader asks for them.
 */
@Composable
internal fun SocialReplyRow(
    reply: SocialPost,
    onEvent: (SocialDetailEvent) -> Unit,
    replySupported: Boolean = false,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val interaction = remember(reply.id) { MutableInteractionSource() }
    var revealed by remember(reply.id) { mutableStateOf(false) }
    val warning = reply.contentWarning
    val open = { onEvent(SocialDetailEvent.OpenReply(reply.id)) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(socialReplyRowTag(reply.id))
            .hoverable(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = open,
            )
            .clip(RoundedCornerShape(ThreadTheme.radii.sm))
            .background(colors.surfaceSunken)
            .padding(spacing.s3),
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadAvatar(
            name = reply.authorName,
            size = ThreadAvatarSize.Sm,
            source = ThreadSource.Social,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = reply.authorName,
                    style = typography.label,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                reply.authorHandle?.let { handle ->
                    Text(
                        text = handle,
                        style = typography.micro,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = reply.timeLabel,
                    style = typography.micro,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            if (warning != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    ThreadBadge(text = "内容警告", tone = ThreadBadgeTone.Warn)
                    Text(
                        text = warning,
                        style = typography.meta,
                        color = colors.warn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    ThreadButton(
                        onClick = { revealed = !revealed },
                        text = if (revealed) "隐藏" else "显示",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )
                }
            }
            if (warning == null || revealed) {
                Text(
                    text = reply.bodyText.ifBlank { "（无正文）" },
                    style = typography.meta,
                    color = colors.inkSecondary,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                reply.media.take(2).forEach { media ->
                    val image = media.previewUrl?.takeIf(String::isNotBlank) ?: media.url
                    ThreadImage(
                        url = image,
                        contentDescription = media.altText ?: "回复媒体",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 200.dp)
                            .clip(RoundedCornerShape(ThreadTheme.radii.sm)),
                    )
                }
                if (reply.media.size > 2) {
                    Text(
                        text = "媒体 ${reply.media.size} 项",
                        style = typography.micro,
                        color = colors.inkMuted,
                    )
                }
            }
            // Answering a reply answers that reply: the dock binds to this row's id,
            // not to the post the pane was opened with.
            if (replySupported) {
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.ComposeReply(reply.id, reply.authorName)) },
                    text = "↩ 回复",
                    modifier = Modifier.testTag(socialReplyActionTag(reply.id)),
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    contentDescription = "回复 ${reply.authorName}",
                )
            }
        }
        Text(
            text = "›",
            style = typography.label,
            color = colors.inkMuted,
        )
    }
}

