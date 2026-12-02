package ai.saniou.thread.feature.inbox

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.thread.domain.model.inbox.InboxEvent
import ai.saniou.thread.domain.model.inbox.InboxFilter
import ai.saniou.thread.domain.model.inbox.InboxKind
import ai.saniou.thread.domain.model.inbox.InboxSourceCount
import ai.saniou.thread.domain.model.inbox.InboxSummary
import ai.saniou.thread.feature.inbox.InboxContract.Event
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_reply
import thread.composeapp.generated.resources.filter_unread_only
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_announcement
import thread.composeapp.generated.resources.label_source
import thread.composeapp.generated.resources.label_unread
import thread.composeapp.generated.resources.s_1a0ea4638c
import thread.composeapp.generated.resources.s_1a1f6dff78
import thread.composeapp.generated.resources.s_26fdb68077
import thread.composeapp.generated.resources.s_3c0aaf62db
import thread.composeapp.generated.resources.s_5274a19b11
import thread.composeapp.generated.resources.s_5319af762d
import thread.composeapp.generated.resources.s_64d2bc34d9
import thread.composeapp.generated.resources.s_9f7ab435be
import thread.composeapp.generated.resources.s_afdbd1ddec
import thread.composeapp.generated.resources.s_b1971f6896
import thread.composeapp.generated.resources.s_c4856b8590
import thread.composeapp.generated.resources.s_f5d9c71552
import thread.composeapp.generated.resources.s_f86d4f875a
import thread.composeapp.generated.resources.s_f8d22fd22e

internal const val FILTER_UNREAD = "filter-unread"
internal const val FILTER_MUTED = "filter-muted"
internal const val FILTER_SOURCE_ALL = "filter-source-all"

