package ai.saniou.thread.feature.search

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.thread.domain.model.search.GlobalSearchResult
import ai.saniou.thread.domain.model.search.GlobalSearchType
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QuestionAnswer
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
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_reply
import thread.composeapp.generated.resources.label_activity
import thread.composeapp.generated.resources.label_article
import thread.composeapp.generated.resources.label_topic
import thread.composeapp.generated.resources.s_15d15d9013
import thread.composeapp.generated.resources.s_8accf8d664

@Composable
fun GlobalSearchResults(
    results: List<GlobalSearchResult>,
    modifier: Modifier = Modifier,
    onOpen: (GlobalSearchResult) -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.listGap),
    ) {
        items(results, key = { "${it.type}:${it.sourceId}:${it.id}" }) { result ->
            GlobalSearchResultRow(result, modifier = threadAnimateItem(), onOpen = onOpen)
        }
    }
}

@Composable
fun GlobalSearchPagingResults(
    results: LazyPagingItems<GlobalSearchResult>,
    modifier: Modifier = Modifier,
    onOpen: (GlobalSearchResult) -> Unit,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.listGap),
    ) {
        items(
            count = results.itemCount,
            key = results.itemKey { "${it.type}:${it.sourceId}:${it.id}" },
        ) { index ->
            results[index]?.let {
                GlobalSearchResultRow(it, modifier = threadAnimateItem(), onOpen = onOpen)
            }
        }
        item(key = "global-search-append") {
            PagingAppendState(results, endLabel = stringResource(Res.string.s_8accf8d664))
        }
    }
}

@Composable
fun GlobalSearchResultRow(
    result: GlobalSearchResult,
    modifier: Modifier = Modifier,
    onOpen: (GlobalSearchResult) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    val presentation = result.type.presentation()
    val resultContentDescription = stringResource(
        Res.string.s_15d15d9013,
        presentation.label,
        result.title,
        result.sourceName,
    )
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = resultContentDescription },
        onClick = { onOpen(result) },
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = spacing.lg,
            vertical = spacing.md,
        ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (result.snippet.isNotBlank()) {
                    Text(
                        text = result.snippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = buildString {
                        append(presentation.label).append(" · ").append(result.sourceName)
                        result.author?.takeIf(String::isNotBlank)?.let { append(" · ").append(it) }
                        append(" · ")
                        append(
                            Instant.fromEpochMilliseconds(result.publishedAtEpochMillis)
                                .toRelativeTimeString(),
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

data class SearchTypePresentation(val label: String, val icon: ImageVector)

@Composable
fun GlobalSearchType.presentation(): SearchTypePresentation = when (this) {
    GlobalSearchType.TOPIC -> SearchTypePresentation(
        stringResource(Res.string.label_topic),
        Icons.Default.Forum,
    )

    GlobalSearchType.COMMENT -> SearchTypePresentation(
        stringResource(Res.string.action_reply),
        Icons.Default.QuestionAnswer,
    )

    GlobalSearchType.ARTICLE -> SearchTypePresentation(
        stringResource(Res.string.label_article),
        Icons.AutoMirrored.Filled.Article,
    )

    GlobalSearchType.SOCIAL -> SearchTypePresentation(
        stringResource(Res.string.label_activity),
        Icons.Default.Public,
    )
}
