package ai.saniou.thread.v3.pages.feed

import ai.saniou.coreui.v3.primitives.V3Avatar
import ai.saniou.coreui.v3.primitives.v3Hovered
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
import ai.saniou.thread.v2.feed.FeedItemV2
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
 * One feed row of contract §4/§7.1.
 *
 * 28dp initials avatar, `bodyStrong` title (two lines), `meta` excerpt (two lines) and the meta
 * line `channel · time · N 回复`. A count the read did not carry is never printed as `0 回复`;
 * the row shows the source's own `hotLabel` instead. The unread dot and the saved star come
 * straight from the payload.
 *
 * Selection is the `accentSoft` fill plus a 2dp accent bar; the keyboard cursor is the same
 * fill in `selection` plus a 2dp accent ring, so a focused row is visible without pretending to
 * be open. Hover is the 80ms `surfaceSunken` fade of contract §5.
 */
@Composable
internal fun V3FeedRow(
    item: FeedItemV2,
    selected: Boolean,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val spacing = ThreadV3Theme.spacing
    val density = ThreadV3Theme.density
    val motion = ThreadV3Theme.motion
    val radii = ThreadV3Theme.radius
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.v3Hovered()
    val background by animateColorAsState(
        targetValue = when {
            selected -> colors.accentSoft
            focused -> colors.selection
            hovered -> colors.surfaceSunken
            else -> Color.Transparent
        },
        animationSpec = motion.tweenSpec(motion.feedbackMs, motion.easeOut),
        label = "v3-feed-row-background",
    )
    val accent = colors.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = density.rowHeight)
            .testTag(V3FeedTestTags.row(item.id))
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
            .padding(
                start = spacing.s16,
                end = spacing.s12,
                top = spacing.s8,
                bottom = spacing.s8,
            )
            .semantics { if (selected) this.selected = true },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        // Fixed leading gutter: the dot never shifts a row when read state flips.
        Box(
            modifier = Modifier
                .padding(top = spacing.s6)
                .size(ThreadV3Layout.unreadDot),
        ) {
            if (item.unread) {
                Box(
                    modifier = Modifier
                        .size(ThreadV3Layout.unreadDot)
                        .clip(CircleShape)
                        .background(colors.unread)
                        .semantics { contentDescription = "未读" },
                )
            }
        }
        V3Avatar(
            name = item.authorName,
            size = ThreadV3Layout.avatarSmall,
            contentDescription = item.authorName.takeIf { it.isNotBlank() }?.let { "作者 $it" },
            modifier = Modifier.padding(top = spacing.s2),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = item.title,
                style = typography.bodyStrong.copy(
                    // Unread rows keep full ink; a read row steps down, the dot is the badge.
                    color = if (item.unread) colors.ink else colors.inkSecondary,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.excerpt.isNotBlank()) {
                BasicText(
                    text = item.excerpt,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = feedRowMetaV3(item)
            if (meta.isNotBlank()) {
                BasicText(
                    text = meta,
                    style = typography.meta.copy(
                        color = colors.inkMuted,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = spacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        ) {
            if (item.saved) {
                BasicText(
                    text = "★",
                    style = typography.bodyStrong.copy(color = colors.accent),
                    modifier = Modifier.semantics { contentDescription = "已收藏" },
                )
            }
        }
    }
}

/**
 * `channel · time · N 回复`, with the reply count replaced by the source's own heat label when
 * the read did not carry a count (trend rows). Never a computed or placeholder number.
 */
internal fun feedRowMetaV3(item: FeedItemV2): String = listOfNotNull(
    item.channelName.takeIf { it.isNotBlank() },
    item.timeLabel.takeIf { it.isNotBlank() },
    if (item.replyCountKnown) {
        "${item.replyCount} 回复"
    } else {
        item.hotLabel?.takeIf { it.isNotBlank() }
    },
).joinToString(" · ")
