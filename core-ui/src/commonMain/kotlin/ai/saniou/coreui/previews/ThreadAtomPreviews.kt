package ai.saniou.coreui.previews

import ai.saniou.coreui.atoms.ThreadBadge
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview

/** Phone-width catalogue of every button variant/size, including loading. */
@Preview(name = "Thread button variants", widthDp = 420, heightDp = 640, showBackground = true)
@Composable
private fun ThreadButtonVariantsPreview() {
    ThreadTheme {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        ) {
            ThreadButtonVariant.entries.forEach { variant ->
                ThreadButton(
                    onClick = {},
                    text = variant.name,
                    variant = variant,
                    leadingIcon = {
                        ThreadIconButtonGlyph()
                    },
                )
            }
            ThreadButtonSize.entries.forEach { size ->
                ThreadButton(onClick = {}, text = "Size ${size.name}", size = size)
            }
            ThreadButton(onClick = {}, text = "Loading", loading = true)
            ThreadButton(onClick = {}, text = "Disabled", enabled = false)
        }
    }
}

/** Desktop-width catalogue of chips, tags and cards. */
@Preview(name = "Thread chips and cards", widthDp = 900, heightDp = 520, showBackground = true)
@Composable
private fun ThreadChipsPreview() {
    ThreadTheme {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                ThreadChip(label = "All", onClick = {}, selected = true)
                ThreadChip(label = "Unread", onClick = {})
                ThreadChip(label = "Assist", onClick = {}, variant = ThreadChipVariant.Assist)
                ThreadChip(label = "Synced", onClick = {}, variant = ThreadChipVariant.Status, tone = ThreadTone.Success)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                ThreadBadge(text = "12")
                ThreadTag(text = "Pinned", tone = ThreadTone.Brand)
                ThreadTag(text = "Warning", tone = ThreadTone.Warning)
                ThreadIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = "Refresh",
                    onClick = {},
                    variant = ThreadIconButtonVariant.Tonal,
                )
            }
            ThreadCard(modifier = Modifier.width(360.dp), onClick = {}) {
                Text("Card title", style = MaterialTheme.typography.titleMedium)
                Text(
                    "One card surface for every list row and grouped panel.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThreadIconButtonGlyph() {
    androidx.compose.material3.Icon(
        imageVector = Icons.Filled.Refresh,
        contentDescription = null,
        modifier = Modifier.size(16.dp),
    )
}
