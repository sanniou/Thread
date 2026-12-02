package ai.saniou.forum.workflow.home

import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.state.StateLayout
import ai.saniou.coreui.theme.threadTweenSpec
import ai.saniou.coreui.widgets.CacheStatusBanner
import ai.saniou.coreui.widgets.CacheStatusTone
import ai.saniou.coreui.widgets.ModernEmptyState
import ai.saniou.coreui.widgets.RefreshDiagnosticsBanner
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.SaniouOutlinedButton
import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.coreui.widgets.SectionLabel
import ai.saniou.coreui.widgets.SidebarHeader
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Notice
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import thread.feature_forum.generated.resources.action_view_health
import thread.feature_forum.generated.resources.cache_forum_cached_detail
import thread.feature_forum.generated.resources.cache_forum_cached_title
import thread.feature_forum.generated.resources.cache_forum_stale_detail
import thread.feature_forum.generated.resources.cache_forum_stale_title
import thread.feature_forum.generated.resources.category_collapse
import thread.feature_forum.generated.resources.category_expand
import thread.feature_forum.generated.resources.drawer_search
import thread.feature_forum.generated.resources.drawer_sign_favorites
import thread.feature_forum.generated.resources.drawer_subscribe
import thread.feature_forum.generated.resources.empty_workspace_add_source
import thread.feature_forum.generated.resources.empty_workspace_desc
import thread.feature_forum.generated.resources.empty_workspace_import
import thread.feature_forum.generated.resources.empty_workspace_title
import thread.feature_forum.generated.resources.eyebrow_forum_channel
import thread.feature_forum.generated.resources.label_announcement
import thread.feature_forum.generated.resources.label_community
import thread.feature_forum.generated.resources.label_content_sources
import thread.feature_forum.generated.resources.label_dismiss_notice
import thread.feature_forum.generated.resources.retry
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

/** Collapsible channel-group header row. */
@Composable
internal fun ChannelCategoryHeader(
    group: ChannelCategoryUiState,
    isExpanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = group.name,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = if (isExpanded) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = if (isExpanded) stringResource(Res.string.category_collapse) else stringResource(
                Res.string.category_expand
            ),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Forum announcement card with a dismiss action. */
@Composable
internal fun ChannelNoticeDisplay(notice: Notice, onDismiss: () -> Unit) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        contentPadding = PaddingValues(
            horizontal = spacing.lg,
            vertical = spacing.md,
        ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            Text(
                text = stringResource(Res.string.label_announcement),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            RichText(
                text = notice.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                SaniouTextButton(onClick = onDismiss, text = stringResource(Res.string.label_dismiss_notice))
            }
        }
    }
}

/** Cache freshness banner with retry / health actions. */
@Composable
internal fun ChannelCacheStatusBanner(
    state: ChannelUiState,
    onRetry: () -> Unit,
    onViewHealth: () -> Unit,
) {
    val cacheTone = when {
        state.refreshFailures.isNotEmpty() -> CacheStatusTone.STALE
        else -> CacheStatusTone.CACHED
    }
    val cacheTitle = when (cacheTone) {
        CacheStatusTone.STALE -> stringResource(Res.string.cache_forum_stale_title)
        else -> stringResource(Res.string.cache_forum_cached_title)
    }
    val cacheDetail = when (cacheTone) {
        CacheStatusTone.STALE -> stringResource(
            Res.string.cache_forum_stale_detail,
            state.refreshFailures.size,
        )
        else -> stringResource(Res.string.cache_forum_cached_detail)
    }
    CacheStatusBanner(
        title = cacheTitle,
        tone = cacheTone,
        detail = cacheDetail,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        action = {
            if (state.refreshFailures.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SaniouTextButton(
                        onClick = onRetry,
                        text = stringResource(Res.string.retry),
                    )
                    SaniouTextButton(
                        onClick = onViewHealth,
                        text = stringResource(Res.string.action_view_health),
                    )
                }
            }
        },
    )
}

/**
 * Workspace empty state for "no source configured yet".
 *
 * Kept on [ModernEmptyState]: the copy (`empty_workspace_title`/`_desc`) and the
 * two-step CTA (add source / import settings) cannot be expressed by
 * `ThreadEmptyState`, which renders `ThreadEmptyReason` copy and a single action.
 * Revisit once the pattern exposes title/description slots.
 */
@Composable
internal fun ChannelWorkspaceEmptyState(
    onAddSource: () -> Unit,
    onImport: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ModernEmptyState(
            icon = Icons.Default.Forum,
            title = stringResource(Res.string.empty_workspace_title),
            description = stringResource(Res.string.empty_workspace_desc),
            action = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SaniouButton(
                        onClick = onAddSource,
                        text = stringResource(Res.string.empty_workspace_add_source),
                    )
                    SaniouOutlinedButton(
                        onClick = onImport,
                        text = stringResource(Res.string.empty_workspace_import),
                    )
                }
            },
        )
    }
}
