package ai.saniou.thread.feature.operations

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadBadge
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.thread.domain.model.operations.ContentSourceKind
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_dismiss
import thread.composeapp.generated.resources.action_refresh
import thread.composeapp.generated.resources.action_reply
import thread.composeapp.generated.resources.error_network_offline
import thread.composeapp.generated.resources.error_rate_limited
import thread.composeapp.generated.resources.error_service
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_article
import thread.composeapp.generated.resources.label_disabled
import thread.composeapp.generated.resources.label_needs_attention
import thread.composeapp.generated.resources.label_refreshing
import thread.composeapp.generated.resources.label_source
import thread.composeapp.generated.resources.label_topic
import thread.composeapp.generated.resources.label_unread
import thread.composeapp.generated.resources.s_01ca4b8486
import thread.composeapp.generated.resources.s_456ee3d61d
import thread.composeapp.generated.resources.s_4e173af0bc
import thread.composeapp.generated.resources.s_5faee8f507
import thread.composeapp.generated.resources.s_705fcd3dfc
import thread.composeapp.generated.resources.s_9365071b8f
import thread.composeapp.generated.resources.s_9f6a681e2b
import thread.composeapp.generated.resources.s_b796f2d4ca
import thread.composeapp.generated.resources.s_caf701318e
import thread.composeapp.generated.resources.s_e0c29eaeb3
import thread.composeapp.generated.resources.s_e4b9d92f14
import thread.composeapp.generated.resources.s_ee8161e985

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceHealthCard(
    source: SourceHealth,
    isWorking: Boolean,
    onRetry: () -> Unit,
    onClearDiagnostic: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val presentation = source.state.presentation()
    val sourceContentDescription = stringResource(
        Res.string.s_ee8161e985,
        source.name,
        presentation.label,
        source.primaryItemCount,
    )
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = sourceContentDescription },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(presentation.containerColor()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = presentation.contentColor(),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    ThreadBadge(
                        text = if (source.kind == ContentSourceKind.FORUM) "Forum" else "Reader",
                        tone = ThreadTone.Brand,
                    )
                }
                Text(
                    buildString {
                        append(presentation.label)
                        append(" · ")
                        append(source.primaryItemCount)
                        append(' ')
                        append(
                            if (source.kind == ContentSourceKind.FORUM) {
                                stringResource(Res.string.label_topic)
                            } else {
                                stringResource(Res.string.label_article)
                            },
                        )
                        append(" · ")
                        append(source.secondaryItemCount)
                        append(' ')
                        append(
                            if (source.kind == ContentSourceKind.FORUM) {
                                stringResource(Res.string.action_reply)
                            } else {
                                stringResource(Res.string.label_unread)
                            },
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (source.enabled) {
                ThreadButton(
                    onClick = onRetry,
                    text = stringResource(Res.string.action_refresh),
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Sm,
                    enabled = !isWorking,
                    loading = isWorking,
                    leadingIcon = if (isWorking) {
                        null
                    } else {
                        {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                )
            }
        }
        if (source.capabilities.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                source.capabilities.forEach { capability ->
                    ThreadTag(text = capability)
                }
            }
        }
        source.lastContentAtEpochMillis?.let {
            Text(
                text = stringResource(
                    Res.string.s_9365071b8f,
                    Instant.fromEpochMilliseconds(it).toRelativeTimeString(),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        source.lastSuccessfulRefreshAtEpochMillis?.let {
            Text(
                text = stringResource(
                    Res.string.s_456ee3d61d,
                    Instant.fromEpochMilliseconds(it).toRelativeTimeString(),
                ) + if (source.consecutiveFailureCount > 0) {
                    stringResource(Res.string.s_9f6a681e2b, source.consecutiveFailureCount)
                } else {
                    ""
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (source.consecutiveFailureCount > 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        source.rateLimitUntilEpochMillis
            ?.takeIf { it > kotlin.time.Clock.System.now().toEpochMilliseconds() }
            ?.let {
                Text(
                    text = stringResource(
                        Res.string.s_01ca4b8486,
                        Instant.fromEpochMilliseconds(it).toRelativeTimeString(),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
        source.message?.let { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                ThreadButton(
                    onClick = onClearDiagnostic,
                    text = stringResource(Res.string.action_dismiss),
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Sm,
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

private data class HealthPresentation(val label: String, val icon: ImageVector, val tone: HealthTone)

private enum class HealthTone { GOOD, NEUTRAL, WARNING, ERROR }

@Composable
private fun SourceOperationalState.presentation() = when (this) {
    SourceOperationalState.READY -> HealthPresentation(
        stringResource(Res.string.s_b796f2d4ca),
        Icons.Default.CheckCircle,
        HealthTone.GOOD,
    )

    SourceOperationalState.DISABLED -> HealthPresentation(
        stringResource(Res.string.label_disabled),
        Icons.Default.PauseCircle,
        HealthTone.NEUTRAL,
    )

    SourceOperationalState.REFRESHING -> HealthPresentation(
        stringResource(Res.string.label_refreshing),
        Icons.Default.Sync,
        HealthTone.GOOD,
    )

    SourceOperationalState.OFFLINE -> HealthPresentation(
        stringResource(Res.string.error_network_offline),
        Icons.Default.CloudOff,
        HealthTone.WARNING,
    )

    SourceOperationalState.AUTHENTICATION_REQUIRED -> HealthPresentation(
        stringResource(Res.string.s_caf701318e),
        Icons.Default.Lock,
        HealthTone.ERROR,
    )

    SourceOperationalState.RATE_LIMITED -> HealthPresentation(
        stringResource(Res.string.error_rate_limited),
        Icons.Default.Speed,
        HealthTone.WARNING,
    )

    SourceOperationalState.DEGRADED -> HealthPresentation(
        stringResource(Res.string.error_service),
        Icons.Default.Warning,
        HealthTone.ERROR,
    )
}

@Composable
private fun HealthPresentation.containerColor() = when (tone) {
    HealthTone.GOOD -> MaterialTheme.colorScheme.secondaryContainer
    HealthTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceContainerHigh
    HealthTone.WARNING -> MaterialTheme.colorScheme.tertiaryContainer
    HealthTone.ERROR -> MaterialTheme.colorScheme.errorContainer
}

@Composable
private fun HealthPresentation.contentColor() = when (tone) {
    HealthTone.GOOD -> MaterialTheme.colorScheme.onSecondaryContainer
    HealthTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    HealthTone.WARNING -> MaterialTheme.colorScheme.onTertiaryContainer
    HealthTone.ERROR -> MaterialTheme.colorScheme.onErrorContainer
}

@Composable
internal fun OperationsContract.Filter.label(): String = when (this) {
    OperationsContract.Filter.ALL -> stringResource(Res.string.label_all)
    OperationsContract.Filter.ATTENTION -> stringResource(Res.string.label_needs_attention)
    OperationsContract.Filter.FORUM -> stringResource(Res.string.s_5faee8f507)
    OperationsContract.Filter.READER -> "Reader"
}
