package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.ThreadBorders
import androidx.compose.foundation.BorderStroke
import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Interaction family of a [ThreadChip]. */
enum class ThreadChipVariant { Filter, Assist, Status }

/**
 * Chip with one visual scale and one set of semantics.
 *
 * Visual height is 36dp while the outer box keeps a 44dp touch target. Filter
 * chips expose selection state through `selectable`; assist and status chips use
 * a plain click with a button role.
 */
@Composable
fun ThreadChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThreadChipVariant = ThreadChipVariant.Filter,
    selected: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    tone: ThreadTone = ThreadTone.Neutral,
) {
    val scheme = MaterialTheme.colorScheme
    val toneColors = threadToneColors(tone)
    val container: Color = when {
        !enabled -> scheme.surfaceContainerHigh.copy(alpha = 0.5f)
        variant == ThreadChipVariant.Status -> toneColors.container
        selected -> scheme.secondaryContainer
        else -> Color.Transparent
    }
    val contentColor: Color = when {
        !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
        variant == ThreadChipVariant.Status -> toneColors.content
        selected -> scheme.onSecondaryContainer
        else -> scheme.onSurfaceVariant
    }
    val border: BorderStroke? = when {
        !enabled || variant == ThreadChipVariant.Status -> null
        selected -> null
        else -> BorderStroke(ThreadBorders.hairline, scheme.outlineVariant.copy(alpha = ThreadBorders.strongAlpha))
    }
    val shape = MaterialTheme.threadRadius.chipShape()
    val interaction: Modifier = when (variant) {
        ThreadChipVariant.Filter -> Modifier.selectable(
            selected = selected,
            enabled = enabled,
            role = Role.Checkbox,
            onClick = onClick,
        )

        ThreadChipVariant.Assist, ThreadChipVariant.Status -> Modifier.clickable(
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    }

    Box(
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(shape)
                .background(container)
                .then(if (border != null) Modifier.border(border, shape) else Modifier)
                .then(interaction)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leadingIcon?.invoke()
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
