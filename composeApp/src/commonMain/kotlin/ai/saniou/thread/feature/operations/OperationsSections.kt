package ai.saniou.thread.feature.operations

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_needs_attention
import thread.composeapp.generated.resources.label_refreshing
import thread.composeapp.generated.resources.label_source
import thread.composeapp.generated.resources.s_4e173af0bc
import thread.composeapp.generated.resources.s_5faee8f507
import thread.composeapp.generated.resources.s_705fcd3dfc
import thread.composeapp.generated.resources.s_e0c29eaeb3
import thread.composeapp.generated.resources.s_e4b9d92f14

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OperationsMetrics(
    sourceCount: Int,
    activeCount: Int,
    failedCount: Int,
    cachedCount: Long,
) {
    val spacing = MaterialTheme.spacing
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        MetricCard(stringResource(Res.string.label_source), sourceCount.toString(), Icons.Default.Hub)
        MetricCard(stringResource(Res.string.label_refreshing), activeCount.toString(), Icons.Default.Sync)
        MetricCard(
            stringResource(Res.string.label_needs_attention),
            failedCount.toString(),
            Icons.Default.Warning,
        )
        MetricCard(stringResource(Res.string.s_e4b9d92f14), cachedCount.toString(), Icons.Default.Speed)
    }
}

@Composable
private fun MetricCard(label: String, value: String, icon: ImageVector) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = Modifier.widthIn(min = 150.dp),
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text(value, style = MaterialTheme.typography.titleLarge)
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun StorageLocationCard(
    storageDirectory: String,
    onCopy: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(Res.string.s_4e173af0bc),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = storageDirectory,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ThreadButton(
                onClick = onCopy,
                text = stringResource(Res.string.s_e0c29eaeb3),
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Sm,
                enabled = storageDirectory.isNotBlank(),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
        Text(
            text = stringResource(Res.string.s_705fcd3dfc),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}


@Composable
internal fun OperationsContract.Filter.label(): String = when (this) {
    OperationsContract.Filter.ALL -> stringResource(Res.string.label_all)
    OperationsContract.Filter.ATTENTION -> stringResource(Res.string.label_needs_attention)
    OperationsContract.Filter.FORUM -> stringResource(Res.string.s_5faee8f507)
    OperationsContract.Filter.READER -> "Reader"
}
