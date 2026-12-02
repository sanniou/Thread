package ai.saniou.forum.workflow.home

import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.state.StateLayout
import ai.saniou.coreui.theme.threadTweenSpec
import ai.saniou.coreui.widgets.RefreshDiagnosticsBanner
import ai.saniou.coreui.widgets.SectionLabel
import ai.saniou.coreui.widgets.SidebarHeader
import ai.saniou.thread.domain.model.forum.Channel
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.drawer_search
import thread.feature_forum.generated.resources.drawer_sign_favorites
import thread.feature_forum.generated.resources.drawer_subscribe
import thread.feature_forum.generated.resources.eyebrow_forum_channel
import thread.feature_forum.generated.resources.label_community
import thread.feature_forum.generated.resources.label_content_sources
import thread.feature_forum.generated.resources.s_782c5b3b11
import thread.feature_forum.generated.resources.s_b5a583c5fd
import thread.feature_forum.generated.resources.s_dcdbeb9e99

/** Sidebar/drawer body: source switcher, function grid, refresh health and channel tree. */
@Composable
internal fun ChannelDrawerContent(
    state: ChannelUiState,
    onSelectSource: (String) -> Unit,
    onSelectHome: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenSearch: () -> Unit,
    onSignFavorites: () -> Unit,
    onOpenSourceManager: () -> Unit,
    onLoadCategories: () -> Unit,
    onToggleCategory: (String) -> Unit,
    onSelectChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onCloseDrawer: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        val currentSource = state.availableSources.firstOrNull { it.id == state.currentSourceId }
        SidebarHeader(
            icon = Icons.Default.Forum,
            title = stringResource(Res.string.label_community),
            subtitle = currentSource?.name ?: stringResource(Res.string.s_b5a583c5fd),
        )

        SectionLabel(
            text = stringResource(Res.string.label_content_sources),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        AnimatedSourceSelector(
            sources = state.availableSources,
            currentSourceId = state.currentSourceId,
            onSourceSelected = onSelectSource,
        )

        ChannelDrawerFunctionGrid(
            state = state,
            onSelectHome = onSelectHome,
            onOpenSubscription = onOpenSubscription,
            onOpenSearch = onOpenSearch,
            onSignFavorites = onSignFavorites,
            onOpenSourceManager = onOpenSourceManager,
            onCloseDrawer = onCloseDrawer,
        )

        RefreshDiagnosticsBanner(
            failures = state.refreshFailures,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            onRetry = onLoadCategories,
        )

        SectionLabel(
            text = stringResource(Res.string.eyebrow_forum_channel),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        StateLayout(
            state = state.categoriesState,
            onRetry = onLoadCategories,
            modifier = Modifier.weight(1f)
        ) { forumGroups ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                forumGroups.forEach { group ->
                    item(key = group.id) {
                        ChannelCategoryHeader(
                            group = group,
                            isExpanded = state.expandedGroupId == group.id,
                            onToggle = { onToggleCategory(group.id) }
                        )
                    }

                    item(key = "content_${group.id}") {
                        AnimatedVisibility(
                            visible = state.expandedGroupId == group.id,
                            enter = expandVertically(animationSpec = threadTweenSpec()) +
                                fadeIn(animationSpec = threadTweenSpec()),
                            exit = shrinkVertically(animationSpec = threadTweenSpec()) +
                                fadeOut(animationSpec = threadTweenSpec()),
                        ) {
                            Column {
                                group.channels.forEach { forum ->
                                    StylizedForumItem(
                                        forum = forum,
                                        isSelected = state.currentChannel?.id == forum.id,
                                        isFavorite = state.favoriteChannelIds.contains(forum.id),
                                        onForumClick = {
                                            onSelectChannel(forum)
                                            onCloseDrawer()
                                        },
                                        onFavoriteToggle = { onToggleFavorite(forum) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Two-column grid of drawer shortcuts (home / subscribe / search / signs / sources). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChannelDrawerFunctionGrid(
    state: ChannelUiState,
    onSelectHome: () -> Unit,
    onOpenSubscription: () -> Unit,
    onOpenSearch: () -> Unit,
    onSignFavorites: () -> Unit,
    onOpenSourceManager: () -> Unit,
    onCloseDrawer: () -> Unit,
) {
    val items = buildList {
        add(DrawerItemData(stringResource(Res.string.s_dcdbeb9e99), Icons.Default.Home, state.currentChannel == null) {
            onSelectHome()
            onCloseDrawer()
        })
        add(DrawerItemData(stringResource(Res.string.drawer_subscribe), Icons.Default.Favorite, false) {
            onOpenSubscription()
            onCloseDrawer()
        })
        val currentSource = state.availableSources.firstOrNull { it.id == state.currentSourceId }
        if (currentSource?.capabilities?.supportsSearch == true) {
            add(DrawerItemData(stringResource(Res.string.drawer_search), Icons.Default.Search, false) {
                onOpenSearch()
                onCloseDrawer()
            })
        }
        if (currentSource?.capabilities?.supportsChannelSign == true) {
            add(DrawerItemData(stringResource(Res.string.drawer_sign_favorites), Icons.Default.CheckCircle, false) {
                onSignFavorites()
                onCloseDrawer()
            })
        }
        add(DrawerItemData(stringResource(Res.string.s_782c5b3b11), Icons.Default.Settings, false) {
            onOpenSourceManager()
            onCloseDrawer()
        })
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            ChannelDrawerGridItem(
                label = item.label,
                icon = item.icon,
                selected = item.selected,
                onClick = item.onClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private data class DrawerItemData(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun ChannelDrawerGridItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = MaterialTheme.spacing
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    ThreadCard(
        modifier = modifier,
        onClick = onClick,
        selected = selected,
        contentPadding = PaddingValues(
            vertical = spacing.md,
            horizontal = spacing.md,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else contentColor,
                modifier = Modifier.size(spacing.xl)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}
