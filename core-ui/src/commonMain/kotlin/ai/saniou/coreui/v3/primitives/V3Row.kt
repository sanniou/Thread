package ai.saniou.coreui.v3.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v3.tokens.ThreadV3ColorScheme
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/** The five semantic row templates of contract §4. */
enum class V3RowVariant { Thread, Channel, Notification, Setting, Member }

/**
 * One row, five templates.
 *
 * All variants share the density row height (64 comfortable / 52 compact), 16dp
 * horizontal padding and a 12dp icon gap. Titles are one line with ellipsis and
 * metadata is one line. Trailing actions are the caller's slot; product pages must
 * put anything past the third action behind [V3RowOverflowButton].
 *
 * [selected] paints `selection` (ink keeps 4.5:1 on it); hover paints
 * `surfaceSunken`; a row is never expressed as a card.
 */
@Composable
fun V3Row(
    title: String,
    modifier: Modifier = Modifier,
    variant: V3RowVariant = V3RowVariant.Thread,
    meta: String? = null,
    description: String? = null,
    unread: Boolean = false,
    selected: Boolean = false,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val radii = ThreadV3Theme.radius
    val spacing = ThreadV3Theme.spacing
    val density = ThreadV3Theme.density
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.v3Hovered(enabled)
    val background = when {
        selected -> colors.selection
        hovered && enabled && onClick != null -> colors.surfaceSunken
        else -> colors.surface.copy(alpha = 0f)
    }
    val titleColor = when {
        !enabled -> colors.inkDisabled
        variant == V3RowVariant.Notification && !unread -> colors.inkSecondary
        else -> colors.ink
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = density.rowHeight)
            .clip(RoundedCornerShape(radii.sm))
            .background(background)
            .hoverable(interactionSource = interaction, enabled = enabled && onClick != null)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = density.rowPaddingHorizontal)
            .semantics {
                if (!enabled) disabled()
                if (selected) this.selected = true
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(density.rowIconGap),
    ) {
        if (leading != null) {
            leading()
        } else {
            V3DefaultLeading(
                variant = variant,
                unread = unread,
                title = title,
                enabled = enabled,
                colors = colors,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            BasicText(
                text = title,
                style = when (variant) {
                    V3RowVariant.Notification -> typography.body
                    V3RowVariant.Setting -> typography.bodyStrong
                    else -> typography.bodyStrong
                }.copy(color = titleColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subline = description ?: meta
            if (subline != null) {
                BasicText(
                    text = subline,
                    style = typography.meta.copy(
                        color = if (enabled) colors.inkMuted else colors.inkDisabled,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
                content = trailing,
            )
        }
    }
}

/**
 * The leading affordance each template gets for free: unread dot, channel glyph,
 * notification dot, or a member initials avatar. A caller-supplied [leading] slot
 * replaces it entirely.
 */
@Composable
private fun V3DefaultLeading(
    variant: V3RowVariant,
    unread: Boolean,
    title: String,
    enabled: Boolean,
    colors: ThreadV3ColorScheme,
) {
    when (variant) {
        V3RowVariant.Thread, V3RowVariant.Notification -> Box(
            modifier = Modifier.size(ThreadV3Layout.unreadDot),
        ) {
            if (unread) {
                Box(
                    Modifier
                        .size(ThreadV3Layout.unreadDot)
                        .clip(CircleShape)
                        .background(if (enabled) colors.unread else colors.inkDisabled),
                )
            }
        }
        V3RowVariant.Channel -> Box(
            modifier = Modifier
                .size(ThreadV3Layout.rowAvatar)
                .clip(RoundedCornerShape(ThreadV3Theme.radius.sm))
                .background(colors.surfaceSunken)
                .border(1.dp, colors.hairline, RoundedCornerShape(ThreadV3Theme.radius.sm)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = "#",
                style = ThreadV3Theme.typography.label.copy(color = colors.inkSecondary),
            )
        }
        V3RowVariant.Member -> Box(
            modifier = Modifier
                .size(ThreadV3Layout.rowAvatar)
                .clip(CircleShape)
                .background(colors.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = title.take(1).uppercase(),
                style = ThreadV3Theme.typography.label.copy(color = colors.accent),
            )
        }
        V3RowVariant.Setting -> Unit
    }
}

/**
 * `⋯` overflow action for rows with more than three trailing actions. It is a
 * normal [V3IconButton], so it keeps the 44dp target and an accessible name.
 */
@Composable
fun V3RowOverflowButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "More actions",
) {
    val typography = ThreadV3Theme.typography
    val colors = ThreadV3Theme.colors
    V3IconButton(
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        variant = V3IconButtonVariant.Plain,
        size = V3IconButtonSize.Small,
    ) {
        BasicText(
            text = "⋯",
            style = typography.bodyStrong.copy(color = colors.inkSecondary),
        )
    }
}
