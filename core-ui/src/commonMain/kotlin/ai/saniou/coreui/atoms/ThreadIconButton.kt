package ai.saniou.coreui.atoms

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Surface treatment of a [ThreadIconButton]. */
enum class ThreadIconButtonVariant { Standard, Tonal, Ghost }

/**
 * Icon-only action.
 *
 * [contentDescription] is mandatory and non-null: icon-only controls without a
 * label are a hard accessibility failure in this product.
 * The visual box is [size] (40dp or 48dp) while the touch target stays at the
 * Material 48dp minimum.
 */
@Composable
fun ThreadIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ThreadIconButtonVariant = ThreadIconButtonVariant.Standard,
    size: Dp = 44.dp,
    enabled: Boolean = true,
) {
    ThreadIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        variant = variant,
        size = size,
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(if (size >= 48.dp) 24.dp else 20.dp),
        )
    }
}

/**
 * Custom-glyph overload of [ThreadIconButton]; [contentDescription] still lives on
 * the button itself so assistive tech reads the action, not the drawing.
 */
@Composable
fun ThreadIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    variant: ThreadIconButtonVariant = ThreadIconButtonVariant.Standard,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val container: Color = when (variant) {
        ThreadIconButtonVariant.Standard -> Color.Transparent
        ThreadIconButtonVariant.Tonal -> MaterialTheme.colorScheme.secondaryContainer
        ThreadIconButtonVariant.Ghost -> Color.Transparent
    }
    val tint: Color = when (variant) {
        ThreadIconButtonVariant.Standard -> MaterialTheme.colorScheme.onSurface
        ThreadIconButtonVariant.Tonal -> MaterialTheme.colorScheme.onSecondaryContainer
        ThreadIconButtonVariant.Ghost -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = modifier.minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(size).semantics { this.contentDescription = contentDescription },
            enabled = enabled,
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = container,
                contentColor = tint,
            ),
        ) {
            Box(contentAlignment = Alignment.Center) { content() }
        }
    }
}
