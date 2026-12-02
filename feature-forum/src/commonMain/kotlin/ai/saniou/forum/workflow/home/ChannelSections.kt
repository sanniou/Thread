package ai.saniou.forum.workflow.home

import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.widgets.CacheStatusBanner
import ai.saniou.coreui.widgets.CacheStatusTone
import ai.saniou.coreui.widgets.ModernEmptyState
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.SaniouButton
import ai.saniou.coreui.widgets.SaniouOutlinedButton
import ai.saniou.coreui.widgets.SaniouTextButton
import ai.saniou.thread.domain.model.forum.Notice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import thread.feature_forum.generated.resources.empty_workspace_add_source
import thread.feature_forum.generated.resources.empty_workspace_desc
import thread.feature_forum.generated.resources.empty_workspace_import
import thread.feature_forum.generated.resources.empty_workspace_title
import thread.feature_forum.generated.resources.label_announcement
import thread.feature_forum.generated.resources.label_dismiss_notice
import thread.feature_forum.generated.resources.retry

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
    Box(
        Modifier.fillMaxSize().testTag(ChannelPage.EMPTY_STATE_TAG),
        contentAlignment = Alignment.Center,
    ) {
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
                        modifier = Modifier.testTag(ChannelPage.ADD_SOURCE_ACTION_TAG),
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
