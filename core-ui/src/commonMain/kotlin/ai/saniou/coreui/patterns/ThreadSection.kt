package ai.saniou.coreui.patterns

import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Grouped settings/detail block: title, optional description, content, divider.
 *
 * Replaces hand-rolled section headers and ad-hoc spacing in settings and
 * detail pages. Content is a column so rows stack with the shared list gap.
 */
@Composable
fun ThreadSection(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    showDivider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = MaterialTheme.spacing
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.threadTextStyles.sectionTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.threadTextStyles.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.xxs),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.listGap),
            content = content,
        )
        if (showDivider) {
            ThreadDivider(modifier = Modifier.padding(top = spacing.xs))
        }
    }
}
