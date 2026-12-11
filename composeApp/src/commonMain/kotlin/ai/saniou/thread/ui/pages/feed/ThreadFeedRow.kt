package ai.saniou.thread.ui.pages.feed

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadDensity
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.feed.FeedItem
import ai.saniou.thread.feature.wiring.listHeading
import ai.saniou.thread.ui.pages.channels.UnreadDot
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/**
 * One feed row of the board's list: 28dp initials avatar, `bodyStrong` title (two lines,
 * one on the compact density) and exactly one meta line — `channel · time · N 回复` — with
 * the unread dot trailing that line. The excerpt lives in the reader, not in the row.
 *
 * A count the read did not carry is never printed as `0 回复`; the row shows the source's
 * own `hotLabel` instead. Selection is the `accentSoft` fill plus a 2dp accent bar; the
 * keyboard cursor is the `selection` fill plus a 2dp accent ring. Hover is the 80ms
 * `surfaceSunken` fade.
 */
@Composable
internal fun ThreadFeedRow(
    item: FeedItem,
    selected: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val density = ThreadTheme.density
    val motion = ThreadTheme.motion
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            focused -> colors.selection
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "thread-feed-row-background",
    )
    val accent = colors.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.rowHeight)
            .testTag(ThreadFeedTestTags.row(item.id))
            .background(background)
            .drawBehind {
                if (selected) {
                    drawRect(color = accent, size = Size(spacing.s2.toPx(), size.height))
                }
                if (focused) {
                    val stroke = spacing.s2.toPx()
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(radii.sm.toPx()),
                        style = Stroke(width = stroke),
                    )
                }
            }
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = spacing.s16, end = spacing.s12)
            .semantics { if (selected) this.selected = true },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        if (item.showAuthorAvatar) {
            ThreadAvatar(
                name = item.authorName,
                size = ThreadLayout.avatarSmall,
                url = item.authorAvatarUrl,
                contentDescription = item.authorName.takeIf { it.isNotBlank() }?.let { "作者 $it" },
            )
        } else {
            // No portrait from this source; keep the title's left edge aligned.
            Spacer(Modifier.size(ThreadLayout.avatarSmall))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            listHeading(item.title, item.excerpt, item.usesPlaceholderSentinels)?.let { heading ->
                BasicText(
                    text = heading.text,
                    style = typography.bodyStrong.copy(
                        // Unread rows keep full ink; a read row steps down, the dot is the badge.
                        color = if (item.unread) colors.ink else colors.inkSecondary,
                    ),
                    maxLines = if (density == ThreadDensity.Compact) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = feedRowMetaThread(item)
            if (meta.isNotBlank() || item.unread) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                ) {
                    if (meta.isNotBlank()) {
                        BasicText(
                            text = meta,
                            style = typography.meta.copy(
                                color = colors.inkMuted,
                                fontFeatureSettings = "tnum",
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    UnreadDot(visible = item.unread)
                }
            }
        }
        if (item.saved) {
            BasicText(
                text = "★",
                style = typography.bodyStrong.copy(color = colors.accent),
                modifier = Modifier.semantics { contentDescription = "已收藏" },
            )
        }
    }
}

/**
 * `channel · time · N 回复`, with the reply count replaced by the source's own heat label when
 * the read did not carry a count (trend rows). Never a computed or placeholder number.
 *
 * A row that paints no portrait (A岛/NMB) has no other place to name its author, so the
 * display identity leads the line; a portrait row keeps the author on the avatar only.
 */
internal fun feedRowMetaThread(item: FeedItem): String = listOfNotNull(
    item.authorName.takeIf { it.isNotBlank() && !item.showAuthorAvatar },
    item.channelName.takeIf { it.isNotBlank() },
    item.timeLabel.takeIf { it.isNotBlank() },
    if (item.replyCountKnown) {
        "${item.replyCount} 回复"
    } else {
        item.hotLabel?.takeIf { it.isNotBlank() }
    },
).joinToString(" · ")
