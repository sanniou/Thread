package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadDivider
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.state.PagingAppendState
import ai.saniou.coreui.state.PagingStateLayout
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadAnimateItem
import ai.saniou.coreui.widgets.ArticleItem
import ai.saniou.coreui.widgets.KeyedLazyListState
import ai.saniou.coreui.widgets.NetworkImage
import ai.saniou.coreui.widgets.RichText
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.thread.domain.model.reader.Article
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.label_bookmarked
import thread.feature_reader.generated.resources.label_unknown_source
import thread.feature_reader.generated.resources.label_unread
import thread.feature_reader.generated.resources.s_463923ed95
import thread.feature_reader.generated.resources.s_7ce6f142b0
import thread.feature_reader.generated.resources.s_bf76308794

/** Filter row for the reader list; one chip per [ArticleFilter] with a localized label. */
@Composable
internal fun ReaderFilterBar(
    selectedFilter: ArticleFilter,
    onFilterChange: (ArticleFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = ArticleFilter.entries.map { filter ->
        ThreadFilterItem(
            id = filter.name,
            label = articleFilterLabel(filter),
            selected = filter == selectedFilter,
            leadingIcon = when (filter) {
                ArticleFilter.ALL -> Icons.AutoMirrored.Filled.List
                ArticleFilter.UNREAD -> Icons.Default.Inbox
                ArticleFilter.BOOKMARKED -> Icons.Default.Bookmark
            },
        )
    }
    ThreadFilterBar(
        items = items,
        onSelect = { item ->
            ArticleFilter.entries.firstOrNull { it.name == item.id }?.let(onFilterChange)
        },
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun articleFilterLabel(filter: ArticleFilter): String = when (filter) {
    ArticleFilter.ALL -> stringResource(Res.string.s_7ce6f142b0)
    ArticleFilter.UNREAD -> stringResource(Res.string.label_unread)
    ArticleFilter.BOOKMARKED -> stringResource(Res.string.label_bookmarked)
}

/**
 * Article list surface: paging states, per-scope position restore, append footer.
 *
 * The empty slot is a caller-supplied [ReaderEmptyState] so the list never
 * invents its own dead-end copy.
 */
@Composable
internal fun ReaderArticleList(
    state: ReaderUiState,
    articles: LazyPagingItems<Article>,
    onArticleClick: (Article) -> Unit,
    onListPositionChanged: (String, Int, Int) -> Unit,
    onAddSource: () -> Unit,
    onRefreshAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    PagingStateLayout(
        items = articles,
        modifier = modifier.fillMaxSize().widthIn(max = Dimens.articleListMaxWidth),
        loading = { ThreadLoadingState(modifier = Modifier.fillMaxSize()) },
        empty = {
            ReaderEmptyState(
                isSearchActive = state.searchQuery.isNotEmpty(),
                query = state.searchQuery,
                hasSources = state.feedSources.isNotEmpty(),
                onAddSource = onAddSource,
                onRefreshAll = onRefreshAll,
                modifier = Modifier.fillMaxSize(),
            )
        },
    ) {
        val listStateKey = buildString {
            append(state.selectedFeedSourceId ?: "all")
            append(':')
            append(state.articleFilter)
            append(':')
            append(state.searchQuery.trim())
        }
        val restoredAnchor = state.listAnchor?.takeIf { it.contextKey == listStateKey }
        KeyedLazyListState(
            stateKey = listStateKey,
            initialIndex = restoredAnchor?.index ?: 0,
            initialOffset = restoredAnchor?.offset ?: 0,
            onPositionChanged = { index, offset ->
                onListPositionChanged(listStateKey, index, offset)
            },
        ) { listState ->
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = spacing.pageHorizontal,
                    vertical = spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                items(
                    count = articles.itemCount,
                    key = articles.itemKey { it.id },
                ) { index ->
                    val article = articles[index]
                    if (article != null) {
                        val sourceName = state.feedSources
                            .find { it.id == article.feedSourceId }
                            ?.name
                            ?: stringResource(Res.string.label_unknown_source)
                        ArticleItem(
                            article = article,
                            sourceName = sourceName,
                            onClick = { onArticleClick(article) },
                            modifier = threadAnimateItem(),
                        )
                    }
                }

                item(key = "paging-append") { PagingAppendState(articles) }
            }
        }
    }
}

/** Wide-window preview of the selected article; read-only, escapes via the close action. */
@Composable
internal fun ReaderPreviewPane(
    article: Article,
    sourceName: String,
    onDismiss: () -> Unit,
    onOpenFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val textStyles = MaterialTheme.threadTextStyles
    Column(modifier.background(MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            ThreadTag(text = sourceName)
            Spacer(Modifier.weight(1f))
            ThreadIconButton(
                icon = Icons.Default.OpenInFull,
                contentDescription = stringResource(Res.string.s_463923ed95),
                onClick = onOpenFull,
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = Icons.Default.Close,
                contentDescription = stringResource(Res.string.s_bf76308794),
                onClick = onDismiss,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
        ThreadDivider()
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.xxl, vertical = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            article.imageUrl?.takeIf { it.isNotBlank() }?.let { imageUrl ->
                NetworkImage(
                    imageUrl = imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(Dimens.image_height_medium)
                        .clip(MaterialTheme.shapes.extraLarge),
                )
            }
            Text(
                text = sourceName.uppercase(),
                style = textStyles.caption,
                color = MaterialTheme.colorScheme.primary,
            )
            SelectionContainer {
                Text(
                    text = article.title,
                    style = textStyles.sectionTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = listOfNotNull(article.author, article.publishDate.toString()).joinToString("  ·  "),
                style = textStyles.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThreadDivider()
            SelectionContainer {
                RichText(
                    text = article.content,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(spacing.xxl))
        }
    }
}