@Composable
internal fun InboxHero(summary: InboxSummary) {
    ContextHero(
        title = if (summary.unread == 0) {
            stringResource(Res.string.s_f5d9c71552)
        } else {
            stringResource(Res.string.s_f86d4f875a, summary.unread)
        },
        subtitle = stringResource(
            Res.string.s_26fdb68077,
            summary.total,
            summary.muted,
        ),
        icon = if (summary.unread == 0) {
            Icons.Default.CheckCircle
        } else {
            Icons.Default.Notifications
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InboxMetrics(total: Int, unread: Int, sources: Int, muted: Int) {
    val spacing = MaterialTheme.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        listOf(
            stringResource(Res.string.label_all) to total,
            stringResource(Res.string.label_unread) to unread,
            stringResource(Res.string.label_source) to sources,
            stringResource(Res.string.s_afdbd1ddec) to muted,
        ).forEach { (label, value) ->
            ThreadCard(
                contentPadding = PaddingValues(
                    horizontal = spacing.lg,
                    vertical = spacing.md,
                ),
            ) {
                Text(value.toString(), style = MaterialTheme.typography.titleLarge)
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
internal fun InboxKindFilterBar(filter: InboxFilter, onEvent: (Event) -> Unit) {
    val items = buildList {
        add(
            ThreadFilterItem(
                id = FILTER_UNREAD,
                label = stringResource(Res.string.filter_unread_only),
                selected = filter.unreadOnly,
            ),
        )
        add(
            ThreadFilterItem(
                id = FILTER_MUTED,
                label = stringResource(Res.string.s_3c0aaf62db),
                selected = filter.includeMuted,
            ),
        )
        InboxKind.entries.forEach { kind ->
            add(
                ThreadFilterItem(
                    id = kind.name,
                    label = kind.label(),
                    selected = filter.kind == kind,
                ),
            )
        }
    }
    ThreadFilterBar(
        items = items,
        onSelect = { item ->
            when (item.id) {
                FILTER_UNREAD -> onEvent(Event.UnreadOnlyChanged(!filter.unreadOnly))
                FILTER_MUTED -> onEvent(Event.IncludeMutedChanged(!filter.includeMuted))
                else -> {
                    val kind = InboxKind.entries.first { it.name == item.id }
                    onEvent(Event.KindChanged(kind.takeUnless { filter.kind == it }))
                }
            }
        },
    )
}

@Composable
internal fun InboxSourceFilterBar(
    filter: InboxFilter,
    sourceCounts: List<InboxSourceCount>,
    onEvent: (Event) -> Unit,
) {
    val items = buildList {
        add(
            ThreadFilterItem(
                id = FILTER_SOURCE_ALL,
                label = stringResource(Res.string.s_f8d22fd22e),
                selected = filter.sourceId == null,
            ),
        )
        sourceCounts.forEach { source ->
            add(
                ThreadFilterItem(
                    id = source.sourceId,
                    label = "${source.sourceId} · ${source.unread}",
                    selected = filter.sourceId == source.sourceId,
                    leadingIcon = if (source.muted) Icons.AutoMirrored.Filled.VolumeOff else null,
                ),
            )
        }
    }
    ThreadFilterBar(
        items = items,
        onSelect = { item ->
            onEvent(Event.SourceChanged(item.id.takeUnless { it == FILTER_SOURCE_ALL }))
        },
    )
}

@Composable
internal fun InboxEventCard(
    event: InboxEvent,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleMute: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        onClick = if (event.reference != null) onOpen else null,
        selected = !event.isRead,
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = event.kind.icon(),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        event.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (event.reference != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (event.summary.isNotBlank()) {
                    Text(
                        event.summary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "${event.sourceId} · ${event.kind.label()} · ${event.occurredAt.toRelativeTimeString()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                ThreadIconButton(
                    icon = if (event.isRead) Icons.Default.Notifications else Icons.Default.MarkEmailRead,
                    contentDescription = if (event.isRead) {
                        stringResource(Res.string.s_64d2bc34d9)
                    } else {
                        stringResource(Res.string.s_b1971f6896)
                    },
                    onClick = onToggleRead,
                    variant = ThreadIconButtonVariant.Ghost,
                )
                ThreadIconButton(
                    icon = if (event.muted) {
                        Icons.AutoMirrored.Filled.VolumeUp
                    } else {
                        Icons.AutoMirrored.Filled.VolumeOff
                    },
                    contentDescription = if (event.muted) {
                        stringResource(Res.string.s_c4856b8590)
                    } else {
                        stringResource(Res.string.s_1a0ea4638c)
                    },
                    onClick = onToggleMute,
                    variant = ThreadIconButtonVariant.Ghost,
                )
                ThreadIconButton(
                    icon = Icons.Default.DeleteOutline,
                    contentDescription = stringResource(Res.string.s_5274a19b11),
                    onClick = onDelete,
                    variant = ThreadIconButtonVariant.Ghost,
                )
            }
        }
    }
}

@Composable
private fun InboxKind.label(): String = when (this) {
    InboxKind.ANNOUNCEMENT -> stringResource(Res.string.label_announcement)
    InboxKind.MENTION -> stringResource(Res.string.s_9f7ab435be)
    InboxKind.REPLY -> stringResource(Res.string.action_reply)
    InboxKind.SUBSCRIPTION_UPDATE -> stringResource(Res.string.s_5319af762d)
    InboxKind.READER_UPDATE -> "Reader"
    InboxKind.SYSTEM -> stringResource(Res.string.s_1a1f6dff78)
}

private fun InboxKind.icon(): ImageVector = when (this) {
    InboxKind.ANNOUNCEMENT -> Icons.Default.Campaign
    InboxKind.MENTION -> Icons.Default.AlternateEmail
    InboxKind.REPLY -> Icons.AutoMirrored.Filled.Reply
    InboxKind.SUBSCRIPTION_UPDATE -> Icons.Default.Notifications
    InboxKind.READER_UPDATE -> Icons.Default.RssFeed
    InboxKind.SYSTEM -> Icons.Default.Info
}
