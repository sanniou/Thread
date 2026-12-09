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

@Composable
internal fun SocialDetailAuthor(post: SocialPost) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThreadAvatar(
            name = post.authorName,
            size = ThreadAvatarSize.Lg,
            source = ThreadSource.Social,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = post.authorName,
                    style = typography.sectionTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (post.verified) {
                    ThreadBadge(text = "认证", tone = ThreadBadgeTone.Accent)
                }
                if (post.repostOfId != null) {
                    ThreadBadge(text = "转帖", tone = ThreadBadgeTone.Neutral)
                }
            }
            Text(
                text = listOfNotNull(post.authorHandle, post.sourceName).joinToString(" · "),
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${post.absoluteTimeLabel} · ${post.timeLabel}",
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun SocialDetailBody(
    post: SocialPost,
    onEvent: (SocialDetailEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    var revealed by remember(post.id) { mutableStateOf(false) }
    val warning = post.contentWarning

    if (warning != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadBadge(text = "内容警告", tone = ThreadBadgeTone.Warn)
            Text(
                text = warning,
                style = typography.uiBody,
                color = colors.warn,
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
        SocialBody(item = post, modifier = Modifier.fillMaxWidth())
        val images = post.media.filter { it.kind == SocialMediaKind.IMAGE || it.previewUrl != null }
        images.take(4).forEach { media ->
            ThreadImage(
                url = media.previewUrl ?: media.url,
                contentDescription = media.altText ?: "动态图片",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 360.dp)
                    .clip(RoundedCornerShape(ThreadTheme.radii.md)),
            )
        }
        if (post.canOpenOriginal) {
            ThreadButton(
                onClick = { onEvent(SocialDetailEvent.OpenOriginal) },
                text = "在浏览器中打开原帖",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun SocialDetailInteractions(
    post: SocialPost,
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        post.actions.forEach { interaction ->
            val active = post.active(interaction)
            val pending = state.isPending(interaction)
            ThreadButton(
                onClick = { onEvent(SocialDetailEvent.ToggleInteraction(interaction)) },
                text = interactionGlyph(interaction, active) + " " +
                    interactionLabel(interaction) +
                    countSuffix(post.count(interaction)),
                variant = if (active) ThreadButtonVariant.Secondary else ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = pending,
                enabled = !state.isPending,
                contentDescription = interactionContentDescription(
                    interaction = interaction,
                    active = active,
                    count = post.count(interaction),
                ),
            )
        }
        if (post.replyCount > 0) {
            Text(
                text = "回复 ${compactCountLabel(post.replyCount)}",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        // Reply is not a toggle: it opens the dock bound to this post's id. It only
        // renders when the source's connector can really publish.
        if (state.replySupported) {
            ThreadButton(
                onClick = { onEvent(SocialDetailEvent.ComposeReply(post.id, post.authorName)) },
                text = "↩ 回复",
                modifier = Modifier.testTag(socialReplyActionTag(post.id)),
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                contentDescription = "回复这条动态",
            )
        }
    }
}

/** Test tag of the replies block inside the social reading pane. */
@Composable
internal fun SocialDetailParents(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s3)) {
        Text(
            text = "回复给",
            style = typography.label,
            color = colors.ink,
        )
        state.parents.forEach { parent ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(ThreadTheme.radii.sm))
                    .background(colors.surfaceSunken)
                    .padding(spacing.s3),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = parent.authorName,
                    size = ThreadAvatarSize.Sm,
                    source = ThreadSource.Social,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.s2)) {
                        Text(
                            text = parent.authorName,
                            style = typography.label,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = parent.timeLabel,
                            style = typography.micro,
                            color = colors.inkMuted,
                        )
                    }
                    Text(
                        text = parent.bodyText.ifBlank { "（无正文）" },
                        style = typography.meta,
                        color = colors.inkSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.OpenParent(parent.id)) },
                    text = "查看",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

@Composable
internal fun SocialDetailMissing(
    state: SocialDetailState,
    onEvent: (SocialDetailEvent) -> Unit,
) {
    ThreadEmptyState(
        reason = ThreadEmptyReason.NoContent,
        title = "本地没有这条动态",
        body = "该动态不在本地缓存中；刷新时间线后再试。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(SocialDetailEvent.Retry) },
                text = "重试",
                size = ThreadButtonSize.Compact,
            )
        },
        secondaryAction = if (state.canOpenOriginal) {
            {
                ThreadButton(
                    onClick = { onEvent(SocialDetailEvent.OpenOriginal) },
                    text = "打开原帖",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun countSuffix(count: Long): String = if (count > 0) " ${count}" else ""

private fun interactionContentDescription(
    interaction: SocialInteraction,
    active: Boolean,
    count: Long,
): String {
    val label = interactionLabel(interaction)
    val prefix = if (active) "取消" else ""
    return if (count > 0) "$prefix$label，$count 次" else "$prefix$label"
}
