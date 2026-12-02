package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.ThreadBorderStrength
import ai.saniou.coreui.foundation.threadBorder
import ai.saniou.coreui.foundation.threadElevation
import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.coreui.foundation.spacing
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * The single card surface.
 *
 * Replaces every ad-hoc `Surface(color = surface, border = …)` card: border
 * strength, radius, elevation and padding all come from foundation tokens.
 * When [onClick] is provided the whole card becomes one click target with
 * [role]; [selected] is exposed through semantics.
 */
@Composable
fun ThreadCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    role: Role = Role.Button,
    contentPadding: PaddingValues? = null,
    borderStrength: ThreadBorderStrength = ThreadBorderStrength.Soft,
    elevation: Dp = MaterialTheme.threadElevation.none,
    shape: Shape? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val resolvedPadding = contentPadding ?: PaddingValues(MaterialTheme.spacing.cardPadding)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(enabled = enabled, role = role, onClick = onClick)
    } else {
        Modifier
    }
    Surface(
        modifier = modifier.semantics { if (onClick != null) this.selected = selected },
        shape = shape ?: MaterialTheme.threadRadius.cardShape(),
        color = if (selected) scheme.surfaceContainerHigh else scheme.surface,
        contentColor = scheme.onSurface,
        border = threadBorder(borderStrength),
        tonalElevation = MaterialTheme.threadElevation.none,
        shadowElevation = elevation,
    ) {
        Column(modifier = clickModifier.padding(resolvedPadding), content = content)
    }
}
