package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadSearchField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.widgets.ContextHero
import ai.saniou.thread.domain.model.reader.ReaderSubscriptionFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.action_add_feed_source
import thread.feature_reader.generated.resources.label_feed_source
import thread.feature_reader.generated.resources.s_362ae50a1d
import thread.feature_reader.generated.resources.s_3b9ec1c412
import thread.feature_reader.generated.resources.s_452c23cf13
import thread.feature_reader.generated.resources.s_4fc9662b55
import thread.feature_reader.generated.resources.s_57c031dbd9
import thread.feature_reader.generated.resources.s_96cc0e8ed2
import thread.feature_reader.generated.resources.s_c96ee4e21a
import thread.feature_reader.generated.resources.s_d2045dd3b8
import thread.feature_reader.generated.resources.s_d506ee7198
import thread.feature_reader.generated.resources.s_dc64bee91b
import thread.feature_reader.generated.resources.s_e1d8a5a688
import thread.feature_reader.generated.resources.s_e40a06c88b
import thread.feature_reader.generated.resources.s_f04090805c

// Page header: hero, search field and the transfer/add-source overflow menu.
@Composable
internal fun ReaderHeader(
    state: ReaderUiState,
    isSearchActive: Boolean,
    searchFocusRequester: FocusRequester,
    showMenuIcon: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    onSearchQueryChanged: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onMenuClick: () -> Unit,
    onExport: (ReaderSubscriptionFormat) -> Unit,
    onImport: (ReaderSubscriptionFormat) -> Unit,
    onAddSource: () -> Unit,
) {
    var transferMenuExpanded by remember { mutableStateOf(false) }
    val spacing = MaterialTheme.spacing
    val selectedSource = state.feedSources.firstOrNull { it.id == state.selectedFeedSourceId }
    val unreadCount = state.articleCounts.values.sumOf { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        ContextHero(
            icon = Icons.Default.AutoStories,
            title = selectedSource?.name ?: stringResource(Res.string.s_c96ee4e21a),
            subtitle = if (selectedSource == null) {
                stringResource(Res.string.s_4fc9662b55, state.feedSources.size)
            } else {
                stringResource(Res.string.s_362ae50a1d)
            },
            metric = stringResource(Res.string.s_d506ee7198, unreadCount),
            actions = {
                if (showMenuIcon) {
                    ThreadIconButton(
                        icon = Icons.Default.Menu,
                        contentDescription = stringResource(Res.string.label_feed_source),
                        onClick = onMenuClick,
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                }
                ThreadIconButton(
                    icon = if (isSearchActive) Icons.Default.Close else Icons.Default.Search,
                    contentDescription = if (isSearchActive) {
                        stringResource(Res.string.s_e40a06c88b)
                    } else {
                        stringResource(Res.string.s_f04090805c)
                    },
                    onClick = { onSearchActiveChange(!isSearchActive) },
                    variant = ThreadIconButtonVariant.Ghost,
                )
                ThreadIconButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = stringResource(Res.string.s_e1d8a5a688),
                    onClick = onRefreshAll,
                    variant = ThreadIconButtonVariant.Ghost,
                )
                Box {
                    ThreadIconButton(
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(Res.string.s_57c031dbd9),
                        onClick = { transferMenuExpanded = true },
                        variant = ThreadIconButtonVariant.Ghost,
                    )
                    DropdownMenu(
                        expanded = transferMenuExpanded,
                        onDismissRequest = { transferMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.s_3b9ec1c412)) },
                            leadingIcon = { Icon(Icons.Default.Upload, contentDescription = null) },
                            onClick = {
                                transferMenuExpanded = false
                                onExport(ReaderSubscriptionFormat.JSON)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.s_452c23cf13)) },
                            leadingIcon = { Icon(Icons.Default.Upload, contentDescription = null) },
                            onClick = {
                                transferMenuExpanded = false
                                onExport(ReaderSubscriptionFormat.OPML)
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.s_d2045dd3b8)) },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                transferMenuExpanded = false
                                onImport(ReaderSubscriptionFormat.JSON)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.s_96cc0e8ed2)) },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                transferMenuExpanded = false
                                onImport(ReaderSubscriptionFormat.OPML)
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.action_add_feed_source)) },
                            leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                            onClick = {
                                transferMenuExpanded = false
                                onAddSource()
                            },
                        )
                    }
                }
            },
        )

        if (isSearchActive) {
            ThreadSearchField(
                value = state.searchQuery,
                onValueChange = onSearchQueryChanged,
                placeholder = stringResource(Res.string.s_dc64bee91b),
                modifier = Modifier.focusRequester(searchFocusRequester),
            )
        }
    }
}
