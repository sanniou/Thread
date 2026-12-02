package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.patterns.ThreadConfirmDialog
import ai.saniou.coreui.widgets.AppDrawerItem
import ai.saniou.coreui.widgets.SectionLabel
import ai.saniou.coreui.widgets.SidebarHeader
import ai.saniou.thread.domain.model.reader.FeedSource
import ai.saniou.thread.domain.model.reader.ReaderSchedulerState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.action_add_feed_source
import thread.feature_reader.generated.resources.action_delete
import thread.feature_reader.generated.resources.action_edit
import thread.feature_reader.generated.resources.action_refresh
import thread.feature_reader.generated.resources.label_feed_source
import thread.feature_reader.generated.resources.reader_delete_source_message
import thread.feature_reader.generated.resources.reader_delete_source_title
import thread.feature_reader.generated.resources.s_138be3960f
import thread.feature_reader.generated.resources.s_1d3e8e0a39
import thread.feature_reader.generated.resources.s_7ce6f142b0
import thread.feature_reader.generated.resources.s_bb713419e6
import thread.feature_reader.generated.resources.s_dfd9994508
import thread.feature_reader.generated.resources.s_e25eb142fc
import thread.feature_reader.generated.resources.s_ec41cc2365

/**
 * Reader navigation: all-articles entry, source rows, scheduler state, add action.
 *
 * Deleting a source is destructive, so the row asks for confirmation through
 * [ThreadConfirmDialog] instead of deleting on the first tap.
 */
@Composable
internal fun ReaderSidebar(
    sources: List<FeedSource>,
    articleCounts: Map<String, Pair<Int, Int>>,
    selectedSourceId: String?,
    schedulerState: ReaderSchedulerState,
    onSelect: (String?) -> Unit,
    onEdit: (FeedSource) -> Unit,
    onDelete: (String) -> Unit,
    onRefresh: (String) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    var pendingDelete by remember { mutableStateOf<FeedSource?>(null) }

    Column(modifier = modifier.fillMaxHeight()) {
        SidebarHeader(
            icon = Icons.Default.RssFeed,
            title = stringResource(Res.string.s_1d3e8e0a39),
            subtitle = stringResource(Res.string.s_138be3960f, sources.size),
        )
        SectionLabel(
            text = stringResource(Res.string.label_feed_source),
            modifier = Modifier.padding(horizontal = spacing.pageHorizontal, vertical = spacing.sm),
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = spacing.md),
        ) {
            item {
                AppDrawerItem(
                    label = stringResource(Res.string.s_7ce6f142b0),
                    icon = Icons.Default.AllInclusive,
                    selected = selectedSourceId == null,
                    onClick = { onSelect(null) },
                    badgeText = articleCounts.values.sumOf { it.second }.takeIf { it > 0 }
                        ?.toString(),
                )
            }

            items(sources) { source ->
                val counts = articleCounts[source.id]
                FeedSourceItem(
                    source = source,
                    unreadCount = counts?.second ?: 0,
                    isSelected = selectedSourceId == source.id,
                    onClick = { onSelect(source.id) },
                    onEdit = { onEdit(source) },
                    onDelete = { pendingDelete = source },
                    onRefresh = { onRefresh(source.id) },
                )
            }
        }

        ThreadDivider(modifier = Modifier.padding(vertical = spacing.sm))

        Text(
            text = when {
                schedulerState.refreshingSourceIds.isNotEmpty() ->
                    stringResource(Res.string.s_bb713419e6, schedulerState.refreshingSourceIds.size)

                schedulerState.isRunning -> stringResource(Res.string.s_ec41cc2365)
                else -> stringResource(Res.string.s_e25eb142fc)
            },
            style = MaterialTheme.threadTextStyles.caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = spacing.xl, vertical = spacing.xs),
        )

        AppDrawerItem(
            label = stringResource(Res.string.action_add_feed_source),
            icon = Icons.Default.Add,
            selected = false,
            onClick = onAdd,
        )
    }

    pendingDelete?.let { source ->
        ThreadConfirmDialog(
            title = stringResource(Res.string.reader_delete_source_title),
            message = stringResource(Res.string.reader_delete_source_message, source.name),
            confirmLabel = stringResource(Res.string.action_delete),
            danger = true,
            onConfirm = {
                pendingDelete = null
                onDelete(source.id)
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun FeedSourceItem(
    source: FeedSource,
    unreadCount: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRefresh: () -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }

    AppDrawerItem(
        label = source.name,
        iconUrl = source.iconUrl,
        badgeText = if (unreadCount > 0) unreadCount.toString() else null,
        isLoading = source.isRefreshing,
        selected = isSelected,
        onClick = onClick,
        onLongClick = { showMenu = true },
        trailingContent = {
            Box {
                ThreadIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = stringResource(Res.string.s_dfd9994508),
                    onClick = { showMenu = true },
                    variant = ThreadIconButtonVariant.Ghost,
                )
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_refresh)) },
                        onClick = { onRefresh(); showMenu = false },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_edit)) },
                        onClick = { onEdit(); showMenu = false },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(Res.string.action_delete)) },
                        onClick = { onDelete(); showMenu = false },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                    )
                }
            }
        },
    )
}
