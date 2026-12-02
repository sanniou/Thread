package ai.saniou.forum.ui.components

import ai.saniou.coreui.foundation.spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.action_downvote
import thread.feature_forum.generated.resources.action_upvote

private val VotePillShape = RoundedCornerShape(50)

/**
 * Upvote action with an optional count.
 *
 * The pill is a single 44dp-tall click target; the label is exposed through
 * [Modifier.clickable]'s onClickLabel and the icon itself is decorative.
 */
@Composable
fun LikeButton(
    isLiked: Boolean,
    count: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant
    val label = stringResource(Res.string.action_upvote)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(VotePillShape)
            .background(
                if (isLiked) {
                    active.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                },
            )
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
    ) {
        Icon(
            imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = null,
            tint = if (isLiked) active else inactive,
            modifier = Modifier.size(spacing.xl),
        )
        if (count != null && count > 0) {
            Text(
                text = formatCompactCount(count),
                style = MaterialTheme.typography.labelMedium,
                color = if (isLiked) active else inactive,
            )
        }
    }
}

/** Downvote counterpart of [LikeButton]; same target size and semantics. */
@Composable
fun DislikeButton(
    count: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isSelected: Boolean = false,
) {
    val spacing = MaterialTheme.spacing
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val label = stringResource(Res.string.action_downvote)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(VotePillShape)
            .background(
                if (isSelected) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
                },
            )
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
    ) {
        Icon(
            imageVector = if (isSelected) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(spacing.xl),
        )
        if (count != null && count > 0) {
            Text(
                text = formatCompactCount(count),
                style = MaterialTheme.typography.labelMedium,
                color = color,
            )
        }
    }
}

private fun formatCompactCount(count: Long): String = when {
    count >= 10_000 -> "${count / 1000}k"
    count >= 1_000 -> {
        val whole = count / 1000
        val frac = (count % 1000) / 100
        if (frac == 0L) "${whole}k" else "$whole.${frac}k"
    }

    else -> count.toString()
}
