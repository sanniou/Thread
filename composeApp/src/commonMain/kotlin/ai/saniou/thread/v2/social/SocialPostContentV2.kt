package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadAvatar
import ai.saniou.coreui.v2.primitives.ThreadAvatarSizeV2
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.v2.format.compactCountLabelV2
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tag of the social post reading pane. */

@Composable
internal fun SocialDetailAuthorV2(post: SocialPostV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ThreadAvatar(
            name = post.authorName,
            size = ThreadAvatarSizeV2.Lg,
            source = ThreadSourceV2.Social,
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
internal fun SocialDetailBodyV2(
    post: SocialPostV2,
    onEvent: (SocialDetailEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
        SocialBodyV2(item = post, modifier = Modifier.fillMaxWidth())
        val images = post.media.filter { it.kind == SocialMediaKind.IMAGE || it.previewUrl != null }
        images.take(4).forEach { media ->
            ThreadImageV2(
                url = media.previewUrl ?: media.url,
                contentDescription = media.altText ?: "动态图片",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 360.dp)
                    .clip(RoundedCornerShape(ThreadThemeV2.radii.md)),
            )
        }
        if (post.canOpenOriginal) {
            ThreadButton(
                onClick = { onEvent(SocialDetailEventV2.OpenOriginal) },
                text = "在浏览器中打开原帖",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun SocialDetailInteractionsV2(
    post: SocialPostV2,
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        post.actions.forEach { interaction ->
            val active = post.active(interaction)
            val pending = state.isPending(interaction)
            ThreadButton(
                onClick = { onEvent(SocialDetailEventV2.ToggleInteraction(interaction)) },
                text = interactionGlyphV2(interaction, active) + " " +
                    interactionLabelV2(interaction) +
                    countSuffixV2(post.count(interaction)),
                variant = if (active) ThreadButtonVariant.Secondary else ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = pending,
                enabled = !state.isPending,
                contentDescription = interactionContentDescriptionV2(
                    interaction = interaction,
                    active = active,
                    count = post.count(interaction),
                ),
            )
        }
        if (post.replyCount > 0) {
            Text(
                text = "回复 ${compactCountLabelV2(post.replyCount)}",
                style = typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun SocialDetailRepliesNoteV2(
    post: SocialPostV2,
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        Text(
            text = "回复",
            style = typography.label,
            color = colors.ink,
        )
        Text(
            text = if (post.replyCount > 0) {
                "该动态有 ${post.replyCount} 条回复；回复列表需要原站接口，当前只显示已缓存的正文。"
            } else {
                "这条动态还没有回复。"
            },
            style = typography.meta,
            color = colors.inkMuted,
        )
        if (state.canOpenOriginal) {
            ThreadButton(
                onClick = { onEvent(SocialDetailEventV2.OpenOriginal) },
                text = "在原站查看回复",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

@Composable
internal fun SocialDetailParentsV2(
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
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
                    .clip(RoundedCornerShape(ThreadThemeV2.radii.sm))
                    .background(colors.surfaceSunken)
                    .padding(spacing.s3),
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                ThreadAvatar(
                    name = parent.authorName,
                    size = ThreadAvatarSizeV2.Sm,
                    source = ThreadSourceV2.Social,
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
                    onClick = { onEvent(SocialDetailEventV2.OpenParent(parent.id)) },
                    text = "查看",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
    }
}

@Composable
internal fun SocialDetailMissingV2(
    state: SocialDetailStateV2,
    onEvent: (SocialDetailEventV2) -> Unit,
) {
    ThreadEmptyState(
        reason = ThreadEmptyReasonV2.NoContent,
        title = "本地没有这条动态",
        body = "该动态不在本地缓存中；刷新时间线后再试。",
        primaryAction = {
            ThreadButton(
                onClick = { onEvent(SocialDetailEventV2.Retry) },
                text = "重试",
                size = ThreadButtonSize.Compact,
            )
        },
        secondaryAction = if (state.canOpenOriginal) {
            {
                ThreadButton(
                    onClick = { onEvent(SocialDetailEventV2.OpenOriginal) },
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

private fun countSuffixV2(count: Long): String = if (count > 0) " ${count}" else ""

private fun interactionContentDescriptionV2(
    interaction: SocialInteraction,
    active: Boolean,
    count: Long,
): String {
    val label = interactionLabelV2(interaction)
    val prefix = if (active) "取消" else ""
    return if (count > 0) "$prefix$label，$count 次" else "$prefix$label"
}

/** Spacer kept so the detail never renders an empty trailing row. */
@Composable
internal fun SocialDetailSpacerV2() {
    Spacer(Modifier.width(0.dp))
}
