package ai.saniou.thread.feature.reader

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.patterns.threadPointerActions
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadFilterChip
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.primitives.ThreadTextFieldAppearance
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ReaderArticlePane(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
    showDesktopHeader: Boolean,
) {
    Column(modifier.fillMaxSize()) {
        if (showDesktopHeader) {
            ReaderArticleHeader(state = state, onEvent = onEvent)
            ReaderFilterRow(state = state, onEvent = onEvent)
            ThreadDivider()
        } else {
            ReaderSearchRow(state = state, onEvent = onEvent)
            ThreadDivider()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isInitialLoading -> ReaderSkeleton()
                state.phase == ReaderPhase.Error -> ThreadErrorState(
                    title = "加载订阅文章失败",
                    message = state.errorMessage,
                    onRetry = { onEvent(ReaderEvent.Retry) },
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                state.articles.isEmpty() -> ReaderEmpty(state = state, onEvent = onEvent)
                else -> ReaderArticleList(state = state, onEvent = onEvent)
            }
        }
    }
}

@Composable
private fun ReaderArticleHeader(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val selected = state.selectedSource
    val title = selected?.name ?: "全部文章"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(start = spacing.s5, end = spacing.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    state.appliedSearch.isNotBlank() ->
                        "${state.totalCount} 篇 · 搜索「${state.appliedSearch}」"

                    state.filter != ReaderFilter.All ->
                        "${state.totalCount} 篇 · 全部 ${state.counts.all} 篇"

                    else -> "${state.totalCount} 篇 · ${state.counts.unread} 未读"
                },
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected != null) {
            ThreadIconButton(
                contentDescription = "刷新此订阅源",
                onClick = { onEvent(ReaderEvent.RefreshSource(selected.id)) },
                loading = selected.id in state.refreshingSourceIds,
                enabled = !state.refreshingAll && selected.id !in state.refreshingSourceIds,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        } else {
            ThreadIconButton(
                contentDescription = "刷新全部订阅",
                onClick = { onEvent(ReaderEvent.RefreshAll) },
                loading = state.refreshingAll,
                enabled = state.sources.isNotEmpty() && !state.refreshingAll,
                size = ThreadIconButtonSize.Compact,
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        }
    }
}

@Composable
private fun ReaderFilterRow(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ReaderFilter.entries.forEach { filter ->
                ThreadFilterChip(
                    label = filter.label,
                    selected = state.filter == filter,
                    onClick = { onEvent(ReaderEvent.SelectFilter(filter)) },
                    count = state.filterCount(filter),
                )
            }
        }
        ReaderSearchField(
            state = state,
            onEvent = onEvent,
            modifier = Modifier
                .weight(0.65f)
                .widthIn(max = 220.dp),
        )
    }
}

@Composable
private fun ReaderSearchRow(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReaderSearchField(state = state, onEvent = onEvent, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ReaderSearchField(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    ThreadTextField(
        value = state.searchInput,
        onValueChange = { onEvent(ReaderEvent.SearchChanged(it)) },
        placeholder = "搜索标题或正文",
        appearance = ThreadTextFieldAppearance.Search,
        singleLine = true,
        modifier = modifier,
        contentDescription = "搜索文章",
        trailingIcon = if (state.searchInput.isNotBlank()) {
            {
                ThreadIconButton(
                    contentDescription = "清除搜索",
                    onClick = { onEvent(ReaderEvent.SearchChanged("")) },
                    size = ThreadIconButtonSize.Compact,
                ) {
                    Text("×", style = ThreadTheme.typography.label)
                }
            }
        } else {
            null
        },
    )
}

@Composable
private fun ReaderArticleList(
    state: ReaderState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val spacing = ThreadTheme.spacing
    var menuArticleId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag(READER_ARTICLE_LIST_TAG),
        contentPadding = PaddingValues(bottom = spacing.s5),
    ) {
        items(state.articles, key = { it.id }) { article ->
            ThreadPopoverMenu(
                expanded = menuArticleId == article.id,
                onDismissRequest = { menuArticleId = null },
                modifier = Modifier.threadPointerActions(
                    onSecondaryClick = { menuArticleId = article.id },
                ),
                items = listOf(
                    ThreadPopoverEntry.Item(
                        label = "打开",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEvent.ArticleClicked(article.id))
                        },
                    ),
                    ThreadPopoverEntry.Divider,
                    ThreadPopoverEntry.Item(
                        label = "复制链接",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEvent.CopyArticleLink(article.id))
                        },
                        enabled = article.link.isNotBlank(),
                    ),
                    ThreadPopoverEntry.Item(
                        label = "分享",
                        onClick = {
                            menuArticleId = null
                            onEvent(ReaderEvent.ShareArticle(article.id))
                        },
                    ),
                ),
                anchor = {
                    ReaderArticleRow(
                        article = article,
                        onClick = { onEvent(ReaderEvent.ArticleClicked(article.id)) },
                        onMenu = { menuArticleId = article.id },
                        highlighted = article.id == state.focusedArticleId,
                    )
                },
            )
        }
        item(key = "article-footer") {
            ReaderListFooter(state = state, onEvent = onEvent)
        }
    }
}

